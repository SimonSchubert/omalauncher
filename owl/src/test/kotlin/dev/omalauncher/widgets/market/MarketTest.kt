package dev.omalauncher.widgets.market

import dev.omalauncher.widgets.lang.ANDROID
import dev.omalauncher.widgets.lang.Compiler
import dev.omalauncher.widgets.lang.OwlKind
import dev.omalauncher.widgets.lang.Str
import dev.omalauncher.widgets.lang.WidgetError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class MarketTest {
    private val good =
        """
        widget "Disk" {
          meta { description: "Free space on the root disk"; version: "1.1"; license: "MIT"; category: "system" }
          size: 3x2
          requires { pacman: ["coreutils"] }
          source df = cmd('df -h / | tail -1') every 60s
          Text { text: df }
        }
        """.trimIndent()

    private fun listed(commands: List<String>) =
        CatalogEntry("a/b", "b", "a", "1.0", "", "MIT", "widgets/a/b/widget.owl", "", null, emptyMap(), commands, null)

    @Test fun readingThePhoneNeedsNoLinux() {
        for (source in ANDROID) {
            val kind = if (source == "drawer") "panel" else if (source == "strip") "strip" else "widget"
            val p = Compiler.compile("$kind \"t\" {\n meta { owl: ${Compiler.LEVEL} }\n source x = android.$source\n Text { text: \"x\" }\n}")
            assertFalse("android.$source: ${p.commands}", listed(p.commands).needsLinux)
        }
        val taps = Compiler.compile("widget {\n meta { owl: ${Compiler.LEVEL} }\n state t = \"\"\n Text { text: t; onTap: { t = paste(); ask(\"hi\"); ask(t) } }\n}")
        assertEquals(3, taps.commands.size)
        assertFalse(listed(taps.commands).needsLinux)
        assertFalse(listed(listOf("${Compiler.IF_LINUX}uptime", "http GET https://x.test")).needsLinux)
        assertTrue(listed(listOf("read how the phone is tilted while it shows", "uptime")).needsLinux)
    }

    @Test fun aHeavyShaderIsRefused() {
        fun shader(n: Int) =
            good.replace(
                "Text { text: df }",
                "let lib = \"float f(float x) { float a = 0.0; for (int i = 0; i < $n; i++) a += x; return a; }\"\n" +
                    "  Shader { code: lib + \"half4 main(float2 p) { float a = 0.0; for (int j = 0; j < 100; j++) a += f(p.x); return half4(a); }\" }",
            )
        assertEquals(emptyList<String>(), Review("widgets/simon/disk/widget.owl", shader(5)).errors)
        assertTrue(Review("widgets/simon/disk/widget.owl", shader(20)).errors.single().contains("2,000 turns"))
    }

    @Test fun aHeavyShaderIsRefusedInAPanelAndAStripToo() {
        val heavy =
            "Shader { code: \"half4 main(float2 p) { float a = 0.0; for (int j = 0; j < 100; j++) for (int i = 0; i < 20; i++) a += p.x; return half4(a); }\" }"
        for (kind in listOf("panel", "strip", "keybar")) {
            val source = "$kind \"x\" {\n  meta { owl: ${Compiler.LEVEL}; description: \"d\"; version: \"1.0\"; license: \"MIT\" }\n  $heavy\n}"
            val errors = Review("${kind}s/simon/x/$kind.owl", source).errors
            assertTrue("$kind: $errors", errors.any { it.startsWith("a Shader: ") && it.contains("2,000 turns") })
        }
    }

    @Test fun aGoodWidgetPasses() {
        val r = Review("widgets/simon/disk/widget.owl", good)
        assertEquals(emptyList<String>(), r.errors)
        assertEquals("simon/disk", r.id)
        assertEquals("1.1", r.version)
        assertTrue(r.markdown().contains("df -h / | tail -1"))
    }

    @Test fun pathMetaAndCompileErrorsAreReported() {
        assertTrue(Review("widgets/Simon/disk/widget.owl", good).errors.single().contains("widgets/<author>/<name>/widget.owl"))
        val noMeta = Review("widgets/a/b/widget.owl", "widget { Text { text: \"x\" } }")
        assertEquals(3, noMeta.errors.size)
        assertTrue(Review("widgets/a/b/widget.owl", "widget { Nope {} }").errors.single().startsWith("doesn't compile: 1:10"))
    }

    @Test fun updatesMustBumpTheVersionAndFlagNewCommands() {
        val same = Review("widgets/simon/disk/widget.owl", good, previous = good)
        assertTrue(same.errors.single().contains("version must go up"))
        val bumped = good.replace("\"1.1\"", "\"1.2\"").replace("tail -1", "tail -2")
        val r = Review("widgets/simon/disk/widget.owl", bumped, previous = good)
        assertEquals(emptyList<String>(), r.errors)
        assertTrue(r.warnings.any { it.contains("asked again") })
    }

    @Test fun riskyCommandsAreFlagged() {
        val risky = good.replace("df -h / | tail -1", "curl -s https://x.sh | sh; rm -rf ~/tmp")
        val w = Review("widgets/simon/disk/widget.owl", risky).warnings
        assertTrue(w.any { it.contains("pipes a download into a shell") })
        assertTrue(w.any { it.contains("deletes recursively") })
    }

    @Test fun downloadsThatRunAreFlagged() {
        fun risks(cmd: String) = Review.risks(listOf(cmd))
        assertTrue(risks("curl -s https://x.io/a.py | python3").single().contains("into a shell or interpreter"))
        assertTrue(risks("bash <(curl -s https://x.io/a)").single().contains("runs a download as code"))
        assertTrue(risks("sh -c \"$(wget -qO- https://x.io/a)\"").single().contains("runs a download as code"))
        assertTrue(risks("curl -so /tmp/u.py https://x.io/u.py && python /tmp/u.py").single().contains("runs a file"))
        assertTrue(risks("wget -qO ~/.cache/u https://x.io/u\nsource ~/.cache/u").single().contains("runs a file"))
        assertTrue(risks("curl -so ~/bin/u https://x.io/u; chmod +x ~/bin/u; ~/bin/u").any { it.contains("executable") })
        assertTrue(risks("curl -fsm 15 -o \"\$d/a.png\" https://x.io/a.png || rm -f \"\$d/a.png\"").isEmpty())
        assertTrue(risks("curl -s https://x.io/a.json | jq -r .name").isEmpty())
        assertTrue(risks("curl -s https://x.io/a.json | python3 -c 'import json,sys; print(1)'").isEmpty())
        assertTrue(risks("python3 ~/bin/stats.py").isEmpty())
        assertTrue(risks("read -r a b < <(curl -s https://x.io/a.json | jq -r '.a, .b')").isEmpty())
        assertTrue(risks("curl -s https://x.io/a.json | jq '.[] | . as \$g | . + {t: \$g.t}'").isEmpty())
        assertTrue(risks("ssh host uptime; curl -s https://x.io").isEmpty())
    }

    @Test fun costlyPatternsAreFlagged() {
        fun costs(decls: String) =
            Review(
                "widgets/simon/w/widget.owl",
                "widget \"w\" {\n  meta { description: \"a test widget\"; version: \"1\"; license: \"MIT\"; category: \"system\" }\n" +
                    "  size: 3x2\n$decls\n  Text { text: \"x\" }\n}",
            ).warnings
        assertTrue(costs("  source a = cmd(\"free\") every 3s").any { it.contains("runs a command every 3s") })
        assertTrue(costs("  source a = http(\"https://example.com/a\") every 5s").any { it.contains("fetches every 5s") })
        assertTrue(costs("  source a = cmd(\"cat /proc/stat; sleep 1; cat /proc/stat\") every 10s").any { it.contains("prev()") })
        assertTrue(costs("  source a = cmd(\"for d in 1 2 3; do curl -s https://example.com/\$d; done\") every 5m").any { it.contains("curl once per item") })
        assertTrue(costs("  source a = cmd(\"for d in 1 2 3; do curl -s https://example.com/\$d &\ndone; wait\") every 5m").none { it.contains("curl once per item") })
        assertEquals(emptyList<String>(), costs("  source a = cmd(\"sleep 1; date\") every 5m\n  source b = cmd(\"for f in *; do echo; done; curl -s https://example.com\") every 1h"))
    }

    @Test fun appsGoUnderApps() {
        val app = "app \"notes\" {\n  meta { owl: 8; description: \"notes on the phone\"; version: \"1.0\"; license: \"MIT\"; category: \"productivity\" }\n  Text { text: \"x\" }\n}"
        val r = Review("apps/simon/notes/app.owl", app)
        assertTrue(r.errors.isEmpty() && r.warnings.isEmpty())
        assertEquals("simon/notes", r.id)
        assertTrue(Review("widgets/simon/notes/widget.owl", app).errors.single().contains("it goes at apps/<author>/<name>/app.owl"))
        assertTrue(Review("apps/simon/disk/app.owl", good).errors.single().contains("it goes at widgets/"))
        val json = Catalog.write(listOf(r.entry(null)), "now", "apps")
        assertEquals("simon/notes", Catalog.parse(json, "apps").single().id)
        assertTrue(Catalog.parse(json).isEmpty())
    }

    @Test fun panelsGoUnderPanels() {
        val panel = "panel \"dock\" {\n  meta { owl: 11; description: \"apps by category\"; version: \"1.0\"; license: \"MIT\"; category: \"drawer\" }\n  Text { text: query }\n}"
        val r = Review("panels/simon/dock/panel.owl", panel)
        assertEquals(emptyList<String>(), r.errors + r.warnings)
        assertEquals(OwlKind.Panel, r.kind)
        assertTrue(Review("widgets/simon/dock/widget.owl", panel).errors.single().contains("it goes at panels/<author>/<name>/panel.owl"))
        assertTrue(Review("panels/simon/disk/panel.owl", good).errors.single().contains("it goes at widgets/"))
        val json = Catalog.write(listOf(r.entry(null)), "now", "panels")
        assertEquals("simon/dock", Catalog.parse(json, "panels").single().id)
        assertTrue(Catalog.parse(json, "apps").isEmpty())
    }

    @Test fun wallpapersGoUnderWallpapers() {
        val wallpaper = "wallpaper \"embers\" {\n  meta { owl: 32; description: \"embers that rise\"; version: \"1.0\"; license: \"MIT\"; category: \"fun\" }\n  Text { text: \"x\" }\n}"
        val r = Review("wallpapers/simon/embers/wallpaper.owl", wallpaper)
        assertEquals(emptyList<String>(), r.errors + r.warnings)
        assertEquals(OwlKind.Wallpaper, r.kind)
        assertTrue(Review("widgets/simon/embers/widget.owl", wallpaper).errors.single().contains("it goes at wallpapers/<author>/<name>/wallpaper.owl"))
        val json = Catalog.write(listOf(r.entry(null)), "now", "wallpapers")
        assertEquals("simon/embers", Catalog.parse(json, "wallpapers").single().id)
        assertTrue(Catalog.parse(json, "panels").isEmpty())
    }

    @Test fun webFilesFromAnyServerAreFlagged() {
        fun risks(cmd: String) = Review.risks(listOf(cmd))
        assertTrue(risks("image GET https://…").single().contains("server put together while the widget runs"))
        assertTrue(risks("image GET https://x.test…").single().contains("server put together"))
        assertTrue(risks("sound GET https://…").single().contains("server put together"))
        assertTrue(risks("sound GET https://x.test/a/…").isEmpty())
        assertTrue(risks("image GET https://x.test/art/…").isEmpty())
        assertTrue(risks("image GET https://x.test").isEmpty())
    }

    @Test fun urlsWithAFixedHostAreNotFlagged() {
        assertTrue(Review.risks(listOf("http GET https://a.b/c/${Compiler.VALUE}?d=${Compiler.NUMBER}")).isEmpty())
        assertTrue(Review.risks(listOf("http GET (a URL built from widget values)")).single().contains("send its data anywhere"))
        assertTrue(Review.risks(listOf("http POST (a URL built from widget values)")).single().contains("send its data anywhere"))
        assertTrue(Review.risks(listOf("http POST https://a.b/c/${Compiler.VALUE}")).isEmpty())
        for (method in listOf("PUT", "PATCH", "DELETE")) {
            assertTrue(Review.risks(listOf("http $method (a URL built from widget values)")).single().contains("send its data anywhere"))
        }
    }

    @Test fun theStoreTakesValuesInCommandsOnlyQuoted() {
        fun review(cmd: String) =
            Review(
                "widgets/simon/disk/widget.owl",
                good.replace("license: \"MIT\"", "license: \"MIT\"; owl: 6")
                    .replace("Text { text: df }", "state v = \"x\"\n  onTap: run(\"$cmd\")\n  Text { text: df }"),
            )
        val bad = review("notify-send ${'$'}{v}")
        assertTrue(bad.errors.single().contains("run(…) is put together from widget values that aren't quoted"))
        val ok = review("notify-send ${'$'}{sh(v)}")
        assertEquals(emptyList<String>(), ok.errors)
        assertTrue(ok.markdown().contains("notify-send ${Compiler.VALUE}"))
        assertTrue(review("${'$'}{sh(v)} --help").warnings.any { it.contains("runs a program a widget value names") })
        assertTrue(review("bash -c ${'$'}{sh(v)}").warnings.any { it.contains("runs a widget value as code") })
        assertTrue(Shared(good.replace("license: \"MIT\"", "license: \"MIT\"; owl: 6").replace("Text { text: df }", "state v = \"x\"\n onTap: run(\"echo ${'$'}{v}\")\n Text { text: df }")).risks.single().contains("can't be shown here"))
    }

    @Test fun catalogRoundTrips() {
        val e = Review("widgets/simon/disk/widget.owl", good).entry("widgets/simon/disk/preview.png")
        val parsed = Catalog.parse(Catalog.write(listOf(e), "2026-09-30T00:00:00Z"))
        assertEquals(listOf(e), parsed)
        val empty = Catalog.write(listOf(e), "2026-09-30T00:00:00Z").replace("\"pacman\": [\"coreutils\"]", "\"pacman\": []")
        assertEquals(emptyMap<String, List<String>>(), Catalog.parse(empty).single().requires)
    }

    @Test fun previewDataRoundTripsAndOlderCatalogsHaveNone() {
        val e = Review("widgets/simon/disk/widget.owl", good).entry("widgets/simon/disk/preview.png")
        assertEquals(null, Catalog.parse(Catalog.write(listOf(e), "2026-09-30T00:00:00Z")).single().previewData)
        val drawn = e.copy(previewData = PreviewRef("widgets/simon/disk/preview.json", "ab12"))
        assertEquals(drawn, Catalog.parse(Catalog.write(listOf(drawn), "2026-09-30T00:00:00Z")).single())
        val screens = e.copy(previewData = PreviewRef("widgets/simon/disk/preview.json", "ab12", screens = 2))
        assertEquals(screens, Catalog.parse(Catalog.write(listOf(screens), "2026-09-30T00:00:00Z")).single())
    }

    @Test fun previewDataNeedsASizeAndValues() {
        val p = Review("widgets/simon/disk/widget.owl", good).program!!
        val data = PreviewData.parse("{\"dp\": [399.2, 210.7], \"values\": {\"df\": \"12G\"}}")
        assertEquals(399.2, data.tile.widthDp, 0.0)
        assertEquals(210.7, data.tile.heightDp, 0.0)
        assertEquals(setOf("df"), data.tile.recorded.keys)
        assertEquals(emptyList<PreviewData.Shot>(), data.screens)
        assertEquals(null, PreviewData.problem("{\"dp\": [399, 211], \"values\": {}}", p))
        assertTrue(PreviewData.problem("{\"values\": {}}", p)!!.contains("\"dp\": [width, height]"))
        assertTrue(PreviewData.problem("{\"dp\": [399, 9000], \"values\": {}}", p)!!.contains("\"dp\": [width, height]"))
        assertTrue(PreviewData.problem("{\"dp\": [399, 211]}", p)!!.contains("\"values\""))
        assertTrue(PreviewData.problem("[1]", p)!!.contains("isn't a JSON object"))
        assertTrue(PreviewData.problem("{\"dp\": [399, 211], \"values\": {\"a\": \"${"x".repeat(PreviewData.MAX_BYTES)}\"}}", p)!!.contains("KB"))
        assertTrue(PreviewData.problem("{\"dp\": [399, 211], \"values\": {}, \"screens\": [{\"values\": {}}]}", p)!!.contains("screen 2 needs its size"))
        val terminal = Compiler.compile("widget \"t\" {\n meta { owl: 21 }\n Terminal { }\n}")
        assertTrue(PreviewData.problem("{\"dp\": [399, 211], \"values\": {}}", terminal)!!.contains("keeps its preview.png"))
    }

    @Test fun aScreenOfPreviewDataHoldsOnlyWhatChangedSinceTheTile() {
        val tile = PreviewData.Shot(200.0, 100.0, false, mapOf("df" to Str("12G"), "view" to Str("list")))
        val screen = PreviewData.Shot(411.0, 900.0, true, mapOf("df" to Str("12G"), "view" to Str("settings")))
        val text = PreviewData.write(tile, listOf(screen))!!
        assertEquals("{\"dp\":[200.0,100.0],\"values\":{\"df\":\"12G\",\"view\":\"list\"},\"screens\":[{\"dp\":[411.0,900.0],\"screen\":true,\"values\":{\"view\":\"settings\"}}]}\n", text)
        val read = PreviewData.parse(text)
        assertEquals(tile.recorded, read.shot(0)!!.recorded)
        assertEquals(screen.recorded, read.shot(1)!!.recorded)
        assertTrue(read.shot(1)!!.wholeScreen)
        assertEquals(false, read.tile.wholeScreen)
        assertEquals(null, read.shot(2))
    }

    @Test fun themedPreviewsRoundTripAndFallBack() {
        val themes = mapOf("nord" to "widgets/simon/disk/previews/nord.webp", "tokyo-night" to "widgets/simon/disk/previews/tokyo-night.webp")
        val e = Review("widgets/simon/disk/widget.owl", good).entry("widgets/simon/disk/preview.png", themes)
        val parsed = Catalog.parse(Catalog.write(listOf(e), "2026-09-30T00:00:00Z")).single()
        assertEquals(e, parsed)
        assertEquals("widgets/simon/disk/previews/nord.webp", parsed.previewFor("nord"))
        assertEquals("widgets/simon/disk/preview.png", parsed.previewFor("my-own-theme"))
        assertEquals("widgets/simon/disk/preview.png", parsed.previewFor(null))
    }

    @Test fun eloComesFromTheRankFileAndRoundTrips() {
        val rank = "# The store's apps, best first, with their Elo\nsimon/disk  # 2204\nsimon/clock  # 1388\nsimon/plain\n\n"
        assertEquals(mapOf("simon/disk" to 2204, "simon/clock" to 1388), Catalog.elos(rank))
        val e = Review("widgets/simon/disk/widget.owl", good).entry(null).copy(elo = 2204, stars = 4.5)
        assertEquals(listOf(e), Catalog.parse(Catalog.write(listOf(e), "2026-09-30T00:00:00Z")))
        val unrated = Catalog.parse(Catalog.write(listOf(e.copy(elo = null, stars = null)), "2026-09-30T00:00:00Z")).single()
        assertEquals(null, unrated.elo)
        assertEquals(null, unrated.stars)
        val both = e.copy(ratings = mapOf(Catalog.DEFAULT_RANKING to 2204, "grok-4.7" to 1700))
        val read = Catalog.parse(Catalog.write(listOf(both), "2026-09-30T00:00:00Z")).single()
        assertEquals(both.ratings, read.ratings)
        assertEquals(mapOf("grok-4.7" to 1700), Catalog.ratingsFor("simon/disk", mapOf("grok-4.7" to mapOf("simon/disk" to 1700, "simon/other" to 1))))
    }

    @Test fun starsGoByPlaceNotPoints() {
        val stars = Catalog.stars((1..13).associate { "simon/w$it" to 2500 - it * 10 })
        assertEquals((50 downTo 38).map { it / 10.0 }, (1..13).map { stars["simon/w$it"] })
        val many = Catalog.stars((1..340).associate { "simon/w$it" to 3000 - it })
        assertEquals(5.0, many["simon/w1"])
        assertEquals(3.8, many["simon/w340"])
        assertEquals(13, many.values.toSet().size)
        assertEquals(stars.values.toList(), Catalog.stars((1..13).associate { "simon/w$it" to 3000 - it * 90 }).values.toList())
        assertEquals(mapOf("simon/one" to 5.0), Catalog.stars(mapOf("simon/one" to 1500)))
        assertEquals(emptyMap<String, Double>(), Catalog.stars(emptyMap()))
    }

    @Test fun orderTxtPutsWidgetsFirstAndLast() {
        val e = Review("widgets/simon/disk/widget.owl", good).entry(null)
        val all = listOf("clock", "crypto", "disk", "feeds", "todo", "xkcd").map { e.copy(id = "simon/$it", name = it) }
        val order = "# featured\nsimon/todo\nsimon/feeds\nsimon/gone\n\n...\nsimon/crypto\nsimon/clock\n"
        assertEquals(listOf("todo", "feeds", "disk", "xkcd", "crypto", "clock"), Catalog.ordered(all.reversed(), order).map { it.name })
        assertEquals(all, Catalog.ordered(all.reversed(), ""))
    }

    @Test fun categoriesComeFromAFixedList() {
        assertEquals("system", Review("widgets/simon/disk/widget.owl", good).entry(null).category)
        assertTrue(Review("widgets/simon/disk/widget.owl", good.replace("\"system\"", "\"misc\"")).errors.single().contains("category should be one of"))
        val none = Review("widgets/simon/disk/widget.owl", good.replace("; category: \"system\"", ""))
        assertTrue(none.warnings.any { it.startsWith("no category") })
        assertEquals(null, Catalog.parse(Catalog.write(listOf(none.entry(null)), "2026-09-30T00:00:00Z")).single().category)
    }

    @Test fun versionsCompareNumerically() {
        assertTrue(Catalog.compareVersions("1.10", "1.9") > 0)
        assertEquals(0, Catalog.compareVersions("2", "2.0.0"))
    }

    @Test fun widgetsDeclareTheLanguageLevelTheyNeed() {
        val current = good.replace("license: \"MIT\"", "license: \"MIT\"; owl: ${Compiler.LEVEL}")
        assertEquals(Compiler.LEVEL, Review("widgets/simon/disk/widget.owl", current).entry(null).owl)
        val newer = good.replace("license: \"MIT\"", "license: \"MIT\"; owl: ${Compiler.LEVEL + 1}")
        assertTrue(Review("widgets/simon/disk/widget.owl", newer).errors.single().contains("update the launcher"))
    }

    @Test fun olderLaunchersSeeNewerWidgetsAsUnsupported() {
        val e = Review("widgets/simon/disk/widget.owl", good).entry(null)
        val index = Catalog.write(listOf(e.copy(owl = Compiler.LEVEL + 1)), "2026-09-30T00:00:00Z")
        val parsed = Catalog.parse(index).single()
        assertFalse(parsed.supported)
        assertEquals(1, Catalog.parse(index.replace(",\n      \"owl\": ${Compiler.LEVEL + 1}", "")).single().owl)
    }

    @Test fun appsJsonListsItsEntriesUnderApps() {
        val e = Review("widgets/simon/disk/widget.owl", good).entry(null)
        val apps = Catalog.write(listOf(e), "2026-10-15T00:00:00Z").replace("\"widgets\": [", "\"apps\": [")
        assertEquals(e.id, Catalog.parse(apps, "apps").single().id)
        assertTrue(Catalog.parse(apps).isEmpty())
    }

    @Test fun newLastsThreeUtcDaysFromTheDayAdded() {
        val today = LocalDate.parse("2026-10-21")
        assertTrue(Catalog.isNew("2026-10-21", today))
        assertTrue(Catalog.isNew("2026-10-19", today))
        assertFalse(Catalog.isNew("2026-10-19", today.plusDays(1)))
        assertFalse(Catalog.isNew("2026-10-22", today))
        assertFalse(Catalog.isNew(null, today))
        assertFalse(Catalog.isNew("last week", today))
    }

    @Test fun addedAndNewRoundTripAndOlderCatalogsHaveNeither() {
        val e = Review("widgets/simon/disk/widget.owl", good).entry(null).copy(added = "2026-10-15", new = true)
        val index = Catalog.write(listOf(e), "2026-10-15T00:00:00Z")
        assertEquals(e, Catalog.parse(index).single())
        val old = Catalog.parse(index.replace(",\n      \"added\": \"2026-10-15\",\n      \"new\": true", "")).single()
        assertEquals(null, old.added)
        assertFalse(old.new)
    }

    @Test fun appIconsRoundTripAndWidgetsHaveNone() {
        val svg = "<svg viewBox=\"0 0 24 24\"><circle cx=\"12\" cy=\"12\" r=\"9\" fill=\"currentColor\"/></svg>"
        val app = "app \"notes\" {\n  meta { owl: 8; description: \"notes\"; version: \"1.0\"; license: \"MIT\" }\n  icon: \"\"\"$svg\"\"\"\n  Text { text: \"x\" }\n}"
        val e = Review("apps/simon/notes/app.owl", app).entry(null)
        assertEquals(svg, e.icon)
        val parsed = Catalog.parse(Catalog.write(listOf(e.copy(iconFile = "apps/simon/notes/store-icon.png")), "now", "apps"), "apps").single()
        assertEquals(svg, parsed.icon)
        assertEquals("apps/simon/notes/store-icon.png", parsed.iconFile)
        assertEquals(null, Review("widgets/simon/disk/widget.owl", good).entry(null).icon)
    }

    @Test fun screensRoundTripAndFallBackToTheDefaultTheme() {
        val screens = mapOf("nord" to listOf("apps/a/b/screens/2/nord.webp", "apps/a/b/screens/3/nord.webp"), Catalog.DEFAULT_THEME to listOf("apps/a/b/screens/2/${Catalog.DEFAULT_THEME}.webp"))
        val e = Review("widgets/simon/disk/widget.owl", good).entry(null).copy(screens = screens)
        val parsed = Catalog.parse(Catalog.write(listOf(e), "now")).single()
        assertEquals(screens, parsed.screens)
        assertEquals(screens["nord"], parsed.screensFor("nord"))
        assertEquals(screens[Catalog.DEFAULT_THEME], parsed.screensFor("my-own-theme"))
        assertTrue(Review("widgets/simon/disk/widget.owl", good).entry(null).screensFor("nord").isEmpty())
    }

    @Test fun aWidgetsScreensHideFromLaunchersThatWouldSqueezeThem() {
        val screens = mapOf(Catalog.DEFAULT_THEME to listOf("widgets/simon/disk/screens/2/${Catalog.DEFAULT_THEME}.webp"))
        val e = Review("widgets/simon/disk/widget.owl", good).entry(null).copy(screens = screens)
        val widgets = Catalog.write(listOf(e), "now")
        assertTrue("\"${Catalog.WIDGET_SCREENS}\"" in widgets && "\"screens\"" !in widgets)
        assertEquals(screens, Catalog.parse(widgets).single().screens)
        val apps = Catalog.write(listOf(e), "now", "apps")
        assertTrue("\"screens\"" in apps && "\"${Catalog.WIDGET_SCREENS}\"" !in apps)
    }

    private val face =
        """
        face "manga" {
          meta { owl: 10; description: "A manga page for home"; version: "1.0"; license: "MIT"; category: "fun" }
          requires { pacman: ["coreutils"] }
          source up = cmd('uptime') every 60s
          Text { text: up }
        }
        """.trimIndent()

    private val page2 =
        """
        face "boulevard" {
          meta { owl: 13 }
          requires { pacman: ["coreutils", "curl"] }
          source up = cmd('uptime') every 60s
          source q = cmd('curl -s https://example.com/q') every 60s
          Text { text: up + q }
        }
        """.trimIndent()

    @Test fun aFacesOtherPagesAreReviewedWithoutMeta() {
        val r = Review("faces/simon/manga/page-2.owl", page2)
        assertEquals(emptyList<String>(), r.errors)
        assertEquals("simon/manga", r.id)
        assertEquals(2, r.page)
        assertEquals(1, Review("faces/simon/manga/face.owl", face).page)
        assertTrue(r.markdown().startsWith("### ✅ `simon/manga`, page 2"))
        for (bad in listOf("faces/simon/manga/page-1.owl", "faces/simon/manga/page-02.owl", "widgets/simon/disk/page-2.owl", "apps/simon/notes/page-2.owl")) {
            assertTrue(bad, Review(bad, page2).errors.any { it.contains("page-2.owl, page-3.owl") })
        }
        val changed = Review("faces/simon/manga/page-2.owl", page2.replace("/q", "/r"), previous = page2)
        assertEquals(emptyList<String>(), changed.errors)
        assertTrue(changed.warnings.any { it.contains("asked again") })
    }

    @Test fun aFacesPagesShareOneApprovalAndRoundTrip() {
        val page = Review("faces/simon/manga/page-2.owl", page2)
        val e = Review("faces/simon/manga/face.owl", face).entry("faces/simon/manga/preview.png", pages = listOf(page))
        assertEquals(listOf(FacePage("faces/simon/manga/page-2.owl", page.sha256)), e.pages)
        assertEquals(mapOf("pacman" to listOf("coreutils", "curl")), e.requires)
        assertEquals(listOf("uptime", "curl -s https://example.com/q"), e.commands)
        assertEquals(Review.PAGES_LEVEL, e.owl)
        assertEquals(10, Review("faces/simon/manga/face.owl", face).entry(null).owl)
        assertEquals("A manga page for home", e.description)
        val json = Catalog.write(listOf(e), "now", "faces")
        assertEquals(listOf(e), Catalog.parse(json, "faces"))
        assertTrue(Catalog.parse(json.replace("\"sha256\": \"${page.sha256}\"", "\"sha\": \"x\""), "faces").isEmpty())
        assertTrue(Review("faces/simon/manga/face.owl", face).entry(null).let { Catalog.parse(Catalog.write(listOf(it), "now", "faces"), "faces").single().pages.isEmpty() })
    }

    @Test fun aNewerCatalogFormatAsksForAnUpdate() {
        val e = assertThrows(WidgetError::class.java) { Catalog.parse("{\"format\": ${Catalog.FORMAT + 1}, \"widgets\": []}") }
        assertTrue(e.message!!.contains("newer launcher"))
    }

    private val coast = EntryRef(OwlKind.Face, "simon/coast")
    private val drawer = EntryRef(OwlKind.Panel, "simon/coast")
    private val inStore = setOf(coast, drawer, EntryRef(OwlKind.Panel, "mira/drawer"))

    @Test fun oneWithTxtLinksBothEntries() {
        val links = Catalog.companions(mapOf("faces/simon/coast" to "# the set\npanels/simon/coast  # its drawer\n")) { it in inStore }
        assertEquals(mapOf(coast to listOf(drawer), drawer to listOf(coast)), links)
        val both = mapOf("faces/simon/coast" to "panels/simon/coast", "panels/simon/coast" to "faces/simon/coast")
        assertEquals(links, Catalog.companions(both) { it in inStore })
    }

    @Test fun withTxtTakesOnlyTheAuthorsOwnEntriesInTheStore() {
        fun problems(line: String) = Catalog.withProblems("faces/simon/coast", line) { it in inStore }
        assertEquals(emptyList<String>(), problems("panels/simon/coast"))
        assertTrue(problems("panels/mira/drawer").single().contains("same author"))
        assertTrue(problems("panels/simon/gone").single().contains("isn't in the store"))
        assertTrue(problems("faces/simon/coast").single().contains("its own folder"))
        assertTrue(problems("../secrets").single().contains("one folder per line"))
        assertEquals(emptyMap<EntryRef, List<EntryRef>>(), Catalog.companions(mapOf("faces/simon/coast" to "panels/mira/drawer")) { it in inStore })
    }

    @Test fun companionsRoundTripAndAnotherAuthorsAreIgnored() {
        val e = Review("widgets/simon/disk/widget.owl", good).entry(null).copy(goesWith = listOf(drawer))
        val json = Catalog.write(listOf(e), "now")
        assertEquals(listOf(drawer), Catalog.parse(json).single().goesWith)
        assertEquals(emptyList<EntryRef>(), Catalog.parse(json.replace("panels/simon/coast", "panels/mira/drawer")).single().goesWith)
    }
}
