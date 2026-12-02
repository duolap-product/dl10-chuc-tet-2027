package online.duolap.tetviet.data.wishes

import online.duolap.tetviet.data.wishing.WishContentFilter

/**
 * Kho lời chúc Tết Đinh Mùi 2027 chọn lọc, phân loại theo đối tượng và thể loại.
 * Hỗ trợ tìm kiếm cả có dấu và không dấu tiếng Việt.
 */
object TetWishesCatalog {

    val wishes: List<CuratedTetWish> = listOf(
        // ==================== ÔNG BÀ & CHA MẸ ====================
        CuratedTetWish(
            id = "par_1",
            category = WishAudienceCategory.PARENTS,
            contentVi = "Kính chúc Ông Bà và Cha Mẹ một năm mới Đinh Mùi 2027 dồi dào sức khỏe, an khang trường thọ, tâm luôn thanh thản, mãi là mái ấm bình yên cho con cháu sum vầy.",
            contentEn = "Wishing Grandparents and Parents a Year of the Goat 2027 filled with abundant health, peace, and longevity, forever remaining the warm sanctuary where family gathers."
        ),
        CuratedTetWish(
            id = "par_2",
            category = WishAudienceCategory.PARENTS,
            contentVi = "Xuân Đinh Mùi về, con kính chúc Cha Mẹ ăn ngon ngủ yên, tinh thần phơi phới, bách niên giai lão và luôn rạng rỡ nụ cười hạnh phúc bên gia đình.",
            contentEn = "As Spring 2027 arrives, wishing Mom and Dad restful sleep, joyful spirits, long life together, and endless smiles surrounded by family."
        ),
        CuratedTetWish(
            id = "par_3",
            category = WishAudienceCategory.PARENTS,
            contentVi = "Cảm ơn Cha Mẹ đã luôn là điểm tựa vững chắc nhất đời con. Năm mới 2027, con chỉ mong Cha Mẹ thật khỏe mạnh, ít lo âu và tận hưởng thật nhiều niềm vui tuổi già.",
            contentEn = "Thank you Mom and Dad for always being my strongest pillar. In 2027, my greatest wish is for your good health, fewer worries, and joyful peaceful days."
        ),
        CuratedTetWish(
            id = "par_4",
            category = WishAudienceCategory.PARENTS,
            contentVi = "Mừng xuân 2027, kính chúc Ông Bà phúc như Đông Hải, thọ tỷ Nam Sơn, mỗi ngày trôi qua đều nhẹ nhàng, ấm áp tình thân con cháu.",
            contentEn = "Celebrating Spring 2027, wishing Grandparents blessings as vast as the Eastern Sea and longevity as enduring as the Southern Mountains, wrapped in family love."
        ),
        CuratedTetWish(
            id = "par_5",
            category = WishAudienceCategory.PARENTS,
            contentVi = "Tết này điều con trân quý nhất là được về ăn bữa cơm đoàn viên cùng Ba Mẹ. Chúc Ba Mẹ năm mới bình an vô sự, vạn điều cát tường.",
            contentEn = "This Tet, sharing a reunion meal with Mom and Dad is my greatest treasure. Wishing you both safety, peace, and auspicious blessings in 2027."
        ),
        CuratedTetWish(
            id = "par_6",
            category = WishAudienceCategory.PARENTS,
            contentVi = "Chúc Gia đình ta năm Đinh Mùi 2027 trên thuận dưới hòa, cửa nhà sung túc, Cha Mẹ mãi mạnh khỏe để con cháu được phụng dưỡng dài lâu.",
            contentEn = "Wishing our family harmony and abundance in 2027, and wishing Mom and Dad lasting health so we can cherish and care for you for many springs ahead."
        ),

        // ==================== VỢ CHỒNG & NGƯỜI YÊU ====================
        CuratedTetWish(
            id = "lov_1",
            category = WishAudienceCategory.LOVER,
            contentVi = "Chúc mừng năm mới 2027! Cảm ơn em/anh đã luôn nắm tay cùng đi qua mọi vui buồn. Mong năm Đinh Mùi này chúng ta vẫn mãi bình yên, thương nhau nhiều hơn mỗi ngày.",
            contentEn = "Happy New Year 2027! Thank you for holding my hand through every joy and storm. May this year bring us quiet peace and deeper love every day."
        ),
        CuratedTetWish(
            id = "lov_2",
            category = WishAudienceCategory.LOVER,
            contentVi = "Giao thừa nào cũng thật đặc biệt khi có bạn bên cạnh. Chúc nửa kia của mình năm 2027 thật nhiều sức khỏe, rạng rỡ niềm vui và sớm hiện thực hóa mọi ước mơ chung.",
            contentEn = "Every New Year's Eve feels magical beside you. Wishing my better half vibrant health, pure joy, and all our shared dreams coming true in 2027."
        ),
        CuratedTetWish(
            id = "lov_3",
            category = WishAudienceCategory.LOVER,
            contentVi = "Xuân này chẳng ước gì xa xôi, chỉ mong túi mình đủ đầy, lòng mình đủ ấm và hai đứa mãi không rời trong suốt năm Đinh Mùi 2027 nhé!",
            contentEn = "No distant wishes this spring—just wishing for full pockets, warm hearts, and staying inseparable throughout the Year of the Goat 2027!"
        ),
        CuratedTetWish(
            id = "lov_4",
            category = WishAudienceCategory.LOVER,
            contentVi = "Năm cũ khép lại với biết bao kỷ niệm đẹp. Bước sang 2027, chúc tình yêu của chúng ta càng thêm bền chặt, thấu hiểu và ngọt ngào như hoa mai ngày Tết.",
            contentEn = "Closing the past year with sweet memories. Stepping into 2027, may our love grow stronger, kinder, and as radiant as spring apricot blossoms."
        ),
        CuratedTetWish(
            id = "lov_5",
            category = WishAudienceCategory.LOVER,
            contentVi = "Tết 2027 chúc bạn đời yêu dấu luôn bình an, công việc hanh thông và mỗi tối về nhà vẫn luôn thấy ánh đèn ấm áp cùng bữa cơm ngon chờ sẵn.",
            contentEn = "Wishing my beloved partner peace, smooth career success, and a warm welcoming home every evening in 2027."
        ),

        // ==================== BẠN BÈ ====================
        CuratedTetWish(
            id = "fri_1",
            category = WishAudienceCategory.FRIENDS,
            contentVi = "Chúc mừng năm mới Đinh Mùi 2027! Chúc bạn thân một năm sức khỏe dồi dào, công việc bứt phá, tình duyên rực rỡ và lúc nào cũng giữ được nụ cười lạc quan.",
            contentEn = "Happy Lunar New Year 2027! Wishing my dear friend great health, career breakthroughs, glowing romance, and an ever-bright smile."
        ),
        CuratedTetWish(
            id = "fri_2",
            category = WishAudienceCategory.FRIENDS,
            contentVi = "Năm 2027 chúc hội bạn thân: Tiền bạc rủng rỉnh, dự định nào cũng cán đích thành công, và đừng quên tụ họp nhiều hơn dù cuộc sống bận rộn nhé!",
            contentEn = "Wishing my besties in 2027: plenty of wealth, every goal achieved, and plenty more hangouts no matter how busy life gets!"
        ),
        CuratedTetWish(
            id = "fri_3",
            category = WishAudienceCategory.FRIENDS,
            contentVi = "Xuân sang chúc bạn vạn dặm bình an, đi đâu cũng gặp quý nhân, làm điều gì cũng thuận buồm xuôi gió, mọi muộn phiền của năm cũ đều gửi lại phía sau.",
            contentEn = "Spring blessings to you: safe journeys, helpful mentors everywhere, smooth sailing in all plans, and leaving every old worry behind."
        ),
        CuratedTetWish(
            id = "fri_4",
            category = WishAudienceCategory.FRIENDS,
            contentVi = "Chúc bạn năm mới 2027 ngủ đủ giấc, tâm hồn thảnh thơi, tài khoản ting ting đều đặn và luôn được bao quanh bởi những người thật lòng thương quý.",
            contentEn = "Wishing you restful sleep, a peaceful mind, steady bank notifications, and genuine warmth from people who truly care in 2027."
        ),
        CuratedTetWish(
            id = "fri_5",
            category = WishAudienceCategory.FRIENDS,
            contentVi = "Tết Đinh Mùi 2027 chúc bạn vững tay chèo, mạnh mẽ vượt qua mọi thử thách và gặt hái thật nhiều thành tựu đáng tự hào!",
            contentEn = "Happy Year of the Goat 2027! Wishing you steady courage to overcome every challenge and harvest proud milestones ahead!"
        ),

        // ==================== SẾP & ĐỒNG NGHIỆP ====================
        CuratedTetWish(
            id = "col_1",
            category = WishAudienceCategory.COLLEAGUES,
            contentVi = "Nhân dịp năm mới Đinh Mùi 2027, kính chúc Sếp sức khỏe dồi dào, bản lĩnh vững vàng, tiếp tục chèo lái con thuyền công ty gặt hái nhiều thắng lợi rực rỡ!",
            contentEn = "On Lunar New Year 2027, wishing you great health, sharp leadership, and continued success steering our team to remarkable milestones!"
        ),
        CuratedTetWish(
            id = "col_2",
            category = WishAudienceCategory.COLLEAGUES,
            contentVi = "Chúc mừng năm mới toàn thể anh chị em đồng nghiệp! Chúc năm 2027 dự án nào cũng chạy mượt, KPI vượt chỉ tiêu, thưởng về ngập tràn và gia đạo bình an.",
            contentEn = "Happy New Year 2027 to all colleagues! Wishing smooth projects, crushed KPIs, generous bonuses, and peaceful homes for everyone."
        ),
        CuratedTetWish(
            id = "col_3",
            category = WishAudienceCategory.COLLEAGUES,
            contentVi = "Kính chúc Quý Đối Tác và Khách Hàng năm mới 2027 An Khang Thịnh Vượng, Vạn Sự Hanh Thông, hợp tác bền vững và cùng nhau bứt phá vươn xa.",
            contentEn = "Wishing our valued Clients and Partners a prosperous 2027 filled with success, seamless collaboration, and shared growth."
        ),
        CuratedTetWish(
            id = "col_4",
            category = WishAudienceCategory.COLLEAGUES,
            contentVi = "Chúc bạn đồng nghiệp đáng mến một năm Đinh Mùi 2027 làm việc tràn đầy cảm hứng, sếp thương đồng nghiệp quý, lương thưởng tăng đều không ngơi!",
            contentEn = "Wishing my wonderful colleague an inspiring 2027 filled with supportive teammates, appreciative leaders, and steady raises!"
        ),
        CuratedTetWish(
            id = "col_5",
            category = WishAudienceCategory.COLLEAGUES,
            contentVi = "Đầu xuân 2027 kính chúc Anh/Chị sức khỏe viên mãn, tài lộc khai hoa, sự nghiệp thăng tiến vững chắc và luôn giữ ngọn lửa nhiệt huyết trong công việc.",
            contentEn = "Wishing you vibrant health, blooming fortune, steady career advancement, and lasting passion in your work throughout 2027."
        ),

        // ==================== THẦY CÔ ====================
        CuratedTetWish(
            id = "tea_1",
            category = WishAudienceCategory.TEACHERS,
            contentVi = "Nhân dịp Tết Nguyên Đán 2027, em kính chúc Thầy Cô luôn mạnh khỏe, bình an, giữ mãi ngọn lửa tâm huyết để dìu dắt thêm nhiều thế hệ học trò trưởng thành.",
            contentEn = "On Tet 2027, wishing my respected Teachers lasting health, peace, and enduring passion to inspire generations of students."
        ),
        CuratedTetWish(
            id = "tea_2",
            category = WishAudienceCategory.TEACHERS,
            contentVi = "Xuân Đinh Mùi gõ cửa, kính chúc Thầy Cô một năm mới vạn sự cát tường, gia đình sum vầy hạnh phúc, công tác giảng dạy gặp nhiều niềm vui mới.",
            contentEn = "As Spring 2027 arrives, wishing Teachers auspicious joy, a warm happy family, and rewarding days in every classroom."
        ),
        CuratedTetWish(
            id = "tea_3",
            category = WishAudienceCategory.TEACHERS,
            contentVi = "Cảm ơn Thầy Cô đã kiên nhẫn nâng đỡ từng bước trưởng thành của chúng em. Kính chúc Thầy Cô năm mới 2027 an khang, tươi trẻ và trọn vẹn niềm vui nghề giáo.",
            contentEn = "Thank you Teachers for guiding our growth with patience. Wishing you a joyful, healthy, and fulfilling 2027!"
        ),
        CuratedTetWish(
            id = "tea_4",
            category = WishAudienceCategory.TEACHERS,
            contentVi = "Đầu xuân năm mới, em xin gửi lời tri ân sâu sắc nhất tới Thầy Cô. Chúc Thầy Cô năm 2027 dồi dào sức khỏe và luôn tự hào về những chuyến đò tri thức.",
            contentEn = "Sending heartfelt gratitude this New Year. Wishing Teachers robust health and deep pride in every student's journey in 2027."
        ),

        // ==================== TRẺ NHỎ & HỌC SINH ====================
        CuratedTetWish(
            id = "chi_1",
            category = WishAudienceCategory.CHILDREN,
            contentVi = "Chúc con năm mới 2027 hay ăn chóng lớn, ngoan ngoãn lễ phép, học hành chăm chỉ và mỗi ngày đến trường đều thật nhiều niềm vui!",
            contentEn = "Wishing you a 2027 of growing tall and strong, staying kind and curious, doing great in school, and having joyful days!"
        ),
        CuratedTetWish(
            id = "chi_2",
            category = WishAudienceCategory.CHILDREN,
            contentVi = "Xuân Đinh Mùi 2027 chúc em đạt thật nhiều điểm 10 rực rỡ, tự tin khám phá điều hay và chinh phục thành công mọi kỳ thi phía trước!",
            contentEn = "Wishing you top grades, bold curiosity, and flying colors in every exam ahead in Spring 2027!"
        ),
        CuratedTetWish(
            id = "chi_3",
            category = WishAudienceCategory.CHILDREN,
            contentVi = "Chúc các bé năm mới nhận thật nhiều bao lì xì đỏ thắm, khỏe mạnh năng động, vâng lời ông bà cha mẹ và luôn cười giòn tan như pháo hoa giao thừa!",
            contentEn = "Wishing little ones lots of lucky red envelopes, energetic health, loving families, and laughter as bright as New Year fireworks!"
        ),
        CuratedTetWish(
            id = "chi_4",
            category = WishAudienceCategory.CHILDREN,
            contentVi = "Chúc bạn nhỏ tuổi mới thêm tự tin, biết yêu thương sẻ chia, học điều hay lẽ phải và nuôi dưỡng thật nhiều ước mơ đẹp trong năm 2027.",
            contentEn = "Wishing you growing confidence, kindness, wisdom, and bright dreams blooming throughout 2027."
        ),

        // ==================== HÀI HƯỚC & BẮT TREND ====================
        CuratedTetWish(
            id = "fun_1",
            category = WishAudienceCategory.FUNNY,
            contentVi = "Năm mới Đinh Mùi 2027: Chúc bạn tiền vào như nước sông Đà, tiền ra nhỏ giọt như cà phê phin, deadline tự né, sếp tự tăng lương!",
            contentEn = "Happy 2027! May money rush in like a river, flow out like drip coffee, deadlines dodge you, and raises find you automatically!"
        ),
        CuratedTetWish(
            id = "fun_2",
            category = WishAudienceCategory.FUNNY,
            contentVi = "Tết 2027 chúc bạn: Ăn bánh chưng không tăng cân, thức đêm xem pháo hoa không nổi mụn, đi chúc Tết lì xì nặng túi, về nhà bố mẹ không hỏi chuyện lấy chồng/vợ!",
            contentEn = "Tet 2027 wishes: enjoy Banh Chung with zero calories, stay glowing without breakouts, collect heavy red envelopes, and dodge awkward family questions!"
        ),
        CuratedTetWish(
            id = "fun_3",
            category = WishAudienceCategory.FUNNY,
            contentVi = "Chúc bạn năm Đinh Mùi 2027: Đau đầu vì giàu, mệt mỏi vì học giỏi, buồn phiền vì nhiều tiền, ngang trái vì xinh đẹp/đẹp trai và mất ngủ vì chẳng có đối thủ!",
            contentEn = "Wishing you 2027 struggles: headaches from getting rich, fatigue from being brilliant, and sleepless nights from having zero competition!"
        ),
        CuratedTetWish(
            id = "fun_4",
            category = WishAudienceCategory.FUNNY,
            contentVi = "Năm mới 2027 chúc bạn 12 tháng phú quý, 365 ngày phát tài, 8.760 giờ sung túc, không bug không lỗi, mọi việc mượt hơn Wi-Fi 6!",
            contentEn = "Wishing you 12 prosperous months, 365 lucky days, 8,760 joyful hours, zero life bugs, and everything running smoother than fiber Wi-Fi!"
        ),
        CuratedTetWish(
            id = "fun_5",
            category = WishAudienceCategory.FUNNY,
            contentVi = "Xuân 2027 chúc hội FA sớm có người nắm tay đi dạo phố hoa, còn hội có đôi thì ví luôn dày để đưa nhau đi ăn khắp thế gian!",
            contentEn = "Spring 2027: wishing singles a hand to hold at the flower market, and couples a thick wallet for endless food dates!"
        ),

        // ==================== THƠ & CÂU ĐỐI ====================
        CuratedTetWish(
            id = "poe_1",
            category = WishAudienceCategory.POETRY,
            contentVi = "Đinh Mùi gõ cửa đón bình minh,\nXuân trải muôn hoa thắm nghĩa tình.\nChúc bạn an khang tròn phúc lộc,\nGia đình sum họp trọn niềm tin.",
            contentEn = "At dawn the Year of Goat arrives,\nWith blooming grace and joyful lives.\nMay peace and fortune fill your door,\nAnd family love forever thrive."
        ),
        CuratedTetWish(
            id = "poe_2",
            category = WishAudienceCategory.POETRY,
            contentVi = "Thịt mỡ dưa hành câu đối đỏ,\nCây nêu tràng pháo bánh chưng xanh.\nChúc nhau năm mới bình an tới,\nPhúc lộc đầy nhà vạn sự thành.",
            contentEn = "Red couplets gleam, green cakes abound,\nWarm Tet traditions gather round.\nMay peace arrive with spring's first light,\nAnd every cherished hope be crowned."
        ),
        CuratedTetWish(
            id = "poe_3",
            category = WishAudienceCategory.POETRY,
            contentVi = "Tân niên hạnh phúc bình an tiến,\nXuân nhật vinh hoa phú quý lai.",
            contentEn = "New Year brings joy and lasting peace,\nSpring days bring honor, wealth's increase."
        ),
        CuratedTetWish(
            id = "poe_4",
            category = WishAudienceCategory.POETRY,
            contentVi = "Mai vàng khoe sắc thắm sân nhà,\nGió xuân đưa lộc đến muôn hoa.\nKính chúc ông bà luôn khỏe mạnh,\nAn vui sum vầy cả năm qua.",
            contentEn = "Golden blossoms brighten every yard,\nSpring breezes carry luck afar.\nMay elders stay forever well,\nBeneath a warm and peaceful star."
        ),
        CuratedTetWish(
            id = "poe_5",
            category = WishAudienceCategory.POETRY,
            contentVi = "Xuân sang đắc lộc tài hoa nở,\nTết đến an khang phúc thọ dài.\nSự nghiệp hanh thông muôn nẻo sáng,\nGia hòa vạn sự mãi nở mai.",
            contentEn = "Spring blooms with talent, wealth, and grace,\nTet brings long life and warm embrace.\nMay every path in work shine bright,\nWith harmony in every place."
        ),
        CuratedTetWish(
            id = "poe_6",
            category = WishAudienceCategory.POETRY,
            contentVi = "Cung chúc tân xuân phước vĩnh cửu,\nChúc trong gia quyến được an khương.",
            contentEn = "Warm wishes for eternal spring,\nMay home and kin know peaceful days."
        )
    )

    fun filter(
        category: WishAudienceCategory,
        query: String,
        isEnglish: Boolean
    ): List<CuratedTetWish> {
        val trimmed = query.trim()
        val normalizedQuery = if (trimmed.isEmpty()) "" else WishContentFilter.normalize(trimmed)
        return wishes.filter { wish ->
            val matchesCategory = category == WishAudienceCategory.ALL || wish.category == category
            if (!matchesCategory) return@filter false
            if (trimmed.isEmpty()) return@filter true

            val text = wish.content(isEnglish)
            if (text.contains(trimmed, ignoreCase = true)) return@filter true
            if (normalizedQuery.isNotEmpty()) {
                WishContentFilter.normalize(text).contains(normalizedQuery)
            } else {
                false
            }
        }
    }
}
