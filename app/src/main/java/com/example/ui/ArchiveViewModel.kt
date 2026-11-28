package com.example.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import com.example.data.download.ArchiveDownloadManager
import com.example.data.download.ArchiveDownloadWorker
import com.example.data.local.AppDatabase
import com.example.data.local.DownloadTaskEntity
import com.example.data.local.FavoriteItemEntity
import com.example.data.local.LocalArchiveRepository
import com.example.data.local.SearchQueryEntity
import com.example.data.model.ArchiveFile
import com.example.data.model.ArchiveItemMetadata
import com.example.data.model.FileCategory
import com.example.data.model.PreviewMedia
import com.example.data.repository.ArchiveRepository
import com.example.data.repository.ArchiveSample
import com.example.ui.theme.AppThemeMode
import com.example.util.ArchiveInputValidation
import com.example.util.ArchiveUrlParser
import com.example.util.DownloadLocationOption
import com.example.util.DownloadStorageManager
import com.example.util.NetworkConnectivityObserver
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

sealed interface ArchiveUiState {
    object Idle : ArchiveUiState
    data class Loading(val message: String) : ArchiveUiState
    data class Success(
        val metadata: ArchiveItemMetadata,
        val allFiles: List<ArchiveFile>,
        val filteredFiles: List<ArchiveFile>,
        val selectedFileNames: Set<String> = emptySet(),
        val customFileNames: Map<String, String> = emptyMap(),
        val currentPreview: PreviewMedia? = null,
        val isAllSelected: Boolean = false,
        val totalSelectedBytes: Long = 0L,
        val activeCategory: FileCategory = FileCategory.ALL,
        val searchQuery: String = "",
        val isFavorite: Boolean = false
    ) : ArchiveUiState
    data class Error(val message: String, val attemptedInput: String? = null) : ArchiveUiState
}

data class DownloadUiState(
    val isDownloading: Boolean = false,
    val isScheduled: Boolean = false,
    val currentFileName: String = "",
    val completedFiles: Int = 0,
    val totalFiles: Int = 0,
    val progressPercent: Int = 0,
    val completedPath: String? = null,
    val isZip: Boolean = false,
    val errorMessage: String? = null
)

