package com.mguarinos.fridgetorecipe

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.mguarinos.fridgetorecipe.ui.nav.AppNavigation
import com.mguarinos.fridgetorecipe.ui.settings.AppCompatLocales
import com.mguarinos.fridgetorecipe.ui.settings.ResourceDefaultStaples
import com.mguarinos.fridgetorecipe.ui.settings.syncLanguage
import com.mguarinos.fridgetorecipe.ui.theme.FridgeTheme
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as App).container
        // Picks up a language chosen in Android's per-app language settings.
        lifecycleScope.launch {
            container.settings.syncLanguage(AppCompatLocales, ResourceDefaultStaples(applicationContext))
        }
        setContent {
            FridgeTheme {
                AppNavigation(container)
            }
        }
    }
}
