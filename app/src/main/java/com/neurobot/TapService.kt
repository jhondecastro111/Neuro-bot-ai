package com.neurobot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.os.Build
import android.view.Display
import android.view.accessibility.AccessibilityEvent

/** Performs taps/swipes for the bot. No root needed. Enable it in Accessibility settings. */
class TapService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: TapService? = null

        fun tap(x: Float, y: Float, cb: ((Boolean) -> Unit)? = null): Boolean =
            swipe(x, y, x, y, 60L, cb)

        /** Screenshot of the whole screen (Android 11+). Calls cb(null) on failure. */
        fun screenshot(cb: (Bitmap?) -> Unit) {
            val s = instance
            if (s == null || Build.VERSION.SDK_INT < 30) {
                cb(null)
                return
            }
            s.takeScreenshot(
                Display.DEFAULT_DISPLAY,
                s.mainExecutor,
                object : AccessibilityService.TakeScreenshotCallback {
                    override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                        val hw = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)
                        val bmp = hw?.copy(Bitmap.Config.ARGB_8888, false)
                        hw?.recycle()
                        result.hardwareBuffer.close()
                        cb(bmp)
                    }

                    override fun onFailure(errorCode: Int) {
                        cb(null)
                    }
                }
            )
        }

        fun swipe(
            x1: Float, y1: Float, x2: Float, y2: Float, ms: Long,
            cb: ((Boolean) -> Unit)? = null
        ): Boolean {
            val s = instance ?: return false
            val path = Path()
            path.moveTo(x1, y1)
            if (x1 != x2 || y1 != y2) path.lineTo(x2, y2)
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0L, ms))
                .build()
            return s.dispatchGesture(
                gesture,
                object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        cb?.invoke(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        cb?.invoke(false)
                    }
                },
                null
            )
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }
}
