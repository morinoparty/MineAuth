package party.morino.mineauth.core.web.session

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * ブラウザのログイン状態で使う乱数・ハッシュ・HMACの純粋な関数
 */
object SessionSecrets {
    // 推測できない値の長さ（256bit）
    private const val RANDOM_BYTES = 32

    // base64urlで32バイトを表した長さ（パディングなし）
    const val TOKEN_LENGTH = 43

    private val secureRandom = SecureRandom()
    private val urlEncoder = Base64.getUrlEncoder().withoutPadding()

    // Cookieのハンドルとスロットとして受け付ける形式（base64url 43文字）
    private val TOKEN_PATTERN = Regex("^[A-Za-z0-9_-]{$TOKEN_LENGTH}$")

    /**
     * 256bitの乱数をbase64urlで返す（Cookieのハンドルやスロットに使う）
     */
    fun newToken(): String = urlEncoder.encodeToString(ByteArray(RANDOM_BYTES).also(secureRandom::nextBytes))

    /**
     * 256bitの乱数を16進数で返す（CSRFのHMAC鍵に使う）
     */
    fun newHexSecret(): String = ByteArray(RANDOM_BYTES).also(secureRandom::nextBytes).toHex()

    /**
     * newTokenで作った形式かどうかを判定する
     * 形式の違う値はデータベースに問い合わせずに捨てる
     *
     * @param value 判定する値
     */
    fun isWellFormedToken(value: String): Boolean = TOKEN_PATTERN.matches(value)

    /**
     * SHA-256を16進数で返す（Cookieのハンドルはこの値だけを保存する）
     *
     * @param value ハッシュ化する値
     */
    fun sha256Hex(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)).toHex()

    /**
     * HMAC-SHA256をbase64urlで返す
     *
     * @param hexKey 16進数の鍵
     * @param message 署名するメッセージ
     */
    fun hmac(hexKey: String, message: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(hexKey.fromHex(), "HmacSHA256"))
        return urlEncoder.encodeToString(mac.doFinal(message.toByteArray(Charsets.UTF_8)))
    }

    /**
     * 2つの文字列を一定時間で比較する（比較にかかる時間から値を推測させない）
     */
    fun constantTimeEquals(a: String, b: String): Boolean =
        MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun String.fromHex(): ByteArray = chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
