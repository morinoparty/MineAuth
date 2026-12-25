import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion

plugins {
    java
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.dokka)
    alias(libs.plugins.ktlint)
    id("dev.detekt") version "2.0.0-alpha.8"
}

val version: String by project
group = "party.morino"

buildscript {
    repositories {
        mavenCentral()
    }
}

allprojects {

    apply(plugin = "java")
    apply(plugin = "org.jetbrains.dokka")
    apply(plugin = "org.jetbrains.kotlin.jvm")

    repositories {
        // fukurou は JitPack にしかなく、Maven Central に問い合わせると CI で 429 (Too Many Requests) になることがある。
        // oss.sonatype.org も Maven Central に転送するので、fukurou は JitPack だけに問い合わせる
        exclusiveContent {
            forRepository { maven("https://jitpack.io") }
            filter { includeModule("com.github.morinoparty", "fukurou") }
        }
        mavenCentral()
        maven("https://repo.papermc.io/repository/maven-public/")
        maven("https://oss.sonatype.org/content/groups/public/")
        maven("https://oss.sonatype.org/content/repositories/snapshots/")
        maven("https://jitpack.io")
        maven("https://plugins.gradle.org/m2/")
        maven("https://repo.codemc.io/repository/maven-public/")
        maven("https://nexus.bencodez.com/repository/maven-public/")
    }

    dependencies {
        compileOnly(kotlin("stdlib"))
        compileOnly("org.jetbrains:annotations:26.1.0")
    }

    kotlin {
        jvmToolchain {
            (this).languageVersion.set(JavaLanguageVersion.of(25))
        }
        jvmToolchain(25)
    }

    tasks {
        register("hello") {
            doLast {
                println("I'm ${this.project.name}")
            }
        }
        test {
            useJUnitPlatform()
            // Allure結果の出力先を指定（CIでレポート生成する際に集約する）
            systemProperty("allure.results.directory", "${project.layout.buildDirectory.get().asFile}/allure-results")
            testLogging {
                showStandardStreams = true
                events("passed", "skipped", "failed")
                exceptionFormat = TestExceptionFormat.FULL
            }
        }
        compileKotlin {
            compilerOptions.jvmTarget.set(JvmTarget.JVM_25)
            compilerOptions.javaParameters = true
            // Kotlin 2.5.0 dropped language version 2.0, so pin to the newest minimum it accepts
            compilerOptions.languageVersion.set(KotlinVersion.KOTLIN_2_2)
        }
        compileTestKotlin {
            compilerOptions.jvmTarget.set(JvmTarget.JVM_25)
        }

        withType<JavaCompile>().configureEach {
            options.encoding = "UTF-8"
        }
    }
}

dependencies {
    implementation(kotlin("stdlib-jdk8"))
}
repositories {
    mavenCentral()
}
kotlin {
    jvmToolchain(25)
}

dependencies {
    dokka(project(":core"))
    dokka(project(":api"))
}

dokka {
    pluginsConfiguration.html {
        footerMessage.set("No right reserved. This docs under CC0 1.0.")
    }
    dokkaPublications.html {
        outputDirectory.set(file("${project.rootDir}/docs/public/dokka"))
    }
}
detekt {
    toolVersion = "2.0.0-alpha.3"
    source.setFrom("api/src/main/java", "api/src/main/kotlin", "core/src/main/java", "core/src/main/kotlin")
    parallel = true
    buildUponDefaultConfig = true
    allRules = true
    baseline = file("./detekt-baseline.xml")
    disableDefaultRuleSets = false
    debug = false
    ignoreFailures = true
}
