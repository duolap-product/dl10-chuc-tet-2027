package online.duolap.tetviet.game.xo.ai

import online.duolap.tetviet.game.xo.engine.XoEngine
import kotlin.random.Random

enum class XoDifficulty { EASY, MEDIUM, HARD }

/**
 * Máy chơi cờ X-O cho bên [mark].
 * - Dễ: đi ngẫu nhiên, nhưng 50% thấy được nước thắng ngay.
 * - Vừa: thắng được thì thắng, phải chặn thì chặn, còn lại ưu tiên giữa/góc có chút ngẫu nhiên.
 * - Khó: minimax đầy đủ, không bao giờ thua (người chơi giỏi nhất cũng chỉ hoà).
 */
class XoBot(private val mark: Int, private val difficulty: XoDifficulty, private val random: Random = Random.Default) {

    fun chooseMove(board: IntArray): Int {
        val empty = XoEngine.emptyCells(board)
        require(empty.isNotEmpty()) { "Bàn cờ đã đầy" }
        return when (difficulty) {
            XoDifficulty.EASY -> {
                if (random.nextFloat() < 0.5f) findWinning(board, mark)?.let { return it }
                empty[random.nextInt(empty.size)]
            }
            XoDifficulty.MEDIUM -> {
                findWinning(board, mark)
                    ?: findWinning(board, XoEngine.other(mark))
                    ?: preferred(board, empty)
            }
            XoDifficulty.HARD -> bestMove(board)
        }
    }

    private fun findWinning(board: IntArray, who: Int): Int? = XoEngine.emptyCells(board).firstOrNull { c ->
        board[c] = who
        val win = XoEngine.winningLine(board) != null
        board[c] = XoEngine.EMPTY
        win
    }

    private fun preferred(board: IntArray, empty: List<Int>): Int {
        if (board[4] == XoEngine.EMPTY && random.nextFloat() < 0.7f) return 4
        val corners = listOf(0, 2, 6, 8).filter { board[it] == XoEngine.EMPTY }
        if (corners.isNotEmpty() && random.nextFloat() < 0.6f) return corners[random.nextInt(corners.size)]
        return empty[random.nextInt(empty.size)]
    }

    /** Minimax: chọn ngẫu nhiên trong các nước tốt nhất để ván không lặp lại y hệt. */
    private fun bestMove(board: IntArray): Int {
        val scored = XoEngine.emptyCells(board).map { c ->
            board[c] = mark
            val score = minimax(board, XoEngine.other(mark), depth = 1)
            board[c] = XoEngine.EMPTY
            c to score
        }
        val best = scored.maxOf { it.second }
        val candidates = scored.filter { it.second == best }.map { it.first }
        return candidates[random.nextInt(candidates.size)]
    }

    private fun minimax(board: IntArray, turn: Int, depth: Int): Int {
        XoEngine.winningLine(board)?.let { line ->
            return if (board[line[0]] == mark) 10 - depth else depth - 10
        }
        val empty = XoEngine.emptyCells(board)
        if (empty.isEmpty()) return 0
        var best = if (turn == mark) Int.MIN_VALUE else Int.MAX_VALUE
        for (c in empty) {
            board[c] = turn
            val s = minimax(board, XoEngine.other(turn), depth + 1)
            board[c] = XoEngine.EMPTY
            best = if (turn == mark) maxOf(best, s) else minOf(best, s)
        }
        return best
    }
}
