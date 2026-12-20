package dev.omalauncher.pp.widgets.render

import dev.omalauncher.pp.widgets.lang.Mesh
import java.util.WeakHashMap

internal class MeshPalettes {
    private class Entry(
        val color: Int,
        val argb: IntArray,
    )

    private val entries = WeakHashMap<Mesh, Entry>()

    operator fun get(
        mesh: Mesh,
        color: Int,
    ): IntArray? = entries[mesh]?.takeIf { it.color == color }?.argb

    operator fun set(
        mesh: Mesh,
        color: Int,
        argb: IntArray,
    ) {
        entries[mesh] = Entry(color, argb)
    }

    fun clear() = entries.clear()
}
