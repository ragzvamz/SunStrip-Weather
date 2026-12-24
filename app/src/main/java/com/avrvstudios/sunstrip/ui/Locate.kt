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
import com.avrvstudios.sunstrip.data.Place
import com.avrvstudios.sunstrip.data.Places
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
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
            // From Android 12 this also gives an approximate answer.
            if (Build.VERSION.SDK_INT >= 31) add(LocationManager.GPS_PROVIDER)
        }.filter { it in known }
        // All sources are asked at once, and the first answer wins.
        val found = withTimeoutOrNull(15000L) {
            channelFlow {
                sources.forEach { source -> launch { ask(context, manager, source)?.let { send(it) } } }
            }.firstOrNull()
        } ?: sources.firstNotNullOfOrNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }
        return found?.let { place(context, it.latitude, it.longitude) }
    }

    @SuppressLint("MissingPermission")
    private suspend fun ask(context: Context, manager: LocationManager, source: String): Location? = runCatching {
        suspendCancellableCoroutine<Location?> { wait ->
            val stop = CancellationSignal()
            wait.invokeOnCancellation { stop.cancel() }
            LocationManagerCompat.getCurrentLocation(manager, source, stop, ContextCompat.getMainExecutor(context)) { if (wait.isActive) wait.resume(it) }
        }
    }.onFailure { if (it is CancellationException) throw it }.getOrNull()

    /** Rounded to about 1 km before it is saved. */
    private suspend fun place(context: Context, lat: Double, lon: Double): Place {
        val town = Places.near(context, lat, lon)?.place
        return Place(town?.name, (lat * 100).roundToInt() / 100.0, (lon * 100).roundToInt() / 100.0, town?.names ?: emptyList(), town?.city, town?.cityNames ?: emptyList())
    }
}
