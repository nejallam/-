package com.example

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.AuthScreen
import com.example.auth.signOutUser
import com.example.data.ai.VoiceBudgetAiService
import com.example.data.firebase.BudgetRepository
import com.example.data.firebase.configureAppCheck
import com.example.data.model.ExpenseEntry
import com.example.media.ReceiptCaptureTarget
import com.example.media.ReceiptImageProcessor
import com.example.ui.components.MonthSelectorHeader
import com.example.ui.components.ReceiptScanSheet
import com.example.ui.components.SettingsSheet
import com.example.ui.components.StorePickerDialog
import com.example.ui.screens.CategoriesScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.VoiceHomeScreen
import com.example.ui.theme.MizanityTheme
import com.example.ui.viewmodel.BudgetViewModel
import com.example.ui.viewmodel.ReceiptScanUiState
import com.example.voice.ArabicVoiceController
import com.example.voice.VoiceCaptureMode
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch

private enum class AppTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
) {
    VOICE(R.string.nav_voice, Icons.Rounded.Mic, Icons.Outlined.Mic, "tab_voice"),
    CATEGORIES(R.string.nav_categories, Icons.Rounded.Category, Icons.Outlined.Category, "tab_categories"),
    HISTORY(R.string.nav_history, Icons.Rounded.History, Icons.Outlined.History, "tab_history"),
}

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Required before setContent, ViewModels, or any Firebase operation.
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            MizanityTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    MizanityAppRoot()
                }
            }
        }
    }
}

@Composable
private fun MizanityAppRoot(
    auth: FirebaseAuth = Firebase.auth,
) {
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            AuthenticatedBudgetApp(
                currentUserId = user.uid,
                userEmail = user.email,
            )
        }
    }
}

