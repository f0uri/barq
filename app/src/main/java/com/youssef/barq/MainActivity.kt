package com.youssef.barq

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

/**
 * برق, drawn to the approved language: one field, one button, one player.
 *
 * A reel shared from Facebook or Instagram arrives in the same field as a pasted one, so the
 * share sheet and the clipboard are the same path.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val shared = intent?.takeIf { it.action == Intent.ACTION_SEND }
            ?.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        setContent {
            BarqTheme() {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    BarqApp(shared)
                }
            }
        }
    }
}
