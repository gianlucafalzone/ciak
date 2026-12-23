package app.ciak

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Le chiome degli alberi, i cespugli e le nuvole della scena dei movimenti: immagini fatte dall'app una volta sola, foglia per foglia (niente file),
 * una per tipo ([Thing.Tree]). La luce viene dall'alto, così vanno bene da ogni lato. Di ognuna ci sono anche le copie già
 * sfocate, ogni volta del doppio: per il fuori fuoco basta sfumare fra due. Si preparano a parte: finché non sono pronte
 * [crown] dà null.
 */
internal object Trees {
    /** Il bordo vuoto attorno alla chioma, in parti dell'immagine: ci sta lo sfocato. */
    const val MARGIN = 0.14f
    /** Quante copie: nitida e poi sfocata di 2, 4, 8… pixel. */
    const val LEVELS = 6

    /** I cespugli: solo verdi, con le rose, con la lavanda. */
    const val BUSHES = 3
    /** Le nuvole: in grigio, bianche dove prendono luce e scure sotto; i colori li dà l'ora del giorno. */
    const val CLOUDS = 3

    private val species = Thing.Tree.entries.size
    private val images = arrayOfNulls<List<Bitmap>>(species + BUSHES + CLOUDS)
    private var started = false

    fun crown(tree: Thing.Tree, ready: () -> Unit) = image(tree.ordinal, ready)
    fun bush(kind: Int, ready: () -> Unit) = image(species + Math.floorMod(kind, BUSHES), ready)
    fun cloud(kind: Int, ready: () -> Unit) = image(species + BUSHES + Math.floorMod(kind, CLOUDS), ready)?.first()

    private fun image(i: Int, ready: () -> Unit): List<Bitmap>? {
        synchronized(images) {
            images[i]?.let { return it }
            if (started) return null
            started = true
        }
        Thread({
            // prima le nuvole, che si vedono in tutte le scene
            for (k in images.indices.reversed()) {
                val made = when {
                    k < species -> levels(paint(Thing.Tree.entries[k]))
                    k < species + BUSHES -> levels(bush(k - species))
                    else -> listOf(cloud(k - species - BUSHES))
                }
                synchronized(images) { images[k] = made }
                ready()
            }
        }, "alberi").apply { isDaemon = true }.start()
        return null
    }

    /** Un cespuglio visto di lato, dal bordo di sotto alla cima; [kind] 1 con le rose, 2 con la lavanda. */
    private fun bush(kind: Int): Bitmap {
        val cw = 420
        val ch = 260
        val w = (cw / (1 - 2 * MARGIN)).toInt()
        val h = (ch / (1 - 2 * MARGIN)).toInt()
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val brush = Paint(Paint.ANTI_ALIAS_FLAG)
        val random = java.util.Random(71L + kind)
        val dark = if (kind == 2) 0xFF2C3D2A.toInt() else 0xFF1C3216.toInt()
        val middle = if (kind == 2) 0xFF5E7551.toInt() else 0xFF436A2C.toInt()
        val light = if (kind == 2) 0xFFA3B48A.toInt() else 0xFF93B152.toInt()
        val bottom = h * (1 - MARGIN)
        // il contorno a gobbe, mai uguale
        val bumps = List(4) { Triple(-0.54 + it * 0.36 + random.nextDouble() * 0.08 - 0.04, 0.4 + random.nextDouble() * 0.06, (if (it % 3 == 0) 0.62 else 0.84) + random.nextDouble() * 0.16) }
        fun top(u: Double) = bumps.maxOf { (c, r, high) -> sqrt(max(0.0, 1 - ((u - c) / r).pow(2))) * high }
        repeat(6200) { i ->
            val u = random.nextDouble() * 2 - 1
            val high = top(u)
            if (high <= 0.0) return@repeat
            val v = random.nextDouble() * high
            // scuro in basso e dentro, chiaro in cima alle gobbe
            val k = (0.08 + 0.42 * v + 0.42 * (v / high).pow(3) * min(1.0, i / 3000.0) + random.nextGaussian() * 0.1).coerceIn(0.0, 1.0)
            brush.color = if (k < 0.5) mix(dark, middle, k * 2) else mix(middle, light, k * 2 - 1)
            val r = 3.4f * (0.7f + random.nextFloat() * 0.7f)
            canvas.save()
            canvas.translate((w / 2 + u * cw / 2).toFloat(), (bottom - v * ch).toFloat())
            canvas.rotate(random.nextFloat() * 180f)
            canvas.drawOval(-r * 1.3f, -r * 0.7f, r * 1.3f, r * 0.7f, brush)
            canvas.restore()
        }
        if (kind == 1) repeat(85) {
            val u = random.nextDouble() * 1.8 - 0.9
            val v = top(u) * (0.25 + random.nextDouble() * 0.7)
            val x = (w / 2 + u * cw / 2).toFloat()
            val y = (bottom - v * ch).toFloat()
            val r = 4.5f + random.nextFloat() * 3f
            val rose = if (random.nextInt(4) == 0) 0xFFF6DDE0.toInt() else 0xFFD8567A.toInt()
            brush.color = mix(rose, 0xFF5A1F35.toInt(), 0.35)
            canvas.drawCircle(x, y + 1f, r, brush)
            brush.color = rose
            canvas.drawCircle(x - 0.6f, y - 0.8f, r * 0.78f, brush)
        }
        if (kind == 2) {
            brush.strokeCap = Paint.Cap.ROUND
            repeat(230) {
                val u = random.nextDouble() * 1.9 - 0.95
                val v = top(u) * (0.45 + random.nextDouble() * 0.5)
                val x = (w / 2 + u * cw / 2).toFloat()
                val y = (bottom - v * ch).toFloat()
                brush.color = mix(0xFF6F5AA8.toInt(), 0xFFB7A2DC.toInt(), random.nextDouble())
                brush.strokeWidth = 4.5f
                canvas.drawLine(x, y, x + (u * 9).toFloat(), y - 15f - random.nextFloat() * 13, brush)
            }
        }
        return bitmap
    }

