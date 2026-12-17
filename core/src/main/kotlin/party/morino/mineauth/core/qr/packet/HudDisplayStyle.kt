package party.morino.mineauth.core.qr.packet

import com.github.retrooper.packetevents.protocol.entity.data.EntityData
import com.github.retrooper.packetevents.protocol.entity.type.EntityType

/**
 * Display エンティティで長方形を 1 つ描く方法
 */
interface HudDisplayStyle {
    /** 召喚するエンティティの種類 */
    val entityType: EntityType

    /**
     * 長方形を描くためのメタデータ
     *
     * @param rect 描く位置と大きさ
     * @param dark 黒いモジュールなら true、白なら false
     */
    fun metadata(rect: HudRect, dark: Boolean): List<EntityData<*>>
}
