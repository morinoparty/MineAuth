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
val addonName = "addon-quickshop-hikari"

dependencies {
    compileOnly(project(":api"))
    compileOnly(libs.paper.api)

    implementation(libs.koin.core)

    // Paperのlibraries機能またはMineAuthコアから提供されるライブラリ（compileOnly）
    compileOnly(libs.kotlinx.serialization.json)
    compileOnly(libs.bundles.coroutines)
    compileOnly(libs.bundles.exposed)
    compileOnly(kotlin("stdlib-jdk8"))

    compileOnly(libs.quickshop.api)
    // 買取ショップのオーナーの所持金を数えるのに使う（無ければ空き容量だけで数える）
    compileOnly(libs.vault.api)

    testImplementation(libs.bundles.junit.jupiter)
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
        minecraftVersion("1.21.8")
        val plugins = runPaper.downloadPluginsSpec {
            //Vault
            url("https://github.com/MilkBowl/Vault/releases/download/1.7.3/Vault.jar")
            //EssestialsX
            url("https://ci.ender.zone/job/EssentialsX/1576/artifact/jars/EssentialsX-2.21.0-dev+93-3a6fdd9.jar")
            //QuickShop
            url("https://cdn.modrinth.com/data/ijC5dDkD/versions/5QTdwNxF/QuickShop-Hikari-6.3.0.4.jar")
        }
        downloadPlugins {
            downloadPlugins.from(plugins)
        }
    }
}


sourceSets.main {
    resourceFactory {
        bukkitPluginYaml {
            name = rootProject.name + "-" + addonName // "mineauth-api-quickshop-hikari-addon"
            version = project.version.toString()
            website = "https://github.com/morinoparty/MineAuth"
            main = "$group.mineauth.addons.quickshop.QuickShopHikariAddon"
            apiVersion = "1.20"
            // librariesはMineAuthコアから提供されるため宣言しない
            // （別クラスローダーでの重複ロードによるLinkageError防止）
            depend = listOf("MineAuth", "QuickShop-Hikari")
            // 買取ショップのオーナーの所持金を数えるのに使う（無ければ空き容量だけで数える）
            softDepend = listOf("Vault")
        }
    }
}
