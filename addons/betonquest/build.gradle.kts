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
val addonName = "addon-betonquest"

repositories {
    maven("https://repo.betonquest.org/betonquest/")
}

dependencies {
    compileOnly(project(":api"))
    compileOnly(libs.paper.api)

    // Paperのlibraries機能またはMineAuthコアから提供されるライブラリ（compileOnly）
    compileOnly(libs.kotlinx.serialization.json)
    compileOnly(libs.bundles.coroutines)
    compileOnly(libs.bundles.exposed)
    compileOnly(kotlin("stdlib-jdk8"))

    // core の依存には公開リポジトリに無いもの (faststats など) が含まれるため、推移的依存は取り込まない
    compileOnly(libs.betonquest.core) { isTransitive = false }
    compileOnly(libs.betonquest.api) { isTransitive = false }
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
        minecraftVersion("1.21.4")
        val plugins = runPaper.downloadPluginsSpec {

            url("https://repo.betonquest.org/betonquest/org/betonquest/betonquest/3.3.0/betonquest-3.3.0-shaded.jar")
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
            main = "$group.mineauth.addons.betonquest.BetonQuestAddon"
            apiVersion = "1.20"
            // librariesはMineAuthコアから提供されるため宣言しない
            // （別クラスローダーでの重複ロードによるLinkageError防止）
            depend = listOf("MineAuth", "BetonQuest")
        }
    }
}
