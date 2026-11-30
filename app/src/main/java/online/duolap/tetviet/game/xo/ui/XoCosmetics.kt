package online.duolap.tetviet.game.xo.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import online.duolap.tetviet.R

/**
 * Bộ quân cờ X-O (mua bằng xu trong Cửa hàng). Chỉ thay hình. [id] được lưu trong
 * [online.duolap.tetviet.game.xo.engine.XoPreferences] và gửi lên phòng online: không đổi id đã phát hành.
 */
enum class XoPieceSet(
    val id: String,
    @param:StringRes val nameRes: Int,
    val price: Int,
    @param:DrawableRes val xRes: Int,
    @param:DrawableRes val oRes: Int
) {
    CLASSIC("classic", R.string.xo_set_classic, 0, R.drawable.ic_xo_classic_x, R.drawable.ic_xo_classic_o),
    MAI_DAO("mai_dao", R.string.xo_set_mai_dao, 200, R.drawable.ic_xo_mai, R.drawable.ic_xo_dao),
    PHAO_DEN("phao_den", R.string.xo_set_phao_den, 300, R.drawable.ic_xo_phao, R.drawable.ic_xo_den_long),
    LIXI_XU("lixi_xu", R.string.xo_set_lixi_xu, 400, R.drawable.ic_xo_lixi, R.drawable.ic_xo_dong_vang),
    BANH("banh", R.string.xo_set_banh, 500, R.drawable.ic_xo_banh_chung, R.drawable.ic_xo_banh_tet);

    companion object {
        fun fromId(id: String?): XoPieceSet = entries.firstOrNull { it.id == id } ?: CLASSIC
    }
}

/** Bàn cờ (mua bằng xu). Màu vẽ trong [XoBoardView]. */
enum class XoBoardTheme(
    val id: String,
    @param:StringRes val nameRes: Int,
    val price: Int,
    val boardTop: Int,
    val boardBottom: Int,
    val frame: Int,
    val cell: Int,
    val cellPressed: Int,
    val winLine: Int,
    val pattern: Int
) {
    SON_MAI("son_mai", R.string.xo_theme_son_mai, 0,
        0xFFA3141A.toInt(), 0xFF5E0408.toInt(), 0xFFF2C14E.toInt(), 0x26FFFFFF, 0x40FFE08A, 0xFFFFE08A.toInt(), 0x1FFFD54F),
    GO_MIT("go_mit", R.string.xo_theme_go_mit, 200,
        0xFFD9A066.toInt(), 0xFF9A6233.toInt(), 0xFF5D3A1F.toInt(), 0x33FFF3D6, 0x55FFF3D6, 0xFFC62828.toInt(), 0x225D3A1F),
    NGOC_BICH("ngoc_bich", R.string.xo_theme_ngoc_bich, 300,
        0xFF46A880.toInt(), 0xFF1D5C44.toInt(), 0xFFF2C14E.toInt(), 0x2EFFFFFF, 0x4DFFFFFF, 0xFFFFE08A.toInt(), 0x1FE8FFF4),
    GIAY_DIEP("giay_diep", R.string.xo_theme_giay_diep, 400,
        0xFFFFFAEC.toInt(), 0xFFF1D9A8.toInt(), 0xFFC62828.toInt(), 0x33C98A1C, 0x55C98A1C, 0xFFC62828.toInt(), 0x33FFB300);

    companion object {
        fun fromId(id: String?): XoBoardTheme = entries.firstOrNull { it.id == id } ?: SON_MAI
    }
}
