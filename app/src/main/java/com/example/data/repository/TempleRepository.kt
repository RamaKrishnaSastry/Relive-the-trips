package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.db.CategoryDao
import com.example.data.db.MediaLinkDao
import com.example.data.db.PlaceDao
import com.example.data.db.TempleMapDatabase
import com.example.data.db.TripDao
import com.example.data.db.VisitDao
import com.example.data.model.CategoryEntity
import com.example.data.model.MediaLinkEntity
import com.example.data.model.MediaLinkType
import com.example.data.model.PlaceEntity
import com.example.data.model.TripEntity
import com.example.data.model.VisitEntity
import com.example.data.model.VisitState
import com.example.data.model.VisitWithDetails
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.roundToLong

class TempleRepository(
    private val placeDao: PlaceDao,
    private val categoryDao: CategoryDao,
    private val tripDao: TripDao,
    private val visitDao: VisitDao,
    private val mediaLinkDao: MediaLinkDao,
    private val database: TempleMapDatabase? = null
) {
    val allCategories: Flow<List<CategoryEntity>> = categoryDao.getAllCategories()

    fun getAllPlaces(ownerId: String): Flow<List<PlaceEntity>> = placeDao.getAllPlaces(ownerId)
    fun getAllTrips(ownerId: String): Flow<List<TripEntity>> = tripDao.getAllTrips(ownerId)
    fun getAllVisits(ownerId: String): Flow<List<VisitEntity>> = visitDao.getAllVisits(ownerId)
    fun getVisitedVisits(ownerId: String): Flow<List<VisitEntity>> = visitDao.getVisitsByState(ownerId, VisitState.VISITED)
    fun getWishlistVisits(ownerId: String): Flow<List<VisitEntity>> = visitDao.getVisitsByState(ownerId, VisitState.WISHLIST)
    fun getAllMediaLinks(ownerId: String): Flow<List<MediaLinkEntity>> = mediaLinkDao.getAllMediaLinks(ownerId)

    fun getPlacesCount(ownerId: String): Flow<Int> = placeDao.getPlacesCount(ownerId)
    fun getVisitedCount(ownerId: String): Flow<Int> = visitDao.getVisitedCount(ownerId)
    fun getWishlistCount(ownerId: String): Flow<Int> = visitDao.getWishlistCount(ownerId)
    fun getMediaCount(ownerId: String): Flow<Int> = mediaLinkDao.getMediaLinksCount(ownerId)

    private suspend inline fun <T> runInTransaction(crossinline block: suspend () -> T): T {
        return if (database != null) {
            database.withTransaction { block() }
        } else {
            block()
        }
    }

    suspend fun ensureDefaultCategories() {
        val count = categoryDao.getCategoriesCount()
        if (count == 0) {
            categoryDao.insertCategories(TempleMapDatabase.DEFAULT_CATEGORIES)
        }
    }

    private fun roundCoord(value: Double): Double = (value * 10000.0).roundToLong() / 10000.0

    /**
     * Reuses an existing place with matching name and coordinates rounded to 4 decimals,
     * preventing duplicate place entities per owner.
     */
    suspend fun getOrCreatePlace(
        ownerId: String,
        name: String,
        latitude: Double,
        longitude: Double,
        source: String = "manual"
    ): PlaceEntity {
        val existingPlaces = placeDao.getAllPlacesForOwner(ownerId)
        val roundedLat = roundCoord(latitude)
        val roundedLng = roundCoord(longitude)

        val matched = existingPlaces.firstOrNull { place ->
            place.name.trim().equals(name.trim(), ignoreCase = true) &&
                roundCoord(place.latitude) == roundedLat &&
                roundCoord(place.longitude) == roundedLng
        }
        if (matched != null) {
            return matched
        }

        val newPlace = PlaceEntity(
            id = "place_${UUID.randomUUID().toString().take(8)}",
            name = name.trim(),
            latitude = latitude,
            longitude = longitude,
            source = source,
            ownerId = ownerId
        )
        placeDao.insertPlace(newPlace)
        return newPlace
    }

    suspend fun addPlace(place: PlaceEntity) {
        placeDao.insertPlace(place)
    }

    suspend fun addCategory(name: String, iconName: String, colorHex: String): CategoryEntity {
        val category = CategoryEntity(
            id = "cat_${UUID.randomUUID().toString().take(8)}",
            name = name.trim(),
            iconName = iconName,
            isDefault = false,
            colorHex = colorHex
        )
        categoryDao.insertCategory(category)
        return category
    }

    suspend fun addTrip(ownerId: String, name: String, startDate: Long, endDate: Long?, notes: String?): TripEntity {
        val trip = TripEntity(
            id = "trip_${UUID.randomUUID().toString().take(8)}",
            name = name.trim(),
            startDate = startDate,
            endDate = endDate,
            notes = notes,
            ownerId = ownerId
        )
        tripDao.insertTrip(trip)
        return trip
    }

    suspend fun deleteTrip(tripId: String) {
        tripDao.deleteTripById(tripId)
    }

    suspend fun addVisit(visit: VisitEntity) {
        visitDao.insertVisit(visit)
    }

    suspend fun updateVisit(visit: VisitEntity) {
        visitDao.updateVisit(visit)
    }

    suspend fun addFullVisitWithMedia(
        ownerId: String,
        name: String,
        latitude: Double,
        longitude: Double,
        startDate: Long,
        endDate: Long?,
        categoryIds: List<String>,
        deity: String,
        architecture: String,
        prayers: String,
        nearbyFood: String,
        notes: String,
        isWishlist: Boolean,
        mediaLinks: List<MediaLinkEntity> = emptyList()
    ): VisitEntity = runInTransaction {
        val place = getOrCreatePlace(
            ownerId = ownerId,
            name = name,
            latitude = latitude,
            longitude = longitude,
            source = "manual"
        )
        val visit = VisitEntity(
            placeId = place.id,
            startDate = startDate,
            endDate = endDate,
            notes = notes.ifBlank { null },
            categoryIds = categoryIds,
            state = if (isWishlist) VisitState.WISHLIST else VisitState.VISITED,
            deity = deity.ifBlank { null },
            architecture = architecture.ifBlank { null },
            prayers = prayers.ifBlank { null },
            nearbyFood = nearbyFood.ifBlank { null },
            ownerId = ownerId
        )
        visitDao.insertVisit(visit)

        if (mediaLinks.isNotEmpty()) {
            val boundLinks = mediaLinks.map { it.copy(visitId = visit.id, ownerId = ownerId) }
            mediaLinkDao.insertMediaLinks(boundLinks)
        }
        visit
    }

    /**
     * Deletes a category and scrubs its reference from any existing visits' categoryIds.
     */
    suspend fun deleteCategory(categoryId: String) = runInTransaction {
        categoryDao.deleteCategoryById(categoryId)
        val allVisits = visitDao.getAllVisitsAcrossOwners()
        allVisits.forEach { visit ->
            if (visit.categoryIds.contains(categoryId)) {
                val updated = visit.copy(categoryIds = visit.categoryIds.filter { it != categoryId })
                visitDao.updateVisit(updated)
            }
        }
    }

    /**
     * Deletes a visit, cascading media link deletion, and cleans up orphaned places if no other
     * visits reference the place.
     */
    suspend fun deleteVisit(visitId: String) = runInTransaction {
        val visit = visitDao.getVisitById(visitId)
        mediaLinkDao.deleteMediaLinksForVisit(visitId)
        visitDao.deleteVisitById(visitId)
        if (visit != null) {
            val remainingVisits = placeDao.countVisitsForPlace(visit.placeId)
            if (remainingVisits == 0) {
                placeDao.deletePlaceById(visit.placeId)
            }
        }
    }

    suspend fun clearAllUserData(ownerId: String) = runInTransaction {
        mediaLinkDao.deleteMediaLinksByOwner(ownerId)
        visitDao.deleteVisitsByOwner(ownerId)
        tripDao.deleteTripsByOwner(ownerId)
        placeDao.deletePlacesByOwner(ownerId)
    }

    suspend fun addMediaLink(link: MediaLinkEntity) {
        mediaLinkDao.insertMediaLink(link)
    }

    suspend fun insertMediaLinks(links: List<MediaLinkEntity>) {
        if (links.isNotEmpty()) {
            mediaLinkDao.insertMediaLinks(links)
        }
    }

    suspend fun deleteMediaLink(linkId: String) {
        mediaLinkDao.deleteMediaLinkById(linkId)
    }

    fun getMediaLinksForVisit(visitId: String): Flow<List<MediaLinkEntity>> {
        return mediaLinkDao.getMediaLinksForVisit(visitId)
    }

    suspend fun getVisitWithDetails(visitId: String): VisitWithDetails? {
        val visit = visitDao.getVisitById(visitId) ?: return null
        val place = placeDao.getPlaceById(visit.placeId)
        val categories = if (visit.categoryIds.isNotEmpty()) {
            categoryDao.getCategoriesByIds(visit.categoryIds)
        } else {
            emptyList()
        }
        val trip = visit.tripId?.let { tripDao.getTripById(it) }
        return VisitWithDetails(
            visit = visit,
            place = place,
            categories = categories,
            trip = trip
        )
    }

    /**
     * Imports a versioned Temple Map JSON backup atomically inside a transaction while
     * remapping old placeId, categoryIds, and tripId references so restored visits
     * retain full place coordinates, names, and trip memberships.
     */
    suspend fun importBackupJson(ownerId: String, jsonString: String): Int = runInTransaction {
        ensureDefaultCategories()
        val root = JSONObject(jsonString)

        val placeIdMap = mutableMapOf<String, String>()
        val categoryIdMap = mutableMapOf<String, String>()
        val tripIdMap = mutableMapOf<String, String>()
        val visitIdMap = mutableMapOf<String, String>()

        val existingPlaces = placeDao.getAllPlacesForOwner(ownerId).toMutableList()
        val placesArray = root.optJSONArray("places")
        if (placesArray != null) {
            for (i in 0 until placesArray.length()) {
                val obj = placesArray.getJSONObject(i)
                val oldId = obj.optString("id", "").trim()
                val name = obj.optString("name", "").trim()
                if (name.isEmpty()) continue
                val lat = obj.optDouble("latitude", Double.NaN)
                val lng = obj.optDouble("longitude", Double.NaN)
                if (lat.isNaN() || lng.isNaN()) continue
                val source = obj.optString("source", "import")

                val rLat = roundCoord(lat)
                val rLng = roundCoord(lng)
                val matched = existingPlaces.firstOrNull { p ->
                    p.name.trim().equals(name, ignoreCase = true) &&
                        roundCoord(p.latitude) == rLat &&
                        roundCoord(p.longitude) == rLng
                }
                val resolvedPlace = if (matched != null) {
                    matched
                } else {
                    val created = PlaceEntity(
                        id = "place_${UUID.randomUUID().toString().take(8)}",
                        name = name,
                        latitude = lat,
                        longitude = lng,
                        source = source,
                        ownerId = ownerId
                    )
                    placeDao.insertPlace(created)
                    existingPlaces.add(created)
                    created
                }
                if (oldId.isNotEmpty()) {
                    placeIdMap[oldId] = resolvedPlace.id
                }
            }
        }

        val existingCategories = categoryDao.getAllCategories().first().toMutableList()
        val categoriesArray = root.optJSONArray("categories")
        if (categoriesArray != null) {
            for (i in 0 until categoriesArray.length()) {
                val obj = categoriesArray.getJSONObject(i)
                val oldId = obj.optString("id", "").trim()
                val name = obj.optString("name", "").trim()
                if (name.isEmpty()) continue
                val matched = existingCategories.firstOrNull { c ->
                    (oldId.isNotEmpty() && c.id == oldId) || c.name.equals(name, ignoreCase = true)
                }
                val resolvedId = if (matched != null) {
                    matched.id
                } else {
                    val created = CategoryEntity(
                        id = if (oldId.isNotEmpty() && existingCategories.none { it.id == oldId }) oldId else "cat_${UUID.randomUUID().toString().take(8)}",
                        name = name,
                        iconName = obj.optString("iconName", "custom"),
                        isDefault = false,
                        colorHex = obj.optString("colorHex", "#D97706")
                    )
                    categoryDao.insertCategory(created)
                    existingCategories.add(created)
                    created.id
                }
                if (oldId.isNotEmpty()) {
                    categoryIdMap[oldId] = resolvedId
                }
            }
        }

        val existingTrips = tripDao.getAllTripsList(ownerId).toMutableList()
        val tripsArray = root.optJSONArray("trips")
        if (tripsArray != null) {
            for (i in 0 until tripsArray.length()) {
                val obj = tripsArray.getJSONObject(i)
                val oldId = obj.optString("id", "").trim()
                val name = obj.optString("name", "").trim()
                if (name.isEmpty()) continue
                val startDate = if (obj.has("startDate") && !obj.isNull("startDate")) obj.optLong("startDate") else System.currentTimeMillis()
                val endDate = if (obj.has("endDate") && !obj.isNull("endDate")) obj.optLong("endDate") else null
                val notes = obj.optNonBlank("notes")

                val matched = existingTrips.firstOrNull { t ->
                    t.name.equals(name, ignoreCase = true) && t.startDate == startDate
                }
                val resolvedTrip = if (matched != null) {
                    matched
                } else {
                    val created = TripEntity(
                        id = "trip_${UUID.randomUUID().toString().take(8)}",
                        name = name,
                        startDate = startDate,
                        endDate = endDate,
                        notes = notes,
                        ownerId = ownerId
                    )
                    tripDao.insertTrip(created)
                    existingTrips.add(created)
                    created
                }
                if (oldId.isNotEmpty()) {
                    tripIdMap[oldId] = resolvedTrip.id
                }
            }
        }

        val visitsToInsert = mutableListOf<VisitEntity>()
        val visitsArray = root.optJSONArray("visits")
        if (visitsArray != null) {
            for (i in 0 until visitsArray.length()) {
                val obj = visitsArray.getJSONObject(i)
                val rawPlaceId = obj.optString("placeId", "").trim()
                val resolvedPlaceId = placeIdMap[rawPlaceId] ?: rawPlaceId
                if (resolvedPlaceId.isEmpty()) continue

                val rawTripId = obj.optNonBlank("tripId")
                val resolvedTripId = rawTripId?.let { tripIdMap[it] ?: it }

                val catIdsList = mutableListOf<String>()
                val catArr = obj.optJSONArray("categoryIds")
                if (catArr != null) {
                    for (j in 0 until catArr.length()) {
                        val rawCat = catArr.optString(j, "").trim()
                        if (rawCat.isNotEmpty()) {
                            catIdsList.add(categoryIdMap[rawCat] ?: rawCat)
                        }
                    }
                }

                val oldVisitId = obj.optString("id", "").trim()
                val resolvedVisitId = oldVisitId.ifEmpty { UUID.randomUUID().toString() }
                if (oldVisitId.isNotEmpty()) {
                    visitIdMap[oldVisitId] = resolvedVisitId
                }

                visitsToInsert.add(
                    VisitEntity(
                        id = resolvedVisitId,
                        placeId = resolvedPlaceId,
                        startDate = obj.optLong("startDate", System.currentTimeMillis()),
                        endDate = if (obj.has("endDate") && !obj.isNull("endDate")) obj.optLong("endDate") else null,
                        notes = obj.optNonBlank("notes"),
                        categoryIds = catIdsList.distinct(),
                        tripId = resolvedTripId,
                        state = try {
                            VisitState.valueOf(obj.optString("state", "VISITED"))
                        } catch (_: Exception) {
                            VisitState.VISITED
                        },
                        deity = obj.optNonBlank("deity"),
                        architecture = obj.optNonBlank("architecture"),
                        prayers = obj.optNonBlank("prayers"),
                        nearbyFood = obj.optNonBlank("nearbyFood"),
                        ownerId = ownerId
                    )
                )
            }
        }
        if (visitsToInsert.isNotEmpty()) {
            visitDao.insertVisits(visitsToInsert)
        }

        val mediaArray = root.optJSONArray("mediaLinks") ?: root.optJSONArray("media_links")
        if (mediaArray != null) {
            val linksToInsert = mutableListOf<MediaLinkEntity>()
            for (i in 0 until mediaArray.length()) {
                val obj = mediaArray.getJSONObject(i)
                val rawVisitId = obj.optString("visitId", "").trim()
                val resolvedVisitId = visitIdMap[rawVisitId] ?: rawVisitId
                val externalId = obj.optString("externalId", "").trim()
                if (resolvedVisitId.isEmpty() || externalId.isEmpty()) continue

                linksToInsert.add(
                    MediaLinkEntity(
                        id = obj.optNonBlank("id") ?: UUID.randomUUID().toString(),
                        visitId = resolvedVisitId,
                        type = try {
                            MediaLinkType.valueOf(obj.optString("type", "GALLERY"))
                        } catch (_: Exception) {
                            MediaLinkType.GALLERY
                        },
                        externalId = externalId,
                        dateTaken = obj.optLong("dateTaken", System.currentTimeMillis()),
                        hasGps = obj.optBoolean("hasGps", false),
                        latitude = if (obj.has("latitude") && !obj.isNull("latitude")) obj.optDouble("latitude") else null,
                        longitude = if (obj.has("longitude") && !obj.isNull("longitude")) obj.optDouble("longitude") else null,
                        ownerId = ownerId
                    )
                )
            }
            if (linksToInsert.isNotEmpty()) {
                mediaLinkDao.insertMediaLinks(linksToInsert)
            }
        }

        visitsToInsert.size
    }

    suspend fun exportBackupJson(ownerId: String): String {
        val places = placeDao.getAllPlacesForOwner(ownerId)
        val visits = visitDao.getAllVisitsList(ownerId)
        val categories = categoryDao.getAllCategories().first()
        val trips = tripDao.getAllTripsList(ownerId)
        val mediaLinks = mediaLinkDao.getAllMediaLinks(ownerId).first()
        return serializeBackupPayload(
            ownerId = ownerId,
            places = places,
            visits = visits,
            categories = categories,
            trips = trips,
            mediaLinks = mediaLinks
        )
    }

    private fun JSONObject.optNonBlank(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val value = optString(key, "").trim()
        return value.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    }

    suspend fun seedSampleTempleVisits(ownerId: String) = runInTransaction {
        ensureDefaultCategories()

        val place1 = getOrCreatePlace(
            ownerId = ownerId,
            name = "Brihadeeswarar Temple",
            latitude = 10.7828,
            longitude = 79.1318,
            source = "manual"
        )

        val visit1 = VisitEntity(
            id = "visit_thanjavur_${UUID.randomUUID().toString().take(6)}",
            placeId = place1.id,
            startDate = System.currentTimeMillis() - 86400000L * 18,
            endDate = System.currentTimeMillis() - 86400000L * 17,
            notes = "Magnificent 11th-century Chola granite architecture. The Kumbam shadow never falls on the ground at noon. Sublime evening aarti.",
            categoryIds = listOf("cat_temples", "cat_pilgrimage", "cat_family"),
            tripId = null,
            state = VisitState.VISITED,
            deity = "Lord Shiva (Peruvudaiyar)",
            architecture = "Dravidian Chola Granite",
            prayers = "Peace, health, and family prosperity",
            ownerId = ownerId
        )

        val place2 = getOrCreatePlace(
            ownerId = ownerId,
            name = "Meenakshi Amman Temple",
            latitude = 9.9195,
            longitude = 78.1193,
            source = "manual"
        )

        val visit2 = VisitEntity(
            id = "visit_madurai_${UUID.randomUUID().toString().take(6)}",
            placeId = place2.id,
            startDate = System.currentTimeMillis() - 86400000L * 15,
            notes = "Incredible thousand-pillar hall and multi-tiered towering gopurams filled with vibrant sculptured deities. Famous jigarthanda nearby.",
            categoryIds = listOf("cat_temples", "cat_food"),
            tripId = null,
            state = VisitState.VISITED,
            deity = "Goddess Meenakshi & Lord Sundareswarar",
            architecture = "Dravidian Nayaka",
            prayers = "Wisdom, inner clarity, and success",
            ownerId = ownerId
        )

        val place3 = getOrCreatePlace(
            ownerId = ownerId,
            name = "Kedarnath Temple",
            latitude = 30.7352,
            longitude = 79.0669,
            source = "manual"
        )

        val visit3 = VisitEntity(
            id = "visit_kedarnath_${UUID.randomUUID().toString().take(6)}",
            placeId = place3.id,
            startDate = System.currentTimeMillis() + 86400000L * 60,
            notes = "Ancient Jyotirlinga high in the Garhwal Himalayas. Planning the trek during the auspicious pilgrimage window next spring.",
            categoryIds = listOf("cat_temples", "cat_pilgrimage", "cat_nature"),
            tripId = null,
            state = VisitState.WISHLIST,
            deity = "Lord Shiva (Kedarnath Jyotirlinga)",
            architecture = "Katyuri Himalayan Stone",
            prayers = "Spiritual fortitude and safe high-altitude pilgrimage",
            ownerId = ownerId
        )

        visitDao.insertVisits(listOf(visit1, visit2, visit3))
    }

    companion object {
        fun serializeBackupPayload(
            ownerId: String,
            places: List<PlaceEntity>,
            visits: List<VisitEntity>,
            categories: List<CategoryEntity>,
            trips: List<TripEntity>,
            mediaLinks: List<MediaLinkEntity>,
            userEmail: String? = null
        ): String {
            val root = JSONObject()
            root.put("version", 2)
            root.put("appName", "Temple Map")
            root.put("ownerId", ownerId)
            if (!userEmail.isNullOrBlank()) root.put("userEmail", userEmail)
            root.put("exportedAt", System.currentTimeMillis())

            val placesArray = JSONArray()
            places.forEach { p ->
                placesArray.put(JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("latitude", p.latitude)
                    put("longitude", p.longitude)
                    put("source", p.source)
                })
            }
            root.put("places", placesArray)

            val visitsArray = JSONArray()
            visits.forEach { v ->
                visitsArray.put(JSONObject().apply {
                    put("id", v.id)
                    put("placeId", v.placeId)
                    put("startDate", v.startDate)
                    if (v.endDate != null) put("endDate", v.endDate)
                    put("notes", v.notes ?: "")
                    put("categoryIds", JSONArray(v.categoryIds))
                    if (v.tripId != null) put("tripId", v.tripId)
                    put("state", v.state.name)
                    if (v.deity != null) put("deity", v.deity)
                    if (v.architecture != null) put("architecture", v.architecture)
                    if (v.prayers != null) put("prayers", v.prayers)
                    if (v.nearbyFood != null) put("nearbyFood", v.nearbyFood)
                })
            }
            root.put("visits", visitsArray)

            val categoriesArray = JSONArray()
            categories.forEach { c ->
                categoriesArray.put(JSONObject().apply {
                    put("id", c.id)
                    put("name", c.name)
                    put("iconName", c.iconName)
                    put("isDefault", c.isDefault)
                    put("colorHex", c.colorHex)
                })
            }
            root.put("categories", categoriesArray)

            val tripsArray = JSONArray()
            trips.forEach { t ->
                tripsArray.put(JSONObject().apply {
                    put("id", t.id)
                    put("name", t.name)
                    put("startDate", t.startDate)
                    if (t.endDate != null) put("endDate", t.endDate)
                    if (t.notes != null) put("notes", t.notes)
                })
            }
            root.put("trips", tripsArray)

            val mediaArray = JSONArray()
            mediaLinks.forEach { m ->
                mediaArray.put(JSONObject().apply {
                    put("id", m.id)
                    put("visitId", m.visitId)
                    put("type", m.type.name)
                    put("externalId", m.externalId)
                    put("dateTaken", m.dateTaken)
                    put("hasGps", m.hasGps)
                    if (m.latitude != null) put("latitude", m.latitude)
                    if (m.longitude != null) put("longitude", m.longitude)
                })
            }
            root.put("mediaLinks", mediaArray)

            return root.toString(2)
        }
    }
}
