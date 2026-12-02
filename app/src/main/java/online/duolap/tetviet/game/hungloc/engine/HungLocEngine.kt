package online.duolap.tetviet.game.hungloc.engine

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Luật chơi thuần Kotlin cho game "Hứng Lộc Đón Xuân" (không phụ thuộc Android).
 *
 * Người chơi điều khiển chú dê cầm giỏ Lộc di chuyển ngang để hứng Thỏi vàng, Bao lì xì,
 * Bánh chưng và né Pháo nổ rơi từ trên xuống. Có 3 tim; hứng trúng pháo mất 1 tim
 * (hoặc tiêu thụ 1 Khiên nếu có).
 */
object HungLocEngine {

    const val MAX_LIVES = 3
    const val BASKET_WIDTH_DP = 76f
    const val BASKET_HEIGHT_DP = 28f
    const val PLAYER_HALF_WIDTH_DP = 36f
    const val CATCHER_BOTTOM_OFFSET_DP = 132f
    const val PLAYER_BUTTON_SPEED_DP = 370f
    const val MAGNET_PULL_RADIUS_DP = 135f
    const val MAGNET_PULL_SPEED_DP = 280f
    const val MAGNET_DURATION_SEC = 10f
    const val DODGE_PHAO_POINTS = 50
    const val MAX_XU_PER_RUN = 75
    const val GOLD_PER_BONUS_XU = 4

    private const val START_SPAWN_INTERVAL_SEC = 0.88f
    private const val MIN_SPAWN_INTERVAL_SEC = 0.36f
    private const val BASE_FALL_SPEED_DP = 195f
    private const val MAX_FALL_SPEED_DP = 410f
    private const val SPEED_RAMP_PER_SEC = 3.2f
    private const val INVINCIBLE_HIT_SEC = 1.6f
    private const val INVINCIBLE_REVIVE_SEC = 2.4f

    private const val MAX_SUBSTEP_MS = 16L
    private const val MAX_FRAME_MS = 50L

    fun newGame(
        seed: Long = System.nanoTime(),
        worldWidth: Float = 360f,
        worldHeight: Float = 640f,
        useShield: Boolean = false,
        useMagnet: Boolean = false
    ): HungLocState {
        return HungLocState(seed = seed, worldWidth = worldWidth, worldHeight = worldHeight).apply {
            if (useShield) shieldCharges = 1
            if (useMagnet) magnetSec = MAGNET_DURATION_SEC
        }
    }

    /** Toạ độ Y của tâm giỏ hứng tính từ đỉnh màn hình. */
    fun catcherY(state: HungLocState): Float =
        (state.worldHeight - CATCHER_BOTTOM_OFFSET_DP).coerceAtLeast(160f)

    fun setDragPosition(state: HungLocState, xDp: Float) {
        if (state.isOver) return
        state.targetPlayerX = clampPlayerX(state, xDp)
    }

    fun clearDragTarget(state: HungLocState) {
        state.targetPlayerX = null
    }

    /** Hồi sinh 1 lần sau khi hết tim (đã xem quảng cáo thưởng). */
    fun revive(state: HungLocState): Boolean {
        if (!state.isOver) return false
        state.isOver = false
        state.lives = 1
        state.invincibleSec = INVINCIBLE_REVIVE_SEC
        // Dọn hết pháo nổ đang rơi trên màn để người chơi có khoảng an toàn tiếp tục
        state.items.removeAll { it.type.isHazard }
        state.nextSpawnInSec = 0.65f
        state.revives++
        return true
    }

    fun step(state: HungLocState, dtMs: Long): List<HungLocEvent> {
        if (state.isOver || dtMs <= 0) return emptyList()
        val events = ArrayList<HungLocEvent>(4)
        var remaining = dtMs.coerceAtMost(MAX_FRAME_MS)
        while (remaining > 0 && !state.isOver) {
            val sub = remaining.coerceAtMost(MAX_SUBSTEP_MS)
            subStep(state, sub / 1000f, events)
            remaining -= sub
        }
        return events
    }

