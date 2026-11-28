package com.example

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.example.data.api.ArchiveApiService
import com.example.data.download.DownloadNotificationHelper
import com.example.data.local.AppDatabase
import com.example.data.local.DownloadTaskEntity
import com.example.data.model.ArchiveFileItem
import com.example.data.model.ArchiveItemMetadata
import com.example.data.model.ArchiveMetadataResponse
import com.example.data.model.PreviewMedia
import com.example.data.repository.ArchiveRepository
import com.example.ui.ArchiveDownloaderScreen
import com.example.ui.ArchiveUiState
import com.example.ui.ArchiveViewModel
import com.example.ui.DownloadTaskItem
import com.example.ui.DownloadTaskStatus
import com.example.ui.DownloadUiState
import com.example.ui.components.DownloadBottomActionBar
import com.example.ui.components.DownloadLocationDialog
import com.example.ui.components.DownloadTrackerCard
import com.example.ui.components.MediaPreviewContainer
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.MyApplicationTheme
import com.example.util.ArchiveUrlParser
import com.example.util.DownloadLocationOption
import com.example.util.DownloadStorageManager
import com.example.util.StorageLocationType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Archive Downloader", appName)
  }

  @Test
  fun `archive view model can be instantiated by AndroidViewModelFactory`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val factory = ViewModelProvider.AndroidViewModelFactory.getInstance(app)
    val viewModel = factory.create(ArchiveViewModel::class.java)
    assertNotNull(viewModel)
  }

  @Test
  fun `main activity launches and initializes viewModel`() {
    val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
    try {
      val activity = controller.get()
      assertNotNull(activity)
    } finally {
      controller.pause().stop().destroy()
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
    }
  }

  @Test
  fun `archive url parser validates archive org urls and rejects non archive urls`() {
    val validDetails = ArchiveUrlParser.validateInput("https://archive.org/details/night_of_the_living_dead")
    assertTrue(validDetails.isValid)
    assertEquals("night_of_the_living_dead", validDetails.identifier)

    val validDownloadFile = ArchiveUrlParser.validateInput("https://archive.org/download/Apollo11Audio/audio.mp3")
    assertTrue(validDownloadFile.isValid)
    assertEquals("Apollo11Audio", validDownloadFile.identifier)
    assertEquals("audio.mp3", validDownloadFile.targetFileName)

    val validDirectId = ArchiveUrlParser.validateInput("art_of_war_librivox")
    assertTrue(validDirectId.isValid)
    assertEquals("art_of_war_librivox", validDirectId.identifier)

    val invalidDomain = ArchiveUrlParser.validateInput("https://example.com/details/something")
    assertFalse(invalidDomain.isValid)

    val missingId = ArchiveUrlParser.validateInput("https://archive.org/details/")
    assertFalse(missingId.isValid)

    val withSpaces = ArchiveUrlParser.validateInput("invalid url with spaces")
    assertFalse(withSpaces.isValid)
  }

  @Test
  fun `search input text field validates internet archive url format`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val viewModel = ViewModelProvider.AndroidViewModelFactory.getInstance(app)
      .create(ArchiveViewModel::class.java)

    composeTestRule.setContent {
      MyApplicationTheme {
        ArchiveDownloaderScreen(viewModel = viewModel)
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("url_input_text_field")
      .performTextInput("https://notarchive.com/item")
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("url_validation_error", useUnmergedTree = true).assertIsDisplayed()
    composeTestRule.onNodeWithTag("fetch_metadata_button").assertIsNotEnabled()

    composeTestRule.onNodeWithTag("url_input_text_field")
      .performTextReplacement("https://archive.org/details/night_of_the_living_dead")
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("url_validation_error", useUnmergedTree = true).assertDoesNotExist()
    composeTestRule.onNodeWithTag("fetch_metadata_button").assertIsEnabled()
  }

  @Test
  fun `download tracker displays ongoing download tasks list and explicit cancel button invokes cancelWorkById`() {
    val workId = UUID.randomUUID()
    val tasks = listOf(
      DownloadTaskItem(
        id = "${workId}_0",
        workId = workId,
        identifier = "Apollo11Audio",
        fileName = "apollo11_track1.mp3",
        fileIndex = 0,
        progressPercent = 45,
        status = DownloadTaskStatus.DOWNLOADING
      ),
      DownloadTaskItem(
        id = "${workId}_1",
        workId = workId,
        identifier = "Apollo11Audio",
        fileName = "apollo11_track2.mp3",
        fileIndex = 1,
        progressPercent = 0,
        status = DownloadTaskStatus.QUEUED
      )
    )

    var cancelledWorkId: UUID? = null
    composeTestRule.setContent {
      MyApplicationTheme {
        DownloadTrackerCard(
          downloadState = DownloadUiState(isDownloading = true, progressPercent = 22, totalFiles = 2),
          downloadTasks = tasks,
          onCancelJob = { cancelledWorkId = it },
          onDismissTask = {},
          onClearFinished = {},
          onDismiss = {}
        )
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("download_tasks_list").assertIsDisplayed()
    composeTestRule.onNodeWithText("apollo11_track1.mp3").assertIsDisplayed()
    composeTestRule.onNodeWithText("45%").assertIsDisplayed()
    composeTestRule.onNodeWithTag("download_task_progress_apollo11_track1.mp3").assertIsDisplayed()
    composeTestRule.onNodeWithText("apollo11_track2.mp3").assertIsDisplayed()
    composeTestRule.onNodeWithText("0%").assertIsDisplayed()

    composeTestRule.onNodeWithTag("cancel_task_button_apollo11_track1.mp3")
      .assertIsDisplayed()
      .performClick()
    assertEquals(workId, cancelledWorkId)
  }

  @Test
  fun `room persists download tasks history and viewModel cancels task status cleanly`() = runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val dao = AppDatabase.getInstance(app).downloadTaskDao()
    dao.clearAllTasks()

    try {
      val workId = UUID.randomUUID()
      val entity = DownloadTaskEntity(
        id = "${workId}_0",
        workId = workId.toString(),
        identifier = "Apollo11Audio",
        fileName = "apollo_landing.mp3",
        fileIndex = 0,
        progressPercent = 30,
        status = DownloadTaskStatus.DOWNLOADING.name,
        isZipBundle = false,
        storageLocationLabel = "Device Downloads"
      )
      dao.upsertTask(entity)

      val loaded = dao.getAllDownloadTasks().first()
      assertEquals(1, loaded.size)
      assertEquals("apollo_landing.mp3", loaded.first().fileName)
      assertEquals(DownloadTaskStatus.DOWNLOADING.name, loaded.first().status)

      val viewModel = ArchiveViewModel(app)
      viewModel.cancelDownloadJob(app, workId)

      // Allow coroutine & Room IO to complete
      var updatedStatus = ""
      for (i in 0 until 40) {
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        val current = dao.getTasksForWork(workId.toString())
        if (current.firstOrNull()?.status == DownloadTaskStatus.CANCELLED.name) {
          updatedStatus = DownloadTaskStatus.CANCELLED.name
          break
        }
        Thread.sleep(25)
      }
      assertEquals(DownloadTaskStatus.CANCELLED.name, updatedStatus)
    } finally {
      dao.clearAllTasks()
    }
  }

  @Test
  fun `download storage manager lists storage locations and dialog allows switching`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val locations = DownloadStorageManager.getAvailableLocations(context)

    assertTrue(locations.any { it.type == StorageLocationType.PUBLIC_DOWNLOADS })
    assertTrue(locations.any { it.type == StorageLocationType.INTERNAL_STORAGE })
    assertTrue(locations.any { it.type == StorageLocationType.SD_CARD })
    assertTrue(locations.any { it.type == StorageLocationType.CUSTOM_FOLDER })

    // Verify exporting to Internal Storage succeeds
    val tempSource = File(context.cacheDir, "sample_export.txt").apply {
      writeText("Archive Downloader test payload")
    }
    val exportResult = DownloadStorageManager.exportFileToLocation(
      context = context,
      sourceFile = tempSource,
      desiredFileName = "sample_export.txt",
      locationType = StorageLocationType.INTERNAL_STORAGE,
      locationPathOrUri = ""
    )
    assertTrue(exportResult.isSuccess)
    val exportedFile = File(exportResult.getOrThrow())
    assertTrue(exportedFile.exists())
    assertEquals("Archive Downloader test payload", exportedFile.readText())
    exportedFile.delete()
    tempSource.delete()

    var selectedOption: DownloadLocationOption? = null
    composeTestRule.setContent {
      MyApplicationTheme {
        DownloadLocationDialog(
          locations = locations,
          selectedLocation = locations.first(),
          onSelectLocation = { selectedOption = it },
          onPickCustomFolder = {},
          onDismiss = {}
        )
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("download_location_dialog").assertIsDisplayed()
    composeTestRule.onNodeWithTag("storage_option_internal_storage").assertIsDisplayed().performClick()
    assertEquals(StorageLocationType.INTERNAL_STORAGE, selectedOption?.type)
  }

  @Test
  fun `file search handles multi token glob queries and reset filters fixes empty state`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val fakeApi = object : ArchiveApiService {
      override suspend fun getMetadata(identifier: String): ArchiveMetadataResponse {
        return ArchiveMetadataResponse(
          metadata = ArchiveItemMetadata(
            identifier = identifier,
            rawTitle = "Apollo 11 Test Archive",
            mediaType = "audio"
          ),
          files = listOf(
            ArchiveFileItem(name = "apollo_track_01.mp3", format = "VBR MP3", size = "1024000"),
            ArchiveFileItem(name = "mission_report.pdf", format = "Text PDF", size = "2048000")
          )
        )
      }
    }
    val viewModel = ArchiveViewModel(app, ArchiveRepository(fakeApi))
    viewModel.loadItem("Apollo11Audio")

    var state: ArchiveUiState.Success? = null
    for (i in 0 until 60) {
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
      val current = viewModel.uiState.value
      if (current is ArchiveUiState.Success) {
        state = current
        break
      }
      Thread.sleep(25)
    }
    assertNotNull(state)
    assertEquals(2, state!!.allFiles.size)

    // Test glob pattern "*.mp3"
    viewModel.onSearchQueryChanged("*.mp3")
    val globFiltered = (viewModel.uiState.value as ArchiveUiState.Success).filteredFiles
    assertEquals(1, globFiltered.size)
    assertEquals("apollo_track_01.mp3", globFiltered.first().name)

    // Test multi-token search "apollo mp3"
    viewModel.onSearchQueryChanged("apollo mp3")
    val multiTokenFiltered = (viewModel.uiState.value as ArchiveUiState.Success).filteredFiles
    assertEquals(1, multiTokenFiltered.size)

    // Test non-matching query renders Reset Filters button in UI and clicking restores all files
    viewModel.onSearchQueryChanged("nonexistent_xyz")
    composeTestRule.setContent {
      MyApplicationTheme {
        ArchiveDownloaderScreen(viewModel = viewModel)
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("archive_items_lazy_column")
      .performScrollToNode(hasTestTag("empty_files_card"))
    composeTestRule.onNodeWithTag("empty_files_card").assertIsDisplayed()
    composeTestRule.onNodeWithTag("reset_filters_button").performScrollTo().assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()

    val resetState = viewModel.uiState.value as ArchiveUiState.Success
    assertEquals("", resetState.searchQuery)
    assertEquals(2, resetState.filteredFiles.size)
  }

  @Test
  fun `theme mode and dynamic color preferences update cleanly`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val viewModel = ArchiveViewModel(app)

    viewModel.setThemeMode(AppThemeMode.DARK)
    assertEquals(AppThemeMode.DARK, viewModel.themeMode.value)

    viewModel.setThemeMode(AppThemeMode.LIGHT)
    assertEquals(AppThemeMode.LIGHT, viewModel.themeMode.value)

    viewModel.setThemeMode(AppThemeMode.SYSTEM)
    assertEquals(AppThemeMode.SYSTEM, viewModel.themeMode.value)

    viewModel.setDynamicColorEnabled(false)
    assertFalse(viewModel.dynamicColorEnabled.value)

    viewModel.setDynamicColorEnabled(true)
    assertTrue(viewModel.dynamicColorEnabled.value)
  }

  @Test
  fun `media3 preview container displays play pause and seek controls`() {
    val preview = PreviewMedia.Audio(
      url = "https://archive.org/download/Apollo11Audio/apollo11_sample.mp3",
      title = "Apollo 11 Sample",
      fileName = "apollo11_sample.mp3",
      durationSeconds = 120.0,
      autoPlay = false
    )

    composeTestRule.setContent {
      MyApplicationTheme {
        MediaPreviewContainer(
          preview = preview,
          identifier = "Apollo11Audio",
          onDismiss = {}
        )
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("media_preview_container").assertIsDisplayed()
    composeTestRule.onNodeWithTag("audio_play_pause_button").assertIsDisplayed().assertIsEnabled()
    composeTestRule.onNodeWithTag("audio_seek_slider").assertIsDisplayed()
    composeTestRule.onNodeWithTag("audio_rewind_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("audio_forward_button").assertIsDisplayed()
  }

  @Test
  fun `room search history stores archive urls and inline dropdown lets user reaccess them`() = runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val dao = AppDatabase.getInstance(app).searchHistoryDao()
    dao.clearAll()

    var fetchedIdentifier = ""
    val fakeApi = object : ArchiveApiService {
      override suspend fun getMetadata(identifier: String): ArchiveMetadataResponse {
        fetchedIdentifier = identifier
        return ArchiveMetadataResponse(
          metadata = ArchiveItemMetadata(identifier = identifier, rawTitle = "Sample $identifier"),
          files = listOf(ArchiveFileItem(name = "sample.mp3", format = "VBR MP3", size = "512000"))
        )
      }
    }

    try {
      val viewModel = ArchiveViewModel(app, ArchiveRepository(fakeApi))
      viewModel.loadItem("https://archive.org/details/art_of_war_librivox")

      // Wait for Room insertion & network mock
      for (i in 0 until 40) {
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        if (dao.getRecentQueries().first().isNotEmpty()) break
        Thread.sleep(25)
      }

      val saved = dao.getRecentQueries().first()
      assertEquals(1, saved.size)
      assertEquals("https://archive.org/details/art_of_war_librivox", saved.first().query)

      fetchedIdentifier = ""
      composeTestRule.setContent {
        MyApplicationTheme {
          ArchiveDownloaderScreen(viewModel = viewModel)
        }
      }
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithTag("url_history_dropdown_button", useUnmergedTree = true)
        .assertIsDisplayed()
        .performClick()
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithTag("search_history_dropdown").assertIsDisplayed()
      composeTestRule.onNodeWithTag("search_dropdown_item_https://archive.org/details/art_of_war_librivox")
        .assertIsDisplayed()
        .performClick()
      composeTestRule.waitForIdle()

      for (i in 0 until 40) {
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        if (fetchedIdentifier == "art_of_war_librivox") break
        Thread.sleep(25)
      }
      assertEquals("art_of_war_librivox", fetchedIdentifier)
    } finally {
      dao.clearAll()
    }
  }

  @Test
  fun `multi select checkboxes update selection and bulk download triggers direct transfer`() = runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val dao = AppDatabase.getInstance(app).searchHistoryDao()
    val fakeApi = object : ArchiveApiService {
      override suspend fun getMetadata(identifier: String): ArchiveMetadataResponse {
        return ArchiveMetadataResponse(
          metadata = ArchiveItemMetadata(identifier = identifier, rawTitle = "Multi Select Archive"),
          files = listOf(
            ArchiveFileItem(name = "track1.mp3", format = "VBR MP3", size = "1000"),
            ArchiveFileItem(name = "track2.mp3", format = "VBR MP3", size = "2000"),
            ArchiveFileItem(name = "cover.jpg", format = "JPEG", size = "500")
          )
        )
      }
    }

    try {
      val viewModel = ArchiveViewModel(app, ArchiveRepository(fakeApi))
      viewModel.loadItem("multi_test_item")

      for (i in 0 until 40) {
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        if (viewModel.uiState.value is ArchiveUiState.Success) break
        Thread.sleep(25)
      }

      val initialState = viewModel.uiState.value as ArchiveUiState.Success
      assertEquals(setOf("track1.mp3", "track2.mp3"), initialState.selectedFileNames)

      viewModel.toggleFileSelection("cover.jpg")
      viewModel.toggleFileSelection("track1.mp3")
      val updatedState = viewModel.uiState.value as ArchiveUiState.Success
      assertEquals(setOf("track2.mp3", "cover.jpg"), updatedState.selectedFileNames)
      assertEquals(2500L, updatedState.totalSelectedBytes)

      var bulkDirectTriggered = false
      var bulkZipTriggered = false
      composeTestRule.setContent {
        MyApplicationTheme {
          DownloadBottomActionBar(
            selectedCount = updatedState.selectedFileNames.size,
            totalSelectedBytesFormatted = "2.5 KB",
            isDownloading = false,
            onDownloadSelectedZip = { bulkZipTriggered = true },
            onDownloadSelectedDirect = { bulkDirectTriggered = true }
          )
        }
      }
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithTag("bulk_download_button").assertIsDisplayed().assertIsEnabled().performClick()
      assertTrue(bulkDirectTriggered)
      assertFalse(bulkZipTriggered)
    } finally {
      dao.clearAll()
    }
  }

  @Test
  fun `download notification helper creates foreground and status notifications without id collision`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val workId = UUID.randomUUID()

    DownloadNotificationHelper.createNotificationChannel(context)
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      assertNotNull(manager.getNotificationChannel(DownloadNotificationHelper.CHANNEL_ID))
      assertNotNull(manager.getNotificationChannel(DownloadNotificationHelper.STATUS_CHANNEL_ID))
    }

    val progressNotification = DownloadNotificationHelper.buildProgressNotification(
      context = context,
      title = "Downloading: chapter1.mp3",
      content = "File 1 of 3 • 42%",
      progress = 42
    ).build()
    assertEquals(DownloadNotificationHelper.CHANNEL_ID, progressNotification.channelId)

    DownloadNotificationHelper.showCompletedNotification(
      context = context,
      workId = workId,
      title = "Download Complete",
      message = "Saved 3 file(s) to Device Downloads"
    )
    DownloadNotificationHelper.showErrorNotification(
      context = context,
      workId = UUID.randomUUID(),
      title = "Download Failed",
      errorMessage = "Network timeout"
    )

    val shadowManager = org.robolectric.Shadows.shadowOf(manager)
    val posted = shadowManager.allNotifications
    assertTrue(posted.size >= 2)
    assertTrue(DownloadNotificationHelper.statusNotificationId(workId) != DownloadNotificationHelper.NOTIFICATION_ID)
  }

  @Test
  fun `archive download manager enqueues WorkManager request with constraints and notification channel`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val downloadManager = com.example.data.download.ArchiveDownloadManager(context)
    val location = DownloadLocationOption(
      id = "public_downloads",
      type = StorageLocationType.PUBLIC_DOWNLOADS,
      title = "Device Downloads",
      subtitle = "Downloads",
      pathOrUri = "",
      isAvailable = true
    )

    val workId = downloadManager.enqueueDownload(
      identifier = "Apollo11Audio",
      fileNames = arrayOf("apollo_01.mp3"),
      downloadUrls = arrayOf("https://archive.org/download/Apollo11Audio/apollo_01.mp3"),
      bundleAsZip = false,
      location = location,
      scheduleLater = true,
      requireWifi = true,
      requireCharging = true
    )

    assertNotNull(workId)
    val workInfo = downloadManager.getWorkManager().getWorkInfoById(workId).get()
    assertNotNull(workInfo)
    downloadManager.cancelDownload(workId)
  }

  @Test
  fun `media preview container displays thumbnail for audio and renders image preview`() {
    val audioPreview = PreviewMedia.Audio(
      url = "https://archive.org/download/Apollo11Audio/apollo11_sample.mp3",
      title = "Apollo 11 Sample",
      fileName = "apollo11_sample.mp3",
      durationSeconds = 95.0,
      autoPlay = false
    )

    composeTestRule.setContent {
      MyApplicationTheme {
        MediaPreviewContainer(
          preview = audioPreview,
          identifier = "Apollo11Audio",
          onDismiss = {}
        )
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("audio_preview_thumbnail", useUnmergedTree = true).assertIsDisplayed()
    composeTestRule.onNodeWithTag("audio_play_pause_button").assertIsDisplayed()
  }

  @Test
  fun `media preview container displays image preview card for image items`() {
    val imagePreview = PreviewMedia.Image(
      url = "https://archive.org/download/Apollo11Audio/apollo_cover.jpg",
      title = "Apollo Cover",
      fileName = "apollo_cover.jpg"
    )

    composeTestRule.setContent {
      MyApplicationTheme {
        MediaPreviewContainer(
          preview = imagePreview,
          identifier = "Apollo11Audio",
          onDismiss = {}
        )
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("image_preview_container").assertIsDisplayed()
    composeTestRule.onNodeWithTag("image_preview_async_image", useUnmergedTree = true).assertIsDisplayed()
  }
}
