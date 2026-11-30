package online.duolap.tetviet.game.xo.online

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import online.duolap.tetviet.game.xo.engine.XoEngine
import kotlin.random.Random

/** Một phòng cờ X-O online. Chủ phòng cầm X, khách cầm O. */
data class XoRoom(
    val roomId: String,
    /** Cỡ bàn: 3 hoặc 12 (caro). */
    val size: Int,
    val hostUid: String,
    val guestUid: String?,
    val board: IntArray,
    val turnUid: String,
    val status: String,
    /** "x" / "o" / "draw" khi ván xong, "" khi đang chơi. */
    val result: String,
    val lastMove: Int,
    val hostScore: Int,
    val guestScore: Int,
    val draws: Int,
    val round: Int,
    val hostSet: String,
    val guestSet: String?,
    val hostRematch: Boolean,
    val guestRematch: Boolean,
    val abandonedBy: String?
) {
    fun isHost(uid: String) = uid == hostUid
    fun myMark(uid: String) = if (isHost(uid)) XoEngine.X else XoEngine.O

    companion object {
        const val WAITING = "waiting"
        const val PLAYING = "playing"
        const val FINISHED = "finished"
        const val ABANDONED = "abandoned"

        fun from(doc: DocumentSnapshot): XoRoom? {
            if (!doc.exists()) return null
            @Suppress("UNCHECKED_CAST")
            val size = (doc.getLong("size") ?: XoEngine.SIZE_CLASSIC.toLong()).toInt()
                .takeIf { it == XoEngine.SIZE_CLASSIC || it == XoEngine.SIZE_CARO } ?: XoEngine.SIZE_CLASSIC
            val cells = (doc.get("board") as? List<Long>)?.map { it.toInt() }?.toIntArray() ?: IntArray(size * size)
            return XoRoom(
                roomId = doc.id,
                size = size,
                hostUid = doc.getString("hostUid") ?: return null,
                guestUid = doc.getString("guestUid"),
                board = if (cells.size == size * size) cells else IntArray(size * size),
                turnUid = doc.getString("turnUid") ?: "",
                status = doc.getString("status") ?: WAITING,
                result = doc.getString("result") ?: "",
                lastMove = (doc.getLong("lastMove") ?: -1L).toInt(),
                hostScore = (doc.getLong("hostScore") ?: 0L).toInt(),
                guestScore = (doc.getLong("guestScore") ?: 0L).toInt(),
                draws = (doc.getLong("draws") ?: 0L).toInt(),
                round = (doc.getLong("round") ?: 1L).toInt(),
                hostSet = doc.getString("hostSet") ?: "classic",
                guestSet = doc.getString("guestSet"),
                hostRematch = doc.getBoolean("hostRematch") ?: false,
                guestRematch = doc.getBoolean("guestRematch") ?: false,
                abandonedBy = doc.getString("abandonedBy")
            )
        }
    }
}

class XoRoomException(val reason: Reason) : Exception(reason.name) {
    enum class Reason { NOT_FOUND, FULL, OWN_ROOM, NOT_YOUR_TURN, CELL_TAKEN, NOT_PLAYING, NETWORK }
}

/**
 * Phòng cờ X-O trên Firestore (`xo_rooms/{mã 6 số}`), dùng uid ẩn danh. Mọi nước đi chạy trong transaction
 * nên hai người không thể đi cùng lúc. Rules: firebase/xo_rooms.rules.
 */
class XoOnlineManager {
    private val rooms by lazy { FirebaseFirestore.getInstance().collection(COLLECTION) }

