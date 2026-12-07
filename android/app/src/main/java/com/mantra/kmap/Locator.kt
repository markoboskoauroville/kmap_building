package com.mantra.kmap

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority

class Locator(private val context: Context) {

    init { Elevation.init(context) }

    private val fused: FusedLocationProviderClient =
        LocationServices.getFusedLocationProviderClient(context)

    private var satellites: Int? = null
    private var gnssCallback: GnssStatus.Callback? = null

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val l = result.lastLocation ?: return
            Trail.onFix(toFix(l, satellites, heightFrom(l)))?.let { FixWriter.wrote(it) }
        }
    }

    @Volatile private var gnss: Location? = null
    private val gnssListener = android.location.LocationListener { g -> gnss = g }

    private fun heightFrom(l: Location): Location? =
        gnss?.takeIf { it.hasAltitude() && Math.abs(it.elapsedRealtimeNanos - l.elapsedRealtimeNanos) < 3_000_000_000L }

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun start(intervalMs: Long = 1_000L) {
        if (!hasPermission()) return
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMs)
            .setMinUpdateIntervalMillis(intervalMs)
            .setWaitForAccurateLocation(false)
            .build()
        fused.requestLocationUpdates(request, callback, context.mainLooper)
        startSatelliteCount()
        runCatching {
            (context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager)
                ?.requestLocationUpdates(LocationManager.GPS_PROVIDER, intervalMs, 0f, gnssListener, context.mainLooper)
        }
    }

    fun stop() {
        fused.removeLocationUpdates(callback)
        stopSatelliteCount()
        runCatching { (context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager)?.removeUpdates(gnssListener) }
        gnss = null
    }

    @SuppressLint("MissingPermission")
    private fun startSatelliteCount() {
        if (gnssCallback != null) return
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return
        val cb = object : GnssStatus.Callback() {
            override fun onSatelliteStatusChanged(status: GnssStatus) {
                var used = 0
                for (i in 0 until status.satelliteCount) if (status.usedInFix(i)) used++
                satellites = used
            }
        }
        gnssCallback = cb
        lm.registerGnssStatusCallback(cb, android.os.Handler(context.mainLooper))
    }

    private fun stopSatelliteCount() {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        gnssCallback?.let { lm?.unregisterGnssStatusCallback(it) }
        gnssCallback = null
    }

    companion object {
        fun toFix(l: Location, satellites: Int?, height: Location? = null): Fix = Fix(
            lat = l.latitude,
            lon = l.longitude,
            ele = Elevation.of(height ?: l)?.first,
            timeMs = l.time,
            accuracyM = if (l.hasAccuracy()) l.accuracy else null,
            speedMs = if (l.hasSpeed()) l.speed else null,
            satellites = satellites,
            datum = Elevation.of(height ?: l)?.second,
            vAccM = Elevation.verticalAccuracy(height ?: l),
            bearingDeg = if (l.hasBearing()) l.bearing else null,
            elapsedMs = l.elapsedRealtimeNanos / 1_000_000,
        )

        fun verticalAccuracy(l: Location): Float? =
            if (l.hasVerticalAccuracy()) l.verticalAccuracyMeters else null
    }
}
