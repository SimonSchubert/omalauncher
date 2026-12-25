package dev.omalauncher.pp.voice

import org.json.JSONArray
import org.json.JSONObject

class QuestionForm(
    private val steps: List<Step>,
    private val finish: (Result) -> Unit,
) {
    sealed interface Result {
        data class Answered(
            val content: JSONObject,
        ) : Result

        data object Declined : Result

        data object Withdrawn : Result
    }

    data class Choice(
        val value: String,
        val label: String,
    )

    data class Step(
        val field: String,
        val text: String,
        val choices: List<Choice> = emptyList(),
        val many: Boolean = false,
        val yesNo: Boolean = false,
        val anyWords: Boolean = true,
        val otherField: String? = null,
    )

    private val content = JSONObject()
    private var at = 0

    fun question(id: String) = steps[at].let { LinkEvent.Question(id, it.text, it.choices.map(Choice::label), it.yesNo) }

    fun take(answer: String): Boolean {
        val step = steps[at]
        val picked = pick(step, answer)
        when {
            step.yesNo -> content.put(step.field, yesOrNo(answer) ?: return false)
            picked != null -> content.put(step.field, if (step.many) JSONArray(picked) else picked.single())
            step.otherField != null -> content.put(step.otherField, answer)
            step.anyWords -> content.put(step.field, if (step.many) JSONArray().put(answer) else answer)
            else -> return false
        }
        at++
        return true
    }

    val complete get() = at == steps.size

    fun send() = finish(Result.Answered(content))

    fun decline() = finish(Result.Declined)

    fun withdraw() = finish(Result.Withdrawn)

    companion object {
        private val BETWEEN = Regex("[,;、،，]")

        private fun yesOrNo(answer: String): Boolean? =
            when {
                YesNo.YES.containsMatchIn(answer) -> true
                YesNo.NO.matches(answer) -> false
                else -> null
            }

        private fun pick(
            step: Step,
            answer: String,
        ): List<String>? {
            if (step.choices.isEmpty()) return null
            match(step.choices, answer)?.let { return listOf(it) }
            if (!step.many) return null
            val parts = answer.split(BETWEEN).filter { it.isNotBlank() }.map { match(step.choices, it) ?: return null }
            return parts.distinct().ifEmpty { null }
        }

        private fun match(
            choices: List<Choice>,
            answer: String,
        ): String? {
            val said = answer.trim()
            choices.firstOrNull { it.label.equals(said, ignoreCase = true) || it.value.equals(said, ignoreCase = true) }?.let { return it.value }
            val words = words(said)
            if (words.isEmpty()) return null
            val same = choices.filter { words(it.label) == words }
            return (same.ifEmpty { choices.filter { words(it.label).startsWith("$words ") } }).singleOrNull()?.value
        }

        private fun words(text: String) = text.lowercase().replace(Regex("[^\\p{L}\\p{M}\\p{N}]+"), " ").trim()

        fun text(vararg parts: String): String {
            val said = parts.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
            return said.filter { part -> said.none { it != part && it.contains(part, ignoreCase = true) } }.joinToString("\n")
        }

        fun acpSteps(params: JSONObject): List<Step>? {
            if (params.optString("mode", "form") != "form") return null
            val fields = params.optJSONObject("requestedSchema")?.optJSONObject("properties") ?: return null
            val names = fields.keys().asSequence().toList()
            val schemas = names.associateWith { fields.optJSONObject(it) ?: return null }
            val others =
                names.filter { choicesOf(schemas.getValue(it)).isNotEmpty() }.associateWith { name ->
                    names.firstOrNull { it != name && isOther(it, schemas.getValue(it), name, schemas.getValue(name)) }
                }
            val asked = names - others.values.filterNotNull().toSet()
            val message = params.optString("message")
            val lines = message.lines().filter { it.isNotBlank() }
            return asked
                .mapIndexed { i, name ->
                    val schema = schemas.getValue(name)
                    val said = if (asked.size == 1) message else if (lines.size == asked.size) lines[i] else if (i == 0) message else ""
                    val described = schema.optString("title") + schema.optString("description")
                    if (asked.size > 1 && described.isEmpty()) return null
                    step(name, schema, said, others[name]) ?: return null
                }.ifEmpty { null }
        }

        private fun step(
            name: String,
            schema: JSONObject,
            said: String,
            otherField: String?,
        ): Step? {
            val choices = choicesOf(schema)
            val description =
                schema
                    .optString("description")
                    .lines()
                    .filterNot { line -> choices.any { line == it.label || line.startsWith("${it.label}:") } }
                    .joinToString("\n")
            val text = text(said, schema.optString("title"), description)
            val strict = choices.isNotEmpty() && !schema.has("enum") && schema.optJSONObject("items")?.has("enum") != true
            return when (schema.optString("type")) {
                "string" -> Step(name, text, choices, anyWords = !strict, otherField = otherField)
                "array" -> Step(name, text, choices, many = true, anyWords = !strict, otherField = otherField)
                "boolean" -> Step(name, text, yesNo = true)
                else -> null
            }
        }

        private fun choicesOf(schema: JSONObject): List<Choice> {
            val from = if (schema.optString("type") == "array") schema.optJSONObject("items") ?: return emptyList() else schema
            from.optJSONArray("enum")?.let { all -> return (0 until all.length()).map { Choice(all.optString(it), all.optString(it)) } }
            val titled = from.optJSONArray("oneOf") ?: from.optJSONArray("anyOf") ?: return emptyList()
            return titled.objects().map { Choice(it.optString("const"), it.optString("title").ifEmpty { it.optString("const") }) }
        }

        private fun isOther(
            name: String,
            schema: JSONObject,
            of: String,
            ofSchema: JSONObject,
        ): Boolean {
            if (schema.optString("type") != "string" || choicesOf(schema).isNotEmpty()) return false
            val title = ofSchema.optString("title")
            return Regex(Regex.escape(of) + "_+(?:other|custom)_*").matches(name) || (title.isNotEmpty() && schema.optString("title").startsWith("$title — "))
        }

        fun options(
            text: String,
            options: List<JSONObject>,
        ) = listOf(Step("option", text, options.map { Choice(it.optString("optionId"), it.optString("name").ifEmpty { it.optString("optionId") }) }, anyWords = false))
    }
}
