package party.morino.mineauth.core.file.utils

import party.morino.mineauth.core.model.SigningAlgorithm

/**
 * 設定済みの署名鍵の一覧
 *
 * アルゴリズムごとに鍵を1つだけ持ち、kidも鍵ごとに異なる必要がある。
 * どちらかが重複するとkidから鍵を一意に選べなくなるため、構築時に拒否する
 *
 * @property keys 署名鍵（既定のアルゴリズムの鍵を必ず含む）
 */
class SigningKeys(val keys: List<SigningKey>) {
    init {
        require(keys.map { it.algorithm }.distinct().size == keys.size) { "Each signing algorithm must have exactly one key" }
        require(keys.map { it.keyId }.distinct().size == keys.size) { "Each signing key must have a unique kid" }
        require(keys.any { it.algorithm == SigningAlgorithm.DEFAULT }) { "The ${SigningAlgorithm.DEFAULT} signing key is required" }
    }

    /**
     * 既定のアルゴリズム（RS256）の鍵
     * アクセストークンなどkidを持たないトークンの署名と検証に使う
     */
    val default: SigningKey
        get() = forAlgorithm(SigningAlgorithm.DEFAULT)

    /**
     * 設定済みのアルゴリズム（既定のアルゴリズムを先頭にする）
     * DiscoveryのID Token署名アルゴリズムの一覧に使う
     */
    val algorithms: List<SigningAlgorithm>
        get() = keys.map { it.algorithm }.sortedBy { it != SigningAlgorithm.DEFAULT }

    /**
     * 指定したアルゴリズムの鍵を返す
     *
     * @param algorithm 署名アルゴリズム
     * @return 対応する鍵
     * @throws IllegalArgumentException 設定されていないアルゴリズムの場合
     */
    fun forAlgorithm(algorithm: SigningAlgorithm): SigningKey =
        requireNotNull(keys.find { it.algorithm == algorithm }) { "No signing key for $algorithm" }

    /**
     * 指定したkidの鍵を返す
     *
     * @param keyId JOSEヘッダーのkid
     * @return 対応する鍵（該当なしはnull）
     */
    fun forKeyId(keyId: String): SigningKey? = keys.find { it.keyId == keyId }
}
