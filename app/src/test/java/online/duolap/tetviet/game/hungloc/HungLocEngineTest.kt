package online.duolap.tetviet.game.hungloc

import online.duolap.tetviet.game.hungloc.engine.FallingItemType
import online.duolap.tetviet.game.hungloc.engine.FallingObject
import online.duolap.tetviet.game.hungloc.engine.HungLocEngine
import online.duolap.tetviet.game.hungloc.engine.HungLocEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HungLocEngineTest {

    @Test
    fun `catching good items builds combo multiplier up to x5 and grants xu`() {
        val state = HungLocEngine.newGame(seed = 1L, worldWidth = 360f, worldHeight = 640f)
        val basketY = HungLocEngine.catcherY(state)

        // Hứng liên tiếp 22 vật phẩm để lên Combo x5
        repeat(22) { idx ->
            val type = if (idx % 2 == 0) FallingItemType.LIXI else FallingItemType.GOLD
            state.items += FallingObject(
                id = idx.toLong() + 100L,
                type = type,
                x = state.playerX,
                y = basketY,
                vy = 100f
            )
            HungLocEngine.step(state, 16L)
        }

        assertEquals(22, state.combo)
        assertEquals(5, state.comboMultiplier)
        assertTrue(state.score > 2200)
        assertTrue(state.xu >= 11)
        assertFalse(state.isOver)
    }

    @Test
    fun `missing good item resets combo and emits ComboLost`() {
        val state = HungLocEngine.newGame(seed = 2L, worldWidth = 360f, worldHeight = 640f)
        state.combo = 4
        state.items += FallingObject(
            id = 1L,
            type = FallingItemType.BANH_CHUNG,
            x = 20f,
            y = HungLocEngine.catcherY(state) + 90f,
            vy = 300f
        )

        val events = HungLocEngine.step(state, 32L)
        assertEquals(0, state.combo)
        assertTrue(events.any { it is HungLocEvent.ComboLost && it.previousCombo == 4 })
        assertEquals(HungLocEngine.MAX_LIVES, state.lives)
    }

    @Test
    fun `shield absorbs firecracker hit without losing life`() {
        val state = HungLocEngine.newGame(seed = 3L, useShield = true)
        state.items += FallingObject(
            id = 1L,
            type = FallingItemType.PHAO,
            x = state.playerX,
            y = HungLocEngine.catcherY(state),
            vy = 100f
        )

        val events = HungLocEngine.step(state, 16L)
        assertEquals(HungLocEngine.MAX_LIVES, state.lives)
        assertEquals(0, state.shieldCharges)
        assertTrue(events.any { it is HungLocEvent.HitFirecracker && it.shieldAbsorbed })
        assertFalse(state.isOver)
    }

    @Test
    fun `three firecracker hits end game and revive restores one life safely`() {
        val state = HungLocEngine.newGame(seed = 4L)
        val y = HungLocEngine.catcherY(state)

        repeat(3) { idx ->
            state.invincibleSec = 0f
            state.items += FallingObject(
                id = idx + 1L,
                type = FallingItemType.PHAO,
                x = state.playerX,
                y = y,
                vy = 100f
            )
            HungLocEngine.step(state, 16L)
        }

        assertTrue(state.isOver)
        assertEquals(0, state.lives)

        // Thêm 1 pháo đang rơi trên màn để kiểm tra revive có dọn sạch không
        state.items += FallingObject(99L, FallingItemType.PHAO, 100f, 200f, 200f)
        assertTrue(HungLocEngine.revive(state))
        assertFalse(state.isOver)
        assertEquals(1, state.lives)
        assertTrue(state.items.none { it.type.isHazard })
    }

    @Test
    fun `dodging firecracker increments dodged count and adds bonus points`() {
        val state = HungLocEngine.newGame(seed = 5L)
        state.items += FallingObject(
            id = 1L,
            type = FallingItemType.PHAO,
            x = 20f,
            y = HungLocEngine.catcherY(state) + 90f,
            vy = 300f
        )

        val events = HungLocEngine.step(state, 32L)
        assertEquals(1, state.dodgedFirecrackers)
        assertEquals(HungLocEngine.DODGE_PHAO_POINTS, state.score)
        assertTrue(events.any { it is HungLocEvent.DodgedFirecracker })
    }

    @Test
    fun `xu earned in one run never exceeds cap`() {
        val state = HungLocEngine.newGame(seed = 6L)
        val y = HungLocEngine.catcherY(state)
        repeat(120) { idx ->
            state.items += FallingObject(
                id = idx + 1L,
                type = FallingItemType.BANH_CHUNG,
                x = state.playerX,
                y = y,
                vy = 100f
            )
            HungLocEngine.step(state, 16L)
        }
        assertEquals(HungLocEngine.MAX_XU_PER_RUN, state.xu)
    }

    @Test
    fun `simulation across 20 seeds stays stable without crashes`() {
        for (seed in 1L..20L) {
            val state = HungLocEngine.newGame(seed = seed, worldWidth = 360f, worldHeight = 720f)
            repeat(60 * 30) { stepIdx ->
                if (!state.isOver) {
                    if (stepIdx % 25 == 0) {
                        HungLocEngine.setDragPosition(state, ((stepIdx * 37) % 300 + 30).toFloat())
                    }
                    HungLocEngine.step(state, 33L)
                }
            }
            assertTrue(state.score >= 0)
            assertTrue(state.xu in 0..HungLocEngine.MAX_XU_PER_RUN)
        }
    }
}
