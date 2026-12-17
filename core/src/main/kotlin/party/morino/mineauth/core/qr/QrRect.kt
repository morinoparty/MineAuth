package party.morino.mineauth.core.qr

/**
 * 黒いモジュールをまとめた長方形（単位はモジュール）
 *
 * @property x 左端の列
 * @property y 上端の行
 * @property width 幅
 * @property height 高さ
 */
data class QrRect(val x: Int, val y: Int, val width: Int, val height: Int)
