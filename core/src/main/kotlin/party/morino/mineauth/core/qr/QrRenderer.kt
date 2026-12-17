package party.morino.mineauth.core.qr

import org.bukkit.entity.Player

/**
 * QR コードをプレイヤーの画面に描く方式（Strategy）
 *
 * 表示方式（地図・Text Display・Block Display）ごとに実装する
 */
interface QrRenderer {
    /**
     * QR コードを描く
     *
     * @param player 表示するプレイヤー
     * @param matrix QR コード（クワイエットゾーンは実装が付ける）
     * @return 表示を消すためのハンドル
     */
    fun show(player: Player, matrix: QrMatrix): QrRenderSession
}
