package dev.omalauncher.pp.system

import dev.omalauncher.pp.linux.ScreenNode

internal data class Looks(
    val role: String,
    val res: String,
    val desc: String,
    val text: String,
    val label: String,
    val row: String,
)

internal fun ScreenNode.looks(row: String): Looks {
    val changesWithUse = edit || range != null
    return Looks(role, res, desc, text.takeUnless { changesWithUse }.orEmpty(), label.takeUnless { edit }.orEmpty(), row)
}

internal class NodeIds<N : Any>(
    private val kept: Int,
) {
    private val ids = LinkedHashMap<Pair<N, Looks>, Int>(16, 0.75f, true)
    private val nodes = HashMap<Int, Pair<N, Looks>>()
    private var next = 0

    fun id(
        node: N,
        looks: Looks,
    ): Int {
        val known = node to looks
        return ids.getOrPut(known) { next++ }.also { nodes[it] = known }
    }

    fun node(id: Int): Pair<N, Looks>? = nodes[id]

    fun trim() {
        val oldest = ids.entries.iterator()
        while (ids.size > kept) {
            nodes -= oldest.next().value
            oldest.remove()
        }
    }
}
