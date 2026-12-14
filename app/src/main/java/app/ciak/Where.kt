package app.ciak

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper

/** «Dove sono adesso»: una posizione sola, poi il GPS si spegne. */
object Where {
    const val REQUEST = 41

    fun allowed(a: Activity): Boolean =
        a.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            a.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun ask(a: Activity) = a.requestPermissions(
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), REQUEST)

    @SuppressLint("MissingPermission")
    fun once(a: Activity, done: (Location?) -> Unit) {
        val lm = a.getSystemService(LocationManager::class.java)
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= 31) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
        }.filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        val known = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
        if (known != null && System.currentTimeMillis() - known.time < 60_000 && known.accuracy < 50) {
            done(known)
            return
        }
        if (providers.isEmpty()) {
            done(known)
            return
        }
        val main = Handler(Looper.getMainLooper())
        var finished = false
        var empty = 0
        lateinit var listener: LocationListener
        fun finish(l: Location?) {
            if (finished) return
            finished = true
            if (Build.VERSION.SDK_INT < 30) runCatching { lm.removeUpdates(listener) }
            done(l ?: known)
        }
        listener = object : LocationListener {
            override fun onLocationChanged(location: Location) = finish(location)
            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }
        main.postDelayed({ finish(null) }, 25_000)
        if (Build.VERSION.SDK_INT >= 30) {
            providers.forEach { p ->
                lm.getCurrentLocation(p, null, a.mainExecutor) { l ->
                    if (l != null) finish(l) else if (++empty == providers.size) finish(null)
                }
            }
        } else {
            @Suppress("DEPRECATION")
            providers.forEach { runCatching { lm.requestSingleUpdate(it, listener, Looper.getMainLooper()) } }
        }
    }
}

/** Un posto da quello che si incolla o si condivide (coordinate o link di Google Maps, anche breve). */
object Locate {
    private val main = Handler(Looper.getMainLooper())

    fun find(text: String, done: (Coords.Found?) -> Unit) {
        val name = Coords.name(text)
        Coords.parse(text)?.let { (lat, lon) ->
            done(Coords.Found(lat, lon, name))
            return
        }
        val link = Coords.link(text)
        if (link == null) {
            done(null)
            return
        }
        Thread {
            val url = runCatching { Coords.resolve(link) }.getOrNull()
            val found = url?.let { u -> Coords.parse(u)?.let { (lat, lon) -> Coords.Found(lat, lon, name.ifEmpty { Coords.name(u) }) } }
            main.post { done(found) }
        }.start()
    }
}