    /** Un cumulo: tanti sbuffi, quelli dietro in alto e quelli davanti in basso, ognuno chiaro sopra; la base piatta e sfumata. */
    private fun cloud(kind: Int): Bitmap {
        val w = 720
        val h = 300
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val brush = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        val random = java.util.Random(501L + kind * 17)
        val towers = List(3 + kind) { Triple(-0.6 + 1.2 * (it + 0.5) / (3 + kind) + random.nextGaussian() * 0.06, 0.2 + random.nextDouble() * 0.16, 0.5 + random.nextDouble() * 0.45) }
        fun top(u: Double) = max(0.2 * (1 - u * u), towers.maxOf { (c, r, high) -> kotlin.math.exp(-((u - c) / r).pow(2)) * high })
        fun puff(x: Float, y: Float, r: Float, grey: Int, alpha: Int) {
            val c = (grey shl 16) or (grey shl 8) or grey
            brush.shader = android.graphics.RadialGradient(x, y, r, intArrayOf((alpha shl 24) or c, ((alpha * 0.75).toInt() shl 24) or c, c), floatArrayOf(0f, 0.55f, 1f), android.graphics.Shader.TileMode.CLAMP)
            canvas.drawCircle(x, y, r, brush)
        }
        val puffs = List(230) {
            val u = (random.nextDouble() * 2 - 1) * 0.86
            doubleArrayOf(u, random.nextDouble().pow(0.7) * top(u))
        }.sortedByDescending { it[1] }
        for ((u, v) in puffs.map { it[0] to it[1] }) {
            val r = (15 + 30 * random.nextDouble() * (1 - abs(u) * 0.6)).toFloat()
            val x = (w / 2 + u * (w / 2 - 40)).toFloat()
            val y = (h - 52 - v * (h - 110)).toFloat()
            val bright = 95 + 135 * (v / 0.95).coerceIn(0.0, 1.0).pow(0.75)
            puff(x, y, r, bright.toInt().coerceAtMost(235), 150)
            puff(x - r * 0.12f, y - r * 0.3f, r * 0.72f, (bright + 42).toInt().coerceAtMost(255), 120)
        }
        brush.shader = android.graphics.LinearGradient(0f, h - 62f, 0f, h - 18f, 0xFF000000.toInt(), 0, android.graphics.Shader.TileMode.CLAMP)
        brush.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), brush)
        bitmap.setHasMipMap(true)
        return bitmap
    }

    /** Larghezza e altezza della chioma nell'immagine nitida, senza il bordo. */
    private fun size(t: Thing.Tree) = when (t) {
        Thing.Tree.OAK -> 460 to 400
        Thing.Tree.PINE -> 520 to 220
        Thing.Tree.CYPRESS -> 150 to 620
        Thing.Tree.POPLAR -> 220 to 600
        Thing.Tree.BIRCH -> 360 to 500
        Thing.Tree.FIR -> 380 to 600
    }

    /** Quanto è larga la chioma (0–1) all'altezza [v], da 0 in basso a 1 in cima. */
    private fun outline(t: Thing.Tree, v: Double): Double = when (t) {
        Thing.Tree.OAK -> sqrt(max(0.0, 1 - ((v - 0.42) / 0.58).let { it * it }))
        Thing.Tree.PINE -> if (v < 0.3) sqrt(v / 0.3) else sqrt(max(0.0, 1 - ((v - 0.3) / 0.7).pow(2.2)))
        Thing.Tree.CYPRESS -> min(1.0, 0.55 + v * 2.2) * (1 - v).pow(0.62) * 1.12
        Thing.Tree.POPLAR -> min(1.0, 0.35 + v * 2.4) * (1 - v).pow(0.5) * 1.1
        Thing.Tree.BIRCH -> min(1.0, 0.5 + v * 1.7) * sqrt(max(0.0, 1 - v.pow(2.4)))
        Thing.Tree.FIR -> (1 - v) * min(1.0, 0.72 + v * 3.5)
    }.coerceIn(0.0, 1.0)

    /** L'ombra, il colore di mezzo e la luce delle foglie. */
    private fun colors(t: Thing.Tree) = when (t) {
        Thing.Tree.OAK -> intArrayOf(0xFF1D3318.toInt(), 0xFF43662B.toInt(), 0xFF8FA84F.toInt())
        Thing.Tree.PINE -> intArrayOf(0xFF1A3020.toInt(), 0xFF3B5F34.toInt(), 0xFF7F9E56.toInt())
        Thing.Tree.CYPRESS -> intArrayOf(0xFF14281B.toInt(), 0xFF2B4A2D.toInt(), 0xFF5D7D47.toInt())
        Thing.Tree.POPLAR -> intArrayOf(0xFF2A4219.toInt(), 0xFF587A2F.toInt(), 0xFFA9BC5E.toInt())
        Thing.Tree.BIRCH -> intArrayOf(0xFF364E1E.toInt(), 0xFF6B8A37.toInt(), 0xFFBCCB6E.toInt())
        Thing.Tree.FIR -> intArrayOf(0xFF10261E.toInt(), 0xFF27493A.toInt(), 0xFF5C8468.toInt())
    }

    private fun mix(a: Int, b: Int, k: Double): Int {
        val t = k.coerceIn(0.0, 1.0)
        fun ch(shift: Int) = (((a shr shift) and 0xFF) * (1 - t) + ((b shr shift) and 0xFF) * t).toInt()
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    private fun paint(t: Thing.Tree): Bitmap {
        val (cw, ch) = size(t)
        val w = (cw / (1 - 2 * MARGIN)).toInt()
        val h = (ch / (1 - 2 * MARGIN)).toInt()
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val brush = Paint(Paint.ANTI_ALIAS_FLAG)
        val random = java.util.Random(31L + t.ordinal)
        val (dark, middle, light) = colors(t)
        fun x(u: Double) = (w / 2 + u * cw / 2).toFloat()
        fun y(v: Double) = (h * (1 - MARGIN) - v * ch).toFloat()
        /** [k] da 0 (ombra) a 1 (luce). */
        fun shade(k: Double) = if (k < 0.5) mix(dark, middle, k * 2) else mix(middle, light, k * 2 - 1)

        if (t == Thing.Tree.FIR) {
            // i rami a piani, dal basso alla cima: ognuno pende e copre quello sotto
            val tiers = 17
            brush.strokeCap = Paint.Cap.ROUND
            for (i in 0 until tiers) {
                val v = i / tiers.toDouble() * 0.95
                val reach = outline(t, v) * (0.88 + random.nextDouble() * 0.12)
                for (k in 0 until 230) {
                    val u = (random.nextDouble() * 2 - 1)
                    val far = abs(u)
                    val along = u * reach
                    val drop = far.pow(1.5) * 0.055 + random.nextDouble() * 0.06
                    val lit = (0.75 - drop * 7 + random.nextGaussian() * 0.12 + v * 0.15).coerceIn(0.0, 1.0)
                    brush.color = shade(lit)
                    brush.strokeWidth = 2.2f + random.nextFloat() * 1.6f
                    val px = x(along)
                    val py = y(v + 0.065 - drop)
                    canvas.drawLine(px, py, px + (u * 13).toFloat() + random.nextFloat() * 4 - 2, py + 9f + random.nextFloat() * 7, brush)
                }
            }
            return bitmap
        }

        val leaf = when (t) { Thing.Tree.CYPRESS -> 2.6; Thing.Tree.PINE -> 2.6; Thing.Tree.OAK -> 3.5; else -> 3.1 }
        val narrow = t == Thing.Tree.CYPRESS || t == Thing.Tree.POPLAR
        fun leafAt(px: Double, py: Double, k: Double) {
            brush.color = shade((k + random.nextGaussian() * 0.1).coerceIn(0.0, 1.0))
            val r = (leaf * (0.7 + random.nextDouble() * 0.7)).toFloat()
            canvas.save()
            canvas.translate(px.toFloat(), py.toFloat())
            canvas.rotate(if (narrow) -20f + random.nextFloat() * 40f else random.nextFloat() * 180f)
            if (narrow) canvas.drawOval(-r * 0.6f, -r * 1.5f, r * 0.6f, r * 1.5f, brush) else canvas.drawOval(-r * 1.25f, -r * 0.7f, r * 1.25f, r * 0.7f, brush)
            canvas.restore()
        }
        // il fondo della chioma, in ombra: fitto dentro, rado verso il bordo, dove passa la luce
        val airy = t == Thing.Tree.BIRCH
        repeat(if (airy) 2600 else 4200) {
            val v = random.nextDouble()
            val u = (random.nextDouble() * 2 - 1).let { it * outline(t, v) * 0.93 }
            leafAt(x(u).toDouble(), y(v).toDouble(), 0.05 + 0.18 * v)
        }
        // poi i ciuffi, da quelli dietro e in basso a quelli in alto: ognuno chiaro sopra e scuro sotto
        val count = when (t) { Thing.Tree.OAK -> 60; Thing.Tree.PINE -> 46; Thing.Tree.CYPRESS -> 80; Thing.Tree.POPLAR -> 75; else -> 62 }
        val clumps = List(count) {
            val v = random.nextDouble().let { if (t == Thing.Tree.PINE) 0.15 + it * 0.75 else 0.03 + it * 0.9 }
            val side = random.nextDouble() * 2 - 1
            doubleArrayOf(Math.signum(side) * abs(side).pow(0.7) * outline(t, v) * 0.86, v)
        }.sortedBy { it[1] }
        for ((u, v) in clumps.map { it[0] to it[1] }) {
            val rx = when (t) { Thing.Tree.OAK -> 50.0; Thing.Tree.PINE -> 50.0; Thing.Tree.CYPRESS -> 20.0; Thing.Tree.POPLAR -> 28.0; else -> 36.0 } * (0.7 + random.nextDouble() * 0.6)
            val ry = when (t) { Thing.Tree.OAK -> 34.0; Thing.Tree.PINE -> 20.0; Thing.Tree.CYPRESS -> 46.0; Thing.Tree.POPLAR -> 44.0; else -> 42.0 } * (0.7 + random.nextDouble() * 0.6)
            val base = 0.28 + 0.24 * v + random.nextGaussian() * 0.05
            repeat(if (airy) 95 else 135) {
                val a = random.nextDouble() * 2 * PI
                val r = sqrt(random.nextDouble())
                val dy = -sin(a) * r
                leafAt(x(u) + cos(a) * r * rx, y(v) + dy * ry, base - dy * 0.38)
            }
        }
        return bitmap
    }

    /** L'immagine nitida e le copie sfocate, ognuna del doppio di quella prima: più piccole, tanto non hanno dettagli. */
    private fun levels(sharp: Bitmap): List<Bitmap> {
        sharp.setHasMipMap(true)
        val out = arrayListOf(sharp)
        var small = sharp
        for (i in 1 until LEVELS) {
            small = Bitmap.createScaledBitmap(small, max(2, small.width / 2), max(2, small.height / 2), true)
            // ingrandita di nuovo un po' alla volta: sullo schermo non si vedono i quadretti
            val twice = Bitmap.createScaledBitmap(small, small.width * 2, small.height * 2, true)
            out.add(if (i < 3) twice else Bitmap.createScaledBitmap(twice, twice.width * 2, twice.height * 2, true))
        }
        return out
    }
}
