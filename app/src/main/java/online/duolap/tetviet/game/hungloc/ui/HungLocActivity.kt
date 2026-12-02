package online.duolap.tetviet.game.hungloc.ui

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import online.duolap.tetviet.R
import online.duolap.tetviet.ads.AdManager
import online.duolap.tetviet.ads.AdPlacement
import online.duolap.tetviet.ads.AppOpenGate
import online.duolap.tetviet.analytics.AppAnalytics
import online.duolap.tetviet.data.local.BauCuaPreferences
import online.duolap.tetviet.databinding.ActivityHungLocBinding
import online.duolap.tetviet.game.hungloc.engine.FallingItemType
import online.duolap.tetviet.game.hungloc.engine.HungLocEngine
import online.duolap.tetviet.game.hungloc.engine.HungLocEvent
import online.duolap.tetviet.game.hungloc.engine.HungLocPreferences
import online.duolap.tetviet.game.hungloc.engine.HungLocState
import online.duolap.tetviet.game.hungloc.online.HungLocLeaderboardManager
import online.duolap.tetviet.views.CoinFlyAnimator
import online.duolap.tetviet.views.setSafeOnClickListener
import java.text.NumberFormat
import java.util.Locale
import javax.inject.Inject
import kotlin.math.ceil

/**
 * Game "Hứng Lộc Đón Xuân": điều khiển chú dê cầm giỏ Lộc hứng Thỏi vàng, Bao lì xì, Bánh chưng
 * và né Pháo nổ. Có Cửa hàng (skin + bùa hộ mệnh), Nhiệm vụ nhận Xu và Bảng xếp hạng Firestore.
 */
@AndroidEntryPoint
class HungLocActivity : AppCompatActivity(), HungLocGameView.Listener {

    @Inject
    lateinit var coinPrefs: BauCuaPreferences

    @Inject
    lateinit var adManager: AdManager

    private lateinit var binding: ActivityHungLocBinding
    private lateinit var prefs: HungLocPreferences

    private val numberFormat: NumberFormat by lazy {
        NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN"))
    }

    private var startPulse: ValueAnimator? = null
    private var previewAnim: ValueAnimator? = null
    private var reviveCountdownJob: Job? = null

    private var reviveUsed = false
    private var lastScore = -1
    private var lastLives = -1
    private var lastCombo = -1
    private var lastMultiplier = -1

