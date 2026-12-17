package party.morino.mineauth.core.qr.packet

import com.github.retrooper.packetevents.protocol.entity.data.EntityData
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes
import com.github.retrooper.packetevents.util.Vector3f

/**
 * Text Display のメタデータの番号と、共通の値
 *
 * 番号は Minecraft 26.3 の net.minecraft.world.entity.Display とその子クラスの定義順から求めた
 * （Entity が 0〜7、Display が 8〜22、TextDisplay が 23 から）
 */
object DisplayMetadata {
    const val INTERPOLATION_START = 8
    const val TRANSFORMATION_INTERPOLATION_DURATION = 9
    const val TRANSLATION = 11
    const val SCALE = 12
    const val BILLBOARD = 15
    const val BRIGHTNESS = 16

    // TextDisplay
    const val TEXT = 23
    const val BACKGROUND_COLOR = 25
    const val TEXT_STYLE_FLAGS = 27

    // billboard の CENTER（常にカメラの方を向く）
    private const val BILLBOARD_CENTER: Byte = 3

    // ブロックの明るさと空の明るさを最大で固定する（夜や洞窟でも QR コードを暗くしない）
    private const val FULL_BRIGHT = (15 shl 4) or (15 shl 20)

    /**
     * Display に共通の、位置と見た目のメタデータ
     *
     * @param translation カメラの向きの座標での位置
     * @param scale 大きさ
     */
    fun common(translation: Vector3f, scale: Vector3f): List<EntityData<*>> = listOf(
        EntityData(TRANSLATION, EntityDataTypes.VECTOR3F, translation),
        EntityData(SCALE, EntityDataTypes.VECTOR3F, scale),
        EntityData(BILLBOARD, EntityDataTypes.BYTE, BILLBOARD_CENTER),
        EntityData(BRIGHTNESS, EntityDataTypes.INT, FULL_BRIGHT),
    )
}
