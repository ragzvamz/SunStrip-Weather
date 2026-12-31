package com.avrvstudios.sunstrip

/** A reply in the live server's own form. */
fun sample(now: Long, temp: Double = 23.0, kind: String = "measured", condition: String = "partly_cloudy", rain: String = """{"expected":false,"now":false,"startsAt":null,"chance":null}""", air: String = """{"pm25":31.9,"at":$now,"estimated":false,"main":"PM10","station":{"name":"BTM Layout, Bengaluru","km":6},"india":{"value":84,"rating":"satisfactory"}}"""): String {
    val h0 = now / 3600 * 3600
    val names = listOf("clear", "partly_cloudy", "cloudy", "light_rain", "thunder", "fog")
    val hours = (0 until 24).joinToString(",") { """{"t":${h0 + it * 3600},"temp":${24 + it % 5}.4,"condition":"${names[it % 6]}","chance":${it * 4}}""" }
    val days = (0 until 7).joinToString(",") { """{"date":"2026-12-${24 + it}","high":${26 + it}.7,"low":${15 + it}.3,"condition":"${names[(it + 1) % 6]}"}""" }
    return """{"v":1,"area":"130_776","generatedAt":$now,"now":{"temp":$temp,"kind":"$kind","at":${now - 900},"station":${if (kind == "measured") """{"id":"VOBG","km":9}""" else "null"},"condition":"$condition","humidity":65,"wind":11.1},"rain":$rain,"air":$air,"hours":[$hours],"days":[$days],"forecast":{"source":"met","fetchedAt":$now},"credits":[{"name":"MET Norway","url":"https://api.met.no/"}]}"""
}
