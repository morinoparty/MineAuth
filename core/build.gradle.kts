plugins {
    java
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.shadow)
    alias(libs.plugins.run.paper)
    alias(libs.plugins.resource.factory)
    `maven-publish`
}

group = "party.morino"
version = project.version.toString()

// OpenTelemetry の計装ライブラリは古い opentelemetry-api-incubator を推移的に引き込む。
// SDK と版がずれると OpenTelemetrySdkBuilder.build() で NoClassDefFoundError になるため、SDK と同じ版にそろえる
val openTelemetryAlphaVersion = "${libs.versions.opentelemetry.asProvider().get()}-alpha"
configurations.configureEach {
    resolutionStrategy.eachDependency {
        if (requested.group == "io.opentelemetry" && requested.name == "opentelemetry-api-incubator") {
            useVersion(openTelemetryAlphaVersion)
            because("opentelemetry-sdk と同じ版にそろえる")
        }
    }
}

dependencies {
    implementation(project(":api"))
    compileOnly(libs.paper.api)

    implementation(libs.bundles.commands)

    // Paperのlibraries機能でダウンロードさせるライブラリ（compileOnly）
    compileOnly(libs.kotlinx.serialization.json)
    compileOnly(libs.bundles.coroutines)
    compileOnly(libs.bundles.exposed)
    compileOnly(libs.arrow.core)
    compileOnly(libs.nimbus.jose.jwt)
    compileOnly(libs.bcpkix.jdk18on)
    compileOnly(libs.java.uuid.generator)
    // passkey（WebAuthn）の検証。Paperのlibrariesで取得させる
    compileOnly(libs.webauthn4j.core)
    compileOnly(libs.hikari)
    // QR コードの生成。Paperのlibrariesで取得させる
    compileOnly(libs.zxing.core)
    compileOnly(kotlin("stdlib-jdk8"))

    // JARにバンドル（Paperのlibrariesでは動かない）
    // password4jは従来通りJARにバンドル（librariesでの動作は未検証）
    implementation(libs.password4j)
    implementation(libs.koin.core)
    implementation(libs.bundles.ktor.server)
    implementation(libs.bundles.ktor.client)
    implementation(libs.bundles.opentelemetry)

    compileOnly(libs.luckperms.api)
    // QR コードの画面表示（ソフト依存。サーバーに PacketEvents が無ければ表示機能だけを無効にする）
    compileOnly(libs.packetevents.spigot)

    // テスト依存関係
    testImplementation(libs.bundles.junit.jupiter)
    testImplementation(libs.bundles.koin.test)
    testImplementation(libs.mockk)
    testImplementation(libs.ktor.server.test.host)
    // OpenTelemetryのテスト用（InMemorySpanExporter / InMemoryMetricReader）
    testImplementation(libs.opentelemetry.sdk.testing)
    // Allureレポート用（JUnit5の実行結果をallure-resultsとして出力する）
    testImplementation(libs.allure.junit5)
    // compileOnlyのライブラリをテストでも使えるようにする
    testImplementation(libs.paper.api)
    testImplementation(libs.kotlinx.serialization.json)
    testImplementation(libs.bundles.coroutines)
    // コルーチンのテスト用（runTest / TestScheduler）
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.bundles.exposed)
    // マイグレーションのテスト用（本番ではPaperサーバーに同梱されたドライバを使う）
    testImplementation(libs.sqlite.jdbc)
    testImplementation(libs.koin.core)
    testImplementation(libs.arrow.core)
    testImplementation(libs.bundles.ktor.server)
    testImplementation(libs.bundles.ktor.client)
    testImplementation(libs.nimbus.jose.jwt)
    testImplementation(libs.bcpkix.jdk18on)
    testImplementation(libs.java.uuid.generator)
    testImplementation(libs.webauthn4j.core)
    // passkeyの登録とログインを、ブラウザを使わずにエミュレーターで検証する
    testImplementation(libs.webauthn4j.test) {
        // jdk15to18版のBouncyCastleは、プロジェクトが使うjdk18on版と同じパッケージを持ち、テストのクラスパスで衝突する
        exclude(group = "org.bouncycastle")
    }
    testImplementation(libs.hikari)
    testImplementation(libs.luckperms.api)
    testImplementation(libs.zxing.core)
    testImplementation(kotlin("stdlib-jdk8"))
}

