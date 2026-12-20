package dev.omalauncher.pp.widgets.render

import dev.omalauncher.pp.widgets.lang.Mesh
import dev.omalauncher.pp.widgets.lang.Meshes
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.ref.WeakReference

class MeshPalettesTest {
    private val palettes = MeshPalettes()

    private fun replacedMesh(): WeakReference<Mesh> {
        val mesh = Meshes.sphere(8)
        palettes[mesh, 1] = intArrayOf(1)
        return WeakReference(mesh)
    }

    @Test fun aReplacedMeshIsFreed() {
        val replaced = List(20) { replacedMesh() }
        for (attempt in 1..100) {
            System.gc()
            if (replaced.all { it.get() == null }) break
            Thread.sleep(10)
        }
        assertTrue("the palettes keep meshes nothing else uses", replaced.all { it.get() == null })
    }

    @Test fun aMeshInUseKeepsItsPaletteUntilItsColorChanges() {
        val mesh = Meshes.sphere(8)
        val argb = intArrayOf(1, 2)
        palettes[mesh, 7] = argb
        assertSame(argb, palettes[mesh, 7])
        assertNull(palettes[mesh, 8])
        assertNull(palettes[Meshes.sphere(8), 7])
    }
}
