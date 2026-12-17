package com.youssef.barq

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * The tap he feels and hears.
 *
 * A premium interface is not only what is on the screen: the system click is the sound the phone
 * already uses for its own controls, and the haptic is short enough to be felt rather than
 * noticed. Both are wrapped: a device without a vibrator is not a crash.
 */
object Feedback {

    fun tap(context: Context) {
        sound(context)
        haptic(context, 10L)
    }

    fun soft(context: Context) {
        haptic(context, 6L)
    }

    fun error(context: Context) {
        haptic(context, 24L)
    }

    private fun sound(context: Context) {
        runCatching {
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            audio.playSoundEffect(AudioManager.FX_KEY_CLICK, 0.4f)
        }
    }

    private fun haptic(context: Context, millis: Long) {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                manager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return
            if (!vibrator.hasVibrator()) return
            vibrator.vibrate(VibrationEffect.createOneShot(millis, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }
}
