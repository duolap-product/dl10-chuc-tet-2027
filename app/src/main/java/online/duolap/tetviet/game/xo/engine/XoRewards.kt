package online.duolap.tetviet.game.xo.engine

import online.duolap.tetviet.game.xo.ai.XoDifficulty

/**
 * Xu thưởng một ván cờ X-O (chưa nhân đôi bằng quảng cáo).
 * - 3×3: ván ~30 giây nên thưởng nhỏ; máy Khó không bao giờ thua, nên hoà với máy Khó cũng được thưởng.
 * - Caro 12×12: ván 3–8 phút nên thưởng ngang một ván Ô Ăn Quan; máy Khó thắng được (không hoàn hảo).
 * Chơi 2 người chung máy không có thưởng (một người tự điều khiển cả hai bên).
 */
object XoRewards {
    enum class Mode { BOT, LOCAL, ONLINE }
    enum class Outcome { WIN, DRAW, LOSE }

    // 3×3
    const val WIN_EASY = 3
    const val WIN_MEDIUM = 8
    const val DRAW_HARD = 10
    const val WIN_ONLINE = 15
    const val DRAW_ONLINE = 3

    // Caro 12×12
    const val CARO_WIN_EASY = 10
    const val CARO_WIN_MEDIUM = 25
    const val CARO_WIN_HARD = 50
    const val CARO_DRAW_HARD = 15
    const val CARO_WIN_ONLINE = 40
    const val CARO_DRAW_ONLINE = 10

    fun coins(mode: Mode, difficulty: XoDifficulty, outcome: Outcome, boardSize: Int = XoEngine.SIZE_CLASSIC): Int {
        if (mode == Mode.LOCAL || outcome == Outcome.LOSE) return 0
        val caro = boardSize > XoEngine.SIZE_CLASSIC
        return when (mode) {
            Mode.ONLINE -> when (outcome) {
                Outcome.WIN -> if (caro) CARO_WIN_ONLINE else WIN_ONLINE
                else -> if (caro) CARO_DRAW_ONLINE else DRAW_ONLINE
            }
            else -> if (caro) {
                when (outcome) {
                    Outcome.WIN -> when (difficulty) {
                        XoDifficulty.EASY -> CARO_WIN_EASY
                        XoDifficulty.MEDIUM -> CARO_WIN_MEDIUM
                        XoDifficulty.HARD -> CARO_WIN_HARD
                    }
                    else -> if (difficulty == XoDifficulty.HARD) CARO_DRAW_HARD else 0
                }
            } else {
                when (outcome) {
                    Outcome.WIN -> when (difficulty) {
                        XoDifficulty.EASY -> WIN_EASY
                        XoDifficulty.MEDIUM -> WIN_MEDIUM
                        XoDifficulty.HARD -> DRAW_HARD // không xảy ra với máy Khó 3×3, để phòng hờ
                    }
                    else -> if (difficulty == XoDifficulty.HARD) DRAW_HARD else 0
                }
            }
        }
    }
}
