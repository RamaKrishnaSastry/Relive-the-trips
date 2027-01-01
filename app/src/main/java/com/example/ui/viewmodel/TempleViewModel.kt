package com.example.ui.viewmodel

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.ExifInterface
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.model.CategoryEntity
import com.example.data.model.MediaLinkEntity
import com.example.data.model.MediaLinkType
import com.example.data.model.PlaceEntity
import com.example.data.model.TripEntity
import com.example.data.model.VisitEntity
import com.example.data.model.VisitState
import com.example.data.network.ConnectivityObserver
import com.example.data.network.NetworkResult
import com.example.data.places.DiscoveredPlace
import com.example.data.places.SearchRepository
import com.example.data.places.UnifiedSearchResult
import com.example.data.repository.TempleRepository
import com.example.sync.DriveOperationResult
import com.example.sync.DriveSyncManager
import com.example.sync.SyncState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs

enum class ThemeMode {
    SYSTEM,
    DARK,
    LIGHT
}

data class BackupPreview(
    val visitsCount: Int,
    val photosCount: Int,
    val placesCount: Int,
    val jsonString: String
)

data class MapCameraTarget(
    val id: Long = System.currentTimeMillis(),
    val latitude: Double,
    val longitude: Double,
    val zoom: Float = 15.5f,
    val placeName: String? = null
)

