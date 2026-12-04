package com.zxhhyj.taglib.verification

import com.zxhhyj.taglib.TagLib
import com.zxhhyj.taglib.TagLibInput
import com.zxhhyj.taglib.TagLibPatch
import com.zxhhyj.taglib.TagLibWriteResult

suspend fun verifyNativeTagLib() {
    check(TagLib.CORE_VERSION == "2.3.2")
    check(TagLib.available && TagLib.writeAvailable)
    val input = TagLibInput("verification.wav", bytes = verificationWav())
    val initial = checkNotNull(TagLib.read(input))
    check(initial.durationMs == 1000L)
    check(initial.sampleRateHz == 44_100 && initial.channels == 1 && initial.bitDepth == 16)
    val result = TagLib.write(input, TagLibPatch(title = "Maven 音乐", artist = "TagLib"))
    check(result is TagLibWriteResult.Success) { "TagLib write failed: $result" }
    val metadata = checkNotNull(TagLib.read(input.copy(bytes = checkNotNull(result.bytes))))
    check(metadata.title == "Maven 音乐" && metadata.artist == "TagLib")
    check(metadata.durationMs == 1000L)
}

internal fun verificationWav(): ByteArray {
    val dataSize = 44_100 * 2
    val body = "WAVEfmt ".encodeToByteArray() + le32(16) + le16(1) + le16(1) +
        le32(44_100) + le32(88_200) + le16(2) + le16(16) + "data".encodeToByteArray() +
        le32(dataSize) + ByteArray(dataSize)
    return "RIFF".encodeToByteArray() + le32(body.size) + body
}

private fun le16(value: Int) = byteArrayOf(value.toByte(), (value shr 8).toByte())
private fun le32(value: Int) = byteArrayOf(value.toByte(), (value shr 8).toByte(), (value shr 16).toByte(), (value shr 24).toByte())
