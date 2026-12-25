@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.zxhhyj.taglib

import com.zxhhyj.taglib.cinterop.taglib_bridge_audio_bit_depth
import com.zxhhyj.taglib.cinterop.taglib_bridge_audio_bitrate
import com.zxhhyj.taglib.cinterop.taglib_bridge_audio_channels
import com.zxhhyj.taglib.cinterop.taglib_bridge_audio_length_ms
import com.zxhhyj.taglib.cinterop.taglib_bridge_audio_sample_rate
import com.zxhhyj.taglib.cinterop.taglib_bridge_file_audio
import com.zxhhyj.taglib.cinterop.taglib_bridge_file_cover
import com.zxhhyj.taglib.cinterop.taglib_bridge_file_free
import com.zxhhyj.taglib.cinterop.taglib_bridge_file_open_memory
import com.zxhhyj.taglib.cinterop.taglib_bridge_file_open_path
import com.zxhhyj.taglib.cinterop.taglib_bridge_file_properties
import com.zxhhyj.taglib.cinterop.taglib_bridge_file_tag
import com.zxhhyj.taglib.cinterop.taglib_bridge_free
import com.zxhhyj.taglib.cinterop.taglib_bridge_properties_text
import com.zxhhyj.taglib.cinterop.taglib_bridge_tag_album
import com.zxhhyj.taglib.cinterop.taglib_bridge_tag_artist
import com.zxhhyj.taglib.cinterop.taglib_bridge_tag_genre
import com.zxhhyj.taglib.cinterop.taglib_bridge_tag_title
import com.zxhhyj.taglib.cinterop.taglib_bridge_version
import com.zxhhyj.taglib.cinterop.taglib_bridge_write_memory
import com.zxhhyj.taglib.cinterop.taglib_bridge_write_path
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.set
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import platform.posix.memcpy
import platform.posix.size_tVar
import kotlin.coroutines.coroutineContext

public actual fun createTagLibReader(): TagLibReader = NativeTagLibReader()
public actual fun createTagLibWriter(): TagLibWriter = NativeTagLibWriter()

private val nativeAvailable: Boolean by lazy {
    taglib_bridge_version()?.toKString() == TagLib.CORE_VERSION
}

private class NativeTagLibReader : TagLibReader {
    override val available: Boolean get() = nativeAvailable

    override suspend fun read(input: TagLibInput): TagLibMetadata? = withContext(Dispatchers.Default) {
        coroutineContext.ensureActive()
        if (!available) {
            throw TagLibBackendUnavailableException("Unexpected native TagLib core version")
        }
        require('\u0000' !in input.fileName && input.path?.contains('\u0000') != true) {
            "TagLib input names must not contain NUL"
        }
        val handle = if (!input.path.isNullOrBlank()) {
            taglib_bridge_file_open_path(input.path)
        } else {
            val bytes = input.bytes?.takeIf { it.isNotEmpty() } ?: return@withContext null
            bytes.usePinned { pinned ->
                taglib_bridge_file_open_memory(input.fileName, pinned.addressOf(0).reinterpret(), bytes.size.convert())
            }
        } ?: return@withContext null
        try {
            coroutineContext.ensureActive()
            val tag = taglib_bridge_file_tag(handle)
            val audio = taglib_bridge_file_audio(handle)
            val properties = taglib_bridge_file_properties(handle)
            fun property(key: String): String? = properties?.let { taglib_bridge_properties_text(it, key)?.toKString().nonBlankTag() }
            var coverBytes: ByteArray? = null
            var coverMimeType: String? = null
            memScoped {
                val outLength = alloc<size_tVar>()
                outLength.value = 0.convert()
                val mimeBuffer = allocArray<ByteVar>(128)
                mimeBuffer[0] = 0
                val pointer = taglib_bridge_file_cover(handle, outLength.ptr, mimeBuffer, 128.convert())
                val length = outLength.value.toLong()
                if (pointer != null && length > 0L && length <= Int.MAX_VALUE.toLong()) {
                    val bytes = ByteArray(length.toInt())
                    bytes.usePinned { pinned ->
                        memcpy(pinned.addressOf(0), pointer, length.convert())
                    }
                    coverBytes = bytes
                    coverMimeType = mimeBuffer.toKString().nonBlankTag()
                }
            }
            TagLibMetadata(
                title = property("TITLE") ?: tag?.let { taglib_bridge_tag_title(it)?.toKString().nonBlankTag() },
                artist = property("ARTIST") ?: tag?.let { taglib_bridge_tag_artist(it)?.toKString().nonBlankTag() },
                album = property("ALBUM") ?: tag?.let { taglib_bridge_tag_album(it)?.toKString().nonBlankTag() },
                genre = property("GENRE") ?: tag?.let { taglib_bridge_tag_genre(it)?.toKString().nonBlankTag() },
                lyrics = property("LYRICS"),
                encoder = property("ENCODING") ?: property("ENCODER") ?: property("ENCODEDBY"),
                durationMs = audio?.let { taglib_bridge_audio_length_ms(it).takeIf { v -> v > 0 }?.toLong() },
                bitrateKbps = audio?.let { taglib_bridge_audio_bitrate(it).takeIf { v -> v > 0 } },
                sampleRateHz = audio?.let { taglib_bridge_audio_sample_rate(it).takeIf { v -> v > 0 } },
                channels = audio?.let { taglib_bridge_audio_channels(it).takeIf { v -> v > 0 } },
                bitDepth = audio?.let { taglib_bridge_audio_bit_depth(it).takeIf { v -> v > 0 } },
                coverBytes = coverBytes,
                coverMimeType = coverMimeType,
            )
        } finally {
            taglib_bridge_file_free(handle)
        }
    }
}

private class NativeTagLibWriter : TagLibWriter {
    override val available: Boolean get() = nativeAvailable

    override suspend fun write(input: TagLibInput, patch: TagLibPatch): TagLibWriteResult =
        withContext(Dispatchers.Default) {
            if (!available) return@withContext TagLibWriteResult.Unavailable
            coroutineContext.ensureActive()
            require('\u0000' !in input.fileName && input.path?.contains('\u0000') != true) {
                "TagLib input names must not contain NUL"
            }
            val payload = encodeTagLibWritePayload(patch)
            val memoryInput = input.path.isNullOrBlank()
            val result = if (memoryInput) {
                val bytes = input.bytes?.takeIf { it.isNotEmpty() }
                    ?: return@withContext TagLibWriteResult.Failure("TagLib write requires non-empty bytes or a path")
                bytes.usePinned { pinned ->
                    takePayload(taglib_bridge_write_memory(input.fileName, pinned.addressOf(0).reinterpret(), bytes.size.convert(), payload))
                }
            } else {
                takePayload(taglib_bridge_write_path(input.path, payload))
            }
            coroutineContext.ensureActive()
            val decoded = result?.let(::decodeTagLibWriteResult)
                ?: return@withContext TagLibWriteResult.Failure("TagLib native write returned no result")
            if (memoryInput && decoded is TagLibWriteResult.Success && decoded.bytes == null) {
                TagLibWriteResult.Failure("TagLib memory write did not return the updated file bytes")
            } else {
                decoded
            }
        }
}

private fun takePayload(pointer: CPointer<ByteVar>?): String? = try {
    pointer?.toKString()
} finally {
    taglib_bridge_free(pointer)
}
