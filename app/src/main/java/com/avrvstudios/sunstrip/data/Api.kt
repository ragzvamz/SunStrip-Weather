package com.avrvstudios.sunstrip.data

import android.util.Log
import com.avrvstudios.sunstrip.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

object Api {
    class Failure(val outcome: Outcome) : Exception()

    /** Only the area leaves the phone: about 11 km across, never the saved place itself. */
    fun address(place: Place, base: String, now: Long): String {
        fun area(v: Double) = String.format(Locale.ROOT, "%.1f", (v * 10).roundToInt() / 10.0)
        return "$base/v1/weather?lat=${area(place.lat)}&lon=${area(place.lon)}&offset=${TimeZone.getDefault().getOffset(now * 1000) / 60000}"
    }

    suspend fun fetch(place: Place, now: Long, base: String = BuildConfig.SERVER): String = withContext(Dispatchers.IO) {
        val c = try { URL(address(place, base, now)).openConnection() as HttpURLConnection } catch (e: IOException) { throw Failure(Outcome.OFFLINE) }
        try {
            c.connectTimeout = 4000
            c.readTimeout = 5500
            c.useCaches = false
            when (c.responseCode) {
                200 -> c.inputStream.bufferedReader().use { it.readText() }
                404 -> throw Failure(Outcome.REGION)
                else -> throw Failure(Outcome.SERVER)
            }
        } catch (e: java.net.SocketTimeoutException) { throw Failure(Outcome.SERVER) }
        catch (e: IOException) { Log.w("SunStrip", "No connection: $e"); throw Failure(Outcome.OFFLINE) }
        finally { c.disconnect() }
    }
}