enum class DownloadTaskStatus(val label: String) {
    QUEUED("Queued"),
    SCHEDULED("Scheduled"),
    DOWNLOADING("Downloading"),
    BUNDLING_ZIP("Bundling ZIP"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    CANCELLED("Cancelled")
}

data class DownloadTaskItem(
    val id: String,
    val workId: UUID,
    val identifier: String,
    val fileName: String,
    val fileIndex: Int,
    val progressPercent: Int = 0,
    val status: DownloadTaskStatus = DownloadTaskStatus.QUEUED,
    val isZipBundle: Boolean = false,
    val outputPath: String? = null,
    val storageLocationLabel: String = "Device Downloads",
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

class ArchiveViewModel @JvmOverloads constructor(
    application: Application,
    private val repository: ArchiveRepository = ArchiveRepository()
) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("archive_downloader_prefs", Context.MODE_PRIVATE)
    private val db = AppDatabase.getInstance(application)
    private val localRepository = LocalArchiveRepository(
        searchHistoryDao = db.searchHistoryDao(),
        favoritesDao = db.favoritesDao(),
        downloadTaskDao = db.downloadTaskDao()
    )
    private val downloadManager = ArchiveDownloadManager(application)

    private val connectivityObserver = NetworkConnectivityObserver(application)

    // Flow of recent search queries from Room via LocalArchiveRepository
    val recentSearches: StateFlow<List<SearchQueryEntity>> = localRepository.recentSearches
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Flow of favorite items from Room via LocalArchiveRepository
    val favoritesList: StateFlow<List<FavoriteItemEntity>> = localRepository.favorites
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Flow of persisted download tasks & history from Room via LocalArchiveRepository
    val downloadTasks: StateFlow<List<DownloadTaskItem>> = localRepository.downloadTasks
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // Theme Mode & Dynamic Color
    private val _themeMode = MutableStateFlow(loadSavedThemeMode())
    val themeMode: StateFlow<AppThemeMode> = _themeMode.asStateFlow()

    private val _dynamicColorEnabled = MutableStateFlow(prefs.getBoolean("dynamic_color_enabled", true))
    val dynamicColorEnabled: StateFlow<Boolean> = _dynamicColorEnabled.asStateFlow()

    // Download Storage Locations
    private val _availableLocations = MutableStateFlow(DownloadStorageManager.getAvailableLocations(application))
    val availableLocations: StateFlow<List<DownloadLocationOption>> = _availableLocations.asStateFlow()

    private val _selectedLocation = MutableStateFlow(DownloadStorageManager.getSelectedLocation(application))
    val selectedLocation: StateFlow<DownloadLocationOption> = _selectedLocation.asStateFlow()

    // Connectivity state
    val isOnline: StateFlow<Boolean> = connectivityObserver.isConnected
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    // Snackbars / Toast events
    private val _userMessage = MutableSharedFlow<String>()
    val userMessage: SharedFlow<String> = _userMessage.asSharedFlow()

    private val _uiState = MutableStateFlow<ArchiveUiState>(ArchiveUiState.Idle)
    val uiState: StateFlow<ArchiveUiState> = _uiState.asStateFlow()

    private val _downloadState = MutableStateFlow(DownloadUiState())
    val downloadState: StateFlow<DownloadUiState> = _downloadState.asStateFlow()

    val samples: List<ArchiveSample> = repository.sampleItems

    private var activeWorkId: UUID? = null
    private val observedWorkIds = mutableSetOf<UUID>()
    private var favoriteObserverJob: Job? = null

    init {
        // Monitor network loss to alert user if downloading or streaming
        viewModelScope.launch {
            var wasOnline = true
            isOnline.collect { online ->
                if (!online && wasOnline) {
                    val isBusy = _downloadState.value.isDownloading ||
                        (_uiState.value as? ArchiveUiState.Success)?.currentPreview != null
                    if (isBusy) {
                        _userMessage.emit("Internet connection lost. Download or streaming may pause.")
                    }
                }
                wasOnline = online
            }
        }

        // Resume observing any ongoing/scheduled WorkManager tasks persisted across app restarts
        viewModelScope.launch {
            val persisted = localRepository.getAllDownloadTaskEntitiesOnce()
            val activeStatuses = setOf(
                DownloadTaskStatus.QUEUED.name,
                DownloadTaskStatus.SCHEDULED.name,
                DownloadTaskStatus.DOWNLOADING.name,
                DownloadTaskStatus.BUNDLING_ZIP.name
            )
            persisted
                .filter { it.status in activeStatuses }
                .mapNotNull { runCatching { UUID.fromString(it.workId) }.getOrNull() }
                .distinct()
                .forEach { workId ->
                    observeWork(getApplication(), workId)
                }
        }
    }

    private fun loadSavedThemeMode(): AppThemeMode {
        val saved = prefs.getString("app_theme_mode", AppThemeMode.SYSTEM.name)
        return runCatching { AppThemeMode.valueOf(saved ?: AppThemeMode.SYSTEM.name) }
            .getOrDefault(AppThemeMode.SYSTEM)
    }

    fun setThemeMode(mode: AppThemeMode) {
        _themeMode.value = mode
        prefs.edit().putString("app_theme_mode", mode.name).apply()
    }

    fun toggleTheme() {
        val next = when (_themeMode.value) {
            AppThemeMode.SYSTEM -> AppThemeMode.LIGHT
            AppThemeMode.LIGHT -> AppThemeMode.DARK
            AppThemeMode.DARK -> AppThemeMode.SYSTEM
        }
        setThemeMode(next)
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        _dynamicColorEnabled.value = enabled
        prefs.edit().putBoolean("dynamic_color_enabled", enabled).apply()
    }

    fun refreshDownloadLocations(context: Context) {
        _availableLocations.value = DownloadStorageManager.getAvailableLocations(context)
        _selectedLocation.value = DownloadStorageManager.getSelectedLocation(context)
    }

    fun selectDownloadLocation(context: Context, option: DownloadLocationOption) {
        if (!option.isAvailable) {
            viewModelScope.launch {
                _userMessage.emit("That storage volume is not currently mounted. Choose another location or pick a Custom Folder.")
            }
            return
        }
        DownloadStorageManager.saveSelection(context, option)
        _selectedLocation.value = option
        _availableLocations.value = DownloadStorageManager.getAvailableLocations(context)
        viewModelScope.launch {
            _userMessage.emit("Download location set to ${option.title}")
        }
    }

    fun setCustomSafFolder(context: Context, treeUri: Uri) {
        val updated = DownloadStorageManager.saveCustomTreeUri(context, treeUri)
        _availableLocations.value = DownloadStorageManager.getAvailableLocations(context)
        _selectedLocation.value = updated
        viewModelScope.launch {
            _userMessage.emit("Custom folder selected: ${updated.subtitle}")
        }
    }

    fun validateUrlInput(rawInput: String): ArchiveInputValidation {
        return ArchiveUrlParser.validateInput(rawInput)
    }

    fun loadItem(rawInput: String) {
        val trimmed = rawInput.trim()
        val validation = ArchiveUrlParser.validateInput(trimmed)
        if (!validation.isValid || validation.identifier.isNullOrBlank()) {
            _uiState.value = ArchiveUiState.Error(
                validation.errorMessage ?: "Could not extract identifier from: '$rawInput'.\nExample format: https://archive.org/details/night_of_the_living_dead",
                rawInput
            )
            return
        }

        val identifier = validation.identifier
        val targetFileName = validation.targetFileName
        val normalizedHistoryUrl = if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            trimmed
        } else {
            "https://archive.org/details/$identifier"
        }

        // Persist to Room search history via LocalArchiveRepository
        viewModelScope.launch {
            localRepository.recordSearchQuery(normalizedHistoryUrl)
        }

        favoriteObserverJob?.cancel()

        viewModelScope.launch {
            _uiState.value = ArchiveUiState.Loading("Fetching metadata for '$identifier'...")
            repository.fetchMetadata(identifier).fold(
                onSuccess = { (metadata, files) ->
                    val initialSelected = files.filter { it.isAudio || it.isVideo || it.isEbook }.map { it.name }.toSet()
                    val identifiedPreview = identifyStreamingPreview(
                        files = files,
                        mediaType = metadata.mediaType,
                        targetFileName = targetFileName
                    )

                    _uiState.value = ArchiveUiState.Success(
                        metadata = metadata,
                        allFiles = files,
                        filteredFiles = files,
                        selectedFileNames = initialSelected,
                        customFileNames = emptyMap(),
                        currentPreview = identifiedPreview,
                        isAllSelected = initialSelected.size == files.size && files.isNotEmpty(),
                        totalSelectedBytes = files.filter { initialSelected.contains(it.name) }.sumOf { it.sizeBytes },
                        activeCategory = FileCategory.ALL,
                        searchQuery = "",
                        isFavorite = false
                    )

                    // Observe favorite status cleanly without clobbering concurrent state updates
                    favoriteObserverJob = launch {
                        localRepository.isFavorite(identifier).collect { isFav ->
                            _uiState.update { current ->
                                if (current is ArchiveUiState.Success && current.metadata.identifier == identifier) {
                                    current.copy(isFavorite = isFav)
                                } else {
                                    current
                                }
                            }
                        }
                    }
                },
                onFailure = { err ->
                    _uiState.value = ArchiveUiState.Error(
                        message = err.localizedMessage ?: "Failed to retrieve item from Archive.org. Please verify network connection or item URL.",
                        attemptedInput = rawInput
                    )
                }
            )
        }
    }

