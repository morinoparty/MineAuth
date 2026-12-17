package party.morino.mineauth.core.qr

/**
 * QR コードを 128x128 の地図の色に描く
 *
 * 地図の色は「基本色の番号 * 4 + 明るさ」の 1 バイトで表す
 */
object QrMapRaster {
    /** 地図の 1 辺のピクセル数 */
    const val MAP_SIZE = 128

    // 最低限のクワイエットゾーン（モジュール数）。地図の紙の縁も白っぽいので、規格の 4 より狭くしても読める
    private const val QUIET_ZONE = 2

    // 黒（COLOR_BLACK = 29）を最も明るい段階（2）で描いた色。RGB は (25, 25, 25)
    const val BLACK: Byte = (29 * 4 + 2).toByte()

    // 白（SNOW = 8）を最も明るい段階（2）で描いた色。RGB は (255, 255, 255)
    const val WHITE: Byte = (8 * 4 + 2).toByte()

    /**
     * 地図の色の配列を作る
     *
     * モジュールの大きさは整数のピクセル数にそろえ（ぼやけると読み取りにくい）、余りは白い余白として中央に寄せる
     *
     * @param matrix QR コード
     * @return 行優先で 128 * 128 個の色
     * @throws IllegalArgumentException QR コードが大きすぎて 1 モジュール 1 ピクセルでも収まらない場合
     */
    fun render(matrix: QrMatrix): ByteArray {
        val modulePixels = MAP_SIZE / (matrix.size + QUIET_ZONE * 2)
        require(modulePixels >= 1) { "QR code with ${matrix.size} modules does not fit in a map" }
        // QR コード本体の左上のピクセル位置（上下左右の余白を同じにする）
        val offset = (MAP_SIZE - matrix.size * modulePixels) / 2
        return ByteArray(MAP_SIZE * MAP_SIZE) { i ->
            val x = (i % MAP_SIZE - offset).floorDiv(modulePixels)
            val y = (i / MAP_SIZE - offset).floorDiv(modulePixels)
            val inside = x in 0 until matrix.size && y in 0 until matrix.size
            if (inside && matrix[x, y]) BLACK else WHITE
        }
    }
}
