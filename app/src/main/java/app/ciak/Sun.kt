package app.ciak

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tan

/**
 * Il sole di un posto e di un giorno, senza internet (formule della NOAA, precise a circa un minuto): alba e
 * tramonto, ora blu (sole da 6° a 4° sotto l'orizzonte) e ora d'oro (da 4° sotto a 6° sopra), con le direzioni.
 */
object Sun {
    const val RISE = -0.833
    const val BLUE = -6.0
    const val GOLD = -4.0
    const val HIGH = 6.0

    data class Position(val altitude: Double, val azimuth: Double)

    private fun rad(d: Double) = Math.toRadians(d)
    private fun deg(r: Double) = Math.toDegrees(r)

    /** Altezza sull'orizzonte e direzione (da nord, in senso orario) del sole, senza la rifrazione. */
    fun position(instant: Instant, lat: Double, lon: Double): Position {
        val jd = instant.epochSecond / 86400.0 + instant.nano / 86_400e9 + 2440587.5
        val t = (jd - 2451545.0) / 36525.0
        val l0 = (280.46646 + t * (36000.76983 + t * 0.0003032)).mod(360.0)
        val m = 357.52911 + t * (35999.05029 - 0.0001537 * t)
        val e = 0.016708634 - t * (0.000042037 + 0.0000001267 * t)
        val mr = rad(m)
        val c = sin(mr) * (1.914602 - t * (0.004817 + 0.000014 * t)) + sin(2 * mr) * (0.019993 - 0.000101 * t) +
            sin(3 * mr) * 0.000289
        val omega = 125.04 - 1934.136 * t
        val lambda = l0 + c - 0.00569 - 0.00478 * sin(rad(omega))
        val eps0 = 23.0 + (26.0 + (21.448 - t * (46.815 + t * (0.00059 - t * 0.001813))) / 60.0) / 60.0
        val eps = eps0 + 0.00256 * cos(rad(omega))
        val decl = asin(sin(rad(eps)) * sin(rad(lambda)))
        val y = tan(rad(eps / 2)).pow(2)
        val l0r = rad(l0)
        val eqTime = 4 * deg(y * sin(2 * l0r) - 2 * e * sin(mr) + 4 * e * y * sin(mr) * cos(2 * l0r) -
            0.5 * y * y * sin(4 * l0r) - 1.25 * e * e * sin(2 * mr))
        val minutes = (instant.epochSecond.mod(86400L)) / 60.0 + instant.nano / 60e9
        val solar = (minutes + eqTime + 4 * lon).mod(1440.0)
        val hourAngle = rad(solar / 4 - 180)
        val phi = rad(lat)
        val cosZenith = (sin(phi) * sin(decl) + cos(phi) * cos(decl) * cos(hourAngle)).coerceIn(-1.0, 1.0)
        val altitude = 90 - deg(acos(cosZenith))
        val azimuth = (deg(atan2(sin(hourAngle), cos(hourAngle) * sin(phi) - tan(decl) * cos(phi))) + 180).mod(360.0)
        return Position(altitude, azimuth)
    }

    /** Un momento del giorno: l'ora (nel fuso del progetto) e dove sta il sole. */
    data class Moment(val time: LocalTime, val azimuth: Double)

    /** La luce di un giorno; null dove non succede (d'estate al nord il sole può non scendere a -6°). */
    data class Day(
        val blueMorning: Moment?,
        val goldMorning: Moment?,
        val sunrise: Moment?,
        val goldMorningEnd: Moment?,
        val noon: Moment,
        val noonAltitude: Double,
        val goldEvening: Moment?,
        val sunset: Moment?,
        val blueEvening: Moment?,
        val night: Moment?,
    ) {
        /** Inizio e fine della luce scelta; per alba e tramonto un quarto d'ora prima e dopo. */
        fun window(light: Light): Pair<LocalTime, LocalTime?>? = when (light) {
            Light.ANY -> null
            Light.BLUE_MORNING -> blueMorning?.let { it.time to goldMorning?.time }
            Light.SUNRISE -> sunrise?.let { it.time.minusMinutes(15) to it.time.plusMinutes(15) }
            Light.GOLDEN_MORNING -> goldMorning?.let { it.time to goldMorningEnd?.time }
            Light.DAY -> goldMorningEnd?.let { it.time to goldEvening?.time }
            Light.GOLDEN_EVENING -> goldEvening?.let { it.time to blueEvening?.time }
            Light.SUNSET -> sunset?.let { it.time.minusMinutes(15) to it.time.plusMinutes(15) }
            Light.BLUE_EVENING -> blueEvening?.let { it.time to night?.time }
            Light.NIGHT -> night?.let { it.time to null }
        }
    }

    fun day(date: LocalDate, lat: Double, lon: Double, zone: ZoneId): Day {
        val from = date.atStartOfDay(zone).toInstant()
        val to = date.plusDays(1).atStartOfDay(zone).toInstant()
        val step = 300L
        // il sole ogni 5 minuti, poi si stringe dove passa una soglia
        val times = generateSequence(from) { it.plusSeconds(step) }.takeWhile { !it.isAfter(to) }.toList()
        val alts = times.map { position(it, lat, lon).altitude }
        fun moment(t: Instant) = Moment(t.atZone(zone).toLocalTime(), position(t, lat, lon).azimuth)
        fun cross(level: Double, rising: Boolean): Moment? {
            for (i in 1 until times.size) {
                val a = alts[i - 1] - level
                val b = alts[i] - level
                if (rising && a < 0 && b >= 0 || !rising && a >= 0 && b < 0) {
                    var lo = times[i - 1]
                    var hi = times[i]
                    repeat(12) {
                        val mid = lo.plusMillis((hi.toEpochMilli() - lo.toEpochMilli()) / 2)
                        val above = position(mid, lat, lon).altitude >= level
                        if (above == rising) hi = mid else lo = mid
                    }
                    return moment(hi)
                }
            }
            return null
        }
        val top = alts.indices.maxBy { alts[it] }
        return Day(
            blueMorning = cross(BLUE, true),
            goldMorning = cross(GOLD, true),
            sunrise = cross(RISE, true),
            goldMorningEnd = cross(HIGH, true),
            noon = moment(times[top]),
            noonAltitude = alts[top],
            goldEvening = cross(HIGH, false),
            sunset = cross(RISE, false),
            blueEvening = cross(GOLD, false),
            night = cross(BLUE, false),
        )
    }

    /** «sud-ovest» per 225°. */
    fun direction(azimuth: Double): String {
        val names = listOf("nord", "nord-est", "est", "sud-est", "sud", "sud-ovest", "ovest", "nord-ovest")
        return names[(((azimuth + 22.5).mod(360.0)) / 45).toInt() % 8]
    }

    /** L'ora prevista di una ripresa: quella scritta, altrimenti l'inizio della sua luce (se si sa calcolare). */
    fun planned(project: Project, shot: Shot): LocalTime? {
        shot.at()?.let { return it }
        if (shot.light == Light.ANY || shot.day == null) return null
        val spot = project.spot(shot.spot)?.takeIf { it.located } ?: return null
        return day(shot.day, spot.lat!!, spot.lon!!, project.zoneId()).window(shot.light)?.first
    }
}
