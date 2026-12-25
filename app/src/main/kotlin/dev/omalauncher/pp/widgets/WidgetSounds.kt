package dev.omalauncher.pp.widgets

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaDataSource
import android.media.MediaPlayer
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

internal class WidgetSounds(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    private val players = HashMap<Any, MediaPlayer>()

    /** Android plays USAGE_MEDIA at the media volume. */
    private val attributes by lazy {
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    }
    private val focus by lazy {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attributes).build()
    }

    fun play(
        owner: Any,
        file: File?,
        bytes: ByteArray?,
        failed: (String) -> Unit,
    ) {
        scope.launch(Dispatchers.Main) {
            val audio = context.getSystemService(AudioManager::class.java)
            fun release(p: MediaPlayer) {
                if (players[owner] === p) players.remove(owner)
                p.release()
                if (players.isEmpty()) audio.abandonAudioFocusRequest(focus)
            }
            players[owner]?.let(::release)
            if (file == null && bytes == null) return@launch
            val p = MediaPlayer()
            try {
                p.setAudioAttributes(attributes)
                if (file != null) p.setDataSource(file.path) else p.setDataSource(BytesSource(bytes!!))
                p.setOnPreparedListener {
                    if (players[owner] !== it) return@setOnPreparedListener
                    audio.requestAudioFocus(focus)
                    it.start()
                }
                p.setOnCompletionListener(::release)
                p.setOnErrorListener { mp, what, _ ->
                    failed("not a sound Android can play (error $what)")
                    release(mp)
                    true
                }
                players[owner] = p
                p.prepareAsync()
            } catch (e: Exception) {
                failed(e.message ?: e.toString())
                release(p)
            }
        }
    }
}

private class BytesSource(
    private val bytes: ByteArray,
) : MediaDataSource() {
    override fun getSize() = bytes.size.toLong()

    override fun readAt(
        position: Long,
        buffer: ByteArray,
        offset: Int,
        size: Int,
    ): Int {
        if (position >= bytes.size) return -1
        val n = minOf(size, bytes.size - position.toInt())
        System.arraycopy(bytes, position.toInt(), buffer, offset, n)
        return n
    }

    override fun close() {}
}
