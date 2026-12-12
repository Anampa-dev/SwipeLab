package dev.swipelab.agent.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import dev.swipelab.agent.model.TapPoints

/**
 * Ventanas del agente encima de la app de citas (TYPE_ACCESSIBILITY_OVERLAY, sin permiso extra):
 * - Tarjeta con la decisión de la IA y el porqué. No recibe toques.
 * - Botón redondo ⏸/▶ para pausar el modo automático.
 * - Pantalla de calibración: registra dónde están ❤ y ✗.
 */
class OverlayController(
    private val context: Context,
    private val onPauseToggle: () -> Unit,
) {
    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private var card: FrameLayout? = null
    private lateinit var badge: TextView
    private lateinit var reasons: TextView
    private lateinit var footer: TextView

    private var pauseButton: TextView? = null
    private var calibration: View? = null

    val isCalibrating: Boolean get() = calibration != null

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).toInt()

    /** Tamaño real de la pantalla en px (el mismo sistema de coordenadas que usan los gestos). */
    @Suppress("DEPRECATION")
    fun screenSize(): Point = Point().also { wm.defaultDisplay.getRealSize(it) }

    private fun rounded(color: String, radiusDp: Int, stroke: Boolean = false) = GradientDrawable().apply {
        cornerRadius = dp(radiusDp).toFloat()
        setColor(Color.parseColor(color))
        if (stroke) setStroke(dp(1), Color.parseColor("#55FFFFFF"))
    }

    private fun ensureCard() {
        if (card != null) return

        badge = TextView(context).apply {
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(10), dp(4), dp(10), dp(4))
        }
        reasons = TextView(context).apply {
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(0, dp(8), 0, 0)
        }
        footer = TextView(context).apply {
            setTextColor(Color.parseColor("#B8B3C7"))
            textSize = 11f
            setPadding(0, dp(6), 0, 0)
        }

        val inner = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded("#E6141219", 18, stroke = true)
            addView(badge, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(reasons)
            addView(footer)
        }

        val container = FrameLayout(context).apply {
            setPadding(dp(12), 0, dp(12), 0)
            addView(inner, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                // Mientras la tarjeta está a la vista la pantalla no se apaga:
                // el agente puede trabajar con el teléfono sobre la mesa.
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP
            y = dp(44)
        }

        wm.addView(container, lp)
        card = container
    }

    private fun ensurePauseButton() {
        if (pauseButton != null) return
        val button = TextView(context).apply {
            setTextColor(Color.WHITE)
            textSize = 20f
            gravity = Gravity.CENTER
            background = rounded("#E6141219", 28, stroke = true)
            setOnClickListener { onPauseToggle() }
            contentDescription = "Pausar o reanudar SwipeLab"
        }
        val lp = WindowManager.LayoutParams(
            dp(52), dp(52),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            x = dp(10)
        }
        wm.addView(button, lp)
        pauseButton = button
    }

    fun show(badgeText: String, badgeColor: String, reasonsText: String, footerText: String) {
        ensureCard()
        badge.text = badgeText
        badge.background = rounded(badgeColor, 12)
        reasons.text = reasonsText
        footer.text = footerText
        card?.visibility = View.VISIBLE
    }

    /** null = esconder el botón (modo asistente). */
    fun setPauseButton(paused: Boolean?) {
        if (paused == null) {
            pauseButton?.visibility = View.GONE
            return
        }
        ensurePauseButton()
        pauseButton?.text = if (paused) "▶" else "⏸"
        pauseButton?.visibility = View.VISIBLE
    }

    /** Transparentes (sin quitarlas) para que no salgan en la captura de pantalla. */
    fun setCaptureMode(capturing: Boolean) {
        val a = if (capturing) 0f else 1f
        card?.alpha = a
        pauseButton?.alpha = a
    }

    fun hide() {
        card?.visibility = View.GONE
        pauseButton?.visibility = View.GONE
    }

    @SuppressLint("ClickableViewAccessibility")
    fun startCalibration(appLabel: String, onDone: (TapPoints) -> Unit, onCancel: () -> Unit) {
        if (calibration != null) return
        hide()
        val size = screenSize()

        val message = TextView(context).apply {
            setTextColor(Color.WHITE)
            textSize = 17f
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = rounded("#F0141219", 18, stroke = true)
            text = "Calibrando $appLabel\n\n1 de 2 · Toca el botón ❤ (like)"
        }
        val cancel = TextView(context).apply {
            setTextColor(Color.parseColor("#FFB74D"))
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(12), dp(16), dp(12))
            text = "Cancelar"
        }
        val top = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(message)
            addView(cancel)
        }
        val frame = FrameLayout(context).apply {
            setBackgroundColor(Color.parseColor("#66000000"))
            addView(
                top,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP)
                    .apply { setMargins(dp(20), dp(90), dp(20), 0) },
            )
        }

        var likePoint: Pair<Float, Float>? = null
        cancel.setOnClickListener {
            removeCalibration()
            onCancel()
        }
        frame.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_UP) {
                val x = e.rawX / size.x
                val y = e.rawY / size.y
                val first = likePoint
                if (first == null) {
                    likePoint = x to y
                    message.text = "Calibrando $appLabel\n\n2 de 2 · Ahora toca el botón ✗ (pasar)"
                } else {
                    removeCalibration()
                    onDone(TapPoints(first.first, first.second, x, y))
                }
            }
            true
        }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        )
        wm.addView(frame, lp)
        calibration = frame
    }

    fun removeCalibration() {
        calibration?.let { runCatching { wm.removeView(it) } }
        calibration = null
    }

    fun destroy() {
        removeCalibration()
        card?.let { runCatching { wm.removeView(it) } }
        pauseButton?.let { runCatching { wm.removeView(it) } }
        card = null
        pauseButton = null
    }
}
