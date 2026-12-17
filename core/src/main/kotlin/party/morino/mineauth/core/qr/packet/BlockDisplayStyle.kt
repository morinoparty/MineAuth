package party.morino.mineauth.core.qr.packet

import com.github.retrooper.packetevents.protocol.entity.data.EntityData
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes
import com.github.retrooper.packetevents.protocol.entity.type.EntityType
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes
import com.github.retrooper.packetevents.protocol.world.states.WrappedBlockState
import com.github.retrooper.packetevents.protocol.world.states.type.StateTypes
import com.github.retrooper.packetevents.util.Vector3f

/**
 * 薄く伸ばしたコンクリートの Block Display で長方形を描く
 *
 * ブロックのモデルは原点から (1, 1, 1) までの立方体なので、scale がそのまま大きさになる
 */
object BlockDisplayStyle : HudDisplayStyle {
    // 板の厚さ（ブロック）。カメラから見えるのは手前の面だけなので、薄くして側面を見せない
    private const val THICKNESS = 0.001f

    // ブロックの状態の番号はサーバーのバージョンで決まるので、最初に使うときに求める
    private val BLACK by lazy { WrappedBlockState.getDefaultState(StateTypes.BLACK_CONCRETE).globalId }
    private val WHITE by lazy { WrappedBlockState.getDefaultState(StateTypes.WHITE_CONCRETE).globalId }

    override val entityType: EntityType = EntityTypes.BLOCK_DISPLAY

    override fun metadata(rect: HudRect, dark: Boolean): List<EntityData<*>> {
        // 手前の面が rect.z に来るよう、厚さの分だけ奥に置く
        val translation = Vector3f(rect.left, rect.bottom, rect.z - THICKNESS)
        return DisplayMetadata.common(translation, Vector3f(rect.width, rect.height, THICKNESS)) + listOf(
            EntityData(DisplayMetadata.BLOCK_STATE, EntityDataTypes.BLOCK_STATE, if (dark) BLACK else WHITE),
        )
    }
}
