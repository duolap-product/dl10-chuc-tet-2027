package online.duolap.tetviet.activities

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import online.duolap.tetviet.R
import online.duolap.tetviet.adapters.TetWishesAdapter
import online.duolap.tetviet.adapters.WishCardListener
import online.duolap.tetviet.adapters.WishCardUiModel
import online.duolap.tetviet.adapters.bindWishCard
import online.duolap.tetviet.ads.AdManager
import online.duolap.tetviet.ads.AdPlacement
import online.duolap.tetviet.ads.AppOpenGate
import online.duolap.tetviet.analytics.AppAnalytics
import online.duolap.tetviet.analytics.AppCrashlytics
import online.duolap.tetviet.data.local.BauCuaPreferences
import online.duolap.tetviet.data.local.SavedTetWishEntity
import online.duolap.tetviet.data.wishes.AiQuotaStatus
import online.duolap.tetviet.data.wishes.AiWishGeneratorService
import online.duolap.tetviet.data.wishes.AiWishQuotaLogic
import online.duolap.tetviet.data.wishes.AiWishQuotaManager
import online.duolap.tetviet.data.wishes.AiWishRecipient
import online.duolap.tetviet.data.wishes.AiWishRequest
import online.duolap.tetviet.data.wishes.AiWishResult
import online.duolap.tetviet.data.wishes.AiWishTone
import online.duolap.tetviet.data.wishes.AiWishTopic
import online.duolap.tetviet.data.wishes.AiWishUiMessages
import online.duolap.tetviet.data.wishes.GeneratedTetWish
import online.duolap.tetviet.data.wishes.TetWishesCatalog
import online.duolap.tetviet.data.wishes.TetWishesRepository
import online.duolap.tetviet.data.wishes.WishAudienceCategory
import online.duolap.tetviet.databinding.ActivityTetWishesBinding
import online.duolap.tetviet.databinding.ItemTetWishBinding
import online.duolap.tetviet.views.setSafeOnClickListener
import java.text.NumberFormat
import java.util.Locale
import javax.inject.Inject

@AndroidEntryPoint
class TetWishesActivity : AppCompatActivity(), WishCardListener {

    private enum class Tab { LIBRARY, AI_STUDIO, SAVED }

    @Inject
    lateinit var wishesRepository: TetWishesRepository

    @Inject
    lateinit var aiGenerator: AiWishGeneratorService

    @Inject
    lateinit var quotaManager: AiWishQuotaManager

    @Inject
    lateinit var coinPrefs: BauCuaPreferences

    @Inject
    lateinit var adManager: AdManager

    private lateinit var binding: ActivityTetWishesBinding
    private lateinit var libraryAdapter: TetWishesAdapter
    private lateinit var savedAdapter: TetWishesAdapter

    private val isEnglish: Boolean
        get() = Locale.getDefault().language.equals("en", ignoreCase = true)

    private val coinFormat: NumberFormat by lazy {
        NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN"))
    }

    private var currentTab: Tab = Tab.LIBRARY
    private var selectedCategory: WishAudienceCategory = WishAudienceCategory.ALL
    private var searchQuery: String = ""
    private var savedContentSet: Set<String> = emptySet()
    private var savedEntities: List<SavedTetWishEntity> = emptyList()

    // Trạng thái Studio AI
    private var selectedRecipient: AiWishRecipient = AiWishRecipient.PARENTS
    private var selectedTone: AiWishTone = AiWishTone.WARM
    private val selectedTopics = linkedSetOf(AiWishTopic.HEALTH, AiWishTopic.WEALTH)
    private var lastGeneratedWishes: List<GeneratedTetWish> = emptyList()
    private var isGeneratingAi = false

    private val categoryChips = LinkedHashMap<WishAudienceCategory, TextView>()
    private val recipientChips = LinkedHashMap<AiWishRecipient, TextView>()
    private val toneChips = LinkedHashMap<AiWishTone, TextView>()
    private val topicChips = LinkedHashMap<AiWishTopic, TextView>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityTetWishesBinding.inflate(layoutInflater)
        setContentView(binding.root)

        AppAnalytics.logScreenView("TetWishesActivity")
        AppCrashlytics.log("Vào màn hình Lời Chúc Ý Nghĩa")

