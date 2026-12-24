package com.avrvstudios.sunstrip.widget

import androidx.compose.ui.graphics.Color
import androidx.glance.color.ColorProvider
import androidx.glance.unit.ColorProvider
import com.avrvstudios.sunstrip.R

enum class Appearance { SYSTEM, LIGHT, DARK }

private class Inks(val ink: Long, val soft: Long, val rain: Long)

private val DAY = Inks(0xFF14183A, 0xFF343A66, 0xFF0B3F9E)
private val NIGHT = Inks(0xFFF4F5FF, 0xFFCFD3F5, 0xFFA9CBFF)

enum class Style(private val auto: Int, private val light: Int, private val dark: Int, private val byDay: Inks, private val byNight: Inks, /** Minimal and Flat drop glows and shading. */ val plain: Boolean) {
    GLASS(R.drawable.bg_glass, R.drawable.bg_glass_day, R.drawable.bg_glass_night, DAY, NIGHT, false),
    MATERIAL(R.drawable.bg_material, R.drawable.bg_material_day, R.drawable.bg_material_night, Inks(0xFF1B1B21, 0xFF45464F, 0xFF0B4A8F), Inks(0xFFE8E6EF, 0xFFCAC8D4, 0xFFA8CBFF), false),
    SOFT(R.drawable.bg_soft, R.drawable.bg_soft_day, R.drawable.bg_soft_night, Inks(0xFF2A3042, 0xFF505A73, 0xFF1C56A8), Inks(0xFFE9ECF5, 0xFFB9C1D4, 0xFF9CC4F5), false),
    MINIMAL(R.drawable.bg_minimal, R.drawable.bg_minimal_day, R.drawable.bg_minimal_night, Inks(0xFF111318, 0xFF565B66, 0xFF0B57B0), Inks(0xFFF5F6F8, 0xFFA9AFBA, 0xFF8FBEFF), true),
    FLAT(R.drawable.bg_flat, R.drawable.bg_flat_day, R.drawable.bg_flat_night, Inks(0xFF0F2547, 0xFF2D4A78, 0xFF0A3D91), Inks(0xFFF2F7FF, 0xFFBFD3F2, 0xFFA5CBFF), true);

    fun background(a: Appearance) = when (a) { Appearance.SYSTEM -> auto; Appearance.LIGHT -> light; Appearance.DARK -> dark }

    private fun color(a: Appearance, day: Long, night: Long): ColorProvider = ColorProvider(
        day = Color(if (a == Appearance.DARK) night else day), night = Color(if (a == Appearance.LIGHT) day else night),
    )
    fun ink(a: Appearance) = color(a, byDay.ink, byNight.ink)
    fun soft(a: Appearance) = color(a, byDay.soft, byNight.soft)
    fun rain(a: Appearance) = color(a, byDay.rain, byNight.rain)
}
