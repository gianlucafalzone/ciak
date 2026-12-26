package app.ciak

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** I mattoni delle schermate (gli stessi di Viaggi): testi, schede arrotondate, righe, etichette, pulsanti tondi. */
class Ui(val activity: Activity) {
    private val density = activity.resources.displayMetrics.density
    val match = ViewGroup.LayoutParams.MATCH_PARENT
    val wrap = ViewGroup.LayoutParams.WRAP_CONTENT

    fun dp(value: Int): Int = (value * density).toInt()
    fun dpf(value: Float): Float = value * density
    fun color(res: Int): Int = activity.getColor(res)

    fun text(value: CharSequence = "", size: Float = 15f, fg: Int = color(R.color.ink), bold: Boolean = false): TextView =
        TextView(activity).apply {
            text = value
            textSize = size
            setTextColor(fg)
            if (bold) typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

    fun rounded(color: Int, radius: Int): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dpf(radius.toFloat())
    }

    /** Lo sfondo che si illumina al tocco. */
    fun touchable(view: View, radius: Int = 16, base: Int? = null) {
        val mask = rounded(0xFFFFFFFF.toInt(), radius)
        view.background = RippleDrawable(ColorStateList.valueOf(color(R.color.ripple)), base?.let { rounded(it, radius) }, mask)
        view.isClickable = true
        view.isFocusable = true
    }

    fun column(): LinearLayout = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

    fun row(): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    fun lp(width: Int = match, height: Int = wrap, weight: Float = 0f, top: Int = 0, bottom: Int = 0) =
        LinearLayout.LayoutParams(width, height, weight).apply {
            topMargin = dp(top)
            bottomMargin = dp(bottom)
        }

