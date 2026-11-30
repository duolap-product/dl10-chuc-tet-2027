package online.duolap.tetviet.game.xo.engine

/**
 * Luật cờ X-O hai cỡ bàn (Kotlin thuần, có unit test). X đi trước; ô đánh số theo hàng từ 0.
 * - 3×3: 3 quân thẳng hàng là thắng.
 * - 12×12 (caro): 5 quân liên tiếp trở lên là thắng, theo luật caro Việt Nam: dãy bị chặn CẢ HAI ĐẦU bằng quân
 *   đối thủ thì không tính ([BLOCK_BOTH_ENDS]); mép bàn không tính là bị chặn.
 * Đầy bàn mà chưa ai thắng là hoà.
 */
object XoEngine {
    const val EMPTY = 0
    const val X = 1
    const val O = 2

    const val SIZE_CLASSIC = 3
    const val SIZE_CARO = 12

    /** Luật caro Việt Nam cho bàn lớn: 5 quân bị chặn hai đầu không thắng. Đặt false để chơi luật tự do. */
    const val BLOCK_BOTH_ENDS = true

    /** 8 đường thắng của bàn 3×3 (máy 3×3 dùng). */
    val LINES: List<IntArray> = listOf(
        intArrayOf(0, 1, 2), intArrayOf(3, 4, 5), intArrayOf(6, 7, 8),
        intArrayOf(0, 3, 6), intArrayOf(1, 4, 7), intArrayOf(2, 5, 8),
        intArrayOf(0, 4, 8), intArrayOf(2, 4, 6)
    )

    private val DIRS = arrayOf(intArrayOf(0, 1), intArrayOf(1, 0), intArrayOf(1, 1), intArrayOf(1, -1))

    fun winLengthFor(size: Int) = if (size <= SIZE_CLASSIC) size else 5

    fun newGame(firstPlayer: Int = X, size: Int = SIZE_CLASSIC): XoState = XoState(size, firstPlayer)

    fun other(mark: Int) = if (mark == X) O else X

    /** Đánh vào ô [cell] cho bên đang tới lượt. Trả về false nếu nước đi không hợp lệ. */
    fun play(state: XoState, cell: Int): Boolean {
        if (state.isOver || cell !in state.board.indices || state.board[cell] != EMPTY) return false
        state.board[cell] = state.currentTurn
        state.moves += cell
        val line = winningLineThrough(state.board, state.size, cell)
        when {
            line != null -> {
                state.winner = state.board[cell]
                state.winLine = line
            }
            state.board.none { it == EMPTY } -> state.isDraw = true
            else -> state.currentTurn = other(state.currentTurn)
        }
        return true
    }

    /** Dãy thắng đi qua ô [cell] (vừa đánh), hoặc null. */
    fun winningLineThrough(board: IntArray, size: Int, cell: Int): IntArray? {
        val mark = board[cell]
        if (mark == EMPTY) return null
        val need = winLengthFor(size)
        val r0 = cell / size
        val c0 = cell % size
        for ((dr, dc) in DIRS) {
            val run = ArrayList<Int>(need + 2)
            run += cell
            // lùi về một phía
            var r = r0 - dr; var c = c0 - dc
            while (r in 0 until size && c in 0 until size && board[r * size + c] == mark) { run.add(0, r * size + c); r -= dr; c -= dc }
            val beforeBlocked = r in 0 until size && c in 0 until size && board[r * size + c] == other(mark)
            // tiến về phía kia
            r = r0 + dr; c = c0 + dc
            while (r in 0 until size && c in 0 until size && board[r * size + c] == mark) { run += r * size + c; r += dr; c += dc }
            val afterBlocked = r in 0 until size && c in 0 until size && board[r * size + c] == other(mark)
            if (run.size < need) continue
            if (size > SIZE_CLASSIC && BLOCK_BOTH_ENDS && beforeBlocked && afterBlocked) continue
            return run.toIntArray()
        }
        return null
    }

    /** Tìm dãy thắng bất kỳ trên bàn (dùng khi dựng lại bàn từ Firestore). */
    fun winningLine(board: IntArray, size: Int = sizeOf(board)): IntArray? {
        if (size == SIZE_CLASSIC) {
            return LINES.firstOrNull { (a, b, c) -> board[a] != EMPTY && board[a] == board[b] && board[b] == board[c] }
        }
        for (cell in board.indices) {
            if (board[cell] == EMPTY) continue
            winningLineThrough(board, size, cell)?.let { return it }
        }
        return null
    }

    fun emptyCells(board: IntArray): List<Int> = board.indices.filter { board[it] == EMPTY }

    fun sizeOf(board: IntArray): Int = when (board.size) {
        SIZE_CARO * SIZE_CARO -> SIZE_CARO
        else -> SIZE_CLASSIC
    }

    /** Dựng lại trạng thái từ bàn cờ (chế độ online, bàn cờ đến từ Firestore). */
    fun fromBoard(board: IntArray, currentTurn: Int): XoState {
        val size = sizeOf(board)
        val s = XoState(size, currentTurn)
        board.copyInto(s.board)
        winningLine(s.board, size)?.let { s.winner = s.board[it[0]]; s.winLine = it }
        if (s.winner == EMPTY && s.board.none { it == EMPTY }) s.isDraw = true
        return s
    }
}

class XoState(val size: Int = XoEngine.SIZE_CLASSIC, var currentTurn: Int = XoEngine.X) {
    val board = IntArray(size * size)
    var winner: Int = XoEngine.EMPTY
    /** Các ô của dãy thắng, theo thứ tự trên đường thẳng. */
    var winLine: IntArray? = null
    var isDraw = false
    /** Thứ tự các ô đã đánh. */
    val moves = ArrayList<Int>()

    val isOver: Boolean get() = winner != XoEngine.EMPTY || isDraw

    fun copy(): XoState = XoState(size, currentTurn).also { c ->
        board.copyInto(c.board)
        c.winner = winner
        c.winLine = winLine
        c.isDraw = isDraw
        c.moves.addAll(moves)
    }
}
