package online.duolap.tetviet.data.wishes

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import online.duolap.tetviet.data.local.BauCuaPreferences
import online.duolap.tetviet.data.local.VipPreferences
import online.duolap.tetviet.widget.TetCountdown
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Logic thuần (không phụ thuộc Android) để tính và cập nhật hạn mức tạo lời chúc AI theo ngày giờ Việt Nam.
 */
object AiWishQuotaLogic {

    const val FREE_DAILY_LIMIT = 5
    const val AD_REWARD_EXTRA_TURNS = 3
    const val COINS_COST_EXTRA_TURN = 10
    const val COINS_REWARD_EXTRA_TURNS = 1

    data class Snapshot(
        val dayKey: Long,
        val freeUsed: Int,
        val extraTurns: Int
    )

    fun normalizeForDay(currentDayKey: Long, snapshot: Snapshot): Snapshot {
        return if (snapshot.dayKey != currentDayKey) {
            Snapshot(
                dayKey = currentDayKey,
                freeUsed = 0,
                extraTurns = snapshot.extraTurns.coerceAtLeast(0)
            )
        } else {
            snapshot.copy(
                freeUsed = snapshot.freeUsed.coerceAtLeast(0),
                extraTurns = snapshot.extraTurns.coerceAtLeast(0)
            )
        }
    }

    fun statusFor(currentDayKey: Long, snapshot: Snapshot, isVip: Boolean): AiQuotaStatus {
        val normalized = normalizeForDay(currentDayKey, snapshot)
        val freeRemaining = (FREE_DAILY_LIMIT - normalized.freeUsed).coerceAtLeast(0)
        return AiQuotaStatus(
            freeRemaining = freeRemaining,
            extraRemaining = normalized.extraTurns,
            isVip = isVip,
            freeLimit = FREE_DAILY_LIMIT
        )
    }

    /**
     * Trừ 1 lượt sau khi tạo thành công. Ưu tiên trừ lượt miễn phí trong ngày trước, rồi mới tới lượt thưởng.
     */
    fun consumeOneTurn(currentDayKey: Long, snapshot: Snapshot, isVip: Boolean): Snapshot {
        val normalized = normalizeForDay(currentDayKey, snapshot)
        if (isVip) return normalized

        val freeRemaining = (FREE_DAILY_LIMIT - normalized.freeUsed).coerceAtLeast(0)
        return when {
            freeRemaining > 0 -> normalized.copy(freeUsed = normalized.freeUsed + 1)
            normalized.extraTurns > 0 -> normalized.copy(extraTurns = normalized.extraTurns - 1)
            else -> normalized
        }
    }

    fun addExtraTurns(currentDayKey: Long, snapshot: Snapshot, amount: Int): Snapshot {
        val normalized = normalizeForDay(currentDayKey, snapshot)
        return normalized.copy(extraTurns = (normalized.extraTurns + amount).coerceAtLeast(0))
    }
}

/**
 * Quản lý hạn mức lượt tạo lời chúc AI mỗi ngày (5 lượt miễn phí/ngày theo giờ VN),
 * kết hợp mở thêm lượt bằng quảng cáo có thưởng hoặc Xu may mắn.
 */
@Singleton
class AiWishQuotaManager @Inject constructor(
    @ApplicationContext context: Context,
    private val vipPreferences: VipPreferences,
    private val coinPrefs: BauCuaPreferences
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _quotaFlow = MutableStateFlow(computeStatus())
    val quotaFlow: StateFlow<AiQuotaStatus> = _quotaFlow.asStateFlow()

    init {
        scope.launch {
            vipPreferences.isVip.collect {
                refresh()
            }
        }
    }

    fun refresh(): AiQuotaStatus {
        val normalized = normalizeAndPersistIfDayChanged()
        val status = AiWishQuotaLogic.statusFor(today(), normalized, vipPreferences.isVip.value)
        _quotaFlow.value = status
        return status
    }

    fun canGenerate(): Boolean = refresh().canGenerate

    /**
     * Chỉ gọi sau khi AI tạo lời chúc thành công để không làm mất lượt khi mất mạng hoặc lỗi dịch vụ.
     */
    @Synchronized
    fun consumeOneTurnOnSuccess(): AiQuotaStatus {
        val todayKey = today()
        val updated = AiWishQuotaLogic.consumeOneTurn(
            currentDayKey = todayKey,
            snapshot = readSnapshot(),
            isVip = vipPreferences.isVip.value
        )
        writeSnapshot(updated)
        return AiWishQuotaLogic.statusFor(todayKey, updated, vipPreferences.isVip.value).also {
            _quotaFlow.value = it
        }
    }

    @Synchronized
    fun grantExtraTurnsFromAd(): AiQuotaStatus {
        val todayKey = today()
        val updated = AiWishQuotaLogic.addExtraTurns(
            currentDayKey = todayKey,
            snapshot = readSnapshot(),
            amount = AiWishQuotaLogic.AD_REWARD_EXTRA_TURNS
        )
        writeSnapshot(updated)
        return AiWishQuotaLogic.statusFor(todayKey, updated, vipPreferences.isVip.value).also {
            _quotaFlow.value = it
        }
    }

    @Synchronized
    fun unlockExtraTurnWithCoins(): Boolean {
        if (!coinPrefs.deductCoins(AiWishQuotaLogic.COINS_COST_EXTRA_TURN)) {
            return false
        }
        val todayKey = today()
        val updated = AiWishQuotaLogic.addExtraTurns(
            currentDayKey = todayKey,
            snapshot = readSnapshot(),
            amount = AiWishQuotaLogic.COINS_REWARD_EXTRA_TURNS
        )
        writeSnapshot(updated)
        _quotaFlow.value = AiWishQuotaLogic.statusFor(todayKey, updated, vipPreferences.isVip.value)
        return true
    }

    private fun computeStatus(): AiQuotaStatus {
        return AiWishQuotaLogic.statusFor(today(), readSnapshot(), vipPreferences.isVip.value)
    }

    private fun normalizeAndPersistIfDayChanged(): AiWishQuotaLogic.Snapshot {
        val todayKey = today()
        val current = readSnapshot()
        val normalized = AiWishQuotaLogic.normalizeForDay(todayKey, current)
        if (normalized != current) {
            writeSnapshot(normalized)
        }
        return normalized
    }

    private fun readSnapshot(): AiWishQuotaLogic.Snapshot {
        val savedDay = prefs.getLong(KEY_DAY_KEY, -1L)
        val freeUsed = prefs.getInt(KEY_FREE_USED, 0)
        val extra = prefs.getInt(KEY_EXTRA_TURNS, 0)
        return AiWishQuotaLogic.Snapshot(savedDay, freeUsed, extra)
    }

    private fun writeSnapshot(snapshot: AiWishQuotaLogic.Snapshot) {
        prefs.edit {
            putLong(KEY_DAY_KEY, snapshot.dayKey)
            putInt(KEY_FREE_USED, snapshot.freeUsed)
            putInt(KEY_EXTRA_TURNS, snapshot.extraTurns)
        }
    }

    private fun today(): Long = TetCountdown.dayIndex()

    companion object {
        private const val PREFS_NAME = "ai_wish_quota_prefs"
        private const val KEY_DAY_KEY = "day_key"
        private const val KEY_FREE_USED = "free_used"
        private const val KEY_EXTRA_TURNS = "extra_turns"
    }
}
