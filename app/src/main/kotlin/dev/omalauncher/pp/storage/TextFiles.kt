package dev.omalauncher.pp.storage

import java.io.File

internal val TEXT_EXTENSIONS =
    setOf(
        "txt", "md", "conf", "cfg", "ini", "toml", "yml", "yaml", "json", "jsonc", "xml", "sh", "bash", "zsh", "fish",
        "py", "js", "ts", "kt", "kts", "java", "c", "h", "cpp", "rs", "go", "lua", "rb", "pl", "css", "html", "desktop",
        "log", "csv", "service", "rules", "list", "gitignore", "patch", "diff", "vim", "el", "owl",
    )

internal fun isText(
    name: String,
    file: File,
): Boolean {
    val ext = extension(name)
    if (ext in TEXT_EXTENSIONS || mimeOf(name)?.startsWith("text/") == true) return true
    if (ext.isNotEmpty() && !name.startsWith('.')) return false
    if (file.length() > 1 shl 20) return false
    return runCatching { file.inputStream().use { s -> ByteArray(4096).let { b -> val n = s.read(b); n <= 0 || (0 until n).none { b[it] == 0.toByte() } } } }
        .getOrDefault(false)
}
