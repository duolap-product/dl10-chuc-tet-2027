package online.duolap.tetviet.game.xo.ui

import android.app.Activity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import online.duolap.tetviet.R
import online.duolap.tetviet.analytics.AppAnalytics
import online.duolap.tetviet.data.local.BauCuaPreferences
import online.duolap.tetviet.databinding.DialogXoShopBinding
import online.duolap.tetviet.databinding.ItemXoShopBinding
import online.duolap.tetviet.game.xo.engine.XoPreferences
import online.duolap.tetviet.views.setSafeOnClickListener
import java.text.NumberFormat
import java.util.Locale

/**
 * Cửa hàng Cờ X-O: bộ quân [XoPieceSet] và bàn cờ [XoBoardTheme], mua bằng xu (ví chung, có xác nhận).
 * Món đã có thì bấm để dùng. [onChanged] báo màn chơi cập nhật.
 */
object XoShopDialog {

    private class Item(
        val id: String, val nameRes: Int, val price: Int,
        val owned: () -> Boolean, val inUse: () -> Boolean, val select: () -> Unit, val buy: () -> Unit,
        val bind: (ItemXoShopBinding) -> Unit
    )

    fun show(activity: Activity, prefs: XoPreferences, coinPrefs: BauCuaPreferences, onChanged: () -> Unit) {
        AppAnalytics.logFeatureClick("xo_shop_open")
        val dialog = BottomSheetDialog(activity, R.style.Theme_TetViet_BottomSheetDialog)
        val b = DialogXoShopBinding.inflate(LayoutInflater.from(activity))
        dialog.setContentView(b.root)
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.behavior.skipCollapsed = true
        val format = NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN"))
        val cards = ArrayList<Pair<Item, ItemXoShopBinding>>()

        fun refresh() {
            b.tvShopCoins.text = format.format(coinPrefs.getCoins())
            for ((item, c) in cards) {
                val owned = item.owned()
                val inUse = item.inUse()
                c.itemRoot.setBackgroundResource(if (inUse) R.drawable.bg_dp_skin_card_selected else R.drawable.bg_dp_skin_card)
                c.ivItemCoin.visibility = if (owned) View.GONE else View.VISIBLE
                c.tvItemAction.text = when {
                    inUse -> activity.getString(R.string.xo_in_use)
                    owned -> activity.getString(R.string.xo_select)
                    else -> format.format(item.price)
                }
                c.btnItemAction.setBackgroundResource(if (inUse) R.drawable.bg_checkin_btn_waiting else R.drawable.bg_wishing_cta_button)
                c.tvItemAction.setTextColor(if (inUse) 0xFF7A090D.toInt() else 0xFFFFFDF7.toInt())
                c.itemRoot.contentDescription = activity.getString(item.nameRes) + ", " + c.tvItemAction.text
            }
        }

        fun bounce(c: ItemXoShopBinding) {
            c.previewContainer.scaleX = 0.75f
            c.previewContainer.scaleY = 0.75f
            c.previewContainer.animate().scaleX(1f).scaleY(1f).setDuration(380).setInterpolator(OvershootInterpolator(2.6f)).start()
        }

        fun purchase(item: Item, c: ItemXoShopBinding) {
            val coins = coinPrefs.getCoins()
            val name = activity.getString(item.nameRes)
            if (coins < item.price) {
                Toast.makeText(activity, activity.getString(R.string.xo_not_enough, item.price - coins), Toast.LENGTH_LONG).show()
                return
            }
            AlertDialog.Builder(activity)
                .setTitle(activity.getString(R.string.xo_buy_title, name))
                .setMessage(activity.getString(R.string.xo_buy_msg, format.format(item.price), name, format.format(coins)))
                .setPositiveButton(R.string.xo_buy) { _, _ ->
                    if (coinPrefs.deductCoins(item.price)) {
                        item.buy()
                        item.select()
                        AppAnalytics.logFeatureClick("xo_shop_buy_${item.id}")
                        Toast.makeText(activity, activity.getString(R.string.xo_bought, name), Toast.LENGTH_SHORT).show()
                        onChanged(); refresh(); bounce(c)
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

        fun addGrid(container: LinearLayout, items: List<Item>) {
            val gap = (10 * activity.resources.displayMetrics.density).toInt()
            var row: LinearLayout? = null
            items.forEachIndexed { i, item ->
                if (i % 2 == 0) {
                    row = LinearLayout(activity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        container.addView(this, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                            if (i > 0) topMargin = gap
                        })
                    }
                }
                val c = ItemXoShopBinding.inflate(LayoutInflater.from(activity), row, false)
                (c.root.layoutParams as LinearLayout.LayoutParams).apply { if (i % 2 == 0) marginEnd = gap / 2 else marginStart = gap / 2 }
                row!!.addView(c.root)
                c.tvItemName.setText(item.nameRes)
                item.bind(c)
                c.itemRoot.setSafeOnClickListener {
                    when {
                        item.inUse() -> Unit
                        item.owned() -> { item.select(); onChanged(); refresh(); bounce(c) }
                        else -> purchase(item, c)
                    }
                }
                cards += item to c
            }
            // Số món lẻ: thêm ô trống giữ bố cục 2 cột
            if (items.size % 2 == 1) row?.addView(View(activity), LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = gap / 2 })
        }

        addGrid(b.gridSets, XoPieceSet.entries.map { set ->
            Item(
                id = "set_${set.id}", nameRes = set.nameRes, price = set.price,
                owned = { set.price == 0 || set.id in prefs.ownedSets },
                inUse = { XoPieceSet.fromId(prefs.selectedSet) == set },
                select = { prefs.selectedSet = set.id },
                buy = { prefs.ownedSets = prefs.ownedSets + set.id },
                bind = { c ->
                    c.layoutPieces.visibility = View.VISIBLE
                    c.boardMini.visibility = View.GONE
                    c.ivPieceX.setImageResource(set.xRes)
                    c.ivPieceO.setImageResource(set.oRes)
                }
            )
        })
        val selectedSet = XoPieceSet.fromId(prefs.selectedSet)
        addGrid(b.gridThemes, XoBoardTheme.entries.map { theme ->
            Item(
                id = "theme_${theme.id}", nameRes = theme.nameRes, price = theme.price,
                owned = { theme.price == 0 || theme.id in prefs.ownedThemes },
                inUse = { XoBoardTheme.fromId(prefs.selectedTheme) == theme },
                select = { prefs.selectedTheme = theme.id },
                buy = { prefs.ownedThemes = prefs.ownedThemes + theme.id },
                bind = { c ->
                    c.layoutPieces.visibility = View.GONE
                    c.boardMini.visibility = View.VISIBLE
                    c.boardMini.previewMode = true
                    c.boardMini.theme = theme
                    c.boardMini.setPieceSets(selectedSet, selectedSet)
                    c.boardMini.setBoard(intArrayOf(1, 0, 2, 0, 1, 0, 0, 2, 1))
                }
            )
        })
        refresh()
        dialog.show()
    }
}
