package com.avrvstudios.sunstrip.data

import kotlin.math.cos
import kotlin.math.hypot

/** A short list for the first version. The full offline place search replaces it. */
object Cities {
    val all = listOf(
        Place("Ahmedabad", 23.02, 72.57), Place("Amritsar", 31.63, 74.87), Place("Bengaluru", 12.97, 77.59), Place("Bhopal", 23.26, 77.41),
        Place("Bhubaneswar", 20.30, 85.82), Place("Chandigarh", 30.73, 76.78), Place("Chennai", 13.08, 80.27), Place("Coimbatore", 11.02, 76.96),
        Place("Dehradun", 30.32, 78.03), Place("Delhi", 28.61, 77.21), Place("Goa (Panaji)", 15.49, 73.83), Place("Guwahati", 26.14, 91.74),
        Place("Hyderabad", 17.39, 78.49), Place("Indore", 22.72, 75.86), Place("Jaipur", 26.91, 75.79), Place("Kochi", 9.97, 76.28),
        Place("Kolkata", 22.57, 88.36), Place("Kozhikode", 11.26, 75.78), Place("Lucknow", 26.85, 80.95), Place("Madurai", 9.93, 78.12),
        Place("Mangaluru", 12.91, 74.86), Place("Mumbai", 19.08, 72.88), Place("Mysuru", 12.30, 76.64), Place("Nagpur", 21.15, 79.09),
        Place("Patna", 25.59, 85.14), Place("Pune", 18.52, 73.86), Place("Raipur", 21.25, 81.63), Place("Ranchi", 23.34, 85.31),
        Place("Srinagar", 34.08, 74.80), Place("Surat", 21.17, 72.83), Place("Thiruvananthapuram", 8.52, 76.94), Place("Tirupati", 13.63, 79.42),
        Place("Vadodara", 22.31, 73.18), Place("Varanasi", 25.32, 82.97), Place("Vijayawada", 16.51, 80.65), Place("Visakhapatnam", 17.69, 83.22),
    )

    fun covered(lat: Double, lon: Double) = lat in 6.0..37.6 && lon in 68.0..97.6

    /** The nearest listed city within 40 km, so that naming a place needs no outside service. */
    fun nameNear(lat: Double, lon: Double): String? = all
        .map { it.name to hypot((it.lat - lat) * 111.2, (it.lon - lon) * 111.2 * cos(Math.toRadians(lat))) }
        .minBy { it.second }.takeIf { it.second <= 40 }?.first
}
