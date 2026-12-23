package com.lagradost.cloudstream3.ui.player

import androidx.core.net.toUri
import androidx.media3.common.MimeTypes
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(AndroidJUnit4::class)
class CS3IPlayerTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val audioFile = File(context.cacheDir, "CS3IPlayerTest.wav")
    private val subtitleFile = File(context.cacheDir, "CS3IPlayerTest.vtt")
    private val player = CS3IPlayer()

    @After
    fun cleanUp() {
        onMain { player.release() }
        audioFile.delete()
        subtitleFile.delete()
    }

    /** The trailer player can be released after the main player is loaded, see issue #3407 */
    @Test
    fun releasingAnotherPlayerKeepsSubtitleCues() {
        audioFile.writeBytes(silentWav(seconds = 10))
        subtitleFile.writeText("WEBVTT\n\n00:00:00.000 --> 00:00:05.000\nFirst line\n")
        val subtitle = SubtitleData(
            originalName = "English",
            nameSuffix = "",
            url = subtitleFile.toUri().toString(),
            origin = SubtitleOrigin.DOWNLOADED_FILE,
            mimeType = MimeTypes.TEXT_VTT,
            headers = emptyMap(),
            languageCode = "en",
        )

        onMain {
            player.setActiveSubtitles(setOf(subtitle))
            player.loadPlayer(
                context,
                sameEpisode = false,
                data = ExtractorUri(uri = audioFile.toUri(), name = "Test"),
                subtitles = setOf(subtitle),
                subtitle = subtitle,
                autoPlay = true, // Subtitles are not decoded while paused
                preview = false,
            )
        }

        val deadline = System.currentTimeMillis() + 10_000
        while (cueTexts().isEmpty() && System.currentTimeMillis() < deadline) {
            // Works only after the tracks are loaded
            onMain { player.setPreferredSubtitles(subtitle) }
            Thread.sleep(100)
        }
        assertEquals(listOf("First line"), cueTexts())

        onMain { CS3IPlayer().release() }
        assertEquals(listOf("First line"), cueTexts())
    }

    private fun cueTexts(): List<String> = onMain { player.getSubtitleCues().flatMap { it.text } }

    private fun <T> onMain(block: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    /** 8 kHz, mono, 8 bit */
    private fun silentWav(seconds: Int): ByteArray {
        val size = 8000 * seconds
        return ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()).putInt(36 + size).put("WAVEfmt ".toByteArray())
            putInt(16).putShort(1).putShort(1).putInt(8000).putInt(8000).putShort(1).putShort(8)
            put("data".toByteArray()).putInt(size)
            while (hasRemaining()) put(0x80.toByte())
        }.array()
    }
}
