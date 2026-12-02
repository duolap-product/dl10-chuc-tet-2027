package online.duolap.tetviet.game.hungloc.engine

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import online.duolap.tetviet.widget.TetCountdown

/**
 * Lưu trữ cục bộ cho "Hứng Lộc Đón Xuân": kỷ lục, trang phục dê, vật phẩm hỗ trợ và tiến độ nhiệm vụ.
 */
class HungLocPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var bestScore: Int
        get() = prefs.getInt(KEY_BEST_SCORE, 0)
        set(value) = prefs.edit { putInt(KEY_BEST_SCORE, value) }

    var totalGames: Int
        get() = prefs.getInt(KEY_TOTAL_GAMES, 0)
        set(value) = prefs.edit { putInt(KEY_TOTAL_GAMES, value) }

    var playerName: String
        get() = prefs.getString(KEY_PLAYER_NAME, "").orEmpty()
        set(value) = prefs.edit { putString(KEY_PLAYER_NAME, value.trim()) }

    var ownedSkins: Set<String>
        get() = prefs.getStringSet(KEY_OWNED_SKINS, emptySet()).orEmpty().toSet()
        set(value) = prefs.edit { putStringSet(KEY_OWNED_SKINS, value.toSet()) }

    var selectedSkin: String?
        get() = prefs.getString(KEY_SELECTED_SKIN, null)
        set(value) = prefs.edit { putString(KEY_SELECTED_SKIN, value) }

    var shieldStock: Int
        get() = prefs.getInt(KEY_SHIELD_STOCK, 0).coerceAtLeast(0)
        set(value) = prefs.edit { putInt(KEY_SHIELD_STOCK, value.coerceAtLeast(0)) }

    var magnetStock: Int
        get() = prefs.getInt(KEY_MAGNET_STOCK, 0).coerceAtLeast(0)
        set(value) = prefs.edit { putInt(KEY_MAGNET_STOCK, value.coerceAtLeast(0)) }

    var useShieldOnStart: Boolean
        get() = prefs.getBoolean(KEY_USE_SHIELD, true)
        set(value) = prefs.edit { putBoolean(KEY_USE_SHIELD, value) }

    var useMagnetOnStart: Boolean
        get() = prefs.getBoolean(KEY_USE_MAGNET, true)
        set(value) = prefs.edit { putBoolean(KEY_USE_MAGNET, value) }

    // --- Tiến độ nhiệm vụ (hằng ngày + cột mốc) ---

    fun getMissionSnapshot(): HungLocMissionSnapshot {
        val today = TetCountdown.dayIndex()
        val savedDay = prefs.getLong(KEY_MISSION_DAY, -1L)
        if (savedDay != today) {
            // Qua ngày mới (giờ VN): reset nhiệm vụ hằng ngày, giữ nguyên thành tích trọn đời
            prefs.edit {
                putLong(KEY_MISSION_DAY, today)
                putInt(KEY_DAILY_GAMES, 0)
                putInt(KEY_DAILY_LIXI, 0)
                putInt(KEY_DAILY_DODGED, 0)
                putInt(KEY_DAILY_BEST_SCORE, 0)
                putStringSet(KEY_DAILY_CLAIMED, emptySet())
            }
        }
        return HungLocMissionSnapshot(
            dailyGames = prefs.getInt(KEY_DAILY_GAMES, 0),
            dailyLixi = prefs.getInt(KEY_DAILY_LIXI, 0),
            dailyDodgedPhao = prefs.getInt(KEY_DAILY_DODGED, 0),
            dailyBestScore = prefs.getInt(KEY_DAILY_BEST_SCORE, 0),
            dailyClaimedIds = prefs.getStringSet(KEY_DAILY_CLAIMED, emptySet()).orEmpty().toSet(),
            lifetimeBestScore = bestScore,
            lifetimeMaxCombo = prefs.getInt(KEY_LIFETIME_MAX_COMBO, 0),
            lifetimeTotalGold = prefs.getInt(KEY_LIFETIME_GOLD, 0),
            lifetimeClaimedIds = prefs.getStringSet(KEY_LIFETIME_CLAIMED, emptySet()).orEmpty().toSet()
        )
    }

    fun recordRunForMissions(
        score: Int,
        maxCombo: Int,
        goldCaught: Int,
        lixiCaught: Int,
        dodgedPhao: Int
    ) {
        val snap = getMissionSnapshot()
        prefs.edit {
            putInt(KEY_DAILY_GAMES, snap.dailyGames + 1)
            putInt(KEY_DAILY_LIXI, snap.dailyLixi + lixiCaught)
            putInt(KEY_DAILY_DODGED, snap.dailyDodgedPhao + dodgedPhao)
            putInt(KEY_DAILY_BEST_SCORE, maxOf(snap.dailyBestScore, score))
            putInt(KEY_LIFETIME_MAX_COMBO, maxOf(snap.lifetimeMaxCombo, maxCombo))
            putInt(KEY_LIFETIME_GOLD, snap.lifetimeTotalGold + goldCaught)
        }
    }

    fun markMissionClaimed(mission: HungLocMission): Boolean {
        val snap = getMissionSnapshot()
        val states = HungLocMissionLogic.evaluate(snap)
        val itemState = states.firstOrNull { it.mission == mission } ?: return false
        if (!itemState.canClaim) return false

        if (mission.isDaily) {
            val updated = snap.dailyClaimedIds + mission.id
            prefs.edit { putStringSet(KEY_DAILY_CLAIMED, updated) }
        } else {
            val updated = snap.lifetimeClaimedIds + mission.id
            prefs.edit { putStringSet(KEY_LIFETIME_CLAIMED, updated) }
        }
        return true
    }

    fun hasClaimableMissions(): Boolean {
        return HungLocMissionLogic.hasClaimable(getMissionSnapshot())
    }

    companion object {
        const val MAX_POWERUP_STOCK = 5
        const val SHIELD_PRICE_XU = 25
        const val MAGNET_PRICE_XU = 30

        private const val PREFS_NAME = "hung_loc_prefs"
        private const val KEY_BEST_SCORE = "best_score"
        private const val KEY_TOTAL_GAMES = "total_games"
        private const val KEY_PLAYER_NAME = "player_name"
        private const val KEY_OWNED_SKINS = "owned_skins"
        private const val KEY_SELECTED_SKIN = "selected_skin"
        private const val KEY_SHIELD_STOCK = "shield_stock"
        private const val KEY_MAGNET_STOCK = "magnet_stock"
        private const val KEY_USE_SHIELD = "use_shield_on_start"
        private const val KEY_USE_MAGNET = "use_magnet_on_start"

        private const val KEY_MISSION_DAY = "mission_day"
        private const val KEY_DAILY_GAMES = "daily_games"
        private const val KEY_DAILY_LIXI = "daily_lixi"
        private const val KEY_DAILY_DODGED = "daily_dodged"
        private const val KEY_DAILY_BEST_SCORE = "daily_best_score"
        private const val KEY_DAILY_CLAIMED = "daily_claimed"
        private const val KEY_LIFETIME_MAX_COMBO = "lifetime_max_combo"
        private const val KEY_LIFETIME_GOLD = "lifetime_gold"
        private const val KEY_LIFETIME_CLAIMED = "lifetime_claimed"
    }
}
