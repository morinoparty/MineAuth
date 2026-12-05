package party.morino.mineauth.core.web.router.common.server

import io.ktor.server.response.*
import io.ktor.server.routing.*
import org.bukkit.Bukkit
import party.morino.mineauth.api.model.common.ProfileData
import party.morino.mineauth.core.utils.PlayerUtils.isVanished

object PlayersRouter {
    fun Route.playersRouter() {
        get("/players") {
            // vanish中のプレイヤーは公開APIに露出させない
            val players = Bukkit.getOnlinePlayers()
                .filterNot { it.isVanished() }
                .map { ProfileData(it.name, it.uniqueId) }
            call.respond(players)
        }
    }
}
