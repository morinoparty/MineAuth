package party.morino.mineauth.core.web.passkey

import arrow.core.Either
import arrow.core.left
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.raise.ensureNotNull
import arrow.core.right
import com.webauthn4j.WebAuthnManager
import com.webauthn4j.converter.AttestedCredentialDataConverter
import com.webauthn4j.converter.exception.DataConversionException
import com.webauthn4j.converter.util.ObjectConverter
import com.webauthn4j.credential.CredentialRecordImpl
import com.webauthn4j.data.AuthenticationParameters
import com.webauthn4j.data.PublicKeyCredentialParameters
import com.webauthn4j.data.PublicKeyCredentialType
import com.webauthn4j.data.RegistrationParameters
import com.webauthn4j.data.attestation.statement.COSEAlgorithmIdentifier
import com.webauthn4j.data.attestation.statement.NoneAttestationStatement
import com.webauthn4j.data.client.Origin
import com.webauthn4j.data.extension.authenticator.AuthenticationExtensionsAuthenticatorOutputs
import com.webauthn4j.data.client.challenge.DefaultChallenge
import com.webauthn4j.server.ServerProperty
import com.webauthn4j.verifier.exception.VerificationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import party.morino.mineauth.core.file.data.MineAuthConfig
import party.morino.mineauth.core.model.passkey.EnrollmentTarget
import party.morino.mineauth.core.model.passkey.PasskeyCredential
import party.morino.mineauth.core.model.passkey.PasskeyUser
import party.morino.mineauth.core.repository.AddCredentialResult
import party.morino.mineauth.core.repository.PasskeyRepository
import party.morino.mineauth.core.web.session.SessionSecrets
import java.util.Base64

/**
 * passkey（WebAuthn）の登録とログインを検証するサービス
 *
 * ブラウザとの間では、WebAuthn Level 3 のJSON形式（PublicKeyCredentialCreationOptionsJSON など）をやり取りする。
 * 検証は webauthn4j に任せ、ここではチャレンジの管理、RPの決定、データベースとの受け渡しだけを行う
 *
 * 本人確認（UV）は preferred とし、検証では必須にしない。UVの有無はamrに反映する
 */
object PasskeyService : KoinComponent {
    // 画面を開いてからpasskeyを選ぶまでの待ち時間（ミリ秒）
    private const val CEREMONY_TIMEOUT_MS = 5 * 60 * 1000L

    // 受け付ける公開鍵のアルゴリズム（ES256, EdDSA, RS256）
    private val ALGORITHMS = listOf(
        COSEAlgorithmIdentifier.ES256,
        COSEAlgorithmIdentifier.EdDSA,
        COSEAlgorithmIdentifier.RS256,
    )

    // 発行したチャレンジ（サーバーごとのメモリ。設定の再読み込みでは作り直さない）
    val challenges = WebAuthnChallengeStore()

    private val objectConverter = ObjectConverter()
    private val webAuthnManager = WebAuthnManager.createNonStrictWebAuthnManager(objectConverter)
    private val attestedCredentialDataConverter = AttestedCredentialDataConverter(objectConverter)
    private val urlEncoder = Base64.getUrlEncoder().withoutPadding()

    /**
     * 現在の設定からRPを作る
     */
    fun relyingParty(): RelyingParty {
        val config = get<MineAuthConfig>()
        // baseUrlは設定の読み込み時に検証済みなので、ここでは解釈できる
        return checkNotNull(RelyingParty.of(config.server.baseUrl, config.passkey.rpName)) { "server.baseUrl is invalid" }
    }

    /**
     * ログイン用のオプション（PublicKeyCredentialRequestOptionsJSON）を作る
     * 登録済みのpasskeyを認証器に選ばせる（discoverable credential）ので、allowCredentialsは空にする
     *
     * @param binding チャレンジを束縛する認可リクエスト
     * @return オプションのJSON
     */
    fun requestOptions(binding: String): JsonObject {
        val rp = relyingParty()
        val challenge = challenges.issue(ChallengePurpose.AUTHORIZE, binding)
        return buildJsonObject {
            put("challenge", challenge)
            put("rpId", rp.id)
            put("timeout", CEREMONY_TIMEOUT_MS)
            put("userVerification", "preferred")
            putJsonArray("allowCredentials") {}
        }
    }

