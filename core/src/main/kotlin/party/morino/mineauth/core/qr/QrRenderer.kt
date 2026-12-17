package party.morino.mineauth.core.qr

import org.bukkit.entity.Player

/**
 * QR コードをプレイヤーの画面に描く
 *
 * パケットで描く実装（packet パッケージ）を、PacketEvents に依存しない QrDisplayService から隔てる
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
