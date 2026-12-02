package online.duolap.tetviet.game.hungloc.engine

import kotlin.random.Random

/**
 * Các loại vật phẩm rơi trong game "Hứng Lộc Đón Xuân".
 */
enum class FallingItemType(
    val radiusDp: Float,
    val basePoints: Int,
    val xuReward: Int,
    val fallSpeedMultiplier: Float,
    val isHazard: Boolean = false
) {
    GOLD(radiusDp = 17f, basePoints = 100, xuReward = 0, fallSpeedMultiplier = 1.0f),
    LIXI(radiusDp = 18f, basePoints = 180, xuReward = 1, fallSpeedMultiplier = 1.12f),
    BANH_CHUNG(radiusDp = 19f, basePoints = 250, xuReward = 1, fallSpeedMultiplier = 0.94f),
    PHAO(radiusDp = 19f, basePoints = 0, xuReward = 0, fallSpeedMultiplier = 1.16f, isHazard = true)
}

/**
 * Một vật thể đang rơi trên màn chơi (toạ độ dp, gốc (0, 0) ở góc trên-trái).
 */
class FallingObject(
    val id: Long,
    val type: FallingItemType,
    var x: Float,
    var y: Float,
    var vy: Float,
    var rotationDeg: Float = 0f,
    var vRot: Float = 0f
) {
    var resolved: Boolean = false
}

/**
 * Trạng thái một ván "Hứng Lộc Đón Xuân".
 */
class HungLocState(
    seed: Long,
    var worldWidth: Float,
    var worldHeight: Float
) {
    internal val rng = Random(seed)

    var playerX: Float = worldWidth / 2f
    var targetPlayerX: Float? = null
    var moveDir: Int = 0 // -1 trái, 0 đứng, +1 phải

    var lives: Int = HungLocEngine.MAX_LIVES
    var score: Int = 0
    var xu: Int = 0
    var combo: Int = 0
    var maxCombo: Int = 0
    var dodgedFirecrackers: Int = 0

    val collectedCounts = LinkedHashMap<FallingItemType, Int>().apply {
        put(FallingItemType.GOLD, 0)
        put(FallingItemType.LIXI, 0)
        put(FallingItemType.BANH_CHUNG, 0)
    }

    var elapsedSec: Float = 0f
    var isOver: Boolean = false
    var revives: Int = 0
    var invincibleSec: Float = 0f

    // Vật phẩm hỗ trợ từ Cửa hàng (tùy chọn bật đầu ván)
    var magnetSec: Float = 0f
    var shieldCharges: Int = 0

    val items = ArrayList<FallingObject>(24)

    internal var nextSpawnInSec: Float = 0.25f
    internal var nextItemId: Long = 1L
    internal var goldCaughtSinceBonusXu: Int = 0

    /** Hệ số nhân điểm theo chuỗi Combo (tối đa x5). */
    val comboMultiplier: Int
        get() = 1 + (combo / 5).coerceAtMost(4)
}

sealed class HungLocEvent {
    data class Caught(
        val type: FallingItemType,
        val points: Int,
        val xuEarned: Int,
        val combo: Int,
        val multiplier: Int,
        val x: Float,
        val y: Float
    ) : HungLocEvent()

    data class HitFirecracker(
        val remainingLives: Int,
        val shieldAbsorbed: Boolean,
        val x: Float,
        val y: Float
    ) : HungLocEvent()

    data class DodgedFirecracker(
        val totalDodged: Int,
        val bonusPoints: Int
    ) : HungLocEvent()

    data class ComboLost(val previousCombo: Int) : HungLocEvent()
    data class ComboMilestone(val multiplier: Int) : HungLocEvent()
    data object GameOver : HungLocEvent()
}
