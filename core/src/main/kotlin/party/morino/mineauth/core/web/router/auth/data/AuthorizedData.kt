package party.morino.mineauth.core.web.router.auth.data

import kotlinx.serialization.Serializable
import party.morino.mineauth.api.utils.UUIDSerializer
import java.util.*

/**
 * 認可コードに紐づくデータ
 * ユーザーが認可した際に生成され、トークン交換時に使用される
 */
@Serializable
data class AuthorizedData(
    val clientId: String,
    val redirectUri: String,
    val scope: String,
    val state: String,
    val codeChallenge: String,
    val codeChallengeMethod: String = "S256",
    val uniqueId: @Serializable(with = UUIDSerializer::class) UUID,
    // OIDC nonce: リプレイ攻撃防止用（Authentication Requestに含まれていた場合のみ）
    val nonce: String? = null,
    // 認証時刻（Unix timestamp ミリ秒）: ID Tokenのauth_timeクレームに使用
    // 記憶したアカウントで認可した場合は、パスワードを確認した時刻になる（認可コードの発行時刻ではない）
    val authTime: Long = System.currentTimeMillis(),
    // 認可コードの発行時刻（Unix timestamp ミリ秒）: 認可コードの有効期限の計算に使用
    val codeIssuedAt: Long = System.currentTimeMillis(),
    // 認証方法（RFC 8176）: ID Tokenのamrクレームに使用。認可コードから発行する場合のみ存在する
    val amr: List<String>? = null,
    // 認証した時点のプレイヤー名: ID Tokenのname等に使用
    // そのサーバーに参加したことのないプレイヤーでもBukkitから名前を引けないので、認証の時点の名前を持ち回る
    val playerName: String? = null,
    // グラントID: 認可コードの発行時に生成し、アクセストークンとリフレッシュトークンのgrant_idクレームに使用
    // 旧形式のリフレッシュトークンから復元したデータには存在しないためnullになる
    val grantId: String? = null
)
