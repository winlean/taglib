package com.zxhhyj.taglib

object NativeTagLibBindings {
    val loadFailure: Throwable? by lazy {
        try {
            System.loadLibrary("taglib_bridge_jni")
            null
        } catch (error: LinkageError) {
            error
        } catch (error: Exception) {
            error
        }
    }

    @JvmStatic
    external fun versionNative(): String

    @JvmStatic
    external fun readNative(path: String?, fileName: String, bytes: ByteArray?): ByteArray?

    @JvmStatic
    external fun writePathNative(path: String, patchJson: String): ByteArray?

    @JvmStatic
    external fun writeMemoryNative(fileName: String, bytes: ByteArray, patchJson: String): ByteArray?

    @JvmStatic
    external fun openPathHandleNative(path: String): Long

    @JvmStatic
    external fun openMemoryHandleNative(fileName: String, bytes: ByteArray): Long

    @JvmStatic
    external fun tagTextNative(handle: Long, field: Int): String?

    @JvmStatic
    external fun tagIntNative(handle: Long, field: Int): Int

    @JvmStatic
    external fun audioIntNative(handle: Long, field: Int): Int

    @JvmStatic
    external fun propertiesTextNative(handle: Long, key: String): String?

    @JvmStatic
    external fun coverNative(handle: Long): ByteArray?

    @JvmStatic
    external fun coverMimeNative(handle: Long): String?

    @JvmStatic
    external fun closeHandleNative(handle: Long)
}
