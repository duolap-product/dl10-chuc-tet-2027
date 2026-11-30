package online.duolap.tetviet.game.xo.ai

import online.duolap.tetviet.game.xo.engine.XoEngine
import kotlin.random.Random

/**
 * Máy chơi caro 5 quân (bàn 12×12) cho bên [mark].
 *
 * Bàn lớn không duyệt hết được như 3×3, nên máy chấm điểm theo "cửa sổ 5 ô": mọi đoạn 5 ô liên tiếp không có
 * quân đối thủ là một khả năng thắng, càng nhiều quân mình trong đó càng nguy hiểm (bắt được cả thế có khoảng
 * trống như XX_XX). Chỉ xét các ô trong bán kính 2 quanh quân đã đánh.
 * - Dễ: thắng / chặn nước thắng ngay, còn lại chọn ngẫu nhiên trong vài nước khá.
 * - Vừa: chấm điểm tấn công + phòng thủ cho từng ô, nhìn 1 nước.
 * - Khó: nước bắt buộc (thắng ngay, chặn 4), rồi alpha-beta sâu [HARD_DEPTH] nước trên [HARD_WIDTH] ô tốt nhất.
 */
class CaroBot(
    private val mark: Int,
    private val difficulty: XoDifficulty,
    private val size: Int = XoEngine.SIZE_CARO,
    private val random: Random = Random.Default
) {
    private val opp = XoEngine.other(mark)

    /** Mọi cửa sổ 5 ô (theo 4 hướng), tính sẵn một lần. */
    private val windows: List<IntArray> = buildWindows()

    /** Các cửa sổ chứa mỗi ô, để chấm điểm một ô nhanh. */
    private val windowsOfCell: Array<IntArray> = Array(size * size) { cell ->
        windows.indices.filter { cell in windows[it] }.toIntArray()
    }

    fun chooseMove(board: IntArray): Int {
        require(board.size == size * size)
        val empty = XoEngine.emptyCells(board)
        require(empty.isNotEmpty()) { "Bàn cờ đã đầy" }
        if (empty.size == board.size) return centerish()

        // Nước bắt buộc ở mọi mức: thắng ngay được thì thắng, đối thủ sắp thắng thì chặn
        findWinning(board, mark)?.let { return it }
        findWinning(board, opp)?.let { return it }

        val candidates = candidates(board)
        return when (difficulty) {
            XoDifficulty.EASY -> {
                val ranked = candidates.sortedByDescending { cellScore(board, it, defenseWeight = 0.6) }
                ranked[random.nextInt(minOf(6, ranked.size))]
            }
            XoDifficulty.MEDIUM -> pickBest(candidates) { cellScore(board, it, defenseWeight = 0.9) }
            XoDifficulty.HARD -> hardMove(board, candidates)
        }
    }

    // --- Chấm điểm --------------------------------------------------------------------------------

    /** Điểm một ô = lợi khi mình đánh vào (tấn công) + lợi khi chặn đối thủ ở đó (phòng thủ). */
    private fun cellScore(board: IntArray, cell: Int, defenseWeight: Double): Double {
        var attack = 0.0
        var defense = 0.0
        for (w in windowsOfCell[cell]) {
            var mine = 0
            var theirs = 0
            for (c in windows[w]) when (board[c]) { mark -> mine++; opp -> theirs++ }
            if (theirs == 0) attack += WEIGHTS[mine + 1]
            if (mine == 0) defense += WEIGHTS[theirs + 1]
        }
        return attack + defense * defenseWeight
    }

    /** Điểm cả bàn theo góc nhìn của máy. */
    private fun evaluate(board: IntArray): Double {
        var score = 0.0
        for (w in windows) {
            var mine = 0
            var theirs = 0
            for (c in w) when (board[c]) { mark -> mine++; opp -> theirs++ }
            if (theirs == 0 && mine > 0) score += WEIGHTS[mine]
            else if (mine == 0 && theirs > 0) score -= WEIGHTS[theirs] * 1.15
        }
        return score
    }

    // --- Mức Khó: alpha-beta ------------------------------------------------------------------

    private fun hardMove(board: IntArray, candidates: List<Int>): Int {
        // Chặn trước thế "4 mở" / "3 mở" mạnh của đối thủ thông qua tìm kiếm; sắp xếp nước để cắt tỉa tốt
        val ordered = candidates.sortedByDescending { cellScore(board, it, 1.0) }.take(HARD_WIDTH)
        var best = ordered.first()
        var bestScore = Double.NEGATIVE_INFINITY
        var alpha = Double.NEGATIVE_INFINITY
        val b = board.copyOf()
        for (cell in ordered) {
            b[cell] = mark
            val s = if (XoEngine.winningLineThrough(b, size, cell) != null) WIN
            else alphaBeta(b, HARD_DEPTH - 1, alpha, Double.POSITIVE_INFINITY, maximizing = false)
            b[cell] = XoEngine.EMPTY
            // Nhiễu rất nhỏ để các ván không giống hệt nhau
            val noisy = s + random.nextDouble() * 0.5
            if (noisy > bestScore) { bestScore = noisy; best = cell }
            alpha = maxOf(alpha, s)
        }
        return best
    }

    private fun alphaBeta(b: IntArray, depth: Int, alphaIn: Double, betaIn: Double, maximizing: Boolean): Double {
        if (depth == 0) return evaluate(b)
        val who = if (maximizing) mark else opp
        val moves = candidates(b).sortedByDescending { cellScoreFor(b, it, who) }.take(HARD_WIDTH)
        if (moves.isEmpty()) return 0.0
        var alpha = alphaIn
        var beta = betaIn
        if (maximizing) {
            var v = Double.NEGATIVE_INFINITY
            for (cell in moves) {
                b[cell] = who
                val s = if (XoEngine.winningLineThrough(b, size, cell) != null) WIN - (HARD_DEPTH - depth)
                else alphaBeta(b, depth - 1, alpha, beta, false)
                b[cell] = XoEngine.EMPTY
                v = maxOf(v, s); alpha = maxOf(alpha, v)
                if (alpha >= beta) break
            }
            return v
        } else {
            var v = Double.POSITIVE_INFINITY
            for (cell in moves) {
                b[cell] = who
                val s = if (XoEngine.winningLineThrough(b, size, cell) != null) -WIN + (HARD_DEPTH - depth)
                else alphaBeta(b, depth - 1, alpha, beta, true)
                b[cell] = XoEngine.EMPTY
                v = minOf(v, s); beta = minOf(beta, v)
                if (alpha >= beta) break
            }
            return v
        }
    }

    /** Điểm một ô khi bên [who] sắp đi (dùng để sắp xếp nước trong tìm kiếm). */
    private fun cellScoreFor(board: IntArray, cell: Int, who: Int): Double {
        val other = XoEngine.other(who)
        var attack = 0.0
        var defense = 0.0
        for (w in windowsOfCell[cell]) {
            var mine = 0
            var theirs = 0
            for (c in windows[w]) { val v = board[c]; if (v == who) mine++ else if (v == other) theirs++ }
            if (theirs == 0) attack += WEIGHTS[mine + 1]
            if (mine == 0) defense += WEIGHTS[theirs + 1]
        }
        return attack + defense
    }

    // --- Tiện ích --------------------------------------------------------------------------------

    private fun findWinning(board: IntArray, who: Int): Int? {
        val b = board.copyOf()
        for (cell in candidates(board)) {
            b[cell] = who
            val win = XoEngine.winningLineThrough(b, size, cell) != null
            b[cell] = XoEngine.EMPTY
            if (win) return cell
        }
        return null
    }

    /** Ô trống trong bán kính 2 quanh quân đã đánh. */
    private fun candidates(board: IntArray): List<Int> {
        val out = ArrayList<Int>()
        for (cell in board.indices) {
            if (board[cell] != XoEngine.EMPTY) continue
            val r = cell / size
            val c = cell % size
            var near = false
            loop@ for (dr in -2..2) for (dc in -2..2) {
                val rr = r + dr
                val cc = c + dc
                if (rr in 0 until size && cc in 0 until size && board[rr * size + cc] != XoEngine.EMPTY) { near = true; break@loop }
            }
            if (near) out += cell
        }
        return if (out.isEmpty()) XoEngine.emptyCells(board) else out
    }

    private inline fun pickBest(cells: List<Int>, score: (Int) -> Double): Int {
        var best = cells.first()
        var bestScore = Double.NEGATIVE_INFINITY
        for (c in cells) {
            val s = score(c) + random.nextDouble() * 0.5
            if (s > bestScore) { bestScore = s; best = c }
        }
        return best
    }

    private fun centerish(): Int {
        val mid = size / 2
        val r = mid - random.nextInt(2)
        val c = mid - random.nextInt(2)
        return r * size + c
    }

    private fun buildWindows(): List<IntArray> {
        val out = ArrayList<IntArray>()
        val dirs = arrayOf(intArrayOf(0, 1), intArrayOf(1, 0), intArrayOf(1, 1), intArrayOf(1, -1))
        for (r in 0 until size) for (c in 0 until size) for ((dr, dc) in dirs) {
            val er = r + dr * 4
            val ec = c + dc * 4
            if (er !in 0 until size || ec !in 0 until size) continue
            out += IntArray(5) { k -> (r + dr * k) * size + (c + dc * k) }
        }
        return out
    }

    private companion object {
        /** Điểm cửa sổ theo số quân của một bên (0..5). */
        val WEIGHTS = doubleArrayOf(0.0, 1.0, 12.0, 160.0, 2_400.0, 100_000.0, 100_000.0)
        const val WIN = 1e9
        /** Sâu 5, rộng 10: thắng máy Vừa 7/10 ván, ~260 ms/nước trên JVM (sâu 4 chỉ thắng 1/10). */
        const val HARD_DEPTH = 5
        const val HARD_WIDTH = 10
    }
}
