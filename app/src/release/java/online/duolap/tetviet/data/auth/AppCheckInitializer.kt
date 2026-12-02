package online.duolap.tetviet.data.auth

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory

/**
 * Cài đặt Firebase App Check Play Integrity cho bản release để bảo vệ hạn mức Firebase AI Logic.
 */
object AppCheckInitializer {
    fun init(context: Context) {
        runCatching {
            FirebaseApp.initializeApp(context)
            FirebaseAppCheck.getInstance()
                .installAppCheckProviderFactory(PlayIntegrityAppCheckProviderFactory.getInstance())
        }.onFailure { err ->
            Log.w("AppCheckInitializer", "Không thể khởi tạo App Check Play Integrity: ${err.message}")
        }
    }
}
