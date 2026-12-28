plugins {
    java
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.shadow)
    alias(libs.plugins.run.paper)
    alias(libs.plugins.resource.factory)
}

group = "party.morino"
version = project.version.toString()
val addonName = "addon-griefprevention"

dependencies {
    compileOnly(project(":api"))
    compileOnly(libs.paper.api)

    implementation(libs.koin.core)

    // Paperのlibraries機能またはMineAuthコアから提供されるライブラリ（compileOnly）
    compileOnly(libs.kotlinx.serialization.json)
    compileOnly(libs.bundles.coroutines)
    compileOnly(libs.bundles.exposed)
    compileOnly(kotlin("stdlib-jdk8"))

    compileOnly(libs.griefprevention)
    compileOnly(libs.vault.api)

    testImplementation(project(":api"))
    testImplementation(libs.paper.api)
    testImplementation(libs.griefprevention)
    testImplementation(libs.vault.api)
    testImplementation(libs.kotlinx.serialization.json)
    testImplementation(libs.bundles.coroutines)
    testImplementation(libs.bundles.junit.jupiter)
    testImplementation(libs.mockk)
    testImplementation(kotlin("test"))
}

tasks {
    build {
        dependsOn("shadowJar")
    }
    shadowJar {
        // MineAuthコアがPaperのlibrariesで提供するので除外
        dependencies {
            exclude(dependency("org.jetbrains.kotlin:.*:.*"))
            exclude(dependency("org.jetbrains.kotlinx:kotlinx-coroutines-.*:.*"))
            exclude(dependency("org.jetbrains.kotlinx:kotlinx-serialization-.*:.*"))
            exclude(dependency("org.jetbrains.exposed:.*:.*"))
            exclude(dependency("io.arrow-kt:.*:.*"))
        }
        // 同梱した依存のうち、このアドオンから参照しないクラスを除いて JAR を小さくする。
        // Koin はインライン化された inject() から KoinComponentKt などを参照するが、
        // minimize() はその参照を辿れずに消してしまうため、丸ごと残す
        minimize {
            exclude(dependency("io.insert-koin:.*:.*"))
        }
        // 同梱した依存の Maven メタデータと module-info は実行時に使わない
        exclude("META-INF/maven/**", "META-INF/versions/*/module-info.class", "module-info.class")
    }
    runServer {
        // GriefPrevention 16.18.8 は api-version 26.3 を要求する
        minecraftVersion("26.3")
        val plugins = runPaper.downloadPluginsSpec {
            modrinth("griefprevention", "16.18.8")
        }
        downloadPlugins {
            downloadPlugins.from(plugins)
        }
    }
}


sourceSets.main {
    resourceFactory {
        bukkitPluginYaml {
            name = rootProject.name + "-" + addonName
            version = project.version.toString()
            website = "https://github.com/morinoparty/MineAuth"
            main = "$group.mineauth.addons.griefprevention.GriefPreventionAddon"
            apiVersion = "1.20"
            // librariesはMineAuthコアから提供されるため宣言しない
            // （別クラスローダーでの重複ロードによるLinkageError防止）
            depend = listOf("MineAuth", "GriefPrevention", "Vault")
        }
    }
}
