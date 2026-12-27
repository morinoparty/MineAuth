package party.morino.mineauth.addons.vault.config

import kotlinx.serialization.Serializable

/**
 * Vaultアドオンの設定
 * plugins/MineAuth-addon-vault/config.json に保存される
 */
@Serializable
data class VaultConfig(
    // 送金額の上限
    val maxTransferAmount: Double = 1_000_000_000.0,
    // 送金を受け取ったプレイヤーに表示するメッセージ（MiniMessage形式）
    // <sender> は送金元の名前、<amount> は経済プラグインの書式に従った金額に置き換わる
    val receivedMessage: String = "<green><sender>さんから<amount>受け取りました！",
) {
    init {
        require(maxTransferAmount > 0) { "maxTransferAmount must be greater than 0" }
    }
}
