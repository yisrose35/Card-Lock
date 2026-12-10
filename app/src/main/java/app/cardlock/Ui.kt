package app.cardlock

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

object Ui {
    val BG = Color.parseColor("#0B1020")
    val CARD = Color.parseColor("#151B2E")
    val STROKE = Color.parseColor("#232B45")
    val TEXT = Color.parseColor("#F3F4F8")
    val MUTED = Color.parseColor("#8B93AD")
    val ACCENT = Color.parseColor("#6366F1")
    val GREEN = Color.parseColor("#34D399")
    val AMBER = Color.parseColor("#FBBF24")
    val RED = Color.parseColor("#F87171")

    fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density + 0.5f).toInt()

    fun shape(c: Context, color: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(c, radius).toFloat()
        if (stroke != null) setStroke(dp(c, 1), stroke)
    }

    private fun ripple(c: Context, content: GradientDrawable, radius: Int) =
        RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), content, shape(c, Color.WHITE, radius))

    fun style(a: Activity) {
        a.window.statusBarColor = BG
        a.window.navigationBarColor = BG
        a.window.decorView.setBackgroundColor(BG)
    }

    fun page(a: Activity): LinearLayout {
        style(a)
        val col = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(a, 20), dp(a, 24), dp(a, 20), dp(a, 32))
        }
        a.setContentView(ScrollView(a).apply { setBackgroundColor(BG); isFillViewport = true; addView(col) })
        return col
    }

    fun lp(c: Context, top: Int = 0, w: Int = ViewGroup.LayoutParams.MATCH_PARENT) =
        LinearLayout.LayoutParams(w, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(c, top) }

    fun label(c: Context, text: String, sp: Float = 15f, color: Int = TEXT, bold: Boolean = false) =
        TextView(c).apply {
            this.text = text; textSize = sp; setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

    fun card(c: Context) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(c, 18), dp(c, 18), dp(c, 18), dp(c, 18))
        background = shape(c, CARD, 18, STROKE)
    }

    fun button(c: Context, text: String, primary: Boolean = true, onClick: () -> Unit) = TextView(c).apply {
        this.text = text
        textSize = 16f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setTextColor(if (primary) Color.WHITE else TEXT)
        setPadding(dp(c, 16), dp(c, 14), dp(c, 16), dp(c, 14))
        background = ripple(c, if (primary) shape(c, ACCENT, 14) else shape(c, Color.TRANSPARENT, 14, STROKE), 14)
        isClickable = true
        setOnClickListener { onClick() }
    }

    fun chip(c: Context, text: String, color: Int) = TextView(c).apply {
        this.text = text
        textSize = 11f
        typeface = Typeface.DEFAULT_BOLD
        letterSpacing = 0.06f
        setTextColor(color)
        setPadding(dp(c, 10), dp(c, 4), dp(c, 10), dp(c, 4))
        background = shape(c, (color and 0x00FFFFFF) or (0x26 shl 24), 20)
    }

    fun input(c: Context, hint: String) = EditText(c).apply {
        this.hint = hint
        setHintTextColor(MUTED)
        setTextColor(TEXT)
        textSize = 17f
        isSingleLine = true
        setPadding(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 12))
        background = shape(c, CARD, 14, STROKE)
    }

    fun tint(s: Switch) {
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        s.thumbTintList = ColorStateList(states, intArrayOf(Color.WHITE, Color.parseColor("#9CA3AF")))
        s.trackTintList = ColorStateList(states, intArrayOf(ACCENT, Color.parseColor("#374151")))
    }
}

fun LinearLayout.put(v: View, top: Int = 0): View {
    addView(v, Ui.lp(context, top))
    return v
}
