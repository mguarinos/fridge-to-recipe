package com.mguarinos.fridgetorecipe.model.storage

import com.mguarinos.fridgetorecipe.model.FakeSpace
import com.mguarinos.fridgetorecipe.model.ModelCatalog
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val MIB = 1024L * 1024L

class StorageCheckerTest {
    private val gemma3 = ModelCatalog.byId(ModelCatalog.GEMMA3_1B_CPU)
    private val e2b = ModelCatalog.byId(ModelCatalog.GEMMA4_E2B_CPU)

    @Test
    fun requiresTheSizePlusHeadroomAndAtLeastOneGigabyte() {
        assertEquals(gemma3.sizeBytes + 512 * MIB, requiredFreeBytes(gemma3))
        assertEquals(e2b.sizeBytes + 512 * MIB, requiredFreeBytes(e2b))
        assertEquals(1024 * MIB, requiredFreeBytes(gemma3.copy(sizeBytes = 1)))
    }

    @Test
    fun bytesAlreadyOnDiskCountTowardsTheRequirement() {
        assertEquals(e2b.sizeBytes + 512 * MIB - 1000, requiredFreeBytes(e2b, 1000))
        assertEquals(512 * MIB, requiredFreeBytes(e2b, e2b.sizeBytes))
    }

    @Test
    fun recognisesAFullDisk() {
        assertTrue(FakeSpace().isOutOfSpace(IOException("write failed: ENOSPC (No space left on device)")))
        assertTrue(FakeSpace(free = 0).isOutOfSpace(IOException("write failed")))
        assertFalse(FakeSpace().isOutOfSpace(IOException("write failed")))
    }
}
