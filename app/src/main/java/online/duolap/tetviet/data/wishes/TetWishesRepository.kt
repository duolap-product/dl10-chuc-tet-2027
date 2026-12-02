package online.duolap.tetviet.data.wishes

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import online.duolap.tetviet.data.local.SavedTetWishDao
import online.duolap.tetviet.data.local.SavedTetWishEntity
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Kho quản lý lời chúc Tết đã lưu (từ Kho chọn lọc hoặc do AI tạo).
 */
@Singleton
class TetWishesRepository @Inject constructor(
    private val savedDao: SavedTetWishDao
) {
    fun observeSavedWishes(): Flow<List<SavedTetWishEntity>> = savedDao.observeAll()

    fun observeSavedContentSet(): Flow<Set<String>> =
        savedDao.observeSavedContents().map { contents ->
            contents.mapTo(HashSet()) { it.trim() }
        }

    /**
     * Bật/tắt lưu một lời chúc. Trả về `true` nếu vừa lưu, `false` nếu vừa bỏ lưu.
     */
    suspend fun toggleSaveWish(
        content: String,
        categoryId: String,
        recipientLabel: String,
        toneLabel: String = "",
        isAiGenerated: Boolean = false
    ): Boolean = withContext(Dispatchers.IO) {
        val trimmed = content.trim()
        if (savedDao.countByContent(trimmed) > 0) {
            savedDao.deleteByContent(trimmed)
            false
        } else {
            savedDao.insert(
                SavedTetWishEntity(
                    content = trimmed,
                    categoryId = categoryId,
                    recipientLabel = recipientLabel,
                    toneLabel = toneLabel,
                    isAiGenerated = isAiGenerated,
                    createdAt = System.currentTimeMillis()
                )
            )
            true
        }
    }

    suspend fun removeSavedWish(id: Long) = withContext(Dispatchers.IO) {
        savedDao.deleteById(id)
    }
}