// ゲームテスト（fukurou）: 本物の Paper サーバーに shadowJar を入れ、JUnit から HTTP とコンソールで確かめる。
// Xvfb・xdotool・xmodmap が無いホストでは動かないため、check / build / test には繋がず :core:gameTest で明示的に実行する
val gameTest: SourceSet = sourceSets.create("gameTest")

dependencies {
    // fukurou は JUnit 6 の suspend テストに必要な kotlin-reflect と kotlinx-coroutines も持ち込む
    "gameTestImplementation"(libs.fukurou)
    "gameTestImplementation"(libs.bundles.junit.jupiter)
    // server.run のブロックから Bukkit の API を呼ぶ（テストの実行時にも必要）
    "gameTestImplementation"(libs.paper.api)
    // MineAuth の HTTP レスポンスを読む
    "gameTestImplementation"(libs.kotlinx.serialization.json)
    // スクリーンショットに写った QR コードを読み取る
    "gameTestImplementation"(libs.zxing.core)
}


publishing {
    publications {
        create<MavenPublication>("maven") {
            groupId = group.toString()
            artifactId = "mineauth-core"
            version = version
            from(components["kotlin"])
        }
    }
}

// JARに同梱する依存。これ以外のruntimeClasspathの外部依存はplugin.ymlのlibrariesでPaperに取得させる
fun isBundled(
    group: String,
    name: String,
    version: String,
): Boolean =
    // apiモジュール
    group == "party.morino" ||
        // クラスローダー競合（ClassCastException）を防ぐためrelocateするもの
        group == "io.ktor" ||
        (group == "org.jetbrains.kotlinx" && name == "kotlinx-coroutines-slf4j") ||
        // password4jは従来通りJARにバンドル（librariesでの動作は未検証）
        group == "com.password4j" ||
        // cloudはMaven Centralにないスナップショット版を使う
        group == "org.incendo" ||
        group == "io.leangen.geantyref" ||
        // OpenTelemetry の Ktor 計装は relocate した io.ktor を参照するため同梱する
        group == "io.opentelemetry.instrumentation" ||
        // スナップショット版はMaven Centralにない
        version.endsWith("-SNAPSHOT")


// 認可画面（React + Chlorophyll）のフロントエンド
val frontendDir = layout.projectDirectory.dir("src/main/frontend")

// 依存パッケージのインストール。lockfile が変わったときだけ実行する
val installFrontend = tasks.register<Exec>("installFrontend") {
    group = "frontend"
    description = "Installs the frontend dependencies with pnpm"
    workingDir(frontendDir)
    commandLine("pnpm", "install", "--frozen-lockfile")
    inputs.files(
        frontendDir.file("package.json"),
        frontendDir.file("pnpm-lock.yaml"),
        frontendDir.file("pnpm-workspace.yaml"),
        frontendDir.file(".npmrc"),
    )
    // node_modules 全体をフィンガープリントすると遅いため、pnpm がインストールのたびに書き出すメタデータで判定する
    outputs.file(frontendDir.file("node_modules/.modules.yaml"))
}

// JS/CSS をインライン化した 1 枚の index.html を dist に出力する
val buildFrontend = tasks.register<Exec>("buildFrontend") {
    group = "frontend"
    description = "Builds the authorization page into a single HTML file"
    dependsOn(installFrontend)
    workingDir(frontendDir)
    commandLine("pnpm", "run", "build")
    inputs.dir(frontendDir.dir("src"))
    inputs.files(
        frontendDir.file("index.html"),
        frontendDir.file("package.json"),
        frontendDir.file("pnpm-lock.yaml"),
        frontendDir.file("panda.config.ts"),
        frontendDir.file("vite.config.ts"),
        frontendDir.file("postcss.config.cjs"),
        frontendDir.file("tsconfig.json"),
    )
    outputs.dir(frontendDir.dir("dist"))
}

