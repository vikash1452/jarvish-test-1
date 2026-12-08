package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.ScreenTargetNode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.abs

private const val TAG = "JarvisFloatingOrb"
private const val CHANNEL_ID = "jarvis_floating_orb_channel"
private const val NOTIFICATION_ID = 4201

/**
 * Floating Conversational Orb & Numbered Screen Overlay Service matching h4harshill/jarvis-android.
 * Renders a draggable cyan JARVIS orb over other apps and draws numbered badges (#1..#N)
 * over interactive screen nodes when "Show numbers" is active.
 */
class JarvisFloatingOrbService : Service() {

    private var windowManager: WindowManager? = null
    private var orbView: View? = null
    private var orbLayoutParams: WindowManager.LayoutParams? = null
    private val numberBadgeViews = mutableListOf<View>()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
        windowManager = getSystemService(Context.WINDOW_SERVICE) as? WindowManager

        if (Settings.canDrawOverlays(this)) {
            attachFloatingOrb()
            observeNumberedTargets()
            _isRunning.value = true
        } else {
            Log.w(TAG, "SYSTEM_ALERT_WINDOW not granted; stopping floating orb service.")
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        _isRunning.value = false
        clearNumberBadges()
        removeFloatingOrb()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun attachFloatingOrb() {
        val wm = windowManager ?: return
        val dp = resources.displayMetrics.density
        val orbSizePx = (60 * dp).toInt()

        val container = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#E606111C"))
                setStroke((2.5f * dp).toInt(), Color.parseColor("#00E5FF"))
            }
            elevation = 12 * dp
            contentDescription = "Jarvis Floating Voice Orb"
        }

        val label = TextView(this).apply {
            text = "J"
            setTextColor(Color.parseColor("#00E5FF"))
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        container.addView(
            label,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            orbSizePx,
            orbSizePx,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (16 * dp).toInt()
            y = (220 * dp).toInt()
        }

        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        container.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) {
                        moved = true
                        params.x = initialX + dx
                        params.y = initialY + dy
                        runCatching { wm.updateViewLayout(container, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        triggerJarvisVoiceFromOrb()
                    }
                    true
                }
                else -> false
            }
        }

        runCatching {
            wm.addView(container, params)
            orbView = container
            orbLayoutParams = params
        }.onFailure {
            Log.e(TAG, "Failed to add floating orb view", it)
        }
    }

    private fun triggerJarvisVoiceFromOrb() {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            action = ACTION_TRIGGER_VOICE
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(launchIntent)
    }

    private fun observeNumberedTargets() {
        serviceScope.launch {
            combine(
                JarvisAccessibilityService.showNumbersActive,
                JarvisAccessibilityService.screenTargets
            ) { active, targets ->
                if (active) targets else emptyList()
            }.collect { targets ->
                renderNumberBadges(targets)
            }
        }
    }

    private fun renderNumberBadges(targets: List<ScreenTargetNode>) {
        clearNumberBadges()
        if (targets.isEmpty() || !Settings.canDrawOverlays(this)) return
        val wm = windowManager ?: return
        val dp = resources.displayMetrics.density
        val badgeSize = (28 * dp).toInt()

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        targets.take(20).forEach { target ->
            val badge = TextView(this).apply {
                text = target.index.toString()
                setTextColor(Color.parseColor("#06111C"))
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(
                        if (target.isSensitive) Color.parseColor("#F59E0B")
                        else Color.parseColor("#00E5FF")
                    )
                    setStroke((1.5f * dp).toInt(), Color.parseColor("#06111C"))
                }
            }

            val params = WindowManager.LayoutParams(
                badgeSize,
                badgeSize,
                overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = target.boundsLeft.coerceAtLeast(0)
                y = target.boundsTop.coerceAtLeast(0)
            }

            runCatching {
                wm.addView(badge, params)
                numberBadgeViews.add(badge)
            }
        }
    }

    private fun clearNumberBadges() {
        val wm = windowManager ?: return
        numberBadgeViews.forEach { view ->
            runCatching { wm.removeView(view) }
        }
        numberBadgeViews.clear()
    }

    private fun removeFloatingOrb() {
        val wm = windowManager ?: return
        orbView?.let { view ->
            runCatching { wm.removeView(view) }
        }
        orbView = null
        orbLayoutParams = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.floating_orb_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.floating_orb_channel_description)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, JarvisFloatingOrbService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Jarvis Floating Orb Active")
            .setContentText("Tap the cyan orb anywhere to speak a command.")
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Hide Orb", stopIntent)
            .build()
    }

    companion object {
        const val ACTION_STOP = "com.example.jarvis.STOP_FLOATING_ORB"
        const val ACTION_TRIGGER_VOICE = "com.example.jarvis.TRIGGER_VOICE"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, JarvisFloatingOrbService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, JarvisFloatingOrbService::class.java))
        }
    }
}
