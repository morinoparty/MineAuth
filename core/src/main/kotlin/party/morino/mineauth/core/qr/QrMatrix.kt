package party.morino.mineauth.core.qr

/**
 * QR コードのモジュール（白黒のマス）の並び
 *
 * クワイエットゾーン（周りの余白）は含まない。余白は表示方式ごとに付ける
 *
 * @property size 1 辺のモジュール数
 * @property dark 行優先で並べた各モジュールが黒かどうか（長さは size * size）
 */
class QrMatrix(val size: Int, private val dark: BooleanArray) {
    init {
        require(dark.size == size * size) { "dark must have size * size elements" }
    }

    /**
     * モジュールが黒かどうか
     *
     * @param x 左からの位置（0 始まり）
     * @param y 上からの位置（0 始まり）
     */
    operator fun get(x: Int, y: Int): Boolean = dark[y * size + x]

    /**
     * 周りに白いクワイエットゾーンを付けた QR コードを返す
     *
     * @param modules 余白の幅（モジュール数）
     */
    fun withQuietZone(modules: Int): QrMatrix {
        val padded = size + modules * 2
        return QrMatrix(padded, BooleanArray(padded * padded) { i ->
            val x = i % padded - modules
            val y = i / padded - modules
            x in 0 until size && y in 0 until size && this[x, y]
        })
    }

    /**
     * 白と黒を反転した QR コードを返す（白いモジュールを長方形にまとめるために使う）
     */
    fun inverted(): QrMatrix = QrMatrix(size, BooleanArray(dark.size) { !dark[it] })
}
