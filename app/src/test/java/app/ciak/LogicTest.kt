package app.ciak

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot

class LogicTest {

    /** I preset: la registrazione più alta, gli ISO col segno dell'S-Log3, il riassunto, il salvataggio. */
    @Test
    fun presets() {
        assertEquals(0x34L, Presets.best(listOf(0x3CL, 0x34L, 0x38L)))
        val iso = Ptp.Prop(0xD21E, 6, true, true, 0x10000320, choices = listOf(0x10000320L, 0x10000640L))
        assertEquals(0x10000640L, Presets.resolve(iso, 1600L))
        assertNull(Presets.resolve(Ptp.Prop(0xD241, 2, true, true, 8, choices = listOf(8L, 9L)), 0xBL))
        assertEquals("PP8 S-Log3 · XAVC S 4K · 25p · Registr. massima · 1/50 · ISO 800", Presets.FIRST.summary())
        val props = listOf(Ptp.Prop(0xD21E, 6, true, true, 800), Ptp.Prop(0xD0D0, 2, true, true, 6), Ptp.Prop(Ptp.RECORDING, 4, true, true, 0x38))
        val made = Presets.capture("x", props, setOf(0xD21E, Presets.FPS, Ptp.RECORDING), highest = true)
        assertEquals(listOf(Presets.FPS to 6L, Ptp.RECORDING to Presets.MAX, 0xD21E to 800L), made.values)
        assertEquals("25p", Presets.suggestedName(made.values))
        val back = Preset.parse(JSONObject(Presets.FIRST.toJson().toString()))
        assertEquals(Presets.FIRST.name, back.name)
        assertEquals(Presets.FIRST.values, back.values)
    }

    /** Parigi: 4 giornate in ordine di luce; aggiungerle non raddoppia e non tocca quello che c'era. */
    @Test
    fun paris() {
        assertEquals(4, Paris.DAYS.size)
        val ideas = Paris.DAYS.flatMap { it.ideas }
        assertEquals(ideas.size, ideas.map { it.what }.toSet().size)
        for (i in ideas) {
            assertNotNull(i.place, Moves.byId(i.move))
            assertTrue(i.place, i.framing in Choices.framing)
            assertTrue(i.place, i.lat in 48.80..48.92 && i.lon in 2.25..2.42)
        }
        for (d in Paris.DAYS) assertEquals(d.title, d.ideas.map { it.light }.sorted(), d.ideas.map { it.light })

        val first = Paris.DAYS[0].ideas[0]
        val mine = Shot("mia", "La mia ripresa")
        val project = Project("p", "Parigi", LocalDate.of(2027, 1, 2), LocalDate.of(2027, 1, 3), "Europe/Paris",
            spots = listOf(Spot("t", first.place.uppercase())), shots = listOf(mine))
        val added = Paris.add(Paris.add(project, 0), 0)
        assertEquals(Paris.DAYS[0].ideas.size, added.spots.size)
        assertEquals(Paris.DAYS[0].ideas.size + 1, added.shots.size)
        assertEquals(mine, added.shots[0])
        assertEquals(first.lat, added.spot("t")!!.lat!!, 0.0)
        assertTrue(added.shots.drop(1).all { it.day == LocalDate.of(2027, 1, 2) && added.spot(it.spot) != null })
        // la terza giornata non c'è nel progetto di due giorni: la ripresa resta senza giorno
        assertNull(Paris.add(project, 2).shots.last().day)

        // le lenti: lo zoom sta fra 16 e 35 mm; ci si avvicina o allontana camminando solo con lui (ha l'autofocus)
        for (i in ideas) if (i.lens == Paris.Lens.WIDE) assertTrue(i.place, i.mm in 16..35) else assertEquals(0, i.mm)
        for (i in ideas.filter { it.move in setOf("push-in", "pull-out") }) assertEquals(i.place, Paris.Lens.WIDE, i.lens)
        assertEquals(Paris.Lens.entries.toSet(), ideas.map { it.lens }.toSet())
        assertEquals("Sony 16-35 f/4 PZ a 24 mm", added.shots[1].lens)
        // nelle riprese già aggiunte senza lente la si scrive; quelle scritte a mano e le altre restano
        val bare = added.copy(shots = added.shots.mapIndexed { n, s -> s.copy(lens = if (n == 2) "Il mio" else "") })
        assertTrue(Paris.missingLenses(bare))
        val filled = Paris.withLenses(bare)
        assertEquals("", filled.shots[0].lens)
        assertEquals(first.glass, filled.shots[1].lens)
        assertEquals("Il mio", filled.shots[2].lens)
        assertTrue(!Paris.missingLenses(filled))
    }

    /** Le foto dei posti: ogni posto ha le sue ricerche e la risposta di Commons si legge in ordine. */
    @Test
    fun photos() {
        val ideas = Paris.DAYS.flatMap { it.ideas }
        for (i in ideas) {
            assertEquals(i, Photos.ideaAt(i.place.uppercase())!!.second)
            assertTrue(i.place, Photos.words(i).isNotBlank() && Photos.searches(i).last().second == Photos.COUNT)
        }
        assertNull(Photos.ideaAt("Casa mia"))
        assertTrue(Photos.url("Pont des Arts").endsWith("gsrsearch=filetype%3Abitmap+Pont+des+Arts"))

        fun page(index: Int, name: String, mime: String = "image/jpeg") =
            """{"index":$index,"imageinfo":[{"mime":"$mime","thumburl":"https://x/$name.jpg","descriptionurl":"https://x/$name",
                "extmetadata":{"Artist":{"value":"<a href=\"u\">Anna &amp; Bo</a>"},"LicenseShortName":{"value":"CC BY-SA 4.0"}}}]}"""
        val found = Photos.parse("""{"query":{"pages":[${page(2, "b")},${page(1, "a")},${page(3, "c", "image/png")}]}}""")
        assertEquals(listOf("https://x/a.jpg", "https://x/b.jpg"), found.map { it.image })
        assertEquals("Anna & Bo · CC BY-SA 4.0", found[0].credit)
        assertTrue(Photos.parse("""{"batchcomplete":true}""").isEmpty())
        // un errore di Commons non passa per «nessuna foto»
        assertEquals("errore ratelimited",
            runCatching { Photos.parse("""{"error":{"code":"ratelimited"}}""") }.exceptionOrNull()?.message)
        // le foto da internet, quando Commons non ne dà
        assertTrue(Photos.webUrl(ideas.first()).endsWith("&q=Eiffel+Tower+Trocad%C3%A9ro+Paris"))

        val many = (1..10).map { Photos.Photo("https://x/$it", "", "", "") }
        val first = Photos.merge(emptyList(), many, 4)
        assertEquals(4, first.size)
        assertEquals(many.take(6), Photos.merge(first, many, 6))
    }

    /** I movimenti: tutti completi, e i disegni fanno quello che dicono. */
    @Test
    fun moves() {
        assertEquals(Moves.ALL.size, Moves.ALL.map { it.id }.toSet().size)
        for (m in Moves.ALL) {
            assertTrue(m.id, m.gimbal.steps.isNotEmpty() && m.hand.steps.isNotEmpty() && m.sony.isNotEmpty() && m.mistakes.isNotEmpty())
            assertTrue(m.name, m.name in Choices.movement)
            // la riga in scaletta e il resto, per tutti; si abbina con altri movimenti che esistono
            val n = m.notes
            assertNotNull(m.id, n)
            assertTrue(m.id, n!!.pairs.isNotEmpty() && n.pairs.all { (id, _) -> id != m.id && Moves.byId(id) != null })
            assertTrue(m.id, listOf(n.line.size, n.line.angle, n.line.motion, n.line.lens, n.line.time, n.line.tip, n.page, n.board).none { it.isBlank() })
            assertTrue(m.id, m.subjects.isNotEmpty() && MoveNotes.subjectNote(m.id, m.subjects).isNotBlank())
            if (m.needsDrone) assertNotNull(m.id, m.drone)
            m.drone?.let { assertTrue(m.id, it.steps.isNotEmpty()) }
        }
        assertTrue(MoveNotes.drone.keys.all { Moves.byId(it) != null } && MoveNotes.notes.keys.all { Moves.byId(it) != null })
        assertTrue(MoveNotes.droneOnly.all { Moves.byId(it) != null })
        assertEquals(Part.entries.toSet(), Moves.ALL.map { it.part }.toSet())
        assertEquals(Choices.movement.size, Choices.movement.toSet().size)
        // il giro: fermo, poi parte e arriva piano, poi fermo
        assertEquals(0.0, Clock().progress(0.05), 0.0)
        assertEquals(1.0, Clock().progress(0.9), 0.0)
        assertEquals(0.4, Clock().progress(Clock().cycleAt(0.4)), 0.001)
        val w = 1600.0
        val h = 900.0
        fun shot(m: Move, s: Double, p: P3) = Sight.project(m.pose(s), p, m.mmAt(s), w, h)
        fun subject(m: Move, s: Double, z: Double = 1.35) = m.subject(s).at.let { shot(m, s, P3(it.x, it.y, z)) }!!
        fun tall(m: Move, s: Double) = subject(m, s, 0.0)[1] - subject(m, s, 1.75)[1]
        // dietro la fotocamera non si vede
        assertNull(Sight.project(Pose(P3(0.0, 0.0, 1.5), 0.0), P3(0.0, -2.0, 1.5), 35.0, w, h))
        // push-in: il soggetto cresce; pull-out: diventa piccolo
        assertTrue(tall(Moves.byId("push-in")!!, 1.0) > 3 * tall(Moves.byId("push-in")!!, 0.0))
        assertTrue(tall(Moves.byId("pull-out")!!, 1.0) < tall(Moves.byId("pull-out")!!, 0.0) / 3)
        // orbit, follow, tracking: il soggetto resta al centro
        for (id in listOf("orbit", "follow", "lead", "tracking", "parallax"))
            for (s in listOf(0.0, 0.3, 0.7, 1.0)) assertEquals("$id $s", w / 2, subject(Moves.byId(id)!!, s)[0], w * 0.02)
        // orbit: alla fine si è tornati al punto di partenza, a metà si è dall'altra parte
        val orbit = Moves.byId("orbit")!!
        assertEquals(orbit.pose(0.0).at.y, orbit.pose(1.0).at.y, 0.001)
        assertTrue(orbit.pose(0.5).at.y > 2)
        // reveal: all'inizio la colonna copre il soggetto, alla fine no
        val reveal = Moves.byId("reveal")!!
        val column = reveal.extras.first { it.kind == Thing.Kind.COLUMN }
        fun covered(s: Double): Boolean {
            val pose = reveal.pose(s)
            val c = Sight.project(pose, column.at + P3(0.0, 0.0, 1.35), reveal.mm, w, h)!!
            val half = column.width / 2 * Sight.focal(reveal.mm, w) / c[2]
            return abs(subject(reveal, s)[0] - c[0]) < half
        }
        assertTrue(covered(0.0))
        assertFalse(covered(1.0))
        // crane: sale e alla fine guarda in giù
        val crane = Moves.byId("crane")!!
        assertTrue(crane.pose(1.0).at.z > 2 && crane.pose(0.0).at.z < 0.5 && crane.pose(1.0).pitch < -0.2)
        // low mode: rasoterra e guarda in su
        assertTrue(Moves.byId("low")!!.pose(0.5).let { it.at.z < 0.3 && it.pitch > 0 })
        // zoom: la camera non si muove, il soggetto cresce come la focale
        val zoom = Moves.byId("zoom")!!
        assertEquals(zoom.pose(0.0).at, zoom.pose(1.0).at)
        assertEquals(zoom.mmAt(1.0) / zoom.mmAt(0.0), tall(zoom, 1.0) / tall(zoom, 0.0), 0.05)
        // dolly zoom: il soggetto resta della stessa grandezza, la casa dietro cresce
        val vertigo = Moves.byId("dolly-zoom")!!
        assertEquals(tall(vertigo, 0.0), tall(vertigo, 1.0), tall(vertigo, 0.0) * 0.03)
        val house = vertigo.extras.first { it.kind == Thing.Kind.HOUSE }
        fun houseTall(s: Double) = shot(vertigo, s, house.at)!![1] - shot(vertigo, s, house.at + P3(0.0, 0.0, house.height))!![1]
        assertTrue(houseTall(1.0) > 1.5 * houseTall(0.0))
        // whip: comincia sul soggetto e finisce sull'altro, quasi tutto in un attimo
        val whip = Moves.byId("whip")!!
        assertEquals(w / 2, subject(whip, 0.0)[0], w * 0.02)
        val other = whip.extras.first { it.kind == Thing.Kind.PERSON }.at
        assertEquals(w / 2, shot(whip, 1.0, P3(other.x, other.y, 1.4))!![0], w * 0.02)
        assertTrue(abs(whip.pose(0.4).yaw - whip.pose(0.6).yaw) > 0.9 * abs(whip.pose(0.0).yaw - whip.pose(1.0).yaw))
        // dutch e vortex: girano sull'asse, uno poco e fermo, l'altro un giro intero
        assertEquals(0.35, Moves.byId("dutch")!!.pose(1.0).roll, 0.001)
        assertEquals(2 * Math.PI, Moves.byId("vortex")!!.pose(1.0).roll, 0.001)
        // gli altri nomi non si ripetono e non coincidono coi nomi dei movimenti
        val names = Moves.ALL.flatMap { it.also } + Moves.ALL.map { it.name }
        assertEquals(names.size, names.toSet().size)
        // il soggetto resta al centro anche qui
        for (id in listOf("arc", "double-dolly", "snorricam", "robot-arm", "pass-through", "chase-car", "aerial-pullback"))
            for (s in listOf(0.0, 0.5, 1.0)) assertEquals("$id $s", w / 2, Moves.byId(id)!!.subject(s).at.let { shot(Moves.byId(id)!!, s, P3(it.x, it.y, if (id == "chase-car") 0.9 else 1.35)) }!![0], w * 0.03)
        // crash zoom: quasi tutto lo zoom in un attimo; zoom nell'occhio: alla fine l'occhio è grande quanto un quarto del quadro
        val crash = Moves.byId("crash-zoom")!!
        assertTrue(crash.mmAt(0.6) - crash.mmAt(0.4) > 0.9 * (crash.mmAt(1.0) - crash.mmAt(0.0)))
        val eye = Moves.byId("eye")!!
        assertEquals(300.0, eye.mmAt(1.0), 0.01)
        assertTrue(0.03 * Sight.focal(eye.mmAt(1.0), w) / (eye.subject(1.0).at.y - eye.pose(1.0).at.y) > w / 5)
        // turntable: gira il soggetto, non la camera
        val turntable = Moves.byId("turntable")!!
        assertEquals(turntable.pose(0.0), turntable.pose(1.0))
        assertEquals(2 * Math.PI, turntable.subject(1.0).facing - turntable.subject(0.0).facing, 0.001)
        // pedestal: sale senza inclinarsi; earth zoom: da 200 m fino all'altezza degli occhi
        val pedestal = Moves.byId("pedestal")!!
        assertTrue(pedestal.pose(1.0).at.z > pedestal.pose(0.0).at.z + 1 && pedestal.pose(0.5).pitch == 0.0)
        val earth = Moves.byId("earth-zoom")!!
        assertTrue(earth.pose(0.0).at.z > 150 && earth.pose(1.0).at.z < 2 && earth.pose(0.0).pitch < -1.4)
        // pass-through: si passa davvero dalla porta, sotto l'architrave
        val door = Moves.byId("pass-through")!!
        assertTrue(door.pose(0.0).at.y < -1.5 && door.pose(1.0).at.y > -1.5 && door.pose(0.5).at.z < 2.15)
        // la sfocatura: col 50 a f/2 il vicino è molto sfocato, col 16 a f/8 quasi niente
        assertTrue(Sight.blur(50.0, 2.0, 3.6, 1.1, 1000.0) > 15)
        assertTrue(Sight.blur(16.0, 8.0, 3.0, 1.0, 1000.0) < 2)
        assertEquals(0.0, Sight.blur(50.0, 2.0, 3.6, 3.6, 1000.0), 0.0)
    }

    @Test fun robotArm() {
        val move = Moves.byId("robot-arm")!!
        assertFalse(move.blur)
        // a 60 fotogrammi al secondo la camera non salta mai più di un'immagine della persona alla volta: niente scatti
        val frames = (move.clock.cycle * 60 / 1000).toInt()
        val az = (0..frames).map { i ->
            val s = move.clock.progress(i / frames.toDouble())
            People.seen(move.pose(s).at, move.subject(s)).first
        }
        val steps = az.zipWithNext { a, b -> b - a }
        assertTrue("${steps.maxOf { abs(it) }}", steps.all { abs(it) < People.AZ_STEP })
        // va sempre nello stesso verso, fa un giro ampio, parte e arriva piano
        assertTrue(steps.all { it > -1e-9 } || steps.all { it < 1e-9 })
        assertTrue(abs(az.last() - az.first()) > 120)
        val moved = steps.filter { abs(it) > 1e-9 }
        assertTrue(abs(moved.first()) < 0.1 && abs(moved.last()) < 0.1)
    }

