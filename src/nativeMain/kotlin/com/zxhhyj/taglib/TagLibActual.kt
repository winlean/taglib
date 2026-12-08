@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.zxhhyj.taglib

import com.zxhhyj.taglib.cinterop.taglib_bridge_free
import com.zxhhyj.taglib.cinterop.taglib_bridge_read_memory
import com.zxhhyj.taglib.cinterop.taglib_bridge_read_path
import com.zxhhyj.taglib.cinterop.taglib_bridge_version
import com.zxhhyj.taglib.cinterop.taglib_bridge_write_memory
import com.zxhhyj.taglib.cinterop.taglib_bridge_write_path
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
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
        val payload = if (!input.path.isNullOrBlank()) {
            takePayload(taglib_bridge_read_path(input.path))
        } else {
            val bytes = input.bytes?.takeIf { it.isNotEmpty() } ?: return@withContext null
            bytes.usePinned { pinned ->
                takePayload(taglib_bridge_read_memory(input.fileName, pinned.addressOf(0).reinterpret(), bytes.size.convert()))
            }
        }
        coroutineContext.ensureActive()
        payload?.let(::decodeTagLibPayload)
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
