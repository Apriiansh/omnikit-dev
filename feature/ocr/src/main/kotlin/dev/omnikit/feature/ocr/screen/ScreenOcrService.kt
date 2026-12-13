package dev.omnikit.feature.ocr.screen

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import dagger.hilt.android.AndroidEntryPoint
import dev.omnikit.feature.ocr.engine.OcrEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlin.math.abs

/**
 * Foreground service that hosts the floating screen-scan bubble and captures
 * a single screen frame on tap using MediaProjection + ML Kit OCR.
 */
@AndroidEntryPoint
class ScreenOcrService : Service() {
    @Inject
    lateinit var ocrEngine: OcrEngine

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowManager: WindowManager
    private var mediaProjection: MediaProjection? = null
    private var bubbleView: View? = null
    private var resultPanelView: View? = null
    private var isCapturing = false

    private val projectionCallback =
        object : MediaProjection.Callback() {
            override fun onStop() {
                stopSelf()
            }
        }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        startAsForeground()

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        val data =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent?.getParcelableExtra(EXTRA_RESULT_DATA)
            }

        if (resultCode != Activity.RESULT_OK || data == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjection?.unregisterCallback(projectionCallback)
        mediaProjection?.stop()
        mediaProjection =
            manager.getMediaProjection(resultCode, data)?.also { projection ->
                projection.registerCallback(projectionCallback, Handler(Looper.getMainLooper()))
            }

        if (mediaProjection == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        runningState.value = true
        showFloatingBubble()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        runningState.value = false
        removeOverlayViews()
        mediaProjection?.unregisterCallback(projectionCallback)
        mediaProjection?.stop()
        mediaProjection = null
        scope.cancel()
        super.onDestroy()
    }

    private fun startAsForeground() {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val channel =
            NotificationChannel(
                CHANNEL_ID,
                "Screen text scanner",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Active while the floating screen OCR bubble is shown"
            }
        manager.createNotificationChannel(channel)

        val stopIntent = Intent(this, ScreenOcrService::class.java).apply { action = ACTION_STOP }
        val stopPending =
            PendingIntent.getService(
                this,
                0,
                stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        val notification: Notification =
            NotificationCompat
                .Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_menu_search)
                .setContentTitle("Screen scanner active")
                .setContentText("Tap the floating Scan bubble to extract text")
                .setOngoing(true)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopPending)
                .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun showFloatingBubble() {
        if (bubbleView != null) return
        val dp = resources.displayMetrics.density
        val sizePx = (56 * dp).toInt()

        val label =
            TextView(this).apply {
                text = "OCR"
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                gravity = Gravity.CENTER
                background =
                    GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.parseColor("#1D4ED8"))
                        setStroke((1.5f * dp).toInt(), Color.parseColor("#66FFFFFF"))
                    }
            }

        val params =
            WindowManager
                .LayoutParams(
                    sizePx,
                    sizePx,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                    PixelFormat.TRANSLUCENT,
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = (16 * dp).toInt()
                    y = (220 * dp).toInt()
                }

        attachDragAndTap(label, params)
        bubbleView = label
        windowManager.addView(label, params)
    }

    private fun attachDragAndTap(
        view: View,
        params: WindowManager.LayoutParams,
    ) {
        var initialX = 0
        var initialY = 0
        var downX = 0f
        var downY = 0f
        var moved = false

        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    downX = event.rawX
                    downY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downX).toInt()
                    val dy = (event.rawY - downY).toInt()
                    if (abs(dx) > 8 || abs(dy) > 8) moved = true
                    params.x = initialX + dx
                    params.y = initialY + dy
                    windowManager.updateViewLayout(view, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) triggerCapture()
                    true
                }
                else -> false
            }
        }
    }

    private fun triggerCapture() {
        if (isCapturing) return
        val projection = mediaProjection ?: return
        isCapturing = true
        removeResultPanel()

        scope.launch {
            bubbleView?.visibility = View.INVISIBLE
            delay(180)
            @Suppress("TooGenericExceptionCaught")
            try {
                val bitmap = captureSingleFrame(projection)
                bubbleView?.visibility = View.VISIBLE
                if (bitmap == null) {
                    Toast.makeText(this@ScreenOcrService, "Screen capture failed", Toast.LENGTH_SHORT).show()
                } else {
                    try {
                        val result = ocrEngine.recognizeBitmap(bitmap)
                        val text = result.fullText.ifBlank { "No text found on screen." }
                        showResultPanel(text)
                    } finally {
                        bitmap.recycle()
                    }
                }
            } catch (e: Exception) {
                bubbleView?.visibility = View.VISIBLE
                Toast.makeText(this@ScreenOcrService, e.message ?: "Scan failed", Toast.LENGTH_SHORT).show()
            } finally {
                isCapturing = false
            }
        }
    }

    private suspend fun captureSingleFrame(projection: MediaProjection): Bitmap? =
        withContext(Dispatchers.IO) {
            val metrics = resources.displayMetrics
            val width = metrics.widthPixels.coerceAtLeast(1)
            val height = metrics.heightPixels.coerceAtLeast(1)
            val density = metrics.densityDpi

            val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            var virtualDisplay: VirtualDisplay? = null
            try {
                suspendCancellableCoroutine<Bitmap?> { cont ->
                    val handler = Handler(Looper.getMainLooper())
                    reader.setOnImageAvailableListener({ r ->
                        val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
                        r.setOnImageAvailableListener(null, null)
                        val bmp =
                            try {
                                val plane = image.planes[0]
                                val buffer = plane.buffer
                                val pixelStride = plane.pixelStride
                                val rowStride = plane.rowStride
                                val rowPadding = rowStride - pixelStride * width
                                val raw =
                                    Bitmap.createBitmap(
                                        width + rowPadding / pixelStride,
                                        height,
                                        Bitmap.Config.ARGB_8888,
                                    )
                                raw.copyPixelsFromBuffer(buffer)
                                val cropped = Bitmap.createBitmap(raw, 0, 0, width, height)
                                raw.recycle()
                                cropped
                            } finally {
                                image.close()
                            }
                        if (cont.isActive) cont.resume(bmp)
                    }, handler)

                    virtualDisplay =
                        projection.createVirtualDisplay(
                            "omnikit_screen_ocr",
                            width,
                            height,
                            density,
                            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                            reader.surface,
                            null,
                            handler,
                        )
                }
            } finally {
                virtualDisplay?.release()
                reader.close()
            }
        }

    private fun showResultPanel(extractedText: String) {
        removeResultPanel()
        val dp = resources.displayMetrics.density
        val pad = (16 * dp).toInt()

        val container =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(pad, pad, pad, pad)
                background =
                    GradientDrawable().apply {
                        cornerRadius = 16 * dp
                        setColor(Color.parseColor("#17181D"))
                        setStroke((1 * dp).toInt(), Color.parseColor("#33FFFFFF"))
                    }
            }

        val header =
            TextView(this).apply {
                text = "Extracted text"
                setTextColor(Color.parseColor("#F2F3F6"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            }

        val scroll =
            ScrollView(this).apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (220 * dp).toInt())
            }
        val body =
            TextView(this).apply {
                text = extractedText
                setTextColor(Color.parseColor("#C6C8D0"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTextIsSelectable(true)
                setPadding(0, (8 * dp).toInt(), 0, (8 * dp).toInt())
            }
        scroll.addView(body)

        container.addView(header)
        container.addView(scroll)
        container.addView(buildResultActionsRow(extractedText, dp))

        val widthPx = (resources.displayMetrics.widthPixels * 0.9f).toInt()
        val params =
            WindowManager
                .LayoutParams(
                    widthPx,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                    PixelFormat.TRANSLUCENT,
                ).apply {
                    gravity = Gravity.CENTER
                }

        resultPanelView = container
        windowManager.addView(container, params)
    }

    private fun buildResultActionsRow(
        extractedText: String,
        dp: Float,
    ): LinearLayout {
        val actions =
            LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, (12 * dp).toInt(), 0, 0)
            }
        actions.addView(
            Button(this).apply {
                text = "Copy"
                setOnClickListener {
                    val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("OCR text", extractedText))
                    Toast.makeText(this@ScreenOcrService, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                }
            },
        )
        actions.addView(
            Button(this).apply {
                text = "Close"
                setOnClickListener { removeResultPanel() }
            },
        )
        actions.addView(
            Button(this).apply {
                text = "Stop bubble"
                setOnClickListener { stopSelf() }
            },
        )
        return actions
    }

    private fun removeResultPanel() {
        resultPanelView?.let { runCatching { windowManager.removeView(it) } }
        resultPanelView = null
    }

    private fun removeOverlayViews() {
        removeResultPanel()
        bubbleView?.let { runCatching { windowManager.removeView(it) } }
        bubbleView = null
    }

    companion object {
        private const val CHANNEL_ID = "omnikit_screen_ocr"
        private const val NOTIF_ID = 4201
        private const val ACTION_STOP = "dev.omnikit.action.STOP_SCREEN_OCR"
        private const val EXTRA_RESULT_CODE = "result_code"
        private const val EXTRA_RESULT_DATA = "result_data"

        private val runningState = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = runningState.asStateFlow()

        fun startIntent(
            context: Context,
            resultCode: Int,
            data: Intent,
        ): Intent =
            Intent(context, ScreenOcrService::class.java).apply {
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
            }

        fun stopIntent(context: Context): Intent =
            Intent(context, ScreenOcrService::class.java).apply {
                action = ACTION_STOP
            }
    }
}
