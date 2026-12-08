package party.morino.mineauth.core.web.passkey

import party.morino.mineauth.core.web.ratelimit.LruMap
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.atomic.AtomicLong

/**
 * WebAuthnのチャレンジを、使い捨てで保持する
 *
 * 認可コードと同じく、サーバーごとのメモリに持つ。フォームは同じURLへ送るので、チャレンジを発行したサーバーへ戻ってくる。
 * 再起動や /mineauth reload で失われても、画面を開き直せば新しいチャレンジで続けられる
 *
 * 認可画面のGETごとに発行するので、件数に上限を設けて古いものから捨てる（画面の連打でメモリを使い切らせない）。
 * 捨てられたチャレンジでのログインは失敗するが、画面を開き直せば続けられる
 *
 * @param clock 現在時刻（ミリ秒）の取得関数（テストで時間を制御するために注入可能）
 * @param maxChallenges 保持するチャレンジの上限
 */
class WebAuthnChallengeStore(
    private val clock: () -> Long = System::currentTimeMillis,
    maxChallenges: Int = DEFAULT_MAX_CHALLENGES,
) {
    /**
     * 発行したチャレンジの束縛
     *
     * @property purpose 用途
     * @property binding 用途ごとの束縛（認可リクエストやプレイヤー）
     * @property expiresAt 有効期限（エポックミリ秒）
     */
    private data class Issued(val purpose: ChallengePurpose, val binding: String, val expiresAt: Long)

    // スレッドセーフではないので、このマップ自体をロックにして読み書きする
    private val challenges = LruMap<Issued>(maxChallenges)
    private val lastCleanup = AtomicLong(0)
    private val secureRandom = SecureRandom()
    private val encoder = Base64.getUrlEncoder().withoutPadding()

    /**
     * チャレンジを発行する
     *
     * @param purpose 用途
     * @param binding 用途ごとの束縛
     * @return チャレンジ（base64url）
     */
    fun issue(purpose: ChallengePurpose, binding: String): String {
        cleanup()
        val challenge = encoder.encodeToString(ByteArray(CHALLENGE_BYTES).also(secureRandom::nextBytes))
        synchronized(challenges) { challenges[challenge] = Issued(purpose, binding, clock() + LIFETIME_MS) }
        return challenge
    }

    /**
     * チャレンジを使う（1回だけ成功する）
     * 用途が一致しない場合も、取り除いて使えなくする
     *
     * @param challenge 送られたチャレンジ（base64url）
     * @param purpose 期待する用途
     * @return 発行時の束縛。無い・期限切れ・用途の不一致の場合はnull
     */
    fun consume(challenge: String, purpose: ChallengePurpose): String? {
        val issued = synchronized(challenges) { challenges.remove(challenge) } ?: return null
        return issued.binding.takeIf { issued.purpose == purpose && issued.expiresAt > clock() }
    }

    /**
     * 期限切れのチャレンジを削除する（リクエストごとの全件走査を避けるため間隔を空ける）
     */
    private fun cleanup() {
        val now = clock()
        val last = lastCleanup.get()
        if (now - last < CLEANUP_INTERVAL_MS || !lastCleanup.compareAndSet(last, now)) return
        synchronized(challenges) { challenges.entries.removeIf { it.value.expiresAt <= now } }
    }

    private companion object {
        // チャレンジの長さ（WebAuthnは16バイト以上を求める）
        const val CHALLENGE_BYTES = 32

        // 有効期間（画面を開いてからpasskeyを選ぶまでの時間）
        const val LIFETIME_MS = 10 * 60 * 1000L

        const val CLEANUP_INTERVAL_MS = 60_000L

        // 1件は100バイト程度なので、5万件でも数MBに収まる
        const val DEFAULT_MAX_CHALLENGES = 50_000
    }
}
