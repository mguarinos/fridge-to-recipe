package com.mguarinos.fridgetorecipe.llm

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mguarinos.fridgetorecipe.App
import com.mguarinos.fridgetorecipe.model.ModelCatalog
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AndroidLlmTest {
    private val context: Context = ApplicationProvider.getApplicationContext<App>()

    @Test
    fun onlyTensorG5HasAnNpuVariant() {
        assertEquals("Google_Tensor_G5", npuVariantFor("Google", "Tensor G5"))
        assertEquals("Google_Tensor_G5", npuVariantFor("google", " tensor g5 "))
        assertNull(npuVariantFor("Google", "Tensor G4"))
        assertNull(npuVariantFor("Google", "Tensor G6"))
        assertNull(npuVariantFor("QTI", "SM8750"))
        assertNull(npuVariantFor("unknown", "unknown"))
    }

    @Test
    fun selfTestResultsSurviveInTheDataStore() = runBlocking {
        val store = DataStoreNpuResultStore(context)
        val record = NpuRecord("key", NpuStatus.FAILED, "message")
        store.write("model", record)
        assertEquals(record, store.observe("model").first())
        assertNull(store.observe("other").first())
        store.clear("model")
        assertNull(store.observe("model").first())
    }

    @Test
    fun resultKeyCoversModelFileAppVersionAndBuild() {
        val spec = ModelCatalog.byId(ModelCatalog.GEMMA4_E2B_NPU_G5)
        val key = npuResultKey(spec, 1, "a")
        assertTrue(spec.sha256 in key)
        assertNotEquals(key, npuResultKey(spec, 2, "a"))
        assertNotEquals(key, npuResultKey(spec, 1, "b"))
        assertNotEquals(key, npuResultKey(spec.copy(sha256 = "other"), 1, "a"))
    }

    @Test
    fun containerBuildsTheLlmObjectsWithoutLoadingTheNativeLibrary() {
        val container = ApplicationProvider.getApplicationContext<App>().container
        assertEquals(EngineState.Unloaded, container.engineManager.state.value)
        assertEquals(false, container.npuProbe.running.value)
    }
}
