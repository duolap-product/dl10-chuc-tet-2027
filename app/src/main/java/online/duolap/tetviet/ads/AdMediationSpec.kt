package online.duolap.tetviet.ads

import com.google.android.gms.ads.AdValue
import online.duolap.tetviet.BuildConfig

/**
 * Danh sách Ad Unit ID dùng trong runtime (đã fallback sang ID mặc định ở cấp Gradle nếu nhóm riêng để trống).
 * Tách thành data class thuần Kotlin để dễ unit test định tuyến từng [AdPlacement].
 */
data class AdUnitCatalog(
    val appOpenId: String,
    val bannerDefaultId: String,
    val bannerTetCustomsId: String,
    val bannerTetPhotosId: String,
    val bannerMusicSelectionId: String,
    val rewardedDefaultId: String,
    val rewardedActionGamesId: String,
    val rewardedBoardGamesId: String,
    val rewardedLuckyId: String,
    val rewardedFeatureId: String,
    val interstitialDefaultId: String,
    val interstitialActionGamesId: String,
    val interstitialBoardGamesId: String,
    val interstitialLuckyId: String,
    val interstitialFeatureId: String
) {
    /** Lấy Ad Unit ID cho Banner theo màn hình. */
    fun bannerUnitId(placement: AdPlacement?): String = when (placement) {
        AdPlacement.BANNER_TET_CUSTOMS -> bannerTetCustomsId.ifEmpty { bannerDefaultId }
        AdPlacement.BANNER_TET_PHOTOS -> bannerTetPhotosId.ifEmpty { bannerDefaultId }
        AdPlacement.BANNER_MUSIC_SELECTION -> bannerMusicSelectionId.ifEmpty { bannerDefaultId }
        else -> bannerDefaultId
    }

    /** Lấy Ad Unit ID cho Rewarded theo nhóm màn hình/tính năng. */
    fun rewardedUnitId(placement: AdPlacement?): String = when (placement) {
        AdPlacement.DAP_CHUOT_REVIVE,
        AdPlacement.DAP_CHUOT_DOUBLE_COINS,
        AdPlacement.DE_PHI_REVIVE,
        AdPlacement.DE_PHI_DOUBLE_COINS -> rewardedActionGamesId.ifEmpty { rewardedDefaultId }

        AdPlacement.OAN_QUAN_HINT,
        AdPlacement.OAN_QUAN_UNDO,
        AdPlacement.OAN_QUAN_DOUBLE_COINS,
        AdPlacement.XO_DOUBLE_COINS -> rewardedBoardGamesId.ifEmpty { rewardedDefaultId }

        AdPlacement.BAUCUA_DOUBLE_GIFT,
        AdPlacement.BAUCUA_EXTRA_COINS,
        AdPlacement.DAILY_CHECKIN_DOUBLE -> rewardedLuckyId.ifEmpty { rewardedDefaultId }

        AdPlacement.UNLOCK_FEATURE,
        AdPlacement.WISHING_EXTRA_WISH -> rewardedFeatureId.ifEmpty { rewardedDefaultId }

        else -> rewardedDefaultId
    }

    /** Lấy Ad Unit ID cho Interstitial theo nhóm màn hình/tính năng. */
    fun interstitialUnitId(placement: AdPlacement?): String = when (placement) {
        AdPlacement.DAP_CHUOT_BREAK,
        AdPlacement.DE_PHI_BREAK -> interstitialActionGamesId.ifEmpty { interstitialDefaultId }

        AdPlacement.OAN_QUAN_BREAK,
        AdPlacement.XO_BREAK -> interstitialBoardGamesId.ifEmpty { interstitialDefaultId }

        AdPlacement.LUCKY_WHEEL_SPIN -> interstitialLuckyId.ifEmpty { interstitialDefaultId }

        AdPlacement.CARD_SAVED,
        AdPlacement.WISHING_LANTERN_BREAK -> interstitialFeatureId.ifEmpty { interstitialDefaultId }

        else -> interstitialDefaultId
    }

    companion object {
        fun fromBuildConfig(): AdUnitCatalog = AdUnitCatalog(
            appOpenId = BuildConfig.ADMOB_APP_OPEN_ID,
            bannerDefaultId = BuildConfig.ADMOB_BANNER_ID,
            bannerTetCustomsId = BuildConfig.ADMOB_BANNER_TET_CUSTOMS_ID,
            bannerTetPhotosId = BuildConfig.ADMOB_BANNER_TET_PHOTOS_ID,
            bannerMusicSelectionId = BuildConfig.ADMOB_BANNER_MUSIC_SELECTION_ID,
            rewardedDefaultId = BuildConfig.ADMOB_REWARDED_ID,
            rewardedActionGamesId = BuildConfig.ADMOB_REWARDED_ACTION_GAMES_ID,
            rewardedBoardGamesId = BuildConfig.ADMOB_REWARDED_BOARD_GAMES_ID,
            rewardedLuckyId = BuildConfig.ADMOB_REWARDED_LUCKY_ID,
            rewardedFeatureId = BuildConfig.ADMOB_REWARDED_FEATURE_ID,
            interstitialDefaultId = BuildConfig.ADMOB_INTERSTITIAL_ID,
            interstitialActionGamesId = BuildConfig.ADMOB_INTERSTITIAL_ACTION_GAMES_ID,
            interstitialBoardGamesId = BuildConfig.ADMOB_INTERSTITIAL_BOARD_GAMES_ID,
            interstitialLuckyId = BuildConfig.ADMOB_INTERSTITIAL_LUCKY_ID,
            interstitialFeatureId = BuildConfig.ADMOB_INTERSTITIAL_FEATURE_ID
        )
    }
}

/**
 * Helper thuần Kotlin chuẩn hoá dữ liệu đấu giá thầu (Mediation Bidding) cho Log & Analytics.
 */
object AdMediationSpec {

    fun precisionLabel(precisionType: Int): String = when (precisionType) {
        AdValue.PrecisionType.PRECISE -> "precise"
        AdValue.PrecisionType.ESTIMATED -> "estimated"
        AdValue.PrecisionType.PUBLISHER_PROVIDED -> "publisher_provided"
        else -> "unknown"
    }

    fun microsToCurrencyValue(valueMicros: Long): Double = valueMicros / 1_000_000.0

    fun shortAdapterKey(adapterClassName: String?): String {
        val lower = adapterClassName.orEmpty().lowercase()
        return when {
            lower.contains("facebook") || lower.contains("meta") -> "meta"
            lower.contains("pangle") || lower.contains("bytedance") -> "pangle"
            lower.contains("admob") -> "admob"
            lower.isBlank() -> "unknown"
            else -> lower.substringAfterLast('.')
        }
    }
}
