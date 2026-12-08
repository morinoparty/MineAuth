package party.morino.mineauth.core.repository

import arrow.core.Either
import com.fasterxml.uuid.Generators
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.experimental.newSuspendedTransaction
import org.jetbrains.exposed.v1.jdbc.update
import party.morino.mineauth.core.database.BrowserSessionAccounts
import party.morino.mineauth.core.database.BrowserSessions
import party.morino.mineauth.core.model.session.BrowserSession
import party.morino.mineauth.core.model.session.RememberedAccount
import party.morino.mineauth.core.web.session.SessionSecrets
import party.morino.mineauth.core.web.telemetry.withDatabaseSpan
import java.sql.SQLException
import java.util.UUID

/**
 * ブラウザのログイン状態と、ブラウザに記憶したアカウントのリポジトリ
 *
 * 記憶したアカウントは、次の全てを満たす場合だけ有効として扱う
 * - ブラウザのログイン状態が期限内である
 * - アカウントが失効していない
 *
 * passkeyの削除やリセットなど、認証情報を変える操作は revokeAllForPlayerInTransaction で同じトランザクションのうちに失効させること
 *
 * SQLiteでは外部キーの連鎖削除が有効にならないため、アカウントの行は常に明示的に削除する
 */
object BrowserSessionRepository {
    // UUIDv7生成器（時間ソート可能なUUID）
    private val uuidGenerator = Generators.timeBasedEpochGenerator()

    // 失効したアカウントの行を残しておく期間（調査用）。過ぎたらクリーンアップで削除する
    private const val REVOKED_ACCOUNT_RETENTION_MS = 24L * 60 * 60 * 1000

    /**
     * Cookieのハンドルからブラウザのログイン状態を取得する
     *
     * @param handleHash Cookieのハンドルの SHA-256
     * @param now 現在時刻（エポックミリ秒）
     * @return 期限内のログイン状態。無い場合はnull
     */
    suspend fun findSession(handleHash: String, now: Long): Either<BrowserSessionError, BrowserSession?> =
        catchingDatabaseError {
            withDatabaseSpan("browser_sessions", "select") {
                newSuspendedTransaction {
                    BrowserSessions.selectAll()
                        .where { (BrowserSessions.handleHash eq handleHash) and (BrowserSessions.expiresAt greater now) }
                        .firstOrNull()
                        ?.toBrowserSession()
                }
            }
        }

    /**
     * ブラウザに記憶した有効なアカウントを、最近使った順に取得する
     *
     * @param sessionId ブラウザのログイン状態のID
     * @return 有効なアカウント
     */
    suspend fun listAccounts(sessionId: String): Either<BrowserSessionError, List<RememberedAccount>> =
        catchingDatabaseError {
            withDatabaseSpan("browser_session_accounts", "select") {
                newSuspendedTransaction {
                    activeAccounts { BrowserSessionAccounts.browserSessionId eq sessionId }
                        .orderBy(BrowserSessionAccounts.lastUsedAt, SortOrder.DESC)
                        .map { it.toRememberedAccount() }
                }
            }
        }

    /**
     * ブラウザに記憶した有効なアカウントを、スロットIDで取得する
     * 他のブラウザのスロットIDは、このブラウザのログイン状態に属さないので見つからない
     *
     * @param sessionId ブラウザのログイン状態のID
     * @param slotId フォームで送られたスロットID
     * @return 有効なアカウント。無い場合はnull
     */
    suspend fun findAccount(sessionId: String, slotId: String): Either<BrowserSessionError, RememberedAccount?> =
        catchingDatabaseError {
            withDatabaseSpan("browser_session_accounts", "select") {
                newSuspendedTransaction {
                    activeAccounts {
                        (BrowserSessionAccounts.browserSessionId eq sessionId) and (BrowserSessionAccounts.id eq slotId)
                    }.firstOrNull()?.toRememberedAccount()
                }
            }
        }

