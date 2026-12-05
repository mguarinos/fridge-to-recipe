package com.mguarinos.fridgetorecipe.model

import android.content.Context
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.core.app.ApplicationProvider
import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.model.token.TOKEN_STORE_NAME
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.xmlpull.v1.XmlPullParser

@RunWith(RobolectricTestRunner::class)
class BackupRulesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val tokenPath = context.preferencesDataStoreFile(TOKEN_STORE_NAME).relativeTo(context.filesDir).path

    private val required = setOf(
        "file:models/",
        "file:$tokenPath",
        "database:fridge-to-recipe.db",
        "database:fridge-to-recipe.db-wal",
        "database:fridge-to-recipe.db-shm"
    )

    /** The `domain:path` exclusions found in each section of [resource]. */
    private fun exclusions(resource: Int, sections: Set<String>): Map<String, Set<String>> {
        val parser = context.resources.getXml(resource)
        val found = mutableMapOf<String, MutableSet<String>>()
        var section = ""
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG) continue
            if (parser.name in sections) section = parser.name
            if (parser.name == "exclude") {
                found.getOrPut(section) { mutableSetOf() }
                    .add("${parser.getAttributeValue(null, "domain")}:${parser.getAttributeValue(null, "path")}")
            }
        }
        return found
    }

    @Test
    fun legacyBackupExcludesModelsTokenAndRecipes() {
        val rules = exclusions(R.xml.backup_rules, setOf("full-backup-content")).getValue("full-backup-content")

        assertTrue(rules.toString(), rules.containsAll(required))
    }

    @Test
    fun cloudBackupAndDeviceTransferExcludeModelsTokenAndRecipes() {
        val sections = setOf("cloud-backup", "device-transfer")
        val rules = exclusions(R.xml.data_extraction_rules, sections)

        assertEquals(sections, rules.keys)
        rules.values.forEach { assertTrue(it.toString(), it.containsAll(required)) }
    }
}
