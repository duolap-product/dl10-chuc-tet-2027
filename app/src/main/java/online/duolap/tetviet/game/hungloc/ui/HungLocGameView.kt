package online.duolap.tetviet.game.hungloc.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import online.duolap.tetviet.R
import online.duolap.tetviet.game.dephi.ui.GoatSkin
import online.duolap.tetviet.game.hungloc.engine.FallingItemType
import online.duolap.tetviet.game.hungloc.engine.HungLocEngine
import online.duolap.tetviet.game.hungloc.engine.HungLocEvent
import online.duolap.tetviet.game.hungloc.engine.HungLocState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Canvas 60fps cho game "Hứng Lộc Đón Xuân": cảnh sân Tết đêm giao thừa, vật phẩm rơi có vệt sáng,
 * chú dê cầm giỏ Lộc, hạt lấp lánh và chữ "+điểm" bay lên (không cấp phát mới trong onDraw).
 */
class HungLocGameView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs), Choreographer.FrameCallback {

    interface Listener {
        fun onTick(state: HungLocState)
        fun onEvent(event: HungLocEvent)
        fun onPlayerInteracted()
    }

    enum class Mode { READY, RUNNING, PAUSED, OVER }

    var listener: Listener? = null
    var mode: Mode = Mode.READY
        private set

    var state: HungLocState = HungLocEngine.newGame(seed = 0L)
        private set

    private val density = resources.displayMetrics.density

    var skin: GoatSkin = GoatSkin.AO_DAI
        set(value) {
            if (field == value) return
            field = value
            if (width > 0) renderGoatBitmaps()
            invalidate()
        }

    private var lastFrameNanos = 0L
    private var looping = false
    private var ambientSec = 0f
    private var shakeSec = 0f
    private var facingRight = true
    private var lastPlayerX = 0f

    // Drag state
    private var lastTouchX = 0f
    private var touchMoved = false
    private var hasReportedInteraction = false

    // Cached bitmaps
    private var bgBitmap: Bitmap? = null
    private var goatIdleBitmap: Bitmap? = null
    private var goatWalkBitmap: Bitmap? = null
    private var basketBitmap: Bitmap? = null
    private val itemBitmaps = HashMap<FallingItemType, Bitmap>()

