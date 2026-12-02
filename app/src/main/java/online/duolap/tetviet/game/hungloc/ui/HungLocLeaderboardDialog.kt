package online.duolap.tetviet.game.hungloc.ui

import android.app.Activity
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.lifecycle.LifecycleCoroutineScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlinx.coroutines.launch
import online.duolap.tetviet.R
import online.duolap.tetviet.analytics.AppAnalytics
import online.duolap.tetviet.data.wishing.WishContentFilter
import online.duolap.tetviet.databinding.DialogHungLocLeaderboardBinding
import online.duolap.tetviet.databinding.ItemHungLocLeaderboardBinding
import online.duolap.tetviet.game.dephi.ui.GoatSkin
import online.duolap.tetviet.game.hungloc.engine.HungLocPreferences
import online.duolap.tetviet.game.hungloc.online.HungLocLeaderboardEntry
import online.duolap.tetviet.game.hungloc.online.HungLocLeaderboardManager
import online.duolap.tetviet.game.hungloc.online.LeaderboardPeriod
import online.duolap.tetviet.views.setSafeOnClickListener
import java.text.NumberFormat
import java.util.Locale

/**
 * Bảng xếp hạng "Hứng Lộc Đón Xuân" (Hôm nay / Tuần này / Tất cả) đồng bộ Firestore.
 */
object HungLocLeaderboardDialog {

    fun show(
        activity: Activity,
        scope: LifecycleCoroutineScope,
        prefs: HungLocPreferences
    ) {
        AppAnalytics.logFeatureClick("hung_loc_leaderboard_open")
        val dialog = BottomSheetDialog(activity, R.style.Theme_TetViet_BottomSheetDialog)
        val b = DialogHungLocLeaderboardBinding.inflate(LayoutInflater.from(activity))
        dialog.setContentView(b.root)
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.behavior.skipCollapsed = true

        val adapter = LeaderboardAdapter()
        b.rvLeaderboard.layoutManager = LinearLayoutManager(activity)
        b.rvLeaderboard.adapter = adapter

        var currentPeriod = LeaderboardPeriod.TODAY

        fun updateTabUI(tabView: TextView, selected: Boolean) {
            if (selected) {
                tabView.setBackgroundResource(R.drawable.bg_wishes_tab_selected)
                tabView.setTextColor(0xFFFFF7E2.toInt())
            } else {
                tabView.background = null
                tabView.setTextColor(0xFF6B4423.toInt())
            }
        }

        fun loadPeriod(period: LeaderboardPeriod) {
            currentPeriod = period
            updateTabUI(b.tabLbToday, period == LeaderboardPeriod.TODAY)
            updateTabUI(b.tabLbWeekly, period == LeaderboardPeriod.WEEKLY)
            updateTabUI(b.tabLbAllTime, period == LeaderboardPeriod.ALL_TIME)

            b.pbLeaderboardLoading.isVisible = true
            b.tvLbEmpty.isVisible = false
            b.tvLbOfflineNotice.isVisible = false

            scope.launch {
                val skinId = HungLocShopDialog.resolveSelectedSkin(prefs).id
                val res = HungLocLeaderboardManager.fetchLeaderboard(
                    period = period,
                    localBestScore = prefs.bestScore,
                    localName = prefs.playerName.ifBlank { activity.getString(R.string.hl_player_you) },
                    localSkinId = skinId
                )
                if (!dialog.isShowing) return@launch
                b.pbLeaderboardLoading.isVisible = false
                b.tvLbOfflineNotice.isVisible = res.isOfflineFallback
                b.tvLbEmpty.isVisible = res.entries.isEmpty()
                adapter.submit(res.entries)
            }
        }

        b.tabLbToday.setOnClickListener { loadPeriod(LeaderboardPeriod.TODAY) }
        b.tabLbWeekly.setOnClickListener { loadPeriod(LeaderboardPeriod.WEEKLY) }
        b.tabLbAllTime.setOnClickListener { loadPeriod(LeaderboardPeriod.ALL_TIME) }

        b.btnEditNickname.setSafeOnClickListener {
            val input = EditText(activity).apply {
                setText(prefs.playerName)
                hint = activity.getString(R.string.hl_lb_name_hint)
                setSingleLine(true)
            }
            val pad = (20 * activity.resources.displayMetrics.density).toInt()
            val container = android.widget.FrameLayout(activity).apply {
                setPadding(pad, pad / 2, pad, 0)
                addView(input)
            }
            AlertDialog.Builder(activity)
                .setTitle(R.string.hl_lb_edit_name_title)
                .setView(container)
                .setPositiveButton(R.string.action_save) { _, _ ->
                    val name = input.text?.toString()?.trim().orEmpty()
                    val rejection = WishContentFilter.check(name.take(WishContentFilter.MAX_LENGTH))
                    if (name.isEmpty() || name.length > 24 || rejection != null) {
                        Toast.makeText(activity, R.string.hl_lb_name_invalid, Toast.LENGTH_SHORT).show()
                        return@setPositiveButton
                    }
                    prefs.playerName = name
                    AppAnalytics.logFeatureClick("hung_loc_rename_player")
                    scope.launch {
                        HungLocLeaderboardManager.updateProfile(
                            playerName = name,
                            skinId = HungLocShopDialog.resolveSelectedSkin(prefs).id,
                            localBestScore = prefs.bestScore
                        )
                        if (dialog.isShowing) loadPeriod(currentPeriod)
                    }
                }
                .setNegativeButton(R.string.action_cancel, null)
                .show()
        }

        loadPeriod(LeaderboardPeriod.TODAY)
        dialog.show()
    }

    private class LeaderboardAdapter : RecyclerView.Adapter<LeaderboardAdapter.Holder>() {
        private val items = mutableListOf<HungLocLeaderboardEntry>()
        private val scoreFormat = NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN"))

        fun submit(newItems: List<HungLocLeaderboardEntry>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val binding = ItemHungLocLeaderboardBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false
            )
            return Holder(binding)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val item = items[position]
            val b = holder.binding
            val ctx = b.root.context

            b.rowLeaderboardRoot.setBackgroundResource(
                if (item.isMe) R.drawable.bg_dp_skin_card_selected else R.drawable.bg_dp_skin_card
            )
            b.tvRankNumber.text = item.rank.toString()
            when (item.rank) {
                1 -> {
                    b.tvRankNumber.setBackgroundResource(R.drawable.bg_badge_gold)
                    b.tvRankNumber.setTextColor(0xFF7A090D.toInt())
                }
                2 -> {
                    b.tvRankNumber.setBackgroundResource(R.drawable.bg_chip_unselected)
                    b.tvRankNumber.setTextColor(0xFF455A64.toInt())
                }
                3 -> {
                    b.tvRankNumber.setBackgroundResource(R.drawable.bg_tag_category)
                    b.tvRankNumber.setTextColor(0xFF8D4004.toInt())
                }
                else -> {
                    b.tvRankNumber.background = null
                    b.tvRankNumber.setTextColor(0xFF8D5524.toInt())
                }
            }

            val skin = GoatSkin.fromId(item.skinId.ifEmpty { GoatSkin.AO_DAI.id })
            b.ivPlayerAvatar.setImageResource(skin.run1)
            b.tvPlayerName.text = if (item.isMe) {
                ctx.getString(R.string.hl_lb_you_format, item.name)
            } else {
                item.name
            }
            b.tvPlayerScore.text = scoreFormat.format(item.score)
        }

        override fun getItemCount(): Int = items.size

        class Holder(val binding: ItemHungLocLeaderboardBinding) : RecyclerView.ViewHolder(binding.root)
    }
}
