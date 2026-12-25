package com.zxhhyj.taglib

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/** Android 通过 JNI 句柄式 API 调用官方 TagLib，封面直接以原始 ByteArray 返回。 / Android calls official TagLib through the handle JNI API, returning raw cover bytes directly. */
internal class JvmTagLibReader : TagLibReader {
    override val available: Boolean get() = nativeLoadFailure == null

    override suspend fun read(input: TagLibInput): TagLibMetadata? = withContext(Dispatchers.IO) {
        coroutineContext.ensureActive()
        nativeLoadFailure?.let { throw TagLibBackendUnavailableException("Official TagLib ${TagLib.CORE_VERSION} native backend could not be loaded", it) }
        require('\u0000' !in input.fileName && input.path?.contains('\u0000') != true) {
            "TagLib input names must not contain NUL"
        }
        val handle = if (!input.path.isNullOrBlank()) {
            NativeTagLibBindings.openPathHandleNative(input.path)
        } else {
            val bytes = input.bytes?.takeIf { it.isNotEmpty() } ?: return@withContext null
            NativeTagLibBindings.openMemoryHandleNative(input.fileName, bytes)
        }
        if (handle == 0L) return@withContext null
        try {
            coroutineContext.ensureActive()
            readMetadataFromHandle(handle)
        } finally {
            NativeTagLibBindings.closeHandleNative(handle)
        }
    }

    private fun readMetadataFromHandle(handle: Long): TagLibMetadata {
        fun property(key: String): String? = NativeTagLibBindings.propertiesTextNative(handle, key).nonBlankTag()
        fun basic(key: String, field: Int): String? = property(key) ?: NativeTagLibBindings.tagTextNative(handle, field).nonBlankTag()
        val coverBytes = NativeTagLibBindings.coverNative(handle)?.takeIf { it.isNotEmpty() }
        val coverMime = if (coverBytes != null) NativeTagLibBindings.coverMimeNative(handle).nonBlankTag() else null
        return TagLibMetadata(
            title = basic("TITLE", 0),
            artist = basic("ARTIST", 1),
            album = basic("ALBUM", 2),
            genre = basic("GENRE", 3),
            lyrics = property("LYRICS"),
            encoder = property("ENCODING") ?: property("ENCODER") ?: property("ENCODEDBY"),
            durationMs = NativeTagLibBindings.audioIntNative(handle, 0).takeIf { it > 0 }?.toLong(),
            bitrateKbps = NativeTagLibBindings.audioIntNative(handle, 1).takeIf { it > 0 },
            sampleRateHz = NativeTagLibBindings.audioIntNative(handle, 2).takeIf { it > 0 },
            channels = NativeTagLibBindings.audioIntNative(handle, 3).takeIf { it > 0 },
            bitDepth = NativeTagLibBindings.audioIntNative(handle, 4).takeIf { it > 0 },
            coverBytes = coverBytes,
            coverMimeType = coverMime,
        )
    }
}

/** Android 通过 JNI 适配器写入官方 TagLib；路径写入原地保存，内存写入返回 TagLib 输出的完整字节。 / Android writes through the JNI adapter; path input saves in place while memory input returns the complete TagLib output bytes. */
internal class JvmTagLibWriter : TagLibWriter {
    override val available: Boolean get() = nativeLoadFailure == null

    override suspend fun write(input: TagLibInput, patch: TagLibPatch): TagLibWriteResult =
        withContext(Dispatchers.IO) {
            if (!available) return@withContext TagLibWriteResult.Unavailable
            coroutineContext.ensureActive()
            require('\u0000' !in input.fileName && input.path?.contains('\u0000') != true) {
                "TagLib input names must not contain NUL"
            }
            val payload = encodeTagLibWritePayload(patch)
            val memoryInput = input.path.isNullOrBlank()
            val result = if (memoryInput) {
                val bytes = input.bytes ?: return@withContext TagLibWriteResult.Failure(
                    "TagLib write requires a path or bytes input",
                )
                NativeTagLibBindings.writeMemoryNative(input.fileName, bytes, payload)
            } else {
                NativeTagLibBindings.writePathNative(input.path, payload)
            }
            coroutineContext.ensureActive()
            val json = result?.decodeToString()
                ?: return@withContext TagLibWriteResult.Failure("TagLib native write returned no result")
            val decoded = decodeTagLibWriteResult(json)
            if (memoryInput && decoded is TagLibWriteResult.Success && decoded.bytes == null) {
                TagLibWriteResult.Failure("TagLib memory write did not return the updated file bytes")
            } else {
                decoded
            }
        }
}

private val nativeLoadFailure: Throwable? by lazy {
    NativeTagLibBindings.loadFailure ?: try {
        check(NativeTagLibBindings.versionNative() == TagLib.CORE_VERSION) { "Unexpected native TagLib core version" }
        null
    } catch (error: LinkageError) {
        error
    } catch (error: Exception) {
        error
    }
}
