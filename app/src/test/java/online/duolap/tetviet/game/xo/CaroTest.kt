package online.duolap.tetviet.game.xo

import online.duolap.tetviet.game.xo.ai.CaroBot
import online.duolap.tetviet.game.xo.ai.XoDifficulty
import online.duolap.tetviet.game.xo.engine.XoEngine
import online.duolap.tetviet.game.xo.engine.XoEngine.O
import online.duolap.tetviet.game.xo.engine.XoEngine.X
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class CaroTest {
    private val n = XoEngine.SIZE_CARO
    private fun cell(r: Int, c: Int) = r * n + c
    private fun board(vararg stones: Triple<Int, Int, Int>) = IntArray(n * n).also { b -> stones.forEach { (r, c, m) -> b[cell(r, c)] = m } }
    private fun row(r: Int, cols: IntRange, m: Int) = cols.map { Triple(r, it, m) }.toTypedArray()

    @Test
    fun fiveInARowWins() {
        val b = board(*row(5, 2..6, X))
        val line = XoEngine.winningLineThrough(b, n, cell(5, 4))
        assertNotNull(line)
        assertEquals(5, line!!.size)
        assertEquals(cell(5, 2), line.first())
        assertEquals(cell(5, 6), line.last())
    }

    @Test
    fun fourIsNotAWin() {
        assertNull(XoEngine.winningLineThrough(board(*row(5, 2..5, X)), n, cell(5, 3)))
    }

    @Test
    fun blockedOnBothEndsDoesNotWin() {
        val b = board(*row(5, 2..6, X), Triple(5, 1, O), Triple(5, 7, O))
        assertNull(XoEngine.winningLineThrough(b, n, cell(5, 4)))
        // Chặn một đầu vẫn thắng
        val one = board(*row(5, 2..6, X), Triple(5, 1, O))
        assertNotNull(XoEngine.winningLineThrough(one, n, cell(5, 4)))
    }

    @Test
    fun boardEdgeIsNotABlock() {
        val b = board(*row(0, 0..4, X), Triple(0, 5, O))
        assertNotNull(XoEngine.winningLineThrough(b, n, cell(0, 2)))
    }

    @Test
    fun overlineAndDiagonalsWin() {
        assertNotNull(XoEngine.winningLineThrough(board(*row(3, 1..6, O)), n, cell(3, 1)))
        val anti = board(*(0..4).map { Triple(2 + it, 9 - it, X) }.toTypedArray())
        assertNotNull(XoEngine.winningLine(anti, n))
    }

    @Test
    fun playDetectsWinAndFromBoardRebuilds() {
        val s = XoEngine.newGame(size = n)
        val moves = listOf(cell(6, 2), cell(0, 0), cell(6, 3), cell(0, 11), cell(6, 4), cell(11, 0), cell(6, 5), cell(11, 11), cell(6, 6))
        moves.forEach { XoEngine.play(s, it) }
        assertEquals(X, s.winner)
        val rebuilt = XoEngine.fromBoard(s.board, O)
        assertEquals(n, rebuilt.size)
        assertEquals(X, rebuilt.winner)
    }

    @Test
    fun botTakesTheWin() {
        val b = board(*row(4, 3..6, O), Triple(0, 0, X), Triple(0, 2, X), Triple(11, 11, X), Triple(11, 9, X))
        for (d in XoDifficulty.entries) {
            val move = CaroBot(O, d, n, Random(1)).chooseMove(b)
            assertTrue("$d phải thắng", move == cell(4, 2) || move == cell(4, 7))
        }
    }

    @Test
    fun botBlocksAFour() {
        val b = board(*row(7, 3..6, X), Triple(7, 2, O), Triple(0, 0, O), Triple(11, 11, O))
        for (d in XoDifficulty.entries) {
            assertEquals("$d phải chặn", cell(7, 7), CaroBot(O, d, n, Random(2)).chooseMove(b))
        }
    }

    @Test
    fun hardAndMediumBlockAnOpenThree() {
        // X có 3 mở ở hàng 6 (cột 4..6): phải chặn một đầu (cột 3 hoặc 7)
        val b = board(*row(6, 4..6, X), Triple(2, 2, O), Triple(9, 9, O))
        for (d in listOf(XoDifficulty.MEDIUM, XoDifficulty.HARD)) {
            val m = CaroBot(O, d, n, Random(3)).chooseMove(b)
            assertTrue("$d phải chặn 3 mở, đi $m", m == cell(6, 3) || m == cell(6, 7) || m == cell(6, 2) || m == cell(6, 8))
        }
    }

    /** Máy Khó thắng rõ máy Vừa, và mỗi nước đi đủ nhanh (điện thoại chậm hơn máy tính vài lần). */
    @Test
    fun hardBeatsMediumAndIsFast() {
        var hardWins = 0
        var mediumWins = 0
        var slowest = 0L
        repeat(10) { g ->
            val hardMark = if (g % 2 == 0) X else O
            val hard = CaroBot(hardMark, XoDifficulty.HARD, n, Random(100 + g))
            val medium = CaroBot(XoEngine.other(hardMark), XoDifficulty.MEDIUM, n, Random(200 + g))
            val s = XoEngine.newGame(size = n)
            while (!s.isOver) {
                val bot = if (s.currentTurn == hardMark) hard else medium
                val t0 = System.nanoTime()
                val m = bot.chooseMove(s.board.copyOf())
                if (bot === hard) slowest = maxOf(slowest, (System.nanoTime() - t0) / 1_000_000)
                XoEngine.play(s, m)
            }
            when (s.winner) { hardMark -> hardWins++; XoEngine.EMPTY -> Unit; else -> mediumWins++ }
        }
        println("Caro: Khó thắng $hardWins, Vừa thắng $mediumWins / 10 ván; nước chậm nhất của máy Khó ${slowest} ms")
        // Đo khi chọn HARD_DEPTH = 5, HARD_WIDTH = 10: Khó thắng 7, Vừa 0, hoà 3 (sâu 4 chỉ thắng 1/10)
        assertTrue("Khó $hardWins – Vừa $mediumWins", hardWins >= 5 && mediumWins <= 2)
        assertTrue("máy Khó nghĩ quá lâu: $slowest ms", slowest < 1500)
    }
}