    /**
     * 認証に成功したアカウントをブラウザに記憶する
     *
     * 既存のログイン状態に追加する場合も、Cookieのハンドルは必ず新しくする。
     * 第三者が仕込んだハンドルに本人のアカウントが追加されても、そのハンドルは使えなくなる（セッション固定攻撃の対策）。
     * ハンドルの交換は元のハンドルを条件にした更新で行い、別のタブが先に交換していた場合は新しいログイン状態を作る
     *
     * @param existing 追加先のログイン状態とそのハンドルの SHA-256。無い場合はnull
     * @param newHandleHash 新しいハンドルの SHA-256
     * @param expiresAt 新しい有効期限
     * @param account 記憶するアカウント（スロットIDは無視し、既存の行があればそのスロットIDを使い続ける）
     * @param maxAccounts 1つのブラウザに記憶するアカウントの上限
     * @param now 現在時刻（エポックミリ秒）
     * @return 記憶したログイン状態
     */
    suspend fun remember(
        existing: Pair<BrowserSession, String>?,
        newHandleHash: String,
        expiresAt: Long,
        account: RememberedAccount,
        maxAccounts: Int,
        now: Long,
    ): Either<BrowserSessionError, BrowserSession> = catchingDatabaseError {
        withDatabaseSpan("browser_sessions", "upsert") {
            newSuspendedTransaction {
                // 元のハンドルが変わっていない場合だけ交換する（並行したログインで交換が二重にならないようにする）
                val rotated = existing?.let { (session, oldHandleHash) ->
                    val updated = BrowserSessions.update({
                        (BrowserSessions.id eq session.id) and (BrowserSessions.handleHash eq oldHandleHash)
                    }) {
                        it[handleHash] = newHandleHash
                        it[BrowserSessions.expiresAt] = expiresAt
                        it[lastSeenAt] = now
                    }
                    if (updated == 1) session.copy(expiresAt = expiresAt) else null
                }
                val session = rotated ?: createSession(newHandleHash, expiresAt, now)
                upsertAccount(session.id, account, now)
                evictLeastRecentlyUsed(session.id, maxAccounts)
                session
            }
        }
    }

    /**
     * アカウントが選択されたことを記録する（上限を超えたときに外すアカウントの判定に使う）
     *
     * @param slotId スロットID
     * @param now 現在時刻（エポックミリ秒）
     */
    suspend fun touch(slotId: String, now: Long): Either<BrowserSessionError, Unit> = catchingDatabaseError {
        withDatabaseSpan("browser_session_accounts", "update") {
            newSuspendedTransaction {
                BrowserSessionAccounts.update({ BrowserSessionAccounts.id eq slotId }) { it[lastUsedAt] = now }
            }
        }
    }

    /**
     * ブラウザに記憶したアカウントを1つ失効させる
     * 有効なアカウントが残らない場合は、ブラウザのログイン状態ごと削除する
     *
     * @param sessionId ブラウザのログイン状態のID
     * @param slotId スロットID（nullの場合はplayerUuidで探す）
     * @param playerUuid プレイヤーのUUID（slotIdがnullの場合に使う）
     * @param now 現在時刻（エポックミリ秒）
     * @return ログイン状態を削除した場合はtrue
     */
    suspend fun revokeAccount(
        sessionId: String,
        slotId: String?,
        playerUuid: UUID?,
        now: Long,
    ): Either<BrowserSessionError, Boolean> = catchingDatabaseError {
        withDatabaseSpan("browser_session_accounts", "update") {
            newSuspendedTransaction {
                BrowserSessionAccounts.update({
                    val target = when {
                        slotId != null -> BrowserSessionAccounts.id eq slotId
                        playerUuid != null -> BrowserSessionAccounts.playerUuid eq playerUuid.toString()
                        // どちらも無い場合は何も失効させない
                        else -> BrowserSessionAccounts.id.isNull()
                    }
                    (BrowserSessionAccounts.browserSessionId eq sessionId) and target and
                        BrowserSessionAccounts.revokedAt.isNull()
                }) { it[revokedAt] = now }

                val remaining = BrowserSessionAccounts.selectAll().where {
                    (BrowserSessionAccounts.browserSessionId eq sessionId) and BrowserSessionAccounts.revokedAt.isNull()
                }.count()
                if (remaining == 0L) {
                    deleteSessions(listOf(sessionId))
                    true
                } else {
                    false
                }
            }
        }
    }

    /**
     * プレイヤーを記憶している全てのブラウザから、そのプレイヤーを失効させる
     *
     * 認証情報の変更と同じトランザクションで失効させるため、呼び出し側のトランザクション内で実行すること。
     * データベースを共有している全てのサーバーで、すぐに選択できなくなる
     *
     * @param playerUuid プレイヤーのUUID
     * @param now 現在時刻（エポックミリ秒）
     * @return 失効させたアカウント数
     */
    fun revokeAllForPlayerInTransaction(playerUuid: UUID, now: Long): Int =
        BrowserSessionAccounts.update({
            (BrowserSessionAccounts.playerUuid eq playerUuid.toString()) and BrowserSessionAccounts.revokedAt.isNull()
        }) { it[revokedAt] = now }

    /**
     * 期限切れのログイン状態と、失効してから保持期間を過ぎたアカウントを削除する
     *
     * @param now 現在時刻（エポックミリ秒）
     * @return 削除した行数
     * @throws SQLException データベース操作に失敗した場合（定期実行の側で記録する）
     */
    suspend fun cleanupExpired(now: Long = System.currentTimeMillis()): Int =
        withDatabaseSpan("browser_sessions", "delete") {
            newSuspendedTransaction {
                val expiredIds = BrowserSessions.selectAll()
                    .where { BrowserSessions.expiresAt lessEq now }
                    .map { it[BrowserSessions.id] }
                val revokedAccounts = BrowserSessionAccounts.deleteWhere {
                    revokedAt.isNotNull() and (revokedAt less now - REVOKED_ACCOUNT_RETENTION_MS)
                }
                revokedAccounts + deleteSessions(expiredIds)
            }
        }

