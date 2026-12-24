package com.avrvstudios.sunstrip.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Normalizer
import kotlin.math.cos
import kotlin.math.hypot

/** Indian towns above 1,000 people and the areas inside cities, stored in the app. Searching needs no internet. */
object Places {
    val LANGUAGES = listOf("hi", "te", "kn", "ta", "ml")
    class Town(val place: Place, val state: String, val people: Int, val keys: List<String>)

    @Volatile private var towns: List<Town>? = null

    fun covered(lat: Double, lon: Double) = lat in 6.0..37.6 && lon in 68.0..97.6

    @Volatile private var areas: List<Town>? = null

    /** Areas come from OpenStreetMap, each with the city around it. */
    private suspend fun loadAreas(context: Context): List<Town> = areas ?: load(context).let { all ->
        withContext(Dispatchers.IO) {
            val cities = all.filter { it.people >= 100_000 }.associateBy { it.place.name + "|" + it.state }
            context.assets.open("areas.tsv").bufferedReader().useLines { lines -> lines.map { area(it, cities) }.toList() }.also { areas = it }
        }
    }

    fun area(line: String, cities: Map<String, Town>): Town {
        val f = line.split('\t')
        val names = f.subList(1, 6)
        return Town(Place(f[0], f[8].toDouble(), f[9].toDouble(), names, f[6], cities[f[6] + "|" + f[7]]?.place?.names ?: emptyList()), f[7], 0, (listOf(f[0]) + names).filter { it.isNotEmpty() }.map(::key))
    }

    /** The areas inside a city, by name. Empty for small towns. */
    suspend fun areasOf(context: Context, city: Town): List<Town> = if (city.people < 100_000) emptyList() else loadAreas(context).filter { it.place.city == city.place.name && it.state == city.state }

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

    /** Names that start with the words typed come first: larger towns, then areas, then small towns. */
    suspend fun search(context: Context, typed: String, most: Int = 40): List<Town> {
        val k = key(typed)
        val towns = load(context)
        if (k.isEmpty()) return towns.take(most)
        val areas = loadAreas(context)
        fun starts(t: Town) = t.keys.any { it.startsWith(k) }
        return withContext(Dispatchers.Default) {
            val all = towns.asSequence() + areas.asSequence()
            (towns.asSequence().filter { it.people >= 100_000 && starts(it) } + areas.asSequence().filter(::starts) + towns.asSequence().filter { it.people < 100_000 && starts(it) } +
                all.filter { t -> !starts(t) && t.keys.any { k in it } }).take(most).toList()
        }
    }

    /** The name to show for a position: an area within 2 km, a city within 25 km, or the nearest town within 15 km. */
    suspend fun near(context: Context, lat: Double, lon: Double): Town? {
        fun away(t: Town) = hypot((t.place.lat - lat) * 111.2, (t.place.lon - lon) * 111.2 * cos(Math.toRadians(lat)))
        loadAreas(context).map { it to away(it) }.minByOrNull { it.second }?.takeIf { it.second <= 2 }?.let { return it.first }
        val all = load(context).map { it to away(it) }
        return all.filter { it.first.people >= 500_000 && it.second <= 25 }.minByOrNull { it.second }?.first
            ?: all.minByOrNull { it.second }?.takeIf { it.second <= 15 }?.first
    }
}
