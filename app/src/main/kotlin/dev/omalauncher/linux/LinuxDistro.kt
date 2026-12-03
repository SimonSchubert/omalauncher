package dev.omalauncher.linux

enum class LinuxDistro(val directory: String) {
    Arch("arch"),
    Alpine("alpine");

    companion object {
        fun select(is64Bit: Boolean, abis: Array<String>): LinuxDistro? =
            when {
                is64Bit && "arm64-v8a" in abis -> Arch
                !is64Bit && "armeabi-v7a" in abis -> Alpine
                else -> null
            }
    }
}
