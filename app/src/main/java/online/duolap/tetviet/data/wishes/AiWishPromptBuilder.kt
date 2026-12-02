package online.duolap.tetviet.data.wishes

import online.duolap.tetviet.data.wishing.WishContentFilter

/**
 * Xây dựng prompt chuẩn Tết Đinh Mùi 2027, kiểm duyệt đầu vào tuỳ chỉnh và phân tích phản hồi JSON/text từ AI.
 * Kotlin thuần, có unit test.
 */
object AiWishPromptBuilder {

    const val MAX_CUSTOM_INPUT_LENGTH = 120
    const val MAX_WISHES_COUNT = 3

    /**
     * Kiểm tra đầu vào tự nhập (người nhận tuỳ chỉnh hoặc chi tiết riêng).
     * Trả về null nếu hợp lệ.
     */
    fun validateCustomTexts(
        customRecipient: String?,
        customContext: String
    ): WishContentFilter.Rejection? {
        if (!customRecipient.isNullOrBlank()) {
            checkSingleText(customRecipient)?.let { return it }
        }
        if (customContext.isNotBlank()) {
            checkSingleText(customContext)?.let { return it }
        }
        return null
    }

    private fun checkSingleText(raw: String): WishContentFilter.Rejection? {
        val trimmed = raw.trim()
        if (trimmed.length > MAX_CUSTOM_INPUT_LENGTH) {
            return WishContentFilter.Rejection.TOO_LONG
        }
        // WishContentFilter giới hạn 100 ký tự, nên truyền phần cắt gọn 100 ký tự cho bộ lọc từ nhạy cảm/link/SĐT
        val rejection = WishContentFilter.check(trimmed.take(WishContentFilter.MAX_LENGTH))
        return if (rejection == WishContentFilter.Rejection.EMPTY || rejection == WishContentFilter.Rejection.TOO_LONG) {
            null
        } else {
            rejection
        }
    }

    fun buildSystemInstruction(request: AiWishRequest): String {
        return if (request.isEnglish) {
            """
            You are a warm, culturally knowledgeable Vietnamese Lunar New Year (Tet Dinh Mui 2027 - Year of the Goat) greeting writer.
            Generate exactly $MAX_WISHES_COUNT distinct, meaningful, natural, ready-to-send New Year wishes.
            Guidelines:
            - Match the recipient relationship and requested tone accurately.
            - Keep each wish heartfelt, positive, and culturally respectful (no clichés stuffed together, no markdown bold/bullets, no numbering prefixes, no introductory text).
            - Incorporate personal details naturally if provided, without inventing fake facts.
            - If forCardMaker is true or tone is short_card, keep each wish concise (around 12-24 words) so it fits cleanly on a greeting card.
            - Return ONLY valid JSON matching {"wishes": ["...", "...", "..."]}.
            """.trimIndent()
        } else {
            """
            Bạn là chuyên gia viết lời chúc Tết Nguyên Đán Việt Nam (năm Đinh Mùi 2027 - năm con Dê, mệnh Thiên Hà Thủy) giàu cảm xúc, tinh tế và chuẩn văn hóa Việt.
            Hãy tạo đúng $MAX_WISHES_COUNT lời chúc khác biệt rõ nét về cách diễn đạt để người dùng lựa chọn.
            Nguyên tắc bắt buộc:
            - Dùng tiếng Việt tự nhiên, đúng đại từ xưng hô phù hợp với người nhận (kính trọng với ông bà/cha mẹ/thầy cô/sếp, thân mật với bạn bè/người yêu).
            - Không dùng markdown (**), không đánh số 1. 2. 3., không kèm lời mở đầu hay giải thích.
            - Lồng ghép khéo léo chi tiết riêng nếu người dùng cung cấp; tuyệt đối không bịa thông tin nhạy cảm.
            - Nếu là dạng ghi thiệp (forCardMaker = true hoặc phong cách ngắn gọn), mỗi lời chúc dài khoảng 14-26 chữ để hiển thị đẹp trên thiệp.
            - Nếu là thơ lục bát hoặc câu đối, giữ đúng niêm luật, vần điệu và ngắt dòng tự nhiên bằng \n.
            - Chỉ trả về JSON hợp lệ theo định dạng {"wishes": ["...", "...", "..."]}.
            """.trimIndent()
        }
    }

    fun buildUserPrompt(request: AiWishRequest): String {
        val topicsText = if (request.topics.isEmpty()) {
            if (request.isEnglish) "Peace, good health, and good fortune" else "Bình an, sức khỏe và tài lộc"
        } else {
            request.topics.joinToString(", ") {
                if (request.isEnglish) it.promptEn else it.promptVi
            }
        }

        val toneText = if (request.isEnglish) request.tone.promptEn else request.tone.promptVi
        val safeContext = request.customContext.trim().take(MAX_CUSTOM_INPUT_LENGTH)
        val safeRecipient = request.recipientPrompt.trim().take(MAX_CUSTOM_INPUT_LENGTH)

        return if (request.isEnglish) {
            buildString {
                appendLine("Occasion: Lunar New Year 2027 (Year of the Goat - Dinh Mui)")
                appendLine("Recipient: $safeRecipient")
                appendLine("Tone & style: $toneText")
                appendLine("Key themes: $topicsText")
                appendLine("forCardMaker: ${request.forCardMaker}")
                if (safeContext.isNotEmpty()) {
                    appendLine("Personal details: $safeContext")
                }
                append("Generate $MAX_WISHES_COUNT distinct wishes: #1 heartfelt classic, #2 fresh & personalized, #3 memorable & uplifting.")
            }
        } else {
            buildString {
                appendLine("Dịp lễ: Tết Nguyên Đán Đinh Mùi 2027")
                appendLine("Người nhận: $safeRecipient")
                appendLine("Phong cách: $toneText")
                appendLine("Điều muốn chúc: $topicsText")
                appendLine("forCardMaker: ${request.forCardMaker}")
                if (safeContext.isNotEmpty()) {
                    appendLine("Chi tiết cá nhân hóa: $safeContext")
                }
                append("Tạo $MAX_WISHES_COUNT phương án khác nhau: phương án 1 truyền thống sâu sắc, phương án 2 tươi mới tinh tế, phương án 3 ấn tượng giàu cảm xúc.")
            }
        }
    }

