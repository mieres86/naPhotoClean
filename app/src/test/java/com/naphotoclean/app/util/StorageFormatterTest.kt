package com.naphotoclean.app.util

import org.junit.Assert.assertTrue
import org.junit.Test

class StorageFormatterTest {

    @Test
    fun `formats bytes across B, KB, MB, and GB`() {
        assertTrue(StorageFormatter.formatBytes(512L).endsWith("B"))
        assertTrue(StorageFormatter.formatBytes(2048L).endsWith("KB"))
        assertTrue(StorageFormatter.formatBytes(5L * 1024L * 1024L).endsWith("MB"))
        assertTrue(StorageFormatter.formatBytes(2L * 1024L * 1024L * 1024L).endsWith("GB"))
    }
}
