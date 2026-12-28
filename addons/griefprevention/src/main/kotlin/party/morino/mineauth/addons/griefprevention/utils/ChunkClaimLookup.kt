package party.morino.mineauth.addons.griefprevention.utils

import me.ryanhamshire.GriefPrevention.Claim
import me.ryanhamshire.GriefPrevention.DataStore
import me.ryanhamshire.GriefPrevention.util.BoundingBox
import org.bukkit.World

/**
 * 直方体に触れるチャンクに登録されているトップレベルのクレームを集める
 *
 * GriefPrevention 18.0.0 の DataStore#getChunkClaims(World, BoundingBox) は 16.18.x に無いため、
 * 両方にある DataStore#getClaims(int, int) をチャンクごとに呼んで同じ結果を得る。
 * チャンク索引は同期されていないので、メインスレッドから呼び出すこと。
 *
 * @param world 検索するワールド
 * @param box 検索範囲（ブロック座標、両端を含む）
 * @return 範囲に触れるチャンクにあるクレーム（重複なし）
 */
fun DataStore.claimsInChunksTouching(world: World, box: BoundingBox): Set<Claim> =
    // ブロック座標は算術シフトでチャンク座標になる（負の座標でも外側へ丸められる）
    ((box.minX shr 4)..(box.maxX shr 4)).flatMap { chunkX ->
        ((box.minZ shr 4)..(box.maxZ shr 4)).flatMap { chunkZ -> getClaims(chunkX, chunkZ) }
    }
        // チャンク索引は全ワールド共通なので、別ワールドのクレームと削除済みのクレームを除く
        .filter { it.inDataStore && it.lesserBoundaryCorner.world == world }
        // チャンク境界をまたぐクレームは複数のチャンクから見つかるため、重複を除く
        .toSet()