    /**
     * 有効なアカウントの問い合わせを作る
     *
     * @param condition 追加の条件
     */
    private fun activeAccounts(condition: () -> org.jetbrains.exposed.v1.core.Op<Boolean>) =
        BrowserSessionAccounts
            .selectAll()
            .where { condition() and BrowserSessionAccounts.revokedAt.isNull() }

    /**
     * ブラウザのログイン状態を作る（呼び出し側のトランザクション内で実行する）
     */
    private fun createSession(handleHash: String, expiresAt: Long, now: Long): BrowserSession {
        val session = BrowserSession(
            id = uuidGenerator.generate().toString(),
            csrfSecret = SessionSecrets.newHexSecret(),
            expiresAt = expiresAt,
        )
        BrowserSessions.insert {
            it[id] = session.id
            it[BrowserSessions.handleHash] = handleHash
            it[csrfSecret] = session.csrfSecret
            it[createdAt] = now
            it[lastSeenAt] = now
            it[BrowserSessions.expiresAt] = expiresAt
        }
        return session
    }

    /**
     * アカウントを追加するか、既存の行を更新する（呼び出し側のトランザクション内で実行する）
     * 既存の行はスロットIDを変えずに認証時刻と名前を更新し、失効していれば有効に戻す
     */
    private fun upsertAccount(sessionId: String, account: RememberedAccount, now: Long) {
        val updated = BrowserSessionAccounts.update({
            (BrowserSessionAccounts.browserSessionId eq sessionId) and
                (BrowserSessionAccounts.playerUuid eq account.playerUuid.toString())
        }) {
            it[displayName] = account.displayName
            it[authTime] = account.authTime
            it[amr] = account.amr.joinToString(" ")
            it[lastUsedAt] = now
            it[revokedAt] = null
        }
        if (updated > 0) return
        BrowserSessionAccounts.insert {
            it[id] = SessionSecrets.newToken()
            it[browserSessionId] = sessionId
            it[playerUuid] = account.playerUuid.toString()
            it[displayName] = account.displayName
            it[authTime] = account.authTime
            it[amr] = account.amr.joinToString(" ")
            it[createdAt] = now
            it[lastUsedAt] = now
        }
    }

    /**
     * 上限を超えた分のアカウントを、最も長く使われていないものから削除する
     * 新しいログインを失敗させないよう、上限は古いアカウントを外して守る
     */
    private fun evictLeastRecentlyUsed(sessionId: String, maxAccounts: Int) {
        val overflow = BrowserSessionAccounts.selectAll()
            .where { BrowserSessionAccounts.browserSessionId eq sessionId }
            .orderBy(BrowserSessionAccounts.lastUsedAt, SortOrder.DESC)
            .map { it[BrowserSessionAccounts.id] to it[BrowserSessionAccounts.revokedAt] }
            // 失効済みの行は数えずに削除する
            .let { rows -> rows.filter { it.second == null }.drop(maxAccounts) + rows.filter { it.second != null } }
            .map { it.first }
        if (overflow.isNotEmpty()) {
            BrowserSessionAccounts.deleteWhere { id inList overflow }
        }
    }

    /**
     * ログイン状態と、そこに属するアカウントを削除する（呼び出し側のトランザクション内で実行する）
     *
     * @return 削除した行数
     */
    private fun deleteSessions(sessionIds: List<String>): Int {
        if (sessionIds.isEmpty()) return 0
        val accounts = BrowserSessionAccounts.deleteWhere { browserSessionId inList sessionIds }
        return accounts + BrowserSessions.deleteWhere { id inList sessionIds }
    }

    private fun ResultRow.toBrowserSession() = BrowserSession(
        id = this[BrowserSessions.id],
        csrfSecret = this[BrowserSessions.csrfSecret],
        expiresAt = this[BrowserSessions.expiresAt],
    )

    private fun ResultRow.toRememberedAccount() = RememberedAccount(
        slotId = this[BrowserSessionAccounts.id],
        playerUuid = UUID.fromString(this[BrowserSessionAccounts.playerUuid]),
        displayName = this[BrowserSessionAccounts.displayName],
        authTime = this[BrowserSessionAccounts.authTime],
        amr = this[BrowserSessionAccounts.amr].split(" ").filter { it.isNotBlank() },
    )

    /**
     * データベース操作の失敗だけをエラーへ変換する
     * それ以外の例外（コルーチンのキャンセルを含む）はそのまま送出する
     */
    private inline fun <T> catchingDatabaseError(block: () -> T): Either<BrowserSessionError, T> =
        Either.catchOrThrow<SQLException, T>(block)
            .mapLeft { BrowserSessionError.DatabaseError(it.message ?: "Unknown error") }
}
