package party.morino.mineauth.core.plugin.handler

import kotlinx.coroutines.withContext
import org.bukkit.Bukkit
import org.bukkit.OfflinePlayer
import org.bukkit.Statistic
import party.morino.mineauth.api.annotations.Caller
import party.morino.mineauth.api.annotations.Get
import party.morino.mineauth.api.annotations.Path
import party.morino.mineauth.api.annotations.Public
import party.morino.mineauth.api.auth.Principal
import party.morino.mineauth.api.http.HttpError
import party.morino.mineauth.api.http.HttpStatus
import party.morino.mineauth.core.plugin.handler.data.PlayerActivityResponse
import party.morino.mineauth.core.utils.PlayerUtils.isVanished
import party.morino.mineauth.core.utils.coroutines.minecraft
import kotlinx.coroutines.Dispatchers
import java.time.Instant
import java.util.UUID

/**
 * MineAuth本体が提供するプレイヤー活動情報のハンドラー
 * アドオンと同じ登録機構（MineAuthApi.register）で "mineauth" 名前空間に登録される
 *
 * 外部プラグインに依存しない情報（最終ログイン・プレイ時間など）はアドオンに切り出さず、
 * ここでまとめて提供する。
 */
class PlayerActivityHandler {

    /**
     * プレイヤーの最終ログイン・プレイ時間を取得する
     * GET /players/{player}
     *
     * サーバー内のプロフィールとして誰でも見られるよう認証は不要にしている。
     * vanish中のプレイヤーは在席が分からない値を返す。
     *
     * @param rawPlayer 対象プレイヤー（UUID/名前、ユーザートークン付きならmeも使える）
     * @param caller リクエスト元（未認証ならnull）
     * @return 活動情報。一度もサーバーに参加していないプレイヤーは404
     */
    @Get("/players/{player}")
    @Public("Shows when a player was last on the server, like a public profile")
    suspend fun getPlayerActivity(
        @Path("player") rawPlayer: String,
        @Caller caller: Principal?,
    ): PlayerActivityResponse {
        // CraftOfflinePlayerはオフラインプレイヤーのplayerdata/statsファイルを読むため、
        // Bukkitへのアクセスはメインスレッドでまとめて行い、整形はその外で行う
        val (player, snapshot) = withContext(Dispatchers.minecraft) {
            val player = resolvePlayer(rawPlayer, caller)
            // hasPlayedBefore()は初回参加中のプレイヤー（オンライン）に対してもfalseを返すため、
            // オンラインでもなく過去の参加記録もない場合だけ404にする
            if (!player.isOnline && !player.hasPlayedBefore()) {
                throw HttpError(HttpStatus.NOT_FOUND, "Player has never joined this server")
            }
            // vanish中のプレイヤーはオフラインとして扱い、在席を外部に漏らさない
            val vanished = player.player?.isVanished() == true
            player to ActivitySnapshot(
                online = player.player != null && !vanished,
                // getFirstPlayed()がファイル更新日時へのフォールバックかを見分けるため、実際の在席を別に持つ
                loaded = player.player != null,
                firstPlayed = player.firstPlayed,
                lastLogin = player.lastLogin,
                // getLastSeen()はオンライン中は現在時刻を返すため、vanish中は在席が漏れない値に差し替える
                lastSeen = lastSeenForPublic(vanished, player.lastLogin, player.lastSeen),
                // PLAY_ONE_MINUTEは名前に反してtick単位で記録されている
                playtimeTicks = player.getStatistic(Statistic.PLAY_ONE_MINUTE),
            )
        }

        // getFirstPlayed()は実際より新しい値を返すことがあるため、進捗ファイルの日時と合わせて決める（ファイルI/Oはメインスレッド外で行う）
        val firstPlayed = withContext(Dispatchers.IO) {
            val levelDirectory = Bukkit.getServer().levelDirectory
            val uuid = player.uniqueId
            FirstPlayedResolver.resolve(
                bukkitFirstPlayed = snapshot.firstPlayed,
                // オフラインでfirstPlayedが無いとPaperはplayerdataファイルの更新日時を返すため、それと一致すれば使わない
                bukkitIsFallback = !snapshot.loaded &&
                    FirstPlayedResolver.readPlayerDataModified(levelDirectory, uuid) == snapshot.firstPlayed,
                earliestAdvancement = FirstPlayedResolver.readEarliestAdvancement(levelDirectory, uuid),
            )
        }

        return PlayerActivityResponse(
            uuid = player.uniqueId,
            name = player.name,
            online = snapshot.online,
            firstPlayed = firstPlayed.toIsoOrNull(),
            lastLogin = snapshot.lastLogin.toIsoOrNull(),
            lastPlayed = snapshot.lastSeen.toIsoOrNull(),
            playtimeSeconds = snapshot.playtimeTicks / TICKS_PER_SECOND,
        )
    }

    /**
     * パスの値から対象プレイヤーを決める
     * 名前はサーバーのキャッシュだけで引き、未認証のリクエストでMojangへの問い合わせを起こさせない
     */
    private fun resolvePlayer(rawPlayer: String, caller: Principal?): OfflinePlayer {
        if (rawPlayer == "me") {
            // meはユーザートークンでだけ意味を持つ
            val user = caller as? Principal.User
                ?: throw HttpError(HttpStatus.UNAUTHORIZED, "A user token is required to use 'me'")
            return Bukkit.getOfflinePlayer(user.uuid)
        }
        val uuid = runCatching { UUID.fromString(rawPlayer) }.getOrNull()
        if (uuid != null) return Bukkit.getOfflinePlayer(uuid)
        return Bukkit.getOfflinePlayerIfCached(rawPlayer)
            ?: throw HttpError(HttpStatus.NOT_FOUND, "Player has never joined this server")
    }

    /**
     * メインスレッドで取得したBukkitの生の値
     * withContextブロックを最小限に保つための一時的な入れ物
     */
    private data class ActivitySnapshot(
        val online: Boolean,
        // サーバーにPlayerとして読み込まれているか（vanish中も含む）
        val loaded: Boolean,
        val firstPlayed: Long,
        val lastLogin: Long,
        val lastSeen: Long,
        val playtimeTicks: Int,
    )

    companion object {
        // Minecraftのtick数（20 tick = 1秒）
        private const val TICKS_PER_SECOND = 20L

        /**
         * エポックミリ秒をISO-8601（UTC）文字列に変換する
         * Bukkitは「記録なし」を0で表すため、0以下はnullとして扱う
         */
        internal fun Long.toIsoOrNull(): String? =
            if (this <= 0L) null else Instant.ofEpochMilli(this).toString()

        /**
         * 公開してよい「最後にサーバーにいた日時」を選ぶ
         *
         * PaperのgetLastSeen()はオンライン中は常に現在時刻を返すため、そのまま返すとvanish中の在席が分かってしまう。
         * オンライン中は前回セッションの最終確認日時をAPIから取得できないため、
         * vanish中は現在時刻にならないgetLastLogin()（今回のログイン日時）で代用する。
         *
         * @param vanished vanish中かどうか
         * @param lastLogin OfflinePlayer.getLastLogin()の値
         * @param lastSeen OfflinePlayer.getLastSeen()の値
         * @return 外部に返すエポックミリ秒
         */
        internal fun lastSeenForPublic(vanished: Boolean, lastLogin: Long, lastSeen: Long): Long =
            if (vanished) lastLogin else lastSeen
    }
}
