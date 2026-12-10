package party.morino.mineauth.core.i18n

import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.io.File
import java.util.Properties
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * コードで使っている翻訳キーと、同梱の翻訳ファイルのキーがそろっていることのテスト
 * キーを打ち間違えると生のキーがチャットに出るため、ビルドの時点で気付けるようにする
 */
class TranslationKeysTest {
    // Gradleのテストはモジュールのディレクトリ（core/）で実行される
    private val sourceRoot = File("src/main/kotlin")

    private fun bundled(locale: String): Set<String> {
        val properties = Properties()
        javaClass.getResourceAsStream("/translate/$locale.properties")!!.use { properties.load(it.reader(Charsets.UTF_8)) }
        return properties.stringPropertyNames()
    }

    /**
     * コードに書かれた翻訳キーを集める
     *
     * "mineauth.<名前空間>." で始まる文字列と、接頭辞の定数（XXX_PREFIX = "mineauth...."）に
     * "+ \"...\"" や "${XXX_PREFIX}..." で続けたキーを対象にする。権限ノードは名前空間で除外する。
     */
    private fun keysUsedInCode(namespaces: Set<String>): Set<String> {
        val literal = Regex("\"(mineauth\\.([a-z_]+)\\.[a-z0-9_.]*[a-z0-9_])\"")
        val prefixDeclaration = Regex("(\\w*PREFIX)\\s*=\\s*\"(mineauth\\.[a-z0-9_.]+\\.)\"")
        return sourceRoot.walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            val text = file.readText()
            val prefixed = prefixDeclaration.findAll(text).flatMap { declaration ->
                val (name, prefix) = declaration.destructured
                val concatenated = Regex("$name\\s*\\+\\s*\"([a-z0-9_.]+)\"").findAll(text)
                val templated = Regex("\\$\\{$name\\}([a-z0-9_.]+)\"").findAll(text)
                (concatenated + templated).map { prefix + it.groupValues[1] }
            }
            val literals = literal.findAll(text).filter { it.groupValues[2] in namespaces }.map { it.groupValues[1] }
            prefixed + literals
        }.toSet()
    }

    @Test
    @DisplayName("Bundled translations share keys and cover every key used in code")
    fun keysAreConsistent() {
        val english = bundled("en_US")
        assertEquals(english, bundled("ja_JP"))

        val namespaces = english.map { it.split('.')[1] }.toSet()
        val used = keysUsedInCode(namespaces)
        // 走査が壊れて何も見つけないまま通ることを防ぐ
        assertTrue(used.size > 100, "only ${used.size} keys were found in code")
        assertEquals(emptySet(), used - english)
    }
}
