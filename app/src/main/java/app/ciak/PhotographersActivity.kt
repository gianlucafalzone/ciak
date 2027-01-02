package app.ciak

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast

/** «I grandi fotografi»: l'elenco, e una pagina per ognuno ([Photographer]). */
class PhotographersActivity : CiakActivity() {
    companion object {
        private const val WHO = "chi"
        fun open(activity: Activity, m: Master? = null) =
            activity.startActivity(Intent(activity, PhotographersActivity::class.java).putExtra(WHO, m?.name))
    }

    private lateinit var ui: Ui

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        val p = Photographer.ALL.firstOrNull { it.master.name == intent.getStringExtra(WHO) }
        if (p == null) list() else detail(p)
    }

    private fun picture(file: String, small: Boolean = false): Bitmap? = runCatching {
        assets.open("maestri/$file").use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = if (small) 4 else 1 }) }
    }.getOrNull()

    private fun list() {
        val body = ui.page("I grandi fotografi", "Chi sono, come inquadravano, cosa copiare").body
        val card = ui.card(body)
        Photographer.ALL.forEachIndexed { i, p ->
            if (i > 0) card.addView(View(this).apply { setBackgroundColor(ui.color(R.color.line)) }, ui.lp(height = 1).apply { leftMargin = ui.dp(100) })
            val row = ui.row().apply { setPadding(ui.dp(2), ui.dp(10), ui.dp(2), ui.dp(10)) }
            row.addView(ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = ui.rounded(ui.color(R.color.selected), 10)
                clipToOutline = true
                setImageBitmap(picture((p.own.firstOrNull() ?: p.sample).file, small = true))
            }, LinearLayout.LayoutParams(ui.dp(88), ui.dp(66)).apply { rightMargin = ui.dp(12) })
            val texts = ui.column()
            texts.addView(ui.medium(ui.text(p.master.label, 15.5f)))
            texts.addView(ui.text(p.master.rule, 13f, ui.color(R.color.muted)), ui.lp(top = 2))
            row.addView(texts, LinearLayout.LayoutParams(0, ui.wrap, 1f))
            row.addView(ImageView(this).apply {
                setImageResource(R.drawable.ic_chevron)
                imageTintList = ColorStateList.valueOf(ui.color(R.color.muted))
            }, LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)))
            ui.touchable(row, 12)
            row.setOnClickListener { open(this, p.master) }
            card.addView(row, ui.lp())
        }
        body.addView(ui.text("Le immagini dell'elenco sono esempi liberi, non foto loro (tranne quella di Ansel Adams).", 12.5f, ui.color(R.color.muted)), ui.lp(top = 2))
    }

    private fun detail(p: Photographer) {
        val m = p.master
        val body = ui.page(m.label, p.life).body

        if (p.own.isNotEmpty()) {
            val own = ui.card(body, "Le sue foto")
            for (x in p.own) show(own, x, null)
            own.addView(ui.text("Le fece per il governo degli Stati Uniti: sono di tutti, per questo sono qui.", 12.5f, ui.color(R.color.muted)), ui.lp(bottom = 4))
        }

        ui.card(body, "Chi è").addView(ui.text(p.who, 14.5f), ui.lp(bottom = 4))

        val rule = ui.card(body, "La sua regola")
        rule.addView(ui.medium(ui.text(m.rule, 14.5f)), ui.lp(bottom = 10))
        show(rule, p.sample, m)
        rule.addView(ui.text((if (p.own.isEmpty()) "È un esempio, non una sua foto: le linee" else "Le linee") + " sono quelle che vedi in «Foto coi maestri». Toccala per toglierle.", 12.5f, ui.color(R.color.muted)), ui.lp(bottom = 4))

        val works = ui.card(body, "Le sue foto più famose")
        works.addView(ui.text("Toccane una per vederla su internet: sono protette dal diritto d'autore e non si possono mettere nell'app.", 13f, ui.color(R.color.muted)),
            ui.lp(bottom = 4).apply { topMargin = -ui.dp(4) })
        p.works.forEachIndexed { i, w ->
            if (i > 0) works.addView(View(this).apply { setBackgroundColor(ui.color(R.color.line)) }, ui.lp(height = 1))
            val row = ui.row().apply { setPadding(ui.dp(2), ui.dp(10), ui.dp(2), ui.dp(10)) }
            val texts = ui.column()
            texts.addView(ui.medium(ui.text(w.title, 15.5f)))
            texts.addView(ui.text(w.where, 12.5f, ui.color(R.color.accent_text)), ui.lp(top = 1))
            texts.addView(ui.text(w.look, 13.5f, ui.color(R.color.muted)), ui.lp(top = 3))
            row.addView(texts, LinearLayout.LayoutParams(0, ui.wrap, 1f))
            row.addView(ImageView(this).apply {
                setImageResource(R.drawable.ic_search)
                imageTintList = ColorStateList.valueOf(ui.color(R.color.accent_text))
            }, LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)).apply { leftMargin = ui.dp(10) })
            ui.touchable(row, 12)
            row.contentDescription = "${w.title}, ${w.where}. ${w.look} Cerca la foto su internet"
            row.setOnClickListener { web(p.search(w)) }
            works.addView(row, ui.lp())
        }
        works.addView(ui.soft("Altre: ${p.site.first}") { web(p.site.second) }, ui.lp(top = 8, bottom = 4))

        val copy = ui.card(body, "Da copiare")
        p.copy.forEachIndexed { i, s -> ui.step(copy, i + 1, s) }
        body.addView(ui.button("Prova con la fotocamera") { PhotoActivity.open(this, m) }, ui.lp(top = 2))
    }

    /** L'immagine [x] larga quanto il riquadro, con la regola di [rule] sopra (si toglie col dito), e sotto di chi è. */
    private fun show(parent: LinearLayout, x: Photographer.Picture, rule: Master?) {
        val b = picture(x.file) ?: return
        val view = RuleView(this, b, rule?.lines().orEmpty()).apply { contentDescription = x.title }
        parent.addView(view, ui.lp())
        parent.addView(ui.text(x.title, 13.5f), ui.lp(top = 6))
        parent.addView(ui.text(x.credit, 11.5f, ui.color(R.color.muted)), ui.lp(top = 1, bottom = 12))
    }

    private fun web(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { Toast.makeText(this, "Non trovo un'app per aprire internet.", Toast.LENGTH_LONG).show() }
    }
}

/** Un'immagine con le linee della regola sopra; toccandola vanno e vengono. */
@SuppressLint("ViewConstructor")
private class RuleView(context: Context, private val b: Bitmap, private val lines: List<FloatArray>) : View(context) {
    private val dp = resources.displayMetrics.density
    private val soft = Paint(Paint.FILTER_BITMAP_FLAG)
    private val dark = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 3 * dp; color = 0x59000000 }
    private val light = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 1.5f * dp; color = 0xE6FFFFFF.toInt() }
    private val to = android.graphics.RectF()
    private var on = true

    init {
        background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = 12 * dp }
        clipToOutline = true
        if (lines.isNotEmpty()) setOnClickListener { on = !on; invalidate() }
    }

    override fun onMeasure(w: Int, h: Int) {
        val width = MeasureSpec.getSize(w)
        setMeasuredDimension(width, width * b.height / b.width)
    }

    override fun onDraw(canvas: Canvas) {
        to.set(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawBitmap(b, null, to, soft)
        if (on) for (p in listOf(dark, light)) for (x in lines) canvas.drawLine(x[0] * width, x[1] * height, x[2] * width, x[3] * height, p)
    }
}
