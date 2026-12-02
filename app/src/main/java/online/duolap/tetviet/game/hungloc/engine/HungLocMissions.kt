package online.duolap.tetviet.game.hungloc.engine

import androidx.annotation.StringRes
import online.duolap.tetviet.R

/**
 * Danh sách nhiệm vụ hằng ngày & cột mốc của "Hứng Lộc Đón Xuân" (Kotlin thuần, có unit test).
 */
enum class HungLocMission(
    val id: String,
    @param:StringRes val titleRes: Int,
    @param:StringRes val descRes: Int,
    val target: Int,
    val rewardXu: Int,
    val isDaily: Boolean
) {
    DAILY_PLAY(
        id = "daily_play_1",
        titleRes = R.string.hl_mission_daily_play_title,
        descRes = R.string.hl_mission_daily_play_desc,
        target = 1,
        rewardXu = 15,
        isDaily = true
    ),
    DAILY_LIXI(
        id = "daily_lixi_15",
        titleRes = R.string.hl_mission_daily_lixi_title,
        descRes = R.string.hl_mission_daily_lixi_desc,
        target = 15,
        rewardXu = 25,
        isDaily = true
    ),
    DAILY_DODGE(
        id = "daily_dodge_10",
        titleRes = R.string.hl_mission_daily_dodge_title,
        descRes = R.string.hl_mission_daily_dodge_desc,
        target = 10,
        rewardXu = 25,
        isDaily = true
    ),
    DAILY_SCORE(
        id = "daily_score_5000",
        titleRes = R.string.hl_mission_daily_score_title,
        descRes = R.string.hl_mission_daily_score_desc,
        target = 5000,
        rewardXu = 35,
        isDaily = true
    ),
    MILESTONE_SCORE_10K(
        id = "milestone_score_10k",
        titleRes = R.string.hl_mission_ms_score_title,
        descRes = R.string.hl_mission_ms_score_desc,
        target = 10000,
        rewardXu = 50,
        isDaily = false
    ),
    MILESTONE_COMBO_15(
        id = "milestone_combo_15",
        titleRes = R.string.hl_mission_ms_combo_title,
        descRes = R.string.hl_mission_ms_combo_desc,
        target = 15,
        rewardXu = 40,
        isDaily = false
    ),
    MILESTONE_GOLD_100(
        id = "milestone_gold_100",
        titleRes = R.string.hl_mission_ms_gold_title,
        descRes = R.string.hl_mission_ms_gold_desc,
        target = 100,
        rewardXu = 60,
        isDaily = false
    )
}

data class HungLocMissionSnapshot(
    val dailyGames: Int,
    val dailyLixi: Int,
    val dailyDodgedPhao: Int,
    val dailyBestScore: Int,
    val dailyClaimedIds: Set<String>,
    val lifetimeBestScore: Int,
    val lifetimeMaxCombo: Int,
    val lifetimeTotalGold: Int,
    val lifetimeClaimedIds: Set<String>
)

data class HungLocMissionProgress(
    val mission: HungLocMission,
    val current: Int,
    val isClaimed: Boolean
) {
    val target: Int get() = mission.target
    val isCompleted: Boolean get() = current >= target
    val canClaim: Boolean get() = isCompleted && !isClaimed
}

object HungLocMissionLogic {

    fun evaluate(snapshot: HungLocMissionSnapshot): List<HungLocMissionProgress> {
        return HungLocMission.entries.map { m ->
            val current = when (m) {
                HungLocMission.DAILY_PLAY -> snapshot.dailyGames
                HungLocMission.DAILY_LIXI -> snapshot.dailyLixi
                HungLocMission.DAILY_DODGE -> snapshot.dailyDodgedPhao
                HungLocMission.DAILY_SCORE -> snapshot.dailyBestScore
                HungLocMission.MILESTONE_SCORE_10K -> snapshot.lifetimeBestScore
                HungLocMission.MILESTONE_COMBO_15 -> snapshot.lifetimeMaxCombo
                HungLocMission.MILESTONE_GOLD_100 -> snapshot.lifetimeTotalGold
            }
            val claimed = if (m.isDaily) {
                m.id in snapshot.dailyClaimedIds
            } else {
                m.id in snapshot.lifetimeClaimedIds
            }
            HungLocMissionProgress(mission = m, current = current, isClaimed = claimed)
        }
    }

    fun hasClaimable(snapshot: HungLocMissionSnapshot): Boolean =
        evaluate(snapshot).any { it.canClaim }
}
