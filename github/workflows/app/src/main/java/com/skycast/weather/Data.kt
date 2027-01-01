package com.skycast.weather

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale

data class Place(val name: String, val lat: Double, val lon: Double, val gps: Boolean = false) {
    val key get() = if (gps) "gps" else "%.4f,%.4f".format(Locale.US, lat, lon)
    fun json(): JSONObject = JSONObject().put("n", name).put("a", lat).put("o", lon).put("g", gps)
    companion object {
        fun from(j: JSONObject) = Place(j.getString("n"), j.getDouble("a"), j.getDouble("o"), j.optBoolean("g"))
    }
}
data class Hour(val time: String, val temp: Double, val rain: Int, val code: Int, val day: Boolean)
data class Day(val date: String, val code: Int, val hi: Double, val lo: Double, val rise: String,
               val set: String, val uv: Double, val rain: Int, val mm: Double, val gust: Double)
data class Weather(val temp: Double, val feels: Double, val humidity: Int, val wind: Double, val dir: Int,
                   val gust: Double, val pressure: Double, val visibility: Double, val uv: Double,
                   val code: Int, val isDay: Boolean, val local: String, val hours: List<Hour>,
                   val days: List<Day>, val fetched: Long)
data class Alert(val id: String, val text: String)

fun parse(raw: String, at: Long): Weather {
    val j = JSONObject(raw)
    val c = j.getJSONObject("current")
    val h = j.getJSONObject("hourly")
    val d = j.getJSONObject("daily")
    fun JSONObject.num(k: String, i: Int) = getJSONArray(k).optDouble(i, 0.0)
    fun JSONObject.int(k: String, i: Int) = getJSONArray(k).optInt(i, 0)
    fun JSONObject.str(k: String, i: Int) = getJSONArray(k).optString(i)
    val local = LocalDateTime.now(ZoneOffset.ofTotalSeconds(j.getInt("utc_offset_seconds"))).toString().take(16)
    val hours = (0 until h.getJSONArray("time").length())
        .filter { h.str("time", it) >= local.take(13) + ":00" }.take(48).map {
            Hour(h.str("time", it), h.num("temperature_2m", it), h.int("precipitation_probability", it),
                h.int("weather_code", it), h.int("is_day", it) == 1)
        }
    val days = (0 until d.getJSONArray("time").length())
        .filter { d.str("time", it) >= local.take(10) }.map {
            Day(d.str("time", it), d.int("weather_code", it), d.num("temperature_2m_max", it),
                d.num("temperature_2m_min", it), d.str("sunrise", it), d.str("sunset", it),
                d.num("uv_index_max", it), d.int("precipitation_probability_max", it),
                d.num("precipitation_sum", it), d.num("wind_gusts_10m_max", it))
        }
    require(hours.isNotEmpty() && days.isNotEmpty())
    return Weather(c.getDouble("temperature_2m"), c.getDouble("apparent_temperature"),
        c.optInt("relative_humidity_2m"), c.optDouble("wind_speed_10m", 0.0), c.optInt("wind_direction_10m"),
        c.optDouble("wind_gusts_10m", 0.0), c.optDouble("pressure_msl", 0.0), c.optDouble("visibility", 0.0),
        c.optDouble("uv_index", 0.0), c.optInt("weather_code"), c.optInt("is_day") == 1, local, hours, days, at)
}

fun alerts(w: Weather): List<Alert> = w.days.take(2).flatMapIndexed { i, d ->
    val day = if (i == 0) "today" else "tomorrow"
    buildList<Alert> {
        fun warn(type: String, text: String) = add(Alert("${d.date}:$type", "$text $day"))
        if (d.code >= 95) warn("storm", "Thunderstorms")
        if (d.gust >= 45) warn("wind", "Gusts up to ${d.gust.toInt()} mph")
        if (d.mm >= 25) warn("rain", "Heavy rain (${d.mm.toInt()} mm)")
        if (d.code in listOf(73, 75, 86)) warn("snow", "Heavy snow")
        if (d.code in listOf(56, 57, 66, 67)) warn("ice", "Freezing rain and ice")
        if (d.hi >= 30) warn("heat", "Extreme heat")
        if (d.lo <= -5) warn("frost", "Severe frost")
    }
}

class Store(c: Context) {
    private val p = c.getSharedPreferences("skycast", 0)
    var places: List<Place>
        get() = JSONArray(p.getString("places", "[]")).let { a -> List(a.length()) { Place.from(a.getJSONObject(it)) } }
        set(v) = p.edit().putString("places", JSONArray(v.map { it.json() }).toString()).apply()
    var gps: Place?
        get() = p.getString("gps", null)?.let { Place.from(JSONObject(it)) }
        set(v) = p.edit().putString("gps", v?.json()?.toString()).apply()
    val all get() = listOfNotNull(gps) + places
    var selected: String
        get() = p.getString("sel", "") ?: ""
        set(v) = p.edit().putString("sel", v).apply()
    var fahrenheit: Boolean
        get() = p.getBoolean("f", false)
        set(v) = p.edit().putBoolean("f", v).apply()
    var theme: Int
        get() = p.getInt("theme", 0)
        set(v) = p.edit().putInt("theme", v).apply()
    fun cache(key: String): Weather? = p.getString("w_$key", null)?.let {
        runCatching { parse(it, p.getLong("t_$key", 0)) }.getOrNull()
    }
    fun save(key: String, raw: String) =
        p.edit().putString("w_$key", raw).putLong("t_$key", System.currentTimeMillis()).apply()
    fun once(id: String): Boolean {
        val sent = p.getStringSet("sent", emptySet()).orEmpty()
        if (id in sent) return false
        p.edit().putStringSet("sent", if (sent.size > 100) setOf(id) else sent + id).apply()
        return true
    }
}

object Api {
    private suspend fun get(url: String) = withContext(Dispatchers.IO) {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10000
        c.readTimeout = 10000
        try { c.inputStream.bufferedReader().readText() } finally { c.disconnect() }
    }
    suspend fun forecast(p: Place) = get(
        "https://api.open-meteo.com/v1/forecast?latitude=${p.lat}&longitude=${p.lon}" +
        "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,weather_code,pressure_msl," +
        "wind_speed_10m,wind_direction_10m,wind_gusts_10m,visibility,uv_index" +
        "&hourly=temperature_2m,precipitation_probability,weather_code,is_day" +
        "&daily=weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset,uv_index_max," +
        "precipitation_probability_max,precipitation_sum,wind_gusts_10m_max" +
        "&timezone=auto&forecast_days=14&wind_speed_unit=mph")
    suspend fun search(q: String): List<Place> {
        val r = JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?count=10&name=" +
            URLEncoder.encode(q, "UTF-8"))).optJSONArray("results") ?: return emptyList()
        return List(r.length()) { i ->
            val o = r.getJSONObject(i)
            val name = listOf(o.getString("name"), o.optString("admin1"), o.optString("country_code"))
                .filter { it.isNotBlank() }.joinToString(", ")
            Place(name, o.getDouble("latitude"), o.getDouble("longitude"))
        }
    }
}

suspend fun refresh(s: Store, p: Place): Weather {
    val raw = Api.forecast(p)
    val w = parse(raw, System.currentTimeMillis())
    s.save(p.key, raw)
    return w
}
