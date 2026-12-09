package com.freebuff.olhar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.DisplayMetrics
import android.view.WindowManager

/**
 * Reads the screen with MediaProjection into the newest frame as a Bitmap.
 * The service that owns it must run as a mediaProjection foreground service.
 */
class ScreenCapture(private val ctx: Context) {

    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var thread: HandlerThread? = null

    var screenW = 1080
        private set
    var screenH = 1920
        private set
    var densityDpi = 320
        private set

    val active: Boolean get() = reader != null

    fun readScreenSize() {
        val wm = ctx.getSystemService(WindowManager::class.java)
        val m = DisplayMetrics()
        if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.maximumWindowMetrics.bounds
            m.widthPixels = b.width()
            m.heightPixels = b.height()
            m.densityDpi = ctx.resources.configuration.densityDpi
        } else {
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(m)
        }
        screenW = m.widthPixels
        screenH = m.heightPixels
        densityDpi = m.densityDpi
    }

    fun start(resultCode: Int, data: android.content.Intent): Boolean {
        stop()
        readScreenSize()
        return try {
            val mgr = ctx.getSystemService(MediaProjectionManager::class.java)
            val proj = mgr.getMediaProjection(resultCode, data) ?: return false
            val t = HandlerThread("olhar-capture").also { it.start() }
            thread = t
            val handler = Handler(t.looper)
            proj.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    stop()
                }
            }, handler)
            val r = ImageReader.newInstance(screenW, screenH, PixelFormat.RGBA_8888, 2)
            display = proj.createVirtualDisplay(
                "olhar",
                screenW,
                screenH,
                densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                r.surface,
                null,
                handler
            )
            projection = proj
            reader = r
            true
        } catch (e: Exception) {
            stop()
            false
        }
    }

    /** Newest frame, scaled down to [maxWidth]. Caller must recycle it. */
    fun latest(maxWidth: Int = 720): Bitmap? {
        val r = reader ?: return null
        val img = try {
            r.acquireLatestImage()
        } catch (e: Exception) {
            null
        } ?: return null
        return try {
            val plane = img.planes[0]
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadded = rowStride / pixelStride
            buffer.rewind()
            val padded = Bitmap.createBitmap(rowPadded, img.height, Bitmap.Config.ARGB_8888)
            padded.copyPixelsFromBuffer(buffer)
            val full = if (rowPadded == img.width) padded else
                Bitmap.createBitmap(padded, 0, 0, img.width, img.height)
            val scale = if (full.width > maxWidth) maxWidth.toFloat() / full.width else 1f
            if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    full,
                    (full.width * scale).toInt(),
                    (full.height * scale).toInt(),
                    true
                )
            } else {
                full
            }
        } catch (e: Exception) {
            null
        } finally {
            try {
                img.close()
            } catch (e: Exception) {
                // ignore
            }
        }
    }

    fun stop() {
        try {
            display?.release()
        } catch (e: Exception) {
            // ignore
        }
        display = null
        try {
            reader?.close()
        } catch (e: Exception) {
            // ignore
        }
        reader = null
        try {
            projection?.stop()
        } catch (e: Exception) {
            // ignore
        }
        projection = null
        thread?.quitSafely()
        thread = null
    }
}
