package party.morino.mineauth.core.qr

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.zxing.EncodeHintType
import com.google.zxing.WriterException
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder

/**
 * 文字列を QR コードのモジュールに変換する
 */
object QrEncoder {
    // 誤り訂正レベル L（約 7%）。画面に表示するだけで汚れや欠けは起きないので、モジュールを大きく見せることを優先する
    private val ERROR_CORRECTION = ErrorCorrectionLevel.L

    // ZXing の既定は ISO-8859-1 なので、日本語なども読めるよう UTF-8 を明示する
    private val HINTS = mapOf(EncodeHintType.CHARACTER_SET to Charsets.UTF_8.name())

    /**
     * 文字列を QR コードにする
     *
     * @param content QR コードにする文字列
     * @return モジュールの並び。空、または長すぎる場合はエラー
     */
    fun encode(content: String): Either<QrEncodeError, QrMatrix> {
        if (content.isEmpty()) return QrEncodeError.Empty.left()
        val code = try {
            Encoder.encode(content, ERROR_CORRECTION, HINTS)
        } catch (_: WriterException) {
            // ZXing は収まるバージョンが無いときに WriterException を投げる
            return QrEncodeError.TooLong.left()
        }
        val matrix = code.matrix
        // ZXing の ByteMatrix は 1 が黒、0 が白
        val dark = BooleanArray(matrix.width * matrix.height) { i -> matrix.get(i % matrix.width, i / matrix.width).toInt() == 1 }
        return QrMatrix(matrix.width, dark).right()
    }
}
