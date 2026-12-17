package party.morino.mineauth.core.qr

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

class QrEncoderTest {

    @Test
    @DisplayName("Encoded modules decode back to the content")
    fun `encoded modules decode back to the content`() {
        // 実際の登録リンクと同じくらいの長さ（トークンは 43 文字）
        val content = "https://auth.example.com/passkey/enroll#token=" + "a".repeat(43)
        val matrix = QrEncoder.encode(content).getOrNull()!!

        assertEquals(content, decode(matrix.withQuietZone(4)))
    }

    @Test
    @DisplayName("Rejects empty and too long content")
    fun `rejects empty and too long content`() {
        assertEquals(QrEncodeError.Empty, QrEncoder.encode("").leftOrNull())
        // バージョン 40・誤り訂正 L のバイトモードの上限（2953 バイト）を超える
        assertEquals(QrEncodeError.TooLong, QrEncoder.encode("x".repeat(3000)).leftOrNull())
    }

    // モジュールを 1 つ 4 ピクセルの白黒の画像にして ZXing で読み取る
    private fun decode(matrix: QrMatrix): String {
        val size = matrix.size * PIXELS
        val rgb = IntArray(size * size) { if (matrix[it % size / PIXELS, it / size / PIXELS]) 0x000000 else 0xFFFFFF }
        val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(size, size, rgb)))
        return QRCodeReader().decode(bitmap, mapOf(DecodeHintType.PURE_BARCODE to true)).text
    }

    private companion object {
        // 1 モジュールのピクセル数
        const val PIXELS = 4
    }
}
