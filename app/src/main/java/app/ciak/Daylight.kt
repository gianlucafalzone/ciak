package app.ciak

/**
 * L'ora del giorno nei disegni dei movimenti: da dove arriva il sole e i colori di cielo, aria, prato, nuvole e ombre.
 * [sky] va dall'alto all'orizzonte; [air] è il colore di quello che è lontano, tanto più quanto è alto [mist]; [filter]
 * colora tutta la scena (moltiplica; [sky] è già il colore finale), [glow] è l'alone attorno al sole; [cloudLight] e [cloudShade]
 * le nuvole dove prendono luce e sotto. [city]: quanto si vedono le luci della città (0 spente, 1 di notte), che il [filter]
 * non scurisce. Di notte il «sole» è la luna.
 */
enum class Daylight(
    val label: String, val sun: P3, val sky: IntArray, val air: Int, val mist: Double, val groundFar: Int, val groundNear: Int,
    val filter: Int, val glow: Int, val disc: Int, val cloudLight: Int, val cloudShade: Int, val shadow: Int, val city: Double,
) {
    DAY("Giorno", Sight.SUN, colors(0xFF3F78BD, 0xFF6F9BCB, 0xFFA0C0DD, 0xFFCFE2EF), 0xFFC6D8E4.toInt(), 1.0,
        0xFF94AE80.toInt(), 0xFF46703A.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFE8B8.toInt(), 0xFFFFFBEF.toInt(),
        0xFFFFFFFF.toInt(), 0xFFA9BACB.toInt(), 0x3A101C0A, 0.0),

    /** Il sole appena sopra i monti, davanti a destra: rosa e oro, con la nebbiolina sul prato. */
    DAWN("Alba", direction(20.0, 13.0), colors(0xFF4F74B4, 0xFFA3A0CC, 0xFFF3B4B2, 0xFFFFDCA6), 0xFFEBC2B4.toInt(), 1.5,
        0xFFC2AE8C.toInt(), 0xFF5C7345.toInt(), 0xFFFFDCC4.toInt(), 0xFFFFB870.toInt(), 0xFFFFF3D2.toInt(),
        0xFFFFDCC0.toInt(), 0xFFA88BA8.toInt(), 0x44241F38, 0.65),

    /** Il sole basso davanti a sinistra: viola, rosso e arancio. */
    SUNSET("Tramonto", direction(-23.0, 11.5), colors(0xFF39407F, 0xFF8E5796, 0xFFEB6F5E, 0xFFFFBC5E), 0xFFCF8E7C.toInt(), 1.25,
        0xFFB08A5E.toInt(), 0xFF50602F.toInt(), 0xFFFFCDAA.toInt(), 0xFFFF8A3C.toInt(), 0xFFFFE3A0.toInt(),
        0xFFFFA873.toInt(), 0xFF74507C.toInt(), 0x4E1E1530, 0.8),

    /** La luna davanti a sinistra, le stelle, e le strade illuminate solo dalla città. */
    NIGHT("Notte", direction(-17.0, 15.0), colors(0xFF050918, 0xFF0C1532, 0xFF1C2850, 0xFF473E5C), 0xFF8E93B8.toInt(), 1.2,
        0xFF848A96.toInt(), 0xFF415A46.toInt(), 0xFF53609A.toInt(), 0xFF7F96D8.toInt(), 0xFFF2F5FF.toInt(),
        0xFF97A0C4.toInt(), 0xFF3E4566.toInt(), 0x30000008, 1.0);

    /** Lampioni, finestre e fari accesi. */
    val lamps get() = city > 0

    /** Il cielo da disegnare perché dopo il [filter] resti [sky]. */
    val skyBefore = IntArray(sky.size) { i ->
        fun ch(shift: Int) = (((sky[i] shr shift) and 0xFF) * 255 / ((filter shr shift) and 0xFF)).coerceAtMost(255) shl shift
        (0xFF shl 24) or ch(16) or ch(8) or ch(0)
    }

    /** Quanto spazio prendono i colori del cielo sopra l'orizzonte (parti dell'altezza dell'immagine). */
    val skyHigh get() = if (this == DAY) 0.9f else 0.62f

    /** Quanto è lunga per terra l'ombra di una cosa alta un metro: col sole basso si allunga, ma non all'infinito. */
    val stretch: Double = (kotlin.math.hypot(sun.x, sun.y) / sun.z).coerceAtMost(2.7)

    /** Verso dove va l'ombra, per ogni metro d'altezza. */
    val cast: P3 = P3(-sun.x, -sun.y).let { it * (stretch / it.length()) }
}

private fun colors(vararg c: Long) = IntArray(c.size) { c[it].toInt() }

/** La direzione del sole: [azimuth] gradi da davanti (+y) verso destra, [height] gradi sopra l'orizzonte. */
private fun direction(azimuth: Double, height: Double): P3 {
    val a = Math.toRadians(azimuth)
    val e = Math.toRadians(height)
    return P3(kotlin.math.sin(a) * kotlin.math.cos(e), kotlin.math.cos(a) * kotlin.math.cos(e), kotlin.math.sin(e))
}