    /**
     * 登録用のオプション（PublicKeyCredentialCreationOptionsJSON）を作る
     *
     * @param user 登録するプレイヤーのpasskeyユーザー
     * @param existing 登録済みのpasskey（同じ認証器を二重に登録させない）
     * @return オプションのJSON
     */
    fun creationOptions(user: PasskeyUser, existing: List<PasskeyCredential>): JsonObject {
        val rp = relyingParty()
        val challenge = challenges.issue(ChallengePurpose.ENROLL, enrollBinding(user.playerUuid, user.name))
        return buildJsonObject {
            putJsonObject("rp") {
                put("id", rp.id)
                put("name", rp.name)
            }
            putJsonObject("user") {
                // user.idにはUUIDではなくランダムなハンドルを使う
                put("id", user.userHandle)
                put("name", user.name)
                put("displayName", user.name)
            }
            put("challenge", challenge)
            putJsonArray("pubKeyCredParams") {
                ALGORITHMS.forEach { algorithm ->
                    add(
                        buildJsonObject {
                            put("type", "public-key")
                            put("alg", algorithm.value)
                        }
                    )
                }
            }
            put("timeout", CEREMONY_TIMEOUT_MS)
            putJsonObject("authenticatorSelection") {
                // 認可画面でユーザー名を入力せずに選べるよう、passkeyを認証器に保存させる
                put("residentKey", "required")
                put("requireResidentKey", true)
                put("userVerification", "preferred")
            }
            put("attestation", "none")
            putJsonArray("excludeCredentials") {
                existing.forEach { credential ->
                    add(
                        buildJsonObject {
                            put("type", "public-key")
                            put("id", credential.credentialId)
                        }
                    )
                }
            }
        }
    }

    /**
     * passkeyの登録を検証して保存する
     *
     * 登録するプレイヤーは、使い捨てのトークンで確認したときに発行したチャレンジから決める。
     * チャレンジはそのトークンを使ったブラウザにだけ渡しているので、フォームからプレイヤーを指定させない
     *
     * @param responseJson ブラウザの PublicKeyCredential.toJSON() の値
     * @param nickname 利用者が区別するための名前
     * @param now 現在時刻（エポックミリ秒）
     * @return 保存したpasskeyと持ち主、または失敗
     */
    suspend fun register(
        responseJson: String,
        nickname: String,
        now: Long,
    ): Either<PasskeyFailure, Pair<EnrollmentTarget, PasskeyCredential>> = either {
        val rp = relyingParty()
        val data = catchingConversion { webAuthnManager.parseRegistrationResponseJSON(responseJson) }.bind()
        val clientData = ensureNotNull(data.collectedClientData) { PasskeyFailure.MALFORMED }
        val challenge = urlEncoder.encodeToString(clientData.challenge.value)
        val binding = ensureNotNull(challenges.consume(challenge, ChallengePurpose.ENROLL)) { PasskeyFailure.CHALLENGE_INVALID }
        val target = ensureNotNull(parseEnrollBinding(binding)) { PasskeyFailure.CHALLENGE_INVALID }

        val parameters = RegistrationParameters(
            ServerProperty(Origin(rp.origin), rp.id, DefaultChallenge(clientData.challenge.value)),
            ALGORITHMS.map { PublicKeyCredentialParameters(PublicKeyCredentialType.PUBLIC_KEY, it) },
            // UVはpreferredなので必須にしない。UPは必須
            false,
            true,
        )
        catchingVerification { webAuthnManager.verify(data, parameters) }.bind()

        val authenticatorData = ensureNotNull(data.attestationObject?.authenticatorData) { PasskeyFailure.MALFORMED }
        val attested = ensureNotNull(authenticatorData.attestedCredentialData) { PasskeyFailure.MALFORMED }
        val credentialId = urlEncoder.encodeToString(attested.credentialId)
        val credential = PasskeyCredential(
            credentialIdHash = SessionSecrets.sha256Hex(credentialId),
            credentialId = credentialId,
            playerUuid = target.playerUuid,
            rpId = rp.id,
            attestedCredentialData = attestedCredentialDataConverter.convert(attested),
            signCount = authenticatorData.signCount,
            uvInitialized = authenticatorData.isFlagUV,
            backupEligible = authenticatorData.isFlagBE,
            backupState = authenticatorData.isFlagBS,
            nickname = nickname.trim().take(NICKNAME_MAX_LENGTH).ifEmpty { "Passkey" },
            createdAt = now,
            lastUsedAt = null,
        )
        val maxPerPlayer = get<MineAuthConfig>().passkey.maxPasskeysPerPlayer
        when (PasskeyRepository.addCredential(credential, maxPerPlayer).mapLeft { PasskeyFailure.UNAVAILABLE }.bind()) {
            AddCredentialResult.ADDED -> target to credential
            AddCredentialResult.ALREADY_REGISTERED -> raise(PasskeyFailure.ALREADY_REGISTERED)
            AddCredentialResult.LIMIT_REACHED -> raise(PasskeyFailure.LIMIT_REACHED)
        }
    }

