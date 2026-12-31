package io.github.wolvie1975.tvdash.data

import androidx.annotation.DrawableRes
import io.github.wolvie1975.tvdash.R

internal data class WeatherGlyphInfo(
    @param:DrawableRes val drawableRes: Int,
    val shortLabel: String
)

/** Maps Rust `weather::weather_glyph` ids to Android vector drawables and short labels (spec 11.3). */
internal object WeatherIcons {
    fun resolve(glyph: String?): WeatherGlyphInfo = when (glyph) {
        "clear-day" -> WeatherGlyphInfo(R.drawable.ic_weather_clear_day, "clear")
        "clear-night" -> WeatherGlyphInfo(R.drawable.ic_weather_clear_night, "clear")
        "partly-day" -> WeatherGlyphInfo(R.drawable.ic_weather_partly_day, "partly cloudy")
        "partly-night" -> WeatherGlyphInfo(R.drawable.ic_weather_partly_night, "partly cloudy")
        "cloud" -> WeatherGlyphInfo(R.drawable.ic_weather_cloud, "cloudy")
        "fog" -> WeatherGlyphInfo(R.drawable.ic_weather_fog, "fog")
        "drizzle" -> WeatherGlyphInfo(R.drawable.ic_weather_drizzle, "drizzle")
        "rain" -> WeatherGlyphInfo(R.drawable.ic_weather_rain, "rain")
        "sleet" -> WeatherGlyphInfo(R.drawable.ic_weather_sleet, "freezing rain")
        "snow" -> WeatherGlyphInfo(R.drawable.ic_weather_snow, "snow")
        "storm" -> WeatherGlyphInfo(R.drawable.ic_weather_storm, "storm")
        else -> WeatherGlyphInfo(R.drawable.ic_weather_cloud, "cloudy")
    }

    @DrawableRes
    fun drawableOrNull(glyph: String?): Int? = when (glyph) {
        "clear-day" -> R.drawable.ic_weather_clear_day
        "clear-night" -> R.drawable.ic_weather_clear_night
        "partly-day" -> R.drawable.ic_weather_partly_day
        "partly-night" -> R.drawable.ic_weather_partly_night
        "cloud" -> R.drawable.ic_weather_cloud
        "fog" -> R.drawable.ic_weather_fog
        "drizzle" -> R.drawable.ic_weather_drizzle
        "rain" -> R.drawable.ic_weather_rain
        "sleet" -> R.drawable.ic_weather_sleet
        "snow" -> R.drawable.ic_weather_snow
        "storm" -> R.drawable.ic_weather_storm
        else -> null
    }

    fun shortLabel(glyph: String?): String = resolve(glyph).shortLabel
}
