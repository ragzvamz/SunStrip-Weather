package com.avrvstudios.sunstrip.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Normalizer
import kotlin.math.cos
import kotlin.math.hypot

/** Indian towns above 1,000 people, stored in the app. Searching needs no internet. */
object Places {
    val LANGUAGES = listOf("hi", "te", "kn", "ta", "ml")
    class Town(val place: Place, val state: String, val people: Int, val keys: List<String>)

    @Volatile private var towns: List<Town>? = null

    fun covered(lat: Double, lon: Double) = lat in 6.0..37.6 && lon in 68.0..97.6

    private suspend fun load(context: Context): List<Town> = towns ?: withContext(Dispatchers.IO) {
        context.assets.open("places.tsv").bufferedReader().useLines { lines -> lines.map(::parse).toList() }.also { towns = it }
    }

    fun parse(line: String): Town {
        val f = line.split('\t')
        val names = f.subList(1, 6)
        val keys = (listOf(f[0]) + names + f[10].split('|')).filter { it.isNotEmpty() }.map(::key)
        return Town(Place(f[0], f[7].toDouble(), f[8].toDouble(), names), f[6], f[9].toInt(), keys)
    }

    /** Ignores capitals, accents, spaces and the invisible joiners that Indian keyboards add. */
    fun key(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFKC).lowercase().filter { it.isLetterOrDigit() || Character.getType(it).let { t -> t == Character.NON_SPACING_MARK.toInt() || t == Character.COMBINING_SPACING_MARK.toInt() } }

    /** Names that start with the words typed come first, larger towns before smaller. */
    suspend fun search(context: Context, typed: String, most: Int = 40): List<Town> {
        val k = key(typed)
        val all = load(context)
        if (k.isEmpty()) return all.take(most)
        return withContext(Dispatchers.Default) {
            (all.asSequence().filter { t -> t.keys.any { it.startsWith(k) } } + all.asSequence().filter { t -> t.keys.none { it.startsWith(k) } && t.keys.any { k in it } }).take(most).toList()
        }
    }

    /** The name to show for a position: a city within 25 km, or else the nearest town within 15 km. */
    suspend fun near(context: Context, lat: Double, lon: Double): Town? {
        val all = load(context).map { it to hypot((it.place.lat - lat) * 111.2, (it.place.lon - lon) * 111.2 * cos(Math.toRadians(lat))) }
        return all.filter { it.first.people >= 500_000 && it.second <= 25 }.minByOrNull { it.second }?.first
            ?: all.minByOrNull { it.second }?.takeIf { it.second <= 15 }?.first
    }
}
