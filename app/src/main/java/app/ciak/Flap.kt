package app.ciak

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * La linguetta che si apre sopra un'icona: una riga per voce, con le scelte in fila. Quello che si tocca vale subito e si
 * vede sul video, che resta scoperto; si chiude toccando fuori, di nuovo l'icona, o con indietro.
 */
class Flap(private val activity: Activity, private val ui: Ui, private val anchor: View, private val onClose: () -> Unit) {
    /** Una scelta: la scritta, o un pallino colorato con la scritta solo per chi non vede. */
    class Option(val label: String, val dot: Int? = null)

    private val card = ui.column().apply {
        background = ui.rounded(0xFC141B27.toInt(), 14).apply { setStroke(ui.dp(1), 0xFF2B3950.toInt()) }
        setPadding(ui.dp(14), ui.dp(8), ui.dp(6), ui.dp(8))
        isClickable = true
    }
    private val paints = ArrayList<() -> Unit>()
    private val reveals = ArrayList<(Boolean) -> Unit>()
    private var root: FrameLayout? = null

    fun row(title: String, options: List<Option>, live: () -> Boolean = { true }, now: () -> Int, pick: (Int) -> Unit) {
        val line = ui.row()
        line.addView(ui.text(title, 12.5f, ui.color(R.color.on_header_muted), bold = true).apply {
            maxLines = 1
            setAutoSizeTextTypeUniformWithConfiguration(8, 12, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
            gravity = Gravity.CENTER_VERTICAL
        }, LinearLayout.LayoutParams(ui.dp(66), ui.dp(34)))
        val chips = ui.row()
        val views = options.mapIndexed { i, option ->
            val chip = TextView(activity).apply {
                gravity = Gravity.CENTER
                contentDescription = "$title: ${option.label}"
                if (option.dot == null) {
                    text = option.label
                    textSize = 11.5f
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                    isAllCaps = true
                    letterSpacing = 0.08f
                    maxLines = 1
                    minWidth = ui.dp(46)
                    setPadding(ui.dp(12), 0, ui.dp(12), 0)
                }
                setOnClickListener {
                    pick(i)
                    paint()
                    reveals.forEach { it(true) }
                }
            }
            chips.addView(chip, LinearLayout.LayoutParams(if (option.dot == null) ui.wrap else ui.dp(46), ui.dp(34)).apply { rightMargin = ui.dp(6) })
            chip
        }
        val scroll = HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
            // sfuma dove la fila continua
            isHorizontalFadingEdgeEnabled = true
            setFadingEdgeLength(ui.dp(24))
            addView(chips)
        }
        line.addView(scroll, LinearLayout.LayoutParams(0, ui.wrap, 1f))
        card.addView(line, LinearLayout.LayoutParams(ui.match, ui.wrap).apply { topMargin = ui.dp(4); bottomMargin = ui.dp(4) })
        paints += {
            val at = now()
            line.alpha = if (live()) 1f else 0.5f
            views.forEachIndexed { i, chip ->
                val on = i == at
                chip.isSelected = on
                val dot = options[i].dot
                chip.background = if (dot == null) ui.square(if (on) 0x333DA9FF else 0xFF0C1119.toInt(), if (on) ui.color(R.color.primary) else 0xFF2A3546.toInt())
                    else GradientDrawable().apply {
                        setColor(dot)
                        cornerRadius = ui.dpf(3f)
                        setStroke(ui.dp(if (on) 3 else 8), if (on) 0xFFFFFFFF.toInt() else 0xFF26334A.toInt())
                    }
                if (dot == null) chip.setTextColor(ColorStateList.valueOf(if (on) 0xFF5CBBFF.toInt() else ui.color(R.color.on_header)))
            }
        }
        // la scelta fatta si vede intera anche se è in fondo alla fila, con un po' di quella accanto
        fun reveal(smooth: Boolean) {
            val chip = views.getOrNull(now()) ?: return
            val beside = ui.dp(40)
            val x = scroll.scrollX.coerceAtMost(chip.left - beside).coerceAtLeast(chip.right + beside - scroll.width).coerceAtLeast(0)
            if (smooth) scroll.smoothScrollTo(x, 0) else scroll.scrollTo(x, 0)
        }
        reveals += ::reveal
    }

    /** Una riga di spiegazione, che c'è solo quando serve. */
    fun note(text: String, needed: () -> Boolean) {
        val view = ui.text(text, 11.5f, ui.color(R.color.on_header_muted))
        card.addView(view, LinearLayout.LayoutParams(ui.match, ui.wrap).apply { bottomMargin = ui.dp(4); rightMargin = ui.dp(8) })
        paints += { view.visibility = if (needed()) View.VISIBLE else View.GONE }
    }

    fun paint() = paints.forEach { it() }

    fun show() {
        val area = activity.findViewById<View>(android.R.id.content) as ViewGroup
        val strip = anchor.parent as View
        val here = IntArray(2)
        val at = IntArray(2)
        area.getLocationInWindow(here)
        anchor.getLocationInWindow(at)
        val x = at[0] - here[0] + anchor.width / 2
        val top = at[1] - here[1]
        strip.getLocationInWindow(at)
        val from = at[0] - here[0] + ui.dp(8)
        val to = from + strip.width - ui.dp(16)
        val width = minOf(to - from, ui.dp(380))
        val cover = object : FrameLayout(activity) {
            override fun onTouchEvent(event: MotionEvent): Boolean {
                if (event.actionMasked != MotionEvent.ACTION_DOWN) return true
                // sulla fila delle icone il tocco passa: con uno solo si va all'altra linguetta. L'icona di prima chiude e basta
                val place = IntArray(2)
                strip.getLocationOnScreen(place)
                val onStrip = event.rawX >= place[0] && event.rawX < place[0] + strip.width && event.rawY >= place[1] && event.rawY < place[1] + strip.height
                anchor.getLocationOnScreen(place)
                val onAnchor = onStrip && event.rawX >= place[0] && event.rawX < place[0] + anchor.width
                close()
                return !onStrip || onAnchor
            }
        }
        cover.contentDescription = "Chiudi"
        cover.addView(ScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
            addView(card, ViewGroup.LayoutParams(ui.match, ui.wrap))
        }, FrameLayout.LayoutParams(width, ui.wrap, Gravity.BOTTOM or Gravity.START).apply {
            leftMargin = (x - width / 2).coerceIn(from, maxOf(from, to - width))
            bottomMargin = area.height - top + ui.dp(6)
            topMargin = ui.dp(8)
        })
        // girando il telefono l'icona si sposta
        cover.addOnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
            if (oldR > oldL && (r - l != oldR - oldL || b - t != oldB - oldT)) close()
        }
        paint()
        root = cover
        area.addView(cover, FrameLayout.LayoutParams(ui.match, ui.match))
        cover.post { reveals.forEach { it(false) } }
        card.alpha = 0f
        card.translationY = ui.dp(8).toFloat()
        card.animate().alpha(1f).translationY(0f).setDuration(120).start()
    }

    fun close() {
        val view = root ?: return
        root = null
        view.visibility = View.GONE
        view.post { (view.parent as? ViewGroup)?.removeView(view) }
        onClose()
    }
}
