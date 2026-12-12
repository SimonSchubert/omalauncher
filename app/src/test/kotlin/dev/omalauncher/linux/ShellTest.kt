package dev.omalauncher.linux

import org.junit.Assert.assertTrue
import org.junit.Test

class ShellTest {
    @Test
    fun pacmanInstallKeepsItsFullUpgradeUnlessTheCallerOptsOut() {
        assertTrue(pacmanInstall(listOf("mesa")).startsWith("pacman -Syu --noconfirm --needed 'mesa'"))
        assertTrue(pacmanInstall(listOf("mesa"), refresh = true).startsWith("pacman -Syyu --noconfirm --needed 'mesa'"))
        assertTrue(pacmanInstall(listOf("mesa"), upgrade = false).startsWith("pacman -Sy --noconfirm --needed 'mesa'"))
    }
}
