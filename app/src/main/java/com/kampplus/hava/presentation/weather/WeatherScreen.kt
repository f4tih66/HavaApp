package com.kampplus.hava.presentation.weather

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kampplus.hava.R
import com.kampplus.hava.domain.model.CityLocation
import com.kampplus.hava.presentation.common.EmptyOrErrorState
import com.kampplus.hava.presentation.common.SectionTitle
import com.kampplus.hava.presentation.common.PopularCities
import com.kampplus.hava.presentation.model.ActivityScoreUiModel
import com.kampplus.hava.presentation.model.AqiLevel
import com.kampplus.hava.presentation.model.DailyItemUiModel
import com.kampplus.hava.presentation.model.HourlyItemUiModel
import com.kampplus.hava.presentation.model.OutfitCardUiModel
import com.kampplus.hava.presentation.model.WeatherDetailsUiModel
import com.kampplus.hava.presentation.model.WeatherUiModel
import com.kampplus.hava.presentation.theme.HavaTheme

@Composable
fun WeatherRoute(
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    viewModel: WeatherViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LifecycleResumeEffect(viewModel) {
        viewModel.onEvent(WeatherEvent.ScreenResumed)
        onPauseOrDispose { }
    }

    val undoLabel = stringResource(R.string.msg_undo)
    val messageTexts = MessageTexts(
        added = stringResource(R.string.msg_favorite_added),
        removed = stringResource(R.string.msg_favorite_removed),
        locationDenied = stringResource(R.string.msg_location_denied)
    )
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            when (message) {
                is WeatherMessage.FavoriteAdded ->
                    snackbarHostState.showSnackbar(messageTexts.added.format(message.cityName))
                is WeatherMessage.FavoriteRemoved -> {
                    val result = snackbarHostState.showSnackbar(
                        message = messageTexts.removed.format(message.cityName),
                        actionLabel = undoLabel
                    )
                    if (result == SnackbarResult.ActionPerformed) viewModel.onEvent(WeatherEvent.UndoFavoriteRemoval(message.cityId))
                }
                is WeatherMessage.Error -> snackbarHostState.showSnackbar(message.text)
                WeatherMessage.LocationPermissionDenied -> snackbarHostState.showSnackbar(messageTexts.locationDenied)
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onEvent(if (granted) WeatherEvent.UseMyLocation else WeatherEvent.LocationPermissionDenied)
    }
    val requestLocation = {
        val granted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) viewModel.onEvent(WeatherEvent.UseMyLocation)
        else permissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
    }
    val shareChooserTitle = stringResource(R.string.share_chooser)

    WeatherScreen(
        state = state,
        onEvent = viewModel::onEvent,
        onRequestLocation = requestLocation,
        onShare = { text ->
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            context.startActivity(Intent.createChooser(send, shareChooserTitle))
        },
        modifier = modifier
    )
}

private data class MessageTexts(val added: String, val removed: String, val locationDenied: String)

@Composable
fun WeatherScreen(
    state: WeatherUiState,
    onEvent: (WeatherEvent) -> Unit,
    onRequestLocation: () -> Unit,
    onShare: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    var searchFocused by rememberSaveable { mutableStateOf(false) }
    val showSearchPanel = state.search.isActive || (searchFocused && state.recentCities.isNotEmpty())

    BackHandler(enabled = showSearchPanel || searchFocused) {
        onEvent(WeatherEvent.ClearSearch)
        focusManager.clearFocus()
    }

    Column(modifier = modifier.fillMaxSize()) {
        SearchBarRow(
            query = state.search.query,
            isLocating = state.isLocating,
            onQueryChange = { onEvent(WeatherEvent.QueryChanged(it)) },
            onClear = {
                onEvent(WeatherEvent.ClearSearch)
                focusManager.clearFocus()
            },
            onFocusChange = { searchFocused = it },
            onLocationClick = {
                focusManager.clearFocus()
                onRequestLocation()
            }
        )

        if (showSearchPanel) {
            SearchPanel(
                search = state.search,
                recentCities = state.recentCities,
                onCityClick = { city ->
                    focusManager.clearFocus()
                    onEvent(WeatherEvent.CitySelected(city))
                },
                onClearRecent = { onEvent(WeatherEvent.ClearRecentCities) }
            )
        } else {
            when (val content = state.content) {
                WeatherContent.Welcome -> WelcomeContent(
                    isLocating = state.isLocating,
                    onUseLocation = onRequestLocation,
                    onCityClick = { onEvent(WeatherEvent.CitySelected(it)) }
                )
                WeatherContent.Loading -> LoadingContent()
                is WeatherContent.Error -> EmptyOrErrorState(
                    emoji = "⚠️",
                    title = content.title,
                    message = content.message,
                    actionLabel = if (content.isRetryable) stringResource(R.string.retry) else null,
                    onAction = { onEvent(WeatherEvent.Retry) }
                )
                is WeatherContent.Loaded -> LoadedContent(
                    model = content.model,
                    isRefreshing = state.isRefreshing,
                    isFavorite = state.isFavorite,
                    isFavoriteBusy = state.isFavoriteBusy,
                    useFahrenheit = state.useFahrenheit,
                    onEvent = onEvent,
                    onShare = onShare
                )
            }
        }
    }
}

