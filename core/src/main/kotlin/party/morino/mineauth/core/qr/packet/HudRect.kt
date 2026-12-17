package party.morino.mineauth.core.qr.packet

/**
 * カメラの向きの座標（x が右、y が上、z が手前）での長方形
 *
 * @property left 左端
 * @property bottom 下端
 * @property width 幅
 * @property height 高さ
 * @property z 奥行き（カメラの前は負）
 */
data class HudRect(val left: Float, val bottom: Float, val width: Float, val height: Float, val z: Float)
