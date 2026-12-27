package party.morino.mineauth.addons.vault.routes

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import net.kyori.adventure.text.minimessage.MiniMessage
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import net.milkbowl.vault.economy.Economy
import net.milkbowl.vault.economy.EconomyResponse
import org.bukkit.OfflinePlayer
import org.bukkit.entity.Player
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import party.morino.mineauth.addons.vault.config.VaultConfig
import party.morino.mineauth.addons.vault.data.RemittanceData
import party.morino.mineauth.api.auth.Principal
import java.util.UUID

class VaultHandlerTest {
    private val economy = mockk<Economy>()
    private val sender = mockk<OfflinePlayer> {
        every { uniqueId } returns UUID.randomUUID()
        every { name } returns "Steve"
    }
    private val target = mockk<OfflinePlayer> {
        every { uniqueId } returns UUID.randomUUID()
        every { name } returns "Alex"
    }
    private val caller = mockk<Principal.User> { every { offlinePlayer } returns sender }

    @BeforeEach
    fun setUp() {
        val success = EconomyResponse(3330.0, 0.0, EconomyResponse.ResponseType.SUCCESS, null)
        every { economy.hasAccount(any<OfflinePlayer>()) } returns true
        every { economy.getBalance(any<OfflinePlayer>()) } returns 5000.0
        every { economy.withdrawPlayer(any<OfflinePlayer>(), any()) } returns success
        every { economy.depositPlayer(any<OfflinePlayer>(), any()) } returns success
        every { economy.format(3330.0) } returns "§63330 どんぐり"
        startKoin {
            modules(
                module {
                    single<Economy> { economy }
                    single { VaultConfig() }
                }
            )
        }
    }

    @AfterEach
    fun tearDown() = stopKoin()

    private fun send() = runBlocking { VaultHandler().sendMoney(caller, RemittanceData(target, 3330.0)) }

    @Test
    @DisplayName("Notifies an online recipient with sender name and formatted amount")
    fun notifiesOnlineRecipient() {
        val messages = mutableListOf<String>()
        val recipient = mockk<Player>()
        every { recipient.sendRichMessage(any(), *anyVararg<TagResolver>()) } answers {
            // 実際に表示される文字列で検証するため、MiniMessageを展開する
            @Suppress("UNCHECKED_CAST")
            val resolvers = secondArg<Array<TagResolver>>()
            val component = MiniMessage.miniMessage().deserialize(firstArg<String>(), *resolvers)
            messages += PlainTextComponentSerializer.plainText().serialize(component)
        }
        every { target.player } returns recipient

        send()

        assertEquals(listOf("Steveさんから3330 どんぐり受け取りました！"), messages)
    }

    @Test
    @DisplayName("Transfer succeeds when the recipient is offline")
    fun succeedsForOfflineRecipient() {
        every { target.player } returns null

        assertEquals("Alex", send().recipient)
    }

    @Test
    @DisplayName("Transfer succeeds even when the notification fails")
    fun succeedsWhenNotificationFails() {
        every { target.player } returns mockk<Player>()
        every { economy.format(any()) } throws IllegalStateException("format failed")

        assertEquals("Alex", send().recipient)
        verify(exactly = 1) { economy.depositPlayer(target, 3330.0) }
    }
}