@Composable
private fun SearchBarRow(
    query: String,
    isLocating: Boolean,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    onFocusChange: (Boolean) -> Unit,
    onLocationClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier
                .weight(1f)
                .testTag("search_field")
                .onFocusChanged { onFocusChange(it.isFocused) },
            placeholder = { Text(stringResource(R.string.search_hint)) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = onClear) {
                        Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.search_clear))
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { })
        )
        Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            if (isLocating) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
            } else {
                IconButton(onClick = onLocationClick) {
                    Icon(
                        Icons.Filled.LocationOn,
                        contentDescription = stringResource(R.string.use_my_location),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchPanel(
    search: SearchUiState,
    recentCities: List<CityLocation>,
    onCityClick: (CityLocation) -> Unit,
    onClearRecent: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .testTag("search_panel"),
        contentPadding = PaddingValues(bottom = 16.dp)
    ) {
        if (!search.isActive) {
            item(key = "recent_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.search_recent),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onClearRecent) { Text(stringResource(R.string.search_recent_clear)) }
                }
            }
            items(recentCities, key = { "recent_${it.id}" }) { city ->
                CityListItem(city = city, onClick = { onCityClick(city) })
            }
            return@LazyColumn
        }

        when {
            search.isSearching -> item(key = "searching") {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
            }
            search.errorMessage != null -> item(key = "error") {
                Text(
                    text = search.errorMessage,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp)
                )
            }
            search.showNoResults -> item(key = "no_results") {
                Text(
                    text = stringResource(R.string.search_no_results, search.query.trim()),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }
        items(search.results, key = { it.id }) { city ->
            CityListItem(city = city, onClick = { onCityClick(city) })
        }
    }
}

@Composable
private fun CityListItem(city: CityLocation, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(city.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            val subtitle = listOf(city.admin1, city.country)
                .filter { it.isNotBlank() && it != city.name }
                .joinToString(", ")
            if (subtitle.isNotEmpty()) Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        leadingContent = { Icon(Icons.Filled.LocationOn, contentDescription = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WelcomeContent(
    isLocating: Boolean,
    onUseLocation: () -> Unit,
    onCityClick: (CityLocation) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("welcome"),
        contentPadding = PaddingValues(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Text(text = "⛅", style = MaterialTheme.typography.displayLarge)
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.welcome_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() }
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.welcome_body),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(24.dp))
            Button(onClick = onUseLocation, enabled = !isLocating, modifier = Modifier.fillMaxWidth()) {
                if (isLocating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.locating))
                } else {
                    Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.use_my_location))
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.welcome_privacy),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(28.dp))
            Text(
                text = stringResource(R.string.welcome_popular),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PopularCities.list.forEach { city ->
                    SuggestionChip(onClick = { onCityClick(city) }, label = { Text(city.name) })
                }
            }
        }
    }
}

