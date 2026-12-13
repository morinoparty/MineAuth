package party.morino.mineauth.core.file.utils

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.auth0.jwt.interfaces.DecodedJWT
import com.auth0.jwt.interfaces.JWTVerifier

/**
 * JOSEヘッダーのkidで署名鍵を選んでから検証するJWTVerifier
 *
 * 選んだ鍵のアルゴリズムでだけ検証し、java-jwtはヘッダーのalgがそのアルゴリズムと異なれば
 * AlgorithmMismatchExceptionで拒否する。そのためalgとkidの組み合わせが鍵と食い違うトークンは通らない
 * （ヘッダーのalgだけで検証方法を決めない。RFC 8725 Section 3.1）
 *
 * kidがない、または知らないkidのトークンは既定（RS256）の鍵で検証する。
 * アクセストークンなどはkidを持たず、jwt.keyIdを変更する前に発行したID Tokenも引き続き受け付けるためである
 *
 * @param signingKeys 検証に使う署名鍵
 * @param build 鍵ごとのVerifierを構築する関数（issuerや有効期限の検証を設定する）
 */
class KeySelectingVerifier(
    signingKeys: SigningKeys,
    build: (Algorithm) -> JWTVerifier
) : JWTVerifier {
    // kidごとのVerifier（鍵とアルゴリズムの組をここで固定する）
    private val verifiersByKeyId: Map<String, JWTVerifier> =
        signingKeys.keys.associate { it.keyId to build(it.jwtAlgorithm) }

    // kidで選べないトークンに使う既定の鍵のVerifier
    private val defaultVerifier: JWTVerifier = verifiersByKeyId.getValue(signingKeys.default.keyId)

    /**
     * 文字列のトークンを検証する
     *
     * @param token 検証するJWT
     * @return 検証済みのJWT
     * @throws com.auth0.jwt.exceptions.JWTVerificationException 検証に失敗した場合
     */
    override fun verify(token: String): DecodedJWT = verify(JWT.decode(token))

    /**
     * デコード済みのトークンを、kidで選んだ鍵で検証する
     *
     * @param jwt 検証するJWT
     * @return 検証済みのJWT
     * @throws com.auth0.jwt.exceptions.JWTVerificationException 検証に失敗した場合
     */
    override fun verify(jwt: DecodedJWT): DecodedJWT {
        // kidは未検証の値だが、鍵の選択にだけ使う。選んだ鍵で署名とalgを検証するので偽装しても通らない
        val delegate = jwt.keyId?.let(verifiersByKeyId::get) ?: defaultVerifier
        return delegate.verify(jwt)
    }
}
