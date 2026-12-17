package party.morino.mineauth.api.qr

import org.bukkit.Server
import org.bukkit.entity.Player
import java.time.Duration

/**
 * プレイヤーの画面の端に QR コードを表示する API
 *
 * 表示はパケットだけで行うため、MineAuth と同じサーバーに PacketEvents が入っている場合にだけ使える。
 * インスタンスは Bukkit の ServicesManager から取得する:
 * ```kotlin
 * val qr = QrDisplayApi.get(server) ?: return // PacketEvents が無い
 * qr.show(player, "https://example.com/", QrDisplayMode.MAP, Duration.ofMinutes(5))
 * ```
 *
 * プレイヤーごとに表示できる QR コードは 1 つで、新しく表示すると前の表示は消える。
 * 表示はログアウト・ワールドの移動・リスポーンで自動的に消える。どのスレッドから呼んでもよい。
 */
interface QrDisplayApi {

    /**
     * QR コードを表示する
     *
     * @param player 表示するプレイヤー（本人にだけ見える）
     * @param content QR コードにする文字列（UTF-8 で 1 KiB 程度まで）
     * @param mode 表示方式
     * @param duration 自動で消すまでの時間。null なら [hide] を呼ぶまで表示する
     * @throws IllegalArgumentException [content] が空、または QR コードにできないほど長い場合
     */
    fun show(
        player: Player,
        content: String,
        mode: QrDisplayMode = QrDisplayMode.MAP,
        duration: Duration? = null,
    )

    /**
     * 表示中の QR コードを消す。表示していなければ何もしない
     *
     * @param player 対象のプレイヤー
     */
    fun hide(player: Player)

    /**
     * QR コードを表示中かどうか
     *
     * @param player 対象のプレイヤー
     * @return 表示中なら true
     */
    fun isShowing(player: Player): Boolean

    /** QrDisplayApi の取得 */
    companion object {
        /**
         * ServicesManager から QrDisplayApi を取得する
         *
         * @param server Bukkit のサーバー
         * @return QrDisplayApi。PacketEvents が無い、または MineAuth の有効化前なら null
         */
        @JvmStatic
        fun get(server: Server): QrDisplayApi? =
            server.servicesManager.getRegistration(QrDisplayApi::class.java)?.provider
    }
}