    private fun subStep(s: HungLocState, dt: Float, events: MutableList<HungLocEvent>) {
        s.elapsedSec += dt
        if (s.invincibleSec > 0f) s.invincibleSec = (s.invincibleSec - dt).coerceAtLeast(0f)
        if (s.magnetSec > 0f) s.magnetSec = (s.magnetSec - dt).coerceAtLeast(0f)

        // Di chuyển nhân vật
        val dragTarget = s.targetPlayerX
        if (dragTarget != null) {
            val clamped = clampPlayerX(s, dragTarget)
            val diff = clamped - s.playerX
            val maxMove = 1400f * dt
            s.playerX = if (abs(diff) <= maxMove) clamped else s.playerX + if (diff > 0) maxMove else -maxMove
        } else if (s.moveDir != 0) {
            s.playerX = clampPlayerX(s, s.playerX + s.moveDir * PLAYER_BUTTON_SPEED_DP * dt)
        }

        // Sinh vật phẩm mới
        s.nextSpawnInSec -= dt
        if (s.nextSpawnInSec <= 0f) {
            spawnItem(s)
            val progress = (s.elapsedSec / 65f).coerceIn(0f, 1f)
            val baseInterval = START_SPAWN_INTERVAL_SEC -
                (START_SPAWN_INTERVAL_SEC - MIN_SPAWN_INTERVAL_SEC) * progress
            val jitter = 0.78f + s.rng.nextFloat() * 0.44f
            s.nextSpawnInSec = (baseInterval * jitter).coerceAtLeast(0.28f)
        }

        val basketY = catcherY(s)
        val basketHalfW = BASKET_WIDTH_DP * 0.5f
        val basketHalfH = BASKET_HEIGHT_DP * 0.5f + 6f
        val missFloorY = (basketY + 64f).coerceAtMost(s.worldHeight - 20f)

        for (item in s.items) {
            if (item.resolved) continue

            // Nam châm kéo lộc về phía giỏ khi đang kích hoạt
            if (s.magnetSec > 0f && !item.type.isHazard) {
                val dx = s.playerX - item.x
                val dy = basketY - item.y
                val dist = hypot(dx, dy)
                if (dist in 1f..MAGNET_PULL_RADIUS_DP) {
                    val pull = MAGNET_PULL_SPEED_DP * dt
                    item.x += (dx / dist) * pull
                    item.y += (dy / dist) * pull * 0.45f
                }
            }

            item.y += item.vy * dt
            item.rotationDeg += item.vRot * dt

            // Kiểm tra va chạm với giỏ Lộc
            val hitX = abs(item.x - s.playerX) <= basketHalfW + item.type.radiusDp * 0.65f
            val hitY = abs(item.y - basketY) <= basketHalfH + item.type.radiusDp * 0.65f

            if (hitX && hitY) {
                item.resolved = true
                if (item.type.isHazard) {
                    handleHazardHit(s, item, events)
                    if (s.isOver) return
                } else {
                    handleGoodCatch(s, item, events)
                }
                continue
            }

            // Rơi qua đáy sân chơi
            if (item.y - item.type.radiusDp > missFloorY) {
                item.resolved = true
                if (item.type.isHazard) {
                    s.dodgedFirecrackers++
                    s.score += DODGE_PHAO_POINTS
                    events += HungLocEvent.DodgedFirecracker(s.dodgedFirecrackers, DODGE_PHAO_POINTS)
                } else if (s.combo > 0) {
                    val lost = s.combo
                    s.combo = 0
                    if (lost >= 3) events += HungLocEvent.ComboLost(lost)
                }
            }
        }

        s.items.removeAll { it.resolved }
    }

    private fun handleGoodCatch(
        s: HungLocState,
        item: FallingObject,
        events: MutableList<HungLocEvent>
    ) {
        val oldMult = s.comboMultiplier
        s.combo++
        if (s.combo > s.maxCombo) s.maxCombo = s.combo
        val newMult = s.comboMultiplier

        val points = item.type.basePoints * newMult
        s.score += points

        var xuAdded = item.type.xuReward
        if (item.type == FallingItemType.GOLD) {
            s.goldCaughtSinceBonusXu++
            if (s.goldCaughtSinceBonusXu >= GOLD_PER_BONUS_XU) {
                s.goldCaughtSinceBonusXu = 0
                xuAdded += 1
            }
        }
        val remainingCap = (MAX_XU_PER_RUN - s.xu).coerceAtLeast(0)
        val grantedXu = xuAdded.coerceAtMost(remainingCap)
        s.xu += grantedXu

        s.collectedCounts[item.type] = (s.collectedCounts[item.type] ?: 0) + 1
        events += HungLocEvent.Caught(
            type = item.type,
            points = points,
            xuEarned = grantedXu,
            combo = s.combo,
            multiplier = newMult,
            x = item.x,
            y = item.y
        )
        if (newMult > oldMult) {
            events += HungLocEvent.ComboMilestone(newMult)
        }
    }

