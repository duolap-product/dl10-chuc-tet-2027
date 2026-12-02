package online.duolap.tetviet.game.hungloc.ui

import android.app.Activity
import android.view.LayoutInflater
import android.widget.Toast
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import online.duolap.tetviet.R
import online.duolap.tetviet.analytics.AppAnalytics
import online.duolap.tetviet.data.local.BauCuaPreferences
import online.duolap.tetviet.databinding.DialogHungLocMissionsBinding
import online.duolap.tetviet.databinding.ItemHungLocMissionBinding
import online.duolap.tetviet.game.hungloc.engine.HungLocMissionLogic
import online.duolap.tetviet.game.hungloc.engine.HungLocPreferences
import online.duolap.tetviet.views.setSafeOnClickListener
import java.text.NumberFormat
import java.util.Locale

/**
 * Bảng Nhiệm vụ hằng ngày & cột mốc của "Hứng Lộc Đón Xuân": hoàn thành để nhận Xu chung.
 */
object HungLocMissionsDialog {

    fun show(
        activity: Activity,
        prefs: HungLocPreferences,
        coinPrefs: BauCuaPreferences,
        onClaimed: () -> Unit
    ) {
        AppAnalytics.logFeatureClick("hung_loc_missions_open")
        val dialog = BottomSheetDialog(activity, R.style.Theme_TetViet_BottomSheetDialog)
        val b = DialogHungLocMissionsBinding.inflate(LayoutInflater.from(activity))
        dialog.setContentView(b.root)
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.behavior.skipCollapsed = true

        val format = NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN"))

        fun render() {
            b.tvMissionsCoins.text = format.format(coinPrefs.getCoins())
            b.layoutMissionsList.removeAllViews()
            val states = HungLocMissionLogic.evaluate(prefs.getMissionSnapshot())
            val inflater = LayoutInflater.from(activity)

            states.forEach { progress ->
                val m = progress.mission
                val item = ItemHungLocMissionBinding.inflate(inflater, b.layoutMissionsList, false)
                item.tvMissionTypeBadge.setText(
                    if (m.isDaily) R.string.hl_mission_badge_daily else R.string.hl_mission_badge_milestone
                )
                item.tvMissionTitle.setText(m.titleRes)

                val clampedCurrent = progress.current.coerceAtMost(progress.target)
                val desc = activity.getString(m.descRes) +
                    " (${format.format(clampedCurrent)}/${format.format(progress.target)})"
                item.tvMissionDesc.text = desc

                val percent = if (progress.target > 0) {
                    (clampedCurrent * 100 / progress.target).coerceIn(0, 100)
                } else 0
                item.pbMissionProgress.progress = percent

                when {
                    progress.isClaimed -> {
                        item.btnClaimMission.setBackgroundResource(R.drawable.bg_checkin_btn_waiting)
                        item.btnClaimMission.setText(R.string.hl_mission_claimed)
                        item.btnClaimMission.setTextColor(0xFF8D5524.toInt())
                        item.btnClaimMission.isEnabled = false
                    }
                    progress.canClaim -> {
                        item.btnClaimMission.setBackgroundResource(R.drawable.bg_wishing_cta_button)
                        item.btnClaimMission.text = activity.getString(R.string.hl_mission_claim_xu, m.rewardXu)
                        item.btnClaimMission.setTextColor(0xFFFFFDF7.toInt())
                        item.btnClaimMission.isEnabled = true
                        item.btnClaimMission.setSafeOnClickListener(hasAnim = true) {
                            if (prefs.markMissionClaimed(m)) {
                                coinPrefs.addCoins(m.rewardXu)
                                AppAnalytics.logFeatureClick("hung_loc_claim_mission_${m.id}")
                                Toast.makeText(
                                    activity,
                                    activity.getString(R.string.hl_mission_claim_toast, m.rewardXu),
                                    Toast.LENGTH_SHORT
                                ).show()
                                render()
                                onClaimed()
                            }
                        }
                    }
                    else -> {
                        item.btnClaimMission.setBackgroundResource(R.drawable.bg_chip_unselected)
                        item.btnClaimMission.text = activity.getString(R.string.hl_mission_reward_preview, m.rewardXu)
                        item.btnClaimMission.setTextColor(0xFF8C6E52.toInt())
                        item.btnClaimMission.isEnabled = false
                    }
                }
                b.layoutMissionsList.addView(item.root)
            }
        }

        render()
        dialog.show()
    }
}
