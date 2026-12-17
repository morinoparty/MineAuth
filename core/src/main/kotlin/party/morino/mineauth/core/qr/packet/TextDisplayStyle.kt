package party.morino.mineauth.core.qr.packet

import com.github.retrooper.packetevents.protocol.entity.data.EntityData
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes
import com.github.retrooper.packetevents.protocol.entity.type.EntityType
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes
import com.github.retrooper.packetevents.util.Vector3f
import net.kyori.adventure.text.Component

/**
 * 空白 1 文字の Text Display の背景色で長方形を描く
 *
 * 空白（幅 4 ピクセル）の背景は横 5、縦 10 ピクセルで、1 ピクセルは 0.025 ブロック。
 * 背景は原点から右に 3、左に 2 ピクセルはみ出し、下端が原点になる
 */
object TextDisplayStyle : HudDisplayStyle {
    // 空白 1 文字の背景の大きさ（ブロック）
    private const val BACKGROUND_WIDTH = 5 * 0.025f
    private const val BACKGROUND_HEIGHT = 10 * 0.025f

    // 背景の左端の、原点からの距離（ブロック、scale 1 のとき）
    private const val BACKGROUND_LEFT = -2 * 0.025f

    // 背景色（ARGB、不透明）
    private const val BLACK = 0xFF000000.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()

    // 文字の影・透過・既定の背景色をすべて使わない
    private const val NO_STYLE: Byte = 0

    private val SPACE = Component.text(" ")

    override val entityType: EntityType = EntityTypes.TEXT_DISPLAY

    override fun metadata(rect: HudRect, dark: Boolean): List<EntityData<*>> {
        val scaleX = rect.width / BACKGROUND_WIDTH
        val scaleY = rect.height / BACKGROUND_HEIGHT
        // 背景の左端が rect.left に来るよう、はみ出す分だけ原点をずらす
        val translation = Vector3f(rect.left - BACKGROUND_LEFT * scaleX, rect.bottom, rect.z)
        return DisplayMetadata.common(translation, Vector3f(scaleX, scaleY, 1f)) + listOf(
            EntityData(DisplayMetadata.TEXT, EntityDataTypes.ADV_COMPONENT, SPACE),
            EntityData(DisplayMetadata.BACKGROUND_COLOR, EntityDataTypes.INT, if (dark) BLACK else WHITE),
            EntityData(DisplayMetadata.TEXT_STYLE_FLAGS, EntityDataTypes.BYTE, NO_STYLE),
        )
    }
}
