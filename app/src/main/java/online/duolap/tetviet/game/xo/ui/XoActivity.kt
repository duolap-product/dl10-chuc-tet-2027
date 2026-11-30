package online.duolap.tetviet.game.xo.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.firebase.firestore.ListenerRegistration
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import online.duolap.tetviet.R
import online.duolap.tetviet.ads.AdManager
import online.duolap.tetviet.ads.AdPlacement
import online.duolap.tetviet.ads.AppOpenGate
import online.duolap.tetviet.analytics.AppAnalytics
import online.duolap.tetviet.data.auth.AnonymousAuth
import online.duolap.tetviet.data.local.BauCuaPreferences
import online.duolap.tetviet.databinding.ActivityXoBinding
import online.duolap.tetviet.game.xo.ai.CaroBot
import online.duolap.tetviet.game.xo.ai.XoBot
import online.duolap.tetviet.game.xo.ai.XoDifficulty
import online.duolap.tetviet.game.xo.engine.XoEngine
import online.duolap.tetviet.game.xo.engine.XoPreferences
import online.duolap.tetviet.game.xo.engine.XoRewards
import online.duolap.tetviet.game.xo.engine.XoState
import online.duolap.tetviet.game.xo.online.XoOnlineManager
import online.duolap.tetviet.game.xo.online.XoRoom
import online.duolap.tetviet.game.xo.online.XoRoomException
import online.duolap.tetviet.views.CoinFlyAnimator
import online.duolap.tetviet.views.setSafeOnClickListener
import javax.inject.Inject
import kotlin.random.Random

/**
 * Cờ X-O Đón Tết: chơi với máy (3 mức), 2 người chung máy, hoặc online qua phòng Firestore.
 * Luật ở [XoEngine], máy ở [XoBot], bàn cờ ở [XoBoardView], phòng online ở [XoOnlineManager].
 *
 * Quảng cáo giống các game khác: [AdPlacement.XO_DOUBLE_COINS] trên thẻ kết quả, interstitial
 * [AdPlacement.XO_BREAK] chỉ khi đóng thẻ kết quả (Chơi tiếp với máy / 2 người, hoặc về menu).
 */
@AndroidEntryPoint
class XoActivity : AppCompatActivity() {

    @Inject lateinit var coinPrefs: BauCuaPreferences
    @Inject lateinit var adManager: AdManager

    private enum class Mode { BOT, LOCAL, ONLINE }

    private lateinit var binding: ActivityXoBinding
    private lateinit var prefs: XoPreferences

    private var mode = Mode.BOT
    private var difficulty = XoDifficulty.MEDIUM
    /** Cỡ bàn đang chọn ở menu: 3 hoặc 12 (caro 5 quân). */
    private var boardSize = XoEngine.SIZE_CLASSIC
    private var pieceSet = XoPieceSet.CLASSIC
    private var theme = XoBoardTheme.SON_MAI

    // Ván offline
    private var state: XoState = XoEngine.newGame()
    private var round = 1
    private var scoreX = 0
    private var scoreO = 0
    private var draws = 0
    private var botJob: Job? = null

    // Online
    private val online = XoOnlineManager()
    private var roomCode: String? = null
    private var myUid: String? = null
    private var room: XoRoom? = null
    private var roomListener: ListenerRegistration? = null
    private var rewardedRound = -1
    private var movePending = false

    /** Việc mạng khi đóng màn hình (rời phòng): không gắn với vòng đời Activity. */
    private val leaveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    companion object {
        fun start(context: Context) = context.startActivity(Intent(context, XoActivity::class.java))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityXoBinding.inflate(layoutInflater)
        setContentView(binding.root)
        prefs = XoPreferences(this)
        AppAnalytics.logScreenView("XoActivity")

        ViewCompat.setOnApplyWindowInsetsListener(binding.rootXo) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.topBar.setPadding(binding.topBar.paddingLeft, bars.top + dp(8), binding.topBar.paddingRight, binding.topBar.paddingBottom)
            binding.menuContent.setPadding(binding.menuContent.paddingLeft, binding.menuContent.paddingTop, binding.menuContent.paddingRight, bars.bottom + dp(24))
            binding.layoutGameButtons.setPadding(0, 0, 0, bars.bottom)
            insets
        }

