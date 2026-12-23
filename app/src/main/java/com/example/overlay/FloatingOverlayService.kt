package com.example.overlay

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import com.example.MainActivity
import com.example.R
import com.example.notifications.OfferAlertManager
import kotlin.math.abs

/**
 * Acceso flotante opcional durante el turno.
 * Desactivado por defecto; se retira automáticamente al desconectar, salir o revocar permiso.
 */
class FloatingOverlayService : Service() {
  private var windowManager: WindowManager? = null
  private var bubbleView: View? = null

  @SuppressLint("ClickableViewAccessibility")
  override fun onCreate() {
    super.onCreate()
    if (!Settings.canDrawOverlays(this)) {
      stopSelf()
      return
    }
    windowManager = getSystemService(WindowManager::class.java)
    val sizePx = dp(52)
    val padPx = dp(10)

    val view = ImageView(this).apply {
      setImageResource(R.mipmap.ic_launcher_round)
      contentDescription = getString(R.string.floating_bubble_cd)
      setPadding(padPx, padPx, padPx, padPx)
      background = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(Color.parseColor("#078057"))
        setStroke(dp(2), Color.WHITE)
      }
      elevation = dp(6).toFloat()
    }

    val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    } else {
      @Suppress("DEPRECATION")
      WindowManager.LayoutParams.TYPE_PHONE
    }

    val params = WindowManager.LayoutParams(
      sizePx,
      sizePx,
      type,
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
      PixelFormat.TRANSLUCENT,
    ).apply {
      gravity = Gravity.TOP or Gravity.START
      x = dp(16)
      y = dp(220)
    }

    var startX = 0
    var startY = 0
    var touchX = 0f
    var touchY = 0f
    var dragged = false

    view.setOnTouchListener { _, event ->
      when (event.action) {
        MotionEvent.ACTION_DOWN -> {
          startX = params.x
          startY = params.y
          touchX = event.rawX
          touchY = event.rawY
          dragged = false
          true
        }
        MotionEvent.ACTION_MOVE -> {
          val dx = (event.rawX - touchX).toInt()
          val dy = (event.rawY - touchY).toInt()
          if (abs(dx) > 10 || abs(dy) > 10) dragged = true
          params.x = startX + dx
          params.y = startY + dy
          try {
            windowManager?.updateViewLayout(view, params)
          } catch (_: Exception) {
          }
          true
        }
        MotionEvent.ACTION_UP -> {
          if (!dragged) {
            val open = Intent(this, MainActivity::class.java).apply {
              flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
              putExtra(OfferAlertManager.EXTRA_OPEN_TRIPS, true)
            }
            startActivity(open)
          } else if (event.rawY > resources.displayMetrics.heightPixels - dp(120)) {
            // Arrastrar al borde inferior descarta la burbuja
            stopSelf()
          }
          true
        }
        else -> false
      }
    }

    bubbleView = view
    try {
      windowManager?.addView(view, params)
    } catch (_: Exception) {
      stopSelf()
    }
  }

  override fun onDestroy() {
    bubbleView?.let { v ->
      try {
        windowManager?.removeView(v)
      } catch (_: Exception) {
      }
    }
    bubbleView = null
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  private fun dp(value: Int): Int =
    TypedValue.applyDimension(
      TypedValue.COMPLEX_UNIT_DIP,
      value.toFloat(),
      resources.displayMetrics,
    ).toInt()

  companion object {
    fun startIfAllowed(context: Context) {
      if (Settings.canDrawOverlays(context)) {
        context.startService(Intent(context, FloatingOverlayService::class.java))
      }
    }

    fun stop(context: Context) {
      context.stopService(Intent(context, FloatingOverlayService::class.java))
    }
  }
}
