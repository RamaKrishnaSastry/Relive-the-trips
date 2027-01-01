package com.example.ui.map

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.CategoryEntity
import com.example.data.model.PlaceEntity
import com.example.data.model.VisitEntity
import com.example.data.model.VisitState
import com.example.data.network.NetworkResult
import com.example.data.places.DiscoveredPlace
import com.example.data.places.UnifiedSearchResult
import com.example.map.MapClusterItem
import com.example.map.MapClusterer
import com.example.map.MapPin
import com.example.ui.viewmodel.TempleViewModel
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.FolderOverlay
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import java.io.File
import kotlin.math.abs

private data class CameraMoveCommand(
    val id: Int,
    val lat: Double,
    val lon: Double,
    val zoom: Double? = null,
    val animate: Boolean = true
)

@SuppressLint("MissingPermission")
@Composable
fun NativeSatelliteMap(
    visits: List<VisitEntity>,
    places: List<PlaceEntity>,
    categories: List<CategoryEntity>,
    onRequestAddVisitAtCoordinates: (lat: Double, lng: Double, name: String) -> Unit,
    onOpenVisitDetail: (visitId: String) -> Unit,
    templeViewModel: TempleViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val isOnline by templeViewModel.isOnline.collectAsStateWithLifecycle()

    // Configure osmdroid using app private cacheDir & bounded disk tile cache
    remember(context) {
        val osmConfig = Configuration.getInstance()
        osmConfig.userAgentValue = "TempleMap/1.0 (Android)"
        val baseDir = File(context.cacheDir, "osmdroid")
        val tileCacheDir = File(baseDir, "tiles")
        baseDir.mkdirs()
        tileCacheDir.mkdirs()
        osmConfig.osmdroidBasePath = baseDir
        osmConfig.osmdroidTileCache = tileCacheDir
        osmConfig.tileFileSystemCacheMaxBytes = 128L * 1024L * 1024L
        osmConfig.tileFileSystemCacheTrimBytes = 96L * 1024L * 1024L
        osmConfig.tileDownloadThreads = 4
        true
    }

    var centerLat by remember { mutableDoubleStateOf(templeViewModel.mapLat.value) }
    var centerLon by remember { mutableDoubleStateOf(templeViewModel.mapLon.value) }
    var zoomLevel by remember { mutableFloatStateOf(templeViewModel.zoomLevel.value) }
    var cameraCommand by remember { mutableStateOf<CameraMoveCommand?>(null) }
    var clusterZoomBbox by remember { mutableStateOf<Pair<Int, BoundingBox>?>(null) }
    var commandSeq by remember { mutableIntStateOf(0) }

    val pendingCameraTarget by templeViewModel.pendingCameraTarget.collectAsStateWithLifecycle()
    LaunchedEffect(pendingCameraTarget) {
        val target = pendingCameraTarget ?: return@LaunchedEffect
        commandSeq += 1
        cameraCommand = CameraMoveCommand(
            id = commandSeq,
            lat = target.latitude,
            lon = target.longitude,
            zoom = target.zoom.toDouble(),
            animate = true
        )
        templeViewModel.clearPendingCameraTarget()
    }

    LaunchedEffect(centerLat, centerLon, zoomLevel) {
        kotlinx.coroutines.delay(300L)
        templeViewModel.saveMapState(centerLat, centerLon, zoomLevel)
    }

    var activeFilter by remember { mutableStateOf("ALL") }
    var selectedPin by remember { mutableStateOf<MapPin?>(null) }
    var droppedCoordinates by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var droppedPinName by remember { mutableStateOf("") }

    var isPinMode by remember { mutableStateOf(false) }
    var pinReverseName by remember { mutableStateOf("") }

    val searchQuery by templeViewModel.searchQuery.collectAsStateWithLifecycle()
    val searchResultsState by templeViewModel.searchResults.collectAsStateWithLifecycle()
    val quickSuggestions by templeViewModel.quickSuggestions.collectAsStateWithLifecycle()
    val isSearching by templeViewModel.isSearching.collectAsStateWithLifecycle()
    var selectedSearchResult by remember { mutableStateOf<UnifiedSearchResult?>(null) }
    var showSearchSuggestions by remember { mutableStateOf(false) }

    val discoveredPlaces by templeViewModel.discoveredPlaces.collectAsStateWithLifecycle()
    val religionFilter by templeViewModel.religionFilter.collectAsStateWithLifecycle()
    val isDiscovering by templeViewModel.isDiscovering.collectAsStateWithLifecycle()
    val discoveryResult by templeViewModel.discoveryResult.collectAsStateWithLifecycle()

    var showSearchThisArea by remember { mutableStateOf(false) }
    var lastSearchedLocation by remember { mutableStateOf<Triple<Double, Double, Float>?>(null) }
    var selectedDiscoveredPlace by remember { mutableStateOf<DiscoveredPlace?>(null) }

    // Reverse geocode live center when in Pin Mode (debounced 500ms)
    LaunchedEffect(isPinMode, centerLat, centerLon) {
        if (isPinMode) {
            kotlinx.coroutines.delay(500)
            pinReverseName = templeViewModel.reverseGeocode(centerLat, centerLon)
        }
    }

    // Reverse geocode long-pressed pin
    LaunchedEffect(droppedCoordinates) {
        val coords = droppedCoordinates
        if (coords != null) {
            droppedPinName = ""
            droppedPinName = templeViewModel.reverseGeocode(coords.first, coords.second)
        } else {
            droppedPinName = ""
        }
    }

    LaunchedEffect(centerLat, centerLon, zoomLevel, isPinMode) {
        if (zoomLevel >= 9.5f && !isPinMode) {
            val moved = lastSearchedLocation?.let { (lat, lon, zoom) ->
                abs(lat - centerLat) > 0.005 || abs(lon - centerLon) > 0.005 || abs(zoom - zoomLevel) > 0.5f
            } ?: true
            showSearchThisArea = moved
        } else {
            showSearchThisArea = false
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val offlineLimitedMsg = stringResource(R.string.offline_limited_results)
    val locationUnavailableMsg = stringResource(R.string.location_unavailable)
    val locationPermissionMsg = stringResource(R.string.location_permission_required)
    val addedToWishlistMsg = stringResource(R.string.added_to_wishlist)
    val noAreaTemplesMsg = stringResource(R.string.no_area_temples_found)
    val zoomInToSearchMsg = stringResource(R.string.zoom_in_to_search)

    LaunchedEffect(discoveryResult) {
        when (val res = discoveryResult) {
            is NetworkResult.Success -> {
                snackbarHostState.showSnackbar("Found ${res.data} sacred places in this area")
                templeViewModel.clearDiscoveryResult()
            }
            is NetworkResult.Empty -> {
                if (lastSearchedLocation != null && !isDiscovering) {
                    snackbarHostState.showSnackbar(noAreaTemplesMsg)
                    templeViewModel.clearDiscoveryResult()
                }
            }
            is NetworkResult.Error -> {
                snackbarHostState.showSnackbar(res.message)
                templeViewModel.clearDiscoveryResult()
            }
            is NetworkResult.Offline -> {
                snackbarHostState.showSnackbar(offlineLimitedMsg)
                templeViewModel.clearDiscoveryResult()
            }
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            try {
                val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
                val loc: Location? = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                    ?: locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                if (loc != null) {
                    commandSeq += 1
                    cameraCommand = CameraMoveCommand(commandSeq, loc.latitude, loc.longitude, 15.0, animate = true)
                } else {
                    Toast.makeText(context, locationUnavailableMsg, Toast.LENGTH_SHORT).show()
                }
            } catch (_: Exception) {
                Toast.makeText(context, locationUnavailableMsg, Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(context, locationPermissionMsg, Toast.LENGTH_SHORT).show()
        }
    }

    val visibleDiscoveredPlaces = remember(discoveredPlaces, religionFilter) {
        if (religionFilter == null) discoveredPlaces
        else discoveredPlaces.filter { it.religion?.contains(religionFilter!!, ignoreCase = true) == true }
    }

    val placesMap = remember(places) { places.associateBy { it.id } }
    val visitsMap = remember(visits) { visits.associateBy { it.id } }

    val allPins = remember(visits, placesMap) {
        visits.mapNotNull { visit ->
            val place = placesMap[visit.placeId] ?: return@mapNotNull null
            MapPin(
                id = visit.id,
                placeId = place.id,
                visitId = visit.id,
                name = place.name,
                latitude = place.latitude,
                longitude = place.longitude,
                isWishlist = visit.state == VisitState.WISHLIST,
                categoryIds = visit.categoryIds,
                deity = visit.deity,
                architecture = visit.architecture,
                notes = visit.notes,
                startDate = visit.startDate
            )
        }
    }

    val filteredPins = remember(allPins, activeFilter) {
        when (activeFilter) {
            "ALL" -> allPins
            "VISITED" -> allPins.filter { !it.isWishlist }
            "WISHLIST" -> allPins.filter { it.isWishlist }
            else -> allPins.filter { it.categoryIds.contains(activeFilter) }
        }
    }

    val clusterZoomStep = remember(zoomLevel) { (zoomLevel * 2f).toInt() }
    val clusterItems = remember(filteredPins, clusterZoomStep) {
        MapClusterer.clusterPins(filteredPins, zoomLevel)
    }

    val primaryColorInt = MaterialTheme.colorScheme.primary.toArgb()
    val tertiaryColorInt = MaterialTheme.colorScheme.tertiary.toArgb()
    val secondaryColorInt = MaterialTheme.colorScheme.secondary.toArgb()
    val discoverFillInt = MaterialTheme.colorScheme.surfaceVariant.toArgb()
    val discoverBorderInt = MaterialTheme.colorScheme.outline.toArgb()
    val discoverDotInt = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()

    val discoverOverlay = remember { FolderOverlay() }
    val clusterOverlay = remember { FolderOverlay() }
    val transientOverlay = remember { FolderOverlay() }

    val mapView = remember(context) {
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            minZoomLevel = 2.5
            maxZoomLevel = 19.0
            isTilesScaledToDpi = true
            isHorizontalMapRepetitionEnabled = true
            isVerticalMapRepetitionEnabled = false
            controller.setZoom(zoomLevel.toDouble().coerceIn(2.5, 19.0))
            controller.setCenter(GeoPoint(centerLat, centerLon))

            val eventsOverlay = MapEventsOverlay(object : MapEventsReceiver {
                override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                    showSearchSuggestions = false
                    if (!isPinMode) {
                        selectedPin = null
                        selectedDiscoveredPlace = null
                        selectedSearchResult = null
                        droppedCoordinates = null
                    }
                    return false
                }

                override fun longPressHelper(p: GeoPoint?): Boolean {
                    if (p != null && !isPinMode) {
                        droppedCoordinates = p.latitude to p.longitude
                        selectedPin = null
                        selectedDiscoveredPlace = null
                        selectedSearchResult = null
                        showSearchSuggestions = false
                    }
                    return true
                }
            })
            overlays.add(eventsOverlay)
            overlays.add(discoverOverlay)
            overlays.add(clusterOverlay)
            overlays.add(transientOverlay)
        }
    }

    // Sync lifecycle events cleanly with osmdroid MapView
    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onDetach()
        }
    }

    // Attach MapListener once to track pan/zoom state without fighting gestures
    DisposableEffect(mapView) {
        val listener = object : MapListener {
            override fun onScroll(event: ScrollEvent?): Boolean {
                val center = mapView.mapCenter
                centerLat = center.latitude
                centerLon = center.longitude
                return false
            }

            override fun onZoom(event: ZoomEvent?): Boolean {
                val center = mapView.mapCenter
                centerLat = center.latitude
                centerLon = center.longitude
                zoomLevel = mapView.zoomLevelDouble.toFloat().coerceIn(2.5f, 19.0f)
                return false
            }
        }
        mapView.addMapListener(listener)
        onDispose {
            mapView.removeMapListener(listener)
        }
    }

    // Sync OpenStreetMap online/offline mode
    LaunchedEffect(mapView, isOnline) {
        mapView.setUseDataConnection(isOnline)
        mapView.invalidate()
    }

    // Execute programmatic camera move commands cleanly
    LaunchedEffect(cameraCommand) {
        val cmd = cameraCommand ?: return@LaunchedEffect
        val point = GeoPoint(cmd.lat, cmd.lon)
        if (cmd.animate) {
            mapView.controller.animateTo(point, cmd.zoom, 350L)
        } else {
            cmd.zoom?.let { mapView.controller.setZoom(it) }
            mapView.controller.setCenter(point)
        }
    }

    LaunchedEffect(clusterZoomBbox) {
        val pair = clusterZoomBbox ?: return@LaunchedEffect
        mapView.zoomToBoundingBox(pair.second, true, 140, 18.0, 400L)
    }

    // Update discovered Overpass pins only when discovered list changes
    LaunchedEffect(mapView, visibleDiscoveredPlaces, discoverFillInt, discoverBorderInt, discoverDotInt) {
        discoverOverlay.items?.clear()
        val discoverIcon = OsmMarkerIcons.createDiscoverDrawable(
            context = context,
            fillColor = discoverFillInt,
            borderColor = discoverBorderInt,
            dotColor = discoverDotInt
        )
        visibleDiscoveredPlaces.forEach { dp ->
            val marker = Marker(mapView).apply {
                position = GeoPoint(dp.latitude, dp.longitude)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = discoverIcon
                setInfoWindow(null)
                setOnMarkerClickListener { _, _ ->
                    selectedDiscoveredPlace = dp
                    selectedSearchResult = null
                    selectedPin = null
                    droppedCoordinates = null
                    true
                }
            }
            discoverOverlay.add(marker)
        }
        mapView.invalidate()
    }

    // Update saved & clustered pins only when clusters change
    LaunchedEffect(mapView, clusterItems, primaryColorInt, tertiaryColorInt) {
        clusterOverlay.items?.clear()
        val visitedPinIcon = OsmMarkerIcons.createPinDrawable(context, primaryColorInt, isStar = false)
        val wishlistPinIcon = OsmMarkerIcons.createPinDrawable(context, tertiaryColorInt, isStar = true)

        clusterItems.forEach { item ->
            when (item) {
                is MapClusterItem.Cluster -> {
                    val clusterMarker = Marker(mapView).apply {
                        position = GeoPoint(item.latitude, item.longitude)
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                        icon = OsmMarkerIcons.createClusterDrawable(context, item.count, primaryColorInt)
                        setInfoWindow(null)
                        setOnMarkerClickListener { _, _ ->
                            val distinctPoints = item.pins.map { GeoPoint(it.latitude, it.longitude) }.distinctBy {
                                "${it.latitude},${it.longitude}"
                            }
                            if (distinctPoints.size <= 1) {
                                commandSeq += 1
                                cameraCommand = CameraMoveCommand(
                                    id = commandSeq,
                                    lat = item.latitude,
                                    lon = item.longitude,
                                    zoom = (mapView.zoomLevelDouble + 2.5).coerceAtMost(19.0)
                                )
                            } else {
                                commandSeq += 1
                                clusterZoomBbox = commandSeq to BoundingBox.fromGeoPoints(distinctPoints)
                            }
                            true
                        }
                    }
                    clusterOverlay.add(clusterMarker)
                }

                is MapClusterItem.SinglePin -> {
                    val pin = item.pin
                    val pinMarker = Marker(mapView).apply {
                        position = GeoPoint(pin.latitude, pin.longitude)
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                        icon = if (pin.isWishlist) wishlistPinIcon else visitedPinIcon
                        setInfoWindow(null)
                        setOnMarkerClickListener { _, _ ->
                            selectedPin = pin
                            selectedDiscoveredPlace = null
                            selectedSearchResult = null
                            droppedCoordinates = null
                            true
                        }
                    }
                    clusterOverlay.add(pinMarker)
                }
            }
        }
        mapView.invalidate()
    }

    // Update transient dropped / search result pins without touching cluster or discovered layers
    LaunchedEffect(mapView, droppedCoordinates, selectedSearchResult, secondaryColorInt) {
        transientOverlay.items?.clear()
        droppedCoordinates?.let { (dLat, dLon) ->
            val droppedMarker = Marker(mapView).apply {
                position = GeoPoint(dLat, dLon)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                icon = OsmMarkerIcons.createPinDrawable(context, secondaryColorInt, isStar = false)
                setInfoWindow(null)
                setOnMarkerClickListener { _, _ -> true }
            }
            transientOverlay.add(droppedMarker)
        }
        selectedSearchResult?.let { result ->
            val searchMarker = Marker(mapView).apply {
                position = GeoPoint(result.latitude, result.longitude)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                icon = OsmMarkerIcons.createPinDrawable(context, secondaryColorInt, isStar = false)
                setInfoWindow(null)
                setOnMarkerClickListener { _, _ -> true }
            }
            transientOverlay.add(searchMarker)
        }
        mapView.invalidate()
    }

    val triggerAreaSearch: () -> Unit = {
        val bbox = mapView.boundingBox
        val spanLat = abs(bbox.latNorth - bbox.latSouth)
        val spanLon = abs(bbox.lonEast - bbox.lonWest)
        if (spanLat > 1.8 || spanLon > 1.8) {
            coroutineScope.launch {
                snackbarHostState.showSnackbar(zoomInToSearchMsg)
            }
        } else {
            templeViewModel.discoverArea(bbox.latSouth, bbox.lonWest, bbox.latNorth, bbox.lonEast)
            lastSearchedLocation = Triple(centerLat, centerLon, zoomLevel)
            showSearchThisArea = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("native_satellite_map_container")
    ) {
        // Native OpenStreetMap MapView
        AndroidView(
            factory = { mapView },
            modifier = Modifier.fillMaxSize()
        )

        // Fixed crosshair pin in Pin Mode at exact screen center
        if (isPinMode) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.offset(y = (-22).dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Place,
                        contentDescription = stringResource(R.string.pin_mode_label),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(44.dp)
                    )
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.5f))
                    )
                }
            }
        }

        // Top search & filter chips (hidden in Pin Mode)
        if (!isPinMode) {
            MapSearchAndFiltersOverlay(
                searchQuery = searchQuery,
                searchResultsState = searchResultsState,
                quickSuggestions = quickSuggestions,
                isSearching = isSearching,
                showSearchSuggestions = showSearchSuggestions,
                religionFilter = religionFilter,
                activeFilter = activeFilter,
                categories = categories,
                showSearchThisArea = showSearchThisArea,
                isDiscovering = isDiscovering,
                onSearchFocusChange = { focused ->
                    if (focused) {
                        templeViewModel.loadQuickSuggestions(centerLat, centerLon)
                        showSearchSuggestions = true
                    }
                },
                onSearchQueryChange = {
                    templeViewModel.updateSearchQuery(it, centerLat, centerLon)
                    showSearchSuggestions = true
                },
                onSearchSubmit = {
                    templeViewModel.triggerSearchNow(searchQuery, centerLat, centerLon)
                    showSearchSuggestions = true
                },
                onClearSearch = {
                    templeViewModel.updateSearchQuery("", centerLat, centerLon)
                    showSearchSuggestions = false
                },
                onSelectSearchResult = { item ->
                    selectedSearchResult = item
                    selectedPin = null
                    selectedDiscoveredPlace = null
                    droppedCoordinates = null
                    showSearchSuggestions = false
                    commandSeq += 1
                    cameraCommand = CameraMoveCommand(commandSeq, item.latitude, item.longitude, 15.5, animate = true)
                },
                onToggleReligionFilter = {
                    templeViewModel.setReligionFilter(if (religionFilter == "hindu") null else "hindu")
                },
                onSelectFilter = { activeFilter = it },
                onSearchThisArea = triggerAreaSearch
            )
        }

        // Floating Action Buttons (Map Controls)
        if (!isPinMode) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = 28.dp)
                    .navigationBarsPadding(),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FloatingActionButton(
                    onClick = {
                        locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    },
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(48.dp),
                    shape = CircleShape
                ) {
                    Icon(
                        imageVector = Icons.Default.MyLocation,
                        contentDescription = stringResource(R.string.my_location),
                        modifier = Modifier.size(22.dp)
                    )
                }

                FloatingActionButton(
                    onClick = {
                        selectedPin = null
                        selectedDiscoveredPlace = null
                        selectedSearchResult = null
                        droppedCoordinates = null
                        isPinMode = true
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(56.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = stringResource(R.string.pin_mode_label),
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        } else {
            FloatingActionButton(
                onClick = {
                    onRequestAddVisitAtCoordinates(centerLat, centerLon, pinReverseName)
                    isPinMode = false
                },
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 56.dp, end = 20.dp)
                    .size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CenterFocusStrong,
                    contentDescription = stringResource(R.string.confirm),
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        // Snackbar Host
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 100.dp)
        )

        // Pin Mode Bottom Card
        AnimatedVisibility(
            visible = isPinMode,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            PinModeBottomCard(
                placeName = pinReverseName,
                latitude = centerLat,
                longitude = centerLon,
                onNudge = { latDelta, lonDelta ->
                    val newLat = (centerLat + latDelta).coerceIn(-85.0, 85.0)
                    val newLon = centerLon + lonDelta
                    centerLat = newLat
                    centerLon = newLon
                    commandSeq += 1
                    cameraCommand = CameraMoveCommand(commandSeq, newLat, newLon, animate = false)
                },
                onConfirm = {
                    onRequestAddVisitAtCoordinates(centerLat, centerLon, pinReverseName)
                    isPinMode = false
                },
                onCancel = { isPinMode = false }
            )
        }

        // Discovered Place Selection Sheet
        AnimatedVisibility(
            visible = selectedDiscoveredPlace != null && !isPinMode,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            selectedDiscoveredPlace?.let { result ->
                DiscoveredPlaceSheet(
                    place = result,
                    onClose = { selectedDiscoveredPlace = null },
                    onAddVisit = {
                        onRequestAddVisitAtCoordinates(result.latitude, result.longitude, result.name)
                        selectedDiscoveredPlace = null
                    },
                    onAddWishlist = {
                        templeViewModel.addFullTempleVisit(
                            name = result.name,
                            latitude = result.latitude,
                            longitude = result.longitude,
                            startDate = System.currentTimeMillis(),
                            endDate = null,
                            categoryIds = emptyList(),
                            deity = result.religion ?: "",
                            architecture = result.denomination ?: "",
                            prayers = "",
                            nearbyFood = "",
                            notes = "Discovered via OpenStreetMap Overpass",
                            isWishlist = true
                        )
                        selectedDiscoveredPlace = null
                        Toast.makeText(context, addedToWishlistMsg, Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }

        // Saved Pin Bottom Sheet
        AnimatedVisibility(
            visible = selectedPin != null && !isPinMode,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            selectedPin?.let { pin ->
                SavedPinSheet(
                    pin = pin,
                    visit = visitsMap[pin.visitId],
                    onClose = { selectedPin = null },
                    onOpenVisitDetail = onOpenVisitDetail
                )
            }
        }

        // Search Result Selection Sheet
        AnimatedVisibility(
            visible = selectedSearchResult != null && !isPinMode,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            selectedSearchResult?.let { result ->
                SearchResultSheet(
                    result = result,
                    onClose = { selectedSearchResult = null },
                    onAddVisit = {
                        onRequestAddVisitAtCoordinates(result.latitude, result.longitude, result.name)
                        selectedSearchResult = null
                    },
                    onAddWishlist = {
                        templeViewModel.addFullTempleVisit(
                            name = result.name,
                            latitude = result.latitude,
                            longitude = result.longitude,
                            startDate = System.currentTimeMillis(),
                            endDate = null,
                            categoryIds = emptyList(),
                            deity = "",
                            architecture = "",
                            prayers = "",
                            nearbyFood = "",
                            notes = "Quick saved from search",
                            isWishlist = true
                        )
                        selectedSearchResult = null
                        Toast.makeText(context, addedToWishlistMsg, Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }

        // Long-press Dropped Pin Sheet
        AnimatedVisibility(
            visible = droppedCoordinates != null && !isPinMode,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            droppedCoordinates?.let { (dLat, dLon) ->
                val defaultTitle = stringResource(R.string.dropped_pin_title)
                DroppedPinSheet(
                    placeName = droppedPinName,
                    latitude = dLat,
                    longitude = dLon,
                    onClose = { droppedCoordinates = null },
                    onAddVisit = {
                        onRequestAddVisitAtCoordinates(dLat, dLon, droppedPinName.ifBlank { defaultTitle })
                        droppedCoordinates = null
                    },
                    onAddWishlist = {
                        templeViewModel.addFullTempleVisit(
                            name = droppedPinName.ifBlank { defaultTitle },
                            latitude = dLat,
                            longitude = dLon,
                            startDate = System.currentTimeMillis(),
                            endDate = null,
                            categoryIds = emptyList(),
                            deity = "",
                            architecture = "",
                            prayers = "",
                            nearbyFood = "",
                            notes = "",
                            isWishlist = true
                        )
                        droppedCoordinates = null
                        Toast.makeText(context, addedToWishlistMsg, Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }
    }
}