    /** Le scritte che contano: un po' più piene del normale. */
    fun medium(view: TextView): TextView = view.apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }

    /** Una scheda: fondo arrotondato con un filo intorno, titolo facoltativo. */
    fun card(parent: LinearLayout, title: String? = null): LinearLayout {
        val card = column().apply {
            background = rounded(color(R.color.card), 22).apply { setStroke(dp(1), color(R.color.line)) }
            setPadding(dp(16), dp(14), dp(16), dp(12))
        }
        if (title != null) card.addView(text(title, 17f, bold = true), lp(bottom = 8))
        parent.addView(card, lp(bottom = 12))
        return card
    }

    fun dot(color: Int, size: Int = 12): View = View(activity).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
        }
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
    }

    /**
     * Una riga: a sinistra un segno (pallino, luna…), poi titolo e spiegazione, a destra il valore e sotto un dettaglio.
     */
    fun line(parent: LinearLayout, mark: View?, title: String, subtitle: String?, value: String, detail: String? = null): LinearLayout {
        val row = row().apply { setPadding(0, dp(8), 0, dp(8)) }
        if (mark != null) {
            val box = FrameLayout(activity)
            box.addView(mark, FrameLayout.LayoutParams(mark.layoutParams?.width ?: wrap, mark.layoutParams?.height ?: wrap, Gravity.CENTER))
            row.addView(box, LinearLayout.LayoutParams(dp(28), wrap).apply { rightMargin = dp(10) })
        }
        val texts = column()
        texts.addView(text(title, 15f))
        if (!subtitle.isNullOrEmpty()) texts.addView(text(subtitle, 12.5f, color(R.color.muted)))
        row.addView(texts, LinearLayout.LayoutParams(0, wrap, 1f))
        val right = column().apply { gravity = Gravity.END }
        right.addView(text(value, 16f, bold = true).apply { gravity = Gravity.END })
        if (!detail.isNullOrEmpty()) right.addView(text(detail, 12.5f, color(R.color.muted)).apply { gravity = Gravity.END })
        row.addView(right, LinearLayout.LayoutParams(wrap, wrap).apply { leftMargin = dp(8) })
        parent.addView(row, lp())
        return row
    }

    fun divider(parent: LinearLayout) {
        parent.addView(View(activity).apply { setBackgroundColor(color(R.color.line)) }, lp(height = 1).apply {
            leftMargin = dp(38)
        })
    }

    /** Un pulsante tondo con un'icona (indietro, torcia, altro). */
    fun iconButton(icon: Int, tint: Int, background: Int?, size: Int = 40, onClick: () -> Unit): ImageView =
        ImageView(activity).apply {
            setImageResource(icon)
            imageTintList = ColorStateList.valueOf(tint)
            scaleType = ImageView.ScaleType.CENTER
            val bg = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(background ?: 0)
            }
            val mask = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xFFFFFFFF.toInt())
            }
            this.background = RippleDrawable(ColorStateList.valueOf(color(R.color.ripple)), bg, mask)
            isClickable = true
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
        }

    /** La forma dei pulsanti: un riquadro quasi a spigolo, col bordo se serve. */
    fun square(bg: Int, stroke: Int? = null, radius: Float = 3f): GradientDrawable = GradientDrawable().apply {
        setColor(bg)
        cornerRadius = dpf(radius)
        stroke?.let { setStroke(dp(1), it) }
    }

    /** Le scritte dei pulsanti: maiuscolo piccolo e spaziato (il testo resta com'è, cambia solo come si vede). */
    fun caps(view: TextView, spacing: Float = 0.08f): TextView = view.apply {
        isAllCaps = true
        letterSpacing = spacing
    }

    /** Un riquadro scelto (bordo azzurro, scritta azzurra) o no (bordo sottile): come nei menu delle cineprese. */
    fun paintTile(view: TextView, on: Boolean) {
        view.setTextColor(color(if (on) R.color.accent_text else R.color.ink))
        view.background = RippleDrawable(ColorStateList.valueOf(color(R.color.ripple)),
            square(color(if (on) R.color.glow else R.color.bg), color(if (on) R.color.primary else R.color.line)), null)
        view.isSelected = on
    }

    /** Un pulsante piccolo a riquadro (le categorie, le azioni veloci). */
    fun chip(label: String, fg: Int, bg: Int, onClick: () -> Unit): TextView = caps(text(label, 11.5f, fg, bold = true)).apply {
        setPadding(dp(12), dp(9), dp(12), dp(9))
        background = square(bg)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        setOnClickListener { onClick() }
    }

    /** Il fondo della pagina: un bagliore azzurro nell'angolo in alto a destra, che sfuma dietro le prime schede. */
    private fun glow(): GradientDrawable = GradientDrawable().apply {
        val glow = color(R.color.glow)
        gradientType = GradientDrawable.RADIAL_GRADIENT
        colors = intArrayOf(glow, glow and 0x00FFFFFF)
        gradientRadius = dpf(300f)
        setGradientCenter(1f, 0f)
    }

    // da Android 15 l'app va comunque fin sotto le barre; prima lo si chiede
    @Suppress("DEPRECATION")
    fun edgeToEdge() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            activity.window.setDecorFitsSystemWindows(false)
        } else {
            activity.window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
    }

    /** Quanto occupano la barra di stato (sopra) e quella di navigazione (sotto). */
    @Suppress("DEPRECATION")
    fun bars(insets: WindowInsets): Pair<Int, Int> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = insets.getInsets(WindowInsets.Type.systemBars())
            Pair(b.top, b.bottom)
        } else {
            Pair(insets.systemWindowInsetTop, insets.systemWindowInsetBottom)
        }

    /** [title] e [subtitle] per cambiare le scritte dell'intestazione dopo (solo da [page]). */
    class Page(val header: LinearLayout, val body: LinearLayout, val title: TextView? = null, val subtitle: TextView? = null)

    /**
     * Una schermata a schede: intestazione con la freccia per tornare, titolo e sottotitolo, poi
     * le schede. Prende tutta la finestra.
     */
    fun page(title: String, subtitle: String, back: Boolean = true, label: String? = null, trail: View? = null, wideTrail: Boolean = false): Page {
        edgeToEdge()
        val header = column()
        val top = row().apply { minimumHeight = dp(40) }
        if (back) top.addView(iconButton(R.drawable.ic_back, color(R.color.ink), color(R.color.selected)) { activity.onBackPressed() })
        if (label != null) top.addView(text(label, 13f, color(R.color.accent_text), bold = true).apply {
            letterSpacing = 0.2f
            setPadding(dp(4), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, wrap, 1f))
        else if (!wideTrail) top.addView(View(activity), LinearLayout.LayoutParams(0, 1, 1f))
        if (trail != null) top.addView(trail, LinearLayout.LayoutParams(if (wideTrail) 0 else wrap, wrap, if (wideTrail) 1f else 0f))
        header.addView(top, lp())
        val titleView = text(title, 30f, bold = true).apply { letterSpacing = -0.02f }
        header.addView(titleView, lp(top = 10).apply { leftMargin = dp(4) })
        val subtitleView = text(subtitle, 14.5f, color(R.color.muted))
        header.addView(subtitleView, lp(top = 2).apply { leftMargin = dp(4) })
        val body = column()
        val scroll = android.widget.ScrollView(activity).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            setBackgroundColor(color(R.color.bg))
            addView(column().apply {
                background = glow()
                addView(header, lp())
                addView(body, lp())
            })
        }
        activity.setContentView(scroll)
        scroll.setOnApplyWindowInsetsListener { _, insets ->
            val (top, bottom) = bars(insets)
            header.setPadding(dp(16), dp(8) + top, dp(16), dp(10))
            body.setPadding(dp(16), dp(8), dp(16), dp(24) + bottom)
            insets
        }
        header.setPadding(dp(16), dp(8), dp(16), dp(10))
        body.setPadding(dp(16), dp(8), dp(16), dp(24))
        return Page(header, body, titleView, subtitleView)
    }

    /** L'icona nel suo quadratino arrotondato, con un velo dello stesso colore. */
    fun badge(icon: Int, tint: Int, size: Int = 40): FrameLayout = FrameLayout(activity).apply {
        background = rounded((tint and 0x00FFFFFF) or 0x24000000, size * 3 / 10)
        addView(ImageView(activity).apply {
            setImageResource(icon)
            imageTintList = ColorStateList.valueOf(tint)
        }, FrameLayout.LayoutParams(dp(size / 2 + 1), dp(size / 2 + 1), Gravity.CENTER))
    }

    /** Una riga del menu: icona colorata, titolo, spiegazione e, a destra, un'etichetta o la freccetta. */
    fun menuRow(parent: LinearLayout, title: String, subtitle: String, icon: Int, divider: Boolean = false,
                tint: Int = color(R.color.accent_text), subtitleColor: Int = color(R.color.muted), trail: View? = null,
                onClick: (() -> Unit)? = null): LinearLayout {
        if (divider) parent.addView(View(activity).apply { setBackgroundColor(color(R.color.line)) },
            lp(height = 1).apply { leftMargin = dp(54) })
        val row = row().apply { setPadding(dp(2), dp(10), dp(2), dp(10)) }
        row.addView(badge(icon, tint), LinearLayout.LayoutParams(dp(40), dp(40)).apply { rightMargin = dp(12) })
        val texts = column()
        texts.addView(medium(text(title, 15.5f)))
        texts.addView(text(subtitle, 13f, subtitleColor).apply { if (subtitle.isEmpty()) visibility = View.GONE })
        row.addView(texts, LinearLayout.LayoutParams(0, wrap, 1f))
        if (trail != null) {
            row.addView(trail, LinearLayout.LayoutParams(wrap, wrap).apply { leftMargin = dp(8) })
        } else if (onClick != null) {
            row.addView(ImageView(activity).apply {
                setImageResource(R.drawable.ic_chevron)
                imageTintList = ColorStateList.valueOf(color(R.color.muted))
            }, LinearLayout.LayoutParams(dp(20), dp(20)))
        }
        if (onClick != null) {
            touchable(row, 12)
            row.setOnClickListener { onClick() }
        }
        parent.addView(row, lp())
        return row
    }

    /** Un po' d'aria prima di un gruppo di righe. */
    fun menuGap(parent: LinearLayout) = parent.addView(View(activity), lp(height = dp(10)))

    /** Un'etichetta piena («Nuova»). */
    fun pill(label: String, bg: Int, fg: Int): TextView = caps(text(label, 10.5f, fg, bold = true)).apply {
        setPadding(dp(8), dp(3), dp(8), dp(3))
        background = square(bg)
    }

    /** Il pulsante pieno di una scheda («Salva», «Scarica»). */
    fun button(label: String, onClick: () -> Unit): TextView = pillButton(label, color(R.color.on_primary), color(R.color.primary), onClick)

    /** Il pulsante meno importante: stessa forma, senza colore. */
    fun soft(label: String, onClick: () -> Unit): TextView = pillButton(label, color(R.color.ink), color(R.color.selected), onClick)

    fun pillButton(label: String, fg: Int, bg: Int, onClick: () -> Unit): TextView = caps(text(label, 13f, fg, bold = true), 0.06f).apply {
        gravity = Gravity.CENTER
        setPadding(dp(18), dp(14), dp(18), dp(14))
        background = RippleDrawable(ColorStateList.valueOf(0x33000000), square(bg, radius = 4f), square(0xFFFFFFFF.toInt(), radius = 4f))
        isClickable = true
        setOnClickListener { onClick() }
    }

    /** Un passo delle istruzioni, col numero nel tondo. */
    fun step(parent: LinearLayout, number: Int, value: String) {
        val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false }
        row.addView(text("$number", 12.5f, color(R.color.accent_text), bold = true).apply {
            gravity = Gravity.CENTER
            background = rounded(color(R.color.selected), 12)
        }, LinearLayout.LayoutParams(dp(24), dp(24)).apply { rightMargin = dp(12) })
        row.addView(text(value, 14f, color(R.color.muted)), LinearLayout.LayoutParams(0, wrap, 1f).apply { topMargin = dp(2) })
        parent.addView(row, lp(bottom = 12))
    }

    /** L'omino del menu, col pallino rosso (da mostrare quando c'è un aggiornamento o una novità). */
    fun menuButton(fg: Int, bg: Int?, onClick: () -> Unit): Pair<View, View> {
        val box = FrameLayout(activity)
        box.addView(iconButton(R.drawable.ic_person, fg, bg, onClick = onClick), FrameLayout.LayoutParams(dp(40), dp(40)))
        val dot = View(activity).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color(R.color.badge))
                setStroke(dp(2), color(R.color.card))
            }
            visibility = View.GONE
        }
        box.addView(dot, FrameLayout.LayoutParams(dp(12), dp(12), Gravity.TOP or Gravity.END))
        box.layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
        return Pair(box, dot)
    }

    /** Un campo da scrivere con la sua etichetta sopra. */
    fun field(parent: LinearLayout, label: String, value: String, multiline: Boolean = false, number: Boolean = false,
              hint: String = ""): android.widget.EditText {
        parent.addView(text(label, 12.5f, color(R.color.muted)), lp(top = 10))
        val edit = android.widget.EditText(activity).apply {
            setText(value)
            textSize = 16f
            setTextColor(color(R.color.ink))
            setHintTextColor(color(R.color.muted))
            this.hint = hint
            inputType = when {
                number -> android.text.InputType.TYPE_CLASS_NUMBER
                multiline -> android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                    android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                else -> android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            }
            if (multiline) {
                minLines = 2
                maxLines = 8
            } else {
                isSingleLine = true
            }
        }
        parent.addView(edit, lp())
        return edit
    }

    /**
     * Come [page], ma con una barra fissa in fondo per i pulsanti («Salva»): la barra resta visibile
     * mentre il resto scorre.
     */
    fun pageWithBar(title: String, subtitle: String): Triple<Page, LinearLayout, TextView> {
        edgeToEdge()
        val header = column()
        val top = row()
        top.addView(iconButton(R.drawable.ic_back, color(R.color.ink), color(R.color.selected)) { activity.onBackPressed() })
        header.addView(top, lp())
        val titleView = text(title, 28f, bold = true).apply { letterSpacing = -0.02f }
        header.addView(titleView, lp(top = 10).apply { leftMargin = dp(4) })
        header.addView(text(subtitle, 14.5f, color(R.color.muted)), lp(top = 2).apply { leftMargin = dp(4) })
        val body = column()
        val scroll = android.widget.ScrollView(activity).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(column().apply {
                background = glow()
                addView(header, lp())
                addView(body, lp())
            })
        }
        val bar = row().apply {
            setBackgroundColor(color(R.color.card))
            elevation = dpf(8f)
        }
        val root = column().apply {
            setBackgroundColor(color(R.color.bg))
            addView(scroll, lp(height = 0, weight = 1f))
            addView(bar, lp())
        }
        activity.setContentView(root)
        root.setOnApplyWindowInsetsListener { _, insets ->
            val (statusBar, navBar) = bars(insets)
            val ime = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) insets.getInsets(WindowInsets.Type.ime()).bottom else 0
            header.setPadding(dp(16), dp(8) + statusBar, dp(16), dp(10))
            bar.setPadding(dp(16), dp(10), dp(16), dp(10) + maxOf(navBar, ime))
            insets
        }
        header.setPadding(dp(16), dp(8), dp(16), dp(10))
        body.setPadding(dp(16), dp(8), dp(16), dp(24))
        bar.setPadding(dp(16), dp(10), dp(16), dp(10))
        return Triple(Page(header, body), bar, titleView)
    }

    /** Una tessera grande della home: icona colorata, titolo e una riga sotto. */
    fun tile(title: String, subtitle: String, icon: Int, tint: Int, onClick: () -> Unit): LinearLayout {
        val tile = column().apply {
            setPadding(dp(14), dp(14), dp(14), dp(12))
            elevation = dpf(1f)
        }
        touchable(tile, 20, color(R.color.card))
        val bubble = FrameLayout(activity).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor((tint and 0x00FFFFFF) or 0x24000000)
            }
        }
        bubble.addView(ImageView(activity).apply {
            setImageResource(icon)
            imageTintList = ColorStateList.valueOf(tint)
        }, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
        tile.addView(bubble, LinearLayout.LayoutParams(dp(40), dp(40)))
        tile.addView(text(title, 16f, bold = true), lp(top = 10))
        tile.addView(text(subtitle, 12.5f, color(R.color.muted)).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }, lp(top = 2))
        tile.setOnClickListener { onClick() }
        return tile
    }

    /** Due tessere affiancate. */
    fun tiles(parent: LinearLayout, left: View, right: View?) {
        val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(left, LinearLayout.LayoutParams(0, match, 1f).apply { rightMargin = dp(6) })
        if (right != null) row.addView(right, LinearLayout.LayoutParams(0, match, 1f).apply { leftMargin = dp(6) })
        else row.addView(View(activity), LinearLayout.LayoutParams(0, match, 1f).apply { leftMargin = dp(6) })
        parent.addView(row, lp(bottom = 12))
    }

    /** Una riga di etichette che scorre di lato (le categorie). */
    fun chipRow(parent: LinearLayout): LinearLayout {
        val scroll = android.widget.HorizontalScrollView(activity).apply { isHorizontalScrollBarEnabled = false }
        val row = row()
        scroll.addView(row)
        parent.addView(scroll, lp(bottom = 12))
        return row
    }

    /** Il titolo di un gruppo di riquadri: maiuscolo, piccolo e spaziato. */
    fun caption(parent: LinearLayout, value: String, top: Int = 0) {
        parent.addView(caps(text(value, 10f, color(R.color.muted), bold = true), 0.12f), lp(top = top, bottom = 6))
    }

    /**
     * Una scelta a riquadri squadrati, [columns] per riga, larghi uguali: scritte in maiuscolo piccolo, il bordo azzurro
     * su quello scelto; [lines] righe di scritta in ogni riquadro. Più ordinata dei bottoni tondi, anche con le etichette lunghe (la scritta si stringe se serve).
     */
    fun tiles(parent: LinearLayout, options: List<String>, selected: String, columns: Int, lines: Int = 1, onPick: (String) -> Unit) {
        options.chunked(columns).forEachIndexed { r, line ->
            val row = row()
            for (c in 0 until columns) {
                val o = line.getOrNull(c)
                val params = LinearLayout.LayoutParams(0, dp(if (lines > 1) 50 else 36), 1f).apply { if (c > 0) leftMargin = dp(6) }
                if (o == null) { row.addView(View(activity), params); continue }
                val on = o == selected
                row.addView(caps(text(o, 11f, bold = true)).apply {
                    gravity = Gravity.CENTER
                    maxLines = lines
                    setPadding(dp(4), 0, dp(4), 0)
                    setAutoSizeTextTypeUniformWithConfiguration(8, 11, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
                    paintTile(this, on)
                    isClickable = true
                    isFocusable = true
                    contentDescription = o.replace("\n", ", ")
                    setOnClickListener { if (!on) onPick(o) }
                }, params)
            }
            parent.addView(row, lp(top = if (r > 0) 6 else 0))
        }
    }

    /** Un'etichetta piccola sopra una scelta o un campo. */
    fun label(parent: LinearLayout, value: String) {
        parent.addView(text(value, 12.5f, color(R.color.muted)), lp(top = 12, bottom = 6))
    }

    /**
     * Una scelta fra etichette (una sola o nessuna): quella scelta è piena. Toccarla di nuovo la toglie se
     * [optional]. Si aggiorna da sola, senza ridisegnare la schermata.
     */
    fun choices(parent: LinearLayout, options: List<String>, selected: String, optional: Boolean = true,
                onPick: (String) -> Unit): LinearLayout {
        val row = chipRow(parent)
        var current = selected
        val chips = ArrayList<TextView>()
        fun paint() {
            options.forEachIndexed { i, o ->
                val on = o == current
                paintTile(chips[i], on)
            }
        }
        options.forEachIndexed { i, o ->
            val chip = chip(o, color(R.color.ink), color(R.color.selected)) {
                current = if (current == o && optional) "" else o
                paint()
                onPick(current)
            }
            chip.gravity = Gravity.CENTER
            chip.minWidth = dp(56)
            chip.setPadding(dp(12), 0, dp(12), 0)
            chips += chip
            row.addView(chip, LinearLayout.LayoutParams(wrap, dp(34)).apply { if (i > 0) leftMargin = dp(6) })
        }
        paint()
        // la scelta fatta si vede anche se è in fondo alla fila
        val on = options.indexOf(selected)
        if (on > 0) row.post { (row.parent as? android.widget.HorizontalScrollView)?.scrollTo((chips[on].left - dp(40)).coerceAtLeast(0), 0) }
        return row
    }

    /** Il sottotitolo di una riga di [menuRow], per cambiarlo dopo. */
    fun subtitleOf(row: LinearLayout): TextView = (row.getChildAt(1) as LinearLayout).getChildAt(1) as TextView
}