    private fun handleHazardHit(
        s: HungLocState,
        item: FallingObject,
        events: MutableList<HungLocEvent>
    ) {
        if (s.invincibleSec > 0f) return

        if (s.shieldCharges > 0) {
            s.shieldCharges--
            s.invincibleSec = INVINCIBLE_HIT_SEC
            events += HungLocEvent.HitFirecracker(s.lives, shieldAbsorbed = true, x = item.x, y = item.y)
            return
        }

        s.lives = (s.lives - 1).coerceAtLeast(0)
        if (s.combo >= 3) {
            events += HungLocEvent.ComboLost(s.combo)
        }
        s.combo = 0
        s.invincibleSec = INVINCIBLE_HIT_SEC
        events += HungLocEvent.HitFirecracker(s.lives, shieldAbsorbed = false, x = item.x, y = item.y)

        if (s.lives <= 0) {
            s.isOver = true
            events += HungLocEvent.GameOver
        }
    }

    private fun spawnItem(s: HungLocState) {
        val rng = s.rng
        val margin = 28f
        val usableWidth = (s.worldWidth - margin * 2f).coerceAtLeast(80f)

        val progress = (s.elapsedSec / 65f).coerceIn(0f, 1f)
        val hazardChance = (0.14f + 0.16f * progress).coerceAtMost(0.30f)

        val recentHazardsNearTop = s.items.count { it.type.isHazard && it.y < 110f }
        val roll = rng.nextFloat()
        val type = if (recentHazardsNearTop < 2 && roll < hazardChance) {
            FallingItemType.PHAO
        } else {
            val itemRoll = rng.nextFloat()
            when {
                itemRoll < 0.50f -> FallingItemType.GOLD
                itemRoll < 0.80f -> FallingItemType.LIXI
                else -> FallingItemType.BANH_CHUNG
            }
        }

        // Tránh thả sát mép và tránh hai pháo rơi thành bức tường không né nổi
        var x = margin + rng.nextFloat() * usableWidth
        if (type.isHazard) {
            val nearHazard = s.items.firstOrNull { it.type.isHazard && it.y < 140f }
            if (nearHazard != null && abs(nearHazard.x - x) < 76f) {
                x = if (nearHazard.x < s.worldWidth * 0.5f) {
                    (nearHazard.x + 90f).coerceAtMost(s.worldWidth - margin)
                } else {
                    (nearHazard.x - 90f).coerceAtLeast(margin)
                }
            }
        }

        val baseSpeed = (BASE_FALL_SPEED_DP + SPEED_RAMP_PER_SEC * s.elapsedSec).coerceAtMost(MAX_FALL_SPEED_DP)
        val speedJitter = 0.90f + rng.nextFloat() * 0.22f
        val vy = baseSpeed * type.fallSpeedMultiplier * speedJitter
        val vRot = if (type == FallingItemType.GOLD) 0f else (rng.nextFloat() - 0.5f) * 32f

        s.items += FallingObject(
            id = s.nextItemId++,
            type = type,
            x = x,
            y = -type.radiusDp - 10f,
            vy = vy,
            rotationDeg = (rng.nextFloat() - 0.5f) * 14f,
            vRot = vRot
        )
    }

    private fun clampPlayerX(s: HungLocState, x: Float): Float {
        val minX = PLAYER_HALF_WIDTH_DP + 6f
        val maxX = (s.worldWidth - PLAYER_HALF_WIDTH_DP - 6f).coerceAtLeast(minX)
        return x.coerceIn(minX, maxX)
    }
}