    private fun identifyStreamingPreview(
        files: List<ArchiveFile>,
        mediaType: String?,
        targetFileName: String?
    ): PreviewMedia? {
        if (!targetFileName.isNullOrBlank()) {
            val matched = files.firstOrNull {
                it.name.equals(targetFileName, ignoreCase = true) ||
                    it.name.substringAfterLast('/').equals(targetFileName.substringAfterLast('/'), ignoreCase = true)
            }
            if (matched != null) {
                return toPreviewMedia(matched, autoPlay = true)
            }
        }

        val playableVideo = files
            .filter { it.isVideo }
            .sortedWith(compareBy<ArchiveFile> {
                val ext = it.name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                when (ext) {
                    "mp4" -> 0
                    "m4v" -> 1
                    "webm" -> 2
                    else -> 3
                }
            }.thenBy { it.sizeBytes })
            .firstOrNull()

        val playableAudio = files
            .filter { it.isAudio }
            .sortedWith(compareBy {
                val ext = it.name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                when (ext) {
                    "mp3" -> 0
                    "m4a" -> 1
                    "ogg" -> 2
                    "flac" -> 3
                    else -> 4
                }
            })
            .firstOrNull()

        val playableImage = files
            .filter { it.isImage }
            .sortedBy { it.name.contains("thumb", ignoreCase = true) }
            .firstOrNull()

        val preferAudio = mediaType?.lowercase(Locale.ROOT)?.contains("audio") == true
        val chosen = if (preferAudio) {
            playableAudio ?: playableVideo ?: playableImage
        } else {
            playableVideo ?: playableAudio ?: playableImage
        }

        return chosen?.let { toPreviewMedia(it, autoPlay = false) }
    }

