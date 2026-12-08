package party.morino.mineauth.core.repository

import arrow.core.Either
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.experimental.newSuspendedTransaction
import org.jetbrains.exposed.v1.jdbc.update
import org.jetbrains.exposed.v1.core.Op
import party.morino.mineauth.core.database.PasskeyEnrollmentTokens
import party.morino.mineauth.core.model.passkey.EnrollmentTarget
import party.morino.mineauth.core.web.telemetry.withDatabaseSpan
import java.util.UUID

/**
 * passkeyの登録に使う、ゲーム内で発行した使い捨てのトークンのリポジトリ
 */
object PasskeyEnrollmentRepository {

    /**
     * トークンを発行する
     * 同じプレイヤーの未使用のトークンは使えなくする（最後に発行したものだけを有効にする）
     *
     * @param playerUuid プレイヤーのUUID
     * @param playerName プレイヤー名
     * @param tokenHash リンクに入れるトークンの SHA-256
     * @param codeHash 手入力用のコードの SHA-256
     * @param expiresAt 有効期限（エポックミリ秒）
     * @param now 現在時刻（エポックミリ秒）
     */
    suspend fun issue(
        playerUuid: UUID,
        playerName: String,
        tokenHash: String,
        codeHash: String,
        expiresAt: Long,
        now: Long,
    ): Either<PasskeyError, Unit> = catchingPasskeyError {
        withDatabaseSpan("passkey_enrollment_tokens", "insert") {
            newSuspendedTransaction {
                PasskeyEnrollmentTokens.update({
                    (PasskeyEnrollmentTokens.playerUuid eq playerUuid.toString()) and PasskeyEnrollmentTokens.consumedAt.isNull()
                }) { it[consumedAt] = now }
                PasskeyEnrollmentTokens.insert {
                    it[PasskeyEnrollmentTokens.tokenHash] = tokenHash
                    it[PasskeyEnrollmentTokens.codeHash] = codeHash
                    it[PasskeyEnrollmentTokens.playerUuid] = playerUuid.toString()
                    it[PasskeyEnrollmentTokens.playerName] = playerName
                    it[createdAt] = now
                    it[PasskeyEnrollmentTokens.expiresAt] = expiresAt
                }
            }
        }
    }

    /**
     * リンクのトークンを使う
     *
     * @param tokenHash トークンの SHA-256
     * @param now 現在時刻（エポックミリ秒）
     * @return 登録するプレイヤー。無効・期限切れ・使用済みの場合はnull
     */
    suspend fun consumeByToken(tokenHash: String, now: Long): Either<PasskeyError, EnrollmentTarget?> =
        consume(now) { PasskeyEnrollmentTokens.tokenHash eq tokenHash }

    /**
     * 手入力用のコードを使う
     * コードは短いので、発行したプレイヤーの名前も一致した場合だけ使える
     *
     * @param codeHash コードの SHA-256
     * @param playerName 入力されたプレイヤー名
     * @param now 現在時刻（エポックミリ秒）
     * @return 登録するプレイヤー。無効・期限切れ・使用済み・名前の不一致の場合はnull
     */
    suspend fun consumeByCode(codeHash: String, playerName: String, now: Long): Either<PasskeyError, EnrollmentTarget?> =
        consume(now, expectedName = playerName) { PasskeyEnrollmentTokens.codeHash eq codeHash }

    /**
     * 期限切れのトークンを削除する
     *
     * @param now 現在時刻（エポックミリ秒）
     * @return 削除した行数
     */
    suspend fun cleanupExpired(now: Long = System.currentTimeMillis()): Int =
        withDatabaseSpan("passkey_enrollment_tokens", "delete") {
            newSuspendedTransaction { PasskeyEnrollmentTokens.deleteWhere { expiresAt lessEq now } }
        }

    /**
     * トークンを条件付きの更新で使用済みにする
     * 1行だけ更新できた場合が、このリクエストで使えたということになる（同時に使われても1回だけ成功する）
     */
    private suspend fun consume(
        now: Long,
        expectedName: String? = null,
        match: () -> Op<Boolean>,
    ): Either<PasskeyError, EnrollmentTarget?> = catchingPasskeyError {
        withDatabaseSpan("passkey_enrollment_tokens", "update") {
            newSuspendedTransaction {
                val row = PasskeyEnrollmentTokens.selectAll().where { match() }.firstOrNull()
                    ?: return@newSuspendedTransaction null
                if (expectedName != null && !row[PasskeyEnrollmentTokens.playerName].equals(expectedName, ignoreCase = true)) {
                    return@newSuspendedTransaction null
                }
                val updated = PasskeyEnrollmentTokens.update({
                    (PasskeyEnrollmentTokens.tokenHash eq row[PasskeyEnrollmentTokens.tokenHash]) and
                        PasskeyEnrollmentTokens.consumedAt.isNull() and
                        (PasskeyEnrollmentTokens.expiresAt greater now)
                }) { it[consumedAt] = now }
                if (updated != 1) return@newSuspendedTransaction null
                EnrollmentTarget(
                    playerUuid = UUID.fromString(row[PasskeyEnrollmentTokens.playerUuid]),
                    playerName = row[PasskeyEnrollmentTokens.playerName],
                )
            }
        }
    }
}
