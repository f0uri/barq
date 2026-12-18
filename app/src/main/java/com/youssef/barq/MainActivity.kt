package com.youssef.barq

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

/**
 * برق, drawn to the approved language: one field, one button, one player.
 *
 * A reel shared from Facebook or Instagram arrives in the same field as a pasted one, so the
 * share sheet and the clipboard are the same path.
 */
class MainActivity : ComponentActivity() {

    /**
     * The link the app was opened or re-opened with.
     *
     * The activity is singleTop, so a second share while برق is already open does not create a
     * new activity: it arrives in onNewIntent. That is why the field kept the first reel.
     */
    private var shared by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        shared = intent?.takeIf { it.action == Intent.ACTION_SEND }
            ?.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        setContent {
            BarqTheme() {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    BarqApp(shared)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val link = intent.takeIf { it.action == Intent.ACTION_SEND }
            ?.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        if (link.isNotBlank()) shared = link
    }
}
