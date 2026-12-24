package com.avrvstudios.sunstrip.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.avrvstudios.sunstrip.data.Cities
import com.avrvstudios.sunstrip.data.Place
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.math.roundToInt

object Locate {
    const val PERMISSION = Manifest.permission.ACCESS_COARSE_LOCATION

    /** Reads the approximate location once. Null if it is off, refused, or not found in 15 seconds. */
    @SuppressLint("MissingPermission")
    suspend fun once(context: Context): Place? {
        if (ContextCompat.checkSelfPermission(context, PERMISSION) != PackageManager.PERMISSION_GRANTED) return null
        val manager = context.getSystemService(LocationManager::class.java) ?: return null
        if (!LocationManagerCompat.isLocationEnabled(manager)) return null
        val known = manager.allProviders
        val sources = buildList {
            if (Build.VERSION.SDK_INT >= 31) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
        }.filter { it in known }
        for (source in sources) {
            val found = runCatching {
                withTimeoutOrNull(15000L / sources.size) {
                    suspendCancellableCoroutine<Location?> { wait ->
                        val stop = CancellationSignal()
                        wait.invokeOnCancellation { stop.cancel() }
                        LocationManagerCompat.getCurrentLocation(manager, source, stop, ContextCompat.getMainExecutor(context)) { if (wait.isActive) wait.resume(it) }
                    }
                } ?: manager.getLastKnownLocation(source)
            }.getOrNull()
            if (found != null) return place(found.latitude, found.longitude)
        }
        return null
    }

    /** Rounded to about 1 km before it is saved. */
    fun place(lat: Double, lon: Double) = Place(Cities.nameNear(lat, lon), (lat * 100).roundToInt() / 100.0, (lon * 100).roundToInt() / 100.0)
}