@Composable
private fun LoadingContent() {
    Box(modifier = Modifier.fillMaxSize().testTag("loading"), contentAlignment = Alignment.Center) {
        val description = stringResource(R.string.loading)
        CircularProgressIndicator(modifier = Modifier.semantics { contentDescription = description })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LoadedContent(
    model: WeatherUiModel,
    isRefreshing: Boolean,
    isFavorite: Boolean,
    isFavoriteBusy: Boolean,
    useFahrenheit: Boolean,
    onEvent: (WeatherEvent) -> Unit,
    onShare: (String) -> Unit
) {
    val currentOnEvent by rememberUpdatedState(onEvent)
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = { currentOnEvent(WeatherEvent.Refresh) },
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("weather_content"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (model.isOffline) {
                item(key = "offline") { OfflineBanner(updatedAt = model.updatedAt) }
            }
            item(key = "hero") {
                HeroCard(
                    model = model,
                    isFavorite = isFavorite,
                    isFavoriteBusy = isFavoriteBusy,
                    useFahrenheit = useFahrenheit,
                    onToggleFavorite = { onEvent(WeatherEvent.ToggleFavorite) },
                    onSetUnit = { onEvent(WeatherEvent.SetUnit(it)) },
                    onShare = { onShare(model.shareText) }
                )
            }
            item(key = "assistant") { OutfitAssistantCard(model.outfit) }
            item(key = "hourly_title") { SectionTitle(stringResource(R.string.section_hourly)) }
            item(key = "hourly") { HourlyRow(model.hourly) }
            if (model.daily.isNotEmpty()) {
                item(key = "daily_title") { SectionTitle(stringResource(R.string.section_daily)) }
                item(key = "daily") { DailyCard(model.daily) }
            }
            item(key = "details_title") { SectionTitle(stringResource(R.string.section_details)) }
            item(key = "details") { DetailsGrid(model.details) }
            item(key = "activities_title") { SectionTitle(stringResource(R.string.section_activities)) }
            items(model.activityScores, key = { it.id }) { ActivityScoreCard(it) }
            item(key = "attribution") {
                Text(
                    text = stringResource(R.string.attribution),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun OfflineBanner(updatedAt: String) {
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().testTag("offline_banner")
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Warning, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.offline_banner, updatedAt), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun HeroCard(
    model: WeatherUiModel,
    isFavorite: Boolean,
    isFavoriteBusy: Boolean,
    useFahrenheit: Boolean,
    onToggleFavorite: () -> Unit,
    onSetUnit: (Boolean) -> Unit,
    onShare: () -> Unit
) {
    val onHero = Color.White
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(HavaTheme.heroBrush(model.isDay))
            .padding(20.dp)
            .testTag("hero_card")
    ) {
        Column {
            Row(verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = model.city.name,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = onHero,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() }
                    )
                    if (model.regionSubtitle.isNotEmpty()) {
                        Text(
                            text = model.regionSubtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = onHero.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = stringResource(R.string.local_time, model.localTime),
                        style = MaterialTheme.typography.bodySmall,
                        color = onHero.copy(alpha = 0.75f)
                    )
                }
                IconButton(onClick = onShare) {
                    Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.share), tint = onHero)
                }
                IconButton(
                    onClick = onToggleFavorite,
                    enabled = !isFavoriteBusy,
                    modifier = Modifier.testTag("favorite_button")
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = stringResource(
                            if (isFavorite) R.string.favorite_remove else R.string.favorite_add
                        ),
                        tint = if (isFavorite) Color(0xFFFF8A80) else onHero
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = model.temperature,
                    style = MaterialTheme.typography.displayLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = onHero,
                    modifier = Modifier.testTag("hero_temperature")
                )
                Spacer(Modifier.weight(1f))
                Text(text = model.conditionEmoji, style = MaterialTheme.typography.displayMedium)
            }
            Text(
                text = model.conditionLabel,
                style = MaterialTheme.typography.titleMedium,
                color = onHero
            )
            Text(
                text = stringResource(R.string.feels_like, model.feelsLike) + " · " +
                    stringResource(R.string.high_low, model.high, model.low),
                style = MaterialTheme.typography.bodyMedium,
                color = onHero.copy(alpha = 0.85f)
            )
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.updated_at, model.updatedAt),
                    style = MaterialTheme.typography.labelMedium,
                    color = onHero.copy(alpha = 0.75f),
                    modifier = Modifier.weight(1f)
                )
                UnitToggle(useFahrenheit = useFahrenheit, onSetUnit = onSetUnit)
            }
        }
    }
}

@Composable
private fun UnitToggle(useFahrenheit: Boolean, onSetUnit: (Boolean) -> Unit) {
    val description = stringResource(R.string.unit_toggle_desc)
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.18f))
            .padding(2.dp)
            .semantics { contentDescription = description }
    ) {
        listOf(false to R.string.unit_celsius, true to R.string.unit_fahrenheit).forEach { (fahrenheit, label) ->
            val selected = useFahrenheit == fahrenheit
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (selected) Color.White else Color.Transparent)
                    .clickable(role = Role.Tab) { onSetUnit(fahrenheit) }
                    .semantics { this.selected = selected }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag(if (fahrenheit) "unit_f" else "unit_c")
            ) {
                Text(
                    text = stringResource(label),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) Color(0xFF1A237E) else Color.White
                )
            }
        }
    }
}

