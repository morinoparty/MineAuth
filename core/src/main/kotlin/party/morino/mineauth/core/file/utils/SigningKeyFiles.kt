package party.morino.mineauth.core.file.utils

import java.security.KeyPairGenerator

/**
 * 署名鍵ペアの種類と保存先のファイル名
 * KeyUtilsがRS256用とES256用の鍵を同じ手順で生成・読み込みするために使う
 *
 * @property keyAlgorithm JCAの鍵アルゴリズム名（KeyFactory / KeyPairGenerator に渡す）
 * @property privateKeyFile 秘密鍵のファイル名（generated/ 相対）
 * @property publicKeyFile 公開鍵のファイル名（generated/ 相対）
 * @property generator 新しい鍵ペアの生成器を作る関数
 */
internal class SigningKeyFiles(
    val keyAlgorithm: String,
    val privateKeyFile: String,
    val publicKeyFile: String,
    val generator: () -> KeyPairGenerator
)
