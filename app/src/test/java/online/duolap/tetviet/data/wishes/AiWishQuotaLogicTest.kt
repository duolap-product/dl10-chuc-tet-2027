package online.duolap.tetviet.data.wishes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiWishQuotaLogicTest {

    @Test
    fun `fresh day grants full free daily quota`() {
        val snapshot = AiWishQuotaLogic.Snapshot(dayKey = -1L, freeUsed = 0, extraTurns = 0)
        val status = AiWishQuotaLogic.statusFor(currentDayKey = 100L, snapshot = snapshot, isVip = false)

        assertEquals(AiWishQuotaLogic.FREE_DAILY_LIMIT, status.freeRemaining)
        assertEquals(0, status.extraRemaining)
        assertTrue(status.canGenerate)
    }

    @Test
    fun `consuming turns uses free quota first then extra turns`() {
        var snap = AiWishQuotaLogic.Snapshot(dayKey = 100L, freeUsed = 4, extraTurns = 2)

        snap = AiWishQuotaLogic.consumeOneTurn(100L, snap, isVip = false)
        var status = AiWishQuotaLogic.statusFor(100L, snap, isVip = false)
        assertEquals(0, status.freeRemaining)
        assertEquals(2, status.extraRemaining)
        assertTrue(status.canGenerate)

        snap = AiWishQuotaLogic.consumeOneTurn(100L, snap, isVip = false)
        snap = AiWishQuotaLogic.consumeOneTurn(100L, snap, isVip = false)
        status = AiWishQuotaLogic.statusFor(100L, snap, isVip = false)
        assertEquals(0, status.freeRemaining)
        assertEquals(0, status.extraRemaining)
        assertFalse(status.canGenerate)
    }

    @Test
    fun `new day resets free quota while preserving extra turns`() {
        val yesterday = AiWishQuotaLogic.Snapshot(dayKey = 100L, freeUsed = 5, extraTurns = 2)
        val status = AiWishQuotaLogic.statusFor(currentDayKey = 101L, snapshot = yesterday, isVip = false)

        assertEquals(AiWishQuotaLogic.FREE_DAILY_LIMIT, status.freeRemaining)
        assertEquals(2, status.extraRemaining)
        assertEquals(AiWishQuotaLogic.FREE_DAILY_LIMIT + 2, status.totalRemaining)
    }

    @Test
    fun `vip can always generate without losing turns`() {
        val empty = AiWishQuotaLogic.Snapshot(dayKey = 100L, freeUsed = 5, extraTurns = 0)
        val after = AiWishQuotaLogic.consumeOneTurn(100L, empty, isVip = true)
        val status = AiWishQuotaLogic.statusFor(100L, after, isVip = true)

        assertTrue(status.isVip)
        assertTrue(status.canGenerate)
        assertEquals(5, after.freeUsed)
    }
}
