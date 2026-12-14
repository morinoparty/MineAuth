package party.morino.mineauth.core.model

/**
 * MineAuthがJWTの署名に使うJWSアルゴリズム（RFC 7518 Section 3.1）
 *
 * アルゴリズムごとに専用の署名鍵とkidを1つずつ持つ。
 * 列挙名はJOSEヘッダーのalgやDiscoveryに載せる値と同じにしている
 */
enum class SigningAlgorithm {
    // RSASSA-PKCS1-v1_5 + SHA-256。OIDC Core 15.1 で必須のため常に既定とする
    RS256,

    // ECDSA P-256 + SHA-256
    ES256;

    companion object {
        // クライアントやトークンに指定がない場合のアルゴリズム（既存のRPとの互換性のためRS256）
        val DEFAULT: SigningAlgorithm = RS256

        /**
         * alg文字列からアルゴリズムを取得する
         *
         * @param value algの値（例: "ES256"）
         * @return 対応するアルゴリズム（未対応の値はnull）
         */
        fun fromValue(value: String): SigningAlgorithm? = entries.find { it.name == value }
    }
}
