package online.duolap.tetviet.game.xo.ui

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import online.duolap.tetviet.game.xo.engine.XoEngine
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Bàn cờ X-O (3×3 hoặc caro 12×12) vẽ bằng Canvas: khung, 9 ô bo góc, hoạ tiết chìm, quân cờ (bitmap dựng sẵn từ vector của
 * [XoPieceSet]), quân mới nảy lên, ô vừa đi được tô sáng, đường thắng vẽ dần có quầng sáng.
 * [previewMode] = true: bàn mẫu không chạm được (Cửa hàng).
 */
class XoBoardView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    fun interface OnCellTapListener { fun onCellTap(cell: Int) }

    var listener: OnCellTapListener? = null
    var previewMode = false
    /** Cho phép chạm (tắt khi máy / đối thủ đang đi hoặc ván đã xong). */
    var inputEnabled = true

    var theme: XoBoardTheme = XoBoardTheme.SON_MAI
        set(value) { field = value; rebuildShaders(); invalidate() }

    /** Số ô mỗi cạnh: 3 (ô bo góc) hoặc 12 (lưới caro). Đổi thì bàn được xoá. */
    var boardSize: Int = XoEngine.SIZE_CLASSIC
        set(value) {
            if (field == value) return
            field = value
            board = IntArray(value * value)
            pieceScale = FloatArray(value * value) { 1f }
            cellRects = Array(value * value) { RectF() }
            clearWin()
            lastMove = -1
            if (width > 0) { layoutCells(width, height); rebuildShaders(); renderPieces() }
            invalidate()
        }

    /** Bộ quân của X và của O (online: mỗi bên một bộ). */
    private var xSet: XoPieceSet = XoPieceSet.CLASSIC
    private var oSet: XoPieceSet = XoPieceSet.CLASSIC

    private var board = IntArray(9)
    private var pieceScale = FloatArray(9) { 1f }
    private var lastMove = -1
    private var winLine: IntArray? = null
    private var winProgress = 0f
    private var winPulse = 0f
    private var pressedCell = -1

    private val d = resources.displayMetrics.density
    private val boardRect = RectF()
    private var cellRects = Array(9) { RectF() }
    private val innerRect = RectF()
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val isCaro get() = boardSize > XoEngine.SIZE_CLASSIC
    private var xBitmap: Bitmap? = null
    private var oBitmap: Bitmap? = null

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x55000000
        maskFilter = BlurMaskFilter(10 * d, BlurMaskFilter.Blur.NORMAL)
    }
    private val framePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val frameInnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.2f * d }
    private val boardPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val patternPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f * d }
    private val winGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
        maskFilter = BlurMaskFilter(8 * d, BlurMaskFilter.Blur.NORMAL)
    }
    private val winPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private var winAnimator: ValueAnimator? = null
    private var pulseAnimator: ValueAnimator? = null

    init {
        // BlurMaskFilter (bóng đổ, quầng sáng đường thắng) cần vẽ phần mềm. Paint của lớp phải là null:
        // truyền paint có alpha vào đây sẽ làm mờ cả bàn cờ.
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    fun setPieceSets(x: XoPieceSet, o: XoPieceSet) {
        xSet = x
        oSet = o
        renderPieces()
        invalidate()
    }

    /** Đặt cả bàn cờ (không hiệu ứng), ví dụ khi bắt đầu ván mới hoặc nhận bàn cờ online. */
    fun setBoard(cells: IntArray, last: Int = -1, line: IntArray? = null) {
        if (cells.size != board.size) boardSize = XoEngine.sizeOf(cells)
        val newCell = board.indices.firstOrNull { board[it] == XoEngine.EMPTY && cells[it] != XoEngine.EMPTY }
        cells.copyInto(board)
        lastMove = last
        if (newCell != null && newCell == last) animatePiece(newCell) else pieceScale.fill(1f)
        if (line != null && winLine == null) showWinLine(line) else if (line == null) clearWin()
        invalidate()
    }

    fun reset() {
        board.fill(XoEngine.EMPTY)
        pieceScale.fill(1f)
        lastMove = -1
        clearWin()
        invalidate()
    }

    private fun clearWin() {
        winAnimator?.cancel()
        pulseAnimator?.cancel()
        winLine = null
        winProgress = 0f
        winPulse = 0f
    }

    private fun animatePiece(cell: Int) {
        pieceScale[cell] = 0f
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 320
            interpolator = OvershootInterpolator(2.6f)
            addUpdateListener { pieceScale[cell] = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    private fun showWinLine(line: IntArray) {
        winLine = line
        winAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 520
            startDelay = 260
            interpolator = DecelerateInterpolator()
            addUpdateListener { winProgress = it.animatedValue as Float; invalidate() }
            start()
        }
        pulseAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 900
            startDelay = 700
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            addUpdateListener { winPulse = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        val size = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) w else min(w, h)
        setMeasuredDimension(size, size)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        layoutCells(w, h)
        rebuildShaders()
        renderPieces()
    }

    private fun layoutCells(w: Int, h: Int) {
        val pad = (if (previewMode) 4 else 10) * d
        boardRect.set(pad, pad, w - pad, h - pad)
        val frame = boardRect.width() * (if (isCaro) 0.035f else 0.045f)
        innerRect.set(boardRect.left + frame, boardRect.top + frame, boardRect.right - frame, boardRect.bottom - frame)
        val n = boardSize
        // 3×3: ô rời có khe; caro: lưới liền, chừa lề nhỏ
        val gap = if (isCaro) 0f else innerRect.width() * 0.03f
        val margin = if (isCaro) innerRect.width() * 0.02f else gap
        val cell = (innerRect.width() - margin * 2 - gap * (n - 1)) / n
        for (i in 0 until n * n) {
            val r = i / n
            val c = i % n
            val l = innerRect.left + margin + c * (cell + gap)
            val t = innerRect.top + margin + r * (cell + gap)
            cellRects[i].set(l, t, l + cell, t + cell)
        }
    }

    private fun rebuildShaders() {
        if (width == 0) return
        boardPaint.shader = LinearGradient(0f, boardRect.top, 0f, boardRect.bottom, theme.boardTop, theme.boardBottom, Shader.TileMode.CLAMP)
        framePaint.color = theme.frame
        frameInnerPaint.color = theme.frame
        cellPaint.color = theme.cell
        patternPaint.color = theme.pattern
        highlightPaint.color = theme.winLine
        winPaint.color = theme.winLine
        winGlowPaint.color = theme.winLine
        val cw = cellRects[0].width()
        winPaint.strokeWidth = cw * (if (isCaro) 0.16f else 0.085f)
        winGlowPaint.strokeWidth = cw * (if (isCaro) 0.4f else 0.2f)
        highlightPaint.strokeWidth = if (isCaro) 1.8f * d else 2.5f * d
        gridPaint.color = theme.frame
        gridPaint.alpha = 110
        gridPaint.strokeWidth = 1f * d
    }

    private fun renderPieces() {
        if (width == 0) return
        val size = (cellRects[0].width() * (if (isCaro) 0.86f else 0.74f)).toInt().coerceAtLeast(1)
        xBitmap = render(xSet.xRes, size)
        oBitmap = render(oSet.oRes, size)
    }

    private fun render(res: Int, size: Int): Bitmap {
        val bmp = createBitmap(size, size)
        ContextCompat.getDrawable(context, res)!!.apply { setBounds(0, 0, size, size); draw(Canvas(bmp)) }
        return bmp
    }

    override fun onDraw(canvas: Canvas) {
        if (width == 0) return
        val radius = boardRect.width() * 0.07f
        // Bóng đổ + khung
        canvas.drawRoundRect(boardRect.left, boardRect.top + 6 * d, boardRect.right, boardRect.bottom + 6 * d, radius, radius, shadowPaint)
        canvas.drawRoundRect(boardRect, radius, radius, framePaint)
        val frame = innerRect.left - boardRect.left
        val inner = innerRect
        canvas.drawRoundRect(inner, radius * 0.7f, radius * 0.7f, boardPaint)
        canvas.drawRoundRect(
            inner.left + frame * 0.35f, inner.top + frame * 0.35f, inner.right - frame * 0.35f, inner.bottom - frame * 0.35f,
            radius * 0.55f, radius * 0.55f, frameInnerPaint
        )
        drawPattern(canvas, inner)

        if (isCaro) {
            // Lưới caro: nền ô liền + đường kẻ
            val first = cellRects[0]
            val last = cellRects[cellRects.size - 1]
            cellPaint.color = theme.cell
            canvas.drawRect(first.left, first.top, last.right, last.bottom, cellPaint)
            val n = boardSize
            for (k in 0..n) {
                val x = first.left + k * first.width()
                val y = first.top + k * first.height()
                canvas.drawLine(x, first.top, x, last.bottom, gridPaint)
                canvas.drawLine(first.left, y, last.right, y, gridPaint)
            }
            if (pressedCell >= 0 && board[pressedCell] == XoEngine.EMPTY) {
                cellPaint.color = theme.cellPressed
                canvas.drawRect(cellRects[pressedCell], cellPaint)
            }
            if (lastMove >= 0 && winLine == null) canvas.drawRect(cellRects[lastMove], highlightPaint)
        } else {
            val cr = cellRects[0].width() * 0.16f
            for (i in board.indices) {
                val r = cellRects[i]
                cellPaint.color = if (i == pressedCell && board[i] == XoEngine.EMPTY) theme.cellPressed else theme.cell
                canvas.drawRoundRect(r, cr, cr, cellPaint)
                if (i == lastMove && winLine == null) canvas.drawRoundRect(r, cr, cr, highlightPaint)
            }
        }

        // Quân
        val line = winLine
        for (i in board.indices) {
            val bmp = when (board[i]) {
                XoEngine.X -> xBitmap
                XoEngine.O -> oBitmap
                else -> null
            } ?: continue
            val r = cellRects[i]
            var s = pieceScale[i]
            if (line != null && i in line) s *= 1f + 0.08f * winPulse
            val w = bmp.width * s
            val h = bmp.height * s
            bitmapPaint.alpha = if (line != null && i !in line) 120 else 255
            canvas.drawBitmap(bmp, null, RectF(r.centerX() - w / 2, r.centerY() - h / 2, r.centerX() + w / 2, r.centerY() + h / 2), bitmapPaint)
        }
        bitmapPaint.alpha = 255

        // Đường thắng
        if (line != null && winProgress > 0f) {
            val a = cellRects[line.first()]
            val b = cellRects[line.last()]
            val ext = a.width() * 0.32f
            val dx = b.centerX() - a.centerX()
            val dy = b.centerY() - a.centerY()
            val len = kotlin.math.hypot(dx, dy).coerceAtLeast(1f)
            val sx = a.centerX() - dx / len * ext
            val sy = a.centerY() - dy / len * ext
            val ex = b.centerX() + dx / len * ext
            val ey = b.centerY() + dy / len * ext
            val px = sx + (ex - sx) * winProgress
            val py = sy + (ey - sy) * winProgress
            canvas.drawLine(sx, sy, px, py, winGlowPaint)
            canvas.drawLine(sx, sy, px, py, winPaint)
        }
    }

    /** Hoạ tiết chìm: hoa mai 5 cánh ở 4 góc và giữa các cạnh. */
    private fun drawPattern(canvas: Canvas, r: RectF) {
        val rad = r.width() * 0.05f
        val spots = listOf(
            r.left + rad * 1.6f to r.top + rad * 1.6f, r.right - rad * 1.6f to r.top + rad * 1.6f,
            r.left + rad * 1.6f to r.bottom - rad * 1.6f, r.right - rad * 1.6f to r.bottom - rad * 1.6f
        )
        for ((cx, cy) in spots) {
            for (k in 0 until 5) {
                val ang = (-90 + 72 * k) * PI / 180
                canvas.drawCircle(cx + (rad * 0.6f * cos(ang)).toFloat(), cy + (rad * 0.6f * sin(ang)).toFloat(), rad * 0.5f, patternPaint)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (previewMode || !inputEnabled) return false
        val cell = cellRects.indexOfFirst { it.contains(event.x, event.y) }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { pressedCell = cell; invalidate(); return true }
            MotionEvent.ACTION_MOVE -> if (cell != pressedCell) { pressedCell = -1; invalidate() }
            MotionEvent.ACTION_UP -> {
                val tapped = pressedCell
                pressedCell = -1
                invalidate()
                if (tapped >= 0 && tapped == cell && board[tapped] == XoEngine.EMPTY) {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    listener?.onCellTap(tapped)
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> { pressedCell = -1; invalidate() }
        }
        return true
    }

    override fun onDetachedFromWindow() {
        winAnimator?.cancel()
        pulseAnimator?.cancel()
        super.onDetachedFromWindow()
    }
}
