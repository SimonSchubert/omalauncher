package dev.omalauncher.pp.wayland

import android.view.Surface
import java.nio.ByteBuffer

/** cpp/wlbridge.c. Negative int results are -errno; 0 pointers mean failure. */
object Native {
    init {
        System.loadLibrary("wlbridge")
        installSigbusGuard()
    }

    @JvmStatic external fun listen(path: String): Int

    @JvmStatic external fun accept(fd: Int): Int

    /** The pid of the process connected to unix socket [fd]; 0 if it can't be read. */
    @JvmStatic external fun peerPid(fd: Int): Int
    @JvmStatic external fun recv(fd: Int, buf: ByteBuffer, off: Int, fds: IntArray): Int

    @JvmStatic external fun send(fd: Int, buf: ByteBuffer, len: Int, fds: IntArray, nfds: Int): Int

    @JvmStatic external fun close(fd: Int)

    @JvmStatic external fun shutdown(fd: Int)

    @JvmStatic external fun openReadOnly(path: String): Int

    @JvmStatic external fun mmap(fd: Int, size: Int): Long

    @JvmStatic external fun munmap(ptr: Long, size: Int)

    @JvmStatic private external fun installSigbusGuard()

    @JvmStatic external fun storeAlloc(width: Int, height: Int): Long

    @JvmStatic external fun storeFree(ptr: Long)

    @JvmStatic external fun storeCopy(shm: Long, offset: Int, stride: Int, format: Int, store: Long, rects: IntArray, count: Int): Int

    @JvmStatic external fun windowCreate(surface: Surface, width: Int, height: Int, translucent: Boolean): Long

    @JvmStatic external fun windowRelease(window: Long)

    @JvmStatic external fun windowBegin(window: Long): Long

    @JvmStatic external fun windowCanary(window: Long): Long

    @JvmStatic external fun windowClear(window: Long, dirty: IntArray, fills: IntArray, count: Int, background: Int)

    @JvmStatic external fun storeOpaque(store: Long): Boolean

    @JvmStatic external fun windowBlit(window: Long, store: Long, x: Int, y: Int, width: Int, height: Int, opaque: Boolean)

    @JvmStatic external fun windowEnd(window: Long)
}