    companion object {
        private const val REVIVE_OFFER_SECONDS = 5

        fun start(context: Context) {
            context.startActivity(Intent(context, HungLocActivity::class.java))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityHungLocBinding.inflate(layoutInflater)
        setContentView(binding.root)
        prefs = HungLocPreferences(this)

        AppAnalytics.logScreenView("HungLocActivity")
        setupWindowInsets()
        setupListeners()
        refreshStartScreenState()
        showStartScreen()
    }

    private fun setupWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.rootHungLoc) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.layoutHud.setPadding(
                bars.left + dp(14),
                bars.top + dp(10),
                bars.right + dp(14),
                bars.bottom + dp(18)
            )
            binding.layoutStart.setPadding(
                bars.left + dp(18),
                bars.top + dp(10),
                bars.right + dp(18),
                bars.bottom + dp(18)
            )
            insets
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupListeners() {
        binding.gameView.listener = this

        binding.btnBackStart.setSafeOnClickListener { finish() }
        binding.btnHelp.setSafeOnClickListener { showRulesDialog() }
        binding.btnPlay.setSafeOnClickListener { startRun() }

        binding.btnLeaderboardStart.setSafeOnClickListener {
            HungLocLeaderboardDialog.show(this, lifecycleScope, prefs)
        }
        binding.btnShopStart.setSafeOnClickListener {
            HungLocShopDialog.show(this, prefs, coinPrefs) {
                refreshStartScreenState()
            }
        }
        binding.btnMissionsStart.setSafeOnClickListener {
            HungLocMissionsDialog.show(this, prefs, coinPrefs) {
                refreshStartScreenState()
            }
        }

        binding.btnToggleShield.setSafeOnClickListener {
            prefs.useShieldOnStart = !prefs.useShieldOnStart
            refreshBoostToggles()
        }
        binding.btnToggleMagnet.setSafeOnClickListener {
            prefs.useMagnetOnStart = !prefs.useMagnetOnStart
            refreshBoostToggles()
        }

        // Điều khiển giữ nút trái / phải
        binding.btnMoveLeft.setOnTouchListener { v, event ->
            handleMoveButtonTouch(v, event, -1)
        }
        binding.btnMoveRight.setOnTouchListener { v, event ->
            handleMoveButtonTouch(v, event, 1)
        }

        // Tạm dừng
        binding.btnPause.setSafeOnClickListener { pauseGame() }
        binding.btnResumeGame.setSafeOnClickListener { resumeGame() }
        binding.btnRestartFromPause.setSafeOnClickListener {
            binding.layoutPause.isVisible = false
            startRun()
        }
        binding.btnExitFromPause.setSafeOnClickListener {
            binding.layoutPause.isVisible = false
            binding.gameView.stopToReady()
            showStartScreen()
        }

        // Hồi sinh
        binding.btnRevive.setSafeOnClickListener { watchReviveAd() }
        binding.btnReviveSkip.setSafeOnClickListener { skipRevive() }

        // Kết quả
        binding.btnPlayAgain.setSafeOnClickListener { playAgainAfterBreak() }
        binding.btnHomeResult.setSafeOnClickListener { leaveToMenuAfterBreak() }
        binding.btnShareResult.setSafeOnClickListener { shareResult() }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = handleBack()
        })
    }

    private fun handleMoveButtonTouch(v: View, event: MotionEvent, dir: Int): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                v.isPressed = true
                binding.gameView.setMoveDirection(dir)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                v.isPressed = false
                binding.gameView.setMoveDirection(0)
                return true
            }
        }
        return false
    }

    override fun onResume() {
        super.onResume()
        binding.gameView.setVisibleToUser(true)
        refreshStartScreenState()
    }

    override fun onPause() {
        if (binding.gameView.mode == HungLocGameView.Mode.RUNNING) {
            pauseGame()
        }
        binding.gameView.setVisibleToUser(false)
        super.onPause()
    }

    override fun onDestroy() {
        startPulse?.cancel()
        previewAnim?.cancel()
        reviveCountdownJob?.cancel()
        super.onDestroy()
    }

    private fun refreshStartScreenState() {
        val skin = HungLocShopDialog.resolveSelectedSkin(prefs)
        binding.gameView.skin = skin
        binding.ivStartGoat.setImageResource(skin.run1)

        val coinsText = numberFormat.format(coinPrefs.getCoins())
        binding.tvStartCoins.text = coinsText
        if (!CoinFlyAnimator.isHeld(binding.tvHudCoins)) {
            binding.tvHudCoins.text = coinsText
        }

        val best = prefs.bestScore
        binding.tvStartBest.isVisible = best > 0
        if (best > 0) {
            binding.tvStartBest.text = getString(R.string.hl_start_best, numberFormat.format(best))
        }

        binding.viewMissionsDot.isVisible = prefs.hasClaimableMissions()
        refreshBoostToggles()
    }

    private fun refreshBoostToggles() {
        val shields = prefs.shieldStock
        val magnets = prefs.magnetStock
        binding.layoutStartBoostToggles.isVisible = shields > 0 || magnets > 0

        binding.btnToggleShield.isVisible = shields > 0
        if (shields > 0) {
            val active = prefs.useShieldOnStart
            binding.btnToggleShield.text = getString(R.string.hl_toggle_shield, shields)
            binding.btnToggleShield.setBackgroundResource(
                if (active) R.drawable.bg_chip_selected else R.drawable.bg_chip_unselected
            )
            binding.btnToggleShield.setTextColor(if (active) 0xFF2C1A00.toInt() else 0xFF5E5246.toInt())
        }

        binding.btnToggleMagnet.isVisible = magnets > 0
        if (magnets > 0) {
            val active = prefs.useMagnetOnStart
            binding.btnToggleMagnet.text = getString(R.string.hl_toggle_magnet, magnets)
            binding.btnToggleMagnet.setBackgroundResource(
                if (active) R.drawable.bg_chip_selected else R.drawable.bg_chip_unselected
            )
            binding.btnToggleMagnet.setTextColor(if (active) 0xFF2C1A00.toInt() else 0xFF5E5246.toInt())
        }
    }

    private fun showStartScreen() {
        binding.layoutStart.isVisible = true
        binding.layoutHud.isVisible = false
        binding.layoutPause.isVisible = false
        binding.layoutRevive.isVisible = false
        binding.layoutResult.isVisible = false
        refreshStartScreenState()

        startPulse?.cancel()
        startPulse = ObjectAnimator.ofPropertyValuesHolder(
            binding.btnPlay,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.05f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.05f)
        ).apply {
            duration = 680L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            start()
        }

        previewAnim?.cancel()
        previewAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1200L
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener {
                val f = it.animatedValue as Float
                val dy = -5f * resources.displayMetrics.density *
                    kotlin.math.abs(kotlin.math.sin(f * 2 * Math.PI)).toFloat()
                binding.ivStartGoat.translationY = dy
                binding.ivStartBasket.translationY = dy * 0.7f
            }
            start()
        }
    }

    private fun startRun() {
        startPulse?.cancel()
        previewAnim?.cancel()

        val useShield = prefs.shieldStock > 0 && prefs.useShieldOnStart
        val useMagnet = prefs.magnetStock > 0 && prefs.useMagnetOnStart
        if (useShield) prefs.shieldStock--
        if (useMagnet) prefs.magnetStock--

        binding.layoutStart.isVisible = false
        binding.layoutResult.isVisible = false
        binding.layoutPause.isVisible = false
        binding.layoutRevive.isVisible = false
        binding.layoutHud.isVisible = true
        binding.tvDragHint.isVisible = true
        binding.tvDragHint.alpha = 1f

        reviveUsed = false
        lastScore = -1
        lastLives = -1
        lastCombo = -1
        lastMultiplier = -1

        binding.tvHudCoins.text = numberFormat.format(coinPrefs.getCoins())
        binding.gameView.newGame(useShield = useShield, useMagnet = useMagnet)
        prefs.totalGames++
        onTick(binding.gameView.state)
        AppAnalytics.logFeatureClick("hung_loc_start")
    }

    private fun pauseGame() {
        if (binding.gameView.mode != HungLocGameView.Mode.RUNNING) return
        binding.gameView.pause()
        binding.layoutPause.isVisible = true
    }

    private fun resumeGame() {
        binding.layoutPause.isVisible = false
        binding.gameView.resume()
    }

    // ==================== HungLocGameView.Listener ====================

    override fun onPlayerInteracted() {
        if (binding.tvDragHint.isVisible) {
            binding.tvDragHint.animate().alpha(0f).setDuration(300L).withEndAction {
                binding.tvDragHint.isVisible = false
            }.start()
        }
    }

    override fun onTick(state: HungLocState) {
        if (state.score != lastScore) {
            lastScore = state.score
            binding.tvScore.text = numberFormat.format(state.score)
        }
        if (state.lives != lastLives) {
            lastLives = state.lives
            binding.ivHeart1.setImageResource(if (state.lives >= 1) R.drawable.ic_hl_heart else R.drawable.ic_hl_heart_empty)
            binding.ivHeart2.setImageResource(if (state.lives >= 2) R.drawable.ic_hl_heart else R.drawable.ic_hl_heart_empty)
            binding.ivHeart3.setImageResource(if (state.lives >= 3) R.drawable.ic_hl_heart else R.drawable.ic_hl_heart_empty)
        }
        if (state.combo != lastCombo || state.comboMultiplier != lastMultiplier) {
            lastCombo = state.combo
            lastMultiplier = state.comboMultiplier
            val showCombo = state.combo >= 2
            binding.tvComboBadge.isVisible = showCombo
            if (showCombo) {
                binding.tvComboBadge.text = getString(R.string.hl_combo_badge, state.comboMultiplier)
            }
        }
        binding.tvBoostShield.isVisible = state.shieldCharges > 0
        binding.tvBoostMagnet.isVisible = state.magnetSec > 0f
        if (state.magnetSec > 0f) {
            binding.tvBoostMagnet.text = getString(R.string.hl_boost_magnet_active, ceil(state.magnetSec).toInt())
        }
    }

    override fun onEvent(event: HungLocEvent) {
        when (event) {
            is HungLocEvent.ComboMilestone -> bump(binding.tvComboBadge)
            is HungLocEvent.HitFirecracker -> {
                binding.gameView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            }
            HungLocEvent.GameOver -> {
                binding.gameView.postDelayed({
                    if (isFinishing) return@postDelayed
                    val state = binding.gameView.state
                    if (!reviveUsed && state.score > 0) {
                        showReviveOffer(state)
                    } else {
                        showResult(state)
                    }
                }, 480L)
            }
            is HungLocEvent.Caught, is HungLocEvent.DodgedFirecracker, is HungLocEvent.ComboLost -> Unit
        }
    }

    // ==================== Revive ====================

    private fun showReviveOffer(state: HungLocState) {
        binding.ivReviveGoat.setImageResource(HungLocShopDialog.resolveSelectedSkin(prefs).jump)
        binding.tvReviveTitle.text = getString(R.string.hl_revive_title, numberFormat.format(state.score))
        binding.btnRevive.isEnabled = true
        binding.layoutRevive.isVisible = true
        binding.layoutRevive.alpha = 0f
        binding.layoutRevive.animate().alpha(1f).setDuration(200L).start()

        binding.reviveCard.scaleX = 0.7f
        binding.reviveCard.scaleY = 0.7f
        binding.reviveCard.animate().scaleX(1f).scaleY(1f).setDuration(300L)
            .setInterpolator(OvershootInterpolator(1.6f)).start()

        reviveCountdownJob?.cancel()
        reviveCountdownJob = lifecycleScope.launch {
            for (sec in REVIVE_OFFER_SECONDS downTo 1) {
                binding.btnReviveSkip.text = getString(R.string.de_phi_revive_skip, sec)
                delay(1000L)
            }
            skipRevive()
        }
    }

    private fun skipRevive() {
        reviveCountdownJob?.cancel()
        if (!binding.layoutRevive.isVisible) return
        binding.layoutRevive.isVisible = false
        showResult(binding.gameView.state)
    }

    private fun watchReviveAd() {
        reviveCountdownJob?.cancel()
        binding.btnRevive.isEnabled = false
        Toast.makeText(this, R.string.msg_ad_loading_short, Toast.LENGTH_SHORT).show()
        var rewarded = false
        adManager.showRewardedAd(
            activity = this,
            placement = AdPlacement.HUNG_LOC_REVIVE,
            onUserEarnedReward = { rewarded = true },
            onDismissed = {
                if (rewarded) {
                    reviveUsed = true
                    binding.layoutRevive.isVisible = false
                    if (binding.gameView.revive()) {
                        AppAnalytics.logFeatureClick("hung_loc_revive")
                    } else {
                        showResult(binding.gameView.state)
                    }
                } else {
                    skipRevive()
                }
            },
            onError = { msg ->
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                skipRevive()
            }
        )
    }

    // ==================== Result & Leaderboard ====================

    private fun showResult(state: HungLocState) {
        val score = state.score
        val isRecord = score > prefs.bestScore && score > 0
        if (score > prefs.bestScore) prefs.bestScore = score

        val goldCount = state.collectedCounts[FallingItemType.GOLD] ?: 0
        val lixiCount = state.collectedCounts[FallingItemType.LIXI] ?: 0
        val banhCount = state.collectedCounts[FallingItemType.BANH_CHUNG] ?: 0

        // Cập nhật nhiệm vụ và gửi điểm lên Bảng xếp hạng Firestore
        prefs.recordRunForMissions(
            score = score,
            maxCombo = state.maxCombo,
            goldCaught = goldCount,
            lixiCaught = lixiCount,
            dodgedPhao = state.dodgedFirecrackers
        )
        lifecycleScope.launch {
            HungLocLeaderboardManager.submitScore(
                score = score,
                playerName = prefs.playerName.ifBlank { getString(R.string.hl_player_default_name) },
                skinId = HungLocShopDialog.resolveSelectedSkin(prefs).id
            )
        }

        // Cộng xu vào ví chung
        val coinsBefore = coinPrefs.getCoins()
        if (state.xu > 0) {
            CoinFlyAnimator.hold(binding.tvHudCoins)
            coinPrefs.addCoins(state.xu)
        }

        AppAnalytics.logFeatureClick("hung_loc_game_over")

        binding.tvResultScore.text = numberFormat.format(score)
        binding.tvResultRecordBadge.isVisible = isRecord
        binding.tvResultGold.text = getString(R.string.hl_count_times, goldCount)
        binding.tvResultLixi.text = getString(R.string.hl_count_times, lixiCount)
        binding.tvResultBanhChung.text = getString(R.string.hl_count_times, banhCount)
        binding.tvResultDodged.text = getString(R.string.hl_count_times, state.dodgedFirecrackers)
        binding.tvResultXu.text = getString(R.string.hl_result_xu, state.xu)

        binding.btnDoubleCoins.isVisible = state.xu > 0
        binding.btnDoubleCoins.isEnabled = true
        binding.ivDoubleCoinsVideo.isVisible = true
        binding.tvDoubleCoins.text = getString(R.string.de_phi_double_coins, state.xu)
        binding.btnDoubleCoins.setSafeOnClickListener { watchDoubleCoinsAd(state.xu) }

        binding.layoutResult.isVisible = true
        binding.layoutResult.alpha = 0f
        binding.layoutResult.animate().alpha(1f).setDuration(200L).start()

        binding.resultCard.scaleX = 0.7f
        binding.resultCard.scaleY = 0.7f
        binding.resultCard.animate().scaleX(1f).scaleY(1f).setDuration(360L)
            .setInterpolator(OvershootInterpolator(1.5f))
            .withEndAction {
                if (state.xu > 0 && binding.layoutResult.isVisible) {
                    val (fx, fy) = CoinFlyAnimator.centerOnScreen(binding.boxResultXu)
                    CoinFlyAnimator.fly(
                        this,
                        fx,
                        fy,
                        binding.chipHudCoins,
                        binding.tvHudCoins,
                        startValue = coinsBefore,
                        endValue = coinsBefore + state.xu,
                        format = { numberFormat.format(it) }
                    )
                } else {
                    CoinFlyAnimator.release(binding.tvHudCoins)
                    binding.tvHudCoins.text = numberFormat.format(coinPrefs.getCoins())
                }
            }.start()
    }

    private fun watchDoubleCoinsAd(xu: Int) {
        binding.btnDoubleCoins.isEnabled = false
        Toast.makeText(this, R.string.msg_ad_loading_short, Toast.LENGTH_SHORT).show()
        var earned = false
        var before = 0
        adManager.showRewardedAd(
            activity = this,
            placement = AdPlacement.HUNG_LOC_DOUBLE_COINS,
            onUserEarnedReward = {
                earned = true
                before = coinPrefs.getCoins()
                CoinFlyAnimator.hold(binding.tvHudCoins)
                coinPrefs.addCoins(xu)
            },
            onDismissed = {
                binding.btnDoubleCoins.isEnabled = !earned
                if (!earned) return@showRewardedAd
                binding.ivDoubleCoinsVideo.isVisible = false
                binding.tvDoubleCoins.text = getString(R.string.de_phi_double_coins_done, xu * 2)
                binding.tvResultXu.text = getString(R.string.hl_result_xu, xu * 2)
                val (fx, fy) = CoinFlyAnimator.centerOnScreen(binding.boxResultXu)
                CoinFlyAnimator.fly(
                    this,
                    fx,
                    fy,
                    binding.chipHudCoins,
                    binding.tvHudCoins,
                    startValue = before,
                    endValue = before + xu,
                    format = { numberFormat.format(it) }
                )
            },
            onError = { msg ->
                binding.btnDoubleCoins.isEnabled = true
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }
        )
    }

    private fun shareResult() {
        val score = numberFormat.format(binding.gameView.state.score)
        val shareText = getString(R.string.hl_share_result_format, score)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, shareText)
        }
        AppOpenGate.skipNextForeground()
        startActivity(Intent.createChooser(intent, getString(R.string.wishes_share_chooser)))
    }

    private fun playAgainAfterBreak() {
        binding.layoutResult.isVisible = false
        adManager.showInterstitialAd(this, AdPlacement.HUNG_LOC_BREAK) {
            startRun()
        }
    }

    private fun leaveToMenuAfterBreak() {
        binding.layoutResult.isVisible = false
        adManager.showInterstitialAd(this, AdPlacement.HUNG_LOC_BREAK) {
            binding.gameView.stopToReady()
            showStartScreen()
        }
    }

    private fun handleBack() {
        when {
            binding.layoutRevive.isVisible -> skipRevive()
            binding.layoutResult.isVisible -> leaveToMenuAfterBreak()
            binding.layoutPause.isVisible -> resumeGame()
            binding.gameView.mode == HungLocGameView.Mode.RUNNING -> pauseGame()
            else -> finish()
        }
    }

    private fun showRulesDialog() {
        AlertDialog.Builder(this)
            .setTitle(R.string.hl_rules_title)
            .setMessage(R.string.hl_rules_body)
            .setPositiveButton(R.string.customs_detail_btn_close, null)
            .show()
    }

    private fun bump(view: View) {
        view.animate().cancel()
        view.scaleX = 1.24f
        view.scaleY = 1.24f
        view.animate().scaleX(1f).scaleY(1f).setDuration(200L).start()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
