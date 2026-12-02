package online.duolap.tetviet.game.hungloc.online

import android.util.Log
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import online.duolap.tetviet.data.auth.AnonymousAuth
import online.duolap.tetviet.widget.TetCountdown

enum class LeaderboardPeriod { TODAY, WEEKLY, ALL_TIME }

data class HungLocLeaderboardEntry(
    val rank: Int,
    val uid: String,
    val name: String,
    val skinId: String,
    val score: Int,
    val isMe: Boolean
)

data class LeaderboardLoadResult(
    val entries: List<HungLocLeaderboardEntry>,
    val myRank: Int?,
    val myScore: Int,
    val isOfflineFallback: Boolean
)

/**
 * Đồng bộ và truy vấn Bảng xếp hạng "Hứng Lộc Đón Xuân" trên Firestore (`hung_loc_leaderboard`),
 * dùng chung tài khoản ẩn danh [AnonymousAuth]. Có fallback an toàn khi mất mạng.
 */
object HungLocLeaderboardManager {

    private const val TAG = "HungLocLeaderboard"
    private const val COLLECTION = "hung_loc_leaderboard"
    private const val LIMIT_TOP = 20L
    private const val TIMEOUT_MS = 8_000L

    private val firestore: FirebaseFirestore?
        get() = runCatching { FirebaseFirestore.getInstance() }.getOrNull()

    fun currentWeekKey(dayIndex: Long = TetCountdown.dayIndex()): Long =
        (dayIndex + 3L) / 7L // Thứ Hai theo giờ VN bắt đầu tuần mới