    // Paints (khởi tạo một lần)
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#44000000") }
    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#D32F2F") }
    private val badgeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFE082")
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
    }
    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        textSize = 11f * density
        typeface = ResourcesCompat.getFont(context, R.font.arimo_bold)
    }
    private val fireworkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val popupPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 15f * density
        typeface = ResourcesCompat.getFont(context, R.font.arimo_bold)
        setShadowLayer(3f * density, 0f, 1.5f * density, Color.parseColor("#CC000000"))
    }

    // Fixed particle & popup pools
    private val maxParticles = 72
    private val px = FloatArray(maxParticles)
    private val py = FloatArray(maxParticles)
    private val pvx = FloatArray(maxParticles)
    private val pvy = FloatArray(maxParticles)
    private val plife = FloatArray(maxParticles)
    private val pcolor = IntArray(maxParticles)

    private val maxPopups = 10
    private val popX = FloatArray(maxPopups)
    private val popY = FloatArray(maxPopups)
    private val popLife = FloatArray(maxPopups)
    private val popColor = IntArray(maxPopups)
    private val popText = arrayOfNulls<String>(maxPopups)
    private val fxRandom = Random(11)

    // Twinkling stars
    private val starX = floatArrayOf(0.14f, 0.28f, 0.44f, 0.62f, 0.78f, 0.89f, 0.21f, 0.53f, 0.71f)
    private val starY = floatArrayOf(0.08f, 0.14f, 0.06f, 0.12f, 0.09f, 0.16f, 0.21f, 0.18f, 0.22f)

    init {
        isClickable = true
        isFocusable = true
    }

    fun newGame(useShield: Boolean = false, useMagnet: Boolean = false) {
        val wDp = if (width > 0) width / density else 360f
        val hDp = if (height > 0) height / density else 640f
        state = HungLocEngine.newGame(
            worldWidth = wDp,
            worldHeight = hDp,
            useShield = useShield,
            useMagnet = useMagnet
        )
        lastPlayerX = state.playerX
        plife.fill(0f)
        popLife.fill(0f)
        shakeSec = 0f
        hasReportedInteraction = false
        mode = Mode.RUNNING
        startLoop()
    }

    fun setMoveDirection(dir: Int) {
        if (mode != Mode.RUNNING) return
        if (dir != 0) {
            HungLocEngine.clearDragTarget(state)
            reportInteraction()
        }
        state.moveDir = dir.coerceIn(-1, 1)
    }

    fun revive(): Boolean {
        if (mode != Mode.OVER || !HungLocEngine.revive(state)) return false
        plife.fill(0f)
        shakeSec = 0f
        mode = Mode.RUNNING
        lastFrameNanos = 0L
        startLoop()
        return true
    }

    fun pause() {
        if (mode == Mode.RUNNING) {
            state.moveDir = 0
            mode = Mode.PAUSED
        }
    }

    fun resume() {
        if (mode == Mode.PAUSED) {
            mode = Mode.RUNNING
            lastFrameNanos = 0L
        }
    }

    fun stopToReady() {
        mode = Mode.READY
        state.moveDir = 0
        invalidate()
    }

    fun setVisibleToUser(visible: Boolean) {
        if (visible) startLoop() else stopLoop()
    }

    private fun reportInteraction() {
        if (!hasReportedInteraction) {
            hasReportedInteraction = true
            listener?.onPlayerInteracted()
        }
    }

    private fun startLoop() {
        if (looping || !isAttachedToWindow) return
        looping = true
        lastFrameNanos = 0L
        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun stopLoop() {
        looping = false
        Choreographer.getInstance().removeFrameCallback(this)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startLoop()
    }

    override fun onDetachedFromWindow() {
        stopLoop()
        super.onDetachedFromWindow()
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!looping) return
        val dtMs = if (lastFrameNanos == 0L) 16L else ((frameTimeNanos - lastFrameNanos) / 1_000_000L).coerceIn(1L, 50L)
        lastFrameNanos = frameTimeNanos
        val dtSec = dtMs / 1000f
        ambientSec += dtSec
        if (shakeSec > 0f) shakeSec = (shakeSec - dtSec).coerceAtLeast(0f)

        if (mode == Mode.RUNNING) {
            val prevX = state.playerX
            val events = HungLocEngine.step(state, dtMs)
            val dx = state.playerX - prevX
            if (dx > 0.25f) facingRight = true else if (dx < -0.25f) facingRight = false
            lastPlayerX = state.playerX

            for (ev in events) {
                when (ev) {
                    is HungLocEvent.Caught -> {
                        val color = when (ev.type) {
                            FallingItemType.GOLD -> Color.parseColor("#FFD54F")
                            FallingItemType.LIXI -> Color.parseColor("#FF7043")
                            FallingItemType.BANH_CHUNG -> Color.parseColor("#81C784")
                            FallingItemType.PHAO -> Color.RED
                        }
                        spawnParticles(ev.x * density, ev.y * density, color, 12)
                        val text = if (ev.xuEarned > 0) "+${ev.points} · +${ev.xuEarned} xu" else "+${ev.points}"
                        spawnPopup(ev.x * density, (ev.y - 16f) * density, text, Color.parseColor("#FFF3B0"))
                    }
                    is HungLocEvent.HitFirecracker -> {
                        val color = if (ev.shieldAbsorbed) Color.parseColor("#4FC3F7") else Color.parseColor("#FF5252")
                        spawnParticles(ev.x * density, ev.y * density, color, 20)
                        if (!ev.shieldAbsorbed) {
                            shakeSec = 0.28f
                            spawnPopup(ev.x * density, (ev.y - 18f) * density, "-1 ❤️", Color.parseColor("#FF8A80"))
                        } else {
                            spawnPopup(ev.x * density, (ev.y - 18f) * density, "🛡", Color.parseColor("#81D4FA"))
                        }
                    }
                    is HungLocEvent.DodgedFirecracker -> {
                        spawnPopup(state.playerX * density, (HungLocEngine.catcherY(state) - 54f) * density, "+${ev.bonusPoints}", Color.parseColor("#B9F6CA"))
                    }
                    HungLocEvent.GameOver -> {
                        mode = Mode.OVER
                    }
                    is HungLocEvent.ComboLost, is HungLocEvent.ComboMilestone -> Unit
                }
                listener?.onEvent(ev)
            }
            listener?.onTick(state)
        }

        updateFx(dtSec)
        invalidate()
        if (looping) Choreographer.getInstance().postFrameCallback(this)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (mode != Mode.RUNNING) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastTouchX = event.x
                touchMoved = false
                HungLocEngine.setDragPosition(state, state.playerX)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dxPx = event.x - lastTouchX
                if (abs(dxPx) > 2f * density) touchMoved = true
                lastTouchX = event.x
                val nextDp = (state.targetPlayerX ?: state.playerX) + dxPx / density
                HungLocEngine.setDragPosition(state, nextDp)
                if (touchMoved) reportInteraction()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!touchMoved) {
                    // Chạm nhanh sang trái/phải thì di chuyển giỏ tới vị trí chạm
                    HungLocEngine.setDragPosition(state, event.x / density)
                    reportInteraction()
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        state.worldWidth = w / density
        state.worldHeight = h / density
        state.playerX = state.playerX.coerceIn(
            HungLocEngine.PLAYER_HALF_WIDTH_DP + 6f,
            (state.worldWidth - HungLocEngine.PLAYER_HALF_WIDTH_DP - 6f).coerceAtLeast(50f)
        )

        renderBackgroundBitmap(w, h)
        renderGoatBitmaps()
        renderItemBitmaps()
    }

    private fun renderBackgroundBitmap(w: Int, h: Int) {
        val bmp = createBitmap(w, h)
        val c = Canvas(bmp)

        val floorTop = h - (HungLocEngine.CATCHER_BOTTOM_OFFSET_DP - 34f) * density
        // 1. Bầu trời hoàng hôn / đêm giao thừa ấm áp
        val skyPaint = Paint().apply {
            shader = LinearGradient(
                0f, 0f, 0f, floorTop,
                intArrayOf(
                    Color.parseColor("#161A48"),
                    Color.parseColor("#4B1740"),
                    Color.parseColor("#8E1F32"),
                    Color.parseColor("#C7522A")
                ),
                floatArrayOf(0f, 0.42f, 0.78f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        c.drawRect(0f, 0f, w.toFloat(), floorTop, skyPaint)

        // 2. Mái đình / nhà cổ xa
        val roofPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#3B0A1A") }
        val roofPath = Path().apply {
            moveTo(0f, floorTop)
            lineTo(0f, floorTop - 92f * density)
            quadTo(w * 0.16f, floorTop - 134f * density, w * 0.34f, floorTop - 88f * density)
            lineTo(w * 0.66f, floorTop - 84f * density)
            quadTo(w * 0.84f, floorTop - 130f * density, w.toFloat(), floorTop - 88f * density)
            lineTo(w.toFloat(), floorTop)
            close()
        }
        c.drawPath(roofPath, roofPaint)

        // Ánh đèn ấm cửa sổ đình
        val winGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#44FFB74D") }
        c.drawCircle(w * 0.16f, floorTop - 42f * density, 28f * density, winGlow)
        c.drawCircle(w * 0.84f, floorTop - 40f * density, 28f * density, winGlow)

        // 3. Cành hoa đào bên trái & hoa mai bên phải
        val branchLeft = ContextCompat.getDrawable(context, R.drawable.ic_bg_blossom_branch_left)
        branchLeft?.let {
            val bw = (130 * density).toInt()
            val bh = (130 * density).toInt()
            it.setBounds(-10, (h * 0.10f).toInt(), bw, (h * 0.10f).toInt() + bh)
            it.alpha = 210
            it.draw(c)
        }
        val branchRight = ContextCompat.getDrawable(context, R.drawable.ic_bg_blossom_branch_right)
        branchRight?.let {
            val bw = (120 * density).toInt()
            val bh = (120 * density).toInt()
            it.setBounds(w - bw + 10, (h * 0.16f).toInt(), w + 10, (h * 0.16f).toInt() + bh)
            it.alpha = 200
            it.draw(c)
        }

        // 4. Đèn lồng treo 2 bên hiên
        drawLantern(c, w * 0.10f, floorTop - 96f * density, 14f * density)
        drawLantern(c, w * 0.24f, floorTop - 78f * density, 11f * density)
        drawLantern(c, w * 0.90f, floorTop - 92f * density, 14f * density)
        drawLantern(c, w * 0.76f, floorTop - 76f * density, 11f * density)

        // 5. Nền sân gạch Tết ấm áp
        val floorPaint = Paint().apply {
            shader = LinearGradient(
                0f, floorTop, 0f, h.toFloat(),
                intArrayOf(
                    Color.parseColor("#B85A34"),
                    Color.parseColor("#8A361E"),
                    Color.parseColor("#571D12")
                ),
                null,
                Shader.TileMode.CLAMP
            )
        }
        c.drawRect(0f, floorTop, w.toFloat(), h.toFloat(), floorPaint)

        // Viền thềm & đường mạch gạch phối cảnh
        val tileLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#44300E07")
            strokeWidth = 1.4f * density
        }
        val curbPaint = Paint().apply { color = Color.parseColor("#D98A4E") }
        c.drawRect(0f, floorTop, w.toFloat(), floorTop + 4f * density, curbPaint)
        for (i in 1..4) {
            val ty = floorTop + (h - floorTop) * (i / 5f)
            c.drawLine(0f, ty, w.toFloat(), ty, tileLine)
        }
        for (col in -3..3) {
            val topX = w / 2f + col * (w / 6f)
            val botX = w / 2f + col * (w / 3.8f)
            c.drawLine(topX, floorTop, botX, h.toFloat(), tileLine)
        }

        bgBitmap = bmp
    }

    private fun drawLantern(c: Canvas, cx: Float, cy: Float, r: Float) {
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#4DFFB74D") }
        val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#D32F2F") }
        val cap = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFD54F") }
        c.drawCircle(cx, cy, r * 1.9f, glow)
        c.drawOval(RectF(cx - r * 0.85f, cy - r, cx + r * 0.85f, cy + r), body)
        c.drawRect(cx - r * 0.45f, cy - r - 3f * density, cx + r * 0.45f, cy - r + 2f * density, cap)
        c.drawRect(cx - r * 0.35f, cy + r - 2f * density, cx + r * 0.35f, cy + r + 3f * density, cap)
    }

    private fun renderGoatBitmaps() {
        val gw = (66f * density).toInt().coerceAtLeast(1)
        val gh = (62f * density).toInt().coerceAtLeast(1)
        goatIdleBitmap = rasterize(skin.run1, gw, gh)
        goatWalkBitmap = rasterize(skin.run2, gw, gh)

        val bw = (72f * density).toInt().coerceAtLeast(1)
        val bh = (42f * density).toInt().coerceAtLeast(1)
        basketBitmap = rasterize(R.drawable.ic_hl_basket, bw, bh)
    }

    private fun renderItemBitmaps() {
        itemBitmaps[FallingItemType.GOLD] = rasterize(R.drawable.ic_dp_gold, (36f * density).toInt(), (36f * density).toInt())
        itemBitmaps[FallingItemType.LIXI] = rasterize(R.drawable.ic_xo_lixi, (38f * density).toInt(), (38f * density).toInt())
        itemBitmaps[FallingItemType.BANH_CHUNG] = rasterize(R.drawable.ic_dp_banh_chung, (38f * density).toInt(), (38f * density).toInt())
        itemBitmaps[FallingItemType.PHAO] = rasterize(R.drawable.ic_dp_phao, (40f * density).toInt(), (40f * density).toInt())
    }

    private fun rasterize(@DrawableRes resId: Int, w: Int, h: Int): Bitmap {
        val d = ContextCompat.getDrawable(context, resId)!!
        val bmp = createBitmap(w.coerceAtLeast(1), h.coerceAtLeast(1))
        val c = Canvas(bmp)
        d.setBounds(0, 0, w, h)
        d.draw(c)
        return bmp
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return

        canvas.save()
        if (shakeSec > 0f) {
            val mag = 7f * density * (shakeSec / 0.28f)
            canvas.translate(sin(ambientSec * 65f) * mag, cos(ambientSec * 52f) * mag * 0.6f)
        }

        // 1. Nền sân Tết
        bgBitmap?.let { canvas.drawBitmap(it, 0f, 0f, null) }

        // 2. Sao lấp lánh và pháo hoa nhẹ trên trời
        drawSkyFireworks(canvas, w, h)

        // 3. Các vật phẩm rơi + vệt sáng
        for (item in state.items) {
            val ix = item.x * density
            val iy = item.y * density
            val bmp = itemBitmaps[item.type] ?: continue

            // Vệt tốc độ phía trên vật phẩm
            trailPaint.strokeWidth = 3f * density
            trailPaint.color = if (item.type.isHazard) Color.parseColor("#55FF5252") else Color.parseColor("#55FFE082")
            canvas.drawLine(ix, iy - 34f * density, ix, iy - 12f * density, trailPaint)

            canvas.save()
            canvas.translate(ix, iy)
            canvas.rotate(item.rotationDeg)
            canvas.drawBitmap(bmp, -bmp.width / 2f, -bmp.height / 2f, bitmapPaint)
            canvas.restore()

            // Biểu tượng cảnh báo '!' trên pháo nổ
            if (item.type.isHazard) {
                val badgeY = iy - bmp.height * 0.56f
                val badgeR = 8.5f * density
                canvas.drawCircle(ix, badgeY, badgeR, badgeBgPaint)
                canvas.drawCircle(ix, badgeY, badgeR, badgeStrokePaint)
                canvas.drawText("!", ix, badgeY + 4f * density, badgeTextPaint)
            }
        }

        // 4. Chú dê + Giỏ Lộc
        drawPlayer(canvas)

        // 5. Hạt lấp lánh & chữ "+điểm" bay lên
        drawParticlesAndPopups(canvas)

        canvas.restore()
    }

    private fun drawSkyFireworks(canvas: Canvas, w: Float, h: Float) {
        // Sao nhấp nháy
        for (i in starX.indices) {
            val alpha = (110 + 110 * sin(ambientSec * 2.4f + i * 1.1f)).toInt().coerceIn(30, 220)
            fireworkPaint.color = Color.argb(alpha, 255, 243, 196)
            canvas.drawCircle(w * starX[i], h * starY[i], (1.4f + (i % 2) * 0.6f) * density, fireworkPaint)
        }
        // Hai chùm pháo hoa mềm mại nở theo chu kỳ
        drawFireworkBurst(canvas, w * 0.22f, h * 0.21f, (ambientSec * 0.45f) % 1f, Color.parseColor("#FFD54F"))
        drawFireworkBurst(canvas, w * 0.78f, h * 0.16f, ((ambientSec * 0.45f) + 0.5f) % 1f, Color.parseColor("#FF8A80"))
    }

    private fun drawFireworkBurst(canvas: Canvas, cx: Float, cy: Float, phase: Float, color: Int) {
        if (phase > 0.75f) return
        val progress = phase / 0.75f
        val radius = (8f + 36f * progress) * density
        val alpha = ((1f - progress) * 180f).toInt().coerceIn(0, 180)
        fireworkPaint.color = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
        fireworkPaint.strokeWidth = 2f * density
        for (k in 0 until 10) {
            val angle = (k * (2f * PI / 10f)).toFloat()
            val inner = radius * 0.45f
            canvas.drawLine(
                cx + cos(angle) * inner,
                cy + sin(angle) * inner,
                cx + cos(angle) * radius,
                cy + sin(angle) * radius,
                fireworkPaint
            )
        }
    }

    private fun drawPlayer(canvas: Canvas) {
        val pxPx = state.playerX * density
        val basketY = HungLocEngine.catcherY(state) * density
        val goatY = basketY + 26f * density

        // Nhấp nháy khi đang bất tử sau khi dính pháo
        val blinkVisible = state.invincibleSec <= 0f || ((state.invincibleSec * 12f).toInt() % 2 == 0)
        if (!blinkVisible) return

        // Bóng dưới chân dê
        canvas.drawOval(
            pxPx - 30f * density,
            goatY + 24f * density,
            pxPx + 30f * density,
            goatY + 34f * density,
            shadowPaint
        )

        // Vòng bảo vệ Khiên / Nam châm
        if (state.shieldCharges > 0) {
            auraPaint.color = Color.parseColor("#884FC3F7")
            auraPaint.strokeWidth = 2.6f * density
            val r = (46f + 3f * sin(ambientSec * 5f)) * density
            canvas.drawCircle(pxPx, basketY + 8f * density, r, auraPaint)
        }
        if (state.magnetSec > 0f) {
            auraPaint.color = Color.parseColor("#88FFD54F")
            auraPaint.strokeWidth = 2.2f * density
            val pulse = (ambientSec * 2.5f) % 1f
            canvas.drawCircle(pxPx, basketY, (32f + 26f * pulse) * density, auraPaint)
        }

        // Chú dê
        val isMoving = state.moveDir != 0 || state.targetPlayerX != null
        val bob = if (isMoving) (-3f * density * abs(sin(ambientSec * 14f))) else (-1.5f * density * sin(ambientSec * 3f))
        val goatBmp = if (isMoving && ((ambientSec * 10).toInt() % 2 == 1)) goatWalkBitmap else goatIdleBitmap
        goatBmp?.let {
            canvas.save()
            canvas.translate(pxPx, goatY + bob)
            if (!facingRight) canvas.scale(-1f, 1f)
            canvas.drawBitmap(it, -it.width / 2f, -it.height / 2f, bitmapPaint)
            canvas.restore()
        }

        // Giỏ Lộc đặt phía trước tầm tay dê
        basketBitmap?.let {
            canvas.drawBitmap(
                it,
                pxPx - it.width / 2f,
                basketY - it.height * 0.45f + bob * 0.6f,
                bitmapPaint
            )
        }
    }

    private fun spawnParticles(x: Float, y: Float, color: Int, count: Int) {
        var left = count
        for (i in 0 until maxParticles) {
            if (plife[i] <= 0f) {
                val angle = fxRandom.nextFloat() * (2f * PI).toFloat()
                val speed = (60f + fxRandom.nextFloat() * 140f) * density
                px[i] = x
                py[i] = y
                pvx[i] = cos(angle) * speed
                pvy[i] = sin(angle) * speed - 40f * density
                plife[i] = 0.42f + fxRandom.nextFloat() * 0.22f
                pcolor[i] = color
                if (--left <= 0) break
            }
        }
    }

    private fun spawnPopup(x: Float, y: Float, text: String, color: Int) {
        for (i in 0 until maxPopups) {
            if (popLife[i] <= 0f) {
                popX[i] = x
                popY[i] = y
                popLife[i] = 0.72f
                popColor[i] = color
                popText[i] = text
                return
            }
        }
    }

    private fun updateFx(dt: Float) {
        for (i in 0 until maxParticles) {
            if (plife[i] > 0f) {
                plife[i] -= dt
                px[i] += pvx[i] * dt
                py[i] += pvy[i] * dt
                pvy[i] += 260f * density * dt
            }
        }
        for (i in 0 until maxPopups) {
            if (popLife[i] > 0f) {
                popLife[i] -= dt
                popY[i] -= 42f * density * dt
            }
        }
    }

    private fun drawParticlesAndPopups(canvas: Canvas) {
        for (i in 0 until maxParticles) {
            val life = plife[i]
            if (life > 0f) {
                val alpha = (life / 0.64f * 255f).toInt().coerceIn(0, 255)
                val c = pcolor[i]
                particlePaint.color = Color.argb(alpha, Color.red(c), Color.green(c), Color.blue(c))
                canvas.drawCircle(px[i], py[i], (2.8f + life * 3f) * density, particlePaint)
            }
        }
        for (i in 0 until maxPopups) {
            val life = popLife[i]
            val txt = popText[i]
            if (life > 0f && txt != null) {
                val alpha = (life / 0.72f * 255f).toInt().coerceIn(0, 255)
                val c = popColor[i]
                popupPaint.color = Color.argb(alpha, Color.red(c), Color.green(c), Color.blue(c))
                canvas.drawText(txt, popX[i], popY[i], popupPaint)
            }
        }
    }
}
