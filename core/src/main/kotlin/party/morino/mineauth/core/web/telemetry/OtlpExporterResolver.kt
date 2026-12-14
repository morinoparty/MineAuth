package party.morino.mineauth.core.web.telemetry

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import party.morino.mineauth.core.file.data.OtlpExporterConfig
import party.morino.mineauth.core.file.data.OtlpExporterProtocol

/**
 * OTLPエクスポーター設定の値を解決する純粋関数群
 * HTTPエンドポイントのシグナル別URL導出と、ヘッダー値の環境変数参照の展開を担う
 */
object OtlpExporterResolver {
    // OTLP/HTTPのトレース送信パス
    const val TRACES_PATH = "/v1/traces"

    // OTLP/HTTPのメトリクス送信パス
    const val METRICS_PATH = "/v1/metrics"

    // 既存設定との互換判定に使うシグナル別パスの一覧
    private val SIGNAL_PATHS = listOf(TRACES_PATH, METRICS_PATH)

    // ヘッダー値中の環境変数参照（例: ${env:MINEAUTH_OTLP_TOKEN}）
    private val ENV_REFERENCE = Regex("""\$\{env:([A-Za-z_][A-Za-z0-9_]*)}""")

    /**
     * エンドポイントがシグナル別パスで終わっているかを判定する
     * 旧形式（シグナル別のフルパスを書く）の設定を検出して警告するために使う
     *
     * @param endpoint 設定されたエンドポイント
     * @return /v1/traces または /v1/metrics で終わっている場合はtrue
     */
    fun hasSignalPath(endpoint: String): Boolean {
        val normalized = endpoint.removeSuffix("/")
        return SIGNAL_PATHS.any { normalized.endsWith(it) }
    }

    /**
     * HTTPエクスポーター用にシグナル別のエンドポイントを導出する
     * OTEL_EXPORTER_OTLP_ENDPOINTと同じく、endpointをベースURLとして扱いシグナルのパスを付与する
     * 旧形式でシグナル別パスが付いている場合は、それを取り除いてベースURLとみなす
     *
     * @param endpoint 設定されたエンドポイント
     * @param signalPath 付与するシグナルのパス（TRACES_PATH または METRICS_PATH）
     * @return シグナル別のフルURL
     */
    fun httpSignalEndpoint(endpoint: String, signalPath: String): String {
        val normalized = endpoint.removeSuffix("/")
        // 既にシグナル別パスで終わっている場合はベースURLに戻してから付け直す
        val base = SIGNAL_PATHS.firstOrNull { normalized.endsWith(it) }
            ?.let { normalized.removeSuffix(it) }
            ?: normalized
        return base + signalPath
    }

    /**
     * 同じ送信先になるHTTPエクスポーターを1つにまとめる
     * 旧形式で/v1/tracesと/v1/metricsを別エントリにしていた設定は、両方が同じベースURLへ両シグナルを送り二重送信になるため統合する
     *
     * @param exporters ヘッダー展開済みのエクスポーター設定
     * @return ベースURLとヘッダーが同じHTTPエクスポーターを先勝ちで1つにした一覧（gRPCはそのまま）
     */
    fun distinctHttpExporters(exporters: List<OtlpExporterConfig>): List<OtlpExporterConfig> =
        exporters.distinctBy {
            // HTTPはベースURLとヘッダーで同一判定し、gRPCは個々のエントリを区別したまま残す
            if (it.protocol == OtlpExporterProtocol.HTTP) httpSignalEndpoint(it.endpoint, "") to it.headers else it
        }

    /**
     * ヘッダー値に含まれる ${env:NAME} を環境変数の値で置き換える
     * 未設定の変数がある場合は、不完全な資格情報を送らないよう値を返さない
     *
     * @param value 設定されたヘッダー値
     * @param env 環境変数の取得関数（テストで差し替えられるよう引数で受け取る）
     * @return 展開後の値、または未設定だった変数名のリスト
     */
    fun resolveHeaderValue(value: String, env: (String) -> String?): Either<List<String>, String> {
        // 参照されている変数のうち未設定のものを集める
        val missing = ENV_REFERENCE.findAll(value)
            .map { it.groupValues[1] }
            .filter { env(it) == null }
            .distinct()
            .toList()
        if (missing.isNotEmpty()) return missing.left()

        // すべて設定済みなので値を埋め込む
        return ENV_REFERENCE.replace(value) { env(it.groupValues[1]).orEmpty() }.right()
    }
}
