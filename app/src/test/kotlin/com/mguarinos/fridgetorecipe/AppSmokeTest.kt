package com.mguarinos.fridgetorecipe

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mguarinos.fridgetorecipe.model.ModelCatalog
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppSmokeTest {
    @Test
    fun everyCatalogModelHasAName() {
        val context = ApplicationProvider.getApplicationContext<App>()
        assertEquals(3, ModelCatalog.all.map { context.getString(it.displayNameRes) }.distinct().size)
    }
}