    suspend fun submitScore(
        score: Int,
        playerName: String,
        skinId: String
    ): Boolean = withContext(Dispatchers.IO) {
        if (score <= 0) return@withContext false
        val db = firestore ?: return@withContext false
        val uid = AnonymousAuth.ensureUid() ?: return@withContext false

        val todayKey = TetCountdown.dayIndex()
        val weekKey = currentWeekKey(todayKey)
        val safeName = playerName.trim().take(24).ifEmpty { "Người chơi" }

        return@withContext runCatching {
            withTimeoutOrNull(TIMEOUT_MS) {
                val docRef = db.collection(COLLECTION).document(uid)
                db.runTransaction { tx ->
                    val snap = tx.get(docRef)
                    val prevBest = (snap.getLong("bestScore") ?: 0L).toInt()
                    val prevDailyKey = snap.getLong("dailyDayKey") ?: -1L
                    val prevDailyScore = if (prevDailyKey == todayKey) (snap.getLong("dailyScore") ?: 0L).toInt() else 0
                    val prevWeeklyKey = snap.getLong("weeklyKey") ?: -1L
                    val prevWeeklyScore = if (prevWeeklyKey == weekKey) (snap.getLong("weeklyScore") ?: 0L).toInt() else 0

                    val payload = hashMapOf(
                        "uid" to uid,
                        "name" to safeName,
                        "skinId" to skinId,
                        "bestScore" to maxOf(prevBest, score),
                        "dailyDayKey" to todayKey,
                        "dailyScore" to maxOf(prevDailyScore, score),
                        "weeklyKey" to weekKey,
                        "weeklyScore" to maxOf(prevWeeklyScore, score),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    tx.set(docRef, payload, SetOptions.merge())
                }.await()
                true
            } ?: false
        }.onFailure { err ->
            Log.w(TAG, "Không thể gửi điểm BXH: ${err.message}")
        }.getOrDefault(false)
    }

    suspend fun updateProfile(
        playerName: String,
        skinId: String,
        localBestScore: Int
    ): Boolean = withContext(Dispatchers.IO) {
        val db = firestore ?: return@withContext false
        val uid = AnonymousAuth.ensureUid() ?: return@withContext false
        val safeName = playerName.trim().take(24).ifEmpty { "Người chơi" }
        val todayKey = TetCountdown.dayIndex()
        val weekKey = currentWeekKey(todayKey)

        return@withContext runCatching {
            withTimeoutOrNull(TIMEOUT_MS) {
                val docRef = db.collection(COLLECTION).document(uid)
                db.runTransaction { tx ->
                    val snap = tx.get(docRef)
                    val prevBest = (snap.getLong("bestScore") ?: 0L).toInt()
                    val prevDailyKey = snap.getLong("dailyDayKey") ?: -1L
                    val prevDaily = if (prevDailyKey == todayKey) (snap.getLong("dailyScore") ?: 0L).toInt() else 0
                    val prevWeeklyKey = snap.getLong("weeklyKey") ?: -1L
                    val prevWeekly = if (prevWeeklyKey == weekKey) (snap.getLong("weeklyScore") ?: 0L).toInt() else 0
                    val payload = hashMapOf(
                        "uid" to uid,
                        "name" to safeName,
                        "skinId" to skinId,
                        "bestScore" to maxOf(prevBest, localBestScore),
                        "dailyDayKey" to todayKey,
                        "dailyScore" to prevDaily,
                        "weeklyKey" to weekKey,
                        "weeklyScore" to prevWeekly,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    tx.set(docRef, payload, SetOptions.merge())
                }.await()
                true
            } ?: false
        }.onFailure { err ->
            Log.w(TAG, "Không thể cập nhật tên BXH: ${err.message}")
        }.getOrDefault(false)
    }

    suspend fun fetchLeaderboard(
        period: LeaderboardPeriod,
        localBestScore: Int,
        localName: String,
        localSkinId: String
    ): LeaderboardLoadResult = withContext(Dispatchers.IO) {
        val db = firestore
        val uid = AnonymousAuth.currentUid ?: AnonymousAuth.ensureUid(timeoutMs = 3_000L)
        val todayKey = TetCountdown.dayIndex()
        val weekKey = currentWeekKey(todayKey)

        if (db == null) {
            return@withContext offlineFallback(uid, localBestScore, localName, localSkinId)
        }

        val remoteResult = runCatching {
            withTimeoutOrNull(TIMEOUT_MS) {
                val col = db.collection(COLLECTION)
                val query = when (period) {
                    LeaderboardPeriod.TODAY -> col
                        .whereEqualTo("dailyDayKey", todayKey)
                        .orderBy("dailyScore", Query.Direction.DESCENDING)
                        .limit(LIMIT_TOP)
                    LeaderboardPeriod.WEEKLY -> col
                        .whereEqualTo("weeklyKey", weekKey)
                        .orderBy("weeklyScore", Query.Direction.DESCENDING)
                        .limit(LIMIT_TOP)
                    LeaderboardPeriod.ALL_TIME -> col
                        .orderBy("bestScore", Query.Direction.DESCENDING)
                        .limit(LIMIT_TOP)
                }

                val snap = query.get().await()
                val scoreField = when (period) {
                    LeaderboardPeriod.TODAY -> "dailyScore"
                    LeaderboardPeriod.WEEKLY -> "weeklyScore"
                    LeaderboardPeriod.ALL_TIME -> "bestScore"
                }

                val list = snap.documents.mapIndexedNotNull { index, doc ->
                    val score = (doc.getLong(scoreField) ?: 0L).toInt()
                    if (score <= 0) return@mapIndexedNotNull null
                    val docUid = doc.getString("uid") ?: doc.id
                    val name = doc.getString("name").orEmpty().ifBlank { "Người chơi" }
                    val skin = doc.getString("skinId").orEmpty()
                    HungLocLeaderboardEntry(
                        rank = index + 1,
                        uid = docUid,
                        name = name,
                        skinId = skin,
                        score = score,
                        isMe = uid != null && docUid == uid
                    )
                }

                val myEntry = list.firstOrNull { it.isMe }
                val myScore = myEntry?.score ?: if (period == LeaderboardPeriod.ALL_TIME) localBestScore else 0
                LeaderboardLoadResult(
                    entries = list,
                    myRank = myEntry?.rank,
                    myScore = myScore,
                    isOfflineFallback = false
                )
            }
        }.onFailure { err ->
            Log.w(TAG, "Lỗi tải BXH (${period.name}): ${err.message}")
        }.getOrNull()

        return@withContext remoteResult ?: offlineFallback(uid, localBestScore, localName, localSkinId)
    }

    private fun offlineFallback(
        uid: String?,
        localBestScore: Int,
        localName: String,
        localSkinId: String
    ): LeaderboardLoadResult {
        val entries = if (localBestScore > 0) {
            listOf(
                HungLocLeaderboardEntry(
                    rank = 1,
                    uid = uid ?: "local",
                    name = localName.ifBlank { "Bạn" },
                    skinId = localSkinId,
                    score = localBestScore,
                    isMe = true
                )
            )
        } else {
            emptyList()
        }
        return LeaderboardLoadResult(
            entries = entries,
            myRank = if (localBestScore > 0) 1 else null,
            myScore = localBestScore,
            isOfflineFallback = true
        )
    }
}
