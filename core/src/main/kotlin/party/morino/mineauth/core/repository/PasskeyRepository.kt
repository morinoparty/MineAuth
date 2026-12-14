package party.morino.mineauth.core.repository

import arrow.core.Either
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.experimental.newSuspendedTransaction
import org.jetbrains.exposed.v1.jdbc.update
import party.morino.mineauth.core.database.PasskeyCredentials
import party.morino.mineauth.core.database.PasskeyUsers
import party.morino.mineauth.core.model.passkey.PasskeyCredential
import party.morino.mineauth.core.model.passkey.PasskeyUser
import party.morino.mineauth.core.web.session.SessionSecrets
import party.morino.mineauth.core.web.telemetry.withDatabaseSpan
import java.util.UUID

/**
 * passkeyを登録したプレイヤーと、登録されたpasskeyのリポジトリ
 *
 * passkeyを削除すると、そのプレイヤーをブラウザに記憶したアカウントと、それまでに発行したトークンも同じトランザクションで失効させる。
 * 失くした端末や漏れたpasskeyで作られたログイン状態を残さないためである
 */
object PasskeyRepository {

    /**
     * passkeyのユーザーを取得し、無ければ作る
     * ゲーム内のコマンドを実行するたびに呼び、プレイヤー名を最新にする
     *
     * @param playerUuid プレイヤーのUUID
     * @param name 現在のプレイヤー名
     * @param now 現在時刻（エポックミリ秒）
     * @return ユーザー
     */
    suspend fun ensureUser(playerUuid: UUID, name: String, now: Long): Either<PasskeyError, PasskeyUser> =
        catchingPasskeyError {
            withDatabaseSpan("passkey_users", "upsert") {
                newSuspendedTransaction {
                    // 複数サーバーで同時に作られても1件になるよう、確認せずinsertIgnoreする
                    PasskeyUsers.insertIgnore {
                        it[PasskeyUsers.playerUuid] = playerUuid.toString()
                        it[userHandle] = SessionSecrets.newToken()
                        it[lastKnownName] = name
                        it[createdAt] = now
                    }
                    PasskeyUsers.update({ PasskeyUsers.playerUuid eq playerUuid.toString() }) { it[lastKnownName] = name }
                    PasskeyUsers.selectAll().where { PasskeyUsers.playerUuid eq playerUuid.toString() }.single().toUser()
                }
            }
        }

    /**
     * WebAuthnのuser.idからユーザーを取得する
     *
     * @param userHandle WebAuthnのuser.id（base64url）
     * @return ユーザー。無い場合はnull
     */
    suspend fun findUserByHandle(userHandle: String): Either<PasskeyError, PasskeyUser?> = catchingPasskeyError {
        withDatabaseSpan("passkey_users", "select") {
            newSuspendedTransaction {
                PasskeyUsers.selectAll().where { PasskeyUsers.userHandle eq userHandle }.firstOrNull()?.toUser()
            }
        }
    }

    /**
     * プレイヤーの有効なpasskeyを、新しい順に取得する
     *
     * @param playerUuid プレイヤーのUUID
     * @return 有効なpasskey
     */
    suspend fun listCredentials(playerUuid: UUID): Either<PasskeyError, List<PasskeyCredential>> = catchingPasskeyError {
        withDatabaseSpan("passkey_credentials", "select") {
            newSuspendedTransaction {
                PasskeyCredentials.selectAll()
                    .where { (PasskeyCredentials.playerUuid eq playerUuid.toString()) and PasskeyCredentials.revokedAt.isNull() }
                    .orderBy(PasskeyCredentials.createdAt, SortOrder.DESC)
                    .map { it.toCredential() }
            }
        }
    }

    /**
     * クレデンシャルIDのハッシュから、有効なpasskeyを取得する
     *
     * @param credentialIdHash クレデンシャルIDの SHA-256
     * @return 有効なpasskey。無い・削除済みの場合はnull
     */
    suspend fun findCredential(credentialIdHash: String): Either<PasskeyError, PasskeyCredential?> = catchingPasskeyError {
        withDatabaseSpan("passkey_credentials", "select") {
            newSuspendedTransaction {
                PasskeyCredentials.selectAll()
                    .where { (PasskeyCredentials.credentialIdHash eq credentialIdHash) and PasskeyCredentials.revokedAt.isNull() }
                    .firstOrNull()
                    ?.toCredential()
            }
        }
    }

