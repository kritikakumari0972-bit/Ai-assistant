package com.vovatrix.ai

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * One-shot capture: every run consumes a fresh user-approved MediaProjection token
 * and creates exactly one VirtualDisplay. The captured image is returned to the app
 * as a local attachment; no upload occurs until the user sends a chat message.
 */
class ScreenCaptureService : Service() {
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var projectionCallback: MediaProjection.Callback? = null
    private val hasCaptured = AtomicBoolean(false)
    private val stopping = AtomicBoolean(false)

    override fun onCreate() {
        super.onCreate()
        startAsForeground()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopCapture()
            return START_NOT_STICKY
        }
        if (intent == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
        @Suppress("DEPRECATION")
        val resultData = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }
        if (resultCode != android.app.Activity.RESULT_OK || resultData == null) {
            stopCapture()
            return START_NOT_STICKY
        }
        beginCapture(resultCode, resultData)
        return START_NOT_STICKY
    }

    private fun startAsForeground() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Vovatrix screen capture",
                    NotificationManager.IMPORTANCE_LOW
                ).apply { description = "Shown only while a user-approved screen capture is active" }
            )
        }
        val open = PendingIntent.getActivity(
            this,
            711,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this,
            712,
            Intent(this, ScreenCaptureService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("Vovatrix screen capture")
            .setContentText("Capturing one frame after your approval.")
            .setContentIntent(open)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stop)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun beginCapture(resultCode: Int, resultData: Intent) {
        try {
            val manager = getSystemService(MediaProjectionManager::class.java)
            val mediaProjection = manager.getMediaProjection(resultCode, resultData)
            if (mediaProjection == null) {
                stopCapture()
                return
            }
            projection = mediaProjection

            val displayMetrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(displayMetrics)
            val width = displayMetrics.widthPixels.coerceAtLeast(1)
            val height = displayMetrics.heightPixels.coerceAtLeast(1)
            val density = displayMetrics.densityDpi

            thread = HandlerThread("VovatrixScreenCapture").apply { start() }
            handler = Handler(thread!!.looper)
            imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)

            projectionCallback = object : MediaProjection.Callback() {
                override fun onStop() {
                    stopCapture()
                }
            }
            mediaProjection.registerCallback(projectionCallback!!, handler)

            imageReader?.setOnImageAvailableListener({ source ->
                if (!hasCaptured.compareAndSet(false, true)) {
                    source.acquireLatestImage()?.close()
                    return@setOnImageAvailableListener
                }
                val image = source.acquireLatestImage()
                if (image == null) {
                    hasCaptured.set(false)
                    return@setOnImageAvailableListener
                }
                try {
                    saveImage(image)
                } catch (error: Exception) {
                    sendBroadcast(
                        Intent(ACTION_CAPTURE_FAILED)
                            .setPackage(packageName)
                            .putExtra(EXTRA_ERROR, error.message ?: "Could not save screen capture.")
                    )
                    stopCapture()
                } finally {
                    image.close()
                }
            }, handler)

            virtualDisplay = mediaProjection.createVirtualDisplay(
                "VovatrixOneShotCapture",
                width,
                height,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader!!.surface,
                null,
                handler
            )
        } catch (error: Exception) {
            sendBroadcast(
                Intent(ACTION_CAPTURE_FAILED)
                    .setPackage(packageName)
                    .putExtra(EXTRA_ERROR, error.message ?: "Screen capture could not start.")
            )
            stopCapture()
        }
    }

    private fun saveImage(image: Image) {
        val plane = image.planes.firstOrNull() ?: throw IllegalStateException("No screen image data was returned.")
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * image.width
        val paddedWidth = image.width + rowPadding / pixelStride
        val padded = Bitmap.createBitmap(paddedWidth, image.height, Bitmap.Config.ARGB_8888)
        padded.copyPixelsFromBuffer(buffer)
        val cropped = Bitmap.createBitmap(padded, 0, 0, image.width, image.height)
        padded.recycle()

        val folder = File(filesDir, "attachments").apply { mkdirs() }
        val target = File(folder, "screen-" + System.currentTimeMillis() + ".jpg")
        FileOutputStream(target).use { output ->
            cropped.compress(Bitmap.CompressFormat.JPEG, 88, output)
        }
        cropped.recycle()

        sendBroadcast(
            Intent(ACTION_CAPTURE_READY)
                .setPackage(packageName)
                .putExtra(EXTRA_PATH, target.absolutePath)
        )
        stopCapture()
    }

    private fun stopCapture() {
        if (!stopping.compareAndSet(false, true)) return
        try { virtualDisplay?.release() } catch (_: Exception) {}
        virtualDisplay = null
        try { imageReader?.close() } catch (_: Exception) {}
        imageReader = null
        try {
            projectionCallback?.let { projection?.unregisterCallback(it) }
            projection?.stop()
        } catch (_: Exception) {}
        projection = null
        projectionCallback = null
        try { thread?.quitSafely() } catch (_: Exception) {}
        thread = null
        handler = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    override fun onDestroy() {
        stopCapture()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "com.vovatrix.ai.action.STOP_SCREEN_CAPTURE"
        const val ACTION_CAPTURE_READY = "com.vovatrix.ai.action.SCREEN_CAPTURE_READY"
        const val ACTION_CAPTURE_FAILED = "com.vovatrix.ai.action.SCREEN_CAPTURE_FAILED"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        const val EXTRA_PATH = "capture_path"
        const val EXTRA_ERROR = "capture_error"
        private const val CHANNEL_ID = "vovatrix_screen_capture"
        private const val NOTIFICATION_ID = 712
    }
}
