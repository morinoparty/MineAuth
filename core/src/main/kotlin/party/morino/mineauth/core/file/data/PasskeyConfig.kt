package party.morino.mineauth.core.file.data

import kotlinx.serialization.Serializable

/**
 * passkey（WebAuthn）の設定
 *
 * RP ID とオリジンは server.baseUrl から作り、ここでは設定させない。
 * passkey はRP IDに結び付くので、登録後にRP IDが変わると全員が登録し直しになるためである
 */
@Serializable
data class PasskeyConfig(
    // 認証器に表示するサービス名
    val rpName: String = "MineAuth",

    // 1人のプレイヤーが登録できるpasskeyの上限
    val maxPasskeysPerPlayer: Int = 10,

    // passkeyを使えない端末向けに、ゲーム内の /ma approve <code> でログインを承認できるようにする
    // 第三者に表示されたコードを入力させるフィッシングに使われうるので、不要なら無効にする
    val inGameApproval: Boolean = true,
) {
    companion object {
        // 設定として受け付ける範囲
        val MAX_PASSKEYS_RANGE = 1..50
    }

    /**
     * 設定値を検証する
     *
     * @return 問題の説明。問題が無ければ空
     */
    fun validate(): List<String> = buildList {
        if (rpName.isBlank() || rpName.length > 64) add("passkey.rpName must be 1 to 64 characters")
        if (maxPasskeysPerPlayer !in MAX_PASSKEYS_RANGE) {
            add("passkey.maxPasskeysPerPlayer must be between ${MAX_PASSKEYS_RANGE.first} and ${MAX_PASSKEYS_RANGE.last}")
        }
    }
}