class TempleViewModel(
    private val context: Context,
    private val repository: TempleRepository,
    private val driveSyncManager: DriveSyncManager,
    private val connectivityObserver: ConnectivityObserver,
    private val searchRepository: SearchRepository
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchResults = MutableStateFlow<NetworkResult<List<UnifiedSearchResult>>>(NetworkResult.Empty)
    val searchResults: StateFlow<NetworkResult<List<UnifiedSearchResult>>> = _searchResults.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    private val _quickSuggestions = MutableStateFlow<List<UnifiedSearchResult>>(emptyList())
    val quickSuggestions: StateFlow<List<UnifiedSearchResult>> = _quickSuggestions.asStateFlow()

    private val _createSearchQuery = MutableStateFlow("")
    val createSearchQuery: StateFlow<String> = _createSearchQuery.asStateFlow()

    private val _createSearchResults = MutableStateFlow<NetworkResult<List<UnifiedSearchResult>>>(NetworkResult.Empty)
    val createSearchResults: StateFlow<NetworkResult<List<UnifiedSearchResult>>> = _createSearchResults.asStateFlow()

    private val _isCreateSearching = MutableStateFlow(false)
    val isCreateSearching: StateFlow<Boolean> = _isCreateSearching.asStateFlow()

    private val _mapCenter = MutableStateFlow<Pair<Double, Double>?>(null)

    private val _discoveredPlaces = MutableStateFlow<List<DiscoveredPlace>>(emptyList())
    val discoveredPlaces: StateFlow<List<DiscoveredPlace>> = _discoveredPlaces.asStateFlow()

    private val _religionFilter = MutableStateFlow<String?>(null) // null = All, "hindu"
    val religionFilter: StateFlow<String?> = _religionFilter.asStateFlow()

    private val _isDiscovering = MutableStateFlow(false)
    val isDiscovering: StateFlow<Boolean> = _isDiscovering.asStateFlow()

    private val _discoveryResult = MutableStateFlow<NetworkResult<Int>>(NetworkResult.Empty)
    val discoveryResult: StateFlow<NetworkResult<Int>> = _discoveryResult.asStateFlow()

    private val _pendingCameraTarget = MutableStateFlow<MapCameraTarget?>(null)
    val pendingCameraTarget: StateFlow<MapCameraTarget?> = _pendingCameraTarget.asStateFlow()

    private val _selectedTripIdFilter = MutableStateFlow<String?>(null)
    val selectedTripIdFilter: StateFlow<String?> = _selectedTripIdFilter.asStateFlow()

    private var lastQuickSuggestionsKey: String? = null

    fun focusOnPlace(lat: Double, lon: Double, zoom: Float = 15.5f, placeName: String? = null) {
        _pendingCameraTarget.value = MapCameraTarget(
            latitude = lat,
            longitude = lon,
            zoom = zoom,
            placeName = placeName
        )
    }

    fun clearPendingCameraTarget() {
        _pendingCameraTarget.value = null
    }

    fun selectTripFilter(tripId: String?) {
        _selectedTripIdFilter.value = if (_selectedTripIdFilter.value == tripId) null else tripId
    }

    fun setReligionFilter(filter: String?) {
        _religionFilter.value = filter
    }

    fun discoverArea(south: Double, west: Double, north: Double, east: Double) {
        viewModelScope.launch {
            _isDiscovering.value = true
            val result = searchRepository.searchOverpass(south, west, north, east)
            _discoveryResult.value = when (result) {
                is NetworkResult.Success -> {
                    _discoveredPlaces.value = result.data
                    NetworkResult.Success(result.data.size)
                }
                is NetworkResult.Error -> NetworkResult.Error(result.message)
                is NetworkResult.Offline -> NetworkResult.Offline
                is NetworkResult.Empty -> NetworkResult.Empty
            }
            _isDiscovering.value = false
        }
    }

    suspend fun reverseGeocode(lat: Double, lon: Double): String {
        return searchRepository.reverseGeocode(lat, lon)
    }

    fun clearDiscoveryResult() {
        _discoveryResult.value = NetworkResult.Empty
    }

    fun loadQuickSuggestions(mapLat: Double? = null, mapLon: Double? = null, force: Boolean = false) {
        val lat = mapLat ?: _mapCenter.value?.first
        val lon = mapLon ?: _mapCenter.value?.second
        val owner = _currentOwnerId.value
        val key = "${owner}_${lat?.let { "%.2f".format(Locale.US, it) }}_${lon?.let { "%.2f".format(Locale.US, it) }}"
        if (!force && lastQuickSuggestionsKey == key && _quickSuggestions.value.isNotEmpty()) {
            return
        }
        viewModelScope.launch {
            lastQuickSuggestionsKey = key
            _quickSuggestions.value = searchRepository.getQuickSuggestions(
                mapLat = lat,
                mapLon = lon,
                ownerId = owner
            )
        }
    }

    fun updateSearchQuery(query: String, mapLat: Double? = null, mapLon: Double? = null) {
        _searchQuery.value = query
        if (mapLat != null && mapLon != null) {
            _mapCenter.value = mapLat to mapLon
        }
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _searchResults.value = NetworkResult.Empty
            _isSearching.value = false
            return
        }
        _isSearching.value = true
        viewModelScope.launch {
            val center = _mapCenter.value
            val instant = searchRepository.searchLocalImmediate(
                query = trimmed,
                mapLat = center?.first,
                mapLon = center?.second,
                ownerId = _currentOwnerId.value,
                discoveredPlaces = _discoveredPlaces.value
            )
            if (_searchQuery.value.trim() == trimmed && instant.isNotEmpty()) {
                _searchResults.value = NetworkResult.Success(instant)
            }
        }
    }

    fun triggerSearchNow(query: String, mapLat: Double? = null, mapLon: Double? = null) {
        _searchQuery.value = query
        if (mapLat != null && mapLon != null) {
            _mapCenter.value = mapLat to mapLon
        }
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _searchResults.value = NetworkResult.Empty
            _isSearching.value = false
            return
        }
        viewModelScope.launch {
            _isSearching.value = true
            val center = _mapCenter.value
            val result = searchRepository.search(
                query = trimmed,
                mapLat = center?.first,
                mapLon = center?.second,
                isOnline = connectivityObserver.isOnline.value,
                ownerId = _currentOwnerId.value,
                discoveredPlaces = _discoveredPlaces.value
            )
            if (_searchQuery.value.trim() == trimmed) {
                _searchResults.value = result
                _isSearching.value = false
            }
        }
    }

    fun updateCreateSearchQuery(query: String) {
        _createSearchQuery.value = query
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _createSearchResults.value = NetworkResult.Empty
            _isCreateSearching.value = false
            return
        }
        _isCreateSearching.value = true
        viewModelScope.launch {
            val center = _mapCenter.value
            val instant = searchRepository.searchLocalImmediate(
                query = trimmed,
                mapLat = center?.first,
                mapLon = center?.second,
                ownerId = _currentOwnerId.value,
                discoveredPlaces = _discoveredPlaces.value
            )
            if (_createSearchQuery.value.trim() == trimmed && instant.isNotEmpty()) {
                _createSearchResults.value = NetworkResult.Success(instant)
            }
        }
    }

    fun triggerCreateSearchNow(query: String) {
        _createSearchQuery.value = query
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _createSearchResults.value = NetworkResult.Empty
            _isCreateSearching.value = false
            return
        }
        viewModelScope.launch {
            _isCreateSearching.value = true
            val center = _mapCenter.value
            val result = searchRepository.search(
                query = trimmed,
                mapLat = center?.first,
                mapLon = center?.second,
                isOnline = connectivityObserver.isOnline.value,
                ownerId = _currentOwnerId.value,
                discoveredPlaces = _discoveredPlaces.value
            )
            if (_createSearchQuery.value.trim() == trimmed) {
                _createSearchResults.value = result
                _isCreateSearching.value = false
            }
        }
    }

    init {
        viewModelScope.launch {
            repository.ensureDefaultCategories()
        }

        viewModelScope.launch {
            @OptIn(FlowPreview::class)
            _searchQuery
                .debounce(220)
                .distinctUntilChanged()
                .collectLatest { query ->
                    val trimmed = query.trim()
                    if (trimmed.length < 2) {
                        _searchResults.value = NetworkResult.Empty
                        _isSearching.value = false
                        return@collectLatest
                    }
                    _isSearching.value = true
                    val center = _mapCenter.value
                    val result = searchRepository.search(
                        query = trimmed,
                        mapLat = center?.first,
                        mapLon = center?.second,
                        isOnline = connectivityObserver.isOnline.value,
                        ownerId = _currentOwnerId.value,
                        discoveredPlaces = _discoveredPlaces.value
                    )
                    _searchResults.value = result
                    _isSearching.value = false
                }
        }

        viewModelScope.launch {
            @OptIn(FlowPreview::class)
            _createSearchQuery
                .debounce(220)
                .distinctUntilChanged()
                .collectLatest { query ->
                    val trimmed = query.trim()
                    if (trimmed.length < 2) {
                        _createSearchResults.value = NetworkResult.Empty
                        _isCreateSearching.value = false
                        return@collectLatest
                    }
                    _isCreateSearching.value = true
                    val center = _mapCenter.value
                    val result = searchRepository.search(
                        query = trimmed,
                        mapLat = center?.first,
                        mapLon = center?.second,
                        isOnline = connectivityObserver.isOnline.value,
                        ownerId = _currentOwnerId.value,
                        discoveredPlaces = _discoveredPlaces.value
                    )
                    _createSearchResults.value = result
                    _isCreateSearching.value = false
                }
        }
    }

    val isOnline: StateFlow<Boolean> = connectivityObserver.isOnline

    private val prefs = context.getSharedPreferences("temple_app_prefs", Context.MODE_PRIVATE)

    private val _currentOwnerId = MutableStateFlow("")
    val currentOwnerId: StateFlow<String> = _currentOwnerId.asStateFlow()

    fun setOwnerId(ownerId: String) {
        if (_currentOwnerId.value != ownerId) {
            _currentOwnerId.value = ownerId
            _selectedTripIdFilter.value = null
            lastQuickSuggestionsKey = null
        }
    }

    private val _themeMode = MutableStateFlow(
        try {
            ThemeMode.valueOf(prefs.getString("theme_mode", ThemeMode.DARK.name) ?: ThemeMode.DARK.name)
        } catch (_: Exception) {
            ThemeMode.DARK
        }
    )
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
        prefs.edit().putString("theme_mode", mode.name).apply()
    }

    private val _mapLat = MutableStateFlow(prefs.getFloat("map_lat", 18.5f).toDouble())
    val mapLat: StateFlow<Double> = _mapLat.asStateFlow()

    private val _mapLon = MutableStateFlow(prefs.getFloat("map_lon", 78.5f).toDouble())
    val mapLon: StateFlow<Double> = _mapLon.asStateFlow()

    private val _zoomLevel = MutableStateFlow(prefs.getFloat("map_zoom", 5.0f))
    val zoomLevel: StateFlow<Float> = _zoomLevel.asStateFlow()

    fun saveMapState(lat: Double, lon: Double, zoom: Float) {
        if (abs(_mapLat.value - lat) < 1e-5 && abs(_mapLon.value - lon) < 1e-5 && abs(_zoomLevel.value - zoom) < 1e-3) {
            return
        }
        _mapLat.value = lat
        _mapLon.value = lon
        _zoomLevel.value = zoom
        prefs.edit()
            .putFloat("map_lat", lat.toFloat())
            .putFloat("map_lon", lon.toFloat())
            .putFloat("map_zoom", zoom)
            .apply()
    }

    val allCategories: StateFlow<List<CategoryEntity>> = repository.allCategories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val allPlaces: StateFlow<List<PlaceEntity>> = _currentOwnerId
        .flatMapLatest { ownerId -> repository.getAllPlaces(ownerId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val allVisits: StateFlow<List<VisitEntity>> = _currentOwnerId
        .flatMapLatest { ownerId -> repository.getAllVisits(ownerId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val visitedVisits: StateFlow<List<VisitEntity>> = _currentOwnerId
        .flatMapLatest { ownerId -> repository.getVisitedVisits(ownerId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val wishlistVisits: StateFlow<List<VisitEntity>> = _currentOwnerId
        .flatMapLatest { ownerId -> repository.getWishlistVisits(ownerId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val allTrips: StateFlow<List<TripEntity>> = _currentOwnerId
        .flatMapLatest { ownerId -> repository.getAllTrips(ownerId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val placesCount: StateFlow<Int> = _currentOwnerId
        .flatMapLatest { ownerId -> repository.getPlacesCount(ownerId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val visitedCount: StateFlow<Int> = _currentOwnerId
        .flatMapLatest { ownerId -> repository.getVisitedCount(ownerId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val wishlistCount: StateFlow<Int> = _currentOwnerId
        .flatMapLatest { ownerId -> repository.getWishlistCount(ownerId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val allMediaLinks: StateFlow<List<MediaLinkEntity>> = _currentOwnerId
        .flatMapLatest { ownerId -> repository.getAllMediaLinks(ownerId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val mediaCount: StateFlow<Int> = _currentOwnerId
        .flatMapLatest { ownerId -> repository.getMediaCount(ownerId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val syncState: StateFlow<SyncState> = driveSyncManager.syncState

    private val _selectedCategoryId = MutableStateFlow<String?>(null)
    val selectedCategoryId: StateFlow<String?> = _selectedCategoryId.asStateFlow()

    private val _isSeeding = MutableStateFlow(false)
    val isSeeding: StateFlow<Boolean> = _isSeeding.asStateFlow()

    fun getLastSyncTimeString(): String = driveSyncManager.getLastSyncTimeString()

    fun syncWithDriveOnLaunch(userEmail: String?) {
        viewModelScope.launch {
            driveSyncManager.syncOnceOnAppLaunch(userEmail, ownerId = _currentOwnerId.value)
        }
    }

    fun triggerDriveSyncManual(userEmail: String?) {
        viewModelScope.launch {
            driveSyncManager.performSync(userEmail, isAppLaunch = false, ownerId = _currentOwnerId.value)
        }
    }

    fun backupToGoogleDrive(
        activity: Activity,
        userEmail: String?,
        preAuthorizedToken: String? = null,
        onResult: (DriveOperationResult) -> Unit
    ) {
        viewModelScope.launch {
            val result = driveSyncManager.backupToGoogleDrive(
                activity = activity,
                userEmail = userEmail,
                ownerId = _currentOwnerId.value,
                preAuthorizedToken = preAuthorizedToken
            )
            onResult(result)
        }
    }

    fun restoreFromGoogleDrive(
        activity: Activity,
        preAuthorizedToken: String? = null,
        onResult: (DriveOperationResult) -> Unit
    ) {
        viewModelScope.launch {
            val result = driveSyncManager.restoreFromGoogleDrive(
                activity = activity,
                preAuthorizedToken = preAuthorizedToken
            )
            onResult(result)
        }
    }

    fun extractDriveTokenFromIntent(activity: Activity, data: Intent?): String? {
        return driveSyncManager.extractAccessTokenFromIntent(activity, data)
    }

    fun selectCategory(categoryId: String?) {
        _selectedCategoryId.value = categoryId
    }

    fun seedSampleData() {
        viewModelScope.launch {
            _isSeeding.value = true
            repository.seedSampleTempleVisits(_currentOwnerId.value)
            _isSeeding.value = false
        }
    }

    fun addCustomCategory(name: String, iconName: String = "custom", colorHex: String = "#EA580C") {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.addCategory(name.trim(), iconName, colorHex)
        }
    }

    fun deleteCategory(categoryId: String) {
        viewModelScope.launch {
            repository.deleteCategory(categoryId)
        }
    }

    fun clearAllUserData() {
        viewModelScope.launch {
            repository.clearAllUserData(_currentOwnerId.value)
            repository.ensureDefaultCategories()
        }
    }

    fun addFullTempleVisit(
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
        userEmail: String? = null,
        photoUris: List<Uri> = emptyList()
    ) {
        viewModelScope.launch {
            val owner = _currentOwnerId.value
            val mediaEntities = withContext(Dispatchers.IO) {
                photoUris.map { uri ->
                    buildMediaLinkFromUri(visitId = "", uri = uri, defaultDate = startDate, ownerId = owner)
                }
            }

            repository.addFullVisitWithMedia(
                ownerId = owner,
                name = name,
                latitude = latitude,
                longitude = longitude,
                startDate = startDate,
                endDate = endDate,
                categoryIds = categoryIds,
                deity = deity,
                architecture = architecture,
                prayers = prayers,
                nearbyFood = nearbyFood,
                notes = notes,
                isWishlist = isWishlist,
                mediaLinks = mediaEntities
            )

            lastQuickSuggestionsKey = null
            driveSyncManager.performSync(userEmail, isAppLaunch = false, ownerId = owner)
        }
    }

    fun deleteVisit(visitId: String) {
        viewModelScope.launch {
            repository.deleteVisit(visitId)
            lastQuickSuggestionsKey = null
        }
    }

    fun getMediaLinksForVisit(visitId: String) = repository.getMediaLinksForVisit(visitId)

    fun linkGalleryMediaUris(visitId: String, uris: List<Uri>, fallbackDate: Long? = null, onComplete: ((Int) -> Unit)? = null) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val owner = _currentOwnerId.value
            val links = withContext(Dispatchers.IO) {
                uris.map { uri ->
                    buildMediaLinkFromUri(
                        visitId = visitId,
                        uri = uri,
                        defaultDate = fallbackDate ?: System.currentTimeMillis(),
                        ownerId = owner
                    )
                }
            }
            repository.insertMediaLinks(links)
            onComplete?.invoke(links.size)
        }
    }

    private fun buildMediaLinkFromUri(
        visitId: String,
        uri: Uri,
        defaultDate: Long,
        ownerId: String
    ): MediaLinkEntity {
        try {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) {}

        var detectedDate: Long? = null
        var hasGps = false
        var detectedLat: Double? = null
        var detectedLng: Double? = null

        val hasLocationPermission = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_MEDIA_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        try {
            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                val exifInterface = ExifInterface(inputStream)
                val dateStr = exifInterface.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                if (dateStr != null) {
                    try {
                        detectedDate = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.getDefault()).parse(dateStr)?.time
                    } catch (_: Exception) {}
                }
                val latLong = FloatArray(2)
                if (exifInterface.getLatLong(latLong)) {
                    hasGps = true
                    detectedLat = latLong[0].toDouble()
                    detectedLng = latLong[1].toDouble()
                }
            }

            if (!hasGps && hasLocationPermission && uri.scheme == "content" && uri.authority?.contains("media") == true) {
                context.contentResolver.openInputStream(MediaStore.setRequireOriginal(uri))?.use { inputStream ->
                    val exifInterface = ExifInterface(inputStream)
                    val latLong = FloatArray(2)
                    if (exifInterface.getLatLong(latLong)) {
                        hasGps = true
                        detectedLat = latLong[0].toDouble()
                        detectedLng = latLong[1].toDouble()
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "EXIF read warning: ${e.message}")
        }

        return MediaLinkEntity(
            visitId = visitId,
            type = MediaLinkType.GALLERY,
            externalId = uri.toString(),
            dateTaken = detectedDate ?: defaultDate,
            hasGps = hasGps,
            latitude = detectedLat,
            longitude = detectedLng,
            ownerId = ownerId
        )
    }

    fun linkGalleryMedia(
        visitId: String,
        uriString: String,
        dateTaken: Long? = null,
        hasGps: Boolean = false,
        latitude: Double? = null,
        longitude: Double? = null
    ) {
        viewModelScope.launch {
            val mediaLink = MediaLinkEntity(
                visitId = visitId,
                type = MediaLinkType.GALLERY,
                externalId = uriString,
                dateTaken = dateTaken ?: System.currentTimeMillis(),
                hasGps = hasGps,
                latitude = latitude,
                longitude = longitude,
                ownerId = _currentOwnerId.value
            )
            repository.addMediaLink(mediaLink)
        }
    }

    fun linkGooglePhotosMedia(visitId: String, linkOrId: String, dateTaken: Long? = null) {
        viewModelScope.launch {
            val mediaLink = MediaLinkEntity(
                visitId = visitId,
                type = MediaLinkType.GOOGLE_PHOTOS,
                externalId = linkOrId.trim(),
                dateTaken = dateTaken ?: System.currentTimeMillis(),
                hasGps = false,
                ownerId = _currentOwnerId.value
            )
            repository.addMediaLink(mediaLink)
        }
    }

    fun unlinkMedia(mediaLinkId: String) {
        viewModelScope.launch {
            repository.deleteMediaLink(mediaLinkId)
        }
    }

    fun toggleVisitState(visit: VisitEntity) {
        viewModelScope.launch {
            val newState = if (visit.state == VisitState.VISITED) VisitState.WISHLIST else VisitState.VISITED
            repository.updateVisit(visit.copy(state = newState))
        }
    }

    fun updateVisit(visit: VisitEntity) {
        viewModelScope.launch {
            repository.updateVisit(visit)
        }
    }

    fun assignVisitToTrip(visitId: String, tripId: String?) {
        viewModelScope.launch {
            val visit = allVisits.value.firstOrNull { it.id == visitId } ?: return@launch
            repository.updateVisit(visit.copy(tripId = tripId))
        }
    }

    fun createTrip(name: String, startDate: Long, endDate: Long?, notes: String? = null, onCreated: ((String) -> Unit)? = null) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val trip = repository.addTrip(_currentOwnerId.value, name.trim(), startDate, endDate, notes)
            onCreated?.invoke(trip.id)
        }
    }

    fun deleteTrip(tripId: String) {
        viewModelScope.launch {
            if (_selectedTripIdFilter.value == tripId) {
                _selectedTripIdFilter.value = null
            }
            allVisits.value.filter { it.tripId == tripId }.forEach { visit ->
                repository.updateVisit(visit.copy(tripId = null))
            }
            repository.deleteTrip(tripId)
        }
    }

    fun exportBackupJson(): String {
        return TempleRepository.serializeBackupPayload(
            ownerId = _currentOwnerId.value,
            places = allPlaces.value,
            visits = allVisits.value,
            categories = allCategories.value,
            trips = allTrips.value,
            mediaLinks = allMediaLinks.value
        )
    }

    // Storage Access Framework: Export backup to document Uri off main thread
    fun exportBackupToUri(context: Context, uri: Uri, onResult: (Result<Unit>) -> Unit) {
        viewModelScope.launch {
            try {
                val jsonString = withContext(Dispatchers.IO) {
                    val dbJson = repository.exportBackupJson(_currentOwnerId.value)
                    context.contentResolver.openOutputStream(uri)?.use { os ->
                        os.write(dbJson.toByteArray(Charsets.UTF_8))
                    } ?: throw IOException("Could not open destination storage document.")
                    dbJson
                }
                if (jsonString.isNotBlank()) {
                    onResult(Result.success(Unit))
                }
            } catch (e: Exception) {
                onResult(Result.failure(e))
            }
        }
    }

    fun parseBackupPreviewFromJson(jsonString: String): Result<BackupPreview> {
        return try {
            val root = JSONObject(jsonString)
            val visits = root.optJSONArray("visits")
            val places = root.optJSONArray("places")
            if (visits == null && places == null) {
                return Result.failure(IllegalArgumentException("File does not contain valid temple diary records."))
            }
            val visitsCount = visits?.length() ?: 0
            val placesCount = places?.length() ?: 0
            val mediaCount = (root.optJSONArray("mediaLinks") ?: root.optJSONArray("media_links"))?.length() ?: 0
            Result.success(BackupPreview(visitsCount, mediaCount, placesCount, jsonString))
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Invalid backup file: ${e.message ?: "Not valid JSON"}"))
        }
    }

    // Storage Access Framework: Inspect & validate document Uri asynchronously off main thread
    fun loadBackupPreviewFromUri(context: Context, uri: Uri, onResult: (Result<BackupPreview>) -> Unit) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    val jsonString = context.contentResolver.openInputStream(uri)?.use { inputStream ->
                        inputStream.bufferedReader(Charsets.UTF_8).readText()
                    } ?: throw IOException("Could not read backup file from device.")
                    parseBackupPreviewFromJson(jsonString)
                } catch (e: Exception) {
                    Result.failure(IllegalArgumentException("Invalid backup file: ${e.message ?: "Not valid JSON"}"))
                }
            }
            onResult(res)
        }
    }

    // Transactional import with proper placeId, categoryId, tripId, and visitId remapping
    fun importFromPreview(preview: BackupPreview, onResult: (Result<Int>) -> Unit) {
        viewModelScope.launch {
            try {
                val importedCount = withContext(Dispatchers.IO) {
                    repository.importBackupJson(_currentOwnerId.value, preview.jsonString)
                }
                lastQuickSuggestionsKey = null
                onResult(Result.success(importedCount))
            } catch (e: Exception) {
                Log.e(TAG, "Backup import error: ${e.message}", e)
                onResult(Result.failure(e))
            }
        }
    }

    companion object {
        private const val TAG = "TempleViewModel"
    }

    class Factory(
        private val context: Context,
        private val repository: TempleRepository,
        private val driveSyncManager: DriveSyncManager,
        private val connectivityObserver: ConnectivityObserver,
        private val searchRepository: SearchRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return TempleViewModel(context, repository, driveSyncManager, connectivityObserver, searchRepository) as T
        }
    }
}
