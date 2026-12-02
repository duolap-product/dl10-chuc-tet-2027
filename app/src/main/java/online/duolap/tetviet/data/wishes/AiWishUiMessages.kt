package online.duolap.tetviet.data.wishes

import android.content.Context
import online.duolap.tetviet.R
import online.duolap.tetviet.data.wishing.WishContentFilter

/**
 * Chuyển mã lỗi / lý do từ chối đầu vào AI sang thông báo thân thiện theo ngôn ngữ hiện tại.
 */
object AiWishUiMessages {

    fun messageFor(context: Context, rejection: WishContentFilter.Rejection): String {
        val resId = when (rejection) {
            WishContentFilter.Rejection.TOO_LONG -> R.string.wishing_reject_too_long
            WishContentFilter.Rejection.BAD_WORD -> R.string.wishing_reject_bad_word
            WishContentFilter.Rejection.LINK -> R.string.wishing_reject_link
            WishContentFilter.Rejection.PHONE -> R.string.wishing_reject_phone
            WishContentFilter.Rejection.EMAIL -> R.string.wishing_reject_email
            WishContentFilter.Rejection.SPAM -> R.string.wishing_reject_spam
            WishContentFilter.Rejection.EMPTY -> R.string.wishes_ai_err_custom_recipient_empty
        }
        return context.getString(resId)
    }

    fun messageFor(context: Context, errorType: AiErrorType): String {
        val resId = when (errorType) {
            AiErrorType.NO_INTERNET -> R.string.wishes_ai_err_no_internet
            AiErrorType.QUOTA_EXCEEDED -> R.string.wishes_ai_err_quota
            AiErrorType.SERVICE_NOT_CONFIGURED -> R.string.wishes_ai_err_not_configured
            AiErrorType.SAFETY_BLOCKED -> R.string.wishes_ai_err_safety
            AiErrorType.EMPTY_RESPONSE -> R.string.wishes_ai_err_empty
            AiErrorType.UNKNOWN -> R.string.wishes_ai_err_generic
        }
        return context.getString(resId)
    }
}