    private fun toPreviewMedia(file: ArchiveFile, autoPlay: Boolean): PreviewMedia? {
        return when {
            file.isVideo -> PreviewMedia.Video(
                url = file.downloadUrl,
                title = file.title,
                fileName = file.name,
                autoPlay = autoPlay
            )
            file.isAudio -> PreviewMedia.Audio(
                url = file.downloadUrl,
                title = file.title,
                fileName = file.name,
                durationSeconds = file.durationSeconds,
                autoPlay = autoPlay
            )
            file.isImage -> PreviewMedia.Image(
                url = file.downloadUrl,
                title = file.title,
                fileName = file.name,
                autoPlay = false
            )
            file.isEbook -> PreviewMedia.Ebook(
                url = file.downloadUrl,
                title = file.title,
                fileName = file.name,
                autoPlay = false
            )
            else -> null
        }
    }

    fun toggleFavoriteCurrentItem() {
        val state = _uiState.value as? ArchiveUiState.Success ?: return
        val id = state.metadata.identifier ?: return
        viewModelScope.launch {
            if (state.isFavorite) {
                localRepository.removeFavorite(id)
                _userMessage.emit("Removed '$id' from Favorites")
            } else {
                val fav = FavoriteItemEntity(
                    identifier = id,
                    title = state.metadata.title,
                    description = state.metadata.description,
                    mediaType = state.metadata.mediaType ?: "archive"
                )
                localRepository.addFavorite(fav)
                _userMessage.emit("Added '$id' to Favorites")
            }
        }
    }

    fun removeFavorite(identifier: String) {
        viewModelScope.launch {
            localRepository.removeFavorite(identifier)
        }
    }

    fun deleteRecentSearch(query: String) {
        viewModelScope.launch {
            localRepository.deleteSearchQuery(query)
        }
    }

    fun clearSearchHistory() {
        viewModelScope.launch {
            localRepository.clearSearchHistory()
        }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { current ->
            if (current is ArchiveUiState.Success) {
                applyFilters(current, query, current.activeCategory)
            } else {
                current
            }
        }
    }

    fun onCategorySelected(category: FileCategory) {
        _uiState.update { current ->
            if (current is ArchiveUiState.Success) {
                applyFilters(current, current.searchQuery, category)
            } else {
                current
            }
        }
    }

    fun resetFileFilters() {
        _uiState.update { current ->
            if (current is ArchiveUiState.Success) {
                applyFilters(current, "", FileCategory.ALL)
            } else {
                current
            }
        }
    }