tasks {
    build {
        dependsOn("shadowJar")
    }
    processResources {
        // ビルドした認可画面を web/authorize.html としてJARに同梱する（AuthorizePageRenderer が読み込む）
        from(buildFrontend) {
            include("index.html")
            rename { "authorize.html" }
            into("web")
        }
    }
    shadowJar {
        // Paperのlibrariesでダウンロードするので同梱しない
        dependencies {
            exclude { !isBundled(it.moduleGroup, it.moduleName, it.moduleVersion) }
        }

        // クラスローダー競合を防ぐためにrelocate
        // 他プラグインがkotlinx-coroutines-slf4jをバンドルしていても影響を受けない
        relocate("io.ktor", "party.morino.mineauth.shadow.io.ktor")
        relocate("kotlinx.coroutines.slf4j", "party.morino.mineauth.shadow.kotlinx.coroutines.slf4j")
        // 同梱した依存のうち、MineAuth から参照しないクラスを除いて JAR を小さくする（主に Ktor）。
        // 次のものは丸ごと残す
        // - api モジュール: MineAuth が参照しなくてもアドオンが使う
        // - cloud: アノテーションのコマンドをリフレクションで読む
        // - OpenTelemetry instrumentation・password4j: 定数だけの参照やリフレクションで読むクラスを minimize が辿れない
        minimize {
            exclude(project(":api"))
            exclude(dependency("org.incendo:.*:.*"))
            exclude(dependency("io.leangen.geantyref:.*:.*"))
            exclude(dependency("io.opentelemetry.instrumentation:.*:.*"))
            exclude(dependency("com.password4j:.*:.*"))
        }
        // 同梱した依存の Maven メタデータと module-info は実行時に使わない
        exclude("META-INF/maven/**", "META-INF/versions/*/module-info.class", "module-info.class")
    }
    test {
        useJUnitPlatform()
        testLogging {
            showStandardStreams = true
            events("passed", "skipped", "failed")
            exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        }
    }
    runServer {
        minecraftVersion("1.21.11")
        val plugins = runPaper.downloadPluginsSpec {
            // LuckPerms（ハード依存。無いとMineAuthが有効化されない）
            modrinth("luckperms", "v5.5.17-bukkit")
            //Vault
            url("https://github.com/MilkBowl/Vault/releases/download/1.7.3/Vault.jar")
            //EssestialsX
            url("https://ci.ender.zone/job/EssentialsX/1576/artifact/jars/EssentialsX-2.21.0-dev+93-3a6fdd9.jar")
        }
        downloadPlugins {
            downloadPlugins.from(plugins)
        }
    }
}

