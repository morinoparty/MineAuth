package party.morino.mineauth.core.repository

import arrow.core.Either
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.experimental.newSuspendedTransaction
import org.jetbrains.exposed.v1.jdbc.update
import party.morino.mineauth.core.database.LoginApprovals
import party.morino.mineauth.core.model.passkey.ApprovalState
import party.morino.mineauth.core.model.passkey.PendingApproval
import party.morino.mineauth.core.web.telemetry.withDatabaseSpan
import java.util.UUID

/**
 * ゲーム内で承認するログイン（/ma approve <code>）のリポジトリ
 */
object LoginApprovalRepository {

    /**
     * 承認待ちのログインを作る
     *
     * @param codeHash コードの SHA-256
     * @param browserHash コードを表示したブラウザのCookieの SHA-256
     * @param requestHash 認可リクエストの値の SHA-256
     * @param clientName 承認するプレイヤーに表示するクライアント名
     * @param expiresAt 有効期限（エポックミリ秒）
     * @param now 現在時刻（エポックミリ秒）
     */
    suspend fun create(
        codeHash: String,
        browserHash: String,
        requestHash: String,
        clientName: String,
        expiresAt: Long,
        now: Long,
    ): Either<PasskeyError, Unit> = catchingPasskeyError {
        withDatabaseSpan("login_approvals", "insert") {
            newSuspendedTransaction {
                LoginApprovals.insert {
                    it[LoginApprovals.codeHash] = codeHash
                    it[LoginApprovals.browserHash] = browserHash
                    it[LoginApprovals.requestHash] = requestHash
                    it[LoginApprovals.clientName] = clientName.take(255)
                    it[createdAt] = now
                    it[LoginApprovals.expiresAt] = expiresAt
                }
            }
        }
    }

    /**
     * 承認を待っているログインを取得する（承認はしない）
     *
     * @param codeHash 入力されたコードの SHA-256
     * @param now 現在時刻（エポックミリ秒）
     * @return 承認を待っているログイン。無効・承認済みの場合はnull
     */
    suspend fun findPending(codeHash: String, now: Long): Either<PasskeyError, PendingApproval?> = catchingPasskeyError {
        withDatabaseSpan("login_approvals", "select") {
            newSuspendedTransaction {
                LoginApprovals.selectAll().where {
                    (LoginApprovals.codeHash eq codeHash) and LoginApprovals.approvedUuid.isNull() and
                        LoginApprovals.consumedAt.isNull() and (LoginApprovals.expiresAt greater now)
                }.firstOrNull()?.let { PendingApproval(it[LoginApprovals.clientName], it[LoginApprovals.expiresAt]) }
            }
        }
    }

    /**
     * ゲーム内でログインを承認する
     *
     * @param codeHash 入力されたコードの SHA-256
     * @param playerUuid 承認したプレイヤー
     * @param playerName 承認したプレイヤーの名前
     * @param now 現在時刻（エポックミリ秒）
     * @return 承認したログインのクライアント名。コードが無効な場合はnull
     */
    suspend fun approve(codeHash: String, playerUuid: UUID, playerName: String, now: Long): Either<PasskeyError, String?> =
        catchingPasskeyError {
            withDatabaseSpan("login_approvals", "update") {
                newSuspendedTransaction {
                    // まだ誰も承認していない、期限内のものだけを承認する（後から別のプレイヤーで上書きさせない）
                    val updated = LoginApprovals.update({
                        (LoginApprovals.codeHash eq codeHash) and LoginApprovals.approvedUuid.isNull() and
                            LoginApprovals.consumedAt.isNull() and (LoginApprovals.expiresAt greater now)
                    }) {
                        it[approvedUuid] = playerUuid.toString()
                        it[approvedName] = playerName
                        it[approvedAt] = now
                    }
                    if (updated != 1) return@newSuspendedTransaction null
                    LoginApprovals.selectAll().where { LoginApprovals.codeHash eq codeHash }.single()[LoginApprovals.clientName]
                }
            }
        }

    /**
     * 承認されたログインを使う
     * コードを表示したブラウザと同じ認可リクエストからの場合だけ、条件付きの更新で1回だけ使える
     *
     * @param codeHash コードの SHA-256
     * @param browserHash 送信したブラウザのCookieの SHA-256
     * @param requestHash 認可リクエストの値の SHA-256
     * @param now 現在時刻（エポックミリ秒）
     * @return 承認の状態
     */
    suspend fun consume(codeHash: String, browserHash: String, requestHash: String, now: Long): Either<PasskeyError, ApprovalState> =
        catchingPasskeyError {
            withDatabaseSpan("login_approvals", "update") {
                newSuspendedTransaction {
                    val bound = (LoginApprovals.codeHash eq codeHash) and (LoginApprovals.browserHash eq browserHash) and
                        (LoginApprovals.requestHash eq requestHash) and LoginApprovals.consumedAt.isNull() and
                        (LoginApprovals.expiresAt greater now)
                    val row = LoginApprovals.selectAll().where { bound }.firstOrNull()
                        ?: return@newSuspendedTransaction ApprovalState.Invalid
                    val approvedUuid = row[LoginApprovals.approvedUuid] ?: return@newSuspendedTransaction ApprovalState.Pending(row[LoginApprovals.expiresAt])
                    val updated = LoginApprovals.update({ bound and LoginApprovals.approvedUuid.isNotNull() }) { it[consumedAt] = now }
                    if (updated != 1) return@newSuspendedTransaction ApprovalState.Invalid
                    ApprovalState.Approved(UUID.fromString(approvedUuid), row[LoginApprovals.approvedName].orEmpty())
                }
            }
        }

    /**
     * 期限切れの行を削除する
     *
     * @param now 現在時刻（エポックミリ秒）
     * @return 削除した行数
     */
    suspend fun cleanupExpired(now: Long = System.currentTimeMillis()): Int =
        withDatabaseSpan("login_approvals", "delete") {
            newSuspendedTransaction { LoginApprovals.deleteWhere { expiresAt lessEq now } }
        }
}
