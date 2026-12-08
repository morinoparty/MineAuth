package party.morino.mineauth.core.web.passkey

import com.webauthn4j.data.AuthenticatorAssertionResponse
import com.webauthn4j.data.AuthenticatorAttestationResponse
import com.webauthn4j.data.AuthenticatorSelectionCriteria
import com.webauthn4j.data.PublicKeyCredential
import com.webauthn4j.data.PublicKeyCredentialCreationOptions
import com.webauthn4j.data.PublicKeyCredentialParameters
import com.webauthn4j.data.PublicKeyCredentialRequestOptions
import com.webauthn4j.data.PublicKeyCredentialRpEntity
import com.webauthn4j.data.PublicKeyCredentialType
import com.webauthn4j.data.PublicKeyCredentialUserEntity
import com.webauthn4j.data.ResidentKeyRequirement
import com.webauthn4j.data.UserVerificationRequirement
import com.webauthn4j.data.attestation.statement.COSEAlgorithmIdentifier
import com.webauthn4j.data.client.Origin
import com.webauthn4j.data.client.challenge.DefaultChallenge
import com.webauthn4j.test.authenticator.webauthn.NoneAttestationAuthenticator
import com.webauthn4j.test.authenticator.webauthn.WebAuthnAuthenticatorAdaptor
import com.webauthn4j.test.client.ClientPlatform
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.jetbrains.exposed.v1.jdbc.Database
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import party.morino.mineauth.core.database.DatabaseMigrator
import party.morino.mineauth.core.file.data.MineAuthConfig
import party.morino.mineauth.core.file.data.ServerConfig
import party.morino.mineauth.core.repository.PasskeyRepository
import java.nio.file.Path
import java.util.Base64
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * passkeyの登録とログインのテスト
 * ブラウザと認証器は webauthn4j-test のエミュレーターで置き換え、検証とデータベースは実物を使う
 */
class PasskeyServiceTest {
    @TempDir
    lateinit var tempDir: Path

    private val baseUrl = "https://auth.example.com"
    private val playerId: UUID = UUID.fromString("00000000-0000-0000-0000-000000000001")
    private val now = 1_000_000L
    private val decoder = Base64.getUrlDecoder()
    private val encoder = Base64.getUrlEncoder().withoutPadding()

    // 1つの認証器（登録したpasskeyを保持する）
    private val authenticator = WebAuthnAuthenticatorAdaptor(NoneAttestationAuthenticator())

    @BeforeEach
    fun setUp() {
        Database.connect(url = "jdbc:sqlite:${tempDir.resolve("test.db")}", driver = "org.sqlite.JDBC")
        DatabaseMigrator.migrate()
        startKoin { modules(module { single { MineAuthConfig(server = ServerConfig(baseUrl = baseUrl)) } }) }
    }

    @AfterEach
    fun tearDown() {
        stopKoin()
    }

    @Test
    @DisplayName("A registered passkey signs in once per challenge")
    fun registerThenSignIn() = runTest {
        register(ClientPlatform(Origin(baseUrl), authenticator))

        val assertion = signIn(ClientPlatform(Origin(baseUrl), authenticator), "request-1")
        val result = PasskeyService.authenticate(assertion, "request-1", now).getOrNull()

        assertEquals(playerId, result?.playerUuid)
        assertEquals("Steve", result?.playerName)
        assertTrue("user" in result!!.amr)
        // 同じ応答を送り直しても、チャレンジは使用済み
        assertEquals(PasskeyFailure.CHALLENGE_INVALID, PasskeyService.authenticate(assertion, "request-1", now).leftOrNull())
    }

    @Test
    @DisplayName("An assertion for another request or origin is rejected")
    fun rejectsOtherRequestOrOrigin() = runTest {
        register(ClientPlatform(Origin(baseUrl), authenticator))

        // 別の認可リクエストに表示したチャレンジは使えない
        val otherRequest = signIn(ClientPlatform(Origin(baseUrl), authenticator), "request-2")
        assertEquals(PasskeyFailure.CHALLENGE_INVALID, PasskeyService.authenticate(otherRequest, "request-1", now).leftOrNull())

        // 他のサイトで作らせた応答は、オリジンが違うので使えない
        val phishing = signIn(ClientPlatform(Origin("https://evil.example.com"), authenticator), "request-1")
        assertEquals(PasskeyFailure.VERIFICATION_FAILED, PasskeyService.authenticate(phishing, "request-1", now).leftOrNull())
    }

    /** サーバーのオプションで認証器にpasskeyを作らせ、登録する */
    private suspend fun register(client: ClientPlatform) {
        val user = PasskeyRepository.ensureUser(playerId, "Steve", now).getOrNull()!!
        val options = PasskeyService.creationOptions(user, emptyList())
        val creation = PublicKeyCredentialCreationOptions(
            PublicKeyCredentialRpEntity(options.obj("rp").str("id"), options.obj("rp").str("name")),
            PublicKeyCredentialUserEntity(decoder.decode(options.obj("user").str("id")), "Steve", "Steve"),
            DefaultChallenge(decoder.decode(options.str("challenge"))),
            listOf(PublicKeyCredentialParameters(PublicKeyCredentialType.PUBLIC_KEY, COSEAlgorithmIdentifier.ES256)),
            null,
            emptyList(),
            AuthenticatorSelectionCriteria(null, ResidentKeyRequirement.REQUIRED, UserVerificationRequirement.PREFERRED),
            null,
            null,
        )
        val (target, _) = PasskeyService.register(registrationJson(client.create(creation)), "Phone", now).getOrNull()!!
        assertEquals(playerId, target.playerUuid)
    }

    /** サーバーのオプションで認証器に署名させ、応答のJSONを返す */
    private fun signIn(client: ClientPlatform, binding: String): String {
        val options = PasskeyService.requestOptions(binding)
        val request = PublicKeyCredentialRequestOptions(
            DefaultChallenge(decoder.decode(options.str("challenge"))),
            null,
            options.str("rpId"),
            emptyList(),
            UserVerificationRequirement.PREFERRED,
            null,
        )
        return assertionJson(client.get(request))
    }

    /** ブラウザの PublicKeyCredential.toJSON() と同じ形にする */
    private fun registrationJson(credential: PublicKeyCredential<AuthenticatorAttestationResponse, *>): String =
        credentialJson(credential.rawId) {
            put("clientDataJSON", encoder.encodeToString(credential.response!!.clientDataJSON))
            put("attestationObject", encoder.encodeToString(credential.response!!.attestationObject))
            putJsonArray("transports") {}
        }

    private fun assertionJson(credential: PublicKeyCredential<AuthenticatorAssertionResponse, *>): String =
        credentialJson(credential.rawId) {
            val response = credential.response!!
            put("clientDataJSON", encoder.encodeToString(response.clientDataJSON))
            put("authenticatorData", encoder.encodeToString(response.authenticatorData))
            put("signature", encoder.encodeToString(response.signature))
            put("userHandle", encoder.encodeToString(response.userHandle))
        }

    private fun credentialJson(rawId: ByteArray, response: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit): String =
        buildJsonObject {
            put("id", encoder.encodeToString(rawId))
            put("rawId", encoder.encodeToString(rawId))
            put("type", "public-key")
            putJsonObject("response", response)
            putJsonObject("clientExtensionResults") {}
        }.toString()

    private fun JsonObject.obj(key: String) = getValue(key).jsonObject
    private fun JsonObject.str(key: String) = getValue(key).jsonPrimitive.content
}
