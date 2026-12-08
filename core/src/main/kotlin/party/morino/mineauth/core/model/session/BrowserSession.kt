package party.morino.mineauth.core.model.session

/**
 * ブラウザのログイン状態
 *
 * @property id 内部ID（Cookieやフォームには出さない）
 * @property csrfSecret CSRFトークンのHMAC鍵（16進数）
 * @property expiresAt 有効期限（エポックミリ秒）
 */
data class BrowserSession(
    val id: String,
    val csrfSecret: String,
    val expiresAt: Long,
)
