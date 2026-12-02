package online.duolap.tetviet.data.auth

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory

/**
 * Cài đặt Firebase App Check Debug Provider cho bản debug để kiểm thử AI Logic cục bộ.
 * Cần đăng ký UUID in trong Logcat tại Firebase Console -> App Check -> Manage debug tokens
 * trước khi bật App Check enforcement.
 */
object AppCheckInitializer {
    fun init(context: Context) {
        runCatching {
            FirebaseApp.initializeApp(context)
            FirebaseAppCheck.getInstance()
                .installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
        }.onFailure { err ->
            Log.w("AppCheckInitializer", "Không thể khởi tạo App Check debug: ${err.message}")
        }
    }
}
