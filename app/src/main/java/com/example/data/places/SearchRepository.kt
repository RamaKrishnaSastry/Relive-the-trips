package com.example.data.places

import android.content.Context
import android.location.Geocoder
import android.os.Build
import android.util.Log
import android.util.LruCache
import com.example.data.network.NetworkResult
import com.example.data.repository.TempleRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

enum class SearchResultType {
    SAVED, TEMPLE, LANDMARK, CITY, OTHER
}

data class UnifiedSearchResult(
    val id: String,
    val name: String,
    val displayName: String,
    val latitude: Double,
    val longitude: Double,
    val type: SearchResultType,
    val cityState: String? = null,
    val country: String? = null,
    val distanceKm: Double? = null,
    val source: String
)

data class DiscoveredPlace(
    val id: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val religion: String?,
    val denomination: String?,
    val address: String? = null
)

class SearchRepository(
    private val context: Context,
    private val templeRepository: TempleRepository
) {
    private val TAG = "SearchRepository"
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val searchCache = LruCache<String, List<UnifiedSearchResult>>(100)
    private val reverseGeocodeCache = LruCache<String, String>(200)
    private val overpassCache = LruCache<String, List<DiscoveredPlace>>(40)

    private val nominatimMutex = Mutex()
    private val overpassMutex = Mutex()
    private var lastNominatimTime = 0L
    private var lastOverpassTime = 0L

    private val coordRegex = Regex("""^\s*(-?\d{1,2}(?:\.\d+)?)\s*[,;\s]\s*(-?\d{1,3}(?:\.\d+)?)\s*$""")
    private val templeKeywords = setOf(
        "temple", "mandir", "kovil", "koil", "koyil", "shrine", "devalaya",
        "matha", "mutt", "kshetra", "ashram", "gurdwara", "church", "mosque", "masjid"
    )

    private fun JSONObject.optNonBlank(vararg keys: String): String? {
        for (key in keys) {
            if (has(key) && !isNull(key)) {
                val value = optString(key, "").trim()
                if (value.isNotEmpty() && !value.equals("null", ignoreCase = true)) {
                    return value
                }
            }
        }
        return null
    }

    private fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2) * sin(dLon / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return r * c
    }

    private fun normalizePhonetic(input: String): String {
        return input.lowercase(Locale.US)
            .replace(Regex("\\b(shree|shri|sree|sri)\\b"), "sri")
            .replace("ee", "i")
            .replace("oo", "u")
            .replace("aa", "a")
            .replace("sh", "s")
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun matchesTokens(rawHaystack: String, rawTokens: List<String>, phoneticTokens: List<String>): Boolean {
        val lowerHaystack = rawHaystack.lowercase(Locale.US)
        if (rawTokens.all { lowerHaystack.contains(it) }) return true
        val normHaystack = normalizePhonetic(rawHaystack)
        return phoneticTokens.isNotEmpty() && phoneticTokens.all { normHaystack.contains(it) }
    }

    private fun parseCoordinates(query: String): Pair<Double, Double>? {
        val match = coordRegex.matchEntire(query) ?: return null
        val lat = match.groupValues[1].toDoubleOrNull() ?: return null
        val lon = match.groupValues[2].toDoubleOrNull() ?: return null
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        return lat to lon
    }

    private fun scoreResult(
        result: UnifiedSearchResult,
        rawQuery: String,
        rawTokens: List<String>
    ): Double {
        val normQuery = rawQuery.lowercase(Locale.US).trim()
        val normName = result.name.lowercase(Locale.US).trim()
        val phoneticQuery = normalizePhonetic(rawQuery)
        val phoneticName = normalizePhonetic(result.name)

        var score = 0.0

        // Exact & prefix matching on primary name
        when {
            normName == normQuery || (phoneticQuery.isNotEmpty() && phoneticName == phoneticQuery) -> score += 1200.0
            normName.startsWith(normQuery) || (phoneticQuery.isNotEmpty() && phoneticName.startsWith(phoneticQuery)) -> score += 750.0
            normName.split(Regex("\\s+")).any { it.startsWith(normQuery) } -> score += 520.0
            rawTokens.isNotEmpty() && rawTokens.all { normName.contains(it) } -> score += 380.0
            phoneticQuery.isNotEmpty() && phoneticName.contains(phoneticQuery) -> score += 300.0
            else -> score += 100.0
        }

        // Source & type relevance
        score += when (result.type) {
            SearchResultType.SAVED -> 260.0
            SearchResultType.TEMPLE -> 190.0
            SearchResultType.CITY -> if (normName == normQuery || normName.startsWith(normQuery)) 150.0 else 70.0
            SearchResultType.LANDMARK -> 60.0
            SearchResultType.OTHER -> 30.0
        }

        if (result.source == "coordinates") score += 2000.0

        // Proximity boost (smoother falloff so local temples win over distant noisy matches)
        result.distanceKm?.let { km ->
            score += 220.0 / (1.0 + km / 35.0)
        }

        return score
    }

    private fun deduplicateAndRank(
        results: List<UnifiedSearchResult>,
        rawQuery: String,
        rawTokens: List<String>
    ): List<UnifiedSearchResult> {
        val deduplicated = results.distinctBy { res ->
            val rLat = (res.latitude * 1000.0).roundToLong()
            val rLng = (res.longitude * 1000.0).roundToLong()
            val cleanName = res.name.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
            "${cleanName}_${rLat}_${rLng}"
        }

        return deduplicated
            .sortedByDescending { scoreResult(it, rawQuery, rawTokens) }
            .take(15)
    }

    suspend fun getQuickSuggestions(
        mapLat: Double?,
        mapLon: Double?,
        ownerId: String
    ): List<UnifiedSearchResult> = withContext(Dispatchers.IO) {
        val list = mutableListOf<UnifiedSearchResult>()
        try {
            val savedPlaces = templeRepository.getAllPlaces(ownerId).first()
            savedPlaces.forEach { place ->
                val dist = if (mapLat != null && mapLon != null) {
                    haversineKm(mapLat, mapLon, place.latitude, place.longitude)
                } else null
                list.add(
                    UnifiedSearchResult(
                        id = place.id,
                        name = place.name,
                        displayName = place.name,
                        latitude = place.latitude,
                        longitude = place.longitude,
                        type = SearchResultType.SAVED,
                        distanceKm = dist,
                        source = "local_db"
                    )
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error loading quick saved suggestions", e)
        }

        val sortedSaved = if (mapLat != null && mapLon != null) {
            list.sortedBy { it.distanceKm ?: Double.MAX_VALUE }.take(4)
        } else {
            list.take(4)
        }

        val catalogTemples = TemplePlacesCatalog.FAMOUS_TEMPLES.map { temple ->
            val dist = if (mapLat != null && mapLon != null) {
                haversineKm(mapLat, mapLon, temple.latitude, temple.longitude)
            } else null
            UnifiedSearchResult(
                id = "catalog_${temple.name}_${temple.latitude}",
                name = temple.name,
                displayName = "${temple.name} (${temple.cityState})",
                latitude = temple.latitude,
                longitude = temple.longitude,
                type = SearchResultType.TEMPLE,
                cityState = temple.cityState,
                distanceKm = dist,
                source = "catalog"
            )
        }.let { items ->
            if (mapLat != null && mapLon != null) {
                items.sortedBy { it.distanceKm ?: Double.MAX_VALUE }.take(6)
            } else {
                items.take(6)
            }
        }

        (sortedSaved + catalogTemples).distinctBy { it.name.lowercase(Locale.US).trim() }
    }

    suspend fun searchLocalImmediate(
        query: String,
        mapLat: Double?,
        mapLon: Double?,
        ownerId: String,
        discoveredPlaces: List<DiscoveredPlace> = emptyList()
    ): List<UnifiedSearchResult> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return@withContext emptyList()

        val rawTokens = trimmed.lowercase(Locale.US).split(Regex("\\s+")).filter { it.isNotBlank() }
        val phoneticTokens = normalizePhonetic(trimmed).split(Regex("\\s+")).filter { it.isNotBlank() }
        val results = collectLocalMatches(trimmed, rawTokens, phoneticTokens, mapLat, mapLon, ownerId, discoveredPlaces)
        deduplicateAndRank(results, trimmed, rawTokens)
    }

    private suspend fun collectLocalMatches(
        trimmed: String,
        rawTokens: List<String>,
        phoneticTokens: List<String>,
        mapLat: Double?,
        mapLon: Double?,
        ownerId: String,
        discoveredPlaces: List<DiscoveredPlace>
    ): MutableList<UnifiedSearchResult> {
        val results = mutableListOf<UnifiedSearchResult>()

        // 0. Direct latitude, longitude coordinate lookup
        parseCoordinates(trimmed)?.let { (lat, lon) ->
            results.add(
                UnifiedSearchResult(
                    id = "coord_${lat}_$lon",
                    name = "%.5f, %.5f".format(Locale.US, lat, lon),
                    displayName = "Map Coordinates",
                    latitude = lat,
                    longitude = lon,
                    type = SearchResultType.OTHER,
                    cityState = "Jump to coordinates",
                    distanceKm = if (mapLat != null && mapLon != null) haversineKm(mapLat, mapLon, lat, lon) else null,
                    source = "coordinates"
                )
            )
        }

        // 1. Saved Places
        try {
            val savedPlaces = templeRepository.getAllPlaces(ownerId).first()
            savedPlaces.forEach { place ->
                if (matchesTokens(place.name, rawTokens, phoneticTokens)) {
                    val dist = if (mapLat != null && mapLon != null) {
                        haversineKm(mapLat, mapLon, place.latitude, place.longitude)
                    } else null
                    results.add(
                        UnifiedSearchResult(
                            id = place.id,
                            name = place.name,
                            displayName = place.name,
                            latitude = place.latitude,
                            longitude = place.longitude,
                            type = SearchResultType.SAVED,
                            distanceKm = dist,
                            source = "local_db"
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching saved places", e)
        }

        // 2. Expanded Temple Catalog (with aliases + deity + city + architecture)
        try {
            TemplePlacesCatalog.FAMOUS_TEMPLES.forEach { temple ->
                val haystack = "${temple.name} ${temple.cityState} ${temple.deity} ${temple.architecture} ${temple.aliases.joinToString(" ")}"
                if (matchesTokens(haystack, rawTokens, phoneticTokens)) {
                    val dist = if (mapLat != null && mapLon != null) {
                        haversineKm(mapLat, mapLon, temple.latitude, temple.longitude)
                    } else null
                    results.add(
                        UnifiedSearchResult(
                            id = "catalog_${temple.name}_${temple.latitude}",
                            name = temple.name,
                            displayName = "${temple.name}, ${temple.cityState}",
                            latitude = temple.latitude,
                            longitude = temple.longitude,
                            type = SearchResultType.TEMPLE,
                            cityState = temple.cityState,
                            distanceKm = dist,
                            source = "catalog"
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error searching catalog", e)
        }

        // 3. Discovered Overpass places currently loaded on map
        discoveredPlaces.forEach { dp ->
            val haystack = "${dp.name} ${dp.religion ?: ""} ${dp.denomination ?: ""} ${dp.address ?: ""}"
            if (matchesTokens(haystack, rawTokens, phoneticTokens)) {
                val dist = if (mapLat != null && mapLon != null) {
                    haversineKm(mapLat, mapLon, dp.latitude, dp.longitude)
                } else null
                results.add(
                    UnifiedSearchResult(
                        id = dp.id,
                        name = dp.name,
                        displayName = dp.address ?: dp.name,
                        latitude = dp.latitude,
                        longitude = dp.longitude,
                        type = SearchResultType.TEMPLE,
                        cityState = dp.address,
                        distanceKm = dist,
                        source = "overpass_cached"
                    )
                )
            }
        }

        return results
    }

    suspend fun reverseGeocode(lat: Double, lon: Double): String = withContext(Dispatchers.IO) {
        val cacheKey = "%.4f,%.4f".format(Locale.US, lat, lon)
        reverseGeocodeCache.get(cacheKey)?.let { return@withContext it }

        awaitNominatimSlot()

        // 1. OpenStreetMap Nominatim Reverse
        try {
            val url = "https://nominatim.openstreetmap.org/reverse?format=jsonv2&lat=$lat&lon=$lon&addressdetails=1"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "TempleMap/1.0 (Android)")
                .header("Accept-Language", "en")
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val body = response.body?.string()
                    if (!body.isNullOrBlank()) {
                        val json = JSONObject(body)
                        val addr = json.optJSONObject("address")
                        val bestName = json.optNonBlank("name")
                            ?: addr?.optNonBlank("amenity", "tourism", "historic", "road", "suburb", "village", "town", "city")
                            ?: json.optNonBlank("display_name")?.substringBefore(",")
                        if (!bestName.isNullOrBlank()) {
                            reverseGeocodeCache.put(cacheKey, bestName)
                            return@withContext bestName
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Nominatim reverse failed", e)
        }

        // 2. Android Geocoder fallback
        try {
            @Suppress("DEPRECATION")
            val geocoder = Geocoder(context, Locale.getDefault())
            val addresses = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                geocoder.getFromLocation(lat, lon, 1)
            } else {
                geocoder.getFromLocation(lat, lon, 1)
            }
            if (!addresses.isNullOrEmpty()) {
                val addr = addresses[0]
                val name = addr.featureName ?: addr.locality ?: addr.adminArea
                if (!name.isNullOrBlank()) {
                    reverseGeocodeCache.put(cacheKey, name)
                    return@withContext name
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Android reverse failed", e)
        }

        "%.4f, %.4f".format(Locale.US, lat, lon)
    }

    suspend fun searchOverpass(
        south: Double, west: Double, north: Double, east: Double
    ): NetworkResult<List<DiscoveredPlace>> = withContext(Dispatchers.IO) {
        val latSpan = abs(north - south)
        val lonSpan = abs(east - west)
        if (latSpan > 1.8 || lonSpan > 1.8) {
            return@withContext NetworkResult.Error("Zoom in closer to search this area")
        }

        val bboxKey = "%.3f,%.3f,%.3f,%.3f".format(Locale.US, south, west, north, east)
        overpassCache.get(bboxKey)?.let { return@withContext NetworkResult.Success(it) }

        awaitOverpassSlot(2500L)

        try {
            val query = """
                [out:json][timeout:18];
                (
                  nwr["amenity"="place_of_worship"]($south,$west,$north,$east);
                  nwr["building"="temple"]($south,$west,$north,$east);
                );
                out center 150;
            """.trimIndent()

            val requestBody = FormBody.Builder()
                .add("data", query)
                .build()

            val request = Request.Builder()
                .url("https://overpass-api.de/api/interpreter")
                .header("User-Agent", "TempleMap/1.0 (Android)")
                .post(requestBody)
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext NetworkResult.Error("Overpass error: ${response.code}")
                }

                val body = response.body?.string() ?: return@withContext NetworkResult.Empty
                val json = JSONObject(body)
                val elements = json.optJSONArray("elements") ?: return@withContext NetworkResult.Empty
                val results = mutableListOf<DiscoveredPlace>()

                for (i in 0 until elements.length()) {
                    val el = elements.getJSONObject(i)
                    val tags = el.optJSONObject("tags") ?: continue
                    val name = tags.optNonBlank("name:en", "name") ?: continue

                    val center = el.optJSONObject("center")
                    val lat = if (el.has("lat")) el.optDouble("lat") else center?.optDouble("lat") ?: continue
                    val lon = if (el.has("lon")) el.optDouble("lon") else center?.optDouble("lon") ?: continue
                    if (lat.isNaN() || lon.isNaN()) continue

                    val addrParts = listOfNotNull(
                        tags.optNonBlank("addr:street"),
                        tags.optNonBlank("addr:city", "addr:town", "addr:village"),
                        tags.optNonBlank("addr:state")
                    ).joinToString(", ").ifBlank { null }

                    results.add(
                        DiscoveredPlace(
                            id = "overpass_${el.optLong("id", i.toLong())}",
                            name = name,
                            latitude = lat,
                            longitude = lon,
                            religion = tags.optNonBlank("religion"),
                            denomination = tags.optNonBlank("denomination"),
                            address = addrParts
                        )
                    )
                }

                val uniqueResults = results.distinctBy { dp ->
                    val rLat = (dp.latitude * 10000.0).roundToLong()
                    val rLon = (dp.longitude * 10000.0).roundToLong()
                    "${dp.name.lowercase(Locale.US)}_${rLat}_${rLon}"
                }

                if (uniqueResults.isNotEmpty()) {
                    overpassCache.put(bboxKey, uniqueResults)
                    NetworkResult.Success(uniqueResults)
                } else {
                    NetworkResult.Empty
                }
            }
        } catch (e: java.net.UnknownHostException) {
            NetworkResult.Offline
        } catch (e: Exception) {
            Log.e(TAG, "Overpass search failed", e)
            NetworkResult.Error(e.message ?: "Unable to discover area")
        }
    }

    suspend fun search(
        query: String,
        mapLat: Double?,
        mapLon: Double?,
        isOnline: Boolean,
        ownerId: String,
        discoveredPlaces: List<DiscoveredPlace> = emptyList()
    ): NetworkResult<List<UnifiedSearchResult>> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return@withContext NetworkResult.Empty

        val rawTokens = trimmed.lowercase(Locale.US).split(Regex("\\s+")).filter { it.isNotBlank() }
        val phoneticTokens = normalizePhonetic(trimmed).split(Regex("\\s+")).filter { it.isNotBlank() }
        val areaKey = if (mapLat != null && mapLon != null) {
            "%.1f,%.1f".format(Locale.US, mapLat, mapLon)
        } else "global"
        val cacheKey = "${trimmed.lowercase(Locale.US)}|$areaKey|$ownerId|${if (isOnline) "on" else "off"}"
        searchCache.get(cacheKey)?.let { return@withContext NetworkResult.Success(it) }

        val results = collectLocalMatches(trimmed, rawTokens, phoneticTokens, mapLat, mapLon, ownerId, discoveredPlaces)

        if (isOnline && parseCoordinates(trimmed) == null) {
            val onlineResults = fetchOnlineResults(trimmed, rawTokens, mapLat, mapLon)
            results.addAll(onlineResults)
        }

        val finalResults = deduplicateAndRank(results, trimmed, rawTokens)
        if (finalResults.isNotEmpty()) {
            searchCache.put(cacheKey, finalResults)
        }

        if (finalResults.isEmpty() && !isOnline) return@withContext NetworkResult.Offline
        if (finalResults.isEmpty()) return@withContext NetworkResult.Empty

        NetworkResult.Success(finalResults)
    }

    private suspend fun awaitNominatimSlot() {
        nominatimMutex.withLock {
            val now = System.currentTimeMillis()
            val elapsed = now - lastNominatimTime
            if (elapsed < 1050L) {
                delay(1050L - elapsed)
            }
            lastNominatimTime = System.currentTimeMillis()
        }
    }

    private suspend fun awaitOverpassSlot(minGapMs: Long = 1000L) {
        overpassMutex.withLock {
            val now = System.currentTimeMillis()
            val elapsed = now - lastOverpassTime
            if (elapsed < minGapMs) {
                delay(minGapMs - elapsed)
            }
            lastOverpassTime = System.currentTimeMillis()
        }
    }

    private suspend fun fetchOnlineResults(
        query: String,
        rawTokens: List<String>,
        mapLat: Double?,
        mapLon: Double?
    ): List<UnifiedSearchResult> {
        val combined = mutableListOf<UnifiedSearchResult>()

        awaitNominatimSlot()
        val nominatimPrimary = fetchNominatim(query, mapLat, mapLon)
        combined.addAll(nominatimPrimary)

        val templeCount = nominatimPrimary.count { it.type == SearchResultType.TEMPLE }
        val queryLower = query.lowercase(Locale.US)
        val queryMentionsWorship = rawTokens.any { it in templeKeywords }

        // Enrich with nearby Overpass temple lookup whenever Nominatim returned few temples
        if (templeCount < 2 && mapLat != null && mapLon != null) {
            awaitOverpassSlot(800L)
            val overpassTemples = searchOverpassByNameAround(query, rawTokens, mapLat, mapLon)
            combined.addAll(overpassTemples)
        }

        // If user searched a general term/city/deity (e.g. "Udupi", "Murugan") and we still have < 2 online temples,
        // try a targeted Nominatim "<query> temple" query so real temples surface too
        if (combined.count { it.type == SearchResultType.TEMPLE } < 2 && !queryMentionsWorship && queryLower.length >= 3) {
            awaitNominatimSlot()
            combined.addAll(fetchNominatim("$query temple", mapLat, mapLon))
        }

        if (combined.isNotEmpty()) return combined

        return fetchAndroidGeocoder(query, mapLat, mapLon)
    }

    private fun fetchNominatim(
        query: String,
        mapLat: Double?,
        mapLon: Double?
    ): List<UnifiedSearchResult> {
        return try {
            val encodedQuery = URLEncoder.encode(query, "UTF-8")
            val viewboxParam = if (mapLat != null && mapLon != null) {
                val lonSpan = 3.0
                val latSpan = 3.0
                val left = (mapLon - lonSpan).coerceIn(-180.0, 180.0)
                val right = (mapLon + lonSpan).coerceIn(-180.0, 180.0)
                val top = (mapLat + latSpan).coerceIn(-85.0, 85.0)
                val bottom = (mapLat - latSpan).coerceIn(-85.0, 85.0)
                "&viewbox=$left,$top,$right,$bottom&bounded=0"
            } else ""

            val url = "https://nominatim.openstreetmap.org/search?q=$encodedQuery&format=jsonv2&limit=12&addressdetails=1&namedetails=1$viewboxParam"

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "TempleMap/1.0 (Android)")
                .header("Accept-Language", "en")
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()

                val body = response.body?.string() ?: return emptyList()
                val array = JSONArray(body)
                val results = mutableListOf<UnifiedSearchResult>()

                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val addr = obj.optJSONObject("address")
                    val namedetails = obj.optJSONObject("namedetails")
                    val category = obj.optNonBlank("category") ?: ""
                    val osmType = obj.optNonBlank("type") ?: ""
                    val displayName = obj.optNonBlank("display_name") ?: ""

                    val name = namedetails?.optNonBlank("name:en", "name")
                        ?: obj.optNonBlank("name")
                        ?: addr?.optNonBlank("amenity", "tourism", "historic", "city", "town", "village", "suburb")
                        ?: displayName.substringBefore(",").trim().ifBlank { query }

                    val cityState = listOfNotNull(
                        addr?.optNonBlank("city", "town", "village", "suburb", "county", "state_district"),
                        addr?.optNonBlank("state")
                    ).distinct().joinToString(", ").ifBlank { null }

                    val country = addr?.optNonBlank("country")

                    val lowerName = name.lowercase(Locale.US)
                    val resultType = when {
                        osmType.equals("place_of_worship", true) ||
                            osmType.equals("temple", true) ||
                            lowerName.contains("temple") ||
                            lowerName.contains("mandir") ||
                            lowerName.contains("kovil") ||
                            lowerName.contains("matha") ||
                            lowerName.contains("mutt") ||
                            lowerName.contains("shrine") ||
                            lowerName.contains("devalaya") -> SearchResultType.TEMPLE
                        category.equals("place", true) ||
                            category.equals("boundary", true) ||
                            osmType in listOf("city", "town", "village", "administrative", "state") -> SearchResultType.CITY
                        else -> SearchResultType.LANDMARK
                    }

                    val lat = obj.optDouble("lat")
                    val lon = obj.optDouble("lon")
                    if (lat.isNaN() || lon.isNaN()) continue

                    val dist = if (mapLat != null && mapLon != null) {
                        haversineKm(mapLat, mapLon, lat, lon)
                    } else null

                    results.add(
                        UnifiedSearchResult(
                            id = "nominatim_${obj.optLong("osm_id", i.toLong())}_${i}",
                            name = name,
                            displayName = displayName.ifBlank { name },
                            latitude = lat,
                            longitude = lon,
                            type = resultType,
                            cityState = cityState,
                            country = country,
                            distanceKm = dist,
                            source = "nominatim"
                        )
                    )
                }
                results
            }
        } catch (e: Exception) {
            Log.e(TAG, "Nominatim fetch failed", e)
            emptyList()
        }
    }

    private fun searchOverpassByNameAround(
        query: String,
        rawTokens: List<String>,
        lat: Double,
        lon: Double
    ): List<UnifiedSearchResult> {
        return try {
            // Use the most specific non-generic token for regex lookup around 150km
            val candidateToken = rawTokens
                .filter { it !in templeKeywords && it.length >= 3 }
                .maxByOrNull { it.length }
                ?: query.replace(Regex("[^A-Za-z0-9\\s]"), "").trim()

            val safePattern = candidateToken.replace(Regex("[^A-Za-z0-9\\s]"), "").trim()
            if (safePattern.length < 3) return emptyList()

            val overpassQuery = """
                [out:json][timeout:10];
                (
                  nwr["amenity"="place_of_worship"]["name"~"$safePattern",i](around:150000,$lat,$lon);
                  nwr["building"="temple"]["name"~"$safePattern",i](around:150000,$lat,$lon);
                );
                out center 15;
            """.trimIndent()

            val requestBody = FormBody.Builder()
                .add("data", overpassQuery)
                .build()

            val request = Request.Builder()
                .url("https://overpass-api.de/api/interpreter")
                .header("User-Agent", "TempleMap/1.0 (Android)")
                .post(requestBody)
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val body = response.body?.string() ?: return emptyList()
                val elements = JSONObject(body).optJSONArray("elements") ?: return emptyList()

                val list = mutableListOf<UnifiedSearchResult>()
                for (i in 0 until elements.length()) {
                    val el = elements.getJSONObject(i)
                    val tags = el.optJSONObject("tags") ?: continue
                    val name = tags.optNonBlank("name:en", "name") ?: continue
                    val center = el.optJSONObject("center")
                    val elLat = if (el.has("lat")) el.optDouble("lat") else center?.optDouble("lat") ?: continue
                    val elLon = if (el.has("lon")) el.optDouble("lon") else center?.optDouble("lon") ?: continue
                    if (elLat.isNaN() || elLon.isNaN()) continue

                    val cityState = listOfNotNull(
                        tags.optNonBlank("addr:city", "addr:town", "addr:village"),
                        tags.optNonBlank("addr:state")
                    ).joinToString(", ").ifBlank { null }

                    list.add(
                        UnifiedSearchResult(
                            id = "overpass_q_${el.optLong("id", i.toLong())}",
                            name = name,
                            displayName = cityState ?: name,
                            latitude = elLat,
                            longitude = elLon,
                            type = SearchResultType.TEMPLE,
                            cityState = cityState,
                            distanceKm = haversineKm(lat, lon, elLat, elLon),
                            source = "overpass"
                        )
                    )
                }
                list
            }
        } catch (e: Exception) {
            Log.e(TAG, "Overpass name search failed", e)
            emptyList()
        }
    }

    private fun fetchAndroidGeocoder(
        query: String,
        mapLat: Double?,
        mapLon: Double?
    ): List<UnifiedSearchResult> {
        return try {
            @Suppress("DEPRECATION")
            val geocoder = Geocoder(context, Locale.getDefault())
            @Suppress("DEPRECATION")
            val addresses = geocoder.getFromLocationName(query, 8) ?: return emptyList()
            addresses.mapIndexed { index, addr ->
                val dist = if (mapLat != null && mapLon != null) {
                    haversineKm(mapLat, mapLon, addr.latitude, addr.longitude)
                } else null
                UnifiedSearchResult(
                    id = "geocoder_$index",
                    name = addr.featureName ?: query,
                    displayName = addr.getAddressLine(0) ?: query,
                    latitude = addr.latitude,
                    longitude = addr.longitude,
                    type = SearchResultType.OTHER,
                    cityState = addr.locality ?: addr.adminArea,
                    country = addr.countryName,
                    distanceKm = dist,
                    source = "android_geocoder"
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Android Geocoder failed", e)
            emptyList()
        }
    }
}
