package dev.omalauncher.pp.voice

import dev.omalauncher.pp.system.AppLanguage
import dev.omalauncher.pp.voice.VoiceSession.Entry
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

internal class VoiceStore(
    private val dir: File,
) {
    data class Settings(
        val agent: String? = null,
        val approveAll: Boolean = false,
        val typing: Boolean = false,
        val language: String? = null,
        val voice: String? = null,
        val rate: Float = VoiceSession.DEFAULT_RATE,
        val sendAfter: Long = VoiceSession.DEFAULT_SEND_AFTER,
        val homeBubble: Boolean = true,
    )

    class Session(
        val id: String?,
        val at: Long,
        val busy: Boolean,
    )

    class Previous(
        val id: String,
        val transcript: List<Entry>,
    )

    private val thread = Executors.newSingleThreadExecutor { Thread(it, "voice-files").apply { isDaemon = true } }

    private val settingsFile = File(dir, "settings.json")

    private fun transcriptFile(bin: String) = File(dir, "transcript-$bin.json")

    private fun sessionFile(bin: String) = File(dir, "session-$bin.json")

    private fun previousTranscriptFile(bin: String) = File(dir, "previous-transcript-$bin.json")

    private fun previousSessionFile(bin: String) = File(dir, "previous-session-$bin.json")

    fun afterWrites(work: () -> Unit) = thread.execute(work)

    fun awaitWrites() {
        runCatching { thread.submit {}.get() }
    }

    fun settings(): Settings {
        val saved = readJson(settingsFile) ?: return Settings()
        return Settings(
            agent = saved.optString("agent").ifEmpty { null },
            approveAll = saved.optBoolean("approveAll"),
            typing = saved.optBoolean("typing"),
            language = saved.optString("language").ifEmpty { null }?.let(AppLanguage::short),
            voice = saved.optString("voice").ifEmpty { null },
            rate = saved.optDouble("rate", VoiceSession.DEFAULT_RATE.toDouble()).toFloat().takeIf { it in 0.5f..2f } ?: VoiceSession.DEFAULT_RATE,
            sendAfter = saved.optLong("sendAfter", VoiceSession.DEFAULT_SEND_AFTER).takeIf { it in VoiceSession.SEND_AFTER } ?: VoiceSession.DEFAULT_SEND_AFTER,
            homeBubble = saved.optBoolean("homeBubble", true),
        )
    }

    fun save(s: Settings) =
        write(
            settingsFile,
            json("agent" to s.agent, "approveAll" to s.approveAll, "typing" to s.typing, "language" to s.language, "voice" to s.voice, "rate" to s.rate.toDouble(), "sendAfter" to s.sendAfter, "homeBubble" to s.homeBubble),
        )

    fun transcript(bin: String): List<Entry> = readLines(transcriptFile(bin))

    fun saveTranscript(
        bin: String,
        lines: List<Entry>,
    ) = writeLines(transcriptFile(bin), lines)

    fun session(bin: String): Session? =
        readJson(sessionFile(bin))?.let { Session(it.optString("id").ifEmpty { null }, it.optLong("at"), it.optBoolean("busy")) }

    fun saveSession(
        bin: String,
        id: String,
        busy: Boolean,
    ) = write(sessionFile(bin), json("id" to id, "at" to System.currentTimeMillis(), "busy" to busy))

    fun dropSession(bin: String) = afterWrites { sessionFile(bin).delete() }

    fun hasPrevious(bin: String) = previousSessionFile(bin).isFile

    fun previous(bin: String): Previous? {
        awaitWrites()
        val id = readJson(previousSessionFile(bin))?.optString("id")?.ifEmpty { null } ?: return null
        return Previous(id, readLines(previousTranscriptFile(bin)))
    }

    fun savePrevious(
        bin: String,
        previous: Previous,
    ) {
        writeLines(previousTranscriptFile(bin), previous.transcript)
        write(previousSessionFile(bin), json("id" to previous.id, "at" to System.currentTimeMillis()))
    }

    fun dropPrevious(bin: String) =
        afterWrites {
            previousSessionFile(bin).delete()
            previousTranscriptFile(bin).delete()
        }

    fun keepImage(source: File): File? {
        val images = File(dir, "images").apply { mkdirs() }
        images.listFiles()?.sortedBy { it.name }?.dropLast(MAX_IMAGES - 1)?.forEach { it.delete() }
        val copy = File(images, "${System.nanoTime()}.${source.extension.lowercase()}")
        return runCatching { source.copyTo(copy) }.getOrNull()
    }

    private fun write(
        file: File,
        content: JSONObject,
    ) = write(file, content.toString())

    private fun write(
        file: File,
        text: String,
    ) = afterWrites {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.path + ".tmp")
            tmp.writeText(text)
            tmp.renameTo(file)
        }
    }

    private fun writeLines(
        file: File,
        lines: List<Entry>,
    ) = write(file, JSONArray(lines.takeLast(MAX_LINES).map { json("who" to it.who, "text" to it.text) }).toString())

    private fun readJson(file: File) = runCatching { JSONObject(file.readText()) }.getOrNull()

    private fun readLines(file: File) =
        runCatching { JSONArray(file.readText()).objects().map { Entry(it.optString("who"), it.optString("text")) } }.getOrNull().orEmpty()

    companion object {
        const val MAX_LINES = 200
        const val MAX_IMAGES = 30
    }
}
