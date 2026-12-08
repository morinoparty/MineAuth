package party.morino.mineauth.core.web.passkey

import java.security.SecureRandom

/**
 * ゲーム内のチャットで入力する短いコード
 *
 * 見間違えやすい文字（0/O, 1/I/L）を除いた31文字から8文字を選ぶ（約40ビット）。
 * 表示は4文字ずつハイフンで区切り、入力は大文字・小文字やハイフン・空白の有無を問わない
 */
object HumanCode {
    private const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    private const val LENGTH = 8
    private val secureRandom = SecureRandom()

    /**
     * 新しいコードを作る
     *
     * @return 区切りの無いコード
     */
    fun generate(): String = String(CharArray(LENGTH) { ALPHABET[secureRandom.nextInt(ALPHABET.length)] })

    /**
     * 入力されたコードを比較できる形にする
     *
     * @param input 入力された値
     * @return 正規化したコード。形式が違う場合はnull
     */
    fun normalize(input: String): String? {
        val compact = input.filterNot { it == '-' || it.isWhitespace() }.uppercase()
        return compact.takeIf { it.length == LENGTH && it.all(ALPHABET::contains) }
    }

    /**
     * 表示用に4文字ずつ区切る
     *
     * @param code 区切りの無いコード
     */
    fun display(code: String): String = code.chunked(LENGTH / 2).joinToString("-")
}
