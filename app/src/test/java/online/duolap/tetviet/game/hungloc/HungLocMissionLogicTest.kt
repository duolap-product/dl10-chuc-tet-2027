package online.duolap.tetviet.game.hungloc

import online.duolap.tetviet.game.hungloc.engine.HungLocMission
import online.duolap.tetviet.game.hungloc.engine.HungLocMissionLogic
import online.duolap.tetviet.game.hungloc.engine.HungLocMissionSnapshot
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HungLocMissionLogicTest {

    @Test
    fun `fresh snapshot has no claimable rewards`() {
        val snap = HungLocMissionSnapshot(
            dailyGames = 0,
            dailyLixi = 0,
            dailyDodgedPhao = 0,
            dailyBestScore = 0,
            dailyClaimedIds = emptySet(),
            lifetimeBestScore = 0,
            lifetimeMaxCombo = 0,
            lifetimeTotalGold = 0,
            lifetimeClaimedIds = emptySet()
        )
        assertFalse(HungLocMissionLogic.hasClaimable(snap))
    }

    @Test
    fun `completed unclaimed mission marks hasClaimable true`() {
        val snap = HungLocMissionSnapshot(
            dailyGames = 1,
            dailyLixi = 15,
            dailyDodgedPhao = 3,
            dailyBestScore = 1200,
            dailyClaimedIds = setOf(HungLocMission.DAILY_PLAY.id),
            lifetimeBestScore = 1200,
            lifetimeMaxCombo = 6,
            lifetimeTotalGold = 20,
            lifetimeClaimedIds = emptySet()
        )
        assertTrue(HungLocMissionLogic.hasClaimable(snap))
        val evaluated = HungLocMissionLogic.evaluate(snap)
        val lixiState = evaluated.first { it.mission == HungLocMission.DAILY_LIXI }
        val playState = evaluated.first { it.mission == HungLocMission.DAILY_PLAY }
        assertTrue(lixiState.canClaim)
        assertFalse(playState.canClaim)
        assertTrue(playState.isClaimed)
    }
}
