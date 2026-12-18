package com.priya.ai.service

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.os.Build
import android.view.Display
import kotlinx.coroutines.suspendCancellableCoroutine
import java.lang.ref.WeakReference
import kotlin.coroutines.resume

object ScreenGrab {
    private var ref: WeakReference<AccessibilityService>? = null

    fun set(s: AccessibilityService) {
        ref = WeakReference(s)
    }

    fun service(): AccessibilityService? = ref?.get()

    fun ready(): Boolean = Build.VERSION.SDK_INT >= 30 && ref?.get() != null

    suspend fun capture(): Bitmap? {
        val s = ref?.get() ?: return null
        if (Build.VERSION.SDK_INT < 30) return null
        return suspendCancellableCoroutine { cont ->
            try {
                s.takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    s.mainExecutor,
                    object : AccessibilityService.TakeScreenshotCallback {
                        override fun onSuccess(r: AccessibilityService.ScreenshotResult) {
                            val hw = Bitmap.wrapHardwareBuffer(r.hardwareBuffer, r.colorSpace)
                            val soft = hw?.copy(Bitmap.Config.ARGB_8888, false)
                            hw?.recycle()
                            r.hardwareBuffer.close()
                            if (cont.isActive) cont.resume(soft)
                        }

                        override fun onFailure(code: Int) {
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                )
            } catch (e: Exception) {
                if (cont.isActive) cont.resume(null)
            }
        }
    }
}
