package party.morino.mineauth.addons.griefprevention.config

import kotlinx.serialization.Serializable

/**
 * GriefPreventionアドオンの設定
 * plugins/MineAuth-addon-griefprevention/config.json に保存される
 */
@Serializable
data class GriefPreventionConfig(
    // 一度に購入できるクレームブロックの上限
    val maxPurchaseBlocks: Int = 100_000,
    // クレームブロック1個あたりの購入単価。
    // GriefPrevention 本体の設定（GriefPrevention.Economy.ClaimBlocksPurchaseCost）は参照しない。
    // 0 以下の場合はクレームブロック購入を無効として扱う。
    val claimBlockCost: Double = 0.0,
    // 周辺クレーム検索（GET /claims/nearby）で指定できる半径の上限（ブロック）。
    // 半径が大きいほど走査するチャンク数が二乗で増えるため、上限を設けて負荷を抑える。
    val maxNearbyRadius: Int = 256,
) {
    init {
        require(maxPurchaseBlocks > 0) { "maxPurchaseBlocks must be greater than 0" }
        require(claimBlockCost >= 0) { "claimBlockCost must be greater than or equal to 0" }
        require(maxNearbyRadius > 0) { "maxNearbyRadius must be greater than 0" }
    }
}