    private fun applyFilters(
        state: ArchiveUiState.Success,
        query: String,
        category: FileCategory
    ): ArchiveUiState.Success {
        val tokens = query.trim()
            .lowercase(Locale.ROOT)
            .split(Regex("""[\s,;]+"""))
            .map { it.removePrefix("*.").removePrefix(".").trim() }
            .filter { it.isNotEmpty() }

        val filtered = state.allFiles.filter { file ->
            val matchesCategory = (category == FileCategory.ALL) || (file.category == category)
            if (!matchesCategory) return@filter false
            if (tokens.isEmpty()) return@filter true

            val nameLower = file.name.lowercase(Locale.ROOT)
            val titleLower = file.title.lowercase(Locale.ROOT)
            val formatLower = file.format.lowercase(Locale.ROOT)
            val extLower = file.name.substringAfterLast('.', "").lowercase(Locale.ROOT)
            val categoryLower = file.category.label.lowercase(Locale.ROOT)

            tokens.all { token ->
                nameLower.contains(token) ||
                    titleLower.contains(token) ||
                    formatLower.contains(token) ||
                    extLower == token ||
                    categoryLower.contains(token)
            }
        }

        val selectedInFiltered = filtered.count { state.selectedFileNames.contains(it.name) }
        return state.copy(
            searchQuery = query,
            activeCategory = category,
            filteredFiles = filtered,
            isAllSelected = filtered.isNotEmpty() && selectedInFiltered == filtered.size
        )
    }

    fun toggleFileSelection(fileName: String) {
        _uiState.update { state ->
            if (state !is ArchiveUiState.Success) return@update state
            val updated = if (state.selectedFileNames.contains(fileName)) {
                state.selectedFileNames - fileName
            } else {
                state.selectedFileNames + fileName
            }
            val totalBytes = state.allFiles.filter { updated.contains(it.name) }.sumOf { it.sizeBytes }
            val selectedInFiltered = state.filteredFiles.count { updated.contains(it.name) }
            state.copy(
                selectedFileNames = updated,
                isAllSelected = state.filteredFiles.isNotEmpty() && selectedInFiltered == state.filteredFiles.size,
                totalSelectedBytes = totalBytes
            )
        }
    }

    fun clearFileSelection() {
        _uiState.update { state ->
            if (state !is ArchiveUiState.Success) return@update state
            state.copy(
                selectedFileNames = emptySet(),
                isAllSelected = false,
                totalSelectedBytes = 0L
            )
        }
    }

    fun toggleSelectAll() {
        _uiState.update { state ->
            if (state !is ArchiveUiState.Success) return@update state
            val currentlyAllSelected = state.isAllSelected
            val filteredNames = state.filteredFiles.map { it.name }.toSet()
            val updated = if (currentlyAllSelected) {
                state.selectedFileNames - filteredNames
            } else {
                state.selectedFileNames + filteredNames
            }
            val totalBytes = state.allFiles.filter { updated.contains(it.name) }.sumOf { it.sizeBytes }
            state.copy(
                selectedFileNames = updated,
                isAllSelected = !currentlyAllSelected && state.filteredFiles.isNotEmpty(),
                totalSelectedBytes = totalBytes
            )
        }
    }

    fun setCustomFileName(originalName: String, cleanName: String) {
        _uiState.update { state ->
            if (state !is ArchiveUiState.Success) return@update state
            val newMap = state.customFileNames.toMutableMap()
            if (cleanName.isNotBlank() && cleanName != originalName) {
                newMap[originalName] = cleanName.trim()
            } else {
                newMap.remove(originalName)
            }
            state.copy(customFileNames = newMap)
        }
    }

