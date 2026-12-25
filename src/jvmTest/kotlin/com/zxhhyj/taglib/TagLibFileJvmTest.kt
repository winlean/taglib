package com.zxhhyj.taglib

import java.nio.file.Files
import java.util.Base64
import kotlinx.coroutines.runBlocking
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TagLibFileJvmTest {

    @BeforeTest
    fun requireNativeBackend() {
        NativeTagLibBindings.loadFailure?.let {
            throw AssertionError("JVM runtime tests require bundled desktop TagLib JNI or -PtaglibNativeDir=<library directory> for development", it)
        }
        assertEquals(TagLib.CORE_VERSION, NativeTagLibBindings.versionNative())
        assertTrue(TagLib.available, "TagLib reader backend must be available")
    }

    @Test
    fun readsWavMetadataThroughJni() = runBlocking {
        val metadata = assertNotNull(TagLib.read(TagLibInput(fileName = "probe.wav", bytes = wav())))
        assertEquals("WAV title", metadata.title)
        assertEquals("WAV artist", metadata.artist)
        assertEquals(1000L, metadata.durationMs)
        assertEquals(44_100, metadata.sampleRateHz)
        assertEquals(1, metadata.channels)
        assertEquals(16, metadata.bitDepth)
        assertEquals(706, metadata.bitrateKbps)
    }

    @Test
    fun writesAndRereadsTagsThroughJni() = runBlocking {
        val result = assertIs<TagLibWriteResult.Success>(
            TagLib.write(TagLibInput("probe.wav", bytes = wav()), TagLibPatch(title = "Updated title", artist = "Updated artist")),
        )
        val bytes = assertNotNull(result.bytes)
        val metadata = assertNotNull(TagLib.read(TagLibInput("probe.wav", bytes = bytes)))
        assertEquals("Updated title", metadata.title)
        assertEquals("Updated artist", metadata.artist)
        assertEquals(1000L, metadata.durationMs)
    }

    @Test
    fun readsTagsPropertiesLyricsAndCover() {
        // 合成 FLAC：一秒 44.1 kHz 单声道 PCM 静音，Vorbis 标签，以及一张 1x1 PNG。 / Synthetic FLAC: one second of 44.1 kHz mono PCM silence, Vorbis tags, and a 1x1 PNG.
        val fixture = assertNotNull(javaClass.getResourceAsStream("runtime.flac"), "Missing runtime.flac fixture")
        val file = Files.createTempFile("taglib-", ".flac").toFile()
        try {
            fixture.use { file.writeBytes(it.readBytes()) }
            TagLibFile.open(file.absolutePath).use { handle ->
                val tag = assertNotNull(handle.tag, "tag should be readable")
                assertEquals("句柄测试", tag.title)
                assertEquals("歌手A", tag.artist)

                val audio = assertNotNull(handle.audioProperties, "audio properties should be readable")
                assertEquals(1000, audio.lengthMs)
                assertEquals(44_100, audio.sampleRateHz)
                assertEquals(1, audio.channels)
                assertEquals(16, audio.bitDepth)

                assertEquals("[00:01.00]第一句", handle.property("LYRICS"))
                val cover = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGP4z8AAAAMBAQDJ/pLvAAAAAElFTkSuQmCC")
                assertContentEquals(cover, handle.coverBytes())
                assertEquals("image/png", handle.coverMimeType())
            }
            val metadata = runBlocking { assertNotNull(TagLib.read(TagLibInput(fileName = file.name, path = file.absolutePath))) }
            assertEquals("句柄测试", metadata.title)
            assertEquals("歌手A", metadata.artist)
            assertEquals("[00:01.00]第一句", metadata.lyrics)
            assertEquals(1000L, metadata.durationMs)
            assertEquals(44_100, metadata.sampleRateHz)
            assertEquals(1, metadata.channels)
            assertEquals(16, metadata.bitDepth)
            val cover = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGP4z8AAAAMBAQDJ/pLvAAAAAElFTkSuQmCC")
            assertContentEquals(cover, metadata.coverBytes)
            assertEquals("image/png", metadata.coverMimeType)
        } finally {
            file.delete()
        }
    }

    @Test
    fun readsSupplementaryUnicodeThroughHandleJni() = runBlocking {
        val fixture = assertNotNull(
            TagLibFileJvmTest::class.java.getResourceAsStream("runtime.flac"),
            "Missing runtime.flac fixture",
        )
        val file = Files.createTempFile("taglib-unicode-", ".flac").toFile()
        try {
            fixture.use { file.writeBytes(it.readBytes()) }
            val title = "夜曲 🎵 𠮷"
            assertIs<TagLibWriteResult.Success>(
                TagLib.write(TagLibInput(fileName = file.name, path = file.absolutePath), TagLibPatch(title = title)),
            )
            val metadata = assertNotNull(TagLib.read(TagLibInput(fileName = file.name, path = file.absolutePath)))
            assertEquals(title, metadata.title)
        } finally {
            file.delete()
        }
    }

    @Test
    fun closesMemoryHandleAndInvalidatesChildViews() {
        TagLibFile.open(wav(), "probe.wav").use { file ->
            val tag = assertNotNull(file.tag)
            val audio = assertNotNull(file.audioProperties)
            assertEquals("WAV title", tag.title)
            assertEquals(1000, audio.lengthMs)
            assertEquals(44_100, audio.sampleRateHz)
            assertEquals(1, audio.channels)
            assertEquals(16, audio.bitDepth)

            file.close()
            file.close()
            assertNull(file.tag)
            assertNull(file.audioProperties)
            assertNull(file.property("TITLE"))
            assertNull(file.coverBytes())
            assertNull(file.coverMimeType())
            assertFailsWith<IllegalStateException> { tag.title }
            assertFailsWith<IllegalStateException> { audio.lengthMs }
        }
    }

    private fun wav(): ByteArray {
        val sampleRate = 44_100
        val dataSize = sampleRate * 2
        val fmt = le16(1) + le16(1) + le32(sampleRate) + le32(sampleRate * 2) + le16(2) + le16(16)
        val info = "INFO".encodeToByteArray() +
            riffChunk("INAM", "WAV title\u0000".encodeToByteArray()) +
            riffChunk("IART", "WAV artist\u0000".encodeToByteArray())
        val body = "WAVE".encodeToByteArray() + riffChunk("fmt ", fmt) +
            riffChunk("LIST", info) + riffChunk("data", ByteArray(dataSize))
        return riffChunk("RIFF", body)
    }

    private fun riffChunk(id: String, data: ByteArray): ByteArray =
        id.encodeToByteArray() + le32(data.size) + data + ByteArray(data.size % 2)

    private fun le16(value: Int) = byteArrayOf(value.toByte(), (value shr 8).toByte())
    private fun le32(value: Int) = byteArrayOf(
        value.toByte(), (value shr 8).toByte(), (value shr 16).toByte(), (value shr 24).toByte(),
    )
}
