package party.morino.mineauth.core.file.utils

import com.auth0.jwt.algorithms.Algorithm
import party.morino.mineauth.core.model.SigningAlgorithm

/**
 * 署名鍵1つ分の情報
 *
 * kidとアルゴリズムを鍵と組にして持ち、kidから選んだ鍵のアルゴリズムで検証することで
 * JOSEヘッダーのalgだけを信じるアルゴリズム混同（RFC 8725 Section 3.1）を防ぐ
 *
 * @property algorithm この鍵で署名するJWSアルゴリズム
 * @property keyId JOSEヘッダーとJWK Setに載せるkid
 * @property jwtAlgorithm 鍵を持つjava-jwtのAlgorithm（署名と検証の両方に使う）
 */
data class SigningKey(
    val algorithm: SigningAlgorithm,
    val keyId: String,
    val jwtAlgorithm: Algorithm
)
