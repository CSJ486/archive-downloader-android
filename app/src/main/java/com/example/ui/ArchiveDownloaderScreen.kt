package com.example.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.components.ArchiveFileRowItem
import com.example.ui.components.ArchiveSearchBar
import com.example.ui.components.BatchRenameDialog
import com.example.ui.components.DownloadBottomActionBar
import com.example.ui.components.DownloadLocationDialog
import com.example.ui.components.DownloadTrackerCard
import com.example.ui.components.FileListHeader
import com.example.ui.components.ItemHeaderCard
import com.example.ui.components.MediaPreviewContainer
import com.example.ui.theme.AppThemeMode
import com.example.util.ArchiveUrlParser
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArchiveDownloaderScreen(
    viewModel: ArchiveViewModel = viewModel(),
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val downloadState by viewModel.downloadState.collectAsStateWithLifecycle()
    val downloadTasks by viewModel.downloadTasks.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val dynamicColorEnabled by viewModel.dynamicColorEnabled.collectAsStateWithLifecycle()
    val availableLocations by viewModel.availableLocations.collectAsStateWithLifecycle()
    val selectedLocation by viewModel.selectedLocation.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val recentSearches by viewModel.recentSearches.collectAsStateWithLifecycle()
    val favoritesList by viewModel.favoritesList.collectAsStateWithLifecycle()

    var inputUrl by remember { mutableStateOf("") }
    var showValidationError by remember { mutableStateOf(false) }
    var showUrlDropdown by remember { mutableStateOf(false) }
    var showBatchRenameDialog by remember { mutableStateOf(false) }
    var showSearchHistorySheet by remember { mutableStateOf(false) }
    var showFavoritesSheet by remember { mutableStateOf(false) }
    var showDownloadLocationDialog by remember { mutableStateOf(false) }
    var showThemeMenu by remember { mutableStateOf(false) }
    var showDownloadTracker by remember { mutableStateOf(true) }

    val urlValidation = remember(inputUrl) { viewModel.validateUrlInput(inputUrl) }
    val activeValidationError = if ((inputUrl.isNotEmpty() || showValidationError) && !urlValidation.isValid) {
        urlValidation.errorMessage
    } else {
        null
    }

    val submitSearch: () -> Unit = {
        showValidationError = true
        showUrlDropdown = false
        if (urlValidation.isValid) {
            focusManager.clearFocus()
            viewModel.loadItem(inputUrl)
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }

    // Listen to user messages (e.g. offline alerts, favorite notifications)
    LaunchedEffect(Unit) {
        viewModel.userMessage.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // SAF OpenDocumentTree picker for choosing custom folders (SD Card, USB, Drive, etc.)
    val safFolderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            try {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(treeUri, flags)
            } catch (_: Exception) {}
            viewModel.setCustomSafFolder(context, treeUri)
        }
    }

    // Notification permission launcher for Android 13+
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Archive,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                        Column {
                            Text(
                                text = "Archive Downloader",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Stream, bundle & archive",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    // Download History / Tasks toggle button
                    IconButton(
                        onClick = { showDownloadTracker = !showDownloadTracker },
                        modifier = Modifier.testTag("download_history_toggle_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.CloudDownload,
                            contentDescription = "Download History (${downloadTasks.size})",
                            tint = if (downloadTasks.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Download Storage Location selector button
                    IconButton(
                        onClick = {
                            viewModel.refreshDownloadLocations(context)
                            showDownloadLocationDialog = true
                        },
                        modifier = Modifier.testTag("download_location_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Storage,
                            contentDescription = "Download Location: ${selectedLocation.title}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Favorites shortcut button
                    IconButton(
                        onClick = { showFavoritesSheet = !showFavoritesSheet },
                        modifier = Modifier.testTag("favorites_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Favorite,
                            contentDescription = "Saved Favorites (${favoritesList.size})",
                            tint = if (favoritesList.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Search history shortcut button
                    IconButton(
                        onClick = { showSearchHistorySheet = !showSearchHistorySheet },
                        modifier = Modifier.testTag("search_history_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = "Recent Searches",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Theme switcher dropdown (System / Light / Dark + Dynamic Material 3 colors)
                    Box {
                        IconButton(
                            onClick = { showThemeMenu = true },
                            modifier = Modifier.testTag("theme_switcher_button")
                        ) {
                            val icon = when (themeMode) {
                                AppThemeMode.SYSTEM -> Icons.Default.SettingsBrightness
                                AppThemeMode.LIGHT -> Icons.Default.LightMode
                                AppThemeMode.DARK -> Icons.Default.DarkMode
                            }
                            Icon(
                                imageVector = icon,
                                contentDescription = "Theme: ${themeMode.label}",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }

                        DropdownMenu(
                            expanded = showThemeMenu,
                            onDismissRequest = { showThemeMenu = false }
                        ) {
                            AppThemeMode.values().forEach { mode ->
                                val modeIcon = when (mode) {
                                    AppThemeMode.SYSTEM -> Icons.Default.SettingsBrightness
                                    AppThemeMode.LIGHT -> Icons.Default.LightMode
                                    AppThemeMode.DARK -> Icons.Default.DarkMode
                                }
                                DropdownMenuItem(
                                    text = { Text("${mode.label} Theme") },
                                    leadingIcon = { Icon(modeIcon, contentDescription = null) },
                                    trailingIcon = {
                                        if (themeMode == mode) {
                                            Icon(Icons.Default.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
                                        }
                                    },
                                    onClick = {
                                        viewModel.setThemeMode(mode)
                                        showThemeMenu = false
                                    }
                                )
                            }
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Material 3 Dynamic Color") },
                                    leadingIcon = { Icon(Icons.Default.Palette, contentDescription = null) },
                                    trailingIcon = {
                                        if (dynamicColorEnabled) {
                                            Icon(Icons.Default.Check, contentDescription = "Enabled", tint = MaterialTheme.colorScheme.primary)
                                        }
                                    },
                                    onClick = {
                                        viewModel.setDynamicColorEnabled(!dynamicColorEnabled)
                                        showThemeMenu = false
                                    }
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier.testTag("app_top_bar")
            )
        },
        bottomBar = {
            if (uiState is ArchiveUiState.Success) {
                val success = uiState as ArchiveUiState.Success
                DownloadBottomActionBar(
                    selectedCount = success.selectedFileNames.size,
                    totalSelectedBytesFormatted = formatByteSize(success.totalSelectedBytes),
                    isDownloading = downloadState.isDownloading,
                    customNamesCount = success.customFileNames.size,
                    onOpenBatchRename = { showBatchRenameDialog = true },
                    onDownloadSelectedZip = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        viewModel.startDownload(context, bundleAsZip = true)
                    },
                    onScheduleDownloadLater = { requireWifi, requireCharging ->
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        viewModel.startDownload(
                            context = context,
                            bundleAsZip = true,
                            scheduleLater = true,
                            requireWifi = requireWifi,
                            requireCharging = requireCharging
                        )
                    },
                    onDownloadSelectedDirect = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        viewModel.startDownload(context, bundleAsZip = false)
                    },
                    modifier = Modifier.navigationBarsPadding()
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Connectivity warning banner if offline
            AnimatedVisibility(visible = !isOnline) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.WifiOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "No internet connection. Active transfers or streaming may pause.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            // Reusable Archive SearchBar Component
            ArchiveSearchBar(
                inputUrl = inputUrl,
                onInputUrlChange = {
                    inputUrl = it
                    showValidationError = it.isNotEmpty()
                    if (it.isNotEmpty() && recentSearches.isNotEmpty()) {
                        showUrlDropdown = true
                    }
                },
                validationError = activeValidationError,
                isInputValid = urlValidation.isValid,
                showUrlDropdown = showUrlDropdown,
                onShowUrlDropdownChange = { showUrlDropdown = it },
                recentSearches = recentSearches,
                onSelectRecentSearch = { selectedQuery ->
                    inputUrl = selectedQuery
                    showUrlDropdown = false
                    focusManager.clearFocus()
                    viewModel.loadItem(selectedQuery)
                },
                onDeleteRecentSearch = { viewModel.deleteRecentSearch(it) },
                onSubmitSearch = submitSearch,
                selectedLocation = selectedLocation,
                onOpenLocationDialog = {
                    viewModel.refreshDownloadLocations(context)
                    showDownloadLocationDialog = true
                },
                showQuickPresets = uiState !is ArchiveUiState.Success,
                samples = viewModel.samples,
                onSelectSample = { sample ->
                    inputUrl = "https://archive.org/details/${sample.identifier}"
                    viewModel.loadItem(sample.identifier)
                }
            )

            // Recent Searches Quick Dropdown / Panel
            AnimatedVisibility(visible = showSearchHistorySheet) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Recent Searches",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Row {
                                if (recentSearches.isNotEmpty()) {
                                    TextButton(onClick = { viewModel.clearSearchHistory() }) {
                                        Text("Clear All")
                                    }
                                }
                                IconButton(onClick = { showSearchHistorySheet = false }) {
                                    Icon(Icons.Default.Close, contentDescription = "Close", modifier = Modifier.size(18.dp))
                                }
                            }
                        }

                        if (recentSearches.isEmpty()) {
                            Text(
                                text = "No recent searches yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 160.dp)
                            ) {
                                items(recentSearches, key = { it.id }) { item ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                inputUrl = item.query
                                                viewModel.loadItem(item.query)
                                                showSearchHistorySheet = false
                                            }
                                            .padding(vertical = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.History,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.outline,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = item.query,
                                                style = MaterialTheme.typography.bodyMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(
                                            onClick = { viewModel.deleteRecentSearch(item.query) },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Clear,
                                                contentDescription = "Delete search",
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Favorites Quick Panel
            AnimatedVisibility(visible = showFavoritesSheet) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Favorites (${favoritesList.size})",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            IconButton(onClick = { showFavoritesSheet = false }) {
                                Icon(Icons.Default.Close, contentDescription = "Close", modifier = Modifier.size(18.dp))
                            }
                        }

                        if (favoritesList.isEmpty()) {
                            Text(
                                text = "No favorites saved yet. Tap the heart icon on any item header to save.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 180.dp)
                            ) {
                                items(favoritesList, key = { it.identifier }) { fav ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                inputUrl = fav.identifier
                                                viewModel.loadItem(fav.identifier)
                                                showFavoritesSheet = false
                                            }
                                            .padding(vertical = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = fav.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = fav.identifier,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.outline
                                            )
                                        }
                                        IconButton(
                                            onClick = { viewModel.removeFavorite(fav.identifier) },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Clear,
                                                contentDescription = "Remove favorite",
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Live Ongoing Download Tasks & Persisted History List View
            if (showDownloadTracker) {
                DownloadTrackerCard(
                    downloadState = downloadState,
                    downloadTasks = downloadTasks,
                    onCancelJob = { workId -> viewModel.cancelDownloadJob(context, workId) },
                    onDismissTask = { taskId -> viewModel.dismissDownloadTask(taskId) },
                    onClearFinished = { viewModel.clearFinishedDownloadTasks() },
                    onDismiss = {
                        viewModel.dismissDownloadBanner()
                        showDownloadTracker = false
                    }
                )
            }

            // Content Area based on UI State
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when (val state = uiState) {
                    is ArchiveUiState.Idle -> {
                        EmptyStateWelcome(
                            onSelectSample = { sample ->
                                inputUrl = "https://archive.org/details/${sample.identifier}"
                                viewModel.loadItem(sample.identifier)
                            },
                            samples = viewModel.samples
                        )
                    }

                    is ArchiveUiState.Loading -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            CircularProgressIndicator(
                                strokeWidth = 3.dp,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("loading_spinner")
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    is ArchiveUiState.Error -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Error,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(56.dp)
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = "Unable to load Archive Item",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.error
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(24.dp))
                            state.attemptedInput?.let { retryQuery ->
                                val parsedId = ArchiveUrlParser.extractIdentifier(retryQuery)
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Button(
                                        onClick = { viewModel.loadItem(retryQuery) },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.testTag("retry_load_button")
                                    ) {
                                        Text("Retry")
                                    }
                                    if (!parsedId.isNullOrBlank()) {
                                        OutlinedButton(
                                            onClick = {
                                                val pageUrl = ArchiveUrlParser.buildItemDetailsUrl(parsedId)
                                                runCatching {
                                                    CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(pageUrl))
                                                }.onFailure {
                                                    runCatching {
                                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(pageUrl)))
                                                    }
                                                }
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.testTag("open_archive_browser_button")
                                        ) {
                                            Text("Open on Archive.org")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    is ArchiveUiState.Success -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp)
                                .testTag("archive_items_lazy_column"),
                            contentPadding = PaddingValues(vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Item Metadata Card
                            item(key = "item_header") {
                                ItemHeaderCard(
                                    metadata = state.metadata,
                                    totalFilesCount = state.allFiles.size,
                                    isFavorite = state.isFavorite,
                                    onToggleFavorite = { viewModel.toggleFavoriteCurrentItem() }
                                )
                            }

                            // Media Preview Section (Audio / Video / Ebook)
                            if (state.currentPreview != null) {
                                item(key = "media_preview") {
                                    MediaPreviewContainer(
                                        preview = state.currentPreview,
                                        identifier = state.metadata.identifier ?: "",
                                        onDismiss = { viewModel.setPreview(null) }
                                    )
                                }
                            }

                            // File Search & Filter Controls
                            item(key = "file_filter_header") {
                                FileListHeader(
                                    searchQuery = state.searchQuery,
                                    onSearchQueryChange = { viewModel.onSearchQueryChanged(it) },
                                    activeCategory = state.activeCategory,
                                    onCategorySelected = { viewModel.onCategorySelected(it) },
                                    totalFilesCount = state.allFiles.size,
                                    filteredFilesCount = state.filteredFiles.size,
                                    selectedFilesCount = state.selectedFileNames.size,
                                    totalSelectedBytesFormatted = formatByteSize(state.totalSelectedBytes),
                                    isAllSelected = state.isAllSelected,
                                    onToggleSelectAll = { viewModel.toggleSelectAll() },
                                    onClearSelection = { viewModel.clearFileSelection() }
                                )
                            }

                            // Empty search filter or empty item files state
                            if (state.filteredFiles.isEmpty()) {
                                item(key = "empty_filtered_files") {
                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 16.dp)
                                            .testTag("empty_files_card"),
                                        colors = CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                                        ),
                                        shape = RoundedCornerShape(16.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(24.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Text(
                                                text = when {
                                                    state.allFiles.isEmpty() ->
                                                        "No downloadable files were found for this Archive.org item."
                                                    state.searchQuery.isNotBlank() ->
                                                        "No files match \"${state.searchQuery}\""
                                                    else ->
                                                        "No ${state.activeCategory.label} files found in this item."
                                                },
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                textAlign = TextAlign.Center
                                            )
                                            if (state.allFiles.isEmpty()) {
                                                state.metadata.identifier?.let { itemId ->
                                                    OutlinedButton(
                                                        onClick = { viewModel.loadItem(itemId) },
                                                        shape = RoundedCornerShape(12.dp),
                                                        modifier = Modifier.testTag("retry_empty_files_button")
                                                    ) {
                                                        Text("Retry Fetch")
                                                    }
                                                }
                                            } else if (state.searchQuery.isNotBlank() || state.activeCategory != com.example.data.model.FileCategory.ALL) {
                                                OutlinedButton(
                                                    onClick = { viewModel.resetFileFilters() },
                                                    shape = RoundedCornerShape(12.dp),
                                                    modifier = Modifier.testTag("reset_filters_button")
                                                ) {
                                                    Text("Reset Filters")
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // File Items
                            items(
                                items = state.filteredFiles,
                                key = { it.name }
                            ) { file ->
                                ArchiveFileRowItem(
                                    file = file,
                                    isSelected = state.selectedFileNames.contains(file.name),
                                    onToggleSelect = { viewModel.toggleFileSelection(file.name) },
                                    onPreview = { preview -> viewModel.setPreview(preview) },
                                    onSingleDownload = {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                        viewModel.startSingleFileDownload(context, file)
                                    }
                                )
                            }

                            // Extra bottom spacer for scrolling above bottom bar
                            item(key = "bottom_spacer") {
                                Spacer(modifier = Modifier.height(80.dp))
                            }
                        }

                        // Batch Rename Dialog if opened
                        if (showBatchRenameDialog) {
                            BatchRenameDialog(
                                selectedFiles = state.selectedFileNames.toList(),
                                customNames = state.customFileNames,
                                onSaveCustomName = { orig, clean ->
                                    viewModel.setCustomFileName(orig, clean)
                                },
                                onAutoCleanAll = { prefix, replaceUnderscores ->
                                    viewModel.batchAutoCleanFileNames(prefix, replaceUnderscores)
                                },
                                onResetAll = { viewModel.clearBatchRenames() },
                                onDismiss = { showBatchRenameDialog = false }
                            )
                        }
                    }
                }
            }

            if (showDownloadLocationDialog) {
                DownloadLocationDialog(
                    locations = availableLocations,
                    selectedLocation = selectedLocation,
                    onSelectLocation = { option ->
                        viewModel.selectDownloadLocation(context, option)
                    },
                    onPickCustomFolder = {
                        safFolderPickerLauncher.launch(null)
                    },
                    onDismiss = { showDownloadLocationDialog = false }
                )
            }
        }
    }
}

@Composable
fun EmptyStateWelcome(
    onSelectSample: (com.example.data.repository.ArchiveSample) -> Unit,
    samples: List<com.example.data.repository.ArchiveSample>,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier.size(96.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Archive,
                    contentDescription = null,
                    modifier = Modifier.size(48.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = "Welcome to Archive Downloader",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Enter any Internet Archive URL (or item identifier) above to parse its files, preview audio/video/books, and download or bundle them into a localized ZIP archive.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "Or try one of these public domain classics:",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary
        )

        Spacer(modifier = Modifier.height(12.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            samples.forEach { sample ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelectSample(sample) }
                        .testTag("sample_item_${sample.identifier}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = sample.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${sample.type.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }} • ${sample.identifier}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun formatByteSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0

    return when {
        gb >= 1.0 -> String.format(Locale.ROOT, "%.1f GB", gb)
        mb >= 1.0 -> String.format(Locale.ROOT, "%.1f MB", mb)
        kb >= 1.0 -> String.format(Locale.ROOT, "%.1f KB", kb)
        else -> "$bytes B"
    }
}
