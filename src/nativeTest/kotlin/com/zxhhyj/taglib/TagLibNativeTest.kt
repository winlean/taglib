package com.zxhhyj.taglib

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Native 端运行时验证：不依赖外部工具，用代码构造的最小 WAV。 */
class TagLibNativeTest {

    private fun le16(v: Int) = byteArrayOf((v and 0xFF).toByte(), ((v shr 8) and 0xFF).toByte())
    private fun le32(v: Int) = byteArrayOf(
        (v and 0xFF).toByte(), ((v shr 8) and 0xFF).toByte(),
        ((v shr 16) and 0xFF).toByte(), ((v shr 24) and 0xFF).toByte(),
    )

    /** 1 秒、44.1kHz、单声道、16bit 的 WAV。 */
    private fun wav(): ByteArray {
        val sampleRate = 44_100
        val dataSize = sampleRate * 2
        val fmt = "fmt ".encodeToByteArray() + le32(16) + le16(1) + le16(1) +
            le32(sampleRate) + le32(sampleRate * 2) + le16(2) + le16(16)
        val data = "data".encodeToByteArray() + le32(dataSize) + ByteArray(dataSize)
        val body = "WAVE".encodeToByteArray() + fmt + data
        return "RIFF".encodeToByteArray() + le32(body.size) + body
    }

    @Test
    fun readsAudioPropertiesThroughCinterop() = runBlocking {
        val reader = createTagLibReader()
        assertTrue(reader.available, "cinterop backend must be available")
        val metadata = assertNotNull(
            reader.read(TagLibInput(fileName = "probe.wav", bytes = wav())),
            "minimal WAV should be parseable",
        )
        assertEquals(1000L, metadata.durationMs)
        assertEquals(44_100, metadata.sampleRateHz)
        assertEquals(1, metadata.channels)
        assertEquals(16, metadata.bitDepth)
    }

    @Test
    fun returnsNullForGarbageAndEmptyInput() = runBlocking {
        val reader = createTagLibReader()
        assertNull(reader.read(TagLibInput(fileName = "noise.bin", bytes = ByteArray(2048))))
        assertNull(reader.read(TagLibInput(fileName = "empty.wav", bytes = byteArrayOf())))
    }

    @Test
    fun writesAndRereadsTagsThroughCinterop() = runBlocking {
        val writer = createTagLibWriter()
        assertTrue(writer.available)
        val result = assertIs<TagLibWriteResult.Success>(
            writer.write(TagLibInput("probe.wav", bytes = wav()), TagLibPatch(title = "Native title", artist = "Native artist")),
        )
        val bytes = assertNotNull(result.bytes)
        val metadata = assertNotNull(createTagLibReader().read(TagLibInput("probe.wav", bytes = bytes)))
        assertEquals("Native title", metadata.title)
        assertEquals("Native artist", metadata.artist)
        assertEquals(1000L, metadata.durationMs)
    }
}
