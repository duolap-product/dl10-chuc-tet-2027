package online.duolap.tetviet.ads

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.bytedance.sdk.openadsdk.api.PAGConstant
import com.google.ads.mediation.pangle.PangleMediationAdapter
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdValue
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.ResponseInfo
import com.google.android.gms.ads.appopen.AppOpenAd
import com.google.android.gms.ads.initialization.AdapterStatus
import com.google.android.gms.ads.initialization.InitializationStatus
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import online.duolap.tetviet.R
import online.duolap.tetviet.analytics.AppAnalytics
import online.duolap.tetviet.analytics.AppCrashlytics
import online.duolap.tetviet.data.local.VipPreferences
import java.lang.ref.WeakReference
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Trình điều phối quảng cáo AdMob & Mediation Bidding (AdMob + Meta Audience Network + Pangle).
 * - Không bao giờ hiển thị quảng cáo cho tài khoản VIP.
 * - Chỉ khởi tạo SDK khi đã có sự đồng ý quảng cáo ([AdConsentManager]); truyền consent tới Pangle.
 * - Khởi tạo SDK trên luồng nền để tránh ANR và chờ toàn bộ bidding adapters sẵn sàng mới gửi ad request.
 * - Hỗ trợ cache riêng theo từng Ad Unit ID nhóm màn hình, kèm fallback về unit mặc định để giữ fill rate cao.
 * - Ghi nhận doanh thu từng lượt hiển thị (ILRD via OnPaidEventListener) và mạng thắng thầu lên Firebase Analytics.
 */