    suspend fun createRoom(uid: String, pieceSet: String, size: Int): String = withContext(Dispatchers.IO) {
        val db = FirebaseFirestore.getInstance()
        repeat(5) {
            val code = Random.nextInt(100000, 999999).toString()
            val ref = rooms.document(code)
            val created = db.runTransaction { tx ->
                if (tx.get(ref).exists()) return@runTransaction false
                tx.set(
                    ref, mapOf(
                        "hostUid" to uid, "guestUid" to null, "size" to size, "board" to List(size * size) { 0 },
                        "turnUid" to uid, "status" to XoRoom.WAITING, "result" to "", "lastMove" to -1,
                        "hostScore" to 0, "guestScore" to 0, "draws" to 0, "round" to 1,
                        "hostSet" to pieceSet, "guestSet" to null,
                        "hostRematch" to false, "guestRematch" to false, "abandonedBy" to null,
                        "createdAt" to FieldValue.serverTimestamp(), "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                true
            }.await()
            if (created) return@withContext code
        }
        throw XoRoomException(XoRoomException.Reason.NETWORK)
    }

    suspend fun joinRoom(code: String, uid: String, pieceSet: String): Unit = withContext(Dispatchers.IO) {
        val ref = rooms.document(code)
        FirebaseFirestore.getInstance().runTransaction { tx ->
            val room = XoRoom.from(tx.get(ref)) ?: throw XoRoomException(XoRoomException.Reason.NOT_FOUND)
            when {
                room.hostUid == uid -> throw XoRoomException(XoRoomException.Reason.OWN_ROOM)
                room.guestUid == uid -> Unit // vào lại phòng của mình
                room.status != XoRoom.WAITING || room.guestUid != null -> throw XoRoomException(XoRoomException.Reason.FULL)
                else -> tx.update(
                    ref, mapOf(
                        "guestUid" to uid, "guestSet" to pieceSet, "status" to XoRoom.PLAYING,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            null
        }.await()
    }

    suspend fun makeMove(code: String, uid: String, cell: Int): Unit = withContext(Dispatchers.IO) {
        val ref = rooms.document(code)
        FirebaseFirestore.getInstance().runTransaction { tx ->
            val room = XoRoom.from(tx.get(ref)) ?: throw XoRoomException(XoRoomException.Reason.NOT_FOUND)
            if (room.status != XoRoom.PLAYING) throw XoRoomException(XoRoomException.Reason.NOT_PLAYING)
            if (room.turnUid != uid) throw XoRoomException(XoRoomException.Reason.NOT_YOUR_TURN)
            if (cell !in room.board.indices || room.board[cell] != XoEngine.EMPTY) throw XoRoomException(XoRoomException.Reason.CELL_TAKEN)
            val board = room.board.copyOf()
            board[cell] = room.myMark(uid)
            val state = XoEngine.fromBoard(board, room.myMark(uid))
            val update = mutableMapOf<String, Any?>(
                "board" to board.toList(), "lastMove" to cell, "updatedAt" to FieldValue.serverTimestamp()
            )
            when {
                state.winner != XoEngine.EMPTY -> {
                    update["status"] = XoRoom.FINISHED
                    update["result"] = if (state.winner == XoEngine.X) "x" else "o"
                    if (state.winner == XoEngine.X) update["hostScore"] = room.hostScore + 1
                    else update["guestScore"] = room.guestScore + 1
                }
                state.isDraw -> {
                    update["status"] = XoRoom.FINISHED
                    update["result"] = "draw"
                    update["draws"] = room.draws + 1
                }
                else -> update["turnUid"] = if (room.isHost(uid)) room.guestUid else room.hostUid
            }
            tx.update(ref, update)
            null
        }.await()
    }

    /** Muốn chơi ván nữa; khi cả hai cùng muốn thì bắt đầu ván mới, người đi trước đổi luân phiên. */
    suspend fun requestRematch(code: String, uid: String): Unit = withContext(Dispatchers.IO) {
        val ref = rooms.document(code)
        FirebaseFirestore.getInstance().runTransaction { tx ->
            val room = XoRoom.from(tx.get(ref)) ?: throw XoRoomException(XoRoomException.Reason.NOT_FOUND)
            if (room.status != XoRoom.FINISHED) return@runTransaction null
            val host = room.isHost(uid)
            val hostWants = room.hostRematch || host
            val guestWants = room.guestRematch || !host
            if (hostWants && guestWants) {
                val nextRound = room.round + 1
                tx.update(
                    ref, mapOf(
                        "board" to List(room.size * room.size) { 0 }, "status" to XoRoom.PLAYING, "result" to "", "lastMove" to -1,
                        "round" to nextRound,
                        // Ván lẻ chủ phòng đi trước, ván chẵn khách đi trước
                        "turnUid" to if (nextRound % 2 == 1) room.hostUid else room.guestUid,
                        "hostRematch" to false, "guestRematch" to false,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                tx.update(ref, if (host) "hostRematch" else "guestRematch", true)
            }
            null
        }.await()
    }

    /** Rời phòng: phòng chưa có khách thì xoá; đang chơi thì xử thua người rời. */
    suspend fun leave(code: String, uid: String) = withContext(Dispatchers.IO) {
        runCatching {
            val ref = rooms.document(code)
            val room = XoRoom.from(ref.get().await()) ?: return@runCatching
            when {
                room.status == XoRoom.WAITING && room.isHost(uid) -> ref.delete().await()
                room.status == XoRoom.PLAYING || room.status == XoRoom.FINISHED -> ref.update(
                    mapOf("status" to XoRoom.ABANDONED, "abandonedBy" to uid, "updatedAt" to FieldValue.serverTimestamp())
                ).await()
                else -> Unit
            }
        }
    }

    fun listen(code: String, onUpdate: (XoRoom?) -> Unit, onError: (Exception) -> Unit): ListenerRegistration =
        rooms.document(code).addSnapshotListener { snap, err ->
            if (err != null) onError(err) else onUpdate(snap?.let { XoRoom.from(it) })
        }

    companion object {
        const val COLLECTION = "xo_rooms"
    }
}
