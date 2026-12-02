package online.duolap.tetviet.adapters

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import online.duolap.tetviet.R
import online.duolap.tetviet.databinding.ItemTetWishBinding
import online.duolap.tetviet.views.setSafeOnClickListener

/**
 * Dữ liệu hiển thị thống nhất cho mỗi thẻ lời chúc (Kho chọn lọc, Kết quả AI, Đã lưu).
 */
data class WishCardUiModel(
    val id: String,
    val content: String,
    val categoryId: String,
    val tagLabel: String,
    val toneLabel: String = "",
    val isAiGenerated: Boolean = false,
    val isSaved: Boolean = false,
    val savedRowId: Long? = null
)

interface WishCardListener {
    fun onToggleSave(item: WishCardUiModel)
    fun onCopy(item: WishCardUiModel)
    fun onShare(item: WishCardUiModel)
    fun onMakeCard(item: WishCardUiModel)
}

/**
 * Dùng chung cho cả RecyclerView lẫn danh sách thẻ AI tạo inline để không trùng lặp logic hiển thị.
 */
fun ItemTetWishBinding.bindWishCard(
    item: WishCardUiModel,
    listener: WishCardListener
) {
    tvCategoryTag.text = item.tagLabel
    tvAiBadge.isVisible = item.isAiGenerated
    tvWishContent.text = item.content

    btnSaveWish.setImageResource(
        if (item.isSaved) R.drawable.ic_heart_filled else R.drawable.ic_heart_outline
    )
    btnSaveWish.contentDescription = root.context.getString(
        if (item.isSaved) R.string.wishes_action_unsave else R.string.wishes_action_save
    )

    btnSaveWish.setSafeOnClickListener(hasAnim = true) { listener.onToggleSave(item) }
    btnCopyWish.setSafeOnClickListener(hasAnim = true) { listener.onCopy(item) }
    btnShareWish.setSafeOnClickListener(hasAnim = true) { listener.onShare(item) }
    btnMakeCard.setSafeOnClickListener(hasAnim = true) { listener.onMakeCard(item) }
}

class TetWishesAdapter(
    private val listener: WishCardListener
) : ListAdapter<WishCardUiModel, TetWishesAdapter.WishViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): WishViewHolder {
        val binding = ItemTetWishBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return WishViewHolder(binding)
    }

    override fun onBindViewHolder(holder: WishViewHolder, position: Int) {
        holder.binding.bindWishCard(getItem(position), listener)
    }

    class WishViewHolder(val binding: ItemTetWishBinding) : RecyclerView.ViewHolder(binding.root)

    private object DiffCallback : DiffUtil.ItemCallback<WishCardUiModel>() {
        override fun areItemsTheSame(oldItem: WishCardUiModel, newItem: WishCardUiModel): Boolean =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: WishCardUiModel, newItem: WishCardUiModel): Boolean =
            oldItem == newItem
    }
}
