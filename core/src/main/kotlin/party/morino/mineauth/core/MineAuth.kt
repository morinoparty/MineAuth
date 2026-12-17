package party.morino.mineauth.core

import com.github.shynixn.mccoroutine.bukkit.SuspendingJavaPlugin
import kotlinx.coroutines.runBlocking
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import org.bukkit.plugin.ServicePriority
import org.bukkit.scheduler.BukkitTask
import org.incendo.cloud.annotations.AnnotationParser
import org.incendo.cloud.bukkit.CloudBukkitCapabilities
import org.incendo.cloud.execution.ExecutionCoordinator
import org.incendo.cloud.kotlin.coroutines.annotations.installCoroutineSupport
import org.incendo.cloud.paper.LegacyPaperCommandManager
import org.incendo.cloud.setting.ManagerSetting
import org.koin.core.context.GlobalContext
import org.koin.core.context.GlobalContext.getOrNull
import org.koin.dsl.module
import party.morino.mineauth.api.MineAuthApi
import party.morino.mineauth.api.config.PluginDirectory
import party.morino.mineauth.core.config.PluginDirectoryImpl
import party.morino.mineauth.core.plugin.MineAuthApiImpl
import party.morino.mineauth.core.plugin.PluginDisableListener
import party.morino.mineauth.core.plugin.handler.PlayerActivityHandler
import party.morino.mineauth.core.plugin.pluginModule
import party.morino.mineauth.core.database.DatabaseConnector
import party.morino.mineauth.core.commands.OAuthClientCommand
import party.morino.mineauth.core.commands.PasskeyCommand
import party.morino.mineauth.core.commands.QrCommand
import party.morino.mineauth.core.commands.RegisterCommand
import party.morino.mineauth.core.commands.ReloadCommand
import party.morino.mineauth.core.file.data.MineAuthConfig
import party.morino.mineauth.core.i18n.TranslationManager
import party.morino.mineauth.core.i18n.TranslationManagerImpl
import party.morino.mineauth.core.commands.ServiceAccountCommand
import party.morino.mineauth.core.commands.VersionCommand
import party.morino.mineauth.core.commands.parser.ClientIdParser
import party.morino.mineauth.core.commands.parser.ServiceNameParser
import party.morino.mineauth.core.file.load.FileUtils
import party.morino.mineauth.core.integration.IntegrationInitializer
import party.morino.mineauth.core.qr.QrDisplayInitializer
import party.morino.mineauth.core.utils.Argon2Gate
import party.morino.mineauth.core.web.WebServer
import party.morino.mineauth.core.web.router.auth.oauth.RefreshTokenResponseCache
import party.morino.mineauth.core.repository.RevocationRecordCleanup
import party.morino.mineauth.core.web.router.auth.oauth.RedeemedCodeStore
import party.morino.mineauth.core.web.router.auth.oauth.TokenStateValidator
import party.morino.mineauth.core.web.router.common.server.PluginInfoService
import party.morino.mineauth.core.web.router.common.server.PluginInfoServiceImpl

open class MineAuth: SuspendingJavaPlugin() {
    companion object {
        // MineAuth本体のエンドポイントを公開する名前空間（/api/v1/plugins/mineauth）
        const val CORE_NAMESPACE = "mineauth"

        // PacketEvents のプラグイン名（plugin.yml の name）。QR コードの表示にだけ使うソフト依存
        private const val PACKETEVENTS = "packetevents"

        // 失効レコードのクリーンアップの間隔（1時間）。Bukkitのタイマーは20tickで1秒
        private const val REVOCATION_CLEANUP_PERIOD_TICKS = 20L * 60 * 60

        // 初回のクリーンアップまでの待ち時間（1分）。再起動が多いサーバーでも実行されるよう、1時間は待たない
        private const val REVOCATION_CLEANUP_DELAY_TICKS = 20L * 60
    }

    private lateinit var plugin: MineAuth

    // 失効レコードのクリーンアップのタイマー（データベースを閉じる前に止めるために保持する）
    private var revocationCleanupTask: BukkitTask? = null

    // QR コードの表示を止める関数（PacketEvents が無ければ null）
    private var stopQrDisplay: (() -> Unit)? = null

    override suspend fun onEnableAsync() {
        println("MineAuth is enabling...")
        plugin = this
        setCommand()
        setupKoin()
        registerApi()
        FileUtils.loadFiles()
        // translation.defaultLocale を使うため、設定を読み込んだ後に翻訳を登録する
        GlobalContext.get().get<TranslationManager>().load()
        FileUtils.settingDatabase()
        startRevocationCleanup()
        IntegrationInitializer.initialize()
        startQrDisplay()
        Bukkit.getScheduler().runTaskAsynchronously(plugin, Runnable {
            logger.info("MineAuth is enabled!")
            WebServer.settingServer()
            WebServer.startServer()
        })
    }

