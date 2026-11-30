package online.duolap.tetviet.analytics

import android.content.Context
import android.os.Bundle
import android.util.Log
import com.google.firebase.analytics.FirebaseAnalytics
import online.duolap.tetviet.BuildConfig

/**
 * Helper quản lý Firebase Analytics tập trung.
 * Ghi nhận các sự kiện: mở màn hình, đồng bộ Firestore, quay lì xì, click tính năng.
 */
object AppAnalytics {

    private const val TAG = "AppAnalytics"
    private var firebaseAnalytics: FirebaseAnalytics? = null

    fun init(context: Context) {
        try {
            firebaseAnalytics = FirebaseAnalytics.getInstance(context).apply {
                // Bản debug không gửi sự kiện lên Firebase (manifest cũng tắt sẵn từ lúc khởi động)
                setAnalyticsCollectionEnabled(!BuildConfig.DEBUG)
            }
            Log.d(TAG, "Firebase Analytics initialized successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize Firebase Analytics", e)
        }
    }

    /**
     * Ghi nhận màn hình người dùng đang xem
     */
    fun logScreenView(screenName: String, screenClass: String = screenName) {
        try {
            val bundle = Bundle().apply {
                putString(FirebaseAnalytics.Param.SCREEN_NAME, screenName)
                putString(FirebaseAnalytics.Param.SCREEN_CLASS, screenClass)
            }
            firebaseAnalytics?.logEvent(FirebaseAnalytics.Event.SCREEN_VIEW, bundle)
            Log.d(TAG, "ScreenView logged: $screenName")
        } catch (_: Exception) {}
    }

    /**
     * Ghi nhận sự kiện đồng bộ Firestore vào Room
     */
    fun logSyncEvent(success: Boolean, count: Int, isIncremental: Boolean, errorMsg: String? = null) {
        try {
            val bundle = Bundle().apply {
                putBoolean("sync_success", success)
                putInt("items_synced", count)
                putBoolean("is_incremental", isIncremental)
                errorMsg?.let { putString("error_message", it.take(100)) }
            }
            firebaseAnalytics?.logEvent("firestore_sync_completed", bundle)
            Log.d(TAG, "SyncEvent logged: success=$success, count=$count, incremental=$isIncremental")
        } catch (_: Exception) {}
    }

    /**
     * Ghi nhận sự kiện quay vòng quay may mắn
     */
    fun logSpinWheel(prizeText: String) {
        try {
            val bundle = Bundle().apply {
                putString("prize_won", prizeText)
                putLong("timestamp", System.currentTimeMillis())
            }
            firebaseAnalytics?.logEvent("lucky_wheel_spin", bundle)
            Log.d(TAG, "SpinWheel logged: prize=$prizeText")
        } catch (_: Exception) {}
    }

    /**
     * Ghi nhận sự kiện người dùng bấm vào các tính năng chính
     */
    fun logFeatureClick(featureName: String) {
        try {
            val bundle = Bundle().apply {
                putString("feature_name", featureName)
            }
            firebaseAnalytics?.logEvent("feature_card_clicked", bundle)
        } catch (_: Exception) {}
    }

    /**
     * Ghi nhận doanh thu từng lượt hiển thị quảng cáo (ILRD) và mạng đấu giá thắng thầu.
     * Dùng tên sự kiện riêng `ad_paid_impression` để không đếm trùng với `ad_impression` tự động
     * khi AdMob liên kết với Firebase.
     */
    fun logAdPaidImpression(
        format: String,
        placement: String,
        adUnitId: String,
        adSourceName: String,
        adSourceId: String,
        adSourceInstance: String,
        adapterKey: String,
        currencyCode: String,
        valueAmount: Double,
        valueMicros: Long,
        precision: String
    ) {
        try {
            val bundle = Bundle().apply {
                putString(FirebaseAnalytics.Param.CURRENCY, currencyCode)
                putDouble(FirebaseAnalytics.Param.VALUE, valueAmount)
                putLong("value_micros", valueMicros)
                putString("precision", precision)
                putString("ad_format", format)
                putString("placement", placement)
                putString("ad_unit_id", adUnitId)
                putString("ad_source", adSourceName)
                putString("ad_source_id", adSourceId)
                putString("ad_source_instance", adSourceInstance)
                putString("adapter", adapterKey)
            }
            firebaseAnalytics?.logEvent("ad_paid_impression", bundle)
        } catch (_: Exception) {}
    }

    /**
     * Ghi nhận sự kiện tùy chỉnh
     */
    fun logEvent(eventName: String, params: Bundle? = null) {
        try {
            firebaseAnalytics?.logEvent(eventName, params)
        } catch (_: Exception) {}
    }
}
