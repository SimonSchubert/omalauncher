package dev.omalauncher

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class FastLaneSyscallsTest {
    private val root = File("..").canonicalFile
    private val library =
        File(root, "patches/proot/fastpath/fastpath.c").readLines().filterNot { it.startsWith("#define fast(") || it.startsWith("long fast5(") }.joinToString("\n")
    private val filter = File(root, "patches/proot/0003-fast-lane-handshake-and-filter-rule.patch").readText()

    private fun Regex.names(text: String) = findAll(text).map { it.groupValues[1] }.toSortedSet()

    @Test
    fun theFilterLetsThroughExactlyTheSyscallsTheLibraryMakesFast() {
        val indirect = Regex("""\bfast5?\((?!SYS_)(\w+)""").findAll(library).map { it.groupValues[1] }.toList()
        assertEquals(
            "fastpath.c calls fast() with a syscall number from a variable; teach this test where its numbers come from, as with xattr_at",
            listOf("nr"),
            indirect,
        )
        val made = Regex("""\bfast5?\(SYS_(\w+)""").names(library) + Regex("""\bxattr_at\(SYS_(\w+)""").names(library)
        val list = Regex("""static const Sysnum fastpath_syscalls\[] = \{(.*?)};""", RegexOption.DOT_MATCHES_ALL).find(filter)!!.groupValues[1]
        val allowed = Regex("""PR_(\w+)""").names(list).map { if (it == "fstatat64") "newfstatat" else it }.toSortedSet()
        assertEquals(
            "fastpath_syscalls[] in the 0003 seccomp patch must list every syscall fastpath.c makes with fast(): one missing is traced, and PRoot translates its host path again",
            made,
            allowed,
        )
    }
}