    /**
     * passkeyでのログインを検証する
     *
     * @param responseJson ブラウザの PublicKeyCredential.toJSON() の値
     * @param binding チャレンジを発行した認可リクエストの束縛
     * @param now 現在時刻（エポックミリ秒）
     * @return ログインしたプレイヤー、または失敗
     */
    suspend fun authenticate(responseJson: String, binding: String, now: Long): Either<PasskeyFailure, PasskeyAssertion> = either {
        val rp = relyingParty()
        val data = catchingConversion { webAuthnManager.parseAuthenticationResponseJSON(responseJson) }.bind()
        val clientData = ensureNotNull(data.collectedClientData) { PasskeyFailure.MALFORMED }
        val challenge = urlEncoder.encodeToString(clientData.challenge.value)
        ensure(challenges.consume(challenge, ChallengePurpose.AUTHORIZE) == binding) { PasskeyFailure.CHALLENGE_INVALID }

        val credentialId = urlEncoder.encodeToString(data.credentialId)
        val credential = PasskeyRepository.findCredential(SessionSecrets.sha256Hex(credentialId))
            .mapLeft { PasskeyFailure.UNAVAILABLE }.bind()
        ensure(credential != null && credential.rpId == rp.id) { PasskeyFailure.UNKNOWN_CREDENTIAL }

        // 認証器が返したuser.idが、このpasskeyの持ち主のものか確認する
        val userHandle = data.userHandle?.let(urlEncoder::encodeToString)
        val user = userHandle?.let { PasskeyRepository.findUserByHandle(it).mapLeft { PasskeyFailure.UNAVAILABLE }.bind() }
        ensure(user != null && user.playerUuid == credential.playerUuid) { PasskeyFailure.UNKNOWN_CREDENTIAL }

        val record = CredentialRecordImpl(
            NoneAttestationStatement(),
            credential.uvInitialized,
            credential.backupEligible,
            credential.backupState,
            credential.signCount,
            attestedCredentialDataConverter.convert(credential.attestedCredentialData),
            // 登録時の拡張やクライアントデータは保存していない（検証には公開鍵と署名カウンターだけを使う）
            AuthenticationExtensionsAuthenticatorOutputs(),
            null,
            null,
            null,
        )
        val parameters = AuthenticationParameters(
            ServerProperty(Origin(rp.origin), rp.id, DefaultChallenge(clientData.challenge.value)),
            record,
            null,
            // UVはpreferredなので必須にしない。UPは必須
            false,
            true,
        )
        catchingVerification { webAuthnManager.verify(data, parameters) }.bind()

        val authenticatorData = ensureNotNull(data.authenticatorData) { PasskeyFailure.MALFORMED }
        // 記録の失敗でログインを失敗させない（署名カウンターは次回の検証で多少古くても安全側に働く）
        PasskeyRepository.recordUse(credential.credentialIdHash, authenticatorData.signCount, authenticatorData.isFlagBS, now)
        PasskeyAssertion(
            playerUuid = user.playerUuid,
            playerName = user.name,
            amr = amrOf(backupEligible = authenticatorData.isFlagBE, userVerified = authenticatorData.isFlagUV),
        )
    }

    /**
     * 登録のチャレンジに束縛する値を作る（UUIDにハイフン以外の区切りは無いので、最初の区切りで分けられる）
     */
    private fun enrollBinding(playerUuid: java.util.UUID, name: String): String = "$playerUuid/$name"

    private fun parseEnrollBinding(binding: String): EnrollmentTarget? {
        val uuid = binding.substringBefore('/', "")
        val name = binding.substringAfter('/', "")
        val parsed = runCatching { java.util.UUID.fromString(uuid) }.getOrNull() ?: return null
        return EnrollmentTarget(parsed, name)
    }

    /**
     * 認証器のフラグから amr（RFC 8176）を作る
     *
     * - 同期されうるpasskeyは "swk"（ソフトウェアの鍵）、同期されないものは "hwk"（ハードウェアの鍵）
     * - "user": 利用者の存在確認（UP）。WebAuthnでは常に必須
     * - "mfa": 本人確認（UV）も行った場合だけ、鍵の所持と合わせて多要素とみなす
     *
     * @param backupEligible BEフラグ
     * @param userVerified UVフラグ
     */
    internal fun amrOf(backupEligible: Boolean, userVerified: Boolean): List<String> = buildList {
        add(if (backupEligible) "swk" else "hwk")
        add("user")
        if (userVerified) add("mfa")
    }

    private inline fun <T> catchingConversion(block: () -> T): Either<PasskeyFailure, T> = try {
        block().right()
    } catch (e: DataConversionException) {
        PasskeyFailure.MALFORMED.left()
    } catch (e: IllegalArgumentException) {
        PasskeyFailure.MALFORMED.left()
    }

    private inline fun <T> catchingVerification(block: () -> T): Either<PasskeyFailure, T> = try {
        block().right()
    } catch (e: VerificationException) {
        PasskeyFailure.VERIFICATION_FAILED.left()
    }

    // 利用者が付けるpasskeyの名前の長さ（テーブルの列の長さ）
    private const val NICKNAME_MAX_LENGTH = 64
}
