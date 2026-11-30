package online.duolap.tetviet.game.xo

import online.duolap.tetviet.game.xo.ai.XoBot
import online.duolap.tetviet.game.xo.ai.XoDifficulty
import online.duolap.tetviet.game.xo.engine.XoEngine
import online.duolap.tetviet.game.xo.engine.XoEngine.O
import online.duolap.tetviet.game.xo.engine.XoEngine.X
import online.duolap.tetviet.game.xo.engine.XoRewards
import online.duolap.tetviet.game.xo.engine.XoState
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class XoEngineTest {

    private fun playAll(vararg cells: Int): XoState = XoEngine.newGame().also { s -> cells.forEach { XoEngine.play(s, it) } }

    @Test
    fun rowWinIsDetected() {
        val s = playAll(0, 3, 1, 4, 2) // X: 0 1 2
        assertEquals(X, s.winner)
        assertArrayEquals(intArrayOf(0, 1, 2), s.winLine)
        assertTrue(s.isOver)
    }

    @Test
    fun diagonalWinForO() {
        val s = playAll(0, 2, 1, 4, 8, 6) // O: 2 4 6
        assertEquals(O, s.winner)
        assertArrayEquals(intArrayOf(2, 4, 6), s.winLine)
    }

    @Test
    fun drawWhenBoardFull() {
        val s = playAll(0, 1, 2, 4, 3, 5, 7, 6, 8)
        assertTrue(s.isDraw)
        assertEquals(XoEngine.EMPTY, s.winner)
    }

    @Test
    fun illegalMovesAreRejected() {
        val s = playAll(4)
        assertFalse(XoEngine.play(s, 4))
        assertFalse(XoEngine.play(s, 9))
        assertEquals(O, s.currentTurn)
        val over = playAll(0, 3, 1, 4, 2)
        assertFalse(XoEngine.play(over, 8))
    }

    @Test
    fun turnsAlternate() {
        val s = playAll(0)
        assertEquals(O, s.currentTurn)
        XoEngine.play(s, 1)
        assertEquals(X, s.currentTurn)
    }

    /** Duyệt mọi cách đi của người chơi: máy Khó (đi sau hoặc đi trước) không bao giờ thua. */
    @Test
    fun hardBotNeverLoses() {
        for (botMark in listOf(O, X)) {
            val bot = XoBot(botMark, XoDifficulty.HARD, Random(1))
            fun explore(s: XoState) {
                if (s.isOver) {
                    assertNotEquals("máy Khó ($botMark) bị thua: ${s.moves}", XoEngine.other(botMark), s.winner)
                    return
                }
                if (s.currentTurn == botMark) {
                    val c = s.copy()
                    XoEngine.play(c, bot.chooseMove(c.board))
                    explore(c)
                } else {
                    for (cell in XoEngine.emptyCells(s.board)) {
                        val c = s.copy()
                        XoEngine.play(c, cell)
                        explore(c)
                    }
                }
            }
            explore(XoEngine.newGame())
        }
    }

    @Test
    fun mediumBotWinsOrBlocksImmediately() {
        val bot = XoBot(O, XoDifficulty.MEDIUM, Random(2))
        // O có 2 quân 3,4: phải đánh 5 để thắng (dù X cũng đang dọa 0 1 2)
        val win = intArrayOf(X, X, 0, O, O, 0, X, 0, 0)
        assertEquals(5, bot.chooseMove(win))
        // X dọa 0 1 _: O phải chặn ô 2
        val block = intArrayOf(X, X, 0, 0, O, 0, 0, 0, 0)
        assertEquals(2, bot.chooseMove(block))
    }

    @Test
    fun fromBoardRebuildsResult() {
        val s = XoEngine.fromBoard(intArrayOf(X, X, X, O, O, 0, 0, 0, 0), O)
        assertEquals(X, s.winner)
        assertArrayEquals(intArrayOf(0, 1, 2), s.winLine)
    }

    @Test
    fun rewards() {
        assertEquals(0, XoRewards.coins(XoRewards.Mode.LOCAL, XoDifficulty.EASY, XoRewards.Outcome.WIN))
        assertEquals(XoRewards.WIN_MEDIUM, XoRewards.coins(XoRewards.Mode.BOT, XoDifficulty.MEDIUM, XoRewards.Outcome.WIN))
        assertEquals(XoRewards.DRAW_HARD, XoRewards.coins(XoRewards.Mode.BOT, XoDifficulty.HARD, XoRewards.Outcome.DRAW))
        assertEquals(0, XoRewards.coins(XoRewards.Mode.BOT, XoDifficulty.EASY, XoRewards.Outcome.DRAW))
        assertEquals(XoRewards.WIN_ONLINE, XoRewards.coins(XoRewards.Mode.ONLINE, XoDifficulty.EASY, XoRewards.Outcome.WIN))
        // Caro 12×12
        val caro = XoEngine.SIZE_CARO
        assertEquals(XoRewards.CARO_WIN_HARD, XoRewards.coins(XoRewards.Mode.BOT, XoDifficulty.HARD, XoRewards.Outcome.WIN, caro))
        assertEquals(XoRewards.CARO_WIN_ONLINE, XoRewards.coins(XoRewards.Mode.ONLINE, XoDifficulty.EASY, XoRewards.Outcome.WIN, caro))
        assertEquals(0, XoRewards.coins(XoRewards.Mode.LOCAL, XoDifficulty.HARD, XoRewards.Outcome.WIN, caro))
        assertEquals(0, XoRewards.coins(XoRewards.Mode.BOT, XoDifficulty.HARD, XoRewards.Outcome.LOSE, caro))
    }
}
