package dev.omalauncher.linux

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LinuxDistroTest {
    @Test
    fun selectsRootfsForTheRunningProcess() {
        val both = arrayOf("arm64-v8a", "armeabi-v7a")
        assertEquals(LinuxDistro.Arch, LinuxDistro.select(true, both))
        assertEquals(LinuxDistro.Alpine, LinuxDistro.select(false, both))
        assertEquals(LinuxDistro.Alpine, LinuxDistro.select(false, arrayOf("armeabi-v7a")))
        assertNull(LinuxDistro.select(false, arrayOf("armeabi")))
        assertNull(LinuxDistro.select(true, arrayOf("x86_64")))
    }
}
