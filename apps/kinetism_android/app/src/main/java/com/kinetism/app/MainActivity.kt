package com.kinetism.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kinetism.app.ui.KinetismRoot
import com.kinetism.ui.theme.KinetismTheme

class MainActivity : ComponentActivity() {
    private var deepLink by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // A recreated activity still carries its launch intent, whose link was already followed.
        if (savedInstanceState == null) deepLink = intent?.getStringExtra(EXTRA_DEEP_LINK)
        val container = (application as KinetismApplication).container
        setContent {
            KinetismTheme {
                KinetismRoot(container, deepLink, onDeepLinkHandled = { deepLink = null })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        deepLink = intent.getStringExtra(EXTRA_DEEP_LINK)
    }

    companion object {
        const val EXTRA_DEEP_LINK = "kinetism.deep_link"
    }
}
