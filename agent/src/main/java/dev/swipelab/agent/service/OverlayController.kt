package dev.swipelab.agent.service

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import dev.swipelab.agent.engine.Decision
import dev.swipelab.agent.engine.Evaluation

/**
 * Tarjeta flotante encima de la app de citas. Usa TYPE_ACCESSIBILITY_OVERLAY,
 * así que no necesita el permiso "mostrar sobre otras apps". No recibe toques:
 * nunca bloquea la app de debajo.
 */
class OverlayController(private val context: Context) {

    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var root: FrameLayout? = null
    private lateinit var card: LinearLayout
    private lateinit var badge: TextView
    private lateinit var reasons: TextView
    private lateinit var footer: TextView

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).toInt()

    private fun ensureAttached() {
        if (root != null) return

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

        card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(Color.parseColor("#E6141219"))
                setStroke(dp(1), Color.parseColor("#55FFFFFF"))
            }
            addView(badge, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(reasons)
            addView(footer)
        }

        val container = FrameLayout(context).apply {
            setPadding(dp(12), 0, dp(12), 0)
            addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP
            y = dp(44)
        }

        wm.addView(container, lp)
        root = container
    }

    fun show(evaluation: Evaluation, appLabel: String, autoMode: Boolean, delayMs: Int) {
        ensureAttached()

        val color = when (evaluation.decision) {
            Decision.LIKE -> "#2E7D32"
            Decision.NOPE -> "#C62828"
            Decision.REVIEW -> "#B26A00"
        }
        badge.text = if (evaluation.decision == Decision.REVIEW) {
            evaluation.decision.label
        } else {
            "${evaluation.decision.label} · ${evaluation.score}%"
        }
        badge.background = GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(Color.parseColor(color))
        }

        reasons.text = evaluation.summary

        footer.text = when {
            autoMode && evaluation.decision != Decision.REVIEW ->
                "$appLabel · Automático: actúa en ${"%.1f".format(delayMs / 1000f)} s"
            autoMode -> "$appLabel · Automático: faltan datos, decide tú"
            else -> "$appLabel · Asistente: tú decides"
        }

        root?.visibility = View.VISIBLE
    }

    fun hide() {
        root?.visibility = View.GONE
    }

    fun destroy() {
        root?.let { runCatching { wm.removeView(it) } }
        root = null
    }
}
