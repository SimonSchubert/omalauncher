package dev.omalauncher.pp.widgets.render

import dev.omalauncher.pp.HostNative
import dev.omalauncher.pp.widgets.lang.MAX_MESH_TRIANGLES
import dev.omalauncher.pp.widgets.lang.Meshes
import dev.omalauncher.pp.widgets.lang.Null
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test

object FailingJni {
    @JvmStatic external fun bsp(
        failAt: Int,
        points: FloatArray,
        tris: IntArray,
        uvs: FloatArray?,
        faceNormals: FloatArray,
        radius: Float,
        limit: Int,
    ): Array<Any?>?

    @JvmStatic external fun scanObj(
        failAt: Int,
        text: String,
    ): Array<Any?>?

    @JvmStatic external fun allocations(): Int

    @JvmStatic external fun misuse(): String?
}

class MeshNativeOutOfMemoryTest {
    private val twoBoxes =
        buildString {
            append("vt 0 0\nvt 1 0\nvt 1 1\nvt 0 1\n")
            for ((b, x) in listOf(-1.5f, 1.5f).withIndex()) {
                for (i in 0..7) append("v ${x + (i and 1) * 2 - 1} ${((i shr 1) and 1) * 2 - 1} ${((i shr 2) and 1) * 2 - 1}\n")
                append("usemtl m$b\n")
                for (q in listOf(listOf(1, 3, 4, 2), listOf(5, 6, 8, 7), listOf(1, 2, 6, 5), listOf(3, 7, 8, 4), listOf(1, 5, 7, 3), listOf(2, 4, 8, 6))) {
                    append("f")
                    q.forEachIndexed { k, p -> append(" ${p + 8 * b}/${k + 1}") }
                    append("\n")
                }
            }
        }

    private fun failEachAllocation(call: (Int) -> Array<Any?>?): Int {
        var n = 1
        while (true) {
            val thrown =
                try {
                    call(n)
                    null
                } catch (e: OutOfMemoryError) {
                    e
                }
            assertNull("allocation $n failing", FailingJni.misuse())
            if (n > FailingJni.allocations()) {
                assertNull("no allocation failed, yet $thrown", thrown)
                return n - 1
            }
            assertEquals("allocation $n failed, and Java got", "allocation $n", thrown?.message?.substringBefore(" ("))
            n++
        }
    }

    @Test fun bspStopsAtTheFirstArrayItCantAllocate() {
        val mesh = Meshes.parseObj(twoBoxes, Null)
        val uvs = mesh.uvs
        assertNotNull("the mesh has uvs", uvs)
        val allocations =
            failEachAllocation { FailingJni.bsp(it, mesh.points, mesh.tris, uvs, mesh.faceNormals, mesh.radius, MAX_MESH_TRIANGLES) }
        assertEquals("the result and its five arrays", 6, allocations)
    }

    @Test fun scanObjStopsAtTheFirstArrayItCantAllocate() {
        val allocations = failEachAllocation { FailingJni.scanObj(it, twoBoxes) }
        assertTrue("only $allocations allocations", allocations >= 10)
    }

    companion object {
        @BeforeClass
        @JvmStatic
        fun build() {
            HostNative.load("scene3d.c", "mesh3d.c", extra = listOf("src/test/cpp/failing_jni.c"))
        }
    }
}