@Singleton
class AdManager @Inject constructor(
    @field:ApplicationContext private val context: Context,
    private val vipPreferences: VipPreferences,
    private val adPolicy: AdPolicy,
    private val consentManager: AdConsentManager
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val initScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val unitCatalog: AdUnitCatalog = AdUnitCatalog.fromBuildConfig()

    @Volatile
    private var isInitializing = false

    @Volatile
    private var isSdkReady = false

    private val rewardedSlots = mutableMapOf<String, AdSlot<RewardedAd>>()
    private val interstitialSlots = mutableMapOf<String, AdSlot<InterstitialAd>>()

    private var appOpenAd: AppOpenAd? = null
    private var appOpenLoadedAt = 0L
    private var appOpenLoadStartedAt = 0L
    private var isAppOpenAdLoading = false
    private var appOpenRetryAttempt = 0
    private val retryAppOpenLoad = Runnable { preloadAppOpenAd() }

    /** Hàng đợi khi các màn hình yêu cầu preload/banner trước khi MobileAds.initialize hoàn tất. */
    private val pendingPreloadPlacements = linkedSetOf<AdPlacement>()
    private val pendingBanners = mutableListOf<PendingBannerRequest>()

    /** Yêu cầu xem rewarded đang chờ quảng cáo tải xong (tối đa [REWARDED_WAIT_TIMEOUT_MS]). */
    private var pendingRewarded: PendingRewardedRequest? = null

    /** Đang có quảng cáo toàn màn hình trên màn hình (không hiện App Open chồng lên). */
    private var isShowingFullScreenAd = false

    private class AdSlot<T>(val adUnitId: String) {
        var ad: T? = null
        var loadedAt = 0L
        var loadStartedAt = 0L
        var isLoading = false
        var retryAttempt = 0
        var retryRunnable: Runnable? = null
    }

    private class PendingBannerRequest(
        val activityRef: WeakReference<ComponentActivity>,
        val containerRef: WeakReference<ViewGroup>,
        val placement: AdPlacement
    )

    private inner class PendingRewardedRequest(
        activity: Activity,
        val placement: AdPlacement,
        val targetUnitId: String,
        val onUserEarnedReward: () -> Unit,
        val onDismissed: () -> Unit,
        val onError: (String) -> Unit
    ) {
        val activityRef = WeakReference(activity)
        val timeout = Runnable {
            if (pendingRewarded === this) {
                pendingRewarded = null
                // Nếu unit riêng theo nhóm bị timeout/floor cao, fallback sang unit mặc định nếu đã sẵn sàng
                val fallbackAd = takeFallbackRewardedAd(targetUnitId)
                val act = activityRef.get()
                if (fallbackAd != null && act != null && canPresentOn(act)) {
                    logAdEvent(EVENT_AD_FALLBACK_USED, FORMAT_REWARDED, placement, "target_timeout")
                    presentRewardedAd(
                        activity = act,
                        ad = fallbackAd,
                        placement = placement,
                        loadedUnitId = unitCatalog.rewardedDefaultId,
                        onUserEarnedReward = onUserEarnedReward,
                        onDismissed = onDismissed,
                        onError = onError
                    )
                } else {
                    logAdEvent(EVENT_AD_SKIPPED, FORMAT_REWARDED, placement, "load_timeout")
                    onError(context.getString(R.string.msg_ad_not_ready))
                }
            }
        }
    }

    /**
     * Khởi tạo Google Mobile Ads SDK trên luồng nền. Chỉ gọi sau khi [AdConsentManager.canRequestAds] là true.
     * Chờ các adapter đấu giá (Meta, Pangle) sẵn sàng trong callback rồi mới nạp quảng cáo để tăng tỷ lệ bid.
     */
    fun initialize() {
        if (isSdkReady || isInitializing) return
        isInitializing = true

        // Chuyển tiếp lựa chọn quyền riêng tư cho Pangle trước khi MobileAds khởi tạo SDK con
        runCatching {
            val paConsent = if (consentManager.canRequestAds) {
                PAGConstant.PAGPAConsentType.PAG_PA_CONSENT_TYPE_CONSENT
            } else {
                PAGConstant.PAGPAConsentType.PAG_PA_CONSENT_TYPE_NO_CONSENT
            }
            PangleMediationAdapter.setPAConsent(paConsent)
        }.onFailure { err ->
            Log.w(TAG, "Failed to forward Pangle PA consent: ${err.message}")
        }

        initScope.launch {
            runCatching {
                MobileAds.initialize(context) { status ->
                    mainHandler.post { onSdkInitialized(status) }
                }
            }.onFailure { err ->
                Log.e(TAG, "MobileAds.initialize failed: ${err.message}", err)
                AppCrashlytics.recordException(err, "AdManager.initialize")
                mainHandler.post { isInitializing = false }
            }
        }
    }

    private fun onSdkInitialized(status: InitializationStatus) {
        isInitializing = false
        isSdkReady = true
        logMediationInitStatus(status)

        // Tải sẵn bộ unit mặc định làm nền & fallback chung cho toàn app
        preloadRewardedAd(null)
        preloadInterstitialAd(null)
        preloadAppOpenAd()

        if (pendingPreloadPlacements.isNotEmpty()) {
            val placements = pendingPreloadPlacements.toTypedArray()
            pendingPreloadPlacements.clear()
            preloadScreenAds(*placements)
        }

        if (pendingBanners.isNotEmpty()) {
            val banners = pendingBanners.toList()
            pendingBanners.clear()
            banners.forEach { req ->
                val act = req.activityRef.get()
                val container = req.containerRef.get()
                if (act != null && container != null && !act.isFinishing && !act.isDestroyed) {
                    attachBannerInternal(act, container, req.placement)
                }
            }
        }

        pendingRewarded?.let { req ->
            preloadRewardedAd(req.placement, forceImmediate = true)
        }
    }

    /** Màn hình mở thẳng (không qua MainActivity) vẫn dùng được quảng cáo nếu đã có đồng ý từ trước. */
    private fun ensureInitialized(): Boolean {
        if (!isSdkReady && !isInitializing && consentManager.canRequestAds) {
            initialize()
        }
        return isSdkReady || isInitializing
    }

    /**
     * Tải trước các Ad Unit tương ứng khi người dùng mở một màn hình game/tính năng.
     * Nếu hai [AdPlacement] dùng chung Ad Unit ID trong [AdUnitCatalog], chỉ phát 1 request duy nhất.
     */
    fun preloadScreenAds(vararg placements: AdPlacement) {
        if (vipPreferences.isVip.value || !ensureInitialized()) return
        if (!isSdkReady) {
            pendingPreloadPlacements.addAll(placements)
            return
        }
        val seenUnitIds = HashSet<String>()
        placements.forEach { placement ->
            when (placement.format) {
                AdPlacement.AdFormat.REWARDED -> {
                    val unitId = unitCatalog.rewardedUnitId(placement)
                    if (seenUnitIds.add("R:$unitId")) preloadRewardedAd(placement)
                }
                AdPlacement.AdFormat.INTERSTITIAL -> {
                    val unitId = unitCatalog.interstitialUnitId(placement)
                    if (seenUnitIds.add("I:$unitId")) preloadInterstitialAd(placement)
                }
                AdPlacement.AdFormat.APP_OPEN -> preloadAppOpenAd()
                AdPlacement.AdFormat.BANNER -> Unit // Banner tải trực tiếp qua attachBanner
            }
        }
    }

    /**
     * Tải trước quảng cáo có thưởng (Rewarded Ad) theo [placement] (hoặc unit mặc định nếu null).
     */
    fun preloadRewardedAd(placement: AdPlacement? = null, forceImmediate: Boolean = false) {
        if (vipPreferences.isVip.value || !ensureInitialized()) return
        if (!isSdkReady) {
            placement?.let { pendingPreloadPlacements.add(it) }
            return
        }

        val adUnitId = unitCatalog.rewardedUnitId(placement)
        val slot = rewardedSlots.getOrPut(adUnitId) { AdSlot(adUnitId) }
        if (slot.isLoading) return
        if (slot.ad != null && isFresh(slot.loadedAt)) return

        if (forceImmediate) {
            slot.retryRunnable?.let { mainHandler.removeCallbacks(it) }
        }
        slot.ad = null
        slot.isLoading = true
        slot.loadStartedAt = SystemClock.elapsedRealtime()

        RewardedAd.load(
            context,
            adUnitId,
            AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    slot.ad = ad
                    slot.loadedAt = SystemClock.elapsedRealtime()
                    slot.isLoading = false
                    slot.retryAttempt = 0
                    logAdLoaded(FORMAT_REWARDED, placement, adUnitId, ad.responseInfo, slot.loadStartedAt)
                    servePendingRewarded(adUnitId)
                }

                override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                    slot.ad = null
                    slot.isLoading = false
                    logLoadFailed(FORMAT_REWARDED, placement, adUnitId, loadAdError)
                    failOrFallbackPendingRewarded(adUnitId)
                    val retry = slot.retryRunnable ?: Runnable { preloadRewardedAd(placement) }.also {
                        slot.retryRunnable = it
                    }
                    scheduleRetry(retry, slot.retryAttempt++)
                }
            }
        )
    }

    /**
     * Hiển thị quảng cáo có thưởng để mở khóa tính năng hoặc nhận quà x2.
     * Nếu unit riêng của nhóm màn hình chưa sẵn sàng, chờ tối đa [REWARDED_WAIT_TIMEOUT_MS];
     * khi lỗi hoặc hết giờ sẽ fallback sang unit mặc định nếu đã tải sẵn nhằm giảm bỏ lỡ lượt xem.
     */
    fun showRewardedAd(
        activity: Activity,
        placement: AdPlacement,
        onUserEarnedReward: () -> Unit,
        onDismissed: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        if (vipPreferences.isVip.value) {
            onUserEarnedReward()
            onDismissed()
            return
        }

        if (!ensureInitialized()) {
            logAdEvent(EVENT_AD_SKIPPED, FORMAT_REWARDED, placement, "no_consent")
            onError(context.getString(R.string.msg_ad_not_ready))
            return
        }

        val targetUnitId = unitCatalog.rewardedUnitId(placement)
        val ad = takeFreshRewardedAd(targetUnitId)
        if (ad != null) {
            presentRewardedAd(activity, ad, placement, targetUnitId, onUserEarnedReward, onDismissed, onError)
            return
        }

        pendingRewarded?.let { mainHandler.removeCallbacks(it.timeout) }
        val request = PendingRewardedRequest(
            activity = activity,
            placement = placement,
            targetUnitId = targetUnitId,
            onUserEarnedReward = onUserEarnedReward,
            onDismissed = onDismissed,
            onError = onError
        )
        pendingRewarded = request
        mainHandler.postDelayed(request.timeout, REWARDED_WAIT_TIMEOUT_MS)

        if (isSdkReady) {
            preloadRewardedAd(placement, forceImmediate = true)
        }
    }

    private fun servePendingRewarded(loadedUnitId: String) {
        val request = pendingRewarded ?: return
        // Phục vụ nếu đúng unit đích, hoặc unit mặc định vừa tải xong khi unit đích không còn đang chờ hợp lệ
        if (loadedUnitId != request.targetUnitId && loadedUnitId != unitCatalog.rewardedDefaultId) return
        if (loadedUnitId == unitCatalog.rewardedDefaultId && loadedUnitId != request.targetUnitId) {
            // Ưu tiên chờ unit đích nếu unit đích vẫn đang tải trong thời gian timeout
            val targetLoading = rewardedSlots[request.targetUnitId]?.isLoading == true
            if (targetLoading) return
        }

        pendingRewarded = null
        mainHandler.removeCallbacks(request.timeout)

        val activity = request.activityRef.get()
        val ad = takeFreshRewardedAd(loadedUnitId)
        if (activity == null || !canPresentOn(activity) || ad == null) {
            if (ad != null) {
                rewardedSlots.getOrPut(loadedUnitId) { AdSlot(loadedUnitId) }.ad = ad
            }
            logAdEvent(EVENT_AD_SKIPPED, FORMAT_REWARDED, request.placement, "screen_left")
            request.onError(context.getString(R.string.msg_ad_not_ready))
            return
        }
        presentRewardedAd(
            activity, ad, request.placement, loadedUnitId,
            request.onUserEarnedReward, request.onDismissed, request.onError
        )
    }

    private fun failOrFallbackPendingRewarded(failedUnitId: String) {
        val request = pendingRewarded ?: return
        if (failedUnitId != request.targetUnitId) return

        pendingRewarded = null
        mainHandler.removeCallbacks(request.timeout)

        val fallbackAd = takeFallbackRewardedAd(request.targetUnitId)
        val activity = request.activityRef.get()
        if (fallbackAd != null && activity != null && canPresentOn(activity)) {
            logAdEvent(EVENT_AD_FALLBACK_USED, FORMAT_REWARDED, request.placement, "target_load_failed")
            presentRewardedAd(
                activity, fallbackAd, request.placement, unitCatalog.rewardedDefaultId,
                request.onUserEarnedReward, request.onDismissed, request.onError
            )
            return
        }

        logAdEvent(EVENT_AD_SKIPPED, FORMAT_REWARDED, request.placement, "load_failed")
        request.onError(context.getString(R.string.msg_ad_not_ready))
    }

    private fun presentRewardedAd(
        activity: Activity,
        ad: RewardedAd,
        placement: AdPlacement,
        loadedUnitId: String,
        onUserEarnedReward: () -> Unit,
        onDismissed: () -> Unit,
        onError: (String) -> Unit
    ) {
        ad.setOnPaidEventListener { adValue ->
            logPaidImpression(FORMAT_REWARDED, placement, loadedUnitId, ad.responseInfo, adValue)
        }
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                isShowingFullScreenAd = true
                adPolicy.recordRewardedShown()
                logAdEvent(EVENT_AD_SHOWN, FORMAT_REWARDED, placement, adUnitId = loadedUnitId)
            }

            override fun onAdDismissedFullScreenContent() {
                isShowingFullScreenAd = false
                preloadRewardedAd(placement)
                if (loadedUnitId == unitCatalog.rewardedDefaultId && unitCatalog.rewardedUnitId(placement) != loadedUnitId) {
                    preloadRewardedAd(null)
                }
                onDismissed()
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                isShowingFullScreenAd = false
                Log.e(TAG, "Failed to show rewarded ad: ${adError.message}")
                logAdEvent(EVENT_AD_SKIPPED, FORMAT_REWARDED, placement, "show_failed", adUnitId = loadedUnitId)
                preloadRewardedAd(placement)
                onError(context.getString(R.string.msg_ad_not_ready))
            }
        }

        ad.show(activity) { rewardItem ->
            Log.i(TAG, "User earned reward: ${rewardItem.amount} ${rewardItem.type}")
            logAdEvent(EVENT_AD_REWARD_EARNED, FORMAT_REWARDED, placement, adUnitId = loadedUnitId)
            onUserEarnedReward()
        }
    }

    private fun takeFreshRewardedAd(adUnitId: String): RewardedAd? {
        val slot = rewardedSlots[adUnitId] ?: return null
        val ad = slot.ad
        slot.ad = null
        return if (ad != null && isFresh(slot.loadedAt)) ad else null
    }

    private fun takeFallbackRewardedAd(targetUnitId: String): RewardedAd? {
        val defaultId = unitCatalog.rewardedDefaultId
        if (targetUnitId == defaultId) return null
        return takeFreshRewardedAd(defaultId)
    }

    /**
     * Tải trước quảng cáo xen kẽ (Interstitial Ad) theo [placement] (hoặc unit mặc định nếu null).
     */
    fun preloadInterstitialAd(placement: AdPlacement? = null) {
        if (vipPreferences.isVip.value || !ensureInitialized()) return
        if (!isSdkReady) {
            placement?.let { pendingPreloadPlacements.add(it) }
            return
        }

        val adUnitId = unitCatalog.interstitialUnitId(placement)
        val slot = interstitialSlots.getOrPut(adUnitId) { AdSlot(adUnitId) }
        if (slot.isLoading) return
        if (slot.ad != null && isFresh(slot.loadedAt)) return

        slot.ad = null
        slot.isLoading = true
        slot.loadStartedAt = SystemClock.elapsedRealtime()

        InterstitialAd.load(
            context,
            adUnitId,
            AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) {
                    slot.ad = ad
                    slot.loadedAt = SystemClock.elapsedRealtime()
                    slot.isLoading = false
                    slot.retryAttempt = 0
                    logAdLoaded(FORMAT_INTERSTITIAL, placement, adUnitId, ad.responseInfo, slot.loadStartedAt)
                }

                override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                    slot.ad = null
                    slot.isLoading = false
                    logLoadFailed(FORMAT_INTERSTITIAL, placement, adUnitId, loadAdError)
                    val retry = slot.retryRunnable ?: Runnable { preloadInterstitialAd(placement) }.also {
                        slot.retryRunnable = it
                    }
                    scheduleRetry(retry, slot.retryAttempt++)
                }
            }
        )
    }

    /**
     * Hiển thị quảng cáo xen kẽ ở điểm dừng tự nhiên (hoàn thành tác vụ, chuyển cảnh).
     * Ưu tiên dùng unit của nhóm [placement]; nếu chưa kịp tải sẽ fallback sang unit mặc định
     * đã preload sẵn (nếu có) để tối ưu số lượt hiển thị mà vẫn gọi [onDismissed] ngay nếu chưa có ad.
     */
    fun showInterstitialAd(
        activity: Activity,
        placement: AdPlacement,
        onDismissed: () -> Unit = {}
    ) {
        if (vipPreferences.isVip.value || !ensureInitialized()) {
            onDismissed()
            return
        }

        val decision = adPolicy.checkInterstitial()
        if (decision != AdPolicy.Decision.ALLOWED) {
            logAdEvent(EVENT_AD_SKIPPED, FORMAT_INTERSTITIAL, placement, decision.reason)
            onDismissed()
            return
        }

        if (!canPresentOn(activity)) {
            onDismissed()
            return
        }

        val targetUnitId = unitCatalog.interstitialUnitId(placement)
        var loadedUnitId = targetUnitId
        var ad = takeFreshInterstitialAd(targetUnitId)

        if (ad == null && targetUnitId != unitCatalog.interstitialDefaultId) {
            // Thử lấy unit mặc định làm fallback đồng thời kích hoạt tải unit riêng cho lần sau
            preloadInterstitialAd(placement)
            val fallbackAd = takeFreshInterstitialAd(unitCatalog.interstitialDefaultId)
            if (fallbackAd != null) {
                ad = fallbackAd
                loadedUnitId = unitCatalog.interstitialDefaultId
                logAdEvent(EVENT_AD_FALLBACK_USED, FORMAT_INTERSTITIAL, placement, "target_not_loaded")
            }
        }

        if (ad == null) {
            logAdEvent(EVENT_AD_SKIPPED, FORMAT_INTERSTITIAL, placement, "not_loaded", adUnitId = targetUnitId)
            preloadInterstitialAd(placement)
            if (targetUnitId != unitCatalog.interstitialDefaultId) preloadInterstitialAd(null)
            onDismissed()
            return
        }

        ad.setOnPaidEventListener { adValue ->
            logPaidImpression(FORMAT_INTERSTITIAL, placement, loadedUnitId, ad.responseInfo, adValue)
        }
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                isShowingFullScreenAd = true
                adPolicy.recordInterstitialShown()
                logAdEvent(EVENT_AD_SHOWN, FORMAT_INTERSTITIAL, placement, adUnitId = loadedUnitId)
            }

            override fun onAdDismissedFullScreenContent() {
                isShowingFullScreenAd = false
                preloadInterstitialAd(placement)
                if (loadedUnitId == unitCatalog.interstitialDefaultId && targetUnitId != loadedUnitId) {
                    preloadInterstitialAd(null)
                }
                onDismissed()
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                isShowingFullScreenAd = false
                logAdEvent(EVENT_AD_SKIPPED, FORMAT_INTERSTITIAL, placement, "show_failed", adUnitId = loadedUnitId)
                preloadInterstitialAd(placement)
                onDismissed()
            }
        }
        ad.show(activity)
    }

    private fun takeFreshInterstitialAd(adUnitId: String): InterstitialAd? {
        val slot = interstitialSlots[adUnitId] ?: return null
        val ad = slot.ad
        slot.ad = null
        return if (ad != null && isFresh(slot.loadedAt)) ad else null
    }

    /**
     * Tải trước quảng cáo App Open (hiện khi người dùng quay lại app).
     */
    fun preloadAppOpenAd() {
        if (vipPreferences.isVip.value || !ensureInitialized() || !isSdkReady) return
        if (isAppOpenAdLoading) return
        if (appOpenAd != null && isFresh(appOpenLoadedAt, APP_OPEN_EXPIRY_MS)) return

        appOpenAd = null
        isAppOpenAdLoading = true
        appOpenLoadStartedAt = SystemClock.elapsedRealtime()
        val unitId = unitCatalog.appOpenId
        AppOpenAd.load(
            context,
            unitId,
            AdRequest.Builder().build(),
            object : AppOpenAd.AppOpenAdLoadCallback() {
                override fun onAdLoaded(ad: AppOpenAd) {
                    appOpenAd = ad
                    appOpenLoadedAt = SystemClock.elapsedRealtime()
                    isAppOpenAdLoading = false
                    appOpenRetryAttempt = 0
                    logAdLoaded(FORMAT_APP_OPEN, AdPlacement.APP_OPEN_RESUME, unitId, ad.responseInfo, appOpenLoadStartedAt)
                }

                override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                    appOpenAd = null
                    isAppOpenAdLoading = false
                    logLoadFailed(FORMAT_APP_OPEN, AdPlacement.APP_OPEN_RESUME, unitId, loadAdError)
                    scheduleRetry(retryAppOpenLoad, appOpenRetryAttempt++)
                }
            }
        )
    }

    /**
     * Gọi khi app từ nền quay lại foreground ([activity] là màn hình đang mở lại).
     */
    fun onAppForeground(activity: Activity) {
        val launchedFromShortcut = activity.intent?.getBooleanExtra(AppOpenGate.EXTRA_SKIP_APP_OPEN, false) == true
        if (launchedFromShortcut) {
            activity.intent?.removeExtra(AppOpenGate.EXTRA_SKIP_APP_OPEN)
        }
        val skipReason = when {
            AppOpenGate.consumeSkip() -> "returned_from_external"
            launchedFromShortcut -> "launched_from_shortcut"
            isShowingFullScreenAd || activity.javaClass.name.startsWith(GMA_PACKAGE) -> "ad_on_screen"
            else -> null
        }

        if (vipPreferences.isVip.value || !ensureInitialized()) return
        if (skipReason != null) {
            logAdEvent(EVENT_AD_SKIPPED, FORMAT_APP_OPEN, AdPlacement.APP_OPEN_RESUME, skipReason)
            return
        }

        val decision = adPolicy.checkAppOpen()
        if (decision != AdPolicy.Decision.ALLOWED) {
            if (decision != AdPolicy.Decision.COLD_START) {
                logAdEvent(EVENT_AD_SKIPPED, FORMAT_APP_OPEN, AdPlacement.APP_OPEN_RESUME, decision.reason)
            }
            preloadAppOpenAd()
            return
        }

        val ad = appOpenAd?.takeIf { isFresh(appOpenLoadedAt, APP_OPEN_EXPIRY_MS) }
        appOpenAd = null
        if (ad == null) {
            logAdEvent(EVENT_AD_SKIPPED, FORMAT_APP_OPEN, AdPlacement.APP_OPEN_RESUME, "not_loaded")
            preloadAppOpenAd()
            return
        }

        val unitId = unitCatalog.appOpenId
        ad.setOnPaidEventListener { adValue ->
            logPaidImpression(FORMAT_APP_OPEN, AdPlacement.APP_OPEN_RESUME, unitId, ad.responseInfo, adValue)
        }
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                isShowingFullScreenAd = true
                adPolicy.recordAppOpenShown()
                logAdEvent(EVENT_AD_SHOWN, FORMAT_APP_OPEN, AdPlacement.APP_OPEN_RESUME, adUnitId = unitId)
            }

            override fun onAdDismissedFullScreenContent() {
                isShowingFullScreenAd = false
                preloadAppOpenAd()
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                Log.e(TAG, "Failed to show app open ad: ${adError.code} ${adError.message}")
                isShowingFullScreenAd = false
                logAdEvent(EVENT_AD_SKIPPED, FORMAT_APP_OPEN, AdPlacement.APP_OPEN_RESUME, "show_failed", adUnitId = unitId)
                preloadAppOpenAd()
            }
        }
        showWhenProcessForeground(activity, ad, attempt = 0)
    }

    private fun showWhenProcessForeground(activity: Activity, ad: AppOpenAd, attempt: Int) {
        if (activity.isFinishing || activity.isDestroyed) {
            appOpenAd = ad
            return
        }
        if (isProcessForeground() || attempt >= FOREGROUND_WAIT_ATTEMPTS) {
            ad.show(activity)
            return
        }
        mainHandler.postDelayed({ showWhenProcessForeground(activity, ad, attempt + 1) }, FOREGROUND_WAIT_STEP_MS)
    }

    private fun isProcessForeground(): Boolean {
        val info = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(info)
        return info.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

    /**
     * Gắn Large Anchored Adaptive Banner (GMA 25.x) vào [container] ở cuối màn hình
     * để mở rộng nguồn cầu banner/video trong đấu giá mà vẫn giữ chỗ trước tránh nhảy layout.
     */
    fun attachBanner(activity: ComponentActivity, container: ViewGroup, placement: AdPlacement) {
        if (vipPreferences.isVip.value || !ensureInitialized()) return
        if (!isSdkReady) {
            pendingBanners.add(PendingBannerRequest(WeakReference(activity), WeakReference(container), placement))
            return
        }
        attachBannerInternal(activity, container, placement)
    }

    private fun attachBannerInternal(activity: ComponentActivity, container: ViewGroup, placement: AdPlacement) {
        container.post {
            if (activity.isFinishing || activity.isDestroyed || vipPreferences.isVip.value) return@post

            val density = activity.resources.displayMetrics.density
            val widthPx = container.width.takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels
            val widthDp = (widthPx / density).toInt().coerceAtLeast(320)
            val adSize = AdSize.getLargeAnchoredAdaptiveBannerAdSize(activity, widthDp)
            val unitId = unitCatalog.bannerUnitId(placement)
            var loadStartedAt = 0L

            val adView = AdView(activity).apply {
                adUnitId = unitId
                setAdSize(adSize)
                setOnPaidEventListener { adValue ->
                    logPaidImpression(FORMAT_BANNER, placement, unitId, responseInfo, adValue)
                }
                adListener = object : AdListener() {
                    override fun onAdLoaded() {
                        logAdLoaded(FORMAT_BANNER, placement, unitId, responseInfo, loadStartedAt)
                    }

                    override fun onAdImpression() {
                        logAdEvent(EVENT_AD_SHOWN, FORMAT_BANNER, placement, adUnitId = unitId)
                    }

                    override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                        logLoadFailed(FORMAT_BANNER, placement, unitId, loadAdError)
                    }
                }
            }
            container.removeAllViews()
            container.addView(
                adView,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    adSize.getHeightInPixels(activity),
                    Gravity.CENTER_HORIZONTAL
                )
            )
            loadStartedAt = SystemClock.elapsedRealtime()
            adView.loadAd(AdRequest.Builder().build())

            activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
                override fun onResume(owner: LifecycleOwner) {
                    if (vipPreferences.isVip.value) {
                        container.removeView(adView)
                        adView.destroy()
                        owner.lifecycle.removeObserver(this)
                    } else {
                        adView.resume()
                    }
                }

                override fun onPause(owner: LifecycleOwner) {
                    adView.pause()
                }

                override fun onDestroy(owner: LifecycleOwner) {
                    adView.destroy()
                }
            })
        }
    }

    /**
     * Mở công cụ Google Ad Inspector để kiểm tra trạng thái adapter (AdMob, Meta, Pangle),
     * ép thử từng mạng đấu giá và đọc phản hồi request/bid trên thiết bị test.
     */
    fun openAdInspector(activity: Activity, onClosed: (errorMessage: String?) -> Unit = {}) {
        ensureInitialized()
        MobileAds.openAdInspector(activity) { error ->
            if (error != null) {
                Log.w(TAG, "AdInspector closed with error ${error.code}: ${error.message}")
            }
            onClosed(error?.message)
        }
    }

    private fun canPresentOn(activity: Activity): Boolean {
        if (activity.isFinishing || activity.isDestroyed) return false
        val lifecycleOwner = activity as? LifecycleOwner ?: return true
        return lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
    }

    private fun isFresh(loadedAt: Long, expiryMs: Long = AD_EXPIRY_MS): Boolean {
        return SystemClock.elapsedRealtime() - loadedAt < expiryMs
    }

    private fun scheduleRetry(retry: Runnable, attempt: Int) {
        val delay = RETRY_DELAYS_MS[attempt.coerceAtMost(RETRY_DELAYS_MS.lastIndex)]
        mainHandler.removeCallbacks(retry)
        mainHandler.postDelayed(retry, delay)
    }

    private fun logMediationInitStatus(status: InitializationStatus) {
        var readyCount = 0
        var notReadyCount = 0
        val notReadyDetails = mutableListOf<String>()

        status.adapterStatusMap.forEach { (adapterClass, adapterStatus) ->
            val shortName = AdMediationSpec.shortAdapterKey(adapterClass)
            val isReady = adapterStatus.initializationState == AdapterStatus.State.READY
            if (isReady) {
                readyCount++
                Log.i(TAG, "Adapter READY [$shortName] (${adapterStatus.latency}ms)")
            } else {
                notReadyCount++
                val detail = "$shortName:${adapterStatus.description}"
                notReadyDetails.add(detail)
                Log.w(TAG, "Adapter NOT_READY [$shortName]: ${adapterStatus.description}")
            }
        }

        if (notReadyDetails.isNotEmpty()) {
            AppCrashlytics.log("Mediation adapters not ready: ${notReadyDetails.joinToString()}")
        }

        AppAnalytics.logEvent(EVENT_AD_MEDIATION_INIT, Bundle().apply {
            putInt("adapters_ready", readyCount)
            putInt("adapters_not_ready", notReadyCount)
        })
    }

    private fun logAdLoaded(
        format: String,
        placement: AdPlacement?,
        adUnitId: String,
        responseInfo: ResponseInfo?,
        loadStartedAt: Long
    ) {
        val latencyMs = if (loadStartedAt > 0L) (SystemClock.elapsedRealtime() - loadStartedAt).coerceAtLeast(0L) else 0L
        val loaded = responseInfo?.loadedAdapterResponseInfo
        val adSource = loaded?.adSourceName?.takeIf { it.isNotBlank() } ?: "AdMob"
        val adapterKey = AdMediationSpec.shortAdapterKey(loaded?.adapterClassName)

        Log.i(TAG, "Ad loaded [$format] placement=${placement?.key ?: "default"} winner=$adSource ($adapterKey) in ${latencyMs}ms")

        AppAnalytics.logEvent(EVENT_AD_LOADED, Bundle().apply {
            putString(PARAM_FORMAT, format)
            putString(PARAM_PLACEMENT, placement?.key ?: "default")
            putString(PARAM_AD_UNIT_ID, adUnitId)
            putString(PARAM_AD_SOURCE, adSource)
            putString(PARAM_ADAPTER, adapterKey)
            putLong(PARAM_LATENCY_MS, latencyMs)
        })
    }

    private fun logPaidImpression(
        format: String,
        placement: AdPlacement,
        adUnitId: String,
        responseInfo: ResponseInfo?,
        adValue: AdValue
    ) {
        val loaded = responseInfo?.loadedAdapterResponseInfo
        val adSource = loaded?.adSourceName?.takeIf { it.isNotBlank() } ?: "AdMob"
        val adSourceId = loaded?.adSourceId.orEmpty()
        val adSourceInstance = loaded?.adSourceInstanceName.orEmpty()
        val adapterKey = AdMediationSpec.shortAdapterKey(loaded?.adapterClassName)
        val valueAmount = AdMediationSpec.microsToCurrencyValue(adValue.valueMicros)
        val precision = AdMediationSpec.precisionLabel(adValue.precisionType)

        Log.i(TAG, "Paid [$format] ${placement.key}: $valueAmount ${adValue.currencyCode} ($precision) via $adSource")

        AppAnalytics.logAdPaidImpression(
            format = format,
            placement = placement.key,
            adUnitId = adUnitId,
            adSourceName = adSource,
            adSourceId = adSourceId,
            adSourceInstance = adSourceInstance,
            adapterKey = adapterKey,
            currencyCode = adValue.currencyCode,
            valueAmount = valueAmount,
            valueMicros = adValue.valueMicros,
            precision = precision
        )
    }

    private fun logLoadFailed(
        format: String,
        placement: AdPlacement?,
        adUnitId: String,
        error: LoadAdError
    ) {
        Log.w(TAG, "Ad load failed [$format] placement=${placement?.key ?: "default"} unit=$adUnitId code=${error.code}: ${error.message}")
        AppAnalytics.logEvent(EVENT_AD_LOAD_FAILED, Bundle().apply {
            putString(PARAM_FORMAT, format)
            putString(PARAM_PLACEMENT, placement?.key ?: "default")
            putString(PARAM_AD_UNIT_ID, adUnitId)
            putInt(PARAM_ERROR_CODE, error.code)
            putString(PARAM_ERROR_DOMAIN, error.domain)
            putString(PARAM_ERROR_MESSAGE, error.message.take(100))
        })
    }

    private fun logAdEvent(
        event: String,
        format: String,
        placement: AdPlacement,
        reason: String? = null,
        adUnitId: String? = null
    ) {
        AppAnalytics.logEvent(event, Bundle().apply {
            putString(PARAM_FORMAT, format)
            putString(PARAM_PLACEMENT, placement.key)
            reason?.let { putString(PARAM_REASON, it) }
            adUnitId?.let { putString(PARAM_AD_UNIT_ID, it) }
        })
    }

    companion object {
        private const val TAG = "AdManager"

        // Đợi tối đa 7s khi user chủ động bấm xem Rewarded vì auction đa mạng (AdMob + Meta + Pangle) cần thêm thời gian trên mạng di động
        private const val REWARDED_WAIT_TIMEOUT_MS = 7_000L

        // Quảng cáo AdMob hết hạn sau 1 giờ kể từ lúc tải (App Open: 4 giờ); chừa 5 phút an toàn
        private const val AD_EXPIRY_MS = 55 * 60_000L
        private const val APP_OPEN_EXPIRY_MS = 4 * 60 * 60_000L - 5 * 60_000L
        private const val GMA_PACKAGE = "com.google.android.gms.ads"
        private const val FOREGROUND_WAIT_STEP_MS = 100L
        private const val FOREGROUND_WAIT_ATTEMPTS = 10
        private val RETRY_DELAYS_MS = longArrayOf(5_000L, 15_000L, 45_000L, 90_000L)

        private const val EVENT_AD_MEDIATION_INIT = "ad_mediation_init"
        private const val EVENT_AD_LOADED = "ad_loaded"
        private const val EVENT_AD_SHOWN = "ad_shown"
        private const val EVENT_AD_SKIPPED = "ad_skipped"
        private const val EVENT_AD_FALLBACK_USED = "ad_fallback_used"
        private const val EVENT_AD_REWARD_EARNED = "ad_reward_earned"
        private const val EVENT_AD_LOAD_FAILED = "ad_load_failed"

        private const val PARAM_FORMAT = "ad_format"
        private const val PARAM_PLACEMENT = "placement"
        private const val PARAM_REASON = "reason"
        private const val PARAM_AD_UNIT_ID = "ad_unit_id"
        private const val PARAM_AD_SOURCE = "ad_source"
        private const val PARAM_ADAPTER = "adapter"
        private const val PARAM_LATENCY_MS = "latency_ms"
        private const val PARAM_ERROR_CODE = "error_code"
        private const val PARAM_ERROR_DOMAIN = "error_domain"
        private const val PARAM_ERROR_MESSAGE = "error_message"

        private const val FORMAT_REWARDED = "rewarded"
        private const val FORMAT_INTERSTITIAL = "interstitial"
        private const val FORMAT_BANNER = "banner"
        private const val FORMAT_APP_OPEN = "app_open"
    }
}