    /**
     * Phân tích JSON `{"wishes": [...]}` hoặc danh sách fallback nếu model trả về dạng text.
     */
    fun parseResponse(
        rawText: String,
        recipientLabel: String,
        toneLabel: String,
        isCardReady: Boolean
    ): List<GeneratedTetWish> {
        val cleanedRaw = stripMarkdownFence(rawText).trim()
        if (cleanedRaw.isEmpty()) return emptyList()

        val extracted = parseJsonList(cleanedRaw).ifEmpty { parseFallbackLines(cleanedRaw) }

        return extracted
            .map { cleanWishItem(it) }
            .filter { it.length >= 12 }
            .distinct()
            .take(MAX_WISHES_COUNT)
            .mapIndexed { index, text ->
                GeneratedTetWish(
                    id = "ai_${System.currentTimeMillis()}_$index",
                    content = text,
                    recipientLabel = recipientLabel,
                    toneLabel = toneLabel,
                    isCardReady = isCardReady
                )
            }
    }

    private fun stripMarkdownFence(text: String): String {
        var result = text.trim()
        if (result.startsWith("```")) {
            val firstNewline = result.indexOf('\n')
            if (firstNewline >= 0) {
                result = result.substring(firstNewline + 1)
            }
            val lastFence = result.lastIndexOf("```")
            if (lastFence >= 0) {
                result = result.substring(0, lastFence)
            }
        }
        return result.trim()
    }

    private fun parseJsonList(text: String): List<String> {
        // Bộ phân tích JSON thuần Kotlin (hoạt động giống nhau trên cả Android lẫn JVM unit test không có stub org.json)
        val keyIndex = text.indexOf("\"wishes\"")
        val arrayStart = if (keyIndex >= 0) {
            text.indexOf('[', keyIndex)
        } else {
            text.indexOf('[')
        }
        if (arrayStart < 0) return emptyList()

        val items = mutableListOf<String>()
        var i = arrayStart + 1
        val len = text.length
        while (i < len) {
            val ch = text[i]
            when {
                ch == ']' -> break
                ch == '"' -> {
                    val (decoded, nextIndex) = readJsonString(text, i + 1)
                    if (decoded.isNotBlank()) items.add(decoded.trim())
                    i = nextIndex
                }
                else -> i++
            }
        }
        return items
    }

    private fun readJsonString(text: String, startAfterQuote: Int): Pair<String, Int> {
        val sb = StringBuilder()
        var i = startAfterQuote
        val len = text.length
        while (i < len) {
            val c = text[i]
            if (c == '"') {
                return sb.toString() to (i + 1)
            }
            if (c == '\\' && i + 1 < len) {
                val next = text[i + 1]
                when (next) {
                    '"', '\\', '/' -> {
                        sb.append(next)
                        i += 2
                    }
                    'n' -> {
                        sb.append('\n')
                        i += 2
                    }
                    'r' -> {
                        i += 2
                    }
                    't' -> {
                        sb.append(' ')
                        i += 2
                    }
                    'b', 'f' -> {
                        i += 2
                    }
                    'u' -> {
                        if (i + 5 < len) {
                            val hex = text.substring(i + 2, i + 6)
                            val code = hex.toIntOrNull(16)
                            if (code != null) {
                                sb.append(code.toChar())
                                i += 6
                                continue
                            }
                        }
                        sb.append(next)
                        i += 2
                    }
                    else -> {
                        sb.append(next)
                        i += 2
                    }
                }
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString() to len
    }

    private fun parseFallbackLines(text: String): List<String> {
        val numberedSplit = text.split(Regex("""(?m)^(?:\d+[.)]|[-*•])\s+"""))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (numberedSplit.size >= 2) return numberedSplit

        return text.split(Regex("""\n{2,}"""))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }

    private fun cleanWishItem(raw: String): String {
        var s = raw.trim()
        // Bỏ tiền tố "1. ", "- ", "* " nếu còn sót
        s = s.replace(Regex("""^(?:\d+[.)]\s*|[-*•]\s*)"""), "")
        // Bỏ dấu ngoặc kép bao toàn bộ chuỗi
        if ((s.startsWith("\"") && s.endsWith("\"")) ||
            (s.startsWith("“") && s.endsWith("”"))
        ) {
            if (s.length >= 2) s = s.substring(1, s.length - 1).trim()
        }
        // Loại bỏ markdown đậm/nghiêng đơn giản
        s = s.replace("**", "")
        return s.trim()
    }
}
