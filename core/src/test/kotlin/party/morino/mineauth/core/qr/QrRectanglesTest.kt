package party.morino.mineauth.core.qr

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

class QrRectanglesTest {

    @Test
    @DisplayName("Rectangles cover exactly the dark modules without overlap")
    fun `rectangles cover exactly the dark modules`() {
        val matrix = QrEncoder.encode("https://example.com/mineauth").getOrNull()!!.withQuietZone(4)

        val rects = QrRectangles.merge(matrix)

        // 各モジュールを覆う長方形の数を数える
        val count = IntArray(matrix.size * matrix.size)
        rects.forEach { r -> for (y in r.y until r.y + r.height) for (x in r.x until r.x + r.width) count[y * matrix.size + x]++ }
        for (y in 0 until matrix.size) {
            for (x in 0 until matrix.size) {
                assertEquals(if (matrix[x, y]) 1 else 0, count[y * matrix.size + x], "module ($x, $y)")
            }
        }
        // 1 モジュールずつ描くより十分に少ないこと（エンティティの数を減らすための結合なので）
        val darkModules = count.count { it == 1 }
        assertTrue(rects.size * 2 < darkModules, "${rects.size} rects for $darkModules modules")
    }
}