    /**
     * 失効レコードの定期クリーンアップを開始する
     * データベース接続に依存するため接続の後に呼び出し、メインスレッドを止めないよう非同期のタイマーで実行する
     */
    private fun startRevocationCleanup() {
        val cleanup = RevocationRecordCleanup(logger)
        revocationCleanupTask = Bukkit.getScheduler().runTaskTimerAsynchronously(
            plugin,
            Runnable { runBlocking { cleanup.run() } },
            REVOCATION_CLEANUP_DELAY_TICKS,
            REVOCATION_CLEANUP_PERIOD_TICKS
        )
    }

    /**
     * QR コードの表示（QrDisplayApi）を有効にする
     * パケットで表示するため、ソフト依存の PacketEvents が無ければ有効にしない
     */
    private fun startQrDisplay() {
        // QrDisplayInitializer は PacketEvents のクラスを参照するので、無いことを確かめるまで触れない
        if (!server.pluginManager.isPluginEnabled(PACKETEVENTS)) {
            logger.info("PacketEvents is not installed. QR code display is disabled.")
            return
        }
        stopQrDisplay = QrDisplayInitializer.start(this)
    }

    /**
     * MineAuthApiをServicesManagerに登録する
     * ディスパッチャ方式によりWebサーバー起動前でもエンドポイント登録が可能なため、
     * サーバー起動を待たずに公開できる
     */
    private fun registerApi() {
        val apiImpl = org.koin.java.KoinJavaComponent.get<MineAuthApiImpl>(MineAuthApiImpl::class.java)
        server.servicesManager.register(MineAuthApi::class.java, apiImpl, this, ServicePriority.Normal)
        // プラグイン無効化時の自動登録解除（クラスローダーリーク防止）
        server.pluginManager.registerEvents(PluginDisableListener(apiImpl), this)
        registerCoreHandlers(apiImpl)
    }

    /**
     * MineAuth本体が提供するエンドポイントを "mineauth" 名前空間に登録する
     * アドオンと同じ登録機構を使うことで、認証・@PlayerParam解決・OpenAPI生成を共通化する
     */
    private fun registerCoreHandlers(apiImpl: MineAuthApiImpl) {
        val registration = apiImpl.register(this, CORE_NAMESPACE, PlayerActivityHandler())
        logger.info("Mounted ${registration.endpoints.size} core endpoint(s) under ${registration.basePath}")
    }


    private fun setupKoin() {
        // テスト環境では既にKoinが初期化されている場合があるのでチェック
        if (getOrNull() != null) {
            return
        }

        val appModule = module {
            single<MineAuth> { this@MineAuth }
            single<PluginDirectory> { PluginDirectoryImpl() }
            single { DatabaseConnector() }
            single<PluginInfoService> { PluginInfoServiceImpl() }
            // Bearer認証とイントロスペクションで共有するトークン状態の検証
            single { TokenStateValidator() }
            // リフレッシュトークンローテーションのreuse grace period用キャッシュ
            single { RefreshTokenResponseCache() }
            // 認可コードのリプレイ検知用の使用済み記録
            single { RedeemedCodeStore() }
            // Argon2の同時実行数を制限するゲート（メモリの保護なので、設定の再読み込みでは作り直さない）
            single { Argon2Gate() }
            // ゲーム内メッセージの翻訳（ja_JP / en_US）
            single<TranslationManager> {
                TranslationManagerImpl(
                    overrideDirectory = dataFolder.resolve("translate"),
                    configuredDefaultLocale = { getOrNull<MineAuthConfig>()?.translation?.defaultLocale },
                    logger = this@MineAuth.logger
                )
            }
        }

        getOrNull() ?: GlobalContext.startKoin {
            modules(appModule, pluginModule)
        }
    }

    override suspend fun onDisableAsync() {
        // onEnable がKoin起動前に失敗した場合、後始末処理がKoinを参照して二次エラーになるためスキップする
        if (getOrNull() == null) {
            return
        }
        // 他の後始末が失敗してもGlobalTranslatorに古いストアを残さないよう、依存の無い翻訳の登録解除を先に行う
        GlobalContext.get().get<TranslationManager>().unload()
        stopQrDisplay?.invoke()
        WebServer.stopServer()
        revocationCleanupTask?.cancel()
        FileUtils.closeDatabase()
    }

    private fun setCommand() {
        val commandManager = LegacyPaperCommandManager.createNative(
            this,
            ExecutionCoordinator.simpleCoordinator()
        )

        if (commandManager.hasCapability(CloudBukkitCapabilities.ASYNCHRONOUS_COMPLETION)) {
            commandManager.registerAsynchronousCompletions()
        }

        commandManager.settings().set(ManagerSetting.ALLOW_UNSAFE_REGISTRATION, true)

        // ClientIdParserをParserRegistryに登録
        commandManager.parserRegistry().registerParser(ClientIdParser.clientIdParser())
        // ServiceNameParserをParserRegistryに登録
        commandManager.parserRegistry().registerParser(ServiceNameParser.serviceNameParser())

        val annotationParser = AnnotationParser(commandManager, CommandSender::class.java)
        annotationParser.installCoroutineSupport()

        with(annotationParser) {
            parse(
                RegisterCommand(),
                PasskeyCommand(),
                ReloadCommand(),
                OAuthClientCommand(),
                ServiceAccountCommand(),
                VersionCommand(),
                QrCommand(),
            )
        }
    }

}