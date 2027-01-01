package io.github.wolvie1975.tvdash.data

import android.content.Context
import io.github.wolvie1975.tvdash.bridge.AlertInfo
import io.github.wolvie1975.tvdash.bridge.LeafChargeInfo
import io.github.wolvie1975.tvdash.bridge.PlaceInfo
import io.github.wolvie1975.tvdash.bridge.WeatherInfo
import io.github.wolvie1975.tvdash.bridge.fetchAlerts
import io.github.wolvie1975.tvdash.bridge.fetchLeafCharge
import io.github.wolvie1975.tvdash.bridge.fetchWeather
import io.github.wolvie1975.tvdash.bridge.geocodePlace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Shared store for weather, NWS alerts, and Leaf charging status across phone, under-TV, and TV. */
internal object InfoStore {
    private const val PREFS = "tvdash_info"
    private const val DEFAULT_LEAF_URL = "https://616home.tailbf31bc.ts.net/dashboard/"
    private const val KEY_LABEL = "place_label"
    private const val KEY_LAT = "place_lat"
    private const val KEY_LON = "place_lon"
    private const val KEY_TZ = "place_tz"
    private const val KEY_LEAF_URL = "leaf_url_v2"
    private const val KEY_ALARM_ON = "leaf_alarm_on"

    private val _placeLabel = MutableStateFlow("Chicago, IL")
    val placeLabel = _placeLabel.asStateFlow()

    private val _weather = MutableStateFlow<WeatherInfo?>(null)
    val weather = _weather.asStateFlow()

    private val _alerts = MutableStateFlow<List<AlertInfo>>(emptyList())
    val alerts = _alerts.asStateFlow()

    private val _leaf = MutableStateFlow<LeafChargeInfo?>(null)
    val leaf = _leaf.asStateFlow()

    private val _leafUrl = MutableStateFlow(DEFAULT_LEAF_URL)
    val leafUrl = _leafUrl.asStateFlow()

    private val _leafStatus = MutableStateFlow("Checking…")
    val leafStatus = _leafStatus.asStateFlow()

    private val _alarmOn = MutableStateFlow(false)
    val alarmOn = _alarmOn.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    private var lat: Double = 41.8781
    private var lon: Double = -87.6298
    private var tz: String = "America/Chicago"
    private var initialized = false

