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
 * Le chiome degli alberi della scena dei movimenti: immagini fatte dall'app una volta sola, foglia per foglia (niente file),
 * una per tipo ([Thing.Tree]). La luce viene dall'alto, così vanno bene da ogni lato. Di ognuna ci sono anche le copie già
 * sfocate, ogni volta del doppio: per il fuori fuoco basta sfumare fra due. Si preparano a parte: finché non sono pronte
 * [crown] dà null.
 */
internal object Trees {
    /** Il bordo vuoto attorno alla chioma, in parti dell'immagine: ci sta lo sfocato. */
    const val MARGIN = 0.14f
    /** Quante copie: nitida e poi sfocata di 2, 4, 8… pixel. */
    const val LEVELS = 6

    private val crowns = arrayOfNulls<List<Bitmap>>(Thing.Tree.entries.size)
    private var started = false

    fun crown(tree: Thing.Tree, ready: () -> Unit): List<Bitmap>? {
        synchronized(crowns) {
            crowns[tree.ordinal]?.let { return it }
            if (started) return null
            started = true
        }
        Thread({
            for (t in Thing.Tree.entries) {
                val made = levels(paint(t))
                synchronized(crowns) { crowns[t.ordinal] = made }
                ready()
            }
        }, "alberi").apply { isDaemon = true }.start()
        return null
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
