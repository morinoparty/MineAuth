package party.morino.mineauth.core.repository

import arrow.core.Either
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.experimental.newSuspendedTransaction
import org.jetbrains.exposed.v1.jdbc.update
import party.morino.mineauth.core.database.PlayerCredentialStates
import party.morino.mineauth.core.web.telemetry.withDatabaseSpan
import java.sql.SQLException
import java.util.Date
import java.util.UUID

/**
 * プレイヤーの認証情報の状態のリポジトリ
 *
 * 認証情報を変えた時刻（tokens_valid_after）を記録し、それ以前に発行したアクセストークン・リフレッシュトークンを無効にする
 */
object PlayerCredentialStateRepository {

    /**
     * 認証情報を変えたことを記録する（呼び出し側のトランザクション内で実行する）
     *
     * 認証情報の変更と同じトランザクションで呼ぶこと。別のトランザクションにすると、
     * 変更だけがコミットされて古いトークンが有効なまま残る場合がある
     *
     * 時刻は進める方向にしか更新しない。複数サーバーの時計のずれで、後の変更が前の変更の時刻を巻き戻さないためである
     *
     * @param playerUuid プレイヤーのUUID
     * @param now 現在時刻（エポックミリ秒）
     */
    fun markCredentialsChangedInTransaction(playerUuid: UUID, now: Long) {
        // 複数サーバーで同時に作られても1件になるよう、確認せずinsertIgnoreする
        PlayerCredentialStates.insertIgnore {
            it[PlayerCredentialStates.playerUuid] = playerUuid.toString()
            it[tokensValidAfter] = now
        }
        PlayerCredentialStates.update({
            (PlayerCredentialStates.playerUuid eq playerUuid.toString()) and (PlayerCredentialStates.tokensValidAfter less now)
        }) { it[tokensValidAfter] = now }
    }

    /**
     * プレイヤーのトークンを有効とする基準の時刻を取得する
     *
     * 読み取りの失敗をどう扱うか（失効済みとみなすか、server_errorにするか）は呼び出し側が決める
     *
     * @param playerUuid プレイヤーのUUID
     * @return 基準の時刻（エポックミリ秒）。認証情報を変えたことがなければnull
     */
    suspend fun findTokensValidAfter(playerUuid: UUID): Either<PlayerCredentialStateError, Long?> =
        Either.catchOrThrow<SQLException, Long?> {
            withDatabaseSpan("player_credential_state", "select") {
                newSuspendedTransaction {
                    PlayerCredentialStates.selectAll()
                        .where { PlayerCredentialStates.playerUuid eq playerUuid.toString() }
                        .firstOrNull()
                        ?.get(PlayerCredentialStates.tokensValidAfter)
                }
            }
        }.mapLeft { PlayerCredentialStateError.DatabaseError(it.message ?: "Unknown error") }

    /**
     * トークンが認証情報の変更より前に発行されたかを判定する
     *
     * iatは秒単位に切り捨てられているため、変更と同じ秒のトークンは変更の前か後かを区別できない。
     * 変更の直前に発行されたトークンを見逃さないよう、同じ秒のものも変更より前として扱う（<= で比べる）。
     * その代わり、変更と同じ秒のうちに新しく発行されたトークンも無効になる
     *
     * ローテーションで発行し直したトークンのiatは新しくなるが、ローテーションのたびに提示されたトークンをこの判定にかけるので、
     * 変更の時点で持っていたトークンから変更の後に有効なトークンを得ることはできない。
     * 変更の前に発行された認可コードの交換は、トークンの発行前にTokenRouterが認可コードの発行時刻で拒否するので、グラントの発行時刻は持ち回らない
     * （変更のコミットと並行して判定を通ったローテーションが、次の秒に署名した場合だけは残るが、そのための仕組みは持たない）
     *
     * @param issuedAt トークンのiat。無い場合は発行時刻を示せないので変更より前として扱う
     * @param tokensValidAfter 基準の時刻（エポックミリ秒）
     * @return 変更より前（または同じ秒）に発行されていればtrue
     */
    fun isIssuedBeforeChange(issuedAt: Date?, tokensValidAfter: Long): Boolean =
        issuedAt == null || issuedAt.time / 1000 <= tokensValidAfter / 1000
}
