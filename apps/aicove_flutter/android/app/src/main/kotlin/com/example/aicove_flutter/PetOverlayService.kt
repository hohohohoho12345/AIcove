package com.example.aicove_flutter

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.ImageView
import kotlin.math.abs

class PetOverlayService : Service() {

    companion object {
        const val ACTION_START = "com.example.aicove_flutter.PET_START"
        const val ACTION_STOP = "com.example.aicove_flutter.PET_STOP"

        private const val CHANNEL_ID = "aicove_pet_overlay"
        private const val NOTIFICATION_ID = 1002
    }

    private lateinit var windowManager: WindowManager
    private var petView: ImageView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private var initialX = 0
    private var initialY = 0
    private var touchX = 0f
    private var touchY = 0f
    private var isDragging = false

    private val petWidthDp = 140
    private val petHeightDp = 200

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopPet()
                return START_NOT_STICKY
            }

            ACTION_START -> {
                startForegroundServiceNotification()
                showPet()
            }

            else -> {
                startForegroundServiceNotification()
                showPet()
            }
        }

        return START_STICKY
    }

    private fun showPet() {
        if (petView != null) return

        val density = resources.displayMetrics.density
        val width = (petWidthDp * density).toInt()
        val height = (petHeightDp * density).toInt()

        val imageView = ImageView(this).apply {
            setImageResource(R.drawable.pet_bigfish)
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = true
            contentDescription = "大肥魚桌寵"
        }

        val params = WindowManager.LayoutParams(
            width,
            height,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 30
            y = 180
        }

        imageView.setOnTouchListener { view, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    isDragging = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - touchX
                    val dy = event.rawY - touchY

                    val touchSlop = ViewConfiguration.get(this).scaledTouchSlop

                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                        isDragging = true
                    }

                    if (isDragging) {
                        params.x = initialX + dx.toInt()
                        params.y = initialY + dy.toInt()

                        try {
                            windowManager.updateViewLayout(view, params)
                        } catch (_: Exception) {
                        }
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (!isDragging) {
                        openAicove()
                    }
                    true
                }

                else -> true
            }
        }

        try {
            windowManager.addView(imageView, params)
            petView = imageView
            layoutParams = params
        } catch (_: Exception) {
            petView = null
            layoutParams = null
        }
    }

    private fun openAicove() {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        launchIntent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (launchIntent != null) {
            startActivity(launchIntent)
        }
    }

    private fun stopPet() {
        petView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }

        petView = null
        layoutParams = null

        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "大肥魚桌寵",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun startForegroundServiceNotification() {
        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }.apply {
            setContentTitle("大肥魚桌寵正在運行")
            setContentText("點擊桌寵可以返回 AIcove")
            setSmallIcon(R.drawable.ic_stat_aicove)
            setOngoing(true)
        }.build()

        startForeground(NOTIFICATION_ID, notification)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        petView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }
        petView = null
        layoutParams = null
        super.onDestroy()
    }
}