    @Test fun snorricam() {
        val move = Moves.byId("snorricam")!!
        val (w, h) = 1000.0 to 562.5
        fun on(s: Double, p: P3) = Sight.project(move.pose(s), p, move.mmAt(s), w, h)!!
        // cammina in avanti svelto e senza fermarsi: più di un metro e mezzo al secondo, tutto il tempo
        val seconds = move.clock.cycle / 1000.0
        for (i in 0 until 100) {
            assertEquals(i / 100.0, move.clock.progress(i / 100.0), 1e-9)
            val walked = move.subject((i + 1) / 100.0).at.y - move.subject(i / 100.0).at.y
            assertTrue("$walked", walked / (seconds / 100) > 1.5 && move.subject(i / 100.0).walking)
        }
        // la camera è vicina al viso e un po' più in basso: guarda in su, ma non troppo; gli sta sempre davanti
        for (i in 0..200) {
            val pose = move.pose(i / 200.0)
            val who = move.subject(i / 200.0)
            val away = (pose.at - who.at).dot(P3(Math.sin(who.facing), cos(who.facing)))
            assertTrue("$away", away > 0.6 && away < 0.85)
            val up = Math.toDegrees(pose.pitch)
            assertTrue("$up", up > 8 && up < 22)
        }
        // il viso resta fermo nel quadro, anche se il corpo va su e giù, e lo sfondo sobbalza a ogni passo
        fun face(s: Double): DoubleArray {
            val who = move.subject(s)
            val step = 2 * Math.PI * (0.28 + (who.at.y - move.subject(0.0).at.y) / People.stride(who))
            val bob = 0.021 * People.scale(who) * cos(2 * step - 4 * Math.PI * 0.31)
            return on(s, P3(0.0, who.at.y, 1.48 + bob))
        }
        // un punto sei metri alle sue spalle, dovunque sia girato
        val far = (0..200).map { i -> val s = i / 200.0; val who = move.subject(s); on(s, who.at - P3(Math.sin(who.facing), cos(who.facing)) * 6.0 + P3(0.0, 0.0, 1.5))[1] }
        for (i in 0..200) assertEquals(w / 2, face(i / 200.0)[0], w * 0.02)
        for (i in 0..200) assertEquals(h / 2, face(i / 200.0)[1], h * 0.02)
        assertTrue("${far.max() - far.min()}", far.max() - far.min() > h * 0.04)
        // finito il giro, le gambe sono allo stesso punto del passo: ricomincia senza saltare
        val strides = (move.subject(1.0).at.y - move.subject(0.0).at.y) / People.stride(move.subject(0.0))
        assertEquals(Math.round(strides).toDouble(), strides, 1e-9)
        // gira una volta intera su sé stesso, senza scatti, e la camera con lui
        assertEquals(0.0, move.subject(0.0).facing, 1e-9)
        assertEquals(2 * Math.PI, move.subject(1.0).facing, 1e-9)
        assertEquals(Math.PI, move.subject(0.5).facing, 1e-9)
        for (i in 0 until 200) {
            val turned = move.subject((i + 1) / 200.0).facing - move.subject(i / 200.0).facing
            assertTrue("$i $turned", turned >= 0.0 && turned < 0.08)
        }
        // girando, il sole entra nell'inquadratura: con tutte le luci c'è quando è fuori e quando è dentro
        for (light in Daylight.entries) {
            val seen = (0..200).map { i ->
                val pose = move.pose(i / 200.0)
                val sun = Sight.project(pose, pose.at + light.sun * 1000.0, move.mm, w, h)
                sun != null && sun[0] in 0.0..w && sun[1] in 0.0..h
            }
            assertTrue("$light", seen.any { it } && seen.any { !it })
        }
    }

    @Test fun lived() {
        // alle fermate c'è gente che aspetta, sotto la pensilina e non in strada
        assertTrue(Moves.waiting.size >= 10)
        for (stop in Moves.STOPS) assertTrue(Moves.waiting.count { (it.first.at - stop.at).length() < 3.0 } >= 3)
        for ((who, gait) in Moves.waiting) {
            assertTrue(!who.walking && who.tone in 1..People.PASSERS.size)
            assertEquals("walk20", gait.pose(who))
            for (r in Moves.world.mapNotNull { it.road }) assertTrue("${who.at}", r.track.distance(who.at) > r.width / 2 + 0.5)
        }
        // tanta gente a piedi
        assertTrue(Moves.passers(Moves.byId("orbit")!!, 0.0).size >= 30)
        // nel parco cani e gatti, mai fra la camera e il soggetto né addosso
        val pets = Moves.ALL.map { move -> move to Moves.pets(move, 12.0) }
        assertTrue(pets.count { (_, all) -> all.any { !it.walking && it.height < 0.4 } } > Moves.ALL.size / 3)
        assertTrue(pets.count { (_, all) -> all.any { it.walking } } > Moves.ALL.size / 3)
        for ((move, all) in pets) for (pet in all) if (!pet.walking) for (i in 0..40) {
            assertTrue("${move.id}", (pet.at - move.subject(i / 40.0).at).length() > 2.0)
        }
        // murales e scritte: qualche casa sì, qualcuna no
        val houses = Moves.world.filter { it.kind == Thing.Kind.HOUSE }
        assertTrue(houses.count { Moves.mural(it) != null } in 5..houses.size / 2)
        assertTrue(houses.count { Moves.tag(it) != null } in 8..houses.size * 2 / 3)
        assertTrue(houses.none { Moves.mural(it) != null && Moves.tag(it) != null })
        assertTrue(houses.mapNotNull { Moves.mural(it) }.all { it in 0 until Moves.MURALS })
        // tante case e palazzi, alcuni alti, e la camera non ci finisce dentro
        assertTrue("${houses.size}", houses.size >= 60)
        assertTrue(houses.any { it.height > 14 })
        for (move in Moves.ALL) for (i in 0..40) {
            val p = move.pose(i / 40.0).at
            for (t in houses) assertTrue("${move.id} ${t.at}", p.z > t.height + 0.3 || hypot(p.x - t.at.x, p.y - t.at.y) > t.width / 2 + 0.3)
        }
    }

    private fun near(expected: String, actual: LocalTime?, minutes: Int = 3) {
        assertNotNull("manca $expected", actual)
        val diff = abs(LocalTime.parse(expected).toSecondOfDay() - actual!!.toSecondOfDay()) / 60
        assertTrue("atteso $expected, calcolato $actual", diff <= minutes)
    }

    @Test
    fun sunrise() {
        // Roma, 14 dicembre 2026: alba 7:30, tramonto 16:39 (ora solare)
        val rome = Sun.day(LocalDate.of(2026, 12, 14), 41.9028, 12.4964, ZoneId.of("Europe/Rome"))
        near("07:30", rome.sunrise?.time)
        near("16:39", rome.sunset?.time)
        assertTrue(rome.sunrise!!.azimuth in 115.0..127.0)
        assertTrue(rome.noonAltitude in 23.0..26.0)
        // Parigi, 21 giugno 2026: alba 5:47, tramonto 21:58 (ora legale)
        val paris = Sun.day(LocalDate.of(2026, 6, 21), 48.8566, 2.3522, ZoneId.of("Europe/Paris"))
        near("05:47", paris.sunrise?.time)
        near("21:58", paris.sunset?.time)
        // l'ora d'oro della sera prima del tramonto, l'ora blu dopo
        assertTrue(paris.goldEvening!!.time < paris.sunset!!.time)
        assertTrue(paris.blueEvening!!.time > paris.sunset!!.time)
        assertTrue(paris.night!!.time > paris.blueEvening!!.time)
        assertEquals("nord-ovest", Sun.direction(paris.sunset!!.azimuth))
        assertEquals(paris.goldEvening!!.time, paris.window(Light.GOLDEN_EVENING)!!.first)
        assertNull(paris.window(Light.ANY))
    }

    @Test
    fun polar() {
        // Tromsø a giugno: il sole non tramonta
        val day = Sun.day(LocalDate.of(2026, 6, 21), 69.65, 18.96, ZoneId.of("Europe/Oslo"))
        assertNull(day.sunset)
        assertTrue(day.noonAltitude > 0)
    }

    @Test
    fun planned() {
        val spot = Spot("s", "Trocadéro", 48.8616, 2.2893)
        val day = LocalDate.of(2026, 12, 20)
        val shot = Shot("a", "Torre", spot = "s", day = day, light = Light.SUNSET)
        val p = Project("p", "Parigi", day, day, zone = "Europe/Paris", spots = listOf(spot), shots = listOf(shot))
        // tramonto alle 16:56 circa: il quarto d'ora prima
        near("16:41", Sun.planned(p, shot))
        assertEquals(LocalTime.of(9, 5), Sun.planned(p, shot.copy(time = "09:05")))
        assertNull(Sun.planned(p, shot.copy(day = null)))
        assertNull(Sun.planned(p, shot.copy(spot = "")))
    }

    @Test
    fun coordinates() {
        assertEquals(41.89021 to 12.49223, Coords.parse("41.89021, 12.49223"))
        assertEquals(41.89021 to 12.49223, Coords.parse("41.89021 12.49223"))
        assertEquals(-33.8568 to 151.2153, Coords.parse("-33.8568,151.2153"))
        // il posto vero (!3d!4d) vale più del centro della mappa (@)
        assertEquals(48.8583701 to 2.2944813, Coords.parse("https://www.google.com/maps/place/Tour+Eiffel/@48.8580,2.2900,16z/" +
            "data=!4m6!3m5!1s0x0:0x8ddca9ee380ef7e0!8m2!3d48.8583701!4d2.2944813!16zL20vMDJqODE"))
        assertEquals(48.858 to 2.29, Coords.parse("https://www.google.com/maps/@48.858,2.29,15z"))
        assertEquals(45.4642 to 9.19, Coords.parse("https://maps.google.com/?q=45.4642,9.19"))
        assertEquals(45.4642 to 9.19, Coords.parse("https://www.google.com/maps/search/?api=1&query=45.4642%2C9.19"))
        assertEquals(43.7696 to 11.2558, Coords.parse("geo:43.7696,11.2558?z=17"))
        val dms = Coords.parse("41°53'24.8\"N 12°29'32.0\"E")!!
        assertEquals(41.89022, dms.first, 0.0001)
        assertEquals(12.49222, dms.second, 0.0001)
        assertEquals(-22.9519, Coords.parse("22°57'06.8\"S 43°12'38.8\"W")!!.first, 0.001)
        assertNull(Coords.parse("Tour Eiffel"))
        assertNull(Coords.parse("https://maps.app.goo.gl/abc123"))
        assertNull(Coords.parse("0, 0"))
        assertEquals("Tour Eiffel", Coords.name("Tour Eiffel\nhttps://maps.app.goo.gl/abc123"))
        assertEquals("Tour Eiffel", Coords.name("https://www.google.com/maps/place/Tour+Eiffel/@48.85,2.29,16z"))
        assertEquals("https://maps.app.goo.gl/abc123", Coords.link("Tour Eiffel https://maps.app.goo.gl/abc123"))
    }

    private val xml = """<?xml version="1.0" encoding="UTF-8"?>
<NonRealTimeMeta xmlns="urn:schemas-professionalDisc:nonRealTimeMeta:ver.2.20" lastUpdate="2026-12-14T10:24:00+01:00">
	<TargetMaterial umidRef="060A2B340101010501010D4313000000"/>
	<Duration value="701"/>
	<LtcChangeTable tcFps="50" halfStep="false">
		<LtcChange frameCount="0" value="00000010" status="increment"/>
	</LtcChangeTable>
	<CreationDate value="2026-12-14T10:23:45+01:00"/>
	<VideoFormat>
		<VideoRecPort port="DIRECT"/>
		<VideoFrame videoCodec="AVC_3840_2160_HP@L51" captureFps="100p" formatFps="50p"/>
		<VideoLayout pixel="3840" numOfVerticalLine="2160" aspectRatio="16:9"/>
	</VideoFormat>
	<Device manufacturer="Sony" modelName="ILCE-7M4" serialNo="1234567"/>
	<Lens modelName="FE 24-70mm F2.8 GM II"/>
	<AcquisitionRecord>
		<Group name="CameraUnitMetadataSet">
			<Item name="CaptureGammaEquation" value="s-log3-cine"/>
		</Group>
	</AcquisitionRecord>
</NonRealTimeMeta>"""

    @Test
    fun sonyXml() {
        assertEquals("C0012", SonyXml.clipName("C0012M01.XML"))
        assertEquals("c0012", SonyXml.clipName("PRIVATE/M4ROOT/CLIP/c0012m01.xml"))
        assertNull(SonyXml.clipName("C0012.MP4"))
        val clip = SonyXml.parse("C0012", xml)!!
        assertEquals(OffsetDateTime.parse("2026-12-14T10:23:45+01:00").toInstant().toEpochMilli(), clip.start)
        assertEquals(14.02, clip.seconds, 0.01)
        assertEquals("50p", clip.fps)
        assertEquals("100p", clip.capture)
        assertEquals(3840, clip.width)
        assertEquals("ILCE-7M4", clip.camera)
        assertEquals("FE 24-70mm F2.8 GM II", clip.lens)
        assertEquals("S-Log3", SonyXml.gamma(clip.gamma))
        assertEquals("4K 100p → 50p · S-Log3", SonyXml.describe(clip))
        assertEquals("0:14", Dates.clock(clip.seconds))
        assertNull(SonyXml.parse("X", "<NonRealTimeMeta/>"))
    }

    @Test
    fun matching() {
        val t = 1_800_000_000_000L
        val a = Shot("a", "Uno", takes = listOf(t))
        val b = Shot("b", "Due", takes = listOf(t + 20 * 60_000))
        val clips = listOf(
            Clip("C1", t - 60_000), // l'orologio della fotocamera un minuto indietro: va lo stesso alla prima
            Clip("C2", t + 5 * 60_000),
            Clip("C3", t + 21 * 60_000), // dopo il secondo ciak
            Clip("C4", t + 2 * 3600_000), // troppo tardi
            Clip("C5", t - 10 * 60_000), // prima di ogni ciak
            Clip("C6", t + 5 * 60_000 + 1, shot = "b", manual = true), // scelta a mano
        )
        val m = Matcher.match(listOf(a, b), clips).associate { it.name to it.shot }
        assertEquals(mapOf("C1" to "a", "C2" to "a", "C3" to "b", "C4" to "", "C5" to "", "C6" to "b"), m)
        // le clip già lette non si ripetono
        val p = Project("p", "P", shots = listOf(a, b), clips = Matcher.match(listOf(a, b), clips))
        val again = Matcher.merge(p, listOf(Clip("C2", t + 5 * 60_000), Clip("C7", t + 6 * 60_000)))
        assertEquals(7, again.clips.size)
        assertEquals("a", again.clips.first { it.name == "C7" }.shot)
        assertTrue(again.isDone(a))
    }

    @Test
    fun projectJson() {
        val p = Project("p", "Parigi a Natale", LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 23), "Europe/Paris", "nota",
            spots = listOf(Spot("s", "Trocadéro", 48.86, 2.29, "presto"), Spot("t", "Senza posizione")),
            shots = listOf(Shot("a", "Torre", "s", LocalDate.of(2026, 12, 21), Light.BLUE_EVENING, "", "Totale", "Panoramica",
                "24-70", "50p", "S-Log3", 20, "n", false, listOf(1L, 2L))),
            clips = listOf(SonyXml.parse("C0012", xml)!!.copy(shot = "a")), created = 5)
        val back = Project.parse(JSONObject(p.toJson().toString()))
        assertEquals(p, back)
        assertEquals(4, p.days().size)
        assertFalse(back.spots[1].located)
        assertEquals(listOf(p), Store.parse(Store.json(listOf(p))))
        assertEquals(emptyList<Project>(), Store.parse("rotto"))
        assertEquals("20–23 dicembre 2026", Dates.range(p.start, p.end))
        assertEquals("Parigi (UTC+1)", Dates.zone("Europe/Paris", LocalDate.of(2026, 12, 20)))
        assertEquals("Parigi (UTC+2)", Dates.zone("Europe/Paris", LocalDate.of(2026, 7, 1)))
        assertEquals("Kathmandu (UTC+5:45)", Dates.zone("Asia/Kathmandu"))
    }

    // ---- PTP

    private class Le {
        val out = ByteArrayOutputStream()
        fun u8(v: Int) = apply { out.write(v and 0xFF) }
        fun u16(v: Int) = apply { u8(v); u8(v ushr 8) }
        fun u32(v: Long) = apply { u16((v and 0xFFFF).toInt()); u16((v ushr 16 and 0xFFFF).toInt()) }
        fun u64(v: Long) = apply { u32(v and 0xFFFFFFFFL); u32(v ushr 32) }
        fun str(s: String) = apply {
            if (s.isEmpty()) u8(0) else {
                u8(s.length + 1); s.forEach { u16(it.code) }; u16(0)
            }
        }
        fun u16s(vararg v: Int) = apply { u32(v.size.toLong()); v.forEach { u16(it) } }
        fun bytes(): ByteArray = out.toByteArray()
    }

    @Test
    fun ptpContainers() {
        val c = Ptp.container(Ptp.COMMAND, Ptp.OPEN_SESSION, 0, intArrayOf(1))
        assertEquals(listOf(16, 0, 0, 0, 1, 0, 2, 0x10, 0, 0, 0, 0, 1, 0, 0, 0), c.map { it.toInt() and 0xFF })
        val d = Ptp.container(Ptp.DATA, Ptp.SONY_SET_B, 7, payload = Ptp.u16(2))
        assertEquals(14, d.size)
        val p = Ptp.packet(Le().u32(16).u16(Ptp.RESPONSE).u16(Ptp.OK).u32(3).u32(0xABCDL).bytes())
        assertEquals(Ptp.RESPONSE, p.type)
        assertEquals(Ptp.OK, p.code)
        assertEquals(3, p.transaction)
        assertEquals(0xABCD, p.params()[0])
    }

    @Test
    fun deviceInfo() {
        val payload = Le().u16(100).u32(0x11).u16(100).str("Sony PTP Extensions").u16(0)
            .u16s(0x1001, 0x1002, 0x9201, 0x9202, 0x9207, 0x9209).u16s(0xC201).u16s(0x5007).u16s(0x3801).u16s(0x3801, 0xB101)
            .str("Sony Corporation").str("ILCE-7M4").str("3.01").str("00000000000000003282933003954035").bytes()
        val info = Ptp.deviceInfo(payload)
        assertEquals("ILCE-7M4", info.model)
        assertEquals("3.01", info.version)
        assertEquals(0x11L, info.vendor)
        assertTrue(info.sonyRemote)
        assertFalse(info.files)
    }

    @Test
    fun sonyProps() {
        val payload = Le().u64(4)
            // diaframma: u16, modificabile, elenco di 3
            .u16(0x5007).u16(4).u8(1).u8(1).u16(0).u16(280).u8(2).u16(3).u16(280).u16(400).u16(560)
            // ISO: u32 con due elenchi (le Sony nuove)
            .u16(0xD21E).u16(6).u8(1).u8(1).u32(0).u32(0xFFFFFF).u8(2).u16(2).u32(100).u32(0xFFFFFF).u16(1).u32(100)
            // tempo: u32 senza scelte
            .u16(0xD20D).u16(6).u8(0).u8(1).u32(0).u32(0x00010032).u8(0)
            // batteria: int8, intervallo
            .u16(0xD218).u16(1).u8(0).u8(1).u8(0).u8(76).u8(1).u8(0).u8(100).u8(1)
            .bytes()
        val props = Ptp.sonyProps(payload)
        assertEquals(listOf(0x5007, 0xD21E, 0xD20D, 0xD218), props.map { it.code })
        assertEquals("f/2,8", Ptp.format(props[0]))
        assertEquals(listOf(280L, 400L, 560L), props[0].choices)
        assertEquals("Auto", Ptp.format(props[1]))
        assertEquals("1/50", Ptp.format(props[2]))
        assertEquals("76%", Ptp.format(props[3]))
        assertEquals("ISO 800", Ptp.iso(800))
        assertEquals("2″", Ptp.shutter(0x00020001))
        assertEquals("1,3″", Ptp.shutter(0x000D000A))
        assertEquals("Posa B", Ptp.shutter(0))
        // i nomi dei valori, dal rapporto della A7 IV
        assertEquals("Auto", Ptp.format(Ptp.Prop(0x5005, 4, true, true, 2)))
        assertEquals("AF-C", Ptp.format(Ptp.Prop(0x500A, 4, true, true, 0x8004)))
        assertEquals("A", Ptp.format(Ptp.Prop(0x500E, 4, true, true, 3)))
        assertEquals("25″", Ptp.shutter(0x00FA000A).replace(",0", ""))
        assertEquals("ISO 5000", Ptp.iso(0x1388))
        assertEquals("Ombra", Ptp.format(0x5005, 0x8011))
        // col protocollo 300 il modo ha altri dati nella parte alta
        assertEquals("A", Ptp.format(Ptp.Prop(0x500E, 6, true, true, 0x20003)))
        assertEquals("Video P", Ptp.format(0x500E, 0x78050))
        assertEquals("PP11 (S-Cinetone)", Ptp.format(0xD23F, 11))
        assertEquals("50p", Ptp.format(0xD286, 4))
        assertEquals("XAVC HS 4K", Ptp.format(0xD241, 0xB))
        assertEquals("XAVC S-I HD", Ptp.format(Ptp.Prop(0xD241, 2, true, true, 0xF)))
        assertEquals("25p", Ptp.format(Ptp.Prop(0xD0D0, 2, true, true, 6)))
        // gli ISO col segno in più (video, S-Log3)
        val iso = Ptp.Prop(0xD21E, 6, true, true, 0x1388, choices = listOf(0xFFFFFFL, 0x10000320L, 0x10001388L))
        assertEquals(2, Ptp.position(iso))
        assertEquals("ISO 800", Ptp.format(0xD21E, 0x10000320))
        assertEquals("Spento", Ptp.format(Ptp.Prop(0xD23F, 2, true, true, 0)))
        assertEquals("30″", Ptp.format(0xD20D, 0x12C000A))
        assertEquals("+5,0 EV", Ptp.format(0x5010, 0x1388))
        assertEquals("−", Ptp.format(0x5010, 0xEC78).take(1).replace("-", "−"))
        assertEquals("f/5,6", Ptp.format(0x5007, 560))
        // i valori da mandare, della misura del tipo
        assertEquals(listOf(0x11, 0x80), Ptp.value(4, 0x8011).map { it.toInt() and 0xFF })
        assertEquals(listOf(0x10), Ptp.value(2, 0x10).map { it.toInt() and 0xFF })
        assertEquals(4, Ptp.value(6, 1).size)
        // un pezzo rotto: si tengono quelle lette prima
        val broken = Ptp.sonyProps(payload.copyOf(40))
        assertEquals(0x5007, broken.first().code)
    }

    @Test
    fun liveImage() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xDB.toByte(), 0, 1, 2)
        // dice dove comincia, anche se nei dati davanti c'è qualcosa che sembra un JPEG
        val fake = Le().u32(16).u32(7).bytes() + jpeg.copyOf(8)
        assertEquals(16, Ptp.jpegStart(fake + jpeg))
        // il numero non torna: si cerca
        assertEquals(8, Ptp.jpegStart(Le().u32(0xFFFFFFFFL).u32(7).bytes() + jpeg))
        assertEquals(0, Ptp.jpegStart(jpeg))
        assertEquals(-1, Ptp.jpegStart(Le().u32(8).u32(0).u32(0).bytes()))
        assertEquals(-1, Ptp.jpegStart(Le().u32(8).u32(0).u16(0xD8FF).bytes()))
        assertEquals(-1, Ptp.jpegStart(ByteArray(0)))
        assertEquals("0xFFFFC002", Ptp.hex(Ptp.LIVE_VIEW))
    }

    @Test
    fun objectInfo() {
        val payload = Le().u32(0x10001).u16(0x3000).u16(0).u32(2048).u16(0).u32(0).u32(0).u32(0).u32(0).u32(0).u32(0)
            .u32(77).u16(0).u32(0).u32(0).str("C0012M01.XML").str("20261214T102345").bytes()
        val o = Ptp.objectInfo(payload)
        assertEquals("C0012M01.XML", o.name)
        assertEquals(77L, o.parent)
        assertEquals(2048L, o.size)
    }

    /** Una fotocamera finta che, come la A7 IV, risponde sempre OK: [touch] dice se il tocco lo prende davvero. */
    private class FakeLink(private val touch: Boolean, private var area: Long, private val found: Long = 6) : PtpLink() {
        val sent = ArrayList<String>()
        private var active = 0L
        private var half = false
        override val via = "per prova"
        override fun close() {}
        override fun call(code: Int, vararg params: Int, send: ByteArray?, timeout: Int): Answer {
            if (code == Ptp.SONY_ALL_PROPS) return Answer(Ptp.OK, IntArray(0), props())
            sent += Ptp.hex(params[0]) + " " + send!!.joinToString(" ") { "%02X".format(it) }
            when (params[0]) {
                0xD2E4 -> if (touch) active = 1
                0xD2E5 -> active = 0
                0xD22C -> area = Ptp.Reader(send).u16().toLong()
                0xD2C1 -> half = send[0].toInt() == 2
            }
            return Answer(Ptp.OK, IntArray(0), ByteArray(0))
        }
        private fun props(): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            fun put(type: Int, v: Long) = out.write(Ptp.value(type, v))
            put(8, 4)
            fun one(code: Int, type: Int, value: Long, choices: List<Long> = emptyList()) {
                put(4, code.toLong()); put(4, type.toLong()); put(2, if (choices.isEmpty()) 0 else 1); put(2, 1)
                put(type, value); put(type, value)
                put(2, if (choices.isEmpty()) 0 else 2)
                if (choices.isNotEmpty()) repeat(2) { put(4, choices.size.toLong()); choices.forEach { put(type, it) } }
            }
            one(0xD213, 2, if (half) found else 1)
            one(0xD22C, 4, area, listOf(1, 2, 3, 0x101, 0x102, 0x103))
            one(0xD284, 2, if (touch) 1 else 0)
            one(0xD285, 2, active)
            return out.toByteArray()
        }
    }

    @Test
    fun touchFocus() {
        assertEquals((320L shl 16) or 240L, Ptp.point(0.5f, 0.5f))
        assertEquals((639L shl 16) or 479L, Ptp.point(1f, 1f))
        assertEquals(0L, Ptp.point(-0.1f, 0f))
        // il tocco preso, in foto: il punto, la mezza pressione tenuta finché è a fuoco, e poi si può annullare
        val touch = FakeLink(touch = true, area = 1)
        val one = Sony(touch)
        one.readProps()
        assertEquals(Ptp.OK, one.focusAt(0.5f, 0.5f, photo = true))
        assertEquals(listOf("0xD2E4 F0 00 40 01", "0xD2C1 02 00"), touch.sent)
        assertEquals(Sony.Focus.FOUND, one.focusCheck())
        assertEquals("0xD2C1 01 00", touch.sent.last())
        assertEquals(true, one.focusHeld)
        one.focusFree()
        assertEquals("0xD2E5 01 00", touch.sent.last())
        assertEquals(false, one.focusHeld)
        // il tocco ignorato: l'area va su Spot, si sposta il riquadro, e alla fine torna l'area di prima
        val wide = FakeLink(touch = false, area = 1, found = 3)
        val two = Sony(wide)
        two.readProps()
        assertEquals(Ptp.OK, two.focusAt(1f, 1f, photo = true))
        assertEquals(listOf("0xD22C 02 01", "0xD2DC DF 01 7F 02", "0xD2C1 02 00"), wide.sent)
        assertEquals(Sony.Focus.FAILED, two.focusCheck())
        assertEquals(true, two.focusHeld)
        assertEquals(true, "Fuoco e zoom" in two.trial())
        two.focusFree()
        assertEquals("0xD22C 01 00", wide.sent.last())
        assertEquals(false, two.focusHeld)
        // in video, con un'area che si sposta già: solo il riquadro, niente mezza pressione
        val video = FakeLink(touch = false, area = 2)
        val three = Sony(video)
        three.readProps()
        assertEquals(Ptp.OK, three.focusAt(0f, 0f, photo = false))
        assertEquals(listOf("0xD2DC 00 00 00 00"), video.sent)
        assertEquals(null, three.focusCheck())
        assertEquals(false, three.focusHeld)
    }

    @Test
    fun histogram() {
        // metà nera, e il resto: rosso a 128, verde a 64, blu a zero
        val h = Histogram.of(8, 8, 1) { y, row -> row.fill(if (y < 4) 0xFF000000.toInt() else 0xFF804000.toInt()) }
        assertEquals(1f, h[0][32], 0f)
        assertEquals(1f, h[1][16], 0f)
        assertEquals(0f, h[0][40], 0f)
        // il nero è di più, ma si ferma in cima
        assertEquals(1f, h[2][0], 0f)
        // tutto nero: non divide per zero
        assertEquals(1f, Histogram.of(4, 4, 2) { _, row -> row.fill(0) }[0][0], 0f)
    }

    @Test
    fun recClock() {
        val c = RecClock()
        assertEquals(0L, c.millis(5000))
        // avviata dall'app: conta da quando la fotocamera ha accettato
        c.update(true, 0, 10_400, pressed = 10_000)
        assertEquals(450L, c.millis(10_450))
        // la lettura torna col conto del telefono: non si sposta
        c.update(true, 2, 12_400)
        assertEquals(2400L, c.millis(12_400))
        // lo stesso conto riletto dopo è vecchio: si va avanti
        c.update(true, 2, 13_900)
        assertEquals(3900L, c.millis(13_900))
        // la fotocamera è indietro o avanti: si entra nel suo secondo, il meno possibile
        c.update(true, 3, 14_200)
        assertEquals(3999L, c.millis(14_200))
        c.update(true, 6, 15_000)
        assertEquals(6000L, c.millis(15_000))
        c.update(false, 6, 16_000)
        assertEquals(false, c.running)
        assertEquals(0L, c.millis(16_000))
        // registrava già quando si è collegata
        c.update(true, 252, 20_000)
        assertEquals(252_000L, c.millis(20_000))
    }

    @Test
    fun demo() {
        var now = 1000L
        var look: DemoCamera.Look? = null
        val camera = DemoCamera({ look = it; byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 1, 2) }, { now }, { look = it; byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 1, 2) })
        val s = Sony(camera)
        s.start()
        assertEquals(true, s.remote)
        assertEquals("ILCE-7M4", s.info.model)
        assertEquals(300, s.protocol)
        fun value(code: Int) = s.readProps().let { s.prop(code)?.value }
        // ogni impostazione che si può scegliere ha un nome e sta nel suo elenco
        for (p in s.props) if (p.choices.isNotEmpty() && p.code != Ptp.MAGNIFIER) assertEquals(Ptp.hex(p.code), true, Ptp.position(p) >= 0)
        assertEquals(listOf(59, 117), s.zooms)
        // la ghiera: più ISO, più luce
        assertEquals(16, s.liveImage()?.start)
        assertEquals(0f, look!!.exposure, 0.01f)
        s.set(s.prop(0xD21E)!!, 3200)
        s.liveImage()
        assertEquals(2f, look!!.exposure, 0.01f)
        s.set(s.prop(0x5010)!!, -300)
        assertEquals(-300L, value(0x5010))
        // registra, e conta i secondi
        assertEquals(1L, value(0xD197))
        s.movie(true)
        now += 5000
        assertEquals(2L, value(0xD197))
        assertEquals(5L, s.prop(0xD261)?.value)
        s.movie(false)
        assertEquals(1L, value(0xD197))
        assertEquals(4195L, s.prop(0xD24A)?.value)
        // il tocco sul mare: prima cerca, poi è a fuoco
        assertEquals(Ptp.OK, s.focusAt(0.2f, 0.3f, photo = false))
        assertEquals(true, s.focusHeld)
        assertEquals(null, s.focusCheck())
        now += 700
        assertEquals(Sony.Focus.FOUND, s.focusCheck())
        s.liveImage()
        assertEquals(1f, look!!.focus, 0.001f)
        s.focusFree()
        now += 700
        s.liveImage()
        assertEquals(0f, look!!.focus, 0.001f)
        // gli interruttori: il Super 35 tiene il centro, e in 4K a 50p ritaglia comunque
        fun on(code: Int) = s.readProps().let { Ptp.on(s.prop(code)!!, s.prop(Ptp.CROPPING)?.value) }
        assertEquals(false, on(Ptp.SUPER35))
        s.set(s.prop(Ptp.SUPER35)!!, 2)
        assertEquals(true, on(Ptp.SUPER35))
        assertEquals(2L, value(Ptp.CROPPING))
        s.liveImage()
        assertEquals(true, look!!.cropped)
        s.set(s.prop(Ptp.SUPER35)!!, 1)
        assertEquals(false, on(Ptp.SUPER35))
        s.set(s.prop(0xD286)!!, 4)
        assertEquals(1L, value(Ptp.SUPER35))
        assertEquals(true, on(Ptp.SUPER35))
        s.set(s.prop(0xD286)!!, 6)
        assertEquals(false, on(Ptp.GAMMA))
        s.set(s.prop(Ptp.GAMMA)!!, 2)
        assertEquals(true, on(Ptp.GAMMA))
        // l'esposizione misurata e l'impostazione di registrazione
        assertEquals(2000L, value(Ptp.MEASURED))
        assertEquals("+2,0 (sovraesposta)", Ptp.format(s.prop(Ptp.MEASURED)!!))
        assertEquals("140M 4:2:2 10 bit", Ptp.format(s.prop(Ptp.RECORDING)!!))
        assertEquals("140M 4:2:2", Ptp.brief(s.prop(Ptp.RECORDING)!!))
        assertEquals(false, Ptp.on(s.prop(Ptp.GAMMA)!!.copy(value = 1), 2))
        assertEquals(0.5f, DemoScene.inside(0.5f, true), 0.001f)
        assertEquals(0.1667f, DemoScene.inside(0f, true), 0.001f)
        // la mappa della messa a fuoco: i puntini arrivano con lo schermo della fotocamera, che l'app accende e poi spegne
        assertEquals(false, on(Ptp.FOCUS_MAP))
        s.set(s.prop(Ptp.FOCUS_MAP)!!, 2)
        assertEquals(true, on(Ptp.FOCUS_MAP))
        assertEquals(0L, value(Ptp.SCREEN_MODE))
        assertEquals(16, s.screenImage()?.start)
        assertEquals(true, look!!.map)
        assertEquals(1L, value(Ptp.SCREEN_MODE))
        s.screenOff()
        assertEquals(0L, value(Ptp.SCREEN_MODE))
        repeat(8) { s.noScreen("prova") }
        assertEquals(true, s.screenLost)
        assertEquals(null, s.screenImage())
        s.screenOff()
        assertEquals(false, s.screenLost)
        assertEquals(1, DemoScene.depth(0.1f, 0.1f, 0f))
        assertEquals(0, DemoScene.depth(0.7f, 0.7f, 0f))
        assertEquals(0, DemoScene.depth(0.1f, 0.1f, 1f))
        assertEquals(-1, DemoScene.depth(0.7f, 0.7f, 1f))
        assertEquals("Senza limite", Ptp.format(s.prop(Ptp.MAGNIFIER_TIME)!!))
        assertEquals("5 s", Ptp.format(Ptp.MAGNIFIER_TIME, 5))
        assertEquals("5,9×", Ptp.format(Ptp.MAGNIFIER_START, 59))
        // il monitor 3:2 attorno al video 16:9 sporge sopra e sotto
        assertEquals(1f, Overlay.scale(16f / 9, 1.5f).first, 0.001f)
        assertEquals(1.185f, Overlay.scale(16f / 9, 1.5f).second, 0.001f)
        assertEquals(1f to 1f, Overlay.scale(1.5f, 1.5f))
        // in foto scatta, e non registra
        camera.photo = true
        s.readProps()
        assertEquals(false, s.prop(Ptp.FOCUS_MAP)!!.enabled)
        s.photo()
        assertEquals(3595L, value(0xD249))
        s.movie(true)
        assertEquals(1L, value(0xD197))
        s.zoom(59, 0.25f, 0.5f)
        assertEquals(59, s.readProps().let { s.zoomNow })
        s.liveImage()
        assertEquals(5.9f, look!!.zoom, 0.01f)
        assertEquals(0.25f, look!!.x, 0.01f)
    }

    @Test
    fun sound() {
        assertEquals(0f, Sound.place(-60f), 0.001f)
        assertEquals(0f, Sound.place(-45f), 0.001f)
        assertEquals(0.62f, Sound.place(-10f), 0.001f)
        assertEquals(0.69f, Sound.place(-8f), 0.001f)
        assertEquals(1f, Sound.place(0f), 0.001f)
        // due canali alternati: il primo a metà (−6 dB), il secondo muto; il pieno negativo è 0
        val half = Sound.peaks(shortArrayOf(100, 0, -16384, 0, 5, 0, 32000, 32000), 6, 2)
        assertEquals(-6.02f, half[0], 0.01f)
        assertEquals(Sound.FLOOR, half[1], 0f)
        assertEquals(0f, Sound.peaks(shortArrayOf(Short.MIN_VALUE), 1, 1)[0], 0.001f)
        // sale subito, scende piano
        assertEquals(-5f, Sound.fall(-40f, -5f, 0.04f), 0.001f)
        assertEquals(-7f, Sound.fall(-5f, -50f, 0.1f), 0.001f)
    }

    @Test
    fun magnify() {
        // il telefono, poi la fotocamera, poi da capo
        val cams = listOf(59, 117)
        val steps = generateSequence(Magnify.OFF) { Magnify.next(it, cams) }.take(6).toList()
        assertEquals(listOf("No", "2×", "4×", "Sony 5,9×", "Sony 11,7×", "No"), steps.map { Magnify.label(it) })
        assertEquals(Magnify.OFF, Magnify.next(Magnify.Step(4f), emptyList()))
        assertEquals(Magnify.Step(4f), Magnify.next(Magnify.Step(3.1f), cams))
        assertEquals(Magnify.Step(1f, 59), Magnify.next(Magnify.Step(8f), cams))
        // ingrandita non lascia vuoti ai bordi; più piccola dello spazio sta in mezzo
        assertEquals(-1500f, Magnify.start(1000f, 4000f, 0.5f), 0.01f)
        assertEquals(0f, Magnify.start(1000f, 4000f, 0f), 0.01f)
        assertEquals(-3000f, Magnify.start(1000f, 4000f, 1f), 0.01f)
        assertEquals(100f, Magnify.start(1000f, 800f, 0.9f), 0.01f)
        assertEquals((59L shl 32) or (320L shl 16) or 240L, Ptp.magnifier(59, 0.5f, 0.5f))
    }

    @Test
    fun wheel() {
        val places = Wheel.places(listOf(60f, 60f, 100f))
        assertEquals(listOf(0f, 60f, 140f), places.toList())
        assertEquals(0, Wheel.nearest(places, -50f))
        assertEquals(1, Wheel.nearest(places, 95f))
        assertEquals(2, Wheel.nearest(places, 900f))
        assertEquals(0, Wheel.nearest(Wheel.places(emptyList()), 10f))
    }

    @Test
    fun zebraAndLines() {
        assertEquals(255, Zebra.luma(0xFFFFFFFF.toInt()))
        assertEquals(0, Zebra.luma(0xFF000000.toInt()))
        assertEquals(230, Zebra.limit(90))
        assertEquals(252, Zebra.limit(100))
        assertEquals(true, Zebra.DEFAULT in Zebra.LEVELS)
        // quattro per due, metà destra bianca
        val half = Zebra.mask(4, 2, 90, 2) { _, row -> for (x in row.indices) row[x] = if (x < 2) 0xFF808080.toInt() else -1 }
        assertEquals(listOf(0, 0xFF000000.toInt()), half?.toList())
        assertEquals(null, Zebra.mask(4, 2, 90, 2) { _, row -> row.fill(0xFF808080.toInt()) })
        assertEquals(Lines.HORIZON, Lines.NONE.next())
        assertEquals(Lines.NONE, Lines.THIRDS.next())
    }

    /** Il comando dei controlli automatici: le righe che leggono le attività nel cloud. */
    @Test
    fun checks() {
        val now = java.time.LocalDateTime.of(2026, 12, 27, 14, 5)
        val day = LocalDate.of(2026, 12, 27)
        assertTrue(Checks(30).body(day).startsWith("Ritmo: 30\nScritto: 2026-12-27\n"))
        val stop = Checks(60, Checks.morning(now))
        assertTrue(stop.body(day).startsWith("Ritmo: 60\nPausa fino a: 2026-12-28 08:00\nScritto: 2026-12-27\n"))
        assertEquals(stop, Checks.parse(stop.body(day)))
        assertEquals(Checks(30), Checks.parse(Checks(30).body(day)))
        assertTrue(stop.paused(now))
        assertFalse(stop.paused(now.plusDays(1)))
        assertEquals(java.time.LocalDateTime.of(2026, 12, 27, 8, 0), Checks.morning(now.withHour(1)))
        assertNull(Checks.parse("Ritmo: 5"))
        assertTrue(Checks.holds(null, LocalDate.of(2027, 1, 11)))
        assertFalse(Checks.holds(Checks(30).body(day), LocalDate.of(2027, 1, 12)))
        assertTrue(Checks.holds(Checks(30).body(LocalDate.of(2027, 1, 12)), LocalDate.of(2027, 1, 20)))
    }

    /** Le luci: i conti delle lampade, le immagini che servono (ci sono tutte) e gli schemi. */
    @Test
    fun lights() {
        // la legge dell'inverso del quadrato: al doppio della distanza un quarto della luce, due stop
        val near = Placed(Lamp.P60X, dist = 1.0, up = 0.0)
        assertEquals(5070.0, near.lux, 0.1)
        assertEquals(2.0, LightMath.stops(near.lux, near.copy(dist = 2.0).lux), 0.001)
        assertTrue(near.copy(box = true).lux < near.lux && near.copy(box = true).spread > near.spread)
        assertEquals(0.0, near.copy(wall = true).lux, 0.0)
        // trascinando: a destra, dietro ma mai oltre lo sfondo, mai addosso al soggetto
        assertEquals(90.0, near.at(1.5, 0.0).az, 0.01)
        assertTrue(near.at(0.4, 9.0).y < Stage.WALL)
        assertEquals(Placed.MIN, near.at(0.01, 0.0).dist, 0.001)
        // le immagini di ogni punto del set: la somma fa 1 e ci sono nell'app
        val names = HashSet<String>()
        for (lamp in Lamp.entries) for (az in -180..180 step 15) for (up in listOf(-1.0, -0.2, 0.5, 1.5)) {
            val mix = Stage.mix(Placed(lamp, az = az.toDouble(), dist = 0.6, up = up, box = lamp.boxed != null))
            assertEquals(1.0, mix.values.sum(), 0.01)
            names += mix.keys
        }
        for (s in Stage.Subject.entries) for (n in names + "m")
            assertTrue("$n ${s.folder}", java.io.File("src/main/assets/luci/${s.folder}/$n.webp").exists())
        // proprio nel punto di un'immagine basta quella
        assertEquals(mapOf("e10_a40" to 1.0), Stage.mix(near.copy(lamp = Lamp.LS60D, az = 40.0, up = Math.tan(Math.toRadians(10.0)))).filter { it.value > 0.001 }.mapValues { Math.round(it.value * 100) / 100.0 })
        // le lampade davanti e di lato sullo sfondo non arrivano, con o senza griglia; il soggetto resta intero
        for (lamp in Lamp.entries) for (az in listOf(0.0, 45.0, -90.0, 115.0)) for (grid in listOf(false, true)) {
            val l = Placed(lamp, az = az, box = grid && lamp.boxed != null, grid = grid)
            assertEquals(0f, Stage.kept(l, 1f), 0f)
            assertEquals(1f, Stage.kept(l, 0f), 0f)
            assertEquals(0.5f, Stage.kept(l, 0.5f), 0f)
        }
        // in controluce si spegne solo dov'è tutto sfondo: il bordo sui capelli resta
        Placed(Lamp.PT1C, az = -140.0).let {
            assertEquals(0f, Stage.kept(it, 1f), 0f)
            assertEquals(1f, Stage.kept(it, 0.5f), 0f)
        }
        // i colori: col bianco della camera uguale alla lampada è neutro; più calda, più rosso che blu
        for (c in LightMath.white(5600, 5600)) assertEquals(1.0, c, 0.001)
        LightMath.white(3200, 5600).let { assertTrue(it[0] > 1.2 && it[2] < 0.7) }
        LightMath.color(Placed(Lamp.PT1C, hue = 240), 5600).let { assertTrue(it[2] > 1 && it[0] < 0.1) }
        // lo spettro: di lato la tinta, in alto il colore pieno e in basso il bianco; il colore scelto si salva
        assertEquals(0 to 100, Spectrum.at(-0.5f, -1f))
        assertEquals(359 to 0, Spectrum.at(2f, 1f))
        for (h in listOf(0, 120, 215, 359)) for (s in listOf(0, 50, 100)) Spectrum.place(h, s).let { (x, y) -> assertEquals(h to s, Spectrum.at(x, y)) }
        for (c in LightMath.color(Placed(Lamp.PT1C, hue = 240, sat = 0), 5600)) assertEquals(1.0, c, 0.001)
        LightMath.color(Placed(Lamp.PT1C, hue = 240, sat = 50), 5600).let { assertTrue(it[2] > it[0] && it[0] > 0.1) }
        val soft = Placed(Lamp.ALMC, hue = 30, sat = 40)
        assertEquals(40, Placed.parse(soft.text())?.sat)
        // quello salvato prima dello spettro resta un colore pieno
        assertEquals(100, Placed.parse(soft.text().substringBeforeLast(",").substringBeforeLast(",").substringBeforeLast(","))?.sat)
        assertEquals("bianco", Spectrum.name(215, 0))
        assertEquals("blu · 100%", Spectrum.name(215, 100))
        assertEquals("1/50 · f/2.8 · ISO 100", LightMath.setting(1000.0))
        assertEquals("1/50 · f/5.6 · ISO 100", LightMath.setting(3920.0))
        // si salva e si rilegge
        for (s in LightSet.SCHEMES) {
            assertEquals(s.name, Lamp.entries.toList(), s.lights.map { it.lamp })
            val set = LightSet(s.lights, Stage.Subject.THING, s.white, 123.0)
            assertEquals(set, LightSet.parse(set.text()))
            assertTrue(s.name, set.advice().isNotEmpty())
            // negli schemi nessuna lampada entra nell'inquadratura della persona, e nessuna sta oltre lo sfondo
            for (l in s.lights) {
                assertFalse("${s.name} ${l.lamp}", Stage.inFrame(l, Stage.Subject.PERSON))
                assertTrue(s.name, l.y < Stage.WALL)
            }
        }
        // la lampada dello sfondo: una sola, accesa, fuori dall'inquadratura; quella di prima si spegne
        assertNull(LightSet.START.background)
        for (lamp in Lamp.entries) {
            val set = LightSet.START.withBackground(lamp)
            val put = set.lights.first { it.lamp == lamp }
            assertEquals(lamp, set.background)
            assertEquals(1, set.lights.count { it.on && it.wall })
            for (s in Stage.Subject.entries) assertFalse("$lamp", Stage.inFrame(put, s))
            assertTrue("$lamp", put.y < Stage.WALL && put.power in 1..100)
        }
        val other = LightSet.START.withBackground(Lamp.LS60D).withBackground(Lamp.PT1C)
        assertEquals(Lamp.PT1C, other.background)
        assertFalse(other.lights.first { it.lamp == Lamp.LS60D }.on)
        assertNull(other.withBackground(null).background)
        // lo sfondo prende la potenza che la lampada aveva, e l'esposizione non la compensa
        for (l in LightSet.START.lights) assertEquals(l.power, LightSet.START.withBackground(l.lamp).lights.first { it.lamp == l.lamp }.power)
        assertEquals(LightMath.FLOOR, LightMath.exposure(0.0, 0.0), 0.001)
        assertEquals("1/50 · f/2.8 · ISO 320", LightMath.setting(LightMath.FLOOR))
        assertEquals(900.0, LightMath.exposure(900.0, 300.0), 0.001)
        // la camera compensa solo in parte: con più luce l'immagine resta un po' più chiara (lux / seen cresce), senza esagerare
        val bright = listOf(LightMath.FLOOR, 500.0, 800.0, 1200.0, 1600.0).map { it / LightMath.seen(it) }
        assertEquals(bright.sorted(), bright)
        assertTrue(bright.last() > bright.first() * 1.4)
        assertEquals(1.0, LightMath.MIDDLE / LightMath.seen(LightMath.MIDDLE), 1e-9)
        assertEquals(1.2, 50000.0 / LightMath.seen(50000.0), 1e-9)
        // principali solo la 60d e la P60x; chi va sullo sfondo si dice che non serve più per il soggetto
        assertEquals(listOf(Lamp.LS60D, Lamp.P60X), Lamp.entries.filter { it.key })
        assertTrue(LightSet.START.withBackground(Lamp.LS60D).advice().any { "non la puoi usare per il soggetto" in it && "P60x" in it })
        // la lente della 60d: agli estremi i lux dichiarati, in mezzo una via di mezzo; le altre non la hanno
        assertEquals(54300.0, Lamp.LS60D.luxFor(15, false), 0.1)
        assertEquals(9014.0, Lamp.LS60D.luxFor(45, false), 0.1)
        assertTrue(Lamp.LS60D.luxFor(30, false) in 15000.0..25000.0)
        assertEquals(listOf(Lamp.LS60D), Lamp.entries.filter { it.lens })
        // sullo sfondo: al centro dietro il soggetto è più forte, verso i bordi si smorza; stretta, di più e più in fretta
        val wide = LightSet.START.withBackground(Lamp.LS60D).lights.first { it.lamp == Lamp.LS60D }
        val tight = wide.copy(beam = 15)
        for (l in listOf(wide, tight)) {
            val at = listOf(0.0, 0.3, 0.6, 0.9).map { Stage.wallLux(l, -it, 0.0) }
            assertEquals(at.sortedDescending(), at)
            assertTrue(Stage.wallLux(l, 0.0, 0.0) > Stage.wallLux(l, 0.0, 0.4))
        }
        assertTrue(Stage.wallLux(tight, 0.0, 0.0) > 5 * Stage.wallLux(wide, 0.0, 0.0))
        assertTrue(Stage.wallLux(tight, -0.6, 0.0) / Stage.wallLux(tight, 0.0, 0.0) < Stage.wallLux(wide, -0.6, 0.0) / Stage.wallLux(wide, 0.0, 0.0) / 3)
        // il centro dell'immagine è lo sfondo dietro il soggetto
        for (s in Stage.Subject.entries) Stage.onWall(s, Stage.W / 2, Stage.H / 2).let { (x, z) ->
            assertEquals(0.0, x, 0.01)
            assertTrue(z <= 0.01 && z > -0.3)
        }
        // la griglia della P60x: solo sul softbox, meno luce, sullo sfondo uno spot più stretto del softbox
        assertEquals(listOf(Lamp.P60X), Lamp.entries.filter { it.gridLux != null })
        val boxed = LightSet.START.withBackground(Lamp.P60X).lights.first { it.lamp == Lamp.P60X }.copy(box = true)
        val gridded = boxed.copy(grid = true)
        assertTrue(gridded.strength < boxed.strength)
        assertTrue(Stage.wallLux(gridded, -0.6, 0.0) / Stage.wallLux(gridded, 0.0, 0.0) < Stage.wallLux(boxed, -0.6, 0.0) / Stage.wallLux(boxed, 0.0, 0.0) * 0.7)
        assertFalse(gridded.copy(box = false).gridded)
        assertEquals(gridded, Placed.parse(gridded.text()))
        val held = LightSet(LightSet.START.lights.map { if (it.lamp == Lamp.P60X) gridded.copy(wall = false) else it }).withBackground(Lamp.P60X)
        assertTrue(held.lights.first { it.lamp == Lamp.P60X }.gridded)
        // lo spot sullo sfondo: al centro resta uguale, attorno scurisce molto prima; si salva, e zero non cambia niente
        for (l in listOf(wide, tight, boxed, gridded)) {
            val spot = l.copy(focus = 100)
            assertEquals(Stage.wallLux(l, 0.0, 0.0), Stage.wallLux(spot, 0.0, 0.0), Stage.wallLux(l, 0.0, 0.0) * 0.01)
            assertTrue(Stage.wallLux(spot, -0.6, 0.0) < Stage.wallLux(l.copy(focus = 50), -0.6, 0.0))
            assertTrue(Stage.wallLux(l.copy(focus = 50), -0.6, 0.0) < Stage.wallLux(l, -0.6, 0.0))
            assertEquals(spot, Placed.parse(spot.text()))
        }
        assertTrue(Stage.wallLux(boxed.copy(focus = 100), -0.6, 0.0) < Stage.wallLux(boxed, -0.6, 0.0) / 10)
        assertEquals(0, Placed.parse("LS60D,true,0.0,1.20,0.00,50,5600,-1,false,45,true,100,false")!!.focus)
        // le ombre profonde vanno al nero, il resto non cambia
        assertEquals(0.0, LightMath.toe(0.0), 1e-9)
        assertTrue(LightMath.toe(0.014) < 0.014 / 2)
        assertEquals(LightMath.TOE, LightMath.toe(LightMath.TOE - 1e-9), 1e-6)
        assertEquals(0.3, LightMath.toe(0.3), 1e-9)
        // si rilegge anche un set salvato prima della lente
        assertEquals(15, Placed.parse("LS60D,true,0.0,1.20,0.00,50,5600,-1,false,true,false")!!.beam)
        assertEquals(45, Placed.parse("LS60D,true,0.0,1.20,0.00,50,5600,-1,false,false,false")!!.beam)
        assertNull(LightSet.parse("boh"))
        assertNull(LightSet.parse(null))
    }

    @Test
    fun anamorphic() {
        assertEquals(listOf("Normale", "1,33×", "1,6×"), Anamorphic.LENSES.map { Anamorphic.label(it) })
        assertEquals(2.364f, Anamorphic.aspect(1920, 1080, 1.33f), 0.001f)
        assertEquals(2.844f, Anamorphic.aspect(1920, 1080, 1.6f), 0.001f)
        assertEquals(listOf("16:9", "2,37:1", "2,84:1"), Anamorphic.LENSES.map { Anamorphic.ratio(it) })
        // nei movimenti: con la focale divisa per quanto stringe, di lato entra di più e in altezza lo stesso
        val pose = Pose(P3(0.0, 0.0, 1.5), 0.0, 0.0)
        val plain = Sight.project(pose, P3(1.0, 10.0, 2.0), 50.0, 1600.0, 900.0)!!
        for (squeeze in Anamorphic.LENSES) {
            val w = 900.0 * Anamorphic.aspect(16, 9, squeeze)
            val p = Sight.project(pose, P3(1.0, 10.0, 2.0), 50.0 / squeeze, w, 900.0)!!
            assertEquals(plain[1], p[1], 0.01)
            assertEquals(plain[0] - 800, p[0] - w / 2, 0.01)
        }
        // più largo dello spazio: bande sopra e sotto; più stretto: ai lati
        val wide = Anamorphic.fit(2000f, 1000f, 2.5f)
        assertEquals(2000f, wide.first, 0.01f); assertEquals(800f, wide.second, 0.01f)
        val narrow = Anamorphic.fit(2000f, 1000f, 1.5f)
        assertEquals(1500f, narrow.first, 0.01f); assertEquals(1000f, narrow.second, 0.01f)
    }

    @Test
    fun briefValues() {
        fun b(code: Int, value: Long) = Ptp.brief(Ptp.Prop(code, 6, true, true, value))
        assertEquals("PP8 S-Log3", b(0xD23F, 8))
        assertEquals("PP1 Movie", b(0xD23F, 1))
        assertEquals("Spento", b(0xD23F, 0))
        assertEquals("Auto", b(0xD21E, 0xFFFFFF))
        assertEquals("1250", b(0xD21E, 1250))
        assertEquals("+0,3", b(0x5010, 300))
        assertEquals("00:04:12", timecode(252_345))
        assertEquals("01:00:05", timecode(3_605_007))
        assertEquals("00:00:00", timecode(0))
        assertEquals("69 min", b(0xD24A, 4153))
        assertEquals("XAVC S 4K", b(0xD241, 8))
    }

    @Test
    fun countdownAndLightBar() {
        val d = LocalDate.of(2026, 12, 20)
        assertEquals("Fra 5 giorni", Dates.countdown(d, d.plusDays(3), LocalDate.of(2026, 12, 15)))
        assertEquals("Domani", Dates.countdown(d, null, LocalDate.of(2026, 12, 19)))
        assertEquals("Adesso", Dates.countdown(d, d.plusDays(3), LocalDate.of(2026, 12, 23)))
        assertEquals("", Dates.countdown(d, d.plusDays(3), LocalDate.of(2026, 12, 24)))
        assertEquals("", Dates.countdown(null, null, d))
        val paris = LightBar.moments(Sun.day(d, 48.8566, 2.3522, ZoneId.of("Europe/Paris")))!!
        assertEquals(6, paris.size)
        assertTrue(paris.zipWithNext().all { (a, b) -> a < b })
        // a Tromsø d'inverno il sole non sorge: niente barra
        assertNull(LightBar.moments(Sun.day(d, 69.65, 18.96, ZoneId.of("Europe/Oslo"))))
    }

    @Test
    fun news() {
        // dalla più recente, senza doppioni
        assertTrue(News.ENTRIES.map { it.id }.zipWithNext().all { (a, b) -> News.newer(a, b) })
        assertTrue(News.newer("2026-12-14-10", "2026-12-14-9") && !News.newer("2026-12-14-9", "2026-12-14-10"))
        assertTrue(News.newer(News.latest, ""))
        assertTrue(News.ENTRIES.all { it.title.isNotBlank() && it.items.isNotEmpty() })
    }

    @Test
    fun releases() {
        val json = """[{"tag_name":"ciak-3","assets":[{"name":"ciak.apk","browser_download_url":"u3"}]},
            {"tag_name":"ciak-12","assets":[{"name":"ciak.apk","browser_download_url":"u12"}]},
            {"tag_name":"viaggi-40","assets":[{"name":"viaggi.apk","browser_download_url":"v"}]}]"""
        assertEquals(Release.Offer("1.12", "u12"), Release.parse(json))
        assertTrue(Release.newer("1.12", "1.9"))
    }

    @Test fun exposure() {
        assertEquals(listOf("0,0", "−0,7", "+1,3", "0,0", "−3,0"), listOf(0L, -700, 1300, -40, -3000).map { Exposure.number(it) })
        assertEquals(listOf("giusta", "sottoesposta", "sovraesposta", "giusta"), listOf(0L, -300, 300, 100).map { Exposure.word(it) })
        assertEquals(listOf(0f, 0.5f, 1f, 1f), listOf(-3000L, 0, 3000, 5000).map { Exposure.place(it) })
        // i nomi di Sony per l'impostazione di registrazione
        assertEquals(listOf("600M 4:2:2 10 bit", "200M 4:2:2 10 bit", "100M 4:2:0 8 bit", "60M 4:2:0 8 bit", "260M 4:2:2 10 bit"),
            listOf(0x26L, 0x2E, 0x38, 0x3C, 0x45).map { Ptp.format(Ptp.RECORDING, it) })
        assertEquals("60M", Ptp.format(Ptp.RECORDING, 0x25))
    }

    @Test fun peaking() {
        // un bordo verticale, dal nero al chiaro, sfocato di [blur] punti
        fun picture(contrast: Int, blur: Double) = IntArray(64 * 16) { i ->
            val v = 40 + (contrast / (1 + Math.exp(-((i % 64) - 32) / blur * 1.7))).toInt()
            0xFF000000.toInt() or (v * 0x10101)
        }
        fun count(contrast: Int, blur: Double, level: Peaking.Level, flat: Boolean = false) =
            Peaking.mask(picture(contrast, blur), 64, 16, level, Peaking.Tint.RED.color, flat)?.count { it != 0 } ?: 0
        for (level in Peaking.Level.entries) {
            assertTrue(count(180, 0.6, level) > 0)
            assertEquals(0, count(180, 4.0, level)) // forte ma sfocato
            assertEquals(0, count(0, 1.0, level))
        }
        // debole ma nitido: si vede dal livello medio; in Log, dove il contrasto è meno, anche prima
        assertEquals(0, count(45, 0.6, Peaking.Level.LOW))
        assertTrue(count(45, 0.6, Peaking.Level.LOW, flat = true) > 0)
        assertTrue(count(45, 0.6, Peaking.Level.HIGH) > 0)
        // col livello alto passa anche un bordo un po' morbido
        assertTrue(count(180, 1.7, Peaking.Level.HIGH) > count(180, 1.7, Peaking.Level.LOW))
        assertEquals(listOf(Peaking.Mode.AUTO, Peaking.Mode.ON, Peaking.Mode.OFF), Peaking.Mode.entries.map { it.next() })
        assertEquals(listOf(false, true, true), Peaking.Mode.entries.map { it.shown(manual = true) })
        assertEquals(listOf(false, false, true), Peaking.Mode.entries.map { it.shown(manual = false) })
        assertEquals(listOf(true, true, false, false, false), listOf(1L, 0x8006L, 0x8004L, 2L, null).map { Peaking.manual(it) })
    }

    @Test fun gamma() {
        // i punti che dà Sony: il grigio al 18% e il bianco al 90%, in parti del segnale
        assertEquals(0.18, Gamma.light(Gamma.Curve.SLOG3, (420 - 64) / 876.0), 0.0001)
        assertEquals(0.9, Gamma.light(Gamma.Curve.SLOG3, (598 - 64) / 876.0), 0.01)
        assertEquals(0.18, Gamma.light(Gamma.Curve.SLOG2, 0.323), 0.002)
        assertEquals(0.9, Gamma.light(Gamma.Curve.SLOG2, 0.591), 0.01)
        assertEquals(0.9, Gamma.light(Gamma.Curve.HLG, 0.75), 0.01)
        for (curve in Gamma.Curve.entries) for (x in listOf(0.0, 0.005, 0.02, 0.18, 0.9, 2.5))
            assertEquals(x, Gamma.light(curve, Gamma.level(curve, x)), 0.0005)
        // sullo schermo: sale sempre, senza salti, e il bianco non è ancora bruciato
        assertEquals(0.409, Gamma.shown(0.18), 0.002)
        assertEquals(0.80, Gamma.shown(0.9), 0.02)
        assertEquals(1.0, Gamma.shown(9.0), 0.0)
        var before = 0.0
        for (i in 1..8000) Gamma.shown(i / 1000.0).let { assertTrue(it >= before && it - before < 0.01); before = it }
        // il grigio resta grigio, il rosso Sony diventa più acceso
        for (g in Gamma.Gamut.entries) Gamma.matrix(g, Gamma.Gamut.BT709).let { m -> for (r in 0..2) assertEquals(1f, m[r * 3] + m[r * 3 + 1] + m[r * 3 + 2], 0.001f) }
        assertEquals(1.6605f, Gamma.matrix(Gamma.Gamut.BT2020, Gamma.Gamut.BT709)[0], 0.002f)
        assertEquals(Gamma.Look(Gamma.Curve.SLOG3, Gamma.Gamut.SGAMUT3), Gamma.look(8, 1))
        assertEquals(Gamma.Look(Gamma.Curve.SLOG3, Gamma.Gamut.SGAMUT3_CINE), Gamma.look(9, 0x303))
        assertEquals(null, Gamma.look(11, 1))
        val look = Gamma.look(8, null)!!
        val grey = Math.round((420 - 64) / 876.0 * 255).toInt()
        val pixels = intArrayOf(0xFF000000.toInt() or (grey * 0x10101), 0xFF000000.toInt() or (180 shl 16) or (100 shl 8) or 60)
        Gamma.develop(pixels, look)
        assertEquals(104f, (pixels[0] and 255).toFloat(), 2f)
        assertEquals(pixels[0] and 255, pixels[0] shr 16 and 255)
        // andata e ritorno, con colori non troppo accesi
        val scene = intArrayOf(0xFF6E7FA8.toInt(), 0xFFC8A078.toInt(), 0xFF303840.toInt())
        val log = scene.copyOf().also { Gamma.develop(it, look, back = true) }
        Gamma.develop(log, look)
        for (i in scene.indices) for (shift in listOf(0, 8, 16))
            assertEquals((scene[i] shr shift and 255).toFloat(), (log[i] shr shift and 255).toFloat(), 4f)
    }

    @Test fun changesByMoment() {
        val t = 1_000_000L
        val list = listOf(
            Sony.Change(t, 0, 0, 0, "XAVC S HD"),
            Sony.Change(t + 2000, 0xD286, 6, 4),
            Sony.Change(t + 2000, 0xD1B5, -2700, -3000),
            Sony.Change(t + 2000, 0xD0D0, 6, 4),
            Sony.Change(t + 4000, 0xD24A, 4153, 2888))
        val lines = Sony.moments(list)
        assertEquals(2, lines.size)
        assertTrue(lines[0].startsWith("── ") && lines[0].contains("XAVC S HD"))
        assertTrue(lines[1].endsWith(" D286 6→4 · D0D0 6→4"))
        assertTrue(Sony.moments(list, names = true)[1].endsWith(" Fotogrammi 25p→50p · Fotogrammi 25p→50p"))
    }

    @Test fun latestRedirect() {
        val offer = Release.fromLatest("https://github.com/x/ciak/releases/tag/ciak-10", "x/ciak")
        assertEquals("1.10", offer?.version)
        assertEquals("https://github.com/x/ciak/releases/download/ciak-10/ciak.apk", offer?.apk)
        assertNull(Release.fromLatest("https://github.com/x/ciak/releases", "x/ciak"))
    }

    @Test fun ptpIpPackets() {
        val guid = ByteArray(16) { it.toByte() }
        val init = PtpIp.initCommand(guid, "Ciak")
        val r = Ptp.Reader(init)
        assertEquals(init.size.toLong(), r.u32())
        assertEquals(1L, r.u32())
        r.pos += 16
        assertEquals("Ciak", String(CharArray(4) { r.u16().toChar() }))
        assertEquals(0, r.u16())
        assertEquals(0x00010000L, r.u32())
        assertEquals(0, r.left)

        val op = Ptp.Reader(PtpIp.operation(0x9205, 7, intArrayOf(0xD286), dataOut = true))
        assertEquals(22L, op.u32())
        assertEquals(6L, op.u32())
        assertEquals(2L, op.u32())
        assertEquals(0x9205, op.u16())
        assertEquals(7L, op.u32())
        assertEquals(0xD286L, op.u32())

        val start = Ptp.Reader(PtpIp.startData(7, 1))
        assertEquals(20L, start.u32()); assertEquals(9L, start.u32()); assertEquals(7L, start.u32()); assertEquals(1L, start.u64())
        val end = PtpIp.endData(7, byteArrayOf(4))
        assertEquals(13, end.size)
        assertEquals(4.toByte(), end[12])
        assertTrue(PtpIp.refusal(byteArrayOf(2, 0, 0, 0)).contains("già collegata"))
    }

    @Test fun vortexUpright() {
        // nel vortex si guarda in su di 45°: il fianco della persona va steso alla stessa altezza del mezzo, se no è storta
        val pose = Moves.byId("vortex")!!.pose(0.0)
        fun at(x: Double, z: Double) = Sight.project(pose, P3(x, 0.0, z), 16.0, 1000.0, 562.5)!!.let { it[0].toFloat() to it[1].toFloat() }
        val (bottom, top, middle) = Triple(at(0.0, 0.4), at(0.0, 1.6), at(0.0, 1.0))
        val side = People.level(bottom, top, at(0.6, 1.0), middle)
        assertEquals((bottom.second + top.second) / 2, side.second, 0.01f)
        assertEquals(bottom.first, top.first, 0.01f)
        assertTrue(abs(at(0.6, 1.0).second - side.second) > 20)
    }

    @Test fun hyperlapse() {
        // foto ferme una dopo l'altra, sempre più vicine, col monumento sempre esattamente al centro
        val move = Moves.byId("hyperlapse")!!
        assertEquals(72, move.photos)
        assertEquals(move.pose(0.5), move.pose(0.5 + 0.4 / 72))
        assertTrue(move.pose(0.5).at.y < move.pose(0.5 + 1.0 / 72).at.y)
        for (i in 0..72) {
            val s = i / 72.0
            val at = move.subject(s).at + P3(0.0, 0.0, 7.0)
            val seen = Sight.project(move.pose(s), at, move.mmAt(s), 1600.0, 900.0)!!
            assertEquals(800.0, seen[0], 0.01)
            assertEquals(450.0, seen[1], 0.01)
        }
        assertEquals(72, Moves.photo(1.0))
        assertEquals(36, Moves.photo(0.5))
        // scatto di 1 secondo, 2-3 secondi fra le foto: chi cammina nel mentre fa più di un metro e viene mosso
        assertTrue(Moves.PHOTO_GAP in 2.0..3.0)
        val instants = Moves.instants(move, 10.0)
        assertEquals(Moves.PHOTO_SAMPLES, instants.size)
        assertEquals(10.0, instants.first(), 1e-9)
        assertEquals(11.0, instants.last(), 1e-9)
        assertEquals(listOf(10.0), Moves.instants(Moves.byId("orbit")!!, 10.0))
        val before = Moves.passers(move, 10.0)
        val after = Moves.passers(move, 11.0)
        assertEquals(before.size, after.size)
        assertTrue(before.indices.count { (after[it].first.at - before[it].first.at).length() > 0.9 } > before.size / 2)
        // anche il volo Hyperlapse del drone è fatto di foto col tempo lungo
        val flight = Flights.byId("hyper")!!.flown.move
        assertEquals(72, flight.photos)
        assertEquals(1.0, flight.exposure, 1e-9)
        // coi waypoint: stesse foto, il monumento resta al centro e la guida del movimento è sempre quella normale
        val points = Flights.byId("hyper-waypoint")!!
        assertEquals(72, points.flown.move.photos)
        assertEquals(1.0, points.flown.move.exposure, 1e-9)
        assertEquals("hyper", Flights.of("hyperlapse")!!.id)
        for (i in 0..20) with(points.flown) {
            val seen = Sight.project(pose(i / 20.0), subject(i / 20.0).at + P3(0.0, 0.0, 7.0), mm(i / 20.0), 1600.0, 900.0)!!
            assertEquals(800.0, seen[0], 5.0)
            assertEquals(450.0, seen[1], 5.0)
        }
    }

    @Test fun films() {
        val ids = Moves.ALL.map { it.id }.toSet()
        assertTrue(Films.byMove.keys.all { it in ids })
        assertTrue(Films.byMove.size >= 30)
        for (film in Films.byMove.values.flatten()) {
            assertTrue(film.title, film.scene.isNotBlank() && film.look.isNotBlank() && film.search.isNotBlank())
            assertTrue(film.year == null || film.year in 1930..2030)
        }
        val godfather = Films.of("push-in").first()
        assertEquals("https://www.youtube.com/results?search_query=The+Godfather+restaurant+scene+Michael+Sollozzo", godfather.video())
        assertTrue(godfather.frames().startsWith("https://www.google.com/search?tbm=isch&q=The+Godfather"))
        assertTrue(Films.of("nessuno").isEmpty())
    }

    @Test fun people() {
        val index = "SET m 320 640 278.2609 1.8376\n" +
            (0 until 4).joinToString("\n") { "stand 0 ${it * 90} 85 88 149 516 160.0 601.6" } + "\n" +
            "stand 35 0 85 120 149 480 160.0 470.0\n" +
            (0 until 4).joinToString("\n") { "walk03 0 ${it * 90} 80 80 150 520 160.0 601.6" }
        val g = People.parse(index, "SET l 640 1280 556.5 1.8376\nstand 0 40 85 88 149 516 160.0 601.6")!!
        assertEquals("persona/m/walk03_e0_a90.webp", g.sprites["walk03"]!![1].file)
        // una sola immagine, la più vicina, di qualunque gruppo e con la sua misura; -45° è 315°, vicino a 270° e 0°
        assertEquals(0, People.nearest(g, "stand", 5.0, 10.0)!!.az)
        assertEquals(278.2609, People.nearest(g, "stand", 5.0, 10.0)!!.pxPerM, 1e-6)
        assertEquals(556.5, People.nearest(g, "stand", 5.0, 30.0)!!.pxPerM, 1e-6)
        assertEquals(0, People.nearest(g, "stand", 0.0, -30.0)!!.az)
        assertEquals(270, People.nearest(g, "stand", 0.0, -60.0)!!.az)
        // l'elevazione più vicina; un passo corto che non c'è diventa quello pieno, una posa che non c'è ferma
        assertEquals(35, People.nearest(g, "stand", 30.0, 0.0)!!.el)
        assertEquals("walk03", People.nearest(g, "walk03x4", 0.0, 0.0)!!.pose)
        assertEquals("stand", People.nearest(g, "run02", 0.0, 0.0)!!.pose)
        // accanto: la più vicina prima, mai lei stessa
        val front = People.nearest(g, "stand", 0.0, 0.0)!!
        assertEquals(listOf(35 to 0, 0 to 40), People.around(g, front, 2).map { it.el to it.az })
        // dove cade un punto della persona: i piedi sul punto per terra (meno il ritaglio); di fronte la testa sopra,
        // e la destra della persona a sinistra nell'immagine; dal suo fianco sinistro (90°) quello che ha davanti va a sinistra
        val feet = People.at(front, P3(0.0, 0.0, 0.0))
        assertEquals(160.0 - 85, feet[0], 1e-6)
        assertEquals(601.6 - 88, feet[1], 1e-4)
        val head = People.at(front, P3(0.0, 0.0, 1.0))
        assertEquals(feet[0], head[0], 1e-6)
        assertEquals(feet[1] - 278.2609, head[1], 1e-4)
        assertTrue(People.at(front, P3(0.3, 0.0, 0.0))[0] < feet[0])
        val side = People.nearest(g, "stand", 0.0, 90.0)!!
        assertTrue(People.at(side, P3(0.0, 0.3, 0.0))[0] < People.at(side, P3(0.0, 0.0, 0.0))[0])
        // dall'alto la testa si avvicina ai piedi
        val high = People.nearest(g, "stand", 35.0, 0.0)!!
        assertEquals(278.2609 * cos(Math.toRadians(35.0)), People.at(high, P3(0.0, 0.0, 0.0))[1] - People.at(high, P3(0.0, 0.0, 1.0))[1], 1e-4)
        assertEquals("stand", People.pose(0.02, false, 0.5))
        assertEquals("walk18", People.pose(1.0, false, 0.26))
        assertEquals("walk00", People.pose(1.0, false, 2.01))
        assertEquals("walk18x6", People.pose(0.3, false, 0.26))
        assertEquals("run06x3", People.pose(0.3, true, 0.26))
        // se manca una posa si prende la più simile, non un passo pieno a caso
        assertEquals(listOf("walk00x5", "walk00x7", "walk71x6"), People.similar("walk00x6").take(3))
        assertEquals("walk00x19", People.similar("walk00").first())
        assertTrue(People.similar("stand").isEmpty())
        assertEquals("run22", People.pose(1.0, true, -0.05))
        assertEquals(null, People.parse("niente"))
        // partendo il passo cresce da niente, a metà è pieno, all'arrivo torna a niente
        val gaits = People.Gaits(Moves.byId("tracking")!!)
        fun amount(at: Double) = gaits.at(at).values.first().amount
        assertEquals(0.0, amount(0.0), 0.0)
        assertTrue(amount(0.01) in 0.05..0.7 && amount(0.5) > 0.95 && amount(0.99) in 0.05..0.7)
        // il piede a terra non scivola: in ogni punto, anche alla partenza e all'arrivo, i passi fatti per la loro lunghezza
        // danno proprio la strada; e nessuno cammina di corsa, al massimo 145 passi al minuto
        for (move in Moves.ALL) if (move.subject(0.0).kind == Thing.Kind.SUBJECT && move.subject(0.0).at != move.subject(1.0).at) {
            val walk = People.Gaits(move)
            for (i in 3 until 97) {
                val (a, b) = listOf(i / 100.0, (i + 1) / 100.0)
                val (from, gait) = walk.at(a).entries.first { it.key.kind == Thing.Kind.SUBJECT }
                val (to, after) = walk.at(b).entries.first { it.key.kind == Thing.Kind.SUBJECT }
                if (gait.running || !from.walking) continue
                val turned = after.phase(to) - gait.phase(from)
                val amount = (gait.amount + after.amount) / 2
                assertEquals("${move.id} $a", (to.at - from.at).length(), turned * gait.stride * amount, 0.003)
                val seconds = move.clock.let { (it.cycleAt(b) - it.cycleAt(a)) * it.cycle } / 1000
                assertTrue("${move.id} $a: ${turned * 2 / seconds * 60}", turned * 2 / seconds * 60 < 145)
            }
        }
    }

    /**
     * Le immagini delle persone che servono ai movimenti ci sono tutte, e solo quelle. Se manca qualcosa (è cambiato un
     * movimento) gli elenchi restano in build/persona: tools/persona/make.sh le rifà.
     */
    @Test fun peopleImages() {
        val needed = People.needed()
        val lists = java.io.File("build/persona").apply { mkdirs() }
        for ((tier, views) in needed) java.io.File(lists, "${tier.group}.list")
            .writeText(views.map { "${it.pose} ${it.el} ${it.az}\n" }.sorted().joinToString(""))
        val assets = java.io.File("src/main/assets")
        for (tier in People.Tier.entries) {
            val all = People.parse(java.io.File(assets, "persona/${tier.group}.txt").readText())!!.all
            assertEquals(tier.group, needed[tier], all.map { People.View(it.pose, it.el, it.az) }.toSet())
            assertEquals(tier.group, all.map { it.file.substringAfterLast('/') }.toSet(), java.io.File(assets, "persona/${tier.group}").list()!!.toSet())
        }
        // la donna ha le stesse viste dell'uomo (il soggetto), più il viso e l'occhio
        for (tier in People.Tier.entries.filter { it.main }) {
            val name = People.Model.WOMAN.group(tier)
            val all = People.parse(java.io.File(assets, "persona/$name.txt").readText())!!.all
            assertEquals(name, needed[tier], all.map { People.View(it.pose, it.el, it.az) }.toSet())
            assertEquals(name, all.map { it.file.substringAfterLast('/') }.toSet(), java.io.File(assets, "persona/$name").list()!!.toSet())
        }
        for (model in People.Model.entries) for (name in model.details + model.portrait) {
            val all = People.parse(java.io.File(assets, "persona/$name.txt").readText())!!.all
            assertEquals(name, listOf("$name/stand_e0_a0.webp"), all.map { it.file.removePrefix("persona/") })
            assertTrue(name, java.io.File(assets, all[0].file).exists())
        }
        // i passanti: ognuno con tutte le sue
        java.io.File(lists, "passanti.list").writeText(People.passerViews().map { "${it.pose} ${it.el} ${it.az}\n" }.sorted().joinToString(""))
        for (name in People.PASSERS) {
            val group = People.parse(java.io.File(assets, "persona/$name.txt").readText())!!
            assertEquals(name, People.passerViews(), group.all.map { People.View(it.pose, it.el, it.az) }.toSet())
            assertEquals(name, group.all.map { it.file.substringAfterLast('/') }.toSet(), java.io.File(assets, "persona/$name").list()!!.toSet())
        }
    }

    /** Il battito di ciglia: chiude in fretta, riapre più piano, a camera ferma; ci sono tutti i pezzi di lui e di lei. */
    @Test fun blink() {
        assertEquals(0, People.blink(-10.0))
        assertEquals(People.BLINK_STEPS, People.blink(150.0))
        assertEquals(0, People.blink(People.BLINK_MS))
        val steps = (0..430 step 10).map { People.blink(it.toDouble()) }
        val closed = steps.indexOf(People.BLINK_STEPS)
        assertEquals(steps.take(closed + 1).sorted(), steps.take(closed + 1))
        assertEquals(steps.drop(closed).sortedDescending(), steps.drop(closed))
        // comincia a movimento finito e finisce prima che il giro ricominci
        val clock = Moves.byId("eye")!!.clock
        assertTrue(People.BLINK_AT > clock.to)
        assertTrue(People.BLINK_AT + People.BLINK_MS / clock.cycle < 1)
        val assets = java.io.File("src/main/assets")
        for (model in People.Model.entries) {
            val group = People.parse(java.io.File(assets, "persona/${model.lids}.txt").readText())!!
            for (i in 1..People.BLINK_STEPS) assertTrue("$model $i", java.io.File(assets, group.sprites["blink$i"]!!.single().file).exists())
        }
    }

    /** Nello zoom nell'occhio la donna è sempre la stessa foto; chi gira attorno o cammina usa le viste da ogni lato. */
    @Test fun frontalSubject() {
        assertTrue(People.frontal(Moves.byId("eye")!!))
        for (id in listOf("orbit", "follow", "turntable", "snorricam")) assertFalse(id, People.frontal(Moves.byId(id)!!))
        // viso, occhio e figura intera sono nella stessa misura: l'iride cade dove il movimento guarda
        val eye = People.parse(java.io.File("src/main/assets/persona/we.txt").readText())!!.all.single()
        assertTrue(People.at(eye, P3(-People.EYE.x, 0.0, People.MODEL_EYE))[0] in eye.w * 0.3..eye.w * 0.7)
    }

    @Test fun streets() {
        // un giro completo torna dove era, senza salti, e nell'altro senso si va al contrario
        val loop = Track((0 until 200).map { val a = it * Math.PI / 100; P3((20 + 3 * Math.sin(3 * a)) * Math.sin(a), (20 + 3 * Math.sin(3 * a)) * Math.cos(a)) }, closed = true)
        for (i in 0 until 1000) {
            val d = loop.length * i / 1000
            val (a, facing) = loop.at(d)
            val (b, _) = loop.at(d + 0.05)
            assertEquals(0.05, (b - a).length(), 0.003)
            assertTrue("$d", (b - a).dot(P3(Math.sin(facing), Math.cos(facing))) > 0.045)
        }
        assertEquals(0.0, (loop.at(loop.length + 7).first - loop.at(7.0).first).length(), 0.01)
        assertEquals(0.0, (loop.at(-7.0).first - loop.at(7.0, back = true).first).length(), 0.01)
        // la destra di chi gira in senso orario è verso il centro; quanto si è lontani, e dove si passa più vicino
        assertTrue(loop.at(5.0, side = 2.0).first.length() < loop.at(5.0).first.length())
        assertEquals(2.0, loop.distance(loop.at(5.0, side = 2.0).first), 0.02)
        assertEquals(5.0, loop.near(loop.at(5.0, side = 2.0).first), 0.15)
        val straight = Track(listOf(P3(0.0, 0.0), P3(0.0, 10.0)))
        assertEquals(P3(1.0, 4.0), straight.at(4.0, side = 1.0).first)
        assertEquals(12.0, straight.at(12.0).first.y, 1e-9)
        // case, alberi, cespugli e lampioni non stanno in mezzo alla strada, e le case non si toccano
        val roads = Moves.world.mapNotNull { it.road }
        // nessuna strada è dritta, e curva senza angoli; i difetti restano sull'asfalto
        val driven = Moves.byId("chase-car")!!.extras.mapNotNull { it.road }
        for (r in roads + driven) {
            val turns = (0 until r.track.length.toInt()).map { r.track.at(it + 1.0).second - r.track.at(it.toDouble()).second }
            assertTrue("${r.kind} ${turns.maxOf { abs(it) }}", turns.all { abs(Math.IEEEremainder(it, 2 * Math.PI)) < 0.45 })
            val straight = r.track.at(0.0).first.let { a -> (r.track.at(r.track.length / 2).first - a).length() }
            assertTrue(r.track.closed || straight < r.track.length / 2 - 0.05)
            assertTrue(r.flaws.size > r.track.length / 6)
            for (f in r.flaws) for (p in f.points) assertTrue("${f.kind}", r.track.distance(p) < r.width / 2 + 0.3)
        }
        // le auto delle riprese stanno nella loro corsia e guardano dove va la strada
        for (move in listOf("chase-car", "car-mount")) for (i in 0..50) {
            val car = Moves.byId(move)!!.subject(i / 50.0)
            assertEquals(1.75, driven[0].track.distance(car.at), 0.02)
            assertEquals(driven[0].track.at(driven[0].track.near(car.at)).second, car.facing, 0.01)
        }
        val houses = Moves.world.filter { it.kind == Thing.Kind.HOUSE }
        fun half(t: Thing) = if (t.kind == Thing.Kind.HOUSE) t.width / 2 * minOf(1.0, t.house.deep) else 0.2
        for (t in Moves.world) if (t.kind in setOf(Thing.Kind.HOUSE, Thing.Kind.TREE, Thing.Kind.BUSH, Thing.Kind.POLE)) for (r in roads) {
            // le case neanche sul marciapiede
            val room = if (r.kind == Road.Kind.STREET && t.kind == Thing.Kind.HOUSE) 1.9 else 0.0
            assertTrue("${t.kind} ${t.at} ${r.kind} ${r.track.distance(t.at)}", r.track.distance(t.at) > r.width / 2 + half(t) + room)
            // e nemmeno con un angolo
            if (t.kind == Thing.Kind.HOUSE) for (x in listOf(-1.0, 0.0, 1.0)) for (y in listOf(-1.0, 1.0)) {
                val corner = t.at + P3(cos(t.facing), -Math.sin(t.facing)) * (x * t.width / 2) + P3(Math.sin(t.facing), cos(t.facing)) * (y * t.width / 2 * t.house.deep)
                assertTrue("angolo ${t.at} ${r.kind} ${r.track.distance(corner)}", r.track.distance(corner) > r.width / 2 + room)
            }
        }
        for (a in houses) for (b in houses) if (a !== b) assertTrue("${a.at} ${b.at}", (a.at - b.at).length() > (a.width + b.width) / 2)
        // chi passa e le auto non vanno mai addosso alla camera, quando è bassa, né al soggetto
        for (move in Moves.ALL) for (i in 0..40) for (time in 0 until 120 step 3) {
            val s = i / 40.0
            val from = move.pose(s).at
            val who = move.subject(s).at
            for (t in Moves.passers(move, time + s * 3.7).map { it.first } + Moves.traffic(move, time + s * 3.7)) {
                // l'autobus è lungo: conta quanto si è lontani dalla sua fiancata
                val half = if (t.kind == Thing.Kind.BUS) Moves.BUS_LENGTH / 2 else 0.0
                fun gap(p: P3): Double {
                    val front = P3(Math.sin(t.facing), cos(t.facing))
                    val near = t.at + front * (p - t.at).dot(front).coerceIn(-half, half)
                    return hypot(p.x - near.x, p.y - near.y)
                }
                if (from.z < 2.4 && Sight.local(move.pose(s), t.at).let { it.z > 0.3 && abs(it.x) < it.z * 1.5 }) assertTrue("${move.id} $s ${t.at}", gap(from) > 2.5)
                assertTrue("${move.id} $s ${t.at}", gap(who) > 1.2)
            }
        }
        // all'alba e al tramonto il sole è basso, davanti alla camera, e le ombre sono più lunghe che di giorno
        for (light in listOf(Daylight.DAWN, Daylight.SUNSET)) {
            assertEquals(1.0, light.sun.length(), 1e-9)
            assertTrue(light.sun.y > 0.8 && light.sun.z in 0.15..0.3)
            assertTrue(light.stretch > Daylight.DAY.stretch * 1.3)
        }
    }

    @Test fun night() {
        // di notte la città è tutta accesa, all'alba e al tramonto un po' meno, di giorno no
        assertTrue(!Daylight.DAY.lamps && Daylight.DAWN.lamps && Daylight.SUNSET.lamps && Daylight.NIGHT.lamps)
        assertTrue(Daylight.NIGHT.city > Daylight.SUNSET.city && Daylight.NIGHT.city > Daylight.DAWN.city)
        assertEquals(1.0, Daylight.NIGHT.sun.length(), 1e-9)
        // le finestre: sempre le stesse, qualcuna sì e qualcuna no, e chi è accesa al tramonto lo è anche di notte
        var dawn = 0
        var night = 0
        for (seed in 0 until 100) for (floor in 0 until 4) for (col in 0 until 5) {
            assertEquals(0, Night.window(seed, floor, col, Daylight.DAY))
            assertEquals(Night.window(seed, floor, col, Daylight.NIGHT), Night.window(seed, floor, col, Daylight.NIGHT))
            if (Night.window(seed, floor, col, Daylight.DAWN) > 0) dawn++
            if (Night.window(seed, floor, col, Daylight.NIGHT) > 0) night++
            if (Night.window(seed, floor, col, Daylight.SUNSET) > 0) assertTrue(Night.window(seed, floor, col, Daylight.NIGHT) > 0)
        }
        assertTrue("$dawn $night", dawn in 300..600 && night in 800..1150)
        // i lampioni nel parco e davanti al monumento, mai addosso alla camera
        val lamps = Moves.world.filter { it.kind == Thing.Kind.POLE && it.height == Moves.PARK_LAMP }
        assertTrue("${lamps.size}", lamps.size >= 8)
        assertTrue(lamps.count { (it.at - Moves.monument.at).length() < 14 } >= 4)
        for (move in Moves.ALL) for (i in 0..100) {
            val p = move.pose(i / 100.0).at
            for (t in lamps) assertTrue("${move.id} ${t.at}", p.z > t.height + 0.3 || hypot(p.x - t.at.x, p.y - t.at.y) > 0.6)
        }
        // una luce dietro a un muro non fa bagliore, davanti sì
        val wall = listOf(Night.Cover(0.0, 0.0, 100.0, 100.0, 10.0))
        assertTrue(Night.hidden(50.0, 50.0, 20.0, wall))
        assertTrue(!Night.hidden(50.0, 50.0, 5.0, wall))
        assertTrue(!Night.hidden(150.0, 50.0, 20.0, wall))
        // la riga dell'anamorfica: solo da un lampione vicino o da un faro che guarda nell'obiettivo
        assertEquals(1.0, Night.nearLamp(5.0), 1e-9)
        assertEquals(0.0, Night.nearLamp(15.0), 1e-9)
        val front = P3(0.0, 1.0)
        assertEquals(1.0, Night.beam(front, P3(0.0, 0.0), P3(0.0, 10.0)), 1e-9)
        assertEquals(0.0, Night.beam(front, P3(0.0, 0.0), P3(10.0, 10.0)), 1e-9)
        assertEquals(0.0, Night.beam(front, P3(0.0, 0.0), P3(0.0, -10.0)), 1e-9)
        assertEquals(0.0, Night.beam(front, P3(0.0, 0.0), P3(0.0, 80.0)), 1e-9)
    }

    @Test fun buses() {
        // l'autobus non torna mai indietro e non salta, si ferma alle fermate e dopo un giro è di nuovo lì
        val route = Route(200.0, listOf(30.0, 130.0))
        assertEquals(30.0, route.at(0.0), 1e-9)
        assertEquals(30.0, route.at(Route.DWELL - 0.1), 1e-9)
        assertTrue(route.waiting(3.0))
        for (i in 0 until 2000) {
            val t = i * 0.1 - 40
            val step = route.at(t + 0.1) - route.at(t)
            assertTrue("$t $step", step >= -1e-9 && step <= Route.SPEED * 0.1 + 1e-9)
            if (route.waiting(t)) assertEquals(30.0, Math.IEEEremainder(route.at(t), 100.0), 1e-6)
            assertEquals(route.at(t) + 200.0, route.at(t + route.period), 1e-6)
        }
        // due autobus e otto auto, che non si vanno addosso; ogni tanto un autobus è fermo alla fermata, accanto alla pensilina
        var halted = 0
        for (i in 0 until 600) {
            val all = Moves.traffic(Moves.byId("orbit")!!, i * 0.5)
            val buses = all.filter { it.kind == Thing.Kind.BUS }
            assertEquals(2, buses.size)
            assertEquals(8, all.count { it.kind == Thing.Kind.CAR })
            for (lane in all.chunked(5)) for (a in lane) for (c in lane) if (a !== c)
                assertTrue("$i ${a.at} ${c.at}", (a.at - c.at).length() > if (a.kind == Thing.Kind.BUS || c.kind == Thing.Kind.BUS) 6.9 else 4.6)
            for (bus in buses.filter { it.doors }) {
                halted++
                assertTrue("${bus.at}", Moves.STOPS.any { (it.at - bus.at).length() < 4.5 })
            }
        }
        assertTrue(halted > 20)
        assertEquals(4, Moves.STOPS.size)
        for (stop in Moves.STOPS) for (r in Moves.world.mapNotNull { it.road }) assertTrue("${stop.at}", r.track.distance(stop.at) > r.width / 2 + 1.0)
        // l'auto delle riprese resta la berlina
        assertEquals(CarShape.SEDAN, CarShape.of(Moves.carAt(0.0).tone))
    }

    @Test fun flights() {
        assertEquals(Flights.ALL.size, Flights.ALL.map { it.id }.toSet().size)
        for (f in Flights.ALL) {
            assertTrue(f.id, f.todo().size >= 3 && f.tips.isNotEmpty())
            for (m in f.moves) assertTrue("${f.id} $m", Moves.byId(m)?.drone != null)
            for (leg in f.legs) with(leg.sticks) { for (v in listOf(up, turn, ahead, side, tilt, zoom, roll)) assertTrue(f.id, v in -1.0..1.0) }
            // quelli che fa il drone da solo non hanno levette, quelli a mano sì
            assertEquals(f.id, f.group == Flight.Group.AUTO, !f.manual && f.group != Flight.Group.HELP)
            val flown = f.flown
            assertEquals(f.id, flown.legs.size, f.course.secs.size)
            // le levette partono dal centro e ci tornano
            for (t in listOf(0.0, flown.seconds)) with(flown.sticks(t)) { for (v in listOf(up, turn, ahead, side, tilt, zoom, roll)) assertEquals(f.id, 0.0, v, 1e-9) }
            val at = (0..200).map { flown.pose(it / 200.0) }
            for (i in 1..200) {
                // niente salti
                assertTrue("${f.id} $i", (at[i].at - at[i - 1].at).length() < 0.6 && abs(at[i].yaw - at[i - 1].yaw) < 0.06 && abs(at[i].pitch - at[i - 1].pitch) < 0.06)
                val p = at[i].at
                assertTrue("${f.id} ${p.z}", p.z > 0.8 && p.z < 120)
                // il drone non passa dentro alberi, case, muri e pali
                for (t in flown.move.things(i / 200.0)) if (t.kind == Thing.Kind.MONUMENT || t.kind == Thing.Kind.TREE || t.kind == Thing.Kind.HOUSE || t.kind == Thing.Kind.WALL || t.kind == Thing.Kind.POLE)
                    assertTrue("${f.id} $p $t", p.z > t.height + 0.3 || t.kind == Thing.Kind.WALL && abs(p.y - t.at.y) > 0.5 || Math.hypot(p.x - t.at.x, p.y - t.at.y) > t.width / 2 * (if (t.kind == Thing.Kind.HOUSE) 1.3 else 1.0) + 0.3)
            }
        }
        // il soggetto resta nell'inquadratura nei voli che lo tengono al centro da soli, con le levette dette
        for ((id, away) in listOf("avanti" to 0.45, "indietro" to 0.45, "allontana" to 0.12)) with(Flights.byId(id)!!.flown) {
            for (i in 0..50) {
                val p = Sight.project(pose(i / 50.0), subject(i / 50.0).at + P3(0.0, 0.0, 1.0), mm(i / 50.0), 2.0, 9 / 8.0)!!
                assertTrue("$id $i ${p[0]} ${p[1]}", abs(p[0] - 1) < away && abs(p[1] - 9 / 16.0) < 0.4)
            }
        }
        // la vertigine: il soggetto grande uguale dall'inizio alla fine
        with(Flights.byId("vertigo")!!.flown) {
            fun size(s: Double) = mm(s) / (pose(s).at - P3(0.0, 0.0, 1.0)).length()
            assertEquals(size(0.0), size(1.0), 1e-3)
            assertTrue(mm(1.0) > 34 && mm(1.0) <= 50)
        }
        for (id in Flights.FIRST) assertTrue(id, Flights.byId(id)!!.manual)
        run {
        }
        // ogni movimento che si fa col drone ha i suoi comandi, tranne l'FPV: vuole un altro drone
        for (m in Moves.ALL) if (m.drone != null && m.id != "fpv") assertTrue(m.id, Flights.of(m.id) != null)
        // le parole dicono le levette giuste
        assertEquals(listOf(Triple("Pollice sinistro", "levetta a metà in su", "il drone sale")), Flights.of("pedestal")!!.legs[0].sticks.words())
        assertEquals(listOf(Triple("Pollice sinistro", "levetta poco a destra", "il drone gira a destra"), Triple("Pollice destro", "levetta a metà a sinistra", "il drone si sposta a sinistra")), Flights.of("orbit")!!.legs[0].sticks.words())
        // girando attorno a un punto le due levette vanno una contro l'altra: provato volando davvero il giro, il soggetto resta al centro
        for (id in listOf("orbita", "spirale")) Flights.byId(id)!!.legs[0].sticks.let { s ->
            assertTrue(id, s.side * s.turn < 0)
            var x = 0.0
            var y = -10.0
            var yaw = 0.0
            for (i in 0 until 100) {
                x += Math.cos(yaw) * s.side * 0.1
                y += -Math.sin(yaw) * s.side * 0.1
                yaw += Math.signum(s.turn) * abs(s.side) * 0.1 / 10
            }
            assertEquals(0.0, Math.IEEEremainder(Math.atan2(-x, -y) - yaw, 2 * Math.PI), 0.05)
        }
    }

    @Test fun scenery() {
        val trees = Moves.world.filter { it.kind == Thing.Kind.TREE }
        val houses = Moves.world.filter { it.kind == Thing.Kind.HOUSE }
        // tutti i tipi di albero e tutti gli stili di casa
        assertEquals(Thing.Tree.entries.toSet(), trees.map { it.tree }.toSet())
        assertEquals(Thing.House.entries.toSet(), houses.map { it.house }.toSet())
        // in centro i negozi: tanti, ognuno con due insegne diverse
        val shops = houses.filter { it.house == Thing.House.SHOPS }
        assertTrue("${shops.size}", shops.size >= houses.size / 3)
        for (t in shops) assertEquals(2, Moves.shops(t).toSet().size)
        assertTrue(shops.flatMap { Moves.shops(it) }.toSet().size >= 6)
        assertTrue(houses.filter { it.house != Thing.House.SHOPS }.all { Moves.shops(it).isEmpty() })
        // davanti al monumento niente del paese lo copre, visto dal centro
        val m = Moves.monument
        assertTrue(m in Moves.world)
        for (t in trees + houses) if (t.at.y > 0 && t.at.y < m.at.y)
            assertTrue("$t", abs(t.at.x) - t.width / 2 > m.width / 2 * t.at.y / m.at.y)
        // nel piano fisso si vede tutto intero in larghezza
        val static = Moves.byId("static")!!
        for (x in listOf(-m.width / 2, m.width / 2)) {
            val p = Sight.project(static.pose(0.0), m.at + P3(x, 0.0), static.mm, 1600.0, 900.0)!!
            assertTrue(p[0] > 0 && p[0] < 1600)
        }
        // la chioma di un albero stretto fino a terra, o un cespuglio del prato, non sta mai fra la camera e il soggetto
        for (move in Moves.ALL) for (i in 0..20) {
            val s = i / 20.0
            val from = move.pose(s).at
            val to = move.subject(s).at
            if (from.z > 4) continue
            for (t in Moves.world + move.extras) if (t.kind == Thing.Kind.TREE && t.tree.from * t.height < 1.5 || t.kind == Thing.Kind.BUSH && t !in move.extras) {
                val d = to - from
                val k = (((t.at.x - from.x) * d.x + (t.at.y - from.y) * d.y) / (d.x * d.x + d.y * d.y)).coerceIn(0.0, 1.0)
                val gap = Math.hypot(from.x + d.x * k - t.at.x, from.y + d.y * k - t.at.y)
                assertTrue("${move.id} $s ${t.tree} ${t.at} $gap", gap > t.width / 2)
            }
        }
    }

    @Test fun moveSearch() {
        assertTrue(Moves.search("").isEmpty())
        assertTrue(Moves.search(" - ").isEmpty())
        assertEquals("pan", Moves.search("PANORAMICA").first().id)
        // ogni movimento si trova col suo nome, anche scritto senza trattini o maiuscole
        for (m in Moves.ALL) assertTrue(m.id, m in Moves.search(m.name.uppercase().replace('-', ' ')))
        // bastano pezzi di parola, in qualunque ordine, ma devono esserci tutti
        assertTrue(Moves.search("vertic panor").any { it.name.startsWith("Panoramica") })
        assertTrue(Moves.search("panoramica xyzzy").isEmpty())
        // prima quelli che ce l'hanno nel nome
        val zoom = Moves.search("zoom").map { "zoom" in it.name.lowercase() }
        assertEquals(zoom.sortedDescending(), zoom)
    }

    @Test fun issues() {
        // il titolo: la prima riga piena, al massimo 70 caratteri
        assertEquals("Il microfono", Issues.title("\n  Il microfono  \nnella ripresa"))
        val long = "a".repeat(100)
        assertEquals(70, Issues.title(long).length)
        assertTrue(Issues.title(long).endsWith("…"))
        assertEquals("Richiesta", Issues.title("   "))
        // il testo con sotto da dove arriva
        val day = LocalDate.of(2026, 12, 22)
        val body = Issues.body(" Segnare il microfono ", "1.60", "samsung SM-S938B, Android 17", day)
        assertTrue(body.startsWith("Segnare il microfono\n\n---\nDall'app Ciak 1.60 · samsung SM-S938B, Android 17 · "))
        val json = JSONObject(Issues.json("Segnare il microfono", "1.60", "x", day))
        assertEquals("Segnare il microfono", json.getString("title"))
        // senza chiave: la pagina già scritta, una richiesta col suo titolo, più richieste numerate
        val one = Issues.page(listOf(Idea("1", "Più film", 0)), "1.60", "x", day)
        assertTrue(one.startsWith("https://github.com/gianlucafalzone/ciak/issues/new?title=Pi%C3%B9%20film&body="))
        val two = Issues.page(listOf(Idea("1", "Uno", 0), Idea("2", "Due", 0)), "1.60", "x", day)
        assertTrue(two.contains("title=2%20richieste"))
        val sent = java.net.URLDecoder.decode(two.substringAfter("body="), "UTF-8")
        assertTrue(sent.startsWith("1. Uno\n\nParticolare"))
        assertTrue(sent.contains("\n\n2. Due\n\nParticolare"))
        // chi la fa: scritto sotto la richiesta, e resta con l'idea
        val alone = Idea("1", " Uno ", 0, auto = true)
        assertEquals("Uno\n\nSenza revisione: falla e pubblicala da sola.", alone.request())
        assertFalse(alone.request().contains("particolare", ignoreCase = true))
        assertTrue(Idea("2", "Due", 0).request().startsWith("Due\n\nParticolare"))
        assertTrue(Idea.list(Idea.json(listOf(alone)))[0].auto)
        assertFalse(Idea.list("""[{"id":"1","testo":"x","scritta":1,"mandata":2}]""")[0].auto)
        // fatte: le Issue chiuse
        assertEquals(setOf(3), Issues.closed("""[{"number":3,"state":"closed"},{"number":4,"state":"open"}]"""))
        assertEquals(emptySet<Int>(), Issues.closed("niente"))
        // il numero della Issue resta con l'idea
        assertEquals(7, Idea.list(Idea.json(listOf(Idea("1", "x", 1, 2, 7))))[0].issue)
        assertEquals(0, Idea.list("""[{"id":"1","testo":"x","scritta":1,"mandata":2}]""")[0].issue)
    }

    @Test
    fun modelExamplesAreInTheApp() {
        assertEquals(listOf("A1", "A2", "B1", "B2"), ModelExamples.ALL.map { it.name })
        for (model in ModelExamples.ALL) assertTrue(model.file, java.io.File("src/main/assets/${model.file}").exists())
    }

    @Test
    fun manOrWomanIsTheSameChoiceInLightsAndMoves() {
        val set = LightSet.START
        assertEquals(Stage.Subject.WOMAN, set.follow(People.Model.WOMAN).subject)
        assertEquals(Stage.Subject.PERSON, set.follow(People.Model.WOMAN).follow(People.Model.MAN).subject)
        assertEquals(set.lights, set.follow(People.Model.WOMAN).lights)
        // chi prova un oggetto resta sull'oggetto
        assertEquals(Stage.Subject.THING, set.copy(subject = Stage.Subject.THING).follow(People.Model.WOMAN).subject)
    }
    @Test
    fun ventoSuiCapelli() {
        fun moved(du: Double, dv: Double, push: Double = 1.0, seen: Double = 1.0) =
            (0..200).maxOf { People.breeze(du, dv, 0.0, seen, push, it / 50.0).let { (x, y) -> Math.hypot(x, y) } }
        // il viso e tutto quello che sta sotto le spalle restano fermi
        assertEquals(0.0, moved(0.0, 0.18), 1e-12)
        assertEquals(0.0, moved(0.1, 0.4), 1e-12)
        // ai lati le punte si muovono, piu' della cima della testa, ma mai troppo
        assertTrue(moved(0.14, 0.18) > 0.015)
        assertTrue(moved(0.14, 0.18) < 2 * People.HAIR_SWAY)
        assertTrue(moved(0.03, 0.01) < moved(0.14, 0.18) / 2)
        // da dietro si muovono anche in mezzo
        assertTrue(moved(0.0, 0.18, seen = 0.0) > 0.015)
        // vanno dove soffia il vento
        val left = (0..200).sumOf { People.breeze(0.14, 0.18, 0.0, 1.0, -1.0, it / 50.0).first }
        assertTrue(left < 0)
    }

    /** Una scena finta per «Foto coi maestri»: il colore di ogni punto (rosso, verde, blu da 0 a 1). */
    private fun scene(faces: List<Box> = emptyList(), touch: Pair<Float, Float>? = null, deg: Int = 0, rgb: (Float, Float) -> Triple<Float, Float, Float>) =
        Scene.read(deg, 4 / 3f, deg % 180 == 0, faces, touch) { u, v, out ->
            val (r, g, b) = rgb(u, v)
            out[0] = 0.299f * r + 0.587f * g + 0.114f * b
            out[1] = (b - out[0]) * 0.564f
            out[2] = (r - out[0]) * 0.713f
        }

    private fun ball(x: Float, y: Float): (Float, Float) -> Triple<Float, Float, Float> = { u, v ->
        if (hypot((u - x) * 4, (v - y) * 3) < 0.22f) Triple(0.9f, 0.1f, 0.1f) else Triple(0.6f, 0.62f, 0.6f)
    }

    /** I maestri: ognuno riconosce la sua foto, e nessuno taglia il soggetto o esce dall'immagine. */
    @Test fun masters() {
        // il soggetto va su un incrocio dei terzi
        val spot = scene(rgb = ball(0.55f, 0.45f))
        assertEquals(0.55f, spot.point.first, 0.03f)
        assertEquals(0.45f, spot.point.second, 0.03f)
        for (m in listOf(Master.THIRDS, Master.BRESSON, Master.KENNA)) {
            val p = m.propose(spot)
            val at = if (m == Master.BRESSON) 0.382f else 1 / 3f
            val u = (spot.point.first - p.crop.l) / p.crop.w
            val v = (spot.point.second - p.crop.t) / p.crop.h
            assertEquals(m.name, at, minOf(u, 1 - u), 0.06f)
            assertEquals(m.name, at, minOf(v, 1 - v), 0.06f)
            assertTrue(m.name, p.crop.l <= spot.subject.l && p.crop.r >= spot.subject.r && p.crop.t <= spot.subject.t && p.crop.b >= spot.subject.b)
        }
        // cielo, colza e prato: fasce di colore; l'orizzonte è dove cambia
        val bands = scene { _, v -> if (v < 0.4f) Triple(0.2f, 0.45f, 0.9f) else if (v < 0.7f) Triple(0.95f, 0.85f, 0.1f) else Triple(0.2f, 0.5f, 0.15f) }
        assertEquals(Master.FONTANA, Master.all(bands)[0].master)
        assertTrue(abs(bands.horizon.first - 0.4f) < 0.03f || abs(bands.horizon.first - 0.7f) < 0.03f)
        assertEquals(1f, bands.horizon.second, 0.01f)
        // una facciata con le finestre, tutta attorno a un asse
        val front = scene { u, v ->
            val x = abs(u - 0.5f)
            if (x < 0.06f && v > 0.6f || (x * 10).toInt() % 2 == 1 && (v * 8).toInt() % 2 == 1) Triple(0.15f, 0.15f, 0.2f) else Triple(0.8f, 0.72f, 0.6f)
        }
        val ghirri = Master.GHIRRI.propose(front)
        assertEquals(0.5f, ghirri.crop.cx, 0.03f)
        assertTrue(ghirri.score > 0.6f)
        // un ritratto: un occhio in mezzo, il volto intero
        val face = Box(0.4f, 0.25f, 0.6f, 0.45f)
        val portrait = scene(listOf(face), deg = 90) { _, _ -> Triple(0.5f, 0.45f, 0.4f) }
        assertEquals(Master.MCCURRY, Master.all(portrait)[0].master)
        val eye = Master.MCCURRY.propose(portrait).crop
        assertEquals(0.2f * 0.19f, abs(eye.cx - 0.5f), 0.02f)
        assertTrue(eye.l < face.l && eye.r > face.r && eye.t < face.t && eye.b > face.b)
        assertEquals(0f, Master.MCCURRY.propose(spot).score, 0f)
        // una strada che va lontano: le linee portano in fondo
        fun grey(f: (Float, Float) -> Float) = scene { u, v -> f(u, v).let { Triple(it, it, it) } }
        val road = grey { u, v -> val k = (v - 0.4f) / 0.6f; val x = abs(u - 0.5f); if (v < 0.4f) 0.8f else if (x < 0.02f * k) 0.9f else if (x < 0.45f * k) 0.35f else 0.6f }
        assertEquals(Master.BASILICO, Master.all(road)[0].master)
        assertEquals(0.5f, road.lead.first, 0.04f)
        assertEquals(0.4f, road.lead.second, 0.1f)
        // dal buio attraverso una porta; tante finestre uguali; un soggetto che riempie la foto
        val door = grey { u, v -> if (u in 0.28f..0.72f && v > 0.18f) 0.75f + 0.15f * kotlin.math.sin(u * 50) * kotlin.math.sin(v * 40) else 0.08f }
        assertEquals(Master.KERTESZ, Master.all(door)[0].master)
        val windows = grey { u, v -> if (u * 12 % 1f in 0.3f..0.7f && v * 9 % 1f in 0.25f..0.75f) 0.2f else 0.75f }
        assertTrue(Master.GURSKY.propose(windows).score > 0.8f)
        val near = grey { u, v -> if (hypot((u - 0.5f) * 4, (v - 0.5f) * 3) < 0.75f) 0.15f else 0.7f }
        assertEquals(Master.CAPA, Master.all(near)[0].master)
        // dove non c'entrano, tacciono
        for (m in listOf(Master.BASILICO, Master.KERTESZ, Master.GURSKY)) assertTrue(m.name, m.propose(spot).score < 0.3f)
        for (s in listOf(spot, bands, front, portrait, road, door, windows, near)) for (p in Master.all(s)) {
            assertTrue(p.master.name, p.crop.l >= 0 && p.crop.t >= 0 && p.crop.r <= 1 && p.crop.b <= 1 && p.score in 0f..1f)
            val shape = p.crop.w * s.w / (p.crop.h * s.h)
            // sempre 4:3, in orizzontale o in verticale
            assertEquals(p.master.name, if (shape > 1) 4 / 3f else 3 / 4f, shape, 0.001f)
        }
    }

    /** Ogni corto ha le sue immagini, e il progetto tiene tutte le inquadrature, una volta sola. */
    @Test fun shorts() {
        for (s in ShortFilm.ALL) {
            for (f in s.frames) assertTrue(f.image, java.io.File("src/main/assets/${s.file(f)}").length() in 1000L..400_000L)
            assertEquals(s.frames.map { it.image }.toSet(), java.io.File("src/main/assets/corti/${s.id}").list()!!.map { it.removeSuffix(".webp") }.toSet())
            for (f in s.frames) assertTrue(f.title, f.see.length > 20 && f.steps.size in 3..5)
            val p = s.project()
            assertEquals((1..s.frames.size).toSet(), p.shots.map { it.title.substringBefore('.').toInt() }.toSet())
            assertEquals(s.frames.size, p.shots.map { it.id }.toSet().size)
            assertEquals(s.seconds, p.shots.sumOf { it.seconds })
            assertTrue(p.shots.all { x -> p.spot(x.spot) != null && x.framing in Choices.framing && x.movement in Choices.movement && x.fps in Choices.fps && x.profile in Choices.profile })
            assertEquals(p, Project.parse(p.toJson()))
        }
        assertTrue(ShortFilm.of("luce")!!.project().shots.all { it.profile == "S-Log3" })
        assertEquals(listOf(1, 2, 3, 5), ShortFilm.of("luce")!!.numbers("Camera da letto"))
    }

    /** Il telefono di scena: nero, si accende dopo l'attesa, si spegne se deve; e si salva com'è. */
    @Test fun prop() {
        val p = Prop(Prop.Kind.CLOCK, "3:07", rain = true, delay = 5, off = 6, buzz = true)
        assertEquals(0f, p.lit(0), 0f)
        assertEquals(0f, p.lit(4_999), 0f)
        assertTrue(p.lit(5_090) in 0.3f..0.7f)
        assertEquals(1f, p.lit(10_900), 0f)
        assertEquals(0f, p.lit(11_400), 0f)
        assertEquals(1f, p.copy(off = 0).lit(3_600_000), 0f)
        assertEquals(1f, p.copy(delay = 0, off = 0).lit(1_000), 0f)
        assertEquals(p, Prop.parse(p.toJson().toString(), p.copy(time = "1:00")))
        assertEquals(p, Prop.parse(null, p))
        assertEquals(p, Prop.parse("{rotto", p))
        for (s in ShortFilm.ALL) for (f in s.frames) f.prop?.let {
            assertTrue(f.title, it.delay in Prop.DELAYS && it.off in Prop.OFFS && it.color in Prop.COLORS.map { c -> c.second })
            assertEquals(it, Prop.parse(it.toJson().toString(), p))
        }
        val luce = ShortFilm.of("luce")!!
        assertEquals(listOf(1, 2, 3, 8, 9, 11), luce.frames.indices.filter { luce.frames[it].prop != null }.map { it + 1 })
        assertEquals("3:07", luce.frames[0].prop!!.time)
    }

    /** Ogni maestro ha la sua pagina, le immagini ci sono e dicono di chi sono. */
    @Test fun photographers() {
        assertEquals(Master.entries - Master.THIRDS, Photographer.ALL.map { it.master })
        for (p in Photographer.ALL) {
            assertTrue(p.master.name, p.works.size >= 3 && p.copy.size >= 3 && p.site.second.startsWith("https://"))
            for (x in p.own + p.sample) {
                assertTrue(x.file, java.io.File("src/main/assets/maestri/${x.file}").length() in 1000L..400_000L)
                assertTrue(x.file, x.credit.length > 5)
            }
            assertFalse(p.search(p.works[0]).substringAfter("q=").contains(" "))
        }
    }

    /** La parte scelta si insegue mentre ci si avvicina, anche girando il telefono; e la guida dice cosa fare. */
    @Test fun follower() {
        // una scena con tante macchie, sempre le stesse
        val r = java.util.Random(7)
        val spots = List(60) { floatArrayOf(r.nextFloat(), r.nextFloat(), 0.02f + 0.06f * r.nextFloat(), r.nextFloat() - 0.5f) }
        fun light(x: Float, y: Float) = (0.5f + spots.sumOf { s -> (s[3] * kotlin.math.exp(-((x - s[0]) * (x - s[0]) + (y - s[1]) * (y - s[1])) / (s[2] * s[2]))).toDouble() }.toFloat()).coerceIn(0f, 1f)
        // la camera guarda (cx, cy) da vicino [z]; la scena è larga 1 e alta 3/4
        fun view(cx: Float, cy: Float, z: Float, wide: Boolean = true) = Gray.read(0, 4 / 3f, wide) { u, v ->
            light(cx + (u - 0.5f) * (if (wide) 1f else 0.75f) / z, cy + (v - 0.5f) * (if (wide) 0.75f else 1f) / z)
        }
        val crop = Box(0.5f, 0.3f, 0.95f, 0.7f)
        val x = 0.725f
        val y = 0.375f
        val f = Follower(view(0.5f, 0.375f, 1f), crop)
        assertTrue(f.holds)
        for (i in 1..25) {
            val k = i / 25f
            f.step(view(0.5f + (x - 0.5f) * k, y, 1 + 1.2f * k))
            assertFalse(f.lost)
        }
        assertEquals(0.5f, f.now.cx, 0.01f)
        assertEquals(0.5f, f.now.cy, 0.01f)
        assertEquals(0.45f * 2.2f, f.now.w, 0.03f)
        assertTrue(Follower.aim(f.now, 1.5f, 4 / 3f).ready)
        // altrove la perde, tornando la ritrova, anche in verticale
        f.step(view(5f, 5f, 1f))
        assertTrue(f.lost)
        f.step(view(x, y, 1.2f, wide = false))
        assertFalse(f.lost)
        assertEquals(0.5f, f.now.cx, 0.02f)
        assertFalse(Follower(Gray.read(0, 4 / 3f, true) { _, _ -> 0.5f }, crop).holds)

        assertEquals("Gira il telefono in orizzontale", Follower.aim(Box(0.2f, 0.3f, 0.8f, 0.6f), 1.5f, 0.75f).text)
        assertEquals("Avvicinati · 50%", Follower.aim(Box(0.25f, 0.28f, 0.75f, 0.72f), 1.5f, 4 / 3f).text)
        assertTrue(Follower.aim(Box(0.5f, 0.28f, 1f, 0.72f), 1.5f, 4 / 3f).text.startsWith("Punta un po' più a destra"))
        assertEquals("Un passetto indietro", Follower.aim(Box(-0.1f, -0.03f, 1.1f, 1.03f), 1.5f, 4 / 3f).text)
        val goal = Follower.goal(2 / 3f, 0.75f)
        assertEquals(2 / 3f, goal.w * 0.75f / goal.h, 1e-4f)
    }

    /** La fotocamera è coricata: l'immagine e i volti si raddrizzano nello stesso verso. */
    @Test fun sceneTurned() {
        val box = Box(0.1f, 0.2f, 0.3f, 0.5f)
        for (deg in listOf(0, 90, 180, 270)) {
            val back = box.turned(deg).turned(360 - deg)
            assertEquals(box.l, back.l, 1e-5f); assertEquals(box.t, back.t, 1e-5f); assertEquals(box.r, back.r, 1e-5f); assertEquals(box.b, back.b, 1e-5f)
            val at = Box(0.7f, 0.3f, 0.7f, 0.3f).turned(deg)
            val s = scene(deg = deg, rgb = ball(0.7f, 0.3f))
            assertEquals(deg % 180 == 0, s.w > s.h)
            assertEquals("$deg", at.l, s.point.first, 0.04f)
            assertEquals("$deg", at.t, s.point.second, 0.04f)
        }
    }

    /** Il dito sceglie il soggetto e lo si insegue; la proposta non trema e diventa «pronta» se la scena è ferma. */
    @Test fun photoChooser() {
        fun two(x: Float): (Float, Float) -> Triple<Float, Float, Float> = { u, v ->
            if (hypot((u - x) * 4, (v - 0.7f) * 3) < 0.2f) Triple(0.3f, 0.35f, 0.7f) else ball(0.65f, 0.4f)(u, v)
        }
        val picked = scene(touch = 0.25f to 0.7f, rgb = two(0.25f))
        assertEquals(0.25f, picked.point.first, 0.05f)
        assertEquals(0.7f, picked.point.second, 0.05f)
        val moved = Scene.follow(picked, scene(rgb = two(0.31f)), 0.25f to 0.7f)
        assertEquals(0.31f, moved.first, 0.02f)

        // il telefono guarda una scena con qualche dettaglio, spostato di [dx]
        fun world(dx: Float): (Float, Float) -> Triple<Float, Float, Float> = { u, v ->
            val (r, g, b) = ball(0.5f, 0.45f)(u + dx, v)
            val n = 0.06f * kotlin.math.sin((u + dx) * 19) * kotlin.math.cos(v * 15 + (u + dx) * 6)
            Triple((r + n).coerceIn(0f, 1f), (g + n).coerceIn(0f, 1f), (b + n).coerceIn(0f, 1f))
        }
        fun grey(f: (Float, Float) -> Triple<Float, Float, Float>) = Gray.read(0, 4 / 3f, true) { u, v -> val (r, g, b) = f(u, v); 0.299f * r + 0.587f * g + 0.114f * b }
        val chooser = Chooser()
        var t = 1000L
        fun look(dx: Float): Proposal? { t += 160; return chooser.look(scene(rgb = world(dx)), grey(world(dx)), t) }
        // prima studia, poi decide
        assertNull(look(0f))
        var first: Proposal? = null
        repeat(24) { if (first == null) first = look(0.004f * (it % 2)) }
        val chosen = first!!
        assertTrue(t in 1800L..5200L)
        // la mano trema e si sposta piano: stesso maestro, e la cornice resta attaccata alla scena
        for (i in 1..50) {
            val dx = 0.0015f * i + 0.004f * (i % 2)
            val p = look(dx)!!
            assertEquals(chosen.master, p.master)
            assertEquals(chosen.crop.cx - dx, p.crop.cx, 0.02f)
            assertEquals(chosen.crop.w, p.crop.w, 0.02f)
            assertEquals(if (p.crop.w * 4 > p.crop.h * 3) 4 / 3f else 3 / 4f, p.crop.w * 4 / (p.crop.h * 3), 0.001f)
        }
        // altrove: la proposta si lascia e se ne studia un'altra
        val other = { u: Float, v: Float -> val n = 0.5f + 0.35f * kotlin.math.sin(u * 31 + v * 9) * kotlin.math.cos(v * 27); Triple(n, n, 1 - n) }
        repeat(14) { t += 160; chooser.look(scene(rgb = other), grey(other), t) }
        assertNull(chooser.now)
        // «Scatta da qui» con la parte un po' fuori: si sposta, non si taglia
        val part = Box(-0.1f, 0.2f, 0.5f, 0.6f).within()
        assertEquals(0f, part.l, 1e-4f)
        assertEquals(0.6f, part.w, 1e-4f)
        assertEquals(0.4f, part.h, 1e-4f)
        // scelto a mano vale lui
        chooser.fixed = Master.KENNA
        repeat(30) { look(0f) }
        assertEquals(Master.KENNA, chooser.now!!.master)
        // i consigli
        val s = scene(rgb = ball(0.5f, 0.45f))
        assertTrue(Chooser.hint(s, chosen, 4f)!!.contains("4° a destra"))
        assertNull(Chooser.hint(s, chosen, 0.5f))
        assertTrue(Chooser.hint(s, Master.MCCURRY.propose(s), 0f)!!.contains("volto"))
    }
}
