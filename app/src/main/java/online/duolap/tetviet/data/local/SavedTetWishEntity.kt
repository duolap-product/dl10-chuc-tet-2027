package online.duolap.tetviet.data.local

import androidx.annotation.Keep
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Lời chúc Tết được người dùng lưu lại (từ kho lời chúc chọn lọc hoặc do AI tạo).
 */
@Keep
@Entity(tableName = "saved_tet_wishes")
data class SavedTetWishEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val content: String,
    val categoryId: String,
    val recipientLabel: String,
    val toneLabel: String = "",
    @ColumnInfo(defaultValue = "0") val isAiGenerated: Boolean = false,
    @ColumnInfo(defaultValue = "0") val createdAt: Long = System.currentTimeMillis()
)