@Composable
private fun AuthenticatedBudgetApp(
    currentUserId: String,
    userEmail: String?,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: BudgetViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                BudgetViewModel(
                    repository = BudgetRepository(db),
                    aiService = VoiceBudgetAiService(),
                    currentUserId = currentUserId,
                )
            }
        },
    )

    val voiceController = remember(context) { ArabicVoiceController(context) }
    DisposableEffect(voiceController) {
        onDispose {
            voiceController.release()
        }
    }

    val dashboard by viewModel.dashboardState.collectAsStateWithLifecycle()
    val voiceState by voiceController.state.collectAsStateWithLifecycle()
    val voiceProcessing by viewModel.voiceProcessing.collectAsStateWithLifecycle()
    val insightState by viewModel.insightState.collectAsStateWithLifecycle()
    val receiptScanState by viewModel.receiptScanState.collectAsStateWithLifecycle()
    val lastDeleted by viewModel.lastDeletedEntry.collectAsStateWithLifecycle()
    val uiNotice by viewModel.uiNotice.collectAsStateWithLifecycle()

    var selectedTab by rememberSaveable { mutableStateOf(AppTab.VOICE) }
    var showSettingsSheet by rememberSaveable { mutableStateOf(false) }
    var pendingCaptureTarget by remember { mutableStateOf<ReceiptCaptureTarget?>(null) }
    var editingStoreEntry by remember { mutableStateOf<ExpenseEntry?>(null) }

    val knownStores = remember(dashboard.storeBreakdown, dashboard.expenses) {
        val fromBreakdown = dashboard.storeBreakdown.map { it.storeName }
        val fromAllEntries = dashboard.expenses.mapNotNull { it.storeName?.trim()?.takeIf { s -> s.isNotEmpty() } }
        (fromBreakdown + fromAllEntries).distinct()
    }

    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val processReceiptUri: (Uri, java.io.File?) -> Unit = { uri, tempFileToDelete ->
        scope.launch {
            val prepared = ReceiptImageProcessor.loadAndPrepare(context, uri)
            tempFileToDelete?.delete()
            prepared.onSuccess { img ->
                viewModel.scanReceiptImage(
                    jpegBytes = img.jpegBytes,
                    previewThumbnail = img.previewThumbnail,
                )
            }.onFailure { err ->
                viewModel.reportReceiptError(
                    err.localizedMessage ?: "تعذر فتح صورة الفاتورة المختارة."
                )
            }
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        val target = pendingCaptureTarget
        pendingCaptureTarget = null
        if (target != null) {
            if (success) {
                processReceiptUri(target.uri, target.file)
            } else {
                target.file.delete()
            }
        }
    }

    val launchReceiptCamera: () -> Unit = {
        try {
            val target = ReceiptImageProcessor.createCameraCaptureTarget(context)
            pendingCaptureTarget = target
            takePictureLauncher.launch(target.uri)
        } catch (e: Exception) {
            pendingCaptureTarget?.file?.delete()
            pendingCaptureTarget = null
            viewModel.reportReceiptError("تعذر فتح الكاميرا على هذا الجهاز. جرّب اختيار صورة من المعرض.")
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            launchReceiptCamera()
        } else {
            viewModel.reportReceiptError("يرجى منح إذن الكاميرا لتصوير الفاتورة، أو اختر صورة من المعرض.")
        }
    }

    val requestReceiptCamera: () -> Unit = {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            launchReceiptCamera()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val galleryPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            processReceiptUri(uri, null)
        }
    }

    val launchReceiptGallery: () -> Unit = {
        galleryPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    val startVoiceCapture: () -> Unit = {
        when {
            voiceState.isSpeaking -> voiceController.stopSpeaking()
            voiceState.isListening -> voiceController.stopCapture()
            else -> {
                viewModel.clearVoiceFeedback()
                voiceController.startCapture(
                    localeTag = dashboard.voiceLocale,
                    onSpeechHypotheses = { hypotheses ->
                        if (voiceState.captureMode == VoiceCaptureMode.LOCAL_OFFLINE) {
                            viewModel.handleLocalVoiceHypotheses(
                                hypotheses = hypotheses,
                                onSpeakReply = { reply ->
                                    voiceController.speak(reply, dashboard.voiceLocale)
                                },
                                onSavedSuccess = { voiceController.playSuccessChime() },
                            )
                        } else {
                            viewModel.handleVoiceHypotheses(
                                hypotheses = hypotheses,
                                onSpeakReply = { reply ->
                                    voiceController.speak(reply, dashboard.voiceLocale)
                                },
                                onSavedSuccess = { voiceController.playSuccessChime() },
                            )
                        }
                    },
                    onAudioRecorded = { audioBytes ->
                        viewModel.handleVoiceAudio(
                            audioBytes = audioBytes,
                            onSpeakReply = { reply ->
                                voiceController.speak(reply, dashboard.voiceLocale)
                            },
                            onSavedSuccess = { voiceController.playSuccessChime() },
                        )
                    },
                )
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasAudioPermission = granted
        if (granted) {
            startVoiceCapture()
        }
    }

    val systemSpeechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val hypotheses = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.map { it.trim() }
                ?.filter { it.isNotBlank() }
                .orEmpty()
            if (hypotheses.isNotEmpty()) {
                if (voiceState.captureMode == VoiceCaptureMode.LOCAL_OFFLINE) {
                    viewModel.handleLocalVoiceHypotheses(
                        hypotheses = hypotheses,
                        onSpeakReply = { reply ->
                            voiceController.speak(reply, dashboard.voiceLocale)
                        },
                        onSavedSuccess = { voiceController.playSuccessChime() },
                    )
                } else {
                    viewModel.handleVoiceHypotheses(
                        hypotheses = hypotheses,
                        onSpeakReply = { reply ->
                            voiceController.speak(reply, dashboard.voiceLocale)
                        },
                        onSavedSuccess = { voiceController.playSuccessChime() },
                    )
                }
            }
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val deletedLabel = stringResource(R.string.deleted_item)
    val undoLabel = stringResource(R.string.undo)

    LaunchedEffect(lastDeleted) {
        if (lastDeleted != null) {
            val res = snackbarHostState.showSnackbar(
                message = deletedLabel,
                actionLabel = undoLabel,
                duration = SnackbarDuration.Short,
            )
            if (res == SnackbarResult.ActionPerformed) {
                viewModel.undoDelete()
            } else {
                viewModel.clearLastDeleted()
            }
        }
    }

    LaunchedEffect(uiNotice) {
        val msg = uiNotice
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message = msg)
            viewModel.clearNotice()
        }
    }

    LaunchedEffect(voiceState.captureMode, dashboard.voiceLocale) {
        if (voiceState.captureMode == VoiceCaptureMode.LOCAL_OFFLINE) {
            voiceController.checkOfflineArabicSupport(dashboard.voiceLocale)
        }
    }

    // Back button returns from secondary tabs to Voice Home
    BackHandler(enabled = selectedTab != AppTab.VOICE) {
        selectedTab = AppTab.VOICE
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        tonalElevation = 3.dp,
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = selectedTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { selectedTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes),
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.testTag),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        modifier = Modifier.fillMaxHeight(),
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = selectedTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { selectedTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes),
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.testTag),
                            )
                        }
                    }
                }

                Column(modifier = Modifier.fillMaxSize()) {
                    MonthSelectorHeader(
                        monthLabel = dashboard.monthLabel,
                        onPreviousMonth = { viewModel.shiftMonth(-1) },
                        onNextMonth = { viewModel.shiftMonth(1) },
                        onOpenSettings = { showSettingsSheet = true },
                    )

                    Box(modifier = Modifier.weight(1f)) {
                        when (selectedTab) {
                            AppTab.VOICE -> VoiceHomeScreen(
                                dashboard = dashboard,
                                voiceState = voiceState,
                                voiceProcessing = voiceProcessing,
                                hasAudioPermission = hasAudioPermission,
                                onMicClick = {
                                    if (!hasAudioPermission && !voiceState.isSpeaking) {
                                        permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    } else {
                                        startVoiceCapture()
                                    }
                                },
                                onModeSelected = { mode ->
                                    voiceController.setCaptureMode(mode)
                                },
                                onRequestPermission = {
                                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                },
                                onLaunchSystemSpeech = {
                                    try {
                                        systemSpeechLauncher.launch(
                                            voiceController.buildSystemSpeechIntent(dashboard.voiceLocale)
                                        )
                                    } catch (_: Exception) {
                                        voiceController.clearError()
                                    }
                                },
                                onDownloadOfflinePack = {
                                    voiceController.downloadOfflineArabicPack(dashboard.voiceLocale)
                                },
                                onOpenVoiceSettings = {
                                    voiceController.openVoiceSettings()
                                },
                                onScanReceiptCamera = requestReceiptCamera,
                                onPickReceiptGallery = launchReceiptGallery,
                                onSpeakSummary = {
                                    val summary = viewModel.buildSpokenSummaryMessage()
                                    voiceController.speak(summary, dashboard.voiceLocale)
                                },
                                onDismissFeedback = { viewModel.clearVoiceFeedback() },
                                onDismissVoiceError = { voiceController.clearError() },
                                onTogglePurchased = { viewModel.toggleRequirementPurchased(it) },
                                onDeleteExpense = { viewModel.deleteEntry(it) },
                                onEditStore = { editingStoreEntry = it },
                            )

                            AppTab.CATEGORIES -> CategoriesScreen(
                                dashboard = dashboard,
                                onTogglePurchased = { viewModel.toggleRequirementPurchased(it) },
                                onDeleteExpense = { viewModel.deleteEntry(it) },
                                onEditStore = { editingStoreEntry = it },
                            )

                            AppTab.HISTORY -> HistoryScreen(
                                dashboard = dashboard,
                                insightState = insightState,
                                onRequestInsight = {
                                    viewModel.requestMonthlyInsight { spokenText ->
                                        voiceController.speak(spokenText, dashboard.voiceLocale)
                                    }
                                },
                                onTogglePurchased = { viewModel.toggleRequirementPurchased(it) },
                                onDeleteExpense = { viewModel.deleteEntry(it) },
                                onEditStore = { editingStoreEntry = it },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSettingsSheet) {
        SettingsSheet(
            userEmail = userEmail,
            selectedCurrency = dashboard.currency,
            selectedLocale = dashboard.voiceLocale,
            ttsEnabled = dashboard.ttsEnabled,
            captureMode = voiceState.captureMode,
            isOnDeviceAvailable = voiceState.isOnDeviceAvailable,
            offlinePackStatus = voiceState.offlinePackStatus,
            installedOfflineLocale = voiceState.installedOfflineLocale,
            offlineDownloadProgress = voiceState.offlineDownloadProgress,
            speechRate = voiceState.speechRate,
            chimesEnabled = voiceState.chimesEnabled,
            availableArabicVoices = voiceState.availableArabicVoices,
            selectedVoiceName = voiceState.selectedVoiceName,
            onCurrencySelected = { viewModel.updateCurrency(it) },
            onLocaleSelected = { locale ->
                viewModel.updateVoiceLocale(locale)
                voiceController.setSelectedVoice(voiceState.selectedVoiceName, locale)
            },
            onTtsToggle = { viewModel.updateTtsEnabled(it) },
            onCaptureModeSelected = { voiceController.setCaptureMode(it) },
            onCheckOfflinePack = { voiceController.checkOfflineArabicSupport(dashboard.voiceLocale) },
            onDownloadOfflinePack = { voiceController.downloadOfflineArabicPack(dashboard.voiceLocale) },
            onOpenVoiceSettings = { voiceController.openVoiceSettings() },
            onSpeechRateSelected = { voiceController.setSpeechRate(it) },
            onChimesToggle = { voiceController.setChimesEnabled(it) },
            onVoiceSelected = { voiceName ->
                voiceController.setSelectedVoice(voiceName, dashboard.voiceLocale)
            },
            onTestVoice = { voiceController.speakSample(dashboard.voiceLocale) },
            onSignOut = {
                showSettingsSheet = false
                voiceController.release()
                signOutUser(credentialManager, scope)
            },
            onDismiss = { showSettingsSheet = false },
        )
    }

    if (receiptScanState !is ReceiptScanUiState.Idle) {
        ReceiptScanSheet(
            scanState = receiptScanState,
            currency = dashboard.currency,
            knownStores = knownStores,
            onToggleItem = { viewModel.toggleReceiptItem(it) },
            onEditItem = { id, title, amount, category ->
                viewModel.updateReceiptItem(id, title, amount, category)
            },
            onEditMerchantName = { viewModel.updateReceiptMerchantName(it) },
            onRemoveItem = { viewModel.removeReceiptItem(it) },
            onSaveSelected = {
                viewModel.saveSelectedReceiptItems(
                    onSpeakReply = { reply ->
                        voiceController.speak(reply, dashboard.voiceLocale)
                    },
                    onSavedSuccess = { voiceController.playSuccessChime() },
                )
            },
            onRetakePhoto = requestReceiptCamera,
            onPickFromGallery = launchReceiptGallery,
            onDismiss = { viewModel.dismissReceiptScan() },
        )
    }

    editingStoreEntry?.let { entry ->
        StorePickerDialog(
            title = "مكان شراء «${entry.title}»",
            initialStoreName = entry.storeName,
            knownStores = knownStores,
            onSave = { newStore ->
                viewModel.updateEntryStoreName(entry, newStore)
                editingStoreEntry = null
            },
            onDismiss = { editingStoreEntry = null },
        )
    }
}
