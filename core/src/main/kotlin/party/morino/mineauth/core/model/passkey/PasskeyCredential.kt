package party.morino.mineauth.core.model.passkey

import java.util.UUID

/**
 * 登録されたpasskey
 *
 * @property credentialIdHash クレデンシャルIDの SHA-256（16進数）
 * @property credentialId クレデンシャルID（base64url）
 * @property playerUuid 持ち主のプレイヤー
 * @property rpId 登録時のRP ID
 * @property attestedCredentialData 公開鍵などを含む attested credential data
 * @property signCount 署名カウンター
 * @property uvInitialized 登録時に本人確認（UV）を行ったか
 * @property backupEligible 同期されうるpasskeyか
 * @property backupState 同期済みか
 * @property nickname 利用者が区別するための名前
 * @property createdAt 作成日時（エポックミリ秒）
 * @property lastUsedAt 最終使用日時（エポックミリ秒）
 */
class PasskeyCredential(
    val credentialIdHash: String,
    val credentialId: String,
    val playerUuid: UUID,
    val rpId: String,
    val attestedCredentialData: ByteArray,
    val signCount: Long,
    val uvInitialized: Boolean,
    val backupEligible: Boolean,
    val backupState: Boolean,
    val nickname: String,
    val createdAt: Long,
    val lastUsedAt: Long?,
)
