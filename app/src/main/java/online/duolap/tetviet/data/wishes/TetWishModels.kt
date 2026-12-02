package online.duolap.tetviet.data.wishes

import androidx.annotation.StringRes
import online.duolap.tetviet.R

/**
 * Nhóm đối tượng / thể loại cho kho Lời Chúc Ý Nghĩa.
 */
enum class WishAudienceCategory(
    val id: String,
    @param:StringRes val titleRes: Int
) {
    ALL("all", R.string.wish_aud_all),
    PARENTS("parents", R.string.wish_aud_parents),
    LOVER("lover", R.string.wish_aud_lover),
    FRIENDS("friends", R.string.wish_aud_friends),
    COLLEAGUES("colleagues", R.string.wish_aud_colleagues),
    TEACHERS("teachers", R.string.wish_aud_teachers),
    CHILDREN("children", R.string.wish_aud_children),
    FUNNY("funny", R.string.wish_aud_funny),
    POETRY("poetry", R.string.wish_aud_poetry)
}

/**
 * Đối tượng người nhận đặt sẵn trong Studio AI.
 */
enum class AiWishRecipient(
    val id: String,
    @param:StringRes val labelRes: Int,
    val promptVi: String,
    val promptEn: String
) {
    GRANDPARENTS("grandparents", R.string.wish_rec_grandparents, "Ông Bà", "Grandparents"),
    PARENTS("parents", R.string.wish_rec_parents, "Cha Mẹ", "Parents"),
    SPOUSE("spouse", R.string.wish_rec_spouse, "Vợ hoặc Chồng", "Spouse"),
    LOVER("lover", R.string.wish_rec_lover, "Người Yêu", "Romantic Partner"),
    FRIEND("friend", R.string.wish_rec_friend, "Bạn Thân", "Best Friend"),
    COLLEAGUE("colleague", R.string.wish_rec_colleague, "Đồng Nghiệp", "Colleague"),
    BOSS("boss", R.string.wish_rec_boss, "Sếp / Cấp Trên", "Boss / Manager"),
    PARTNER("partner", R.string.wish_rec_partner, "Đối Tác / Khách Hàng", "Client / Business Partner"),
    TEACHER("teacher", R.string.wish_rec_teacher, "Thầy Cô Giáo", "Teacher / Mentor"),
    CHILD("child", R.string.wish_rec_child, "Em Nhỏ / Con Cháu", "Children / Younger Relatives"),
    CUSTOM("custom", R.string.wish_rec_custom, "", "")
}

/**
 * Phong cách / giọng điệu lời chúc AI.
 */
enum class AiWishTone(
    val id: String,
    @param:StringRes val labelRes: Int,
    val promptVi: String,
    val promptEn: String
) {
    RESPECTFUL(
        id = "respectful",
        labelRes = R.string.wish_tone_respectful,
        promptVi = "Trang trọng, lễ phép, hiếu kính và sâu sắc",
        promptEn = "Respectful, warm, and deeply thoughtful"
    ),
    WARM(
        id = "warm",
        labelRes = R.string.wish_tone_warm,
        promptVi = "Ấm áp, chân thành, gần gũi và giàu cảm xúc",
        promptEn = "Warm, sincere, heartfelt, and affectionate"
    ),
    FUNNY(
        id = "funny",
        labelRes = R.string.wish_tone_funny,
        promptVi = "Hài hước, duyên dáng, tươi vui, bắt trend nhẹ nhàng nhưng vẫn lịch sự",
        promptEn = "Witty, cheerful, lighthearted, and uplifting"
    ),
    POETIC(
        id = "poetic",
        labelRes = R.string.wish_tone_poetic,
        promptVi = "Thơ lục bát 4 câu hoặc cặp câu đối Tết nhịp nhàng, gieo vần chuẩn xác",
        promptEn = "Poetic, lyrical short verse or blessing couplet"
    ),
    SHORT_CARD(
        id = "short_card",
        labelRes = R.string.wish_tone_short,
        promptVi = "Ngắn gọn, súc tích (khoảng 12 đến 24 chữ), tinh tế để in lên thiệp chúc Tết",
        promptEn = "Concise, memorable (12-22 words), ideal for a greeting card"
    )
}

/**
 * Chủ đề trọng tâm muốn gửi gắm trong lời chúc AI.
 */
enum class AiWishTopic(
    val id: String,
    @param:StringRes val labelRes: Int,
    val promptVi: String,
    val promptEn: String
) {
    HEALTH("health", R.string.wish_topic_health, "Sức khỏe, trường thọ, bình an", "Health, longevity, and peace"),
    WEALTH("wealth", R.string.wish_topic_wealth, "Tài lộc, thịnh vượng, phát đạt", "Wealth, fortune, and prosperity"),
    CAREER("career", R.string.wish_topic_career, "Công danh, thăng tiến, hanh thông", "Career growth and success"),
    FAMILY("family", R.string.wish_topic_family, "Gia đạo hòa thuận, sum vầy ấm êm", "Family harmony and togetherness"),
    LOVE("love", R.string.wish_topic_love, "Tình duyên viên mãn, hạnh phúc ngọt ngào", "Love, romance, and happiness"),
    STUDY("study", R.string.wish_topic_study, "Học hành tấn tới, thi cử đỗ đạt", "Academic excellence and bright learning")
}

/**
 * Một lời chúc chọn lọc có sẵn trong app.
 */
data class CuratedTetWish(
    val id: String,
    val category: WishAudienceCategory,
    val contentVi: String,
    val contentEn: String
) {
    fun content(isEnglish: Boolean): String = if (isEnglish) contentEn else contentVi
}

/**
 * Tham số đầu vào để tạo lời chúc Tết bằng AI.
 */
data class AiWishRequest(
    val recipientLabel: String,
    val recipientPrompt: String,
    val tone: AiWishTone,
    val topics: Set<AiWishTopic>,
    val customContext: String = "",
    val forCardMaker: Boolean = false,
    val isEnglish: Boolean = false
)

/**
 * Một phương án lời chúc do AI tạo ra.
 */
data class GeneratedTetWish(
    val id: String,
    val content: String,
    val recipientLabel: String,
    val toneLabel: String,
    val isCardReady: Boolean = false
)

/**
 * Trạng thái lượt tạo AI trong ngày (theo giờ Việt Nam).
 */
data class AiQuotaStatus(
    val freeRemaining: Int,
    val extraRemaining: Int,
    val isVip: Boolean,
    val freeLimit: Int = AiWishQuotaLogic.FREE_DAILY_LIMIT
) {
    val totalRemaining: Int get() = if (isVip) Int.MAX_VALUE else freeRemaining + extraRemaining
    val canGenerate: Boolean get() = isVip || totalRemaining > 0
}

enum class AiErrorType {
    NO_INTERNET,
    QUOTA_EXCEEDED,
    SERVICE_NOT_CONFIGURED,
    SAFETY_BLOCKED,
    EMPTY_RESPONSE,
    UNKNOWN
}

sealed interface AiWishResult {
    data class Success(
        val wishes: List<GeneratedTetWish>,
        val modelUsed: String
    ) : AiWishResult

    data class InvalidInput(
        val reason: online.duolap.tetviet.data.wishing.WishContentFilter.Rejection
    ) : AiWishResult

    data class Error(
        val type: AiErrorType,
        val detail: String? = null
    ) : AiWishResult
}
