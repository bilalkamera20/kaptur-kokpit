package com.kaptur.kokpit.util

import android.app.Activity
import android.content.Context
import android.content.Intent
import com.kaptur.kokpit.KapturApp
import com.kaptur.kokpit.service.EzanAlarmScheduler
import com.kaptur.kokpit.service.EzanService
import com.kaptur.kokpit.service.PlaybackService
import com.kaptur.kokpit.service.WakeWordService

/**
 * Stops ALL background services, cancels pending Ezan alarms, and shuts down cleanly.
 */
object AppExitHelper {
    fun exitCompletely(context: Context, activity: Activity? = null) {
        val appCtx = context.applicationContext
        try {
            KapturApp.instance.prefs.appExplicitlyClosed = true
        } catch (_: Exception) {}

        try { EzanAlarmScheduler.cancel(appCtx) } catch (_: Exception) {}
        try { appCtx.stopService(Intent(appCtx, WakeWordService::class.java)) } catch (_: Exception) {}
        try { appCtx.stopService(Intent(appCtx, EzanService::class.java)) } catch (_: Exception) {}
        try {
            PlaybackService.activeInstance?.stopAndReleaseForExit()
            appCtx.stopService(Intent(appCtx, PlaybackService::class.java))
        } catch (_: Exception) {}

        activity?.let {
            try { it.finishAndRemoveTask() } catch (_: Exception) { it.finish() }
            it.window.decorView.postDelayed({
                android.os.Process.killProcess(android.os.Process.myPid())
            }, 250L)
        }
    }
}
