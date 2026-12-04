package com.zxhhyj.taglib.verification

import com.zxhhyj.taglib.TagLibFile
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class TagLibConsumerTest {
    @Test
    fun packagedNativeLibraryWorksWithoutExternalLibraryPath() = runBlocking {
        assertNull(System.getProperty("taglibNativeDir"))
        verifyNativeTagLib()
        TagLibFile.open(verificationWav(), "verification.wav").use { file ->
            assertEquals(1000, assertNotNull(file.audioProperties).lengthMs)
        }
    }
}
