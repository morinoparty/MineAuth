package party.morino.mineauth.core.utils

import org.bukkit.Bukkit
import org.bukkit.OfflinePlayer
import org.bukkit.entity.Player
import java.util.*

object PlayerUtils {
    fun String.toUUID(): UUID {
        return UUID.fromString(this)
    }

    fun UUID.toOfflinePlayer(): OfflinePlayer {
        return Bukkit.getOfflinePlayer(this)
    }

    /**
     * プレイヤーがvanish中かどうかを判定する。
     *
     * EssentialsX / SuperVanish / PremiumVanish / VanishNoPacket などは
     * 共通で "vanished" メタデータを設定するため、それを参照する。
     * MetadataStoreBaseはsynchronizedなので、メインスレッド外からの読み取りも可能。
     */
    fun Player.isVanished(): Boolean =
        getMetadata("vanished").any { it.asBoolean() }

}