package dev.omalauncher.ui

import dev.omalauncher.Sources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class TranslationsTest {
    private val res = Sources.file("res")
    private val placeholder = Regex("""%(\d+\$)?[-#+ 0,(]*\d*(\.\d+)?[a-zA-Z]""")
    private val english = texts("values")
    private val languages =
        res.listFiles { dir -> dir.name.startsWith("values-") && File(dir, "strings.xml").exists() }!!
            .map { it.name.removePrefix("values-") }
            .sorted()

    private val pluralForms =
        mapOf(
            "ar" to setOf("zero", "one", "two", "few", "many", "other"),
            "cs" to setOf("one", "few", "many", "other"),
            "pl" to setOf("one", "few", "many", "other"),
            "ru" to setOf("one", "few", "many", "other"),
            "sk" to setOf("one", "few", "many", "other"),
            "uk" to setOf("one", "few", "many", "other"),
            "hr" to setOf("one", "few", "other"),
            "ro" to setOf("one", "few", "other"),
            "sl" to setOf("one", "two", "few", "other"),
            "ca" to setOf("one", "many", "other"),
            "es" to setOf("one", "many", "other"),
            "fr" to setOf("one", "many", "other"),
            "it" to setOf("one", "many", "other"),
            "pt" to setOf("one", "many", "other"),
        ) + listOf("bg", "da", "de", "el", "fa", "fi", "hu", "nb", "nl", "sv", "tr").associateWith { setOf("one", "other") } +
            listOf("b+zh+Hant", "in", "ja", "ko", "th", "vi", "zh").associateWith { setOf("other") }

    private val formsForOneNumber =
        mapOf("ar" to setOf("zero", "one", "two")) +
            listOf("bg", "ca", "cs", "da", "de", "el", "es", "fi", "hu", "it", "nb", "nl", "pl", "ro", "sk", "sv", "tr").associateWith { setOf("one") }

    private val wrongAddress =
        mapOf(
            "bg" to words("ти|теб|тебе|твой|твоя|твоят|твоята|твое|твоето|твои|твоите|искаш|можеш|имаш|докосни|избери|опитай|кажи"),
            "ca" to words("vostè|vostès|vegeu|voleu|podeu|teniu|toqueu|trieu|premeu"),
            "cs" to words("tě|tobě|tvůj|tvoje|tvou|tvé|tvá|tvých|tvým|tvými|jsi|chceš|můžeš|máš"),
            "da" to Regex("""(?<!\p{L})(Dem|Deres|[Jj]er|[Jj]eres)(?!\p{L})|\p{L} De(?!\p{L})"""),
            "de" to Regex("""\b(Ihnen|Ihr|Ihre|Ihrem|Ihren|Ihrer)\b|\p{L} Sie\b"""),
            "el" to words("εσείς|εσάς|σας|είστε|έχετε|θέλετε|μπορείτε|πατήστε|επιλέξτε|δοκιμάστε|κάντε"),
            "fi" to words("te|teitä|teidän|teidät|teille|teiltä|teillä|teissä|teistä|olette|voitte|haluatte|valitkaa|napauttakaa|yrittäkää"),
            "fr" to words("vous|votre|vos"),
            "hr" to words("tebe|tebi|tobom|tvoj|tvoja|tvoje|tvoju|tvojeg|tvojem|tvoji|tvojih|tvojim|tvojima|želiš|možeš|imaš|dodirni"),
            "hu" to words("ön|önt|önnek|önnel|öné"),
            "in" to words("anda"),
            "nb" to Regex("""(?<!\p{L})(Dem|Deres|[Dd]ere)(?!\p{L})|\p{L} De(?!\p{L})"""),
            "ro" to words("dumneavoastră|dvs"),
            "ru" to words("ты|тебя|тебе|тобой|твой|твоя|твоё|твое|твои|твоих|твоим|твоими|твоей|твою|твоего"),
            "sk" to words("ťa|teba|tebe|tebou|tvoj|tvoja|tvoje|tvoju|tvojej|tvojich|tvojim|tvojimi|chceš|môžeš|máš"),
            "sl" to words("tebe|tebi|teboj|tabo|tvoj|tvoja|tvoje|tvojo|tvojega|tvojem|tvoji|tvojih|tvojim|tvojimi|želiš|moreš|imaš|dotakni"),
            "sv" to words("ni|er|ert|era"),
            "th" to Regex("ครับ|ค่ะ"),
            "tr" to words("siz|sizi|size|sizin|sizden"),
            "uk" to words("ти|тебе|тобі|тобою|твій|твоя|твоє|твої|твоїх|твоїм|твоїми|твоєї|твою|твого"),
            "zh" to Regex("您"),
            "b+zh+Hant" to Regex("您"),
        )

    private fun words(alternatives: String) = Regex("""(?<!\p{L})($alternatives)(?!\p{L})""", RegexOption.IGNORE_CASE)

    private fun texts(folder: String): Map<String, Map<String, String>> =
        File(res, folder).listFiles { file -> file.name.matches(Regex("strings(_.*)?\\.xml")) }!!.toList().flatMap { file ->
            val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
            root.children().filter { it.getAttribute("translatable") != "false" }.map { entry ->
                val forms =
                    if (entry.tagName == "plurals") {
                        entry.children().associate { it.getAttribute("quantity") to it.textContent }
                    } else {
                        mapOf("" to entry.textContent)
                    }
                entry.getAttribute("name") to forms
            }
        }.toMap()

    private fun Element.children() = (0 until childNodes.length).map { childNodes.item(it) }.filterIsInstance<Element>()

    private fun placeholders(text: String) = placeholder.findAll(text.replace("%%", "")).map { it.value }.toSet()

    private fun assertNone(advice: String, problems: List<String>) =
        assertTrue("$advice (see docs/translations.md):\n" + problems.joinToString("\n"), problems.isEmpty())

    private fun problems(check: (language: String, key: String, form: String, text: String) -> String?) =
        languages.flatMap { language ->
            texts("values-$language").flatMap { (key, forms) ->
                forms.mapNotNull { (form, text) -> check(language, key, form, text)?.let { "$language $key $form: $it" } }
            }
        }

    @Test
    fun everyLanguageHasEveryString() {
        languages.forEach { assertEquals("strings in values-$it", english.keys.sorted(), texts("values-$it").keys.sorted()) }
    }

    @Test
    fun everyLanguageHasItsPluralForms() {
        assertEquals("add the new language's plural forms to pluralForms", pluralForms.keys.sorted(), languages)
        val wrong =
            languages.flatMap { language ->
                texts("values-$language").filter { (key, forms) ->
                    val expected = if ("" in english[key].orEmpty()) setOf("") else pluralForms.getValue(language)
                    forms.keys != expected
                }.map { (key, forms) -> "$language $key: has ${forms.keys}" }
            }
        assertNone("give each plural exactly the forms its language uses", wrong)
    }

    @Test
    fun placeholdersMatchTheEnglish() {
        assertNone(
            "use the English string's placeholders; only a form for exactly one number may leave its number out",
            problems { language, key, form, text ->
                val source = english[key].orEmpty()
                val expected = placeholders(source[""] ?: source["other"].orEmpty())
                val found = placeholders(text)
                val numberLeftOut = form in formsForOneNumber[language].orEmpty() && found == expected.filterNot { it.endsWith("d") }.toSet()
                if (found == expected || numberLeftOut) null else "$found, English $expected"
            },
        )
    }

    @Test
    fun addressIsTheLanguagesOwn() {
        assertNone(
            "use the form of address the language's strings use",
            problems { language, _, _, text -> wrongAddress[language]?.find(text)?.let { "\"${it.value.trim()}\" in \"$text\"" } },
        )
    }

    @Test
    fun germanIsLowerCaseWhereTheEnglishIs() {
        assertNone(
            "start the German in lower case, as the English does",
            problems { language, key, form, text ->
                val source = english[key].orEmpty().let { it[form] ?: it["other"] }.orEmpty()
                val first = text.substringBefore(' ')
                val name = source.contains(first.substringBefore('-').trimEnd(',', '.', ':')) || first.take(2).all { it.isUpperCase() }
                if (language == "de" && source.substringBefore(' ').none { it.isUpperCase() } && first.take(1).any { it.isUpperCase() } && !name) text else null
            },
        )
    }
}