@Composable
private fun OutfitAssistantCard(outfit: OutfitCardUiModel) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = stringResource(R.string.section_assistant).uppercase(java.util.Locale.forLanguageTag("tr-TR")),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Text(text = outfit.headline, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                text = "⏰ " + outfit.criticalHourWarning,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            AssistantRow("🧥", stringResource(R.string.assistant_top), outfit.topGarmentTitle, outfit.topGarmentSubtitle)
            AssistantRow("☂️", stringResource(R.string.assistant_umbrella), outfit.umbrellaTitle, outfit.umbrellaSubtitle)
            AssistantRow("🕶️", stringResource(R.string.assistant_sun), outfit.sunTitle, outfit.sunSubtitle)
        }
    }
}

@Composable
private fun AssistantRow(emoji: String, label: String, title: String, subtitle: String) {
    Row(verticalAlignment = Alignment.Top) {
        Text(text = emoji, style = MaterialTheme.typography.titleLarge, modifier = Modifier.width(40.dp))
        Column {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun HourlyRow(items: List<HourlyItemUiModel>) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(items = items, key = { it.id }) { hour ->
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (hour.isNow) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (hour.isNow) stringResource(R.string.hourly_now) else hour.hourLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (hour.isNow) FontWeight.Bold else FontWeight.Normal
                    )
                    Text(text = hour.emoji, style = MaterialTheme.typography.titleLarge)
                    Text(text = hour.temperature, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = if (hour.rainProbability > 0) "💧 %${hour.rainProbability}" else " ",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun DailyCard(days: List<DailyItemUiModel>) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            days.forEach { day ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when (day.dayIndex) {
                            0 -> stringResource(R.string.day_today)
                            1 -> stringResource(R.string.day_tomorrow)
                            else -> day.weekdayName
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1.3f)
                    )
                    Text(text = day.emoji, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = if (day.rainProbability >= 10) "%${day.rainProbability}" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(40.dp)
                    )
                    Text(
                        text = day.low,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(40.dp)
                    )
                    TemperatureRangeBar(
                        start = day.rangeStart,
                        end = day.rangeEnd,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                    )
                    Text(
                        text = day.high,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.width(36.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TemperatureRangeBar(start: Float, end: Float, modifier: Modifier = Modifier) {
    BoxWithConstraints(
        modifier = modifier
            .height(6.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
    ) {
        val barStart = maxWidth * start
        val barWidth = (maxWidth * (end - start)).coerceAtLeast(6.dp)
        Box(
            modifier = Modifier
                .padding(start = barStart)
                .width(barWidth)
                .fillMaxSize()
                .clip(CircleShape)
                .background(
                    androidx.compose.ui.graphics.Brush.horizontalGradient(
                        listOf(Color(0xFF4FC3F7), Color(0xFFFFB74D))
                    )
                )
        )
    }
}

@Composable
private fun DetailsGrid(details: WeatherDetailsUiModel) {
    val aqiLabel = stringResource(
        when (details.aqiLevel) {
            AqiLevel.GOOD -> R.string.aqi_good
            AqiLevel.FAIR -> R.string.aqi_fair
            AqiLevel.MODERATE -> R.string.aqi_moderate
            AqiLevel.POOR -> R.string.aqi_poor
            AqiLevel.VERY_POOR -> R.string.aqi_very_poor
            AqiLevel.EXTREME -> R.string.aqi_extreme
        }
    )
    val tiles = buildList {
        add(Triple("💨", stringResource(R.string.detail_wind), details.wind))
        add(Triple("💧", stringResource(R.string.detail_humidity), details.humidity))
        add(Triple("🌂", stringResource(R.string.detail_rain), details.rainChance))
        add(Triple("🔆", stringResource(R.string.detail_uv), details.uvIndex))
        add(Triple("🍃", stringResource(R.string.detail_aqi), "${details.aqi} · $aqiLabel"))
        add(Triple("🌫️", stringResource(R.string.detail_pm25), details.pm25))
        details.sunrise?.let { add(Triple("🌅", stringResource(R.string.detail_sunrise), it)) }
        details.sunset?.let { add(Triple("🌇", stringResource(R.string.detail_sunset), it)) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (emoji, label, value) ->
                    DetailTile(emoji, label, value, Modifier.weight(1f))
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun DetailTile(emoji: String, label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = "$emoji  $label",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ActivityScoreCard(item: ActivityScoreUiModel) {
    val semantic = HavaTheme.semantic
    val scoreColor = when {
        item.score >= 7 -> semantic.good
        item.score >= 4 -> semantic.moderate
        else -> semantic.poor
    }
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${item.iconEmoji}  ${item.title}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = stringResource(R.string.score_out_of_ten, item.score),
                    style = MaterialTheme.typography.titleSmall,
                    color = scoreColor,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            LinearProgressIndicator(
                progress = { item.progressFraction },
                color = scoreColor,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                drawStopIndicator = {}
            )
            Text(item.explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
