package party.morino.mineauth.core.database

import org.jetbrains.exposed.v1.core.Table

/**
 * 登録されたpasskey（WebAuthnのクレデンシャル）のテーブル
 */
object PasskeyCredentials : Table("passkey_credentials") {
    // クレデンシャルIDの SHA-256（16進数）。IDは最大1023バイトあり索引に向かないので、ハッシュを主キーにする
    val credentialIdHash = varchar("credential_id_hash", 64)

    // クレデンシャルID（base64url）
    val credentialId = varchar("credential_id", 1400)

    // 持ち主のプレイヤー
    val playerUuid = varchar("player_uuid", 36).index()

    // 登録時のRP ID。設定のRP IDと異なるpasskeyは使わない
    val rpId = varchar("rp_id", 253)

    // 公開鍵などを含む attested credential data（webauthn4jの形式）
    val attestedCredentialData = binary("attested_credential_data", 2048)

    // 署名カウンター（複製された認証器の検出に使う）
    val signCount = long("sign_count")

    // 本人確認（UV）を登録時に行ったか
    val uvInitialized = bool("uv_initialized")

    // 同期されうるpasskeyか（BEフラグ）と、同期済みか（BSフラグ）
    val backupEligible = bool("backup_eligible")
    val backupState = bool("backup_state")

    // 利用者が区別するための名前
    val nickname = varchar("nickname", 64)

    // 作成日時・最終使用日時（エポックミリ秒）
    val createdAt = long("created_at")
    val lastUsedAt = long("last_used_at").nullable()

    // 削除日時。nullの場合は有効
    val revokedAt = long("revoked_at").nullable()

    override val primaryKey = PrimaryKey(credentialIdHash)
}