    fun batchAutoCleanFileNames(prefixToRemove: String = "", replaceUnderscores: Boolean = true) {
        _uiState.update { state ->
            if (state !is ArchiveUiState.Success) return@update state
            val newMap = state.customFileNames.toMutableMap()
            state.selectedFileNames.forEach { original ->
                var cleaned = original
                if (prefixToRemove.isNotEmpty() && cleaned.startsWith(prefixToRemove)) {
                    cleaned = cleaned.removePrefix(prefixToRemove)
                }
                if (replaceUnderscores) {
                    val extIndex = cleaned.lastIndexOf('.')
                    cleaned = if (extIndex > 0) {
                        val namePart = cleaned.substring(0, extIndex).replace('_', ' ')
                        val extPart = cleaned.substring(extIndex)
                        namePart + extPart
                    } else {
                        cleaned.replace('_', ' ')
                    }
                }
                if (cleaned.isNotBlank() && cleaned != original) {
                    newMap[original] = cleaned
                }
            }
            state.copy(customFileNames = newMap)
        }
    }

    fun clearBatchRenames() {
        _uiState.update { state ->
            if (state is ArchiveUiState.Success) state.copy(customFileNames = emptyMap()) else state
        }
    }

    fun setPreview(preview: PreviewMedia?) {
        _uiState.update { state ->
            if (state is ArchiveUiState.Success) state.copy(currentPreview = preview) else state
        }
    }

    fun startSingleFileDownload(context: Context, file: ArchiveFile) {
        val state = _uiState.value as? ArchiveUiState.Success ?: return
        val identifier = state.metadata.identifier ?: "archive_item"
        val displayName = state.customFileNames[file.name] ?: file.name
        enqueueDownloadWork(
            context = context,
            identifier = identifier,
            fileNames = arrayOf(displayName),
            downloadUrls = arrayOf(file.downloadUrl),
            bundleAsZip = false,
            scheduleLater = false,
            requireWifi = false,
            requireCharging = false
        )
    }

    fun startDownload(
        context: Context,
        bundleAsZip: Boolean,
        scheduleLater: Boolean = false,
        requireWifi: Boolean = false,
        requireCharging: Boolean = false
    ) {
        val state = _uiState.value as? ArchiveUiState.Success ?: return
        val selectedFiles = state.allFiles.filter { state.selectedFileNames.contains(it.name) }
        if (selectedFiles.isEmpty()) return

        val identifier = state.metadata.identifier ?: "archive_item"
        val fileNames: Array<String?> = Array(selectedFiles.size) { i ->
            val orig = selectedFiles[i].name
            state.customFileNames[orig] ?: orig
        }
        val downloadUrls: Array<String?> = Array(selectedFiles.size) { selectedFiles[it].downloadUrl }

        enqueueDownloadWork(
            context = context,
            identifier = identifier,
            fileNames = fileNames,
            downloadUrls = downloadUrls,
            bundleAsZip = bundleAsZip,
            scheduleLater = scheduleLater,
            requireWifi = requireWifi,
            requireCharging = requireCharging
        )
    }

    private fun enqueueDownloadWork(
        context: Context,
        identifier: String,
        fileNames: Array<String?>,
        downloadUrls: Array<String?>,
        bundleAsZip: Boolean,
        scheduleLater: Boolean,
        requireWifi: Boolean,
        requireCharging: Boolean
    ) {
        val location = _selectedLocation.value
        val workId = downloadManager.enqueueDownload(
            identifier = identifier,
            fileNames = fileNames,
            downloadUrls = downloadUrls,
            bundleAsZip = bundleAsZip,
            location = location,
            scheduleLater = scheduleLater,
            requireWifi = requireWifi,
            requireCharging = requireCharging
        )

        activeWorkId = workId

        val now = System.currentTimeMillis()
        val entities = fileNames.mapIndexed { index, name ->
            DownloadTaskEntity(
                id = "${workId}_$index",
                workId = workId.toString(),
                identifier = identifier,
                fileName = name ?: "file_$index",
                fileIndex = index,
                progressPercent = 0,
                status = when {
                    scheduleLater -> DownloadTaskStatus.SCHEDULED.name
                    index == 0 -> DownloadTaskStatus.DOWNLOADING.name
                    else -> DownloadTaskStatus.QUEUED.name
                },
                isZipBundle = bundleAsZip,
                storageLocationLabel = location.title,
                createdAt = now,
                updatedAt = now
            )
        }

        viewModelScope.launch {
            localRepository.upsertDownloadTasks(entities)
            if (scheduleLater) {
                _userMessage.emit("Download scheduled to ${location.title}: WorkManager will transfer when constraints are met.")
            }
        }

        _downloadState.value = DownloadUiState(
            isDownloading = !scheduleLater,
            isScheduled = scheduleLater,
            currentFileName = if (scheduleLater) "Scheduled (waiting for Wi-Fi/Charging)..." else fileNames.firstOrNull() ?: "Starting download...",
            completedFiles = 0,
            totalFiles = fileNames.size,
            progressPercent = 0,
            isZip = bundleAsZip
        )

        observeWork(context, workId)
    }

