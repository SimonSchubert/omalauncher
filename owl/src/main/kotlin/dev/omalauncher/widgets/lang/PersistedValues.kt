package dev.omalauncher.widgets.lang

/**
 * A widget's `state ... persist` and `history(...) persist` values on disk:
 * `{"v":1,"savedAt":<Unix seconds>,"values":{"name":value}}`. "v" is the
 * format version; values are matched by name, so renamed ones start over.
 */
object PersistedValues {
    fun slots(program: Program): List<Int> =
        program.globals.indices.filter { i -> program.globals[i].let { (it is Global.State && it.persist) || (it is Global.Sampled && it.persist) } }

    fun encode(
        program: Program,
        values: List<Value>,
        nowSeconds: Long,
    ): String {
        val fields = LinkedHashMap<String, String>()
        slots(program).forEachIndexed { k, i -> Json.write(values[k])?.let { fields[program.globals[i].name] = it } }
        return "{\"v\":1,\"savedAt\":$nowSeconds,\"values\":{" + fields.entries.joinToString(",") { (n, v) -> "${Json.write(Str(n))}:$v" } + "}}"
    }

    fun decode(
        program: Program,
        text: String,
        nowSeconds: Double,
    ): Map<Int, Value> {
        val saved = runCatching { Json.parse(text) }.getOrNull() as? Obj ?: return emptyMap()
        val values = saved.fields["values"] as? Obj ?: return emptyMap()
        val age = nowSeconds - (saved.fields["savedAt"]?.num() ?: 0.0)
        val step = program.globals.filterIsInstance<Global.Source>().filter { it.kind != "stream" && it.kind != "ws" }.minOfOrNull { it.every }
        val out = LinkedHashMap<Int, Value>()
        for (i in slots(program)) {
            val g = program.globals[i]
            val v = values.fields[g.name] ?: continue
            when (g) {
                is Global.State -> out[i] = v
                is Global.Sampled -> {
                    val items = (v as? Lst)?.items ?: continue
                    if (step == null || age < step * g.keep) out[i] = Lst(items.takeLast(g.keep))
                }
                else -> {}
            }
        }
        return out
    }
}