        difficulty = runCatching { XoDifficulty.valueOf(prefs.difficulty) }.getOrDefault(XoDifficulty.MEDIUM)
        boardSize = if (prefs.boardSize == XoEngine.SIZE_CARO) XoEngine.SIZE_CARO else XoEngine.SIZE_CLASSIC
        applyCosmetics()
        setupMenu()
        setupGame()
        adManager.preloadScreenAds(AdPlacement.XO_DOUBLE_COINS, AdPlacement.XO_BREAK)

        binding.btnBack.setSafeOnClickListener { handleBack() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = handleBack()
        })

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                coinPrefs.coinsFlow.collect {
                    if (!CoinFlyAnimator.isHeld(binding.tvCoins)) binding.tvCoins.text = it.toString()
                }
            }
        }
        showMenu()
    }

    override fun onDestroy() {
        botJob?.cancel()
        roomListener?.remove()
        val code = roomCode
        val uid = myUid
        if (code != null && uid != null) leaveScope.launch { online.leave(code, uid) }
        super.onDestroy()
    }

    // --- Menu ------------------------------------------------------------------------------------

    private fun setupMenu() {
        binding.boardPreview.previewMode = true
        binding.chipEasy.setSafeOnClickListener { setDifficulty(XoDifficulty.EASY) }
        binding.chipMedium.setSafeOnClickListener { setDifficulty(XoDifficulty.MEDIUM) }
        binding.chipHard.setSafeOnClickListener { setDifficulty(XoDifficulty.HARD) }
        binding.chipSize3.setSafeOnClickListener { setBoardSize(XoEngine.SIZE_CLASSIC) }
        binding.chipSize12.setSafeOnClickListener { setBoardSize(XoEngine.SIZE_CARO) }
        setBoardSize(boardSize)
        setDifficulty(difficulty)
        binding.btnPlayBot.setSafeOnClickListener { startOffline(Mode.BOT) }
        binding.btnPlayLocal.setSafeOnClickListener { startOffline(Mode.LOCAL) }
        binding.btnCreateRoom.setSafeOnClickListener { createRoom() }
        binding.btnJoinRoom.setSafeOnClickListener { joinRoom() }
        binding.btnShop.setSafeOnClickListener { openShop() }
    }

    private fun setBoardSize(size: Int) {
        boardSize = size
        prefs.boardSize = size
        val caro = size == XoEngine.SIZE_CARO
        listOf(binding.chipSize3 to !caro, binding.chipSize12 to caro).forEach { (chip, on) ->
            chip.setBackgroundResource(if (on) R.drawable.bg_dc_btn_gold else 0)
            chip.setTextColor(if (on) 0xFF7A090D.toInt() else 0xFFFFF3C4.toInt())
        }
        binding.tvBoardRule.setText(if (caro) R.string.xo_rule_caro else R.string.xo_rule_classic)
        showPreviewBoard()
        setDifficulty(difficulty)
    }

    /** Bàn cờ mẫu ở menu, theo cỡ bàn đang chọn. */
    private fun showPreviewBoard() {
        if (boardSize == XoEngine.SIZE_CARO) {
            val n = XoEngine.SIZE_CARO
            val b = IntArray(n * n)
            listOf(5 to 4, 5 to 5, 5 to 6, 6 to 5, 4 to 7).forEach { (r, c) -> b[r * n + c] = XoEngine.X }
            listOf(4 to 4, 6 to 6, 6 to 4, 7 to 5, 5 to 7).forEach { (r, c) -> b[r * n + c] = XoEngine.O }
            binding.boardPreview.boardSize = n
            binding.boardPreview.setBoard(b)
        } else {
            binding.boardPreview.boardSize = XoEngine.SIZE_CLASSIC
            binding.boardPreview.setBoard(intArrayOf(1, 0, 2, 0, 1, 0, 2, 0, 0))
        }
    }

    private fun setDifficulty(d: XoDifficulty) {
        difficulty = d
        prefs.difficulty = d.name
        mapOf(XoDifficulty.EASY to binding.chipEasy, XoDifficulty.MEDIUM to binding.chipMedium, XoDifficulty.HARD to binding.chipHard)
            .forEach { (level, chip) ->
                val on = level == d
                chip.setBackgroundResource(if (on) R.drawable.bg_wishing_cta_button else R.drawable.bg_checkin_btn_waiting)
                chip.setTextColor(if (on) 0xFFFFFDF7.toInt() else 0xFF7A090D.toInt())
            }
        val win = XoRewards.coins(XoRewards.Mode.BOT, d, XoRewards.Outcome.WIN, boardSize)
        binding.tvBotReward.text = when {
            d == XoDifficulty.HARD && boardSize == XoEngine.SIZE_CLASSIC -> getString(R.string.xo_reward_hard, XoRewards.DRAW_HARD)
            d == XoDifficulty.HARD -> getString(R.string.xo_reward_hard_win, win)
            d == XoDifficulty.MEDIUM -> getString(R.string.xo_reward_medium, win)
            else -> getString(R.string.xo_reward_easy, win)
        }
    }

    private fun applyCosmetics() {
        pieceSet = XoPieceSet.fromId(prefs.selectedSet)
        theme = XoBoardTheme.fromId(prefs.selectedTheme)
        binding.boardPreview.theme = theme
        binding.boardPreview.setPieceSets(pieceSet, pieceSet)
        showPreviewBoard()
        binding.tvCurrentStyle.text = getString(pieceSet.nameRes) + " · " + getString(theme.nameRes)
        binding.boardView.theme = theme
        if (mode != Mode.ONLINE) binding.boardView.setPieceSets(pieceSet, pieceSet)
    }

    private fun openShop() {
        XoShopDialog.show(this, prefs, coinPrefs) { applyCosmetics() }
    }

    private fun showMenu() {
        botJob?.cancel()
        binding.layoutMenu.isVisible = true
        binding.layoutGame.isVisible = false
        binding.layoutResult.isVisible = false
        binding.layoutWaiting.isVisible = false
    }

    private fun handleBack() {
        when {
            binding.layoutWaiting.isVisible -> cancelRoom()
            binding.layoutResult.isVisible -> leaveToMenuAfterBreak()
            binding.layoutGame.isVisible -> { leaveOnline(); showMenu() }
            else -> finish()
        }
    }

    // --- Ván offline (máy / 2 người) -------------------------------------------------------------

    private fun setupGame() {
        binding.boardView.listener = XoBoardView.OnCellTapListener { onCellTap(it) }
        binding.btnNewRound.setSafeOnClickListener { newOfflineRound(resetScore = false) }
        binding.btnMenu.setSafeOnClickListener { leaveOnline(); showMenu() }
        binding.btnNextRound.setSafeOnClickListener { nextRoundFromResult() }
        binding.btnResultMenu.setSafeOnClickListener { leaveToMenuAfterBreak() }
        binding.btnShareRoom.setSafeOnClickListener { shareRoomCode() }
        binding.btnCancelRoom.setSafeOnClickListener { cancelRoom() }
    }

    private fun startOffline(m: Mode) {
        mode = m
        scoreX = 0; scoreO = 0; draws = 0; round = 1
        binding.boardView.setPieceSets(pieceSet, pieceSet)
        binding.ivPlayerX.setImageResource(pieceSet.xRes)
        binding.ivPlayerO.setImageResource(pieceSet.oRes)
        binding.tvNameX.text = getString(if (m == Mode.BOT) R.string.xo_you else R.string.xo_player1)
        binding.tvNameO.text = if (m == Mode.BOT) getString(R.string.xo_bot_name, getString(difficultyName())) else getString(R.string.xo_player2)
        binding.tvRoomCode.isVisible = false
        binding.btnNewRound.isVisible = true
        binding.layoutMenu.isVisible = false
        binding.layoutGame.isVisible = true
        AppAnalytics.logFeatureClick(
            (if (m == Mode.BOT) "xo_start_bot_${difficulty.name.lowercase()}" else "xo_start_local") + "_$boardSize"
        )
        newOfflineRound(resetScore = true)
    }

    private fun difficultyName() = when (difficulty) {
        XoDifficulty.EASY -> R.string.xo_easy
        XoDifficulty.MEDIUM -> R.string.xo_medium
        XoDifficulty.HARD -> R.string.xo_hard
    }

    private fun newOfflineRound(resetScore: Boolean) {
        botJob?.cancel()
        if (!resetScore) round++
        // Random ai đi trước (50/50) ở chế độ BOT; ở LOCAL đổi theo ván chẵn/lẻ cho công bằng
        val firstPlayer = when (mode) {
            Mode.BOT -> if (Random.nextBoolean()) XoEngine.X else XoEngine.O
            else -> if (round % 2 == 1) XoEngine.X else XoEngine.O
        }
        state = XoEngine.newGame(firstPlayer, boardSize)
        binding.boardView.boardSize = boardSize
        binding.boardView.reset()
        updateScoreViews()
        renderTurn()
        if (mode == Mode.BOT && state.currentTurn == XoEngine.O) scheduleBot()
    }

    private fun onCellTap(cell: Int) {
        when (mode) {
            Mode.ONLINE -> onlineMove(cell)
            Mode.BOT -> if (state.currentTurn == XoEngine.X && !state.isOver) playOffline(cell)
            Mode.LOCAL -> if (!state.isOver) playOffline(cell)
        }
    }

    private fun playOffline(cell: Int) {
        if (!XoEngine.play(state, cell)) return
        binding.boardView.setBoard(state.board, cell, state.winLine)
        if (state.isOver) onOfflineGameOver() else {
            renderTurn()
            if (mode == Mode.BOT && state.currentTurn == XoEngine.O) scheduleBot()
        }
    }

    private fun scheduleBot() {
        binding.boardView.inputEnabled = false
        binding.tvTurn.setText(R.string.xo_turn_bot)
        botJob = lifecycleScope.launch {
            val started = System.currentTimeMillis()
            val board = state.board.copyOf()
            // Máy caro có thể nghĩ tới ~1 giây: chạy ở luồng nền để giao diện không đứng
            val move = withContext(Dispatchers.Default) {
                if (boardSize == XoEngine.SIZE_CARO) CaroBot(XoEngine.O, difficulty, XoEngine.SIZE_CARO).chooseMove(board)
                else XoBot(XoEngine.O, difficulty).chooseMove(board)
            }
            // Giữ cảm giác "đang nghĩ" tối thiểu cho tự nhiên
            val minThink = 450L + Random.nextLong(350)
            val spent = System.currentTimeMillis() - started
            if (spent < minThink) delay(minThink - spent)
            playOffline(move)
        }
    }

    private fun renderTurn() {
        val xTurn = state.currentTurn == XoEngine.X
        binding.cardPlayerX.setBackgroundResource(if (xTurn) R.drawable.bg_oaq_player_card_active else R.drawable.bg_oaq_player_card)
        binding.cardPlayerO.setBackgroundResource(if (!xTurn) R.drawable.bg_oaq_player_card_active else R.drawable.bg_oaq_player_card)
        binding.tvTurn.text = when (mode) {
            Mode.BOT -> getString(if (xTurn) R.string.xo_turn_you else R.string.xo_turn_bot)
            Mode.LOCAL -> getString(R.string.xo_turn_player, getString(if (xTurn) R.string.xo_player1 else R.string.xo_player2))
            Mode.ONLINE -> ""
        }
        binding.boardView.inputEnabled = !state.isOver && (mode == Mode.LOCAL || xTurn)
    }

    private fun updateScoreViews() {
        binding.tvScoreX.text = scoreX.toString()
        binding.tvScoreO.text = scoreO.toString()
        binding.tvDraws.text = getString(R.string.xo_draws, draws)
    }

    private fun onOfflineGameOver() {
        binding.boardView.inputEnabled = false
        when (state.winner) {
            XoEngine.X -> scoreX++
            XoEngine.O -> scoreO++
            else -> draws++
        }
        updateScoreViews()
        prefs.gamesPlayed++
        val outcome = when (state.winner) {
            XoEngine.X -> XoRewards.Outcome.WIN
            XoEngine.O -> XoRewards.Outcome.LOSE
            else -> XoRewards.Outcome.DRAW
        }
        if (mode == Mode.BOT && outcome == XoRewards.Outcome.WIN) prefs.wins++
        val title = when {
            state.isDraw -> getString(R.string.xo_draw)
            mode == Mode.LOCAL -> getString(R.string.xo_player_wins, getString(if (state.winner == XoEngine.X) R.string.xo_player1 else R.string.xo_player2))
            outcome == XoRewards.Outcome.WIN -> getString(R.string.xo_win)
            else -> getString(R.string.xo_lose)
        }
        val piece = when (state.winner) {
            XoEngine.X -> pieceSet.xRes
            XoEngine.O -> pieceSet.oRes
            else -> null
        }
        // Ván đã xong: nhãn lượt hiện kết quả, không còn "Máy đang nghĩ…"
        binding.tvTurn.text = title
        binding.cardPlayerX.setBackgroundResource(R.drawable.bg_oaq_player_card)
        binding.cardPlayerO.setBackgroundResource(R.drawable.bg_oaq_player_card)
        val coins = XoRewards.coins(if (mode == Mode.BOT) XoRewards.Mode.BOT else XoRewards.Mode.LOCAL, difficulty, outcome, boardSize)
        AppAnalytics.logFeatureClick("xo_result_${mode.name.lowercase()}_${outcome.name.lowercase()}")
        binding.root.postDelayed({ if (!isFinishing) showResult(title, piece, coins, scoreX, scoreO, draws) }, 900)
    }

    // --- Kết quả --------------------------------------------------------------------------------

    private fun showResult(title: String, piece: Int?, coins: Int, sx: Int, so: Int, dr: Int) {
        binding.tvResultTitle.text = title
        binding.ivResultPiece.isVisible = piece != null
        piece?.let { binding.ivResultPiece.setImageResource(it) }
        binding.tvResultDesc.text = getString(R.string.xo_score_desc, sx, so, dr)
        binding.tvOpponentRematch.isVisible = false
        binding.btnNextRound.isEnabled = true
        binding.btnNextRound.setText(R.string.xo_next_round)

        val coinsBefore = coinPrefs.getCoins()
        if (coins > 0) {
            CoinFlyAnimator.hold(binding.tvCoins)
            coinPrefs.addCoins(coins)
            binding.tvResultCoins.text = getString(R.string.xo_result_coins, coins)
        } else {
            binding.tvResultCoins.text = getString(if (mode == Mode.LOCAL) R.string.xo_no_coins_local else R.string.xo_result_no_coins)
        }
        binding.btnDoubleCoins.isVisible = coins > 0
        binding.btnDoubleCoins.isEnabled = true
        binding.ivDoubleVideo.isVisible = true
        binding.tvDoubleCoins.text = getString(R.string.xo_double_coins, coins)
        binding.btnDoubleCoins.setSafeOnClickListener { watchDoubleCoins(coins) }

        binding.layoutResult.isVisible = true
        binding.layoutResult.alpha = 0f
        binding.layoutResult.animate().alpha(1f).setDuration(200).start()
        binding.resultCard.scaleX = 0.6f
        binding.resultCard.scaleY = 0.6f
        binding.resultCard.animate().scaleX(1f).scaleY(1f).setDuration(360).setInterpolator(OvershootInterpolator(1.6f))
            .withEndAction {
                if (coins > 0 && binding.layoutResult.isVisible) {
                    val (fx, fy) = CoinFlyAnimator.centerOnScreen(binding.boxCoins)
                    CoinFlyAnimator.fly(this, fx, fy, binding.chipCoins, binding.tvCoins, coinsBefore, coinsBefore + coins)
                }
            }.start()
    }

    private fun watchDoubleCoins(coins: Int) {
        binding.btnDoubleCoins.isEnabled = false
        Toast.makeText(this, R.string.msg_ad_loading_short, Toast.LENGTH_SHORT).show()
        var earned = false
        var before = 0
        adManager.showRewardedAd(
            activity = this,
            placement = AdPlacement.XO_DOUBLE_COINS,
            // Cộng xu ngay để không mất thưởng; hiệu ứng chạy khi quảng cáo đã đóng
            onUserEarnedReward = {
                earned = true
                before = coinPrefs.getCoins()
                CoinFlyAnimator.hold(binding.tvCoins)
                coinPrefs.addCoins(coins)
            },
            onDismissed = {
                binding.btnDoubleCoins.isEnabled = !earned
                if (!earned) return@showRewardedAd
                binding.ivDoubleVideo.isVisible = false
                binding.tvDoubleCoins.text = getString(R.string.xo_double_done, coins * 2)
                binding.tvResultCoins.text = getString(R.string.xo_result_coins, coins * 2)
                binding.root.postDelayed({
                    if (!binding.layoutResult.isVisible) { CoinFlyAnimator.release(binding.tvCoins); return@postDelayed }
                    val (fx, fy) = CoinFlyAnimator.centerOnScreen(binding.boxCoins)
                    CoinFlyAnimator.fly(this, fx, fy, binding.chipCoins, binding.tvCoins, before, before + coins)
                }, 400)
            },
            onError = { msg ->
                binding.btnDoubleCoins.isEnabled = true
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }
        )
    }

    private fun hideResult() {
        binding.layoutResult.isVisible = false
        if (CoinFlyAnimator.isHeld(binding.tvCoins)) {
            CoinFlyAnimator.release(binding.tvCoins)
            binding.tvCoins.text = coinPrefs.getCoins().toString()
        }
    }

    private fun nextRoundFromResult() {
        if (mode == Mode.ONLINE) {
            // Online: không chen quảng cáo, chờ đối thủ đồng ý
            binding.btnNextRound.isEnabled = false
            binding.btnNextRound.setText(R.string.xo_rematch_waiting)
            val code = roomCode ?: return
            val uid = myUid ?: return
            lifecycleScope.launch { runCatching { online.requestRematch(code, uid) }.onFailure { showOnlineError(it) } }
            return
        }
        hideResult()
        adManager.showInterstitialAd(this, AdPlacement.XO_BREAK) { newOfflineRound(resetScore = false) }
    }

    private fun leaveToMenuAfterBreak() {
        hideResult()
        leaveOnline()
        adManager.showInterstitialAd(this, AdPlacement.XO_BREAK) { showMenu() }
    }

    // --- Online -----------------------------------------------------------------------------------

    private fun createRoom() {
        hideKeyboard()
        Toast.makeText(this, R.string.xo_connecting, Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val uid = AnonymousAuth.ensureUid() ?: return@launch showOnlineError(XoRoomException(XoRoomException.Reason.NETWORK))
            runCatching { online.createRoom(uid, pieceSet.id, boardSize) }
                .onSuccess { code ->
                    AppAnalytics.logFeatureClick("xo_online_create")
                    enterRoom(code, uid)
                    binding.tvWaitingCode.text = code
                    binding.layoutWaiting.isVisible = true
                }
                .onFailure { showOnlineError(it) }
        }
    }

    private fun joinRoom() {
        val code = binding.etRoomCode.text?.toString()?.trim().orEmpty()
        if (!code.matches(Regex("\\d{6}"))) {
            Toast.makeText(this, R.string.xo_err_code, Toast.LENGTH_SHORT).show()
            return
        }
        hideKeyboard()
        Toast.makeText(this, R.string.xo_connecting, Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val uid = AnonymousAuth.ensureUid() ?: return@launch showOnlineError(XoRoomException(XoRoomException.Reason.NETWORK))
            runCatching { online.joinRoom(code, uid, pieceSet.id) }
                .onSuccess {
                    AppAnalytics.logFeatureClick("xo_online_join")
                    enterRoom(code, uid)
                }
                .onFailure { showOnlineError(it, code) }
        }
    }

    private fun enterRoom(code: String, uid: String) {
        mode = Mode.ONLINE
        roomCode = code
        myUid = uid
        rewardedRound = -1
        room = null
        binding.boardView.reset()
        binding.layoutMenu.isVisible = false
        binding.layoutGame.isVisible = true
        binding.btnNewRound.isVisible = false
        binding.tvRoomCode.isVisible = true
        binding.tvRoomCode.text = getString(R.string.xo_room_label, code)
        binding.boardView.boardSize = boardSize
        roomListener?.remove()
        roomListener = online.listen(code, { r -> onRoomUpdate(r) }, { showOnlineError(it) })
    }

    private fun onRoomUpdate(r: XoRoom?) {
        val uid = myUid ?: return
        if (r == null) {
            // Phòng bị xoá (chủ phòng huỷ khi chưa có khách)
            if (mode == Mode.ONLINE) { leaveOnline(); showMenu() }
            return
        }
        val prev = room
        room = r
        movePending = false
        binding.layoutWaiting.isVisible = r.status == XoRoom.WAITING && r.isHost(uid)

        val iAmHost = r.isHost(uid)
        val hostSet = XoPieceSet.fromId(r.hostSet)
        val guestSet = XoPieceSet.fromId(r.guestSet)
        binding.boardView.setPieceSets(hostSet, guestSet)
        binding.ivPlayerX.setImageResource(hostSet.xRes)
        binding.ivPlayerO.setImageResource(guestSet.oRes)
        binding.tvNameX.text = getString(if (iAmHost) R.string.xo_you else R.string.xo_opponent)
        binding.tvNameO.text = getString(if (iAmHost) R.string.xo_opponent else R.string.xo_you)
        binding.tvScoreX.text = r.hostScore.toString()
        binding.tvScoreO.text = r.guestScore.toString()
        binding.tvDraws.text = getString(R.string.xo_draws, r.draws)

        val line = if (r.status == XoRoom.FINISHED) XoEngine.winningLine(r.board, r.size) else null
        binding.boardView.boardSize = r.size
        if (prev == null || prev.round != r.round) binding.boardView.reset()
        binding.boardView.setBoard(r.board, r.lastMove, line)

        val myTurn = r.status == XoRoom.PLAYING && r.turnUid == uid
        binding.boardView.inputEnabled = myTurn
        val xTurn = r.turnUid == r.hostUid
        binding.cardPlayerX.setBackgroundResource(if (r.status == XoRoom.PLAYING && xTurn) R.drawable.bg_oaq_player_card_active else R.drawable.bg_oaq_player_card)
        binding.cardPlayerO.setBackgroundResource(if (r.status == XoRoom.PLAYING && !xTurn) R.drawable.bg_oaq_player_card_active else R.drawable.bg_oaq_player_card)
        binding.tvTurn.text = when (r.status) {
            XoRoom.WAITING -> getString(R.string.xo_waiting_title)
            XoRoom.PLAYING -> getString(if (myTurn) R.string.xo_turn_you else R.string.xo_turn_opponent)
            XoRoom.ABANDONED -> getString(R.string.xo_opponent_left)
            else -> ""
        }

        when (r.status) {
            XoRoom.FINISHED -> if (rewardedRound != r.round) {
                rewardedRound = r.round
                val myMark = r.myMark(uid)
                val outcome = when (r.result) {
                    "draw" -> XoRewards.Outcome.DRAW
                    (if (myMark == XoEngine.X) "x" else "o") -> XoRewards.Outcome.WIN
                    else -> XoRewards.Outcome.LOSE
                }
                val coins = XoRewards.coins(XoRewards.Mode.ONLINE, difficulty, outcome, r.size)
                val title = getString(
                    when (outcome) {
                        XoRewards.Outcome.WIN -> R.string.xo_win
                        XoRewards.Outcome.LOSE -> R.string.xo_lose
                        XoRewards.Outcome.DRAW -> R.string.xo_draw
                    }
                )
                val piece = when (r.result) {
                    "x" -> hostSet.xRes
                    "o" -> guestSet.oRes
                    else -> null
                }
                prefs.gamesPlayed++
                AppAnalytics.logFeatureClick("xo_result_online_${outcome.name.lowercase()}")
                val mine = if (iAmHost) r.hostScore else r.guestScore
                val theirs = if (iAmHost) r.guestScore else r.hostScore
                binding.root.postDelayed({ if (!isFinishing) showResult(title, piece, coins, mine, theirs, r.draws) }, 900)
            } else if (binding.layoutResult.isVisible) {
                // Đối thủ đã bấm chơi tiếp
                val theyWant = if (iAmHost) r.guestRematch else r.hostRematch
                binding.tvOpponentRematch.isVisible = theyWant
                binding.tvOpponentRematch.setText(R.string.xo_opponent_rematch)
            }
            XoRoom.PLAYING -> if (binding.layoutResult.isVisible) hideResult()
            XoRoom.ABANDONED -> if (r.abandonedBy != uid) {
                // Đối thủ rời phòng: không tính xu (tránh tạo phòng rồi bỏ để ăn xu)
                hideResult()
                binding.boardView.inputEnabled = false
                Toast.makeText(this, R.string.xo_opponent_left, Toast.LENGTH_LONG).show()
                showResult(getString(R.string.xo_opponent_left), null, 0, if (iAmHost) r.hostScore else r.guestScore,
                    if (iAmHost) r.guestScore else r.hostScore, r.draws)
                binding.btnNextRound.isEnabled = false
                roomListener?.remove()
                roomListener = null
                roomCode = null
            }
        }
    }

    private fun onlineMove(cell: Int) {
        val r = room ?: return
        val uid = myUid ?: return
        val code = roomCode ?: return
        if (movePending || r.status != XoRoom.PLAYING || r.turnUid != uid || r.board[cell] != XoEngine.EMPTY) return
        movePending = true
        binding.boardView.inputEnabled = false
        // Hiện quân ngay cho mượt; Firestore xác nhận lại qua listener
        val optimistic = r.board.copyOf().also { it[cell] = r.myMark(uid) }
        binding.boardView.setBoard(optimistic, cell, null)
        lifecycleScope.launch {
            runCatching { online.makeMove(code, uid, cell) }.onFailure {
                movePending = false
                showOnlineError(it)
                room?.let { cur -> binding.boardView.setBoard(cur.board, cur.lastMove, null) }
                binding.boardView.inputEnabled = room?.turnUid == uid
            }
        }
    }

    private fun shareRoomCode() {
        val code = roomCode ?: return
        AppOpenGate.skipNextForeground()
        startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, getString(R.string.xo_share_text, code)),
                getString(R.string.action_share)
            )
        )
    }

    private fun cancelRoom() {
        binding.layoutWaiting.isVisible = false
        leaveOnline()
        showMenu()
    }

    private fun leaveOnline() {
        roomListener?.remove()
        roomListener = null
        val code = roomCode
        val uid = myUid
        roomCode = null
        room = null
        if (code != null && uid != null) leaveScope.launch { online.leave(code, uid) }
        if (mode == Mode.ONLINE) mode = Mode.BOT
    }

    private fun showOnlineError(e: Throwable, code: String? = null) {
        // Lỗi ném trong transaction có thể bị Firestore bọc lại: lấy lý do gốc
        val reason = generateSequence(e) { it.cause }.filterIsInstance<XoRoomException>().firstOrNull()?.reason
            ?: XoRoomException.Reason.NETWORK
        val msg = when (reason) {
            XoRoomException.Reason.NOT_FOUND -> getString(R.string.xo_err_not_found, code ?: "")
            XoRoomException.Reason.FULL -> getString(R.string.xo_err_full)
            XoRoomException.Reason.OWN_ROOM -> getString(R.string.xo_err_own)
            XoRoomException.Reason.NOT_YOUR_TURN, XoRoomException.Reason.CELL_TAKEN, XoRoomException.Reason.NOT_PLAYING -> return
            XoRoomException.Reason.NETWORK -> getString(R.string.xo_err_network)
        }
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
    }

    private fun hideKeyboard() {
        (getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager)?.hideSoftInputFromWindow(binding.etRoomCode.windowToken, 0)
        binding.etRoomCode.clearFocus()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
