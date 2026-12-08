package party.morino.mineauth.core.file.data

import kotlinx.serialization.Serializable

/**
 * 認可画面でログイン済みのアカウントを記憶する機能（アカウント選択）の設定
 *
 * 記憶したアカウントはデータベースに保存するので、同じデータベースを共有するサーバー間で共有される。
 * prompt=none や end_session の挙動も変わるため、既定では無効にしている。
 * 同じデータベースを使う全てのサーバーを更新してから有効にすること
 * （古いバージョンのサーバーは、passkeyを削除しても記憶したアカウントを失効させないため）
 */
@Serializable
data class SessionConfig(
    // trueの場合のみ、ログインを記憶してアカウント選択を表示する
    val enabled: Boolean = false,

    // ログインを記憶する期間（日）。パスワードでログインし直すと、その時点から延長する
    val absoluteLifetimeDays: Int = 30,

    // 1つのブラウザに記憶するアカウントの上限。超えた場合は最も長く使われていないアカウントを外す
    val maxAccountsPerBrowser: Int = 5,

    // 「このブラウザでログインしたままにする」のチェックボックスの初期状態
    // 送信にチェックボックスの値が無い場合（古いテンプレート）は、この値に関係なく記憶しない
    val rememberByDefault: Boolean = true,

    // Cookie名を変えたい場合に指定する（同じホストで別のMineAuthを動かす場合など）
    // nullの場合は、httpsでは __Host-mineauth_session、httpでは mineauth_session を使う
    val cookieName: String? = null,

    // アカウント選択に表示する頭の画像（"external": server.pictureFormat のURL、"none": 頭文字のみ）
    val avatarMode: String = AVATAR_MODE_EXTERNAL,
) {
    companion object {
        // server.pictureFormat の画像を表示する
        const val AVATAR_MODE_EXTERNAL = "external"

        // 外部の画像を読み込まず、頭文字だけを表示する
        const val AVATAR_MODE_NONE = "none"

        // 設定として受け付ける範囲
        val LIFETIME_DAYS_RANGE = 1..365
        val MAX_ACCOUNTS_RANGE = 1..10
        private val COOKIE_NAME_PATTERN = Regex("^[A-Za-z0-9_-]{1,32}$")
    }

    /**
     * 設定値を検証する
     *
     * @return 問題の説明。問題が無ければ空
     */
    fun validate(): List<String> = buildList {
        if (absoluteLifetimeDays !in LIFETIME_DAYS_RANGE) {
            add("session.absoluteLifetimeDays must be between ${LIFETIME_DAYS_RANGE.first} and ${LIFETIME_DAYS_RANGE.last}")
        }
        if (maxAccountsPerBrowser !in MAX_ACCOUNTS_RANGE) {
            add("session.maxAccountsPerBrowser must be between ${MAX_ACCOUNTS_RANGE.first} and ${MAX_ACCOUNTS_RANGE.last}")
        }
        // __Host- や __Secure- の接頭辞はサーバー側で付けるので、利用者には指定させない
        if (cookieName != null && (!COOKIE_NAME_PATTERN.matches(cookieName) || cookieName.startsWith("__"))) {
            add("session.cookieName must match [A-Za-z0-9_-]{1,32} and must not start with __")
        }
        if (avatarMode != AVATAR_MODE_EXTERNAL && avatarMode != AVATAR_MODE_NONE) {
            add("session.avatarMode must be \"$AVATAR_MODE_EXTERNAL\" or \"$AVATAR_MODE_NONE\"")
        }
    }
}
