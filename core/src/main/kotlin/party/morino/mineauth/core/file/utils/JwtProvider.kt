package party.morino.mineauth.core.file.utils

import com.auth0.jwt.JWT
import com.auth0.jwt.JWTCreator
import com.auth0.jwt.algorithms.Algorithm
import com.auth0.jwt.interfaces.JWTVerifier
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import party.morino.mineauth.core.file.data.JWTConfigData
import party.morino.mineauth.core.model.SigningAlgorithm
import party.morino.mineauth.core.model.TokenKind
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey

/**
 * JWT署名・検証に使用するAlgorithmとVerifierを提供するユーティリティ
 *
 * Algorithmは初回アクセス時にKeyUtilsのキャッシュ済み鍵ペアから構築する
 * Verifierは種別ごとに分かれており、全種別を受け付ける汎用のVerifierは意図的に公開しない
 */
object JwtProvider : KoinComponent {

    /**
     * RSA256署名アルゴリズム（キャッシュ済み鍵ペアから構築）
     * アクセス・リフレッシュ・サービストークンはサーバー全体でこの鍵だけを使う
     */
    val algorithm: Algorithm by lazy {
        val keys = KeyUtils.getKeys()
        Algorithm.RSA256(
            keys.second as RSAPublicKey,
            keys.first as RSAPrivateKey
        )
    }

    /**
     * ES256署名アルゴリズム（キャッシュ済みのEC P-256鍵ペアから構築）
     * ES256を選んだクライアントのID Tokenにだけ使う
     */
    val es256Algorithm: Algorithm by lazy {
        val keys = KeyUtils.getEs256Keys()
        Algorithm.ECDSA256(
            keys.second as ECPublicKey,
            keys.first as ECPrivateKey
        )
    }

    /**
     * 設定済みの署名鍵（アルゴリズムごとの鍵とkid）を返す
     *
     * kidは /mineauth reload で変わり得るため、鍵のキャッシュとは分けて呼び出しのたびに設定から組み立てる
     *
     * @param config kidを読むJWT設定（省略時はKoinに登録済みの現在の設定）
     * @return 署名鍵の一覧
     */
    fun signingKeys(config: JWTConfigData = get()): SigningKeys = SigningKeys(
        listOf(
            SigningKey(SigningAlgorithm.RS256, config.keyId.toString(), algorithm),
            SigningKey(SigningAlgorithm.ES256, config.es256KeyId.toString(), es256Algorithm)
        )
    )

    /**
     * Bearerトークン認証用のVerifier（アクセストークン・サービストークン）
     *
     * 以前はissuerのURLからJWKSをHTTPで取得していたが、鍵はローカルにあるため直接検証する
     * ロードバランサ越しに自分自身へリクエストする必要がなくなり、起動直後や障害時も検証できる
     */
    val bearerVerifier: JWTVerifier
        get() = get<TokenVerifiers>().bearer

    /**
     * refresh_tokenグラント用のVerifier（リフレッシュトークン）
     */
    val refreshTokenVerifier: JWTVerifier
        get() = get<TokenVerifiers>().refreshToken

    /**
     * トークンイントロスペクション用のVerifier（アクセス・リフレッシュ・サービストークン）
     */
    val introspectionVerifier: JWTVerifier
        get() = get<TokenVerifiers>().introspection

    /**
     * トークン失効用のVerifier（アクセス・リフレッシュトークン、期限切れにも猶予あり）
     */
    val revocationVerifier: JWTVerifier
        get() = get<TokenVerifiers>().revocation

    /**
     * id_token_hint用のVerifier（ID Token、期限切れにも猶予あり）
     */
    val idTokenHintVerifier: JWTVerifier
        get() = get<TokenVerifiers>().idTokenHint

    /**
     * 種別を示すtypヘッダーとtoken_typeクレームを設定済みのJWTビルダーを返す
     * 発行側の種別指定をここに集約し、Verifier側の判定規則と食い違わないようにする
     *
     * @param kind 発行するトークンの種別
     * @return JWTビルダー
     * @throws IllegalArgumentException 発行できない種別（UNKNOWN）を指定した場合
     */
    fun newToken(kind: TokenKind): JWTCreator.Builder {
        val typ = requireNotNull(kind.typ) { "Token kind $kind cannot be issued" }
        val builder = JWT.create().withHeader(mapOf<String, Any>(TYP_HEADER to typ))
        return kind.tokenTypeClaim?.let { builder.withClaim(TokenKind.TOKEN_TYPE_CLAIM, it) } ?: builder
    }

    // JOSEヘッダーのtypパラメータ名
    private const val TYP_HEADER = "typ"
}