    /** The weather place's time zone, which the forecast's hours are in. */
    val placeZone: ZoneId
        get() = runCatching { ZoneId.of(tz) }.getOrDefault(ZoneId.systemDefault())

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _placeLabel.value = p.getString(KEY_LABEL, "Chicago, IL") ?: "Chicago, IL"
        lat = java.lang.Double.longBitsToDouble(p.getLong(KEY_LAT, java.lang.Double.doubleToRawLongBits(41.8781)))
        lon = java.lang.Double.longBitsToDouble(p.getLong(KEY_LON, java.lang.Double.doubleToRawLongBits(-87.6298)))
        tz = p.getString(KEY_TZ, "America/Chicago") ?: "America/Chicago"
        val savedLeaf = p.getString(KEY_LEAF_URL, null)
        _leafUrl.value = normalizeLeafUrl(savedLeaf)
        _alarmOn.value = p.getBoolean(KEY_ALARM_ON, false)
    }

    private fun normalizeLeafUrl(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return DEFAULT_LEAF_URL
        return trimmed.trimEnd('/') + "/"
    }

    fun setPlace(context: Context, place: PlaceInfo) {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        p.edit()
            .putString(KEY_LABEL, place.label)
            .putLong(KEY_LAT, java.lang.Double.doubleToRawLongBits(place.latitude))
            .putLong(KEY_LON, java.lang.Double.doubleToRawLongBits(place.longitude))
            .putString(KEY_TZ, place.timezone)
            .apply()
        _placeLabel.value = place.label
        lat = place.latitude
        lon = place.longitude
        tz = place.timezone
    }

    fun setLeafUrl(context: Context, url: String) {
        val normalized = normalizeLeafUrl(url)
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_LEAF_URL, normalized).apply()
        _leafUrl.value = normalized
    }

    fun toggleAlarm(context: Context) {
        val next = !_alarmOn.value
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ALARM_ON, next).apply()
        _alarmOn.value = next
    }

    suspend fun searchCity(query: String): List<PlaceInfo> = withContext(Dispatchers.IO) {
        val raw = query.trim()
        if (raw.isEmpty()) return@withContext emptyList()
        // Open-Meteo geocoding returns no matches when given "City, ST" with a comma/state.
        val parts = raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val cityOnly = parts.firstOrNull() ?: raw
        val qualifier = parts.getOrNull(1)?.lowercase(Locale.US)
        val results = runCatching { geocodePlace(cityOnly) }.getOrNull()
            ?: runCatching { geocodePlace(raw) }.getOrDefault(emptyList())
        if (qualifier.isNullOrBlank()) results
        else results.sortedByDescending { it.label.lowercase(Locale.US).contains(qualifier) }
    }

    suspend fun refresh() {
        _busy.value = true
        _error.value = null
        val (w, a, lResult) = withContext(Dispatchers.IO) {
            val wRes = runCatching { fetchWeather(lat, lon, tz) }.getOrNull()
            val aRes = runCatching { fetchAlerts(lat, lon, "") }.getOrDefault(emptyList())
            val url = _leafUrl.value
            val lRes = if (url.isNotBlank()) runCatching { fetchLeafCharge(url) } else null
            Triple(wRes, aRes, lRes)
        }
        if (w != null) _weather.value = w else if (_weather.value == null) _error.value = "Weather unavailable"
        _alerts.value = a
        if (lResult != null) {
            lResult.onSuccess { info ->
                _leaf.value = info
                _leafStatus.value = if (info.charging) {
                    "Connected · ${info.startPct}% charging"
                } else {
                    "Connected · not charging (target ${info.targetPct}%)"
                }
            }.onFailure { rustErr ->
                val fallback = withContext(Dispatchers.IO) {
                    fetchLeafFallback("${_leafUrl.value.trimEnd('/')}/api/snapshot")
                }
                fallback.onSuccess { info ->
                    _leaf.value = info
                    _leafStatus.value = if (info.charging) {
                        "Connected · ${info.startPct}% charging"
                    } else {
                        "Connected · not charging (target ${info.targetPct}%)"
                    }
                }.onFailure { ex ->
                    _leafStatus.value = "Error (${ex.message ?: ex.javaClass.simpleName} · ${rustErr.javaClass.simpleName})"
                }
            }
        } else {
            _leafStatus.value = "Not configured"
        }
        _busy.value = false
    }

    private fun fetchLeafFallback(snapUrl: String): Result<LeafChargeInfo> = runCatching {
        val conn = java.net.URL(snapUrl).openConnection() as java.net.HttpURLConnection
        conn.connectTimeout = 8000
        conn.readTimeout = 8000
        conn.setRequestProperty("Accept", "application/json")
        val code = conn.responseCode
        if (code !in 200..299) {
            val errBody = runCatching { conn.errorStream?.bufferedReader()?.readText()?.take(80) }.getOrNull().orEmpty()
            conn.disconnect()
            error("HTTP $code $errBody".trim())
        }
        val text = conn.inputStream.bufferedReader().use { it.readText() }
        conn.disconnect()
        val root = org.json.JSONObject(text)
        val charge = root.getJSONObject("charge")
        val targetPct = charge.optInt("target_pct", 85).toUByte()
        val session = charge.optJSONObject("session")
        if (session != null) {
            val stopIso = session.optString("stop_at", "")
            val stopEpoch = runCatching { Instant.parse(stopIso).epochSecond }.getOrDefault(0L)
            LeafChargeInfo(
                targetPct = targetPct,
                charging = true,
                startPct = session.optInt("start_pct", 0).toUByte(),
                minutesLeft = session.optLong("minutes", 0L),
                stopAtEpochSecs = stopEpoch,
                bandLabel = session.optString("band", "normal")
            )
        } else {
            LeafChargeInfo(
                targetPct = targetPct,
                charging = false,
                startPct = 0u,
                minutesLeft = 0L,
                stopAtEpochSecs = 0L,
                bandLabel = ""
            )
        }
    }

    fun shortWeatherText(): String {
        val w = _weather.value ?: return ""
        return "${w.temperature.roundToInt()}° ${w.condition.lowercase(Locale.US)}"
    }

    fun shortLeafText(): String {
        val l = _leaf.value ?: return ""
        return if (l.charging) "Leaf ${l.startPct}%" else ""
    }

    fun formatStopTime(epochSecs: Long): String {
        if (epochSecs <= 0L) return ""
        val fmt = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
        return Instant.ofEpochSecond(epochSecs).atZone(ZoneId.systemDefault()).format(fmt)
    }

    fun formatDayName(dateIso: String): String = runCatching {
        val d = LocalDate.parse(dateIso)
        when (d) {
            LocalDate.now() -> "Today"
            LocalDate.now().plusDays(1) -> "Tomorrow"
            else -> d.format(DateTimeFormatter.ofPattern("EEE", Locale.US))
        }
    }.getOrDefault(dateIso)
}
