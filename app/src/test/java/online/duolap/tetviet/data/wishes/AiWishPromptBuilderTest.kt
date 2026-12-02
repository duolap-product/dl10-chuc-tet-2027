package online.duolap.tetviet.data.wishes

import online.duolap.tetviet.data.wishing.WishContentFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiWishPromptBuilderTest {

    @Test
    fun `validateCustomTexts allows normal details and blocks links or phones`() {
        assertNull(AiWishPromptBuilder.validateCustomTexts("Bác Hùng", "Thích uống trà, mới nghỉ hưu"))
        assertEquals(
            WishContentFilter.Rejection.LINK,
            AiWishPromptBuilder.validateCustomTexts(null, "Xem tại https://example.com")
        )
        assertEquals(
            WishContentFilter.Rejection.PHONE,
            AiWishPromptBuilder.validateCustomTexts(null, "Gọi 0912 345 678 nhé")
        )
        assertEquals(
            WishContentFilter.Rejection.TOO_LONG,
            AiWishPromptBuilder.validateCustomTexts(null, "a".repeat(121))
        )
    }

    @Test
    fun `parseResponse parses json inside markdown fence`() {
        val raw = """
            ```json
            {
              "wishes": [
                "Chúc Ông Bà năm mới Đinh Mùi 2027 dồi dào sức khỏe, an khang trường thọ.",
                "Kính chúc Ông Bà xuân mới vui vầy, con cháu thảo hiền, gia đạo ấm êm.",
                "Tết 2027 chúc Ông Bà luôn bình an, rạng rỡ nụ cười mỗi ngày."
              ]
            }
            ```
        """.trimIndent()

        val result = AiWishPromptBuilder.parseResponse(raw, "Ông Bà", "Trang trọng", isCardReady = false)
        assertEquals(3, result.size)
        assertTrue(result[0].content.startsWith("Chúc Ông Bà"))
    }

    @Test
    fun `parseResponse preserves escaped newlines and quotes in json`() {
        val raw = """{"wishes":["Mai vàng \"nở rộ\" sân nhà,\nXuân sang phúc lộc thuận hòa quanh năm.","An khang thịnh vượng đầu xuân."]}"""
        val result = AiWishPromptBuilder.parseResponse(raw, "Ông Bà", "Thơ", isCardReady = false)
        assertEquals(2, result.size)
        assertTrue(result[0].content.contains("Mai vàng \"nở rộ\" sân nhà,\nXuân sang"))
    }

    @Test
    fun `parseResponse falls back to numbered lines when non-json`() {
        val raw = """
            1. "Chúc mừng năm mới 2027 vạn sự như ý, tỷ sự như mơ."
            2. "Xuân sang chúc bạn sức khỏe dồi dào, tài lộc tấn tới."
            3. "Năm Đinh Mùi bình an, gia đình hạnh phúc sum vầy."
        """.trimIndent()

        val result = AiWishPromptBuilder.parseResponse(raw, "Bạn Thân", "Ấm áp", isCardReady = true)
        assertEquals(3, result.size)
        assertTrue(result.all { it.isCardReady })
        assertTrue(result.none { it.content.startsWith("1.") || it.content.startsWith("\"") })
    }

    @Test
    fun `prompt includes custom context and card constraint when requested`() {
        val request = AiWishRequest(
            recipientLabel = "Cha Mẹ",
            recipientPrompt = "Cha Mẹ",
            tone = AiWishTone.SHORT_CARD,
            topics = setOf(AiWishTopic.HEALTH, AiWishTopic.FAMILY),
            customContext = "Bố mới nghỉ hưu",
            forCardMaker = true,
            isEnglish = false
        )
        val prompt = AiWishPromptBuilder.buildUserPrompt(request)
        assertTrue(prompt.contains("Cha Mẹ"))
        assertTrue(prompt.contains("forCardMaker: true"))
        assertTrue(prompt.contains("Bố mới nghỉ hưu"))
    }
}
