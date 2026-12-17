package party.morino.mineauth.core.qr.packet

/**
 * 画面の右側に固定する QR コードの配置
 *
 * Text Display をプレイヤーに乗せて billboard を CENTER にすると、エンティティはカメラの向きに回転し、
 * transformation の translation はカメラの向きの座標（x が右、y が上、z が手前）で効く。
 * そのため translation だけで画面上の位置が決まり、毎 tick の移動は要らない。
 *
 * ただし回転の中心はエンティティの原点（頭の上）で、視点より [ORIGIN_ABOVE_EYE] だけ高い。
 * この差はカメラの向きの座標では上下を向くと前後に傾くので、translation では打ち消しきれず、QR コードが画面上で動いて大きさも変わる。
 * 動きは「差 / 距離」に比例するので、遠くに大きく置いて小さくする（距離 2 で約 9%）。
 *
 * 長さの単位はブロック。値は fukurou の既定のウィンドウ（1280x720、FOV 70）で見やすい大きさにしている
 */
object HudLayout {
    // カメラから QR コードまでの距離。近いほど視点の高さとエンティティの原点の差で画面上の位置が大きく動く。
    // 壁の向こうにも描く（see-through）ので、遠くしても隠れない
    const val DISTANCE = 2.0f

    // クワイエットゾーンを含めた QR コードの 1 辺の長さ（距離 2 で画面の高さの約 4 割）
    const val SIZE = 1.05f

    // QR コードの中心の右方向の位置（距離 2 では画面の右端が約 2.49）。
    // 真下を向くと約 1.1 倍に大きく見えるので、そのときも右端からはみ出さない位置にする
    private const val CENTER_X = 1.7f

    // QR コードの中心の上方向の位置（0 で画面の中央の高さ）
    private const val CENTER_Y = 0.0f

    // 乗っているエンティティの原点（頭の上、地面から 1.8）と視点（地面から 1.62）の高さの差
    private const val ORIGIN_ABOVE_EYE = 0.18f

    /**
     * モジュール単位の長方形を、エンティティの原点からの位置（ブロック）に変換する
     *
     * @param x 左端の列（クワイエットゾーンを含めた QR コードでの位置）
     * @param y 上端の行
     * @param width 幅（モジュール数）
     * @param height 高さ（モジュール数）
     * @param modules クワイエットゾーンを含めた 1 辺のモジュール数
     * @return 長方形の左下の位置と大きさ
     */
    fun place(x: Int, y: Int, width: Int, height: Int, modules: Int): HudRect {
        val cell = SIZE / modules
        val left = CENTER_X - SIZE / 2 + x * cell
        // 行は上から数えるので、上端から下へ進める
        val top = CENTER_Y + SIZE / 2 - y * cell
        return HudRect(
            left = left,
            bottom = top - height * cell - ORIGIN_ABOVE_EYE,
            width = width * cell,
            height = height * cell,
            z = -DISTANCE,
        )
    }
}
