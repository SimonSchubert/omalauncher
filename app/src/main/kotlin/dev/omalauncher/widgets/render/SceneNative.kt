package dev.omalauncher.widgets.render

import android.util.Log
import dev.omalauncher.widgets.lang.SceneKernel

internal val scene3dLoaded by lazy {
    try {
        System.loadLibrary("scene3d")
        true
    } catch (e: UnsatisfiedLinkError) {
        Log.w("owl", "scenes and meshes are worked out without scene3d", e)
        false
    }
}

object SceneNative {
    @JvmStatic external fun create(): Long

    @JvmStatic external fun destroy(scene: Long)

    @JvmStatic external fun reset(scene: Long)

    @JvmStatic external fun add(
        scene: Long,
        v: FloatArray,
        color: Int,
        flags: Int,
        texIndex: Int,
        triangles: Int,
        points: FloatArray,
        tris: IntArray,
        faceNormals: FloatArray,
        cornerNormals: FloatArray?,
        uvs: FloatArray?,
        colorIndex: IntArray?,
        palette: IntArray?,
        planes: FloatArray?,
        nodes: IntArray?,
        ex: Float,
        ey: Float,
        ez: Float,
    ): Int

    @JvmStatic external fun finish(
        scene: Long,
        verts: FloatArray,
        texs: FloatArray,
        colors: IntArray,
        batches: IntArray,
    ): Int
}

class NativeKernel internal constructor(
    private val scene: Long,
) : SceneKernel {
    override fun reset() = SceneNative.reset(scene)

    override fun add(
        v: FloatArray,
        color: Int,
        flags: Int,
        texIndex: Int,
        triangles: Int,
        points: FloatArray,
        tris: IntArray,
        faceNormals: FloatArray,
        cornerNormals: FloatArray?,
        uvs: FloatArray?,
        colorIndex: IntArray?,
        palette: IntArray?,
        planes: FloatArray?,
        nodes: IntArray?,
        ex: Float,
        ey: Float,
        ez: Float,
    ) = SceneNative.add(scene, v, color, flags, texIndex, triangles, points, tris, faceNormals, cornerNormals, uvs, colorIndex, palette, planes, nodes, ex, ey, ez)

    override fun finish(
        verts: FloatArray,
        texs: FloatArray,
        colors: IntArray,
        batches: IntArray,
    ) = SceneNative.finish(scene, verts, texs, colors, batches)

    protected fun finalize() = SceneNative.destroy(scene)

    companion object {
        fun create(): NativeKernel? = if (scene3dLoaded) SceneNative.create().takeIf { it != 0L }?.let(::NativeKernel) else null
    }
}