    private fun observeWork(@Suppress("UNUSED_PARAMETER") context: Context, workId: UUID) {
        if (!observedWorkIds.add(workId)) return
        val workIdStr = workId.toString()

        viewModelScope.launch {
            downloadManager.observeWork(workId).collect { workInfo ->
                if (workInfo == null) return@collect
                val now = System.currentTimeMillis()

                when (workInfo.state) {
                    WorkInfo.State.ENQUEUED -> {
                        if (_downloadState.value.isScheduled && activeWorkId == workId) {
                            _downloadState.update {
                                it.copy(currentFileName = "Waiting for constraints (Wi-Fi/Charging)...")
                            }
                        }
                    }
                    WorkInfo.State.RUNNING -> {
                        val progress = workInfo.progress
                        val percent = progress.getInt(ArchiveDownloadWorker.PROGRESS_PERCENT, 0)
                        val currentFile = progress.getString(ArchiveDownloadWorker.CURRENT_FILE) ?: "Downloading..."
                        val currentFileIndex = progress.getInt(ArchiveDownloadWorker.CURRENT_FILE_INDEX, 0)
                        val currentFilePercent = progress.getInt(ArchiveDownloadWorker.CURRENT_FILE_PERCENT, percent)
                        val completedCount = progress.getInt(ArchiveDownloadWorker.COMPLETED_FILES_COUNT, 0)
                        val totalCount = progress.getInt(ArchiveDownloadWorker.TOTAL_FILES_COUNT, 1)

                        val existing = localRepository.getTasksForWork(workIdStr)
                        if (existing.isNotEmpty()) {
                            val updated = existing.map { task ->
                                when {
                                    currentFile.startsWith("Compressing") -> task.copy(
                                        status = DownloadTaskStatus.BUNDLING_ZIP.name,
                                        progressPercent = 95,
                                        updatedAt = now
                                    )
                                    task.fileIndex < currentFileIndex -> task.copy(
                                        status = DownloadTaskStatus.COMPLETED.name,
                                        progressPercent = 100,
                                        updatedAt = now
                                    )
                                    task.fileIndex == currentFileIndex -> task.copy(
                                        status = DownloadTaskStatus.DOWNLOADING.name,
                                        progressPercent = currentFilePercent.coerceIn(0, 100),
                                        updatedAt = now
                                    )
                                    else -> task.copy(
                                        status = DownloadTaskStatus.QUEUED.name,
                                        progressPercent = 0,
                                        updatedAt = now
                                    )
                                }
                            }
                            localRepository.upsertDownloadTasks(updated)
                        }

                        if (activeWorkId == workId) {
                            _downloadState.update {
                                it.copy(
                                    isDownloading = true,
                                    isScheduled = false,
                                    currentFileName = currentFile,
                                    progressPercent = percent,
                                    completedFiles = completedCount,
                                    totalFiles = totalCount
                                )
                            }
                        }
                    }
                    WorkInfo.State.SUCCEEDED -> {
                        val outputData = workInfo.outputData
                        val outputPath = outputData.getString(ArchiveDownloadWorker.RESULT_OUTPUT_PATH)
                        val isZip = outputData.getBoolean(ArchiveDownloadWorker.RESULT_IS_ZIP, false)
                        val total = outputData.getInt(ArchiveDownloadWorker.TOTAL_FILES_COUNT, 0)

                        val existing = localRepository.getTasksForWork(workIdStr)
                        if (existing.isNotEmpty()) {
                            val updated = existing.map { task ->
                                task.copy(
                                    status = DownloadTaskStatus.COMPLETED.name,
                                    progressPercent = 100,
                                    outputPath = outputPath,
                                    updatedAt = now
                                )
                            }
                            localRepository.upsertDownloadTasks(updated)
                        }

                        if (activeWorkId == workId) {
                            _downloadState.update {
                                it.copy(
                                    isDownloading = false,
                                    isScheduled = false,
                                    progressPercent = 100,
                                    currentFileName = "Completed",
                                    completedFiles = total,
                                    totalFiles = total,
                                    completedPath = outputPath,
                                    isZip = isZip,
                                    errorMessage = null
                                )
                            }
                        }
                    }
                    WorkInfo.State.FAILED -> {
                        val err = workInfo.outputData.getString(ArchiveDownloadWorker.ERROR_MESSAGE) ?: "Download failed"
                        val existing = localRepository.getTasksForWork(workIdStr)
                        if (existing.isNotEmpty()) {
                            val updated = existing.map { task ->
                                if (task.status != DownloadTaskStatus.COMPLETED.name) {
                                    task.copy(
                                        status = DownloadTaskStatus.FAILED.name,
                                        errorMessage = err,
                                        updatedAt = now
                                    )
                                } else task
                            }
                            localRepository.upsertDownloadTasks(updated)
                        }

                        if (activeWorkId == workId) {
                            _downloadState.update {
                                it.copy(isDownloading = false, isScheduled = false, errorMessage = err)
                            }
                        }
                    }
                    WorkInfo.State.CANCELLED -> {
                        val existing = localRepository.getTasksForWork(workIdStr)
                        if (existing.isNotEmpty()) {
                            val updated = existing.map { task ->
                                if (task.status != DownloadTaskStatus.COMPLETED.name) {
                                    task.copy(
                                        status = DownloadTaskStatus.CANCELLED.name,
                                        errorMessage = "Cancelled",
                                        updatedAt = now
                                    )
                                } else task
                            }
                            localRepository.upsertDownloadTasks(updated)
                        }

                        if (activeWorkId == workId) {
                            _downloadState.update {
                                it.copy(
                                    isDownloading = false,
                                    isScheduled = false,
                                    errorMessage = "Download was cancelled."
                                )
                            }
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    fun cancelDownloadJob(@Suppress("UNUSED_PARAMETER") context: Context, workId: UUID) {
        downloadManager.cancelDownload(workId)
        val workIdStr = workId.toString()
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            val existing = localRepository.getTasksForWork(workIdStr)
            if (existing.isNotEmpty()) {
                val updated = existing.map { task ->
                    if (task.status != DownloadTaskStatus.COMPLETED.name) {
                        task.copy(
                            status = DownloadTaskStatus.CANCELLED.name,
                            errorMessage = "Cancelled",
                            updatedAt = now
                        )
                    } else task
                }
                localRepository.upsertDownloadTasks(updated)
            }
        }
        if (activeWorkId == workId) {
            _downloadState.update { it.copy(isDownloading = false, isScheduled = false, errorMessage = "Cancelled by user") }
        }
    }

    fun dismissDownloadTask(taskId: String) {
        viewModelScope.launch {
            localRepository.deleteDownloadTask(taskId)
        }
    }

    fun clearFinishedDownloadTasks() {
        viewModelScope.launch {
            localRepository.clearFinishedDownloadTasks()
        }
    }

    fun clearAllDownloadHistory() {
        viewModelScope.launch {
            localRepository.clearAllDownloadTasks()
        }
    }

    fun cancelDownload(context: Context) {
        activeWorkId?.let { id ->
            cancelDownloadJob(context, id)
        }
    }

    fun dismissDownloadBanner() {
        _downloadState.value = DownloadUiState()
    }
}
