package party.morino.mineauth.core.web.router.auth.oauth

import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import party.morino.mineauth.core.file.data.JWTConfigData
import party.morino.mineauth.core.web.session.SessionSecrets

/**
 * 認可リクエストを、改ざんを検出できる1つの値にまとめる
 *
 * CSRFトークン、passkeyのチャレンジ、ゲーム内承認を、表示した認可リクエストに結び付けるために使う。
 * hiddenフィールドから prompt=login や max_age を消して送り直すと値が変わるので、再認証の要求を利用者の手元で外せない
 */
object AuthorizeRequestDigest : KoinComponent {
    /**
     * 用途ごとに区別した、認可リクエストの正規形を作る
     * 値に区切り文字が含まれても別の組み合わせと同じにならないよう、各値の前に長さを付ける
     *
     * @param purpose 用途（用途が違えば同じリクエストでも別の値になる）
     * @param request 検証済みの認可リクエスト
     */
    fun canonical(purpose: String, request: ValidatedAuthorizeRequest): String {
        val fields = listOf(
            get<JWTConfigData>().issuer,
            request.clientId,
            request.redirectUri,
            request.scope,
            request.state,
            request.nonce.orEmpty(),
            request.codeChallenge,
            request.prompts.sorted().joinToString(" "),
            request.maxAge?.toString().orEmpty(),
        )
        return fields.joinToString("", prefix = "$purpose|") { "${it.length}:$it" }
    }

    /**
     * 用途ごとに区別した、認可リクエストの SHA-256 を返す
     *
     * @param purpose 用途
     * @param request 検証済みの認可リクエスト
     */
    fun of(purpose: String, request: ValidatedAuthorizeRequest): String =
        SessionSecrets.sha256Hex(canonical(purpose, request))
}
