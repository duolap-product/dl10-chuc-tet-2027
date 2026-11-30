package online.duolap.tetviet.game.xo.engine

import android.content.Context
import androidx.core.content.edit

/** Cài đặt cờ X-O: bộ quân / bàn cờ đã mua và đang dùng, mức máy, thống kê. */
class XoPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("xo_prefs", Context.MODE_PRIVATE)

    var ownedSets: Set<String>
        get() = prefs.getStringSet("owned_sets", emptySet()).orEmpty().toSet()
        set(v) = prefs.edit { putStringSet("owned_sets", v.toSet()) }
    var selectedSet: String?
        get() = prefs.getString("selected_set", null)
        set(v) = prefs.edit { putString("selected_set", v) }
    var ownedThemes: Set<String>
        get() = prefs.getStringSet("owned_themes", emptySet()).orEmpty().toSet()
        set(v) = prefs.edit { putStringSet("owned_themes", v.toSet()) }
    var selectedTheme: String?
        get() = prefs.getString("selected_theme", null)
        set(v) = prefs.edit { putString("selected_theme", v) }
    var difficulty: String
        get() = prefs.getString("difficulty", "MEDIUM") ?: "MEDIUM"
        set(v) = prefs.edit { putString("difficulty", v) }
    var boardSize: Int
        get() = prefs.getInt("board_size", XoEngine.SIZE_CLASSIC)
        set(v) = prefs.edit { putInt("board_size", v) }
    var wins: Int
        get() = prefs.getInt("wins", 0)
        set(v) = prefs.edit { putInt("wins", v) }
    var gamesPlayed: Int
        get() = prefs.getInt("games", 0)
        set(v) = prefs.edit { putInt("games", v) }
}
