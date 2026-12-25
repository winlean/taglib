package com.zxhhyj.taglib.verification

import kotlinx.coroutines.runBlocking
import kotlin.test.Test

class TagLibConsumerTest {
    @Test
    fun publishedKlibReadsAndWritesTags() = runBlocking {
        verifyNativeTagLib()
    }
}
