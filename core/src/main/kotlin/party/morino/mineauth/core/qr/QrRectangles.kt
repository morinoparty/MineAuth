package party.morino.mineauth.core.qr

/**
 * 黒いモジュールを少数の長方形にまとめる
 *
 * Display エンティティは 1 つで 1 つの長方形しか描けないので、エンティティの数（＝パケットと描画の負荷）を減らすために使う
 */
object QrRectangles {
    /**
     * 貪欲法で長方形にまとめる
     *
     * 左上から順に、まだ覆っていない黒いモジュールを起点に右へ伸ばし、同じ幅のまま下へ伸ばせるだけ伸ばす。
     * 最小の個数は保証しないが、QR コードでは 1 モジュールずつより大幅に少なくなる
     *
     * @param matrix QR コード
     * @return 重なりの無い長方形。合わせると黒いモジュールちょうどになる
     */
    fun merge(matrix: QrMatrix): List<QrRect> {
        val size = matrix.size
        // すでにどれかの長方形に含めたモジュール
        val covered = BooleanArray(size * size)
        fun free(x: Int, y: Int) = matrix[x, y] && !covered[y * size + x]

        val rects = mutableListOf<QrRect>()
        for (y in 0 until size) {
            for (x in 0 until size) {
                if (!free(x, y)) continue
                // 右へ伸ばす
                var width = 1
                while (x + width < size && free(x + width, y)) width++
                // 同じ幅で下へ伸ばす
                var height = 1
                while (y + height < size && (x until x + width).all { free(it, y + height) }) height++
                for (dy in 0 until height) for (dx in 0 until width) covered[(y + dy) * size + x + dx] = true
                rects += QrRect(x, y, width, height)
            }
        }
        return rects
    }
}
