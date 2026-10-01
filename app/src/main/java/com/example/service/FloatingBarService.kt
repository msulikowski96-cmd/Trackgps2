package com.example.service

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.example.MainActivity
import com.example.R
import com.example.data.repository.TrackingRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

/**
 * Usługa pływającego paska (Floating Overlay Window) unoszącego się nad innymi aplikacjami
 * (np. Google Maps, Yanosik, nawigacja) z uprawnieniem SYSTEM_ALERT_WINDOW.
 */
class FloatingBarService : Service() {

    companion object {
        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context) {
            if (Settings.canDrawOverlays(context)) {
                val intent = Intent(context, FloatingBarService::class.java)
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, FloatingBarService::class.java)
            context.stopService(intent)
        }
    }

    private var windowManager: WindowManager? = null
    private var floatingView: View? = null
    private var params: WindowManager.LayoutParams? = null

    private val serviceScope = CoroutineScope(Dispatchers.Main + Job())
    private var stateJob: Job? = null
    private lateinit var repository: TrackingRepository

    private var isCollapsed = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        repository = TrackingRepository(applicationContext)

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        initFloatingBar()
        observeLiveTracking()
        _isRunning.value = true
    }

    @SuppressLint("InflateParams", "ClickableViewAccessibility")
    private fun initFloatingBar() {
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val inflater = LayoutInflater.from(this)
        floatingView = inflater.inflate(R.layout.layout_floating_bar, null)

        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 80
            y = 220
        }

        val root = floatingView?.findViewById<View>(R.id.floating_root) ?: return
        val expandedBar = floatingView?.findViewById<LinearLayout>(R.id.floating_expanded_bar)
        val collapsedBubble = floatingView?.findViewById<LinearLayout>(R.id.floating_collapsed_bubble)

        val btnPause = floatingView?.findViewById<ImageButton>(R.id.floating_btn_pause)
        val btnCheckpoint = floatingView?.findViewById<ImageButton>(R.id.floating_btn_checkpoint)
        val btnOpenApp = floatingView?.findViewById<ImageButton>(R.id.floating_btn_open_app)
        val btnClose = floatingView?.findViewById<ImageButton>(R.id.floating_btn_close)
        val infoClickable = floatingView?.findViewById<View>(R.id.floating_info_clickable)

        // Obsługa przeciągania palcem po ekranie (Drag and Drop)
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var isDragging = false

        val touchListener = View.OnTouchListener { _, event ->
            val p = params ?: return@OnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = p.x
                    initialY = p.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    isDragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) {
                        isDragging = true
                        p.x = initialX + dx
                        p.y = initialY + dy
                        try {
                            windowManager?.updateViewLayout(floatingView, p)
                        } catch (_: Exception) {}
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!isDragging) {
                        // Jeśli dotknięto bez przeciągania: przełącz zwijanie/rozwijanie
                        toggleCollapseState(expandedBar, collapsedBubble)
                    }
                    true
                }
                else -> false
            }
        }

        // Podpięcie przeciągania
        floatingView?.findViewById<ImageView>(R.id.floating_drag_icon)?.setOnTouchListener(touchListener)
        collapsedBubble?.setOnTouchListener(touchListener)
        infoClickable?.setOnClickListener {
            toggleCollapseState(expandedBar, collapsedBubble)
        }

        // Przycisk Pauza / Wznów
        btnPause?.setOnClickListener {
            val state = LocationTrackingService.liveState.value
            if (state.isTrackingActive) {
                if (state.isPaused) {
                    TrackingServiceController.resumeService(applicationContext)
                    Toast.makeText(this, "▶ Trasa wznowiona", Toast.LENGTH_SHORT).show()
                } else {
                    TrackingServiceController.pauseService(applicationContext)
                    Toast.makeText(this, "⏸ Trasa wstrzymana (Pauza)", Toast.LENGTH_SHORT).show()
                }
            } else {
                TrackingServiceController.startService(applicationContext)
                Toast.makeText(this, "▶ Rozpoczęto rejestrowanie trasy", Toast.LENGTH_SHORT).show()
            }
        }

        // Przycisk Jestem na punkcie
        btnCheckpoint?.setOnClickListener {
            val state = LocationTrackingService.liveState.value
            val lat = state.currentLatitude ?: 52.2297
            val lon = state.currentLongitude ?: 21.0122

            serviceScope.launch(Dispatchers.IO) {
                val session = repository.getActiveSession() ?: repository.getOrCreateTodaySession()
                val currentPlaces = repository.dao.getPlacesForSessionSync(session.id)
                val pointName = state.currentAddress ?: "Punkt trasy #${currentPlaces.size + 1}"
                repository.markPointOnRoute(
                    sessionId = session.id,
                    name = pointName,
                    category = "Punkt trasy",
                    note = "Zapisano z pływającego paska",
                    latitude = lat,
                    longitude = lon,
                    isPausedStop = state.isPaused
                )
            }
            Toast.makeText(this, "📍 Zapisano punkt na trasie!", Toast.LENGTH_SHORT).show()
        }

        // Przycisk Otwórz pełną aplikację
        btnOpenApp?.setOnClickListener {
            val appIntent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            startActivity(appIntent)
        }

        // Przycisk Schowaj pasek
        btnClose?.setOnClickListener {
            stopSelf()
        }

        try {
            windowManager?.addView(floatingView, params)
        } catch (e: Exception) {
            stopSelf()
        }
    }

    private fun toggleCollapseState(expandedBar: LinearLayout?, collapsedBubble: LinearLayout?) {
        isCollapsed = !isCollapsed
        if (isCollapsed) {
            expandedBar?.visibility = View.GONE
            collapsedBubble?.visibility = View.VISIBLE
        } else {
            expandedBar?.visibility = View.VISIBLE
            collapsedBubble?.visibility = View.GONE
        }
    }

    private fun observeLiveTracking() {
        stateJob?.cancel()
        stateJob = serviceScope.launch {
            LocationTrackingService.liveState.collect { state ->
                updateViewWithState(state)
            }
        }
    }

    private fun updateViewWithState(state: com.example.data.model.LiveTrackingState) {
        val root = floatingView ?: return

        val tvSpeed = root.findViewById<TextView>(R.id.floating_tv_speed) ?: return
        val tvStatus = root.findViewById<TextView>(R.id.floating_tv_status) ?: return
        val tvDetails = root.findViewById<TextView>(R.id.floating_tv_details) ?: return
        val btnPause = root.findViewById<ImageButton>(R.id.floating_btn_pause) ?: return
        val bubbleSpeed = root.findViewById<TextView>(R.id.floating_bubble_speed) ?: return

        val distKm = state.totalDistanceMeters / 1000.0
        val seconds = (state.trackingDurationMillis / 1000) % 60
        val minutes = (state.trackingDurationMillis / (1000 * 60)) % 60
        val hours = state.trackingDurationMillis / (1000 * 60 * 60)
        val timeFormatted = String.format(Locale.getDefault(), "%02d:%02d:%02d", hours, minutes, seconds)
        val distFormatted = String.format(Locale.getDefault(), "%.1f km", distKm)
        val speedVal = String.format(Locale.getDefault(), "%.0f", state.currentSpeedKmh)

        tvSpeed.text = "$speedVal km/h"
        bubbleSpeed.text = speedVal
        tvDetails.text = "$distFormatted • $timeFormatted"

        if (state.isTrackingActive) {
            if (state.isPaused) {
                tvStatus.text = "PAUZA"
                tvStatus.setBackgroundResource(R.drawable.widget_button_amber)
                btnPause.setImageResource(android.R.drawable.ic_media_play)
                btnPause.setBackgroundResource(R.drawable.widget_button_green)
            } else {
                tvStatus.text = "JAZDA"
                tvStatus.setBackgroundResource(R.drawable.floating_badge_status)
                btnPause.setImageResource(android.R.drawable.ic_media_pause)
                btnPause.setBackgroundResource(R.drawable.widget_button_amber)
            }
        } else {
            tvStatus.text = "STOP"
            tvStatus.setBackgroundColor(Color.parseColor("#64748B"))
            btnPause.setImageResource(android.R.drawable.ic_media_play)
            btnPause.setBackgroundResource(R.drawable.widget_button_green)
        }
    }

    override fun onDestroy() {
        _isRunning.value = false
        stateJob?.cancel()
        if (floatingView != null && windowManager != null) {
            try {
                windowManager?.removeView(floatingView)
            } catch (_: Exception) {}
            floatingView = null
        }
        super.onDestroy()
    }
}
