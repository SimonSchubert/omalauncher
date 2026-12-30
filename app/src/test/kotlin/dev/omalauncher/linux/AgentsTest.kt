package dev.omalauncher.linux

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class AgentsTest {
    @Test fun everyAgentHasAWindowAlias() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val aliases = Regex("""<activity-alias(.*?)/>""", RegexOption.DOT_MATCHES_ALL).findAll(manifest).map { it.groupValues[1] }.toList()
        for (agent in AGENTS) {
            val alias = aliases.firstOrNull { "android:name=\".${agent.windowAlias}\"" in it }
            assertTrue("${agent.bin}: no .${agent.windowAlias} in the manifest", alias != null)
            assertTrue("${agent.bin}: not labelled \"${agent.name}\"", "android:label=\"${agent.name}\"" in alias!!)
            assertTrue("${agent.bin}: no logo", "android:icon=\"@drawable/agent_${agent.bin.replace('-', '_')}\"" in alias)
        }
    }

    @Test fun copilotReceivesAnInteractivePromptAsOneLiteralArgument() {
        val prompt = "Explain \"it's quoted\"; \$(exit 17)\nand keep \$HOME literal."
        val script = """
            set -- ${agentInvocation("copilot", prompt)}
            test "${'$'}#" -eq 3 &&
            test "${'$'}1" = copilot &&
            test "${'$'}2" = -i &&
            test "${'$'}3" = "${'$'}EXPECTED_PROMPT"
        """.trimIndent()
        val process = ProcessBuilder("sh", "-c", script)
            .redirectErrorStream(true)
            .apply { environment()["EXPECTED_PROMPT"] = prompt }
            .start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        assertEquals(output, 0, process.waitFor())
    }

    /** claude --settings=... would run its hooks. */
    @Test fun aPromptStartingWithADashIsNoOption() {
        val script = """
            set -- ${agentInvocation("claude", "--settings={}")}
            test "${'$'}#" -eq 2 &&
            test "${'$'}2" = " --settings={}"
        """.trimIndent()
        val process = ProcessBuilder("sh", "-c", script).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        assertEquals(output, 0, process.waitFor())
    }

    @Test fun pruneDeletesPrunableVersionsItself() {
        val dir = createTempDirectory("prune").toFile()
        val old = File(dir, "mise/installs/opencode/2.1.0").apply { mkdirs() }
        val kept = File(dir, "mise/installs/opencode/2.1.2").apply { mkdirs() }
        val outside = File(dir, "elsewhere").apply { mkdirs() }
        val stub = File(dir, "bin/mise").apply { parentFile.mkdirs() }
        stub.writeText(
            """
            #!/bin/sh
            if [ "${'$'}1" = ls ]; then
              printf '{\n  "opencode": [\n    {\n      "version": "2.1.0",\n      "install_path": "%s",\n      "installed": true\n    },\n' "${old.path}"
              printf '    {\n      "install_path": "%s"\n    }\n  ]\n}\n' "${outside.path}"
            else
              echo "${'$'}*" >"${dir.path}/pruned"
            fi
            """.trimIndent(),
        )
        stub.setExecutable(true)
        val process = ProcessBuilder("sh", "-c", MISE_PRUNE).redirectErrorStream(true)
        process.environment()["PATH"] = "${stub.parent}:${System.getenv("PATH")}"
        val p = process.start()
        val output = p.inputStream.bufferedReader().use { it.readText() }
        assertEquals(output, 0, p.waitFor())
        assertTrue("old version left", !old.exists())
        assertTrue("current version deleted", kept.exists())
        assertTrue("deleted outside mise's installs", outside.exists())
        assertEquals("prune -y\n", File(dir, "pruned").readText())
        dir.deleteRecursively()
    }

    /** OpenCode installs from before 2 have no node, and mise needs it for OpenCode 2's postinstall. */
    @Test fun updatesAddNodeForOpencode() {
        assertEquals(
            "if [ -z \"\$(mise ls -g node)\" ] && [ -n \"\$(mise ls -g 'opencode' 'npm:@xai-official/grok' 'npm:@moonshot-ai/kimi-code' 'qwen' " +
                "'npm:@minimax-ai/code[allow_builds=better-sqlite3]' 'npm:@kilocode/cli' 'amp[prerelease=true]' 'npm:command-code')\" ]; " +
                "then mise use -g node@lts; fi",
            MISE_NODE_FOR_AGENTS,
        )
    }

    @Test fun cursorInstallsOnTheDayOfItsRelease() {
        assertEquals("cursor-agent[minimum_release_age=0s]", AGENTS.first { it.bin == "cursor-agent" }.pkg)
    }

    @Test fun updatesNameAgentsWhoseToolHasOptions() {
        assertEquals("Cursor CLI", agentOfTool("cursor-agent")?.name)
        assertEquals("Amp", agentOfTool("amp")?.name)
        assertEquals("Muse Code", agentOfTool("http:muse")?.name)
        assertEquals("Codex", agentOfTool("codex")?.name)
        assertEquals(null, agentOfTool("node"))
        assertEquals(null, agentOfTool(""))
    }

    @Test fun updatesRunHermesOnlyWhereItIsInstalled() {
        val home = createTempDirectory("own").toFile()
        val stub = File(home, "bin/hermes").apply { parentFile.mkdirs() }
        stub.writeText("#!/bin/sh\necho \"${'$'}*\" >>\"${'$'}HOME/ran\"\n")
        stub.setExecutable(true)
        fun update(): Int {
            val process = ProcessBuilder("sh", "-c", OWN_UPDATES).redirectErrorStream(true)
            process.environment()["HOME"] = home.path
            process.environment()["PATH"] = "${stub.parent}:${System.getenv("PATH")}"
            return process.start().waitFor()
        }
        assertEquals(0, update())
        assertTrue("updated without an install", !File(home, "ran").exists())
        File(home, ".hermes/hermes-agent/.hermes-bootstrap-complete").apply { parentFile.mkdirs() }.writeText("")
        val downloads = listOf("pnpm", "uv").map { File(home, ".hermes/cache/$it/x").apply { parentFile.mkdirs() } }
        downloads.forEach { it.writeText("") }
        val kept = File(home, ".hermes/cache/web/x").apply { parentFile.mkdirs() }.also { it.writeText("") }
        assertEquals(0, update())
        assertEquals("update --yes\n", File(home, "ran").readText())
        assertTrue("the updater's downloads stay", downloads.none { it.parentFile.exists() })
        assertTrue("another cache went too", kept.exists())
        stub.writeText("#!/bin/sh\nexit 3\n")
        downloads.forEach { it.parentFile.mkdirs() }
        assertTrue("a failed update passed", update() != 0)
        assertTrue(downloads.none { it.parentFile.exists() })
        home.deleteRecursively()
    }

    @Test fun newAgentsReceiveThePromptLiterally() {
        val prompt = "Explain \"it's quoted\"; \$(exit 17)\nand keep \$HOME literal."
        val expected =
            mapOf(
                "qwen" to listOf("qwen", "--prompt-interactive=$prompt"),
                "kilo" to listOf("kilo", "--prompt=$prompt"),
                "kiro-cli" to listOf("kiro-cli", "chat", "--", prompt),
                "mcode" to listOf("mcode", "--", prompt),
                "devin" to listOf("devin", "--", prompt),
                "commandcode" to listOf("commandcode", "--", prompt),
                "hermes" to listOf("hermes", "chat", "--yolo", "--query=$prompt"),
            )
        val dir = createTempDirectory("agents").toFile()
        fun stub(
            bin: String,
            body: String,
        ) = File(dir, bin).apply {
            writeText("#!/bin/sh\n$body\n")
            setExecutable(true)
        }

        fun run(command: String): String {
            val pb = ProcessBuilder("sh", "-c", command)
            pb.environment()["PATH"] = "${dir.path}:${System.getenv("PATH")}"
            val p = pb.start()
            return p.inputStream.bufferedReader().use { it.readText() }.also { assertEquals(command, 0, p.waitFor()) }
        }
        for ((bin, args) in expected) {
            stub(bin, "printf '%s\\0' \"${'$'}(basename \"${'$'}0\")\" \"${'$'}@\"")
            assertEquals(bin, args, run(agentInvocation(bin, prompt)).split('\u0000').dropLast(1))
        }
        // Reading something untrusted, Hermes has only its file tools: no terminal, web or browser.
        assertEquals(listOf("hermes", "chat", "-t", "file", "--query=$prompt"), run(agentInvocation("hermes", prompt, readOnly = true)).split('\u0000').dropLast(1))
        // Amp reads its first message from stdin, then stays interactive.
        stub("amp", "cat")
        assertEquals(prompt + "\n", run(agentInvocation("amp", prompt)))
        dir.deleteRecursively()
    }

    @Test fun openCodeLosesTheNpmBuildOptionTheGithubBackendRejects() {
        val config = "[tools]\nnode = \"lts\"\nopencode = { version = \"latest\", allow_builds = [\"@opencode/cli\"] }\ncopilot = \"latest\"\n"
        assertEquals("[tools]\nnode = \"lts\"\nopencode = \"latest\"\ncopilot = \"latest\"\n", withoutOpenCodeNpmOptions(config))
    }

    @Test fun openCodeKeepsItsOtherOptions() {
        assertEquals(
            "opencode = { version = \"2.5\", os = [\"linux\"] }",
            withoutOpenCodeNpmOptions("opencode = { allow_builds = [ \"@opencode/cli\" ], version = \"2.5\", os = [\"linux\"] }"),
        )
    }

    @Test fun configsWithoutTheNpmOptionStayAsTheyAre() {
        for (config in listOf(
            "[tools]\nopencode = \"latest\"\n",
            "[tools]\n\"npm:@minimax-ai/code\" = { version = \"latest\", allow_builds = \"better-sqlite3\" }\n",
            "[tools]\nopencode = { version = \"latest\", allow_builds = [\"sharp\"] }\n",
            "",
        )) {
            assertEquals(config, withoutOpenCodeNpmOptions(config))
        }
    }
}
