package online.duolap.tetviet.data.auth

import android.util.Log
import com.google.android.gms.tasks.Task
import com.google.firebase.auth.AuthResult
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Đăng nhập ẩn danh Firebase, dùng chung cho Cây Điều Ước và cờ X-O online.
 *
 * Chỉ một yêu cầu đăng nhập chạy tại một thời điểm, để một máy không sinh ra nhiều tài khoản ẩn danh.
 * Hết thời gian chờ thì trả null nhưng KHÔNG huỷ yêu cầu: nó chạy tiếp trong nền (mạng chậm, IPv6 hỏng...),
 * ai cần biết lúc đăng nhập xong thì dùng [addListener].
 */
object AnonymousAuth {
    private const val TAG = "AnonymousAuth"

    val auth: FirebaseAuth? by lazy { runCatching { FirebaseAuth.getInstance() }.getOrNull() }

    @Volatile
    private var signInTask: Task<AuthResult>? = null

    val currentUid: String? get() = auth?.currentUser?.uid

    suspend fun ensureUid(timeoutMs: Long = 20_000L): String? {
        val a = auth ?: return null
        a.currentUser?.uid?.let { return it }
        val task = synchronized(this) {
            signInTask?.takeIf { !it.isComplete } ?: a.signInAnonymously().also { signInTask = it }
        }
        return withTimeoutOrNull(timeoutMs) {
            runCatching { task.await().user?.uid }
                .onFailure { Log.w(TAG, "Anonymous sign-in failed", it) }
                .getOrNull()
        }.also { if (it == null) Log.w(TAG, "Anonymous sign-in still pending") }
    }

    fun addListener(onSignedIn: () -> Unit) {
        auth?.addAuthStateListener { if (it.currentUser != null) onSignedIn() }
    }
}
