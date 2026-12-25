package dev.omalauncher.pp.widgets.market

import dev.omalauncher.pp.widgets.lang.sha256Hex
import dev.omalauncher.pp.widgets.lang.CompileError
import dev.omalauncher.pp.widgets.lang.Global
import dev.omalauncher.pp.widgets.lang.Compiler
import dev.omalauncher.pp.widgets.lang.OwlKind
import dev.omalauncher.pp.widgets.lang.Program
import dev.omalauncher.pp.widgets.lang.Source
import dev.omalauncher.pp.widgets.lang.ShaderCost

class Review(
    val path: String,
    val text: String,
    val previous: String? = null,
) {
    val errors = ArrayList<String>()
    val warnings = ArrayList<String>()
    var program: Program? = null
        private set
    var author = ""
        private set
    var name = ""
        private set

    var page = 1
        private set

    val kind get() = OwlKind.entries.firstOrNull { path.startsWith(it.word + "s/") } ?: OwlKind.Widget

    val id get() = "$author/$name"
    val version get() = Catalog.metaText(program?.meta?.get("version")).orEmpty()
    val sha256 get() = sha256Hex(text.toByteArray())

    init {
        run()
    }

    private fun run() {
        // Both name the author and the name as groups 2 and 3; a page's number is PAGE's group 4.
        val m = PATH.matchEntire(path) ?: PAGE.matchEntire(path)
        if (m == null) {
            errors += "widgets go at widgets/<author>/<name>/widget.owl, faces at faces/<author>/<name>/face.owl, apps at apps/<author>/<name>/app.owl, " +
                "panels at panels/<author>/<name>/panel.owl and animated wallpapers at wallpapers/<author>/<name>/wallpaper.owl, " +
                "in lowercase letters, digits and dashes (got $path); a face's other pages go beside it as page-2.owl, page-3.owl, …"
        } else {
            author = m.groupValues[2]
            name = m.groupValues[3]
            page = m.groupValues.getOrNull(4)?.toIntOrNull() ?: 1
        }
        val size = text.toByteArray(Charsets.UTF_8).size
        if (size > MAX_BYTES) errors += "the file is ${size / 1024} KB; the limit is ${MAX_BYTES / 1024} KB"
        val p =
            try {
                Compiler.compile(text)
            } catch (e: CompileError) {
                errors += "doesn't compile: " + Source(text).format(e)
                return
            } catch (e: RuntimeException) {
                errors += "doesn't compile: $e"
                return
            }
        program = p
        if (p.kind != kind) errors += "this is ${if (p.kind == OwlKind.App) "an app" else "a ${p.kind.word}"}: it goes at ${p.kind.word}s/<author>/<name>/${p.kind.word}.owl"
        val meta = p.meta
        val version = Catalog.metaText(meta["version"])
        if (page == 1) {
            val description = Catalog.metaText(meta["description"])
            when {
                description == null -> errors += "meta needs a description: meta { description: \"what it shows\" }"
                description.length !in 10..200 -> errors += "the description should be 10-200 characters"
            }
            if (version == null || !VERSION.matches(version)) errors += "meta needs a version like 1 or \"1.2.0\""
            if (Catalog.metaText(meta["license"]).isNullOrBlank()) errors += "meta needs a license, e.g. license: \"MIT\""
            when (val category = Catalog.metaText(meta["category"])) {
                null -> warnings += "no category: the store lists it under \"other\" (meta { category: \"news\" })"
                !in Catalog.CATEGORIES -> errors += "category should be one of ${Catalog.CATEGORIES.joinToString(", ")} (got \"$category\")"
            }
        }
        if (p.size == null && p.kind == OwlKind.Widget) warnings += "no size: set size: 3x2 so it's placed at the size you designed it for"
        val unquoted = p.commands.filter { UNQUOTED.containsMatchIn(it) }
        for (c in unquoted) {
            errors += "${c.removeSuffix(" built from widget values")} is put together from widget values that aren't quoted: " +
                "write each one as ${'$'}{sh(value)}, outside any quotes, so it stays one word and can't run as code " +
                "(run(\"notify-send ${'$'}{sh(title)}\"), not '${'$'}{title}' or \"${'$'}{sh(title)}\"). " +
                "Other functions go inside it, ${'$'}{sh(upper(title))}, and a heredoc (<<) can't take values. " +
                "See \"Values in commands\" in the widgets docs (docs/declarations.md)"
        }
        warnings += risks(p.commands - unquoted.toSet())
        // A heavy shader hangs the GPU whenever its page shows.
        for (code in p.shaders.filterNotNull().distinct()) ShaderCost.problem(code)?.let { errors += "a Shader: $it" }
        warnings += costs(p)

        // A later page has no version of its own: changing it needs face.owl's to go up, which the CLI checks.
        val before = previous
        if (before != null) {
            val old = runCatching { Compiler.compile(before) }.getOrNull()
            val oldVersion = Catalog.metaText(old?.meta?.get("version"))
            if (page == 1 && version != null && oldVersion != null && Catalog.compareVersions(version, oldVersion) <= 0) {
                errors += "this changes an existing widget, so its version must go up (main has $oldVersion)"
            }
            if (old != null && (old.commands != p.commands || old.requires != p.requires)) {
                warnings += "the commands or packages changed since the last version: installed users will be asked again"
            }
        }
    }

    fun entry(
        preview: String?,
        themePreviews: Map<String, String> = emptyMap(),
        iconFile: String? = null,
        pages: List<Review> = emptyList(),
    ): CatalogEntry {
        val p = program!!
        val all = listOf(p) + pages.map { it.program!! }
        return CatalogEntry(
            id = id,
            name = p.name,
            author = author,
            version = version,
            description = Catalog.metaText(p.meta["description"]).orEmpty(),
            license = Catalog.metaText(p.meta["license"]).orEmpty(),
            path = path,
            sha256 = sha256,
            size = p.size,
            requires = all.flatMap { it.requires.entries }.groupBy({ it.key }, { it.value }).mapValues { (_, l) -> l.flatten().distinct() },
            commands = all.flatMap { it.commands }.distinct(),
            preview = preview,
            // Launchers from before pages would install page 1 alone: a face with more needs one that knows them.
            owl = all.maxOf { it.level }.let { if (pages.isEmpty()) it else maxOf(it, PAGES_LEVEL) },
            category = Catalog.metaText(p.meta["category"]),
            themePreviews = themePreviews,
            icon = p.icon,
            iconFile = iconFile,
            pages = pages.map { FacePage(it.path, it.sha256) },
        )
    }

    fun markdown(): String {
        val p = program
        val sb = StringBuilder()
        sb.append("### ${if (errors.isEmpty()) "✅" else "❌"} `$id`${if (page > 1) ", page $page" else ""}")
        if (p != null) sb.append(" — ${p.name} ${version.ifEmpty { "?" }}")
        sb.append("\n\n")
        for (e in errors) sb.append("- ❌ ${e.replace("\n", "\n  ")}\n")
        for (w in warnings) sb.append("- ⚠️ $w\n")
        if (p != null) {
            Catalog.metaText(p.meta["description"])?.let { sb.append("\n> $it\n") }
            sb.append("\n**Packages:** ")
            sb.append(if (p.requires.isEmpty()) "none" else p.requires.entries.joinToString("; ") { (m, l) -> "$m: ${l.joinToString(", ")}" })
            sb.append("\n\n**Programs it runs:** ${p.programs.joinToString(", ").ifEmpty { "none" }}\n")
            sb.append("\n**Commands** (${p.commands.size}):\n")
            for (c in p.commands) sb.append("\n```sh\n${c.trimEnd()}\n```\n")
        }
        return sb.toString()
    }

    companion object {
        const val MAX_BYTES = 1536 * 1024
        val PATH = Regex("""(widget|face|app|panel|wallpaper)s/([a-z0-9][a-z0-9-]{0,38})/([a-z0-9][a-z0-9-]{0,38})/\1\.owl""")
        const val PAGES_LEVEL = 14

        val PAGE = Regex("""(face)s/([a-z0-9][a-z0-9-]{0,38})/([a-z0-9][a-z0-9-]{0,38})/page-([2-9]|[1-9][0-9])\.owl""")
        private val VERSION = Regex("""\d+(\.\d+){0,2}""")

        fun risks(commands: List<String>): List<String> =
            commands.flatMap { cmd -> RISKS.filter { (pattern, _) -> pattern.containsMatchIn(cmd) }.map { (_, why) -> "command $why: ${cmd.lines().first().take(80)}" } }

        fun costs(p: Program): List<String> {
            val out = ArrayList<String>()
            for (g in p.globals) {
                if (g !is Global.Source) continue
                val every = "every ${g.every.toInt()}s"
                val cmd = g.arg?.const?.toString()
                when {
                    g.kind == "cmd" && g.every <= 5 -> out += "source ${g.name} runs a command $every, which costs battery while its page shows: does it need to be that often?"
                    g.kind == "http" && g.every <= 10 -> out += "source ${g.name} fetches $every, which costs battery and data while its page shows: does it need to be that often?"
                }
                if (g.kind == "cmd" && g.every <= 30 && cmd != null && SLEEP.containsMatchIn(cmd)) {
                    out += "source ${g.name} sleeps while it runs $every, holding one of the few shells all widgets share: " +
                        "sample once per run and compare with the last one through prev() instead"
                }
            }
            for (c in p.commands) {
                if (LOOP.findAll(c).any { CURL_OUT.containsMatchIn(it.value) && !BREAK.containsMatchIn(it.value) && !BACKGROUND.containsMatchIn(it.value) }) {
                    out += "command runs curl once per item in a loop, one after another: give one curl all the URLs, or use an http() source: ${c.lines().first().take(80)}"
                }
            }
            return out
        }

        private val SLEEP = Regex("""\bsleep\s+[0-9.]+""")
        private val LOOP = Regex("""\b(for|while)\b[^\n]*?\bdo\b(?:(?!\bdone\b)[\s\S])*""")

        private val CURL_OUT = Regex("""\bcurl\b(?![^\n|;]*(\s-[a-zA-Z]*[oO]\b|--output|--remote-name))""")
        private val BREAK = Regex("""\bbreak\b""")
        private val BACKGROUND = Regex("""&\s*$""", RegexOption.MULTILINE)

        private val IF_LINUX = Regex.escape(Compiler.IF_LINUX)

        /** What the compiler lists for a command that isn't fixed text and doesn't quote its values (Compiler's `listCommand`). */
        private val UNQUOTED = Regex("""(\(…\)|^Terminal command) built from widget values$""")

        private const val INTERPRETERS = "(ba|z|da|fi)?sh|python3?|node|perl|ruby|php|lua|bun|deno|tclsh|awk -f"

        val RISKS =
            listOf(
                Regex("""(curl|wget)[^|\n]*\|\s*($INTERPRETERS)\b(?!\s+-c\b)""") to "pipes a download into a shell or interpreter",
                Regex("""\b($INTERPRETERS|source)\s+<\(\s*(curl|wget)\b|-c\s+["']?\$\(\s*(curl|wget)\b""") to "runs a download as code",
                Regex("""(?s)\b(curl|wget)\b.*(^|[\s;&|(])($INTERPRETERS|source)\s+[^-\s<]""", RegexOption.MULTILINE) to "downloads something and runs a file",
                Regex("""(?s)\b(curl|wget)\b.*\bchmod\s+(-\S+\s+)*([ugoa]*\+[rws]*x|[0-7]*[1357][0-7]{2}\b)""") to "downloads something and makes a file executable",
                Regex("""\brm\s+-[a-zA-Z]*r[a-zA-Z]*f|\brm\s+-[a-zA-Z]*f[a-zA-Z]*r""") to "deletes recursively",
                Regex("""\bsudo\b|\bsu\s""") to "asks for root",
                Regex("""\bbase64\s+(-d|--decode)""") to "decodes base64 (hidden code?)",
                Regex("""\beval\b""") to "uses eval",
                Regex("""\b(dd|mkfs|shred)\b""") to "writes raw disks or destroys data",
                Regex("""chmod\s+(-R\s+)?[0-7]*7[0-7]{2}\b|chmod\s+\+s""") to "loosens permissions",
                Regex(""">\s*~?/?\.(bashrc|profile|zshrc|ssh)""") to "writes shell or ssh config",
                Regex("""\b(nc|ncat|socat)\b.*-e\b""") to "may open a remote shell",
                Regex("""^($IF_LINUX)?read file .*(/\.ssh|/\.gnupg|/\.aws|\.netrc|/\.config/gh|token|secret|passw)""", RegexOption.IGNORE_CASE) to "reads a private file",
                UNQUOTED to "is put together while the widget runs, so what it runs can't be shown here",
                // Compiler's line for ask(...) with text that isn't fixed.
                Regex("""\bask the agent something built from widget values$""") to "gives the agent text made while the widget runs, which could come from the web",
                Regex("""(^|[;&|(`\n]|\$\()\s*${Compiler.VALUE}""") to "runs a program a widget value names",
                Regex("""\b(eval|source|$INTERPRETERS)\s+(-\S+\s+)*${Compiler.VALUE}""") to "runs a widget value as code",
                Regex("""^http GET \(a URL built from widget values\)$""") to "fetches a URL put together while the widget runs, which can send its data anywhere",
                Regex("""^http (POST|PUT|PATCH|DELETE) \(a URL built from widget values\)$""") to "sends to a URL put together while the widget runs, which can send its data anywhere",
                // Compiler's webFile line for a URL whose host comes from widget values.
                Regex("""^(image|sound|font) GET https://[^/\s]*…$""") to "loads a file from a server put together while the widget runs, which can send its data anywhere",
                Regex("""^($IF_LINUX)?read file \(a path built from widget values\)$""") to "reads a file whose path is put together while the widget runs",
                // Linux sees the phone's storage there (PhoneStorage).
                Regex("""(^|[\s"'=:(])(/sdcard|/storage/emulated)(/|\b)""") to "reaches the phone's own files (photos, downloads); check nothing sends them elsewhere",
                Regex("""^read the phone's approximate location""") to "knows roughly where the phone is; check where it sends that",
                Regex("""^read how many steps you walked""") to "knows how much you walk each day; check where it sends that",
                Regex("""^read events in the phone's calendars""") to "sees calendar event titles, times and locations; check nothing sends them elsewhere",
                Regex("""^read the phone's calls and contacts""") to "sees who you called and were called by, and your contacts; check nothing sends them elsewhere",
                Regex("""^place phone calls""") to "places phone calls as you; check which numbers it calls and when",
                Regex("""^delete calls from the call log""") to "deletes calls from the phone's call log; check it deletes only the one you swiped or tapped",
                Regex("""^read your text messages""") to "sees your text messages, login codes too; check nothing sends them elsewhere",
                Regex("""^send text messages""") to "sends text messages as you, which can cost money; check which numbers it texts and what it says",
                Regex("""^read the clipboard""") to "reads what you copied (passwords, codes) when you tap; check nothing sends it elsewhere",
                Regex("""^read and change the AirPods""") to "reads and changes the AirPods connected to the phone; check where it sends what it reads",
                Regex("""^read Android notifications""") to "sees every notification on the phone; check nothing sends them anywhere",
                Regex("""^reply to notifications as you""") to "sends messages as you through other apps; check when it replies and what it says",
                Regex("""^press the buttons on notifications""") to "presses buttons on other apps' notifications (delete, archive, call back); check which and when",
                // The compiler's lines for intent(...) and broadcast(...) (Compiler's `intentLine`).
                Regex("""^(start activity|send broadcast) (\S*${Compiler.VALUE}|\S+ to \S*${Compiler.VALUE})""") to "reaches an app or an action a widget value names, which can't be shown here",
                Regex("""^send broadcast \S+ to any app""") to "sends a broadcast every app on the phone can hear; check nothing private goes in its extras",
            )
    }
}
