package com.example.ui.visits

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TempleHindu
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.CategoryEntity
import com.example.data.network.NetworkResult
import com.example.data.places.SearchResultType
import com.example.data.places.TemplePlacesCatalog
import com.example.data.places.UnifiedSearchResult
import com.example.ui.viewmodel.TempleViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CreateVisitSheet(
    initialLatitude: Double? = null,
    initialLongitude: Double? = null,
    initialName: String = "",
    categories: List<CategoryEntity>,
    templeViewModel: TempleViewModel,
    onDismiss: () -> Unit,
    onSaveVisit: (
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
        photoUris: List<Uri>
    ) -> Unit,
    onOpenAddCustomCategory: () -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    val searchQuery by templeViewModel.createSearchQuery.collectAsStateWithLifecycle()
    val searchResultsState by templeViewModel.createSearchResults.collectAsStateWithLifecycle()
    val quickSuggestions by templeViewModel.quickSuggestions.collectAsStateWithLifecycle()
    val isSearching by templeViewModel.isCreateSearching.collectAsStateWithLifecycle()

    var showSearchResults by remember { mutableStateOf(false) }

    var placeName by remember { mutableStateOf(initialName) }
    var latStr by remember { mutableStateOf(initialLatitude?.toString() ?: "") }
    var lngStr by remember { mutableStateOf(initialLongitude?.toString() ?: "") }

    LaunchedEffect(initialName) {
        templeViewModel.updateCreateSearchQuery(initialName)
        templeViewModel.loadQuickSuggestions()
    }

    var startDateMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showStartDatePicker by remember { mutableStateOf(false) }

    val selectedPhotoUris = remember { mutableStateListOf<Uri>() }
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 8)
    ) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                if (!selectedPhotoUris.contains(uri)) {
                    selectedPhotoUris.add(uri)
                }
            }
            Toast.makeText(context, "${uris.size} photo(s) attached", Toast.LENGTH_SHORT).show()
        }
    }

    val selectedCategoryIds = remember {
        mutableStateListOf<String>().apply {
            val defaultCat = categories.firstOrNull { it.id == "cat_temples" } ?: categories.firstOrNull()
            if (defaultCat != null) add(defaultCat.id)
        }
    }

    var isWishlist by remember { mutableStateOf(false) }
    var showMoreDetails by remember { mutableStateOf(false) }

    var deity by remember { mutableStateOf("") }
    var architecture by remember { mutableStateOf("") }
    var prayers by remember { mutableStateOf("") }
    var nearbyFood by remember { mutableStateOf("") }
    var generalNotes by remember { mutableStateOf("") }

    val dateFormatter = remember { SimpleDateFormat("MMMM d, yyyy", Locale.getDefault()) }

    if (showStartDatePicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = startDateMillis)
        DatePickerDialog(
            onDismissRequest = { showStartDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { startDateMillis = it }
                    showStartDatePicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showStartDatePicker = false }) { Text(stringResource(R.string.cancel)) }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            shadowElevation = 20.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 48.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Drag Handle
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(40.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.outline)
                    )
                }

                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "New Temple Visit",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = "Record a sacred place in your atlas",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = stringResource(R.string.close),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // 1. Place Finder & Custom Name Field
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val selectItem: (UnifiedSearchResult) -> Unit = { item ->
                        placeName = item.name
                        templeViewModel.updateCreateSearchQuery(item.name)
                        latStr = item.latitude.toString()
                        lngStr = item.longitude.toString()
                        val catalogMatch = TemplePlacesCatalog.findMatch(item.name, item.latitude, item.longitude)
                        if (catalogMatch != null) {
                            if (deity.isBlank()) deity = catalogMatch.deity
                            if (architecture.isBlank()) architecture = catalogMatch.architecture
                            if (nearbyFood.isBlank()) nearbyFood = catalogMatch.nearbyFood
                        } else if (nearbyFood.isBlank() && item.cityState != null) {
                            nearbyFood = "Try food in ${item.cityState}"
                        }
                        showSearchResults = false
                        focusManager.clearFocus()
                        keyboardController?.hide()
                    }

                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { typed ->
                            placeName = typed
                            templeViewModel.updateCreateSearchQuery(typed)
                            showSearchResults = true
                        },
                        label = { Text("Search Place / Temple *") },
                        leadingIcon = {
                            Icon(Icons.Default.Search, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        },
                        trailingIcon = {
                            if (isSearching) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            } else if (searchQuery.isNotBlank()) {
                                IconButton(onClick = {
                                    placeName = ""
                                    templeViewModel.updateCreateSearchQuery("")
                                    showSearchResults = true
                                }) {
                                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.clear), modifier = Modifier.size(18.dp))
                                }
                            }
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                templeViewModel.triggerCreateSearchNow(searchQuery)
                                showSearchResults = true
                                keyboardController?.hide()
                            }
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { state ->
                                if (state.isFocused) {
                                    templeViewModel.loadQuickSuggestions()
                                    showSearchResults = true
                                }
                            }
                            .testTag("place_search_input")
                    )

                    if (latStr.toDoubleOrNull() != null && lngStr.toDoubleOrNull() != null) {
                        Text(
                            text = "Coordinates: %.5f, %.5f".format(Locale.US, latStr.toDouble(), lngStr.toDouble()),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    } else {
                        Text(
                            text = "Search by temple, city, deity, or coordinates (lat, lon) to lock pin.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }

                    if (showSearchResults) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                            shadowElevation = 6.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp)
                        ) {
                            if (searchQuery.trim().length < 2) {
                                if (quickSuggestions.isNotEmpty()) {
                                    Column(
                                        modifier = Modifier
                                            .padding(8.dp)
                                            .verticalScroll(rememberScrollState()),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        SearchSectionLabel(stringResource(R.string.suggested_places))
                                        quickSuggestions.forEach { item ->
                                            SearchResultRow(item) { selectItem(item) }
                                        }
                                    }
                                }
                            } else {
                                when (val state = searchResultsState) {
                                    is NetworkResult.Success -> {
                                        val results = state.data.take(10)
                                        Column(
                                            modifier = Modifier
                                                .padding(8.dp)
                                                .verticalScroll(rememberScrollState()),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            if (isSearching) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    CircularProgressIndicator(
                                                        modifier = Modifier.size(14.dp),
                                                        strokeWidth = 2.dp,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                    Text(
                                                        text = stringResource(R.string.searching_openstreetmap),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                            val saved = results.filter { it.type == SearchResultType.SAVED }
                                            val temples = results.filter { it.type == SearchResultType.TEMPLE }
                                            val others = results.filter { it.type != SearchResultType.SAVED && it.type != SearchResultType.TEMPLE }

                                            if (saved.isNotEmpty()) {
                                                SearchSectionLabel(stringResource(R.string.section_saved))
                                                for (item in saved) {
                                                    SearchResultRow(item) { selectItem(item) }
                                                }
                                            }
                                            if (temples.isNotEmpty()) {
                                                SearchSectionLabel(stringResource(R.string.section_temples))
                                                for (item in temples) {
                                                    SearchResultRow(item) { selectItem(item) }
                                                }
                                            }
                                            if (others.isNotEmpty()) {
                                                SearchSectionLabel(stringResource(R.string.section_more_places))
                                                for (item in others) {
                                                    SearchResultRow(item) { selectItem(item) }
                                                }
                                            }
                                        }
                                    }
                                    is NetworkResult.Empty -> {
                                        if (isSearching) {
                                            Column(
                                                modifier = Modifier.padding(16.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                repeat(3) {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .height(40.dp)
                                                            .clip(RoundedCornerShape(10.dp))
                                                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                                                    )
                                                }
                                            }
                                        } else {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(16.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally
                                            ) {
                                                Text(stringResource(R.string.no_places_found), style = MaterialTheme.typography.bodyMedium)
                                                Text(
                                                    stringResource(R.string.no_places_hint),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                    is NetworkResult.Offline -> {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(16.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(
                                                stringResource(R.string.offline_saved_only),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                    else -> {
                                        if (isSearching) {
                                            Column(
                                                modifier = Modifier.padding(16.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                repeat(3) {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .height(40.dp)
                                                            .clip(RoundedCornerShape(10.dp))
                                                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 2. Date Picker Card
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { showStartDatePicker = true }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.CalendarMonth,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Visit Date", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(dateFormatter.format(Date(startDateMillis)), style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }

                // 3. Photo Picker
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                    ) {
                        Icon(
                            imageVector = if (selectedPhotoUris.isNotEmpty()) Icons.Default.CheckCircle else Icons.Default.PhotoCamera,
                            contentDescription = null,
                            tint = if (selectedPhotoUris.isNotEmpty()) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            if (selectedPhotoUris.isNotEmpty()) "${selectedPhotoUris.size} Photo(s) Attached"
                            else "Pick from Gallery / Photos"
                        )
                    }
                    if (selectedPhotoUris.isNotEmpty()) {
                        IconButton(
                            onClick = { selectedPhotoUris.clear() }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.clear),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                // 4. Wishlist Toggle Card
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isWishlist) MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Bookmark,
                                contentDescription = null,
                                tint = if (isWishlist) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text("Save to Wishlist", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Plan for a future visit",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = isWishlist,
                            onCheckedChange = { isWishlist = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.onTertiary,
                                checkedTrackColor = MaterialTheme.colorScheme.tertiary
                            )
                        )
                    }
                }

                // 5. Collapsible Temple Details
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { showMoreDetails = !showMoreDetails }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Temple details & notes", style = MaterialTheme.typography.titleSmall)
                        Icon(
                            imageVector = if (showMoreDetails) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = null
                        )
                    }
                }

                AnimatedVisibility(visible = showMoreDetails) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        Text("Categories", style = MaterialTheme.typography.labelLarge)
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            categories.forEach { cat ->
                                val isSelected = selectedCategoryIds.contains(cat.id)
                                FilterChip(
                                    selected = isSelected,
                                    onClick = {
                                        if (isSelected) selectedCategoryIds.remove(cat.id)
                                        else selectedCategoryIds.add(cat.id)
                                    },
                                    label = { Text(cat.name) },
                                    shape = CircleShape
                                )
                            }
                        }

                        OutlinedTextField(
                            value = deity,
                            onValueChange = { deity = it },
                            label = { Text("Presiding Deity (optional)") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = architecture,
                            onValueChange = { architecture = it },
                            label = { Text("Architecture (optional)") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = prayers,
                            onValueChange = { prayers = it },
                            label = { Text("Prayers / Sankalpam (optional)") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = nearbyFood,
                            onValueChange = { nearbyFood = it },
                            label = { Text("Nearby Food / Prasadam (optional)") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = generalNotes,
                            onValueChange = { generalNotes = it },
                            label = { Text("Notes (optional)") },
                            minLines = 2,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Save Button
                Button(
                    onClick = {
                        val lat = latStr.toDoubleOrNull() ?: return@Button
                        val lng = lngStr.toDoubleOrNull() ?: return@Button

                        onSaveVisit(
                            placeName.ifBlank { "Temple" },
                            lat,
                            lng,
                            startDateMillis,
                            null,
                            selectedCategoryIds.toList(),
                            deity,
                            architecture,
                            prayers,
                            nearbyFood,
                            generalNotes.trim(),
                            isWishlist,
                            selectedPhotoUris.toList()
                        )
                        Toast.makeText(context, "Visit saved successfully", Toast.LENGTH_SHORT).show()
                    },
                    enabled = placeName.isNotBlank() && latStr.toDoubleOrNull() != null && lngStr.toDoubleOrNull() != null,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("save_visit_confirm_button")
                ) {
                    Text(
                        stringResource(R.string.save),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun SearchSectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
    )
}

@Composable
private fun SearchResultRow(result: UnifiedSearchResult, onClick: () -> Unit) {
    val icon = when (result.type) {
        SearchResultType.SAVED -> Icons.Default.Place
        SearchResultType.TEMPLE -> Icons.Default.TempleHindu
        SearchResultType.CITY -> Icons.Default.LocationCity
        else -> Icons.Default.Place
    }
    val distLabel = result.distanceKm?.let { km ->
        when {
            km < 1.0 -> "${(km * 1000).toInt()} m"
            km < 100.0 -> String.format(Locale.US, "%.1f km", km)
            else -> "${km.toInt()} km"
        }
    }
    val locationStr = listOfNotNull(result.cityState, result.country)
        .joinToString(", ")
        .ifBlank {
            result.displayName.takeIf { !it.equals(result.name, ignoreCase = true) } ?: ""
        }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (result.type == SearchResultType.SAVED) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = result.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (locationStr.isNotBlank()) {
                    Text(
                        text = locationStr,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (distLabel != null) {
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = distLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}