    /**
     * passkeyを追加する
     *
     * 同じクレデンシャルIDの行が既にあれば（削除済みを含む）追加しない。同じ認証器を別のプレイヤーに登録させないためである
     *
     * @param credential 追加するpasskey
     * @param maxPerPlayer 1人のプレイヤーが登録できる上限
     * @return 追加の結果
     */
    suspend fun addCredential(credential: PasskeyCredential, maxPerPlayer: Int): Either<PasskeyError, AddCredentialResult> =
        catchingPasskeyError {
            withDatabaseSpan("passkey_credentials", "insert") {
                newSuspendedTransaction {
                    val active = PasskeyCredentials.selectAll().where {
                        (PasskeyCredentials.playerUuid eq credential.playerUuid.toString()) and PasskeyCredentials.revokedAt.isNull()
                    }.count()
                    if (active >= maxPerPlayer) return@newSuspendedTransaction AddCredentialResult.LIMIT_REACHED
                    val inserted = PasskeyCredentials.insertIgnore {
                        it[credentialIdHash] = credential.credentialIdHash
                        it[credentialId] = credential.credentialId
                        it[playerUuid] = credential.playerUuid.toString()
                        it[rpId] = credential.rpId
                        it[attestedCredentialData] = credential.attestedCredentialData
                        it[signCount] = credential.signCount
                        it[uvInitialized] = credential.uvInitialized
                        it[backupEligible] = credential.backupEligible
                        it[backupState] = credential.backupState
                        it[nickname] = credential.nickname
                        it[createdAt] = credential.createdAt
                    }.insertedCount
                    if (inserted == 1) AddCredentialResult.ADDED else AddCredentialResult.ALREADY_REGISTERED
                }
            }
        }

    /**
     * passkeyが使われたことを記録する
     *
     * @param credentialIdHash クレデンシャルIDの SHA-256
     * @param signCount 認証器が返した署名カウンター
     * @param backupState 認証器が返した同期済みフラグ
     * @param now 現在時刻（エポックミリ秒）
     */
    suspend fun recordUse(credentialIdHash: String, signCount: Long, backupState: Boolean, now: Long): Either<PasskeyError, Unit> =
        catchingPasskeyError {
            withDatabaseSpan("passkey_credentials", "update") {
                newSuspendedTransaction {
                    PasskeyCredentials.update({ PasskeyCredentials.credentialIdHash eq credentialIdHash }) {
                        it[PasskeyCredentials.signCount] = signCount
                        it[PasskeyCredentials.backupState] = backupState
                        it[lastUsedAt] = now
                    }
                }
            }
        }

    /**
     * プレイヤーのpasskeyを削除する
     * 削除したpasskeyがあれば、そのプレイヤーをブラウザに記憶したアカウントも全て失効させ、
     * それまでに発行したアクセストークン・リフレッシュトークンも無効にする
     *
     * @param playerUuid プレイヤーのUUID
     * @param credentialIdHash 削除するpasskeyのクレデンシャルIDの SHA-256。nullの場合は全て削除する
     * @param now 現在時刻（エポックミリ秒）
     * @return 削除したpasskeyの数
     */
    suspend fun revokeCredentials(playerUuid: UUID, credentialIdHash: String?, now: Long): Either<PasskeyError, Int> =
        catchingPasskeyError {
            withDatabaseSpan("passkey_credentials", "update") {
                newSuspendedTransaction {
                    val revoked = PasskeyCredentials.update({
                        val owned = (PasskeyCredentials.playerUuid eq playerUuid.toString()) and PasskeyCredentials.revokedAt.isNull()
                        if (credentialIdHash == null) owned else owned and (PasskeyCredentials.credentialIdHash eq credentialIdHash)
                    }) { it[revokedAt] = now }
                    if (revoked > 0) {
                        BrowserSessionRepository.revokeAllForPlayerInTransaction(playerUuid, now)
                        // それまでに発行したアクセストークン・リフレッシュトークンも、同じトランザクションで無効にする
                        PlayerCredentialStateRepository.markCredentialsChangedInTransaction(playerUuid, now)
                    }
                    revoked
                }
            }
        }

    private fun ResultRow.toUser() = PasskeyUser(
        playerUuid = UUID.fromString(this[PasskeyUsers.playerUuid]),
        userHandle = this[PasskeyUsers.userHandle],
        name = this[PasskeyUsers.lastKnownName],
    )

    private fun ResultRow.toCredential() = PasskeyCredential(
        credentialIdHash = this[PasskeyCredentials.credentialIdHash],
        credentialId = this[PasskeyCredentials.credentialId],
        playerUuid = UUID.fromString(this[PasskeyCredentials.playerUuid]),
        rpId = this[PasskeyCredentials.rpId],
        attestedCredentialData = this[PasskeyCredentials.attestedCredentialData],
        signCount = this[PasskeyCredentials.signCount],
        uvInitialized = this[PasskeyCredentials.uvInitialized],
        backupEligible = this[PasskeyCredentials.backupEligible],
        backupState = this[PasskeyCredentials.backupState],
        nickname = this[PasskeyCredentials.nickname],
        createdAt = this[PasskeyCredentials.createdAt],
        lastUsedAt = this[PasskeyCredentials.lastUsedAt],
    )
}
