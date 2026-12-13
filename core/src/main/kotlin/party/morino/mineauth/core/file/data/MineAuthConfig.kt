package party.morino.mineauth.core.file.data

import kotlinx.serialization.Serializable
import party.morino.mineauth.api.utils.UUIDSerializer
import java.util.*

/**
 * MineAuth 統合設定ファイル
 * Issue #66: 複数の設定ファイルを1つにまとめる
 *
 * 設定ファイルパス: plugins/MineAuth/config.json
 */
@Serializable
data class MineAuthConfig(
    // サーバー設定
    val server: ServerConfig = ServerConfig(),

    // JWT/OIDC設定
    val jwt: JwtConfig = JwtConfig(),

    // OAuth設定
    val oauth: OAuthConfig = OAuthConfig(),

    // データベース設定
    val database: DatabaseConfig = DatabaseConfig.SQLite(),

    // Observability設定（メトリクス・トレーシング）
    val observability: ObservabilityConfig = ObservabilityConfig(),


    // 流量制限設定（既存のconfig.jsonに無くても既定値で読み込めるようにする）
    val rateLimit: RateLimitConfig = RateLimitConfig(),

    // ログイン済みアカウントの記憶（アカウント選択）の設定
    val session: SessionConfig = SessionConfig(),

    // passkey（WebAuthn）の設定
    // 以前の password ブロック（プレイヤーのパスワード）は廃止した。既存のconfig.jsonに残っていても無視する
    val passkey: PasskeyConfig = PasskeyConfig(),

    // ゲーム内メッセージの翻訳の設定（既存のconfig.jsonに無くても既定値で読み込めるようにする）
    val translation: TranslationConfig = TranslationConfig()
)

/**
 * サーバー設定
 */
@Serializable
data class ServerConfig(
    // 外部公開URL（OIDC Discoveryなどで使用）
    val baseUrl: String = "https://api.example.com",

    // HTTPサーバーポート
    val port: Int = 8080,

    // SSL設定（nullの場合はHTTPのみ）
    val ssl: SSLConfigData? = null,

    // OIDC email クレーム用フォーマット（nullの場合はemailクレームを返さない）
    // プレースホルダー: <uuid>, <username>
    // 例: "<uuid>+<username>@example.com"
    val emailFormat: String? = null,

    // OIDC picture クレーム用フォーマット（UserInfoとID Tokenの両方で使用）
    // プレースホルダー: <uuid>, <username>
    // 例: "https://crafthead.net/avatar/<uuid>"
    val pictureFormat: String = DEFAULT_PICTURE_FORMAT,

    // HTTPアクセスログ（1リクエストごとに1行）を出力するかどうか
    // リクエストが多いとサーバーのコンソールが埋まるため、既定では出力しない
    val accessLog: Boolean = false
) {
    companion object {
        // Crafthead API - Minecraftスキンからアバター画像を取得する（従来の固定値と同じURL）
        const val DEFAULT_PICTURE_FORMAT = "https://crafthead.net/avatar/<uuid>"
    }
}

/**
 * JWT/OIDC設定
 */
@Serializable
data class JwtConfig(
    // 非推奨: issuerは常にserver.baseUrlから作るため、この値は使わない
    // OIDCではDiscoveryのissuerとトークンのissが一致している必要があり、別々に設定できると食い違うため
    // 既存のconfig.jsonとの互換性のためにキーだけ残している
    val issuer: String? = null,

    // 自サーバー以外に受け付けるトークンのiss（署名鍵を共有する他サーバーのbaseUrl）
    // 例: ["https://api.example.com/lobby", "https://api.example.com/res"]
    val trustedIssuers: List<String> = emptyList(),

    // JWTのrealm
    val realm: String = "example.com",

    // 秘密鍵ファイル名（pluginsDir相対）
    val privateKeyFile: String = "privateKey.pem",

    // JWKのキーID（RS256署名鍵のkid）
    val keyId: @Serializable(with = UUIDSerializer::class) UUID = UUID.randomUUID(),

    // ES256署名鍵のkid（keyIdと同じく、省略時に生成した値をconfig.jsonへ書き戻す）
    val es256KeyId: @Serializable(with = UUIDSerializer::class) UUID = UUID.randomUUID()
)

/**
 * OAuth設定
 */
@Serializable
data class OAuthConfig(
    // 認可画面に表示するアプリケーション名
    val applicationName: String = "MineAuth",

    // 認可画面に表示するロゴURL
    val logoUrl: String = "/assets/lock.svg"
)

/**
 * Observability設定（トレーシング・メトリクス）
 * OpenTelemetryを使用してJaegerなどのバックエンドに送信
 */
@Serializable
data class ObservabilityConfig(
    // トレーシングを有効にするかどうか
    val enabled: Boolean = false,

    // OTLPエクスポーター設定のリスト（複数のバックエンドに送信可能）
    val exporters: List<OtlpExporterConfig> = listOf(OtlpExporterConfig()),

    // サービス名（トレースに表示される名前）
    val serviceName: String = "mineauth",

    // メトリクスエンドポイント(/metrics)を有効にするかどうか
    val metricsEnabled: Boolean = true,

    // ヘルスチェックエンドポイント(/health)を有効にするかどうか
    val healthEnabled: Boolean = true,

    // OTLPでメトリクスをエクスポートするかどうか（enabled=trueの場合のみ有効）
    val otlpMetricsEnabled: Boolean = true,

    // メトリクスのエクスポート間隔（秒）
    val metricExportIntervalSeconds: Long = 60,

    // service.namespaceリソース属性（複数サーバー運用時の論理グループ名）
    val serviceNamespace: String = "minecraft",

    // トレースを記録しないリクエストパス（完全一致）
    // 頻繁にポーリングされ、トレースの大半を占めるエンドポイントを既定で除外する
    val tracingExcludedPaths: List<String> = DEFAULT_TRACING_EXCLUDED_PATHS
) {
    companion object {
        // オンラインプレイヤー一覧・JWKs・OIDC Discoveryは外部から定期的に取得される
        val DEFAULT_TRACING_EXCLUDED_PATHS = listOf(
            "/api/v1/commons/server/players",
            "/.well-known/jwks.json",
            "/.well-known/openid-configuration",
        )
    }
}

/**
 * OTLPエクスポーター設定
 * 各バックエンド（Jaeger, Tempo等）への送信設定
 */
@Serializable
data class OtlpExporterConfig(
    // OTLP通信プロトコル（gRPC/HTTP）
    val protocol: OtlpExporterProtocol = OtlpExporterProtocol.GRPC,

    // OTLPエンドポイント（例: http://localhost:4317）
    // HTTPではベースURLとして扱い、/v1/tracesと/v1/metricsを付与して送信する
    val endpoint: String = "http://localhost:4317",

    // 認証用ヘッダー（例: Authorization -> Bearer xxx）
    // 値の${env:NAME}は起動時に環境変数の値へ置き換える
    val headers: Map<String, String> = emptyMap()
)

/**
 * OTLP通信プロトコル
 */
@Serializable
enum class OtlpExporterProtocol {
    // gRPCで送信する
    GRPC,

    // HTTPで送信する
    HTTP
}