        setupWindowInsets()
        setupTopBarAndTabs()
        setupLibraryTab()
        setupAiStudioTab()
        setupSavedTab()
        observeData()

        val startInAi = intent?.getBooleanExtra(EXTRA_OPEN_AI_TAB, false) == true
        switchTab(if (startInAi) Tab.AI_STUDIO else Tab.LIBRARY)
    }

    override fun onResume() {
        super.onResume()
        quotaManager.refresh()
    }

    private fun setupWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }
    }

    private fun setupTopBarAndTabs() {
        binding.btnBack.setSafeOnClickListener(hasAnim = true) { finish() }
        binding.tvTopQuotaPill.setSafeOnClickListener(hasAnim = true) {
            switchTab(Tab.AI_STUDIO)
        }
        binding.tabLibrary.setOnClickListener { switchTab(Tab.LIBRARY) }
        binding.tabAi.setOnClickListener { switchTab(Tab.AI_STUDIO) }
        binding.tabSaved.setOnClickListener { switchTab(Tab.SAVED) }
    }

    private fun switchTab(tab: Tab) {
        currentTab = tab
        binding.containerLibrary.isVisible = tab == Tab.LIBRARY
        binding.containerAi.isVisible = tab == Tab.AI_STUDIO
        binding.containerSaved.isVisible = tab == Tab.SAVED

        updateTabVisual(binding.tabLibrary, tab == Tab.LIBRARY)
        updateTabVisual(binding.tabAi, tab == Tab.AI_STUDIO)
        updateTabVisual(binding.tabSaved, tab == Tab.SAVED)

        if (tab == Tab.AI_STUDIO) {
            AppAnalytics.logFeatureClick("wishes_open_ai_tab")
        }
    }

    private fun updateTabVisual(view: TextView, selected: Boolean) {
        if (selected) {
            view.setBackgroundResource(R.drawable.bg_wishes_tab_selected)
            view.setTextColor(0xFFFFF7E2.toInt())
        } else {
            view.background = null
            view.setTextColor(0xFF6B4423.toInt())
        }
    }

    private fun setupLibraryTab() {
        libraryAdapter = TetWishesAdapter(this)
        binding.rvLibraryWishes.layoutManager = LinearLayoutManager(this)
        binding.rvLibraryWishes.adapter = libraryAdapter

        binding.cardAiPromoBanner.setSafeOnClickListener(hasAnim = true) {
            switchTab(Tab.AI_STUDIO)
        }
        binding.btnEmptyTryAi.setSafeOnClickListener(hasAnim = true) {
            switchTab(Tab.AI_STUDIO)
        }

        // Xây dựng chip danh mục
        binding.layoutLibraryCategories.removeAllViews()
        WishAudienceCategory.entries.forEach { category ->
            val chip = createSelectionChip(getString(category.titleRes), isHorizontalList = true)
            chip.setOnClickListener {
                if (selectedCategory != category) {
                    selectedCategory = category
                    refreshLibraryCategoryChips()
                    renderLibraryList()
                }
            }
            categoryChips[category] = chip
            binding.layoutLibraryCategories.addView(chip)
        }
        refreshLibraryCategoryChips()

        binding.etSearchWishes.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString().orEmpty()
                binding.btnClearSearch.isVisible = searchQuery.isNotEmpty()
                renderLibraryList()
            }

            override fun afterTextChanged(s: Editable?) {}
        })
        binding.btnClearSearch.setOnClickListener {
            binding.etSearchWishes.setText("")
        }

        renderLibraryList()
    }

    private fun refreshLibraryCategoryChips() {
        categoryChips.forEach { (category, chip) ->
            val title = getString(category.titleRes)
            val selected = category == selectedCategory
            applyChipStyle(chip, selected)
            chip.text = if (selected && category == WishAudienceCategory.ALL) "✓ $title" else title
        }
    }

    private fun renderLibraryList() {
        val english = isEnglish
        val filtered = TetWishesCatalog.filter(selectedCategory, searchQuery, english)
        val uiModels = filtered.map { wish ->
            val content = wish.content(english)
            WishCardUiModel(
                id = wish.id,
                content = content,
                categoryId = wish.category.id,
                tagLabel = getString(wish.category.titleRes),
                isAiGenerated = false,
                isSaved = savedContentSet.contains(content.trim())
            )
        }
        libraryAdapter.submitList(uiModels)

        binding.tvLibraryCount.text = getString(
            R.string.wishes_count_format,
            uiModels.size,
            TetWishesCatalog.wishes.size
        )
        val isEmpty = uiModels.isEmpty()
        binding.layoutEmptyLibrary.isVisible = isEmpty
        binding.rvLibraryWishes.isVisible = !isEmpty
    }

    private fun setupAiStudioTab() {
        binding.tvWatchAdForAi.text =
            getString(R.string.wishes_ai_btn_watch_ad, AiWishQuotaLogic.AD_REWARD_EXTRA_TURNS)
        binding.tvUseCoinsForAi.text = getString(
            R.string.wishes_ai_btn_use_coins,
            AiWishQuotaLogic.COINS_COST_EXTRA_TURN,
            AiWishQuotaLogic.COINS_REWARD_EXTRA_TURNS
        )

        binding.btnWatchAdForAi.setSafeOnClickListener(hasAnim = true) {
            watchRewardedAdForTurns(autoGenerateAfter = false)
        }
        binding.btnUseCoinsForAi.setSafeOnClickListener(hasAnim = true) {
            unlockTurnWithCoins(autoGenerateAfter = false)
        }

        // 1. Chips người nhận
        binding.chipGroupRecipients.removeAllViews()
        AiWishRecipient.entries.forEach { recipient ->
            val chip = createSelectionChip(getString(recipient.labelRes), isHorizontalList = false)
            chip.setOnClickListener {
                selectedRecipient = recipient
                refreshRecipientChips()
                binding.layoutCustomRecipient.isVisible = recipient == AiWishRecipient.CUSTOM
                if (recipient == AiWishRecipient.CUSTOM) {
                    binding.etCustomRecipient.requestFocus()
                }
            }
            recipientChips[recipient] = chip
            binding.chipGroupRecipients.addView(chip)
        }
        refreshRecipientChips()

        // 2. Chips phong cách
        binding.chipGroupTones.removeAllViews()
        AiWishTone.entries.forEach { tone ->
            val chip = createSelectionChip(getString(tone.labelRes), isHorizontalList = false)
            chip.setOnClickListener {
                selectedTone = tone
                refreshToneChips()
            }
            toneChips[tone] = chip
            binding.chipGroupTones.addView(chip)
        }
        refreshToneChips()

        // 3. Chips chủ đề (chọn nhiều)
        binding.chipGroupTopics.removeAllViews()
        AiWishTopic.entries.forEach { topic ->
            val chip = createSelectionChip(getString(topic.labelRes), isHorizontalList = false)
            chip.setOnClickListener {
                if (selectedTopics.contains(topic)) {
                    selectedTopics.remove(topic)
                } else {
                    selectedTopics.add(topic)
                }
                refreshTopicChips()
            }
            topicChips[topic] = chip
            binding.chipGroupTopics.addView(chip)
        }
        refreshTopicChips()

        binding.etAiContext.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                binding.btnClearAiContext.isVisible = !s.isNullOrEmpty()
            }

            override fun afterTextChanged(s: Editable?) {}
        })
        binding.btnClearAiContext.setOnClickListener { binding.etAiContext.setText("") }

        binding.btnGenerateAiWishes.setSafeOnClickListener(hasAnim = true) {
            onGenerateAiClicked()
        }
        binding.btnRegenerateAi.setSafeOnClickListener(hasAnim = true) {
            onGenerateAiClicked()
        }
        binding.btnAiRetry.setSafeOnClickListener(hasAnim = true) {
            onGenerateAiClicked()
        }
    }

    private fun refreshRecipientChips() {
        recipientChips.forEach { (recipient, chip) ->
            applyChipStyle(chip, recipient == selectedRecipient)
        }
    }

    private fun refreshToneChips() {
        toneChips.forEach { (tone, chip) ->
            applyChipStyle(chip, tone == selectedTone)
        }
    }

    private fun refreshTopicChips() {
        topicChips.forEach { (topic, chip) ->
            applyChipStyle(chip, selectedTopics.contains(topic))
        }
    }

    private fun setupSavedTab() {
        savedAdapter = TetWishesAdapter(this)
        binding.rvSavedWishes.layoutManager = LinearLayoutManager(this)
        binding.rvSavedWishes.adapter = savedAdapter
        binding.btnEmptyBrowseLibrary.setSafeOnClickListener(hasAnim = true) {
            switchTab(Tab.LIBRARY)
        }
    }

    private fun observeData() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    wishesRepository.observeSavedWishes().collectLatest { entities ->
                        savedEntities = entities
                        savedContentSet = entities.mapTo(HashSet()) { it.content.trim() }
                        binding.tabSaved.text = if (entities.isEmpty()) {
                            getString(R.string.wishes_tab_saved)
                        } else {
                            getString(R.string.wishes_tab_saved_count, entities.size)
                        }
                        renderLibraryList()
                        renderSavedList()
                        renderAiResults()
                    }
                }
                launch {
                    quotaManager.quotaFlow.collectLatest { status ->
                        renderQuotaStatus(status)
                    }
                }
                launch {
                    coinPrefs.coinsFlow.collectLatest { coins ->
                        binding.tvAiCoinsBalance.text = getString(
                            R.string.wishes_ai_coins_balance,
                            coinFormat.format(coins)
                        )
                    }
                }
            }
        }
    }

    private fun renderSavedList() {
        val models = savedEntities.map { entity ->
            WishCardUiModel(
                id = "saved_${entity.id}",
                content = entity.content,
                categoryId = entity.categoryId,
                tagLabel = entity.recipientLabel,
                toneLabel = entity.toneLabel,
                isAiGenerated = entity.isAiGenerated,
                isSaved = true,
                savedRowId = entity.id
            )
        }
        savedAdapter.submitList(models)
        val isEmpty = models.isEmpty()
        binding.layoutEmptySaved.isVisible = isEmpty
        binding.rvSavedWishes.isVisible = !isEmpty
    }

    private fun renderQuotaStatus(status: AiQuotaStatus) {
        if (status.isVip) {
            binding.tvTopQuotaPill.text = getString(R.string.card_maker_ai_quota_vip)
            binding.tvAiQuotaStatus.text = getString(R.string.wishes_ai_quota_vip)
            binding.layoutQuotaUnlockRow.isVisible = false
            return
        }

        binding.layoutQuotaUnlockRow.isVisible = true
        val total = status.totalRemaining
        binding.tvTopQuotaPill.text = getString(R.string.wishes_ai_top_pill_count, total)
        binding.tvAiQuotaStatus.text = when {
            status.freeRemaining > 0 && status.extraRemaining > 0 -> getString(
                R.string.wishes_ai_quota_with_extra,
                total,
                status.freeRemaining,
                status.extraRemaining
            )
            status.freeRemaining > 0 -> getString(
                R.string.wishes_ai_quota_free,
                status.freeRemaining,
                status.freeLimit
            )
            status.extraRemaining > 0 -> getString(
                R.string.wishes_ai_quota_extra_only,
                status.extraRemaining
            )
            else -> getString(R.string.wishes_ai_quota_empty)
        }
    }

    private fun onGenerateAiClicked() {
        if (isGeneratingAi) return

        val customRecipient = binding.etCustomRecipient.text?.toString()?.trim().orEmpty()
        if (selectedRecipient == AiWishRecipient.CUSTOM && customRecipient.isEmpty()) {
            Toast.makeText(
                this,
                getString(R.string.wishes_ai_err_custom_recipient_empty),
                Toast.LENGTH_SHORT
            ).show()
            binding.etCustomRecipient.requestFocus()
            return
        }

        if (!quotaManager.canGenerate()) {
            showOutOfQuotaDialog()
            return
        }

        performAiGeneration()
    }

    private fun performAiGeneration() {
        val english = isEnglish
        val recipientLabel = if (selectedRecipient == AiWishRecipient.CUSTOM) {
            binding.etCustomRecipient.text?.toString()?.trim().orEmpty()
        } else {
            getString(selectedRecipient.labelRes)
        }
        val recipientPrompt = if (selectedRecipient == AiWishRecipient.CUSTOM) {
            recipientLabel
        } else {
            if (english) selectedRecipient.promptEn else selectedRecipient.promptVi
        }

        val request = AiWishRequest(
            recipientLabel = recipientLabel,
            recipientPrompt = recipientPrompt,
            tone = selectedTone,
            topics = selectedTopics.toSet(),
            customContext = binding.etAiContext.text?.toString()?.trim().orEmpty(),
            forCardMaker = selectedTone == AiWishTone.SHORT_CARD,
            isEnglish = english
        )

        isGeneratingAi = true
        binding.btnGenerateAiWishes.isEnabled = false
        binding.btnGenerateAiWishes.alpha = 0.6f
        binding.layoutAiLoading.isVisible = true
        binding.cardAiError.isVisible = false

        lifecycleScope.launch {
            val result = aiGenerator.generateWishes(request)
            isGeneratingAi = false
            binding.btnGenerateAiWishes.isEnabled = true
            binding.btnGenerateAiWishes.alpha = 1f
            binding.layoutAiLoading.isVisible = false

            when (result) {
                is AiWishResult.Success -> {
                    lastGeneratedWishes = result.wishes
                    renderAiResults()
                    binding.containerAi.post {
                        binding.containerAi.smoothScrollTo(0, binding.layoutAiResults.top)
                    }
                }
                is AiWishResult.InvalidInput -> {
                    showAiError(AiWishUiMessages.messageFor(this@TetWishesActivity, result.reason))
                }
                is AiWishResult.Error -> {
                    showAiError(AiWishUiMessages.messageFor(this@TetWishesActivity, result.type))
                }
            }
        }
    }

    private fun renderAiResults() {
        val wishes = lastGeneratedWishes
        binding.layoutAiResults.isVisible = wishes.isNotEmpty()
        binding.layoutAiResultCards.removeAllViews()

        val inflater = LayoutInflater.from(this)
        wishes.forEachIndexed { index, generated ->
            val cardBinding = ItemTetWishBinding.inflate(inflater, binding.layoutAiResultCards, false)
            val label = getString(R.string.wishes_ai_result_label, index + 1) +
                " • " + generated.recipientLabel
            val model = WishCardUiModel(
                id = generated.id,
                content = generated.content,
                categoryId = "ai",
                tagLabel = label,
                toneLabel = generated.toneLabel,
                isAiGenerated = true,
                isSaved = savedContentSet.contains(generated.content.trim())
            )
            cardBinding.bindWishCard(model, this)
            binding.layoutAiResultCards.addView(cardBinding.root)
        }
    }

    private fun showAiError(message: String) {
        binding.tvAiErrorMessage.text = message
        binding.cardAiError.isVisible = true
    }

    private fun showOutOfQuotaDialog() {
        val currentCoins = coinPrefs.getCoins()
        AlertDialog.Builder(this)
            .setTitle(R.string.wishes_ai_err_quota_dialog_title)
            .setMessage(R.string.wishes_ai_err_quota_dialog_msg)
            .setPositiveButton(
                getString(R.string.wishes_ai_btn_watch_ad, AiWishQuotaLogic.AD_REWARD_EXTRA_TURNS)
            ) { _, _ ->
                watchRewardedAdForTurns(autoGenerateAfter = true)
            }
            .setNeutralButton(
                getString(
                    R.string.wishes_ai_btn_use_coins,
                    AiWishQuotaLogic.COINS_COST_EXTRA_TURN,
                    AiWishQuotaLogic.COINS_REWARD_EXTRA_TURNS
                ) + " (${coinFormat.format(currentCoins)} xu)"
            ) { _, _ ->
                unlockTurnWithCoins(autoGenerateAfter = true)
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun watchRewardedAdForTurns(autoGenerateAfter: Boolean) {
        Toast.makeText(this, getString(R.string.msg_ad_loading_short), Toast.LENGTH_SHORT).show()
        var earned = false
        adManager.showRewardedAd(
            activity = this,
            placement = AdPlacement.AI_WISH_EXTRA,
            onUserEarnedReward = {
                earned = true
                quotaManager.grantExtraTurnsFromAd()
                Toast.makeText(
                    this,
                    getString(R.string.wishes_ai_ad_reward_success, AiWishQuotaLogic.AD_REWARD_EXTRA_TURNS),
                    Toast.LENGTH_SHORT
                ).show()
            },
            onDismissed = {
                if (earned && autoGenerateAfter) {
                    performAiGeneration()
                }
            },
            onError = { errMsg ->
                Toast.makeText(this, errMsg, Toast.LENGTH_SHORT).show()
            }
        )
    }

    private fun unlockTurnWithCoins(autoGenerateAfter: Boolean) {
        if (quotaManager.unlockExtraTurnWithCoins()) {
            Toast.makeText(
                this,
                getString(
                    R.string.wishes_ai_coins_reward_success,
                    AiWishQuotaLogic.COINS_COST_EXTRA_TURN,
                    AiWishQuotaLogic.COINS_REWARD_EXTRA_TURNS
                ),
                Toast.LENGTH_SHORT
            ).show()
            if (autoGenerateAfter) {
                performAiGeneration()
            }
        } else {
            Toast.makeText(
                this,
                getString(
                    R.string.wishes_ai_not_enough_coins,
                    AiWishQuotaLogic.COINS_COST_EXTRA_TURN,
                    coinPrefs.getCoins()
                ),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun createSelectionChip(label: String, isHorizontalList: Boolean): TextView {
        val density = resources.displayMetrics.density
        return TextView(this).apply {
            text = label
            textSize = 13f
            includeFontPadding = false
            isClickable = true
            isFocusable = true
            setPadding(
                (14 * density).toInt(),
                (8 * density).toInt(),
                (14 * density).toInt(),
                (8 * density).toInt()
            )
            if (isHorizontalList) {
                layoutParams = android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = (8 * density).toInt()
                }
            }
        }
    }

    private fun applyChipStyle(chip: TextView, selected: Boolean) {
        if (selected) {
            chip.setBackgroundResource(R.drawable.bg_chip_selected)
            chip.setTextColor(0xFF2C1A00.toInt())
        } else {
            chip.setBackgroundResource(R.drawable.bg_chip_unselected)
            chip.setTextColor(0xFF5E5246.toInt())
        }
    }

    // ==================== WishCardListener ====================

    override fun onToggleSave(item: WishCardUiModel) {
        lifecycleScope.launch {
            val saved = if (item.savedRowId != null) {
                wishesRepository.removeSavedWish(item.savedRowId)
                false
            } else {
                wishesRepository.toggleSaveWish(
                    content = item.content,
                    categoryId = item.categoryId,
                    recipientLabel = item.tagLabel,
                    toneLabel = item.toneLabel,
                    isAiGenerated = item.isAiGenerated
                )
            }
            AppAnalytics.logFeatureClick(if (saved) "wish_saved" else "wish_unsaved")
            Toast.makeText(
                this@TetWishesActivity,
                getString(if (saved) R.string.wishes_msg_saved else R.string.wishes_msg_unsaved),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    override fun onCopy(item: WishCardUiModel) {
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.wishes_share_subject), item.content))
        AppAnalytics.logFeatureClick("wish_copied")
        Toast.makeText(this, getString(R.string.msg_wish_copied), Toast.LENGTH_SHORT).show()
    }

    override fun onShare(item: WishCardUiModel) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, getString(R.string.wishes_share_subject))
            putExtra(Intent.EXTRA_TEXT, item.content)
        }
        AppAnalytics.logFeatureClick("wish_shared")
        AppOpenGate.skipNextForeground()
        startActivity(Intent.createChooser(intent, getString(R.string.wishes_share_chooser)))
    }

    override fun onMakeCard(item: WishCardUiModel) {
        AppAnalytics.logFeatureClick("wish_to_card_maker")
        CardMakerActivity.start(this, item.content)
    }

    companion object {
        const val EXTRA_OPEN_AI_TAB = "extra_open_ai_tab"

        fun start(context: Context, openAiTab: Boolean = false) {
            val intent = Intent(context, TetWishesActivity::class.java).apply {
                putExtra(EXTRA_OPEN_AI_TAB, openAiTab)
            }
            context.startActivity(intent)
        }
    }
}