// fukurou のゲームテスト。どのタスクからも依存させない（./gradlew build と :core:test の挙動を変えないため）
tasks.register<Test>("gameTest") {
    group = "verification"
    description = "Runs the in-game tests on a real Paper server with fukurou (needs Xvfb, xdotool and xmodmap)"
    testClassesDirs = gameTest.output.classesDirs
    classpath = gameTest.runtimeClasspath
    useJUnitPlatform()

    // テスト対象は本番と同じ shadowJar（Paper の libraries で依存を取得させる構成ごと確かめる）
    dependsOn(tasks.shadowJar)
    val pluginJar = tasks.shadowJar.flatMap { it.archiveFile }
    inputs.file(pluginJar)
    // -Pfukurou.* をすべて -D としてテストの JVM に渡す。-Pfukurou.plugin.mineauth を渡せば JAR を差し替えられる
    val forwarded = providers.gradlePropertiesPrefixedBy("fukurou.")
    jvmArgumentProviders.add(
        CommandLineArgumentProvider {
            val properties = mapOf("fukurou.plugin.mineauth" to pluginJar.get().asFile.absolutePath) + forwarded.get()
            properties.map { (key, value) -> "-D$key=$value" }
        },
    )

    // fukurou はテストを 1 件ずつ実行する前提なので、テストの JVM は 1 つにする
    maxParallelForks = 1
    // 結果は実サーバーとネットワークに依存するため、入力が同じでも毎回実行し、ビルドキャッシュからも復元しない
    outputs.upToDateWhen { false }
    outputs.doNotCacheIf("The game tests start a real Paper server") { true }
    testLogging {
        showStandardStreams = true
        events("passed", "skipped", "failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}


// Paperのlibrariesで取得させる依存のうち、compileOnlyで宣言しているもの
val manualLibraries =
    buildList {
        // Paperが起動時にダウンロードするライブラリ
        // Kotlin標準ライブラリ（shadowJarで除外しているため必須）
        add("org.jetbrains.kotlin:kotlin-stdlib:${libs.plugins.kotlin.jvm.get().version}")
        addAll(libs.bundles.coroutines.asString())
        addAll(libs.bundles.exposed.asString())
        // password4jはJARにバンドルするためlibrariesに含めない
        add(libs.nimbus.jose.jwt.asString())
        add(libs.bcpkix.jdk18on.asString())
        add(libs.arrow.core.asString())
        add(libs.kotlinx.serialization.json.asString())
        add(libs.java.uuid.generator.asString())
        add(libs.webauthn4j.core.asString())
        add(libs.hikari.asString())
        add(libs.zxing.core.asString())
        add(libs.mysql.connector.asString())
    }

// plugin.yml の libraries を求めるための解決用設定。
// runtimeClasspath は compileOnly の Exposed などを含まないため、そこだけで版を決めると推移的依存の版がずれる
// （例: Ktor 経由の kotlinx-datetime 0.6.2 が直接指定され、Exposed が要求する 0.7.x より優先されて NoSuchMethodError になる）。
// runtimeClasspath の宣言に manualLibraries を加えて一緒に解決し、Paper に渡す版をそろえる
val paperLibraries: Configuration by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
    // implementation / runtimeOnly の宣言を引き継ぐ（runtimeClasspath と同じ入力にする）
    extendsFrom(configurations.implementation.get(), configurations.runtimeOnly.get())
    // KMP の -jvm 版を選ばせるため、runtimeClasspath の属性をそのまま写す
    val source = configurations.runtimeClasspath.get().attributes
    attributes {
        source.keySet().forEach { key ->
            @Suppress("UNCHECKED_CAST")
            attribute(key as Attribute<Any>, source.getAttribute(key)!!)
        }
    }
}

dependencies {
    manualLibraries.forEach { paperLibraries(it) }
}

// 同梱しない外部依存（KMPは解決済みの -jvm アーティファクトになる）
val runtimeLibraries =
    paperLibraries.incoming.artifacts.resolvedArtifacts.map { artifacts ->
        artifacts
            .mapNotNull { it.id.componentIdentifier as? ModuleComponentIdentifier }
            .filterNot { isBundled(it.group, it.module, it.version) }
            .map { "${it.group}:${it.module}:${it.version}" }
            .distinct()
    }

sourceSets.main {
    resourceFactory {
        bukkitPluginYaml {
            name = rootProject.name
            version = project.version.toString()
            website = "https://github.com/morinoparty/MineAuth"
            main = "$group.mineauth.core.MineAuth"
            apiVersion = "1.20"
            // manualLibraries も paperLibraries で一緒に解決済みのため、解決後の版だけを渡す
            libraries.set(runtimeLibraries)
            // オフラインプレイヤーの権限評価に必須のため、ハード依存にする
            depend = listOf("LuckPerms")
            // QR コードの画面表示にだけ使う。無くても MineAuth は動く
            softDepend = listOf("packetevents")
        }
    }
}

fun Provider<MinimalExternalModuleDependency>.asString(): String {
    val dependency = this.get()
    return dependency.module.toString() + ":" + dependency.versionConstraint.toString()
}

fun Provider<ExternalModuleDependencyBundle>.asString(): List<String> {
    return this.get().map { dependency ->
        "${dependency.group}:${dependency.name}:${dependency.version}"
    }
}

