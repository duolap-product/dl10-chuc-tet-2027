package online.duolap.tetviet.game.hungloc.ui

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
import online.duolap.tetviet.databinding.DialogHungLocShopBinding
import online.duolap.tetviet.databinding.ItemDePhiSkinBinding
import online.duolap.tetviet.game.dephi.ui.GoatSkin
import online.duolap.tetviet.game.hungloc.engine.HungLocPreferences
import online.duolap.tetviet.views.setSafeOnClickListener
import java.text.NumberFormat
import java.util.Locale

/**
 * Cửa hàng "Hứng Lộc Đón Xuân": mua bùa hộ mệnh đầu ván (Khiên, Nam châm) và trang phục Dê bằng xu chung.
 */
object HungLocShopDialog {

    fun starterSkin(): GoatSkin = GoatSkin.AO_DAI

    fun resolveSelectedSkin(prefs: HungLocPreferences): GoatSkin =
        GoatSkin.fromId(prefs.selectedSkin ?: starterSkin().id)

    private fun effectivePrice(skin: GoatSkin): Int = when (skin) {
        GoatSkin.AO_DAI -> 0
        GoatSkin.TRANG -> 200
        else -> skin.price
    }

    fun show(
        activity: Activity,
        prefs: HungLocPreferences,
        coinPrefs: BauCuaPreferences,
        onStateChanged: () -> Unit
    ) {
        AppAnalytics.logFeatureClick("hung_loc_shop_open")
        val dialog = BottomSheetDialog(activity, R.style.Theme_TetViet_BottomSheetDialog)
        val b = DialogHungLocShopBinding.inflate(LayoutInflater.from(activity))
        dialog.setContentView(b.root)
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.behavior.skipCollapsed = true

        val format = NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN"))
        val cards = LinkedHashMap<GoatSkin, ItemDePhiSkinBinding>()

        fun owned(skin: GoatSkin) = effectivePrice(skin) == 0 || skin.id in prefs.ownedSkins

        fun refresh() {
            b.tvShopCoins.text = format.format(coinPrefs.getCoins())

            // Bùa hỗ trợ
            val shields = prefs.shieldStock
            val magnets = prefs.magnetStock
            b.tvShieldStock.text = activity.getString(
                R.string.hl_shop_stock_format,
                shields,
                HungLocPreferences.MAX_POWERUP_STOCK
            )
            b.tvMagnetStock.text = activity.getString(
                R.string.hl_shop_stock_format,
                magnets,
                HungLocPreferences.MAX_POWERUP_STOCK
            )
            b.btnBuyShield.text = if (shields >= HungLocPreferences.MAX_POWERUP_STOCK) {
                activity.getString(R.string.hl_shop_max)
            } else {
                activity.getString(R.string.hl_shop_price_xu, HungLocPreferences.SHIELD_PRICE_XU)
            }
            b.btnBuyMagnet.text = if (magnets >= HungLocPreferences.MAX_POWERUP_STOCK) {
                activity.getString(R.string.hl_shop_max)
            } else {
                activity.getString(R.string.hl_shop_price_xu, HungLocPreferences.MAGNET_PRICE_XU)
            }

            // Trang phục Dê
            val current = resolveSelectedSkin(prefs)
            cards.forEach { (skin, c) ->
                val isOwned = owned(skin)
                val inUse = skin == current
                val price = effectivePrice(skin)
                c.skinRoot.setBackgroundResource(
                    if (inUse) R.drawable.bg_dp_skin_card_selected else R.drawable.bg_dp_skin_card
                )
                c.ivSkinCoin.visibility = if (isOwned) View.GONE else View.VISIBLE
                c.tvSkinAction.text = when {
                    inUse -> activity.getString(R.string.de_phi_skin_in_use)
                    isOwned -> activity.getString(R.string.de_phi_skin_select)
                    else -> format.format(price)
                }
                c.btnSkinAction.setBackgroundResource(
                    if (inUse) R.drawable.bg_checkin_btn_waiting else R.drawable.bg_wishing_cta_button
                )
                c.tvSkinAction.setTextColor(if (inUse) 0xFF7A090D.toInt() else 0xFFFFFDF7.toInt())
            }
        }

        fun buyPowerUp(
            nameRes: Int,
            price: Int,
            currentStock: Int,
            onPurchased: () -> Unit
        ) {
            if (currentStock >= HungLocPreferences.MAX_POWERUP_STOCK) {
                Toast.makeText(activity, R.string.hl_shop_powerup_full, Toast.LENGTH_SHORT).show()
                return
            }
            val coins = coinPrefs.getCoins()
            val name = activity.getString(nameRes)
            if (coins < price) {
                Toast.makeText(
                    activity,
                    activity.getString(R.string.de_phi_not_enough, price - coins),
                    Toast.LENGTH_LONG
                ).show()
                return
            }
            AlertDialog.Builder(activity)
                .setTitle(activity.getString(R.string.de_phi_buy_title, name))
                .setMessage(
                    activity.getString(
                        R.string.de_phi_buy_msg,
                        format.format(price),
                        name,
                        format.format(coins)
                    )
                )
                .setPositiveButton(R.string.de_phi_buy) { _, _ ->
                    if (coinPrefs.deductCoins(price)) {
                        onPurchased()
                        Toast.makeText(
                            activity,
                            activity.getString(R.string.de_phi_bought, name),
                            Toast.LENGTH_SHORT
                        ).show()
                        refresh()
                        onStateChanged()
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

        b.cardBuyShield.setSafeOnClickListener {
            buyPowerUp(
                nameRes = R.string.hl_powerup_shield,
                price = HungLocPreferences.SHIELD_PRICE_XU,
                currentStock = prefs.shieldStock
            ) {
                prefs.shieldStock++
                AppAnalytics.logFeatureClick("hung_loc_buy_shield")
            }
        }
        b.cardBuyMagnet.setSafeOnClickListener {
            buyPowerUp(
                nameRes = R.string.hl_powerup_magnet,
                price = HungLocPreferences.MAGNET_PRICE_XU,
                currentStock = prefs.magnetStock
            ) {
                prefs.magnetStock++
                AppAnalytics.logFeatureClick("hung_loc_buy_magnet")
            }
        }

        fun select(skin: GoatSkin, card: ItemDePhiSkinBinding) {
            prefs.selectedSkin = skin.id
            AppAnalytics.logFeatureClick("hung_loc_skin_select_${skin.id}")
            onStateChanged()
            refresh()
            card.ivSkin.scaleX = 0.72f
            card.ivSkin.scaleY = 0.72f
            card.ivSkin.animate().scaleX(1f).scaleY(1f).setDuration(320)
                .setInterpolator(OvershootInterpolator(2.2f)).start()
        }

        fun buySkin(skin: GoatSkin, card: ItemDePhiSkinBinding) {
            val price = effectivePrice(skin)
            val coins = coinPrefs.getCoins()
            val name = activity.getString(skin.nameRes)
            if (coins < price) {
                Toast.makeText(
                    activity,
                    activity.getString(R.string.de_phi_not_enough, price - coins),
                    Toast.LENGTH_LONG
                ).show()
                return
            }
            AlertDialog.Builder(activity)
                .setTitle(activity.getString(R.string.de_phi_buy_title, name))
                .setMessage(
                    activity.getString(
                        R.string.de_phi_buy_msg,
                        format.format(price),
                        name,
                        format.format(coins)
                    )
                )
                .setPositiveButton(R.string.de_phi_buy) { _, _ ->
                    if (coinPrefs.deductCoins(price)) {
                        prefs.ownedSkins = prefs.ownedSkins + skin.id
                        AppAnalytics.logFeatureClick("hung_loc_skin_buy_${skin.id}")
                        Toast.makeText(
                            activity,
                            activity.getString(R.string.de_phi_bought, name),
                            Toast.LENGTH_SHORT
                        ).show()
                        select(skin, card)
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

        val grid = b.layoutSkinGrid
        var row: LinearLayout? = null
        val gap = (10 * activity.resources.displayMetrics.density).toInt()
        GoatSkin.entries.forEachIndexed { i, skin ->
            if (i % 2 == 0) {
                row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    grid.addView(
                        this,
                        LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply {
                            if (i > 0) topMargin = gap
                        }
                    )
                }
            }
            val card = ItemDePhiSkinBinding.inflate(LayoutInflater.from(activity), row, false)
            (card.root.layoutParams as LinearLayout.LayoutParams).apply {
                if (i % 2 == 0) marginEnd = gap / 2 else marginStart = gap / 2
            }
            row!!.addView(card.root)
            card.ivSkin.setImageResource(skin.run1)
            card.tvSkinName.setText(skin.nameRes)
            card.skinRoot.setSafeOnClickListener {
                when {
                    skin == resolveSelectedSkin(prefs) -> Unit
                    owned(skin) -> select(skin, card)
                    else -> buySkin(skin, card)
                }
            }
            cards[skin] = card
        }

        refresh()
        dialog.show()
    }
}
