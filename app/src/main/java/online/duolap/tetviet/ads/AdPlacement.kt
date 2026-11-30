package online.duolap.tetviet.ads

/**
 * Các vị trí hiển thị quảng cáo trong app, dùng để định tuyến Ad Unit theo nhóm màn hình
 * và đo hiệu quả / giá trị đấu giá (ILRD) trên Firebase Analytics.
 */
enum class AdPlacement(val key: String, val format: AdFormat) {
    // Rewarded
    UNLOCK_FEATURE("unlock_feature", AdFormat.REWARDED),
    BAUCUA_DOUBLE_GIFT("baucua_double_gift", AdFormat.REWARDED),
    BAUCUA_EXTRA_COINS("baucua_extra_coins", AdFormat.REWARDED),
    DAP_CHUOT_REVIVE("dap_chuot_revive", AdFormat.REWARDED),
    DAP_CHUOT_DOUBLE_COINS("dap_chuot_double_coins", AdFormat.REWARDED),
    OAN_QUAN_HINT("oan_quan_hint", AdFormat.REWARDED),
    OAN_QUAN_UNDO("oan_quan_undo", AdFormat.REWARDED),
    OAN_QUAN_DOUBLE_COINS("oan_quan_double_coins", AdFormat.REWARDED),
    DAILY_CHECKIN_DOUBLE("daily_checkin_double", AdFormat.REWARDED),
    DE_PHI_REVIVE("de_phi_revive", AdFormat.REWARDED),
    WISHING_EXTRA_WISH("wishing_extra_wish", AdFormat.REWARDED),
    XO_DOUBLE_COINS("xo_double_coins", AdFormat.REWARDED),
    DE_PHI_DOUBLE_COINS("de_phi_double_coins", AdFormat.REWARDED),

    // Interstitial
    CARD_SAVED("card_saved", AdFormat.INTERSTITIAL),
    LUCKY_WHEEL_SPIN("lucky_wheel_spin", AdFormat.INTERSTITIAL),
    DAP_CHUOT_BREAK("dap_chuot_break", AdFormat.INTERSTITIAL),
    OAN_QUAN_BREAK("oan_quan_break", AdFormat.INTERSTITIAL),
    WISHING_LANTERN_BREAK("wishing_lantern_break", AdFormat.INTERSTITIAL),
    DE_PHI_BREAK("de_phi_break", AdFormat.INTERSTITIAL),
    XO_BREAK("xo_break", AdFormat.INTERSTITIAL),

    // Banner (chỉ đặt ở màn hình đọc/lướt nội dung, không đặt ở game hay màn hình thao tác nhiều)
    BANNER_TET_CUSTOMS("banner_tet_customs", AdFormat.BANNER),
    BANNER_TET_PHOTOS("banner_tet_photos", AdFormat.BANNER),
    BANNER_MUSIC_SELECTION("banner_music_selection", AdFormat.BANNER),

    // App Open (khi người dùng quay lại app từ nền)
    APP_OPEN_RESUME("app_open_resume", AdFormat.APP_OPEN);

    enum class AdFormat(val key: String) {
        REWARDED("rewarded"),
        INTERSTITIAL("interstitial"),
        BANNER("banner"),
        APP_OPEN("app_open")
    }
}
