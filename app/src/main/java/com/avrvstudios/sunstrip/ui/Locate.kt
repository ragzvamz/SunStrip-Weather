package com.avrvstudios.sunstrip.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.avrvstudios.sunstrip.data.Place
import com.avrvstudios.sunstrip.data.Places
import com.google.android.gms.common.api.ResolvableApiException
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.Granularity
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.LocationSettingsRequest
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.gms.tasks.Task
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
    private const val WAIT = 30_000L // the first answer can be slow just after location is switched on

    fun allowed(context: Context) = ContextCompat.checkSelfPermission(context, PERMISSION) == PackageManager.PERMISSION_GRANTED
    fun isOn(context: Context) = context.getSystemService(LocationManager::class.java)?.let { LocationManagerCompat.isLocationEnabled(it) } ?: false

    /** Google's "turn on location?" box, or null if there is none to show. */
    suspend fun switchOn(context: Context): IntentSender? = withTimeoutOrNull(5000) {
        val ask = LocationSettingsRequest.Builder().addLocationRequest(LocationRequest.Builder(Priority.PRIORITY_LOW_POWER, 10_000).build()).setAlwaysShow(true).build()
        runCatching {
            suspendCancellableCoroutine<IntentSender?> { wait ->
                LocationServices.getSettingsClient(context).checkLocationSettings(ask)
                    .addOnCompleteListener { t -> if (wait.isActive) wait.resume((t.exception as? ResolvableApiException)?.resolution?.intentSender) }
            }
        }.getOrNull()
    }

    /** Reads the approximate location once. Null if nothing answers in time. */
    @SuppressLint("MissingPermission")
    suspend fun once(context: Context): Place? {
        if (!allowed(context)) return null
        val manager = context.getSystemService(LocationManager::class.java) ?: return null
        val known = manager.allProviders
        val sources = buildList {
            if (Build.VERSION.SDK_INT >= 31) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            // From Android 12 this also gives an approximate answer.
            if (Build.VERSION.SDK_INT >= 31) add(LocationManager.GPS_PROVIDER)
        }.filter { it in known }
        val google = LocationServices.getFusedLocationProviderClient(context)
        // Google's service and the phone's own are asked at once, and the first answer wins.
        val found = withTimeoutOrNull(WAIT) {
            channelFlow {
                launch {
                    val stop = CancellationTokenSource()
                    val request = CurrentLocationRequest.Builder().setPriority(Priority.PRIORITY_BALANCED_POWER_ACCURACY).setGranularity(Granularity.GRANULARITY_COARSE)
                        .setMaxUpdateAgeMillis(10 * 60_000L).setDurationMillis(WAIT).build()
                    answer({ stop.cancel() }) { google.getCurrentLocation(request, stop.token) }?.let { send(it) }
                }
                sources.forEach { source -> launch { ask(context, manager, source)?.let { send(it) } } }
            }.firstOrNull()
        } ?: withTimeoutOrNull(3000) { answer({}) { google.lastLocation } }
            ?: sources.firstNotNullOfOrNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }
        return found?.let { place(context, it.latitude, it.longitude) }
    }

    /** Waits for one of Google's answers. Null on a phone without its services. */
    private suspend fun answer(stop: () -> Unit, start: () -> Task<Location>): Location? = runCatching {
        suspendCancellableCoroutine<Location?> { wait ->
            wait.invokeOnCancellation { stop() }
            start().addOnCompleteListener { if (wait.isActive) wait.resume(if (it.isSuccessful) it.result else null) }
        }
    }.onFailure { if (it is CancellationException) throw it }.getOrNull()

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
