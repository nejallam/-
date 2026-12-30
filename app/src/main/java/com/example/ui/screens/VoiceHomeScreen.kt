package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.ExpenseEntry
import com.example.ui.components.BudgetHeroCard
import com.example.ui.components.ExpenseRow
import com.example.ui.components.VoiceOrb
import com.example.ui.viewmodel.BudgetDashboardState
import com.example.ui.viewmodel.VoiceProcessingState
import com.example.voice.OfflinePackStatus
import com.example.voice.VoiceCaptureMode
import com.example.voice.VoiceUiState
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceHomeScreen(
    dashboard: BudgetDashboardState,
    voiceState: VoiceUiState,
    voiceProcessing: VoiceProcessingState,
    hasAudioPermission: Boolean,
    onMicClick: () -> Unit,
    onModeSelected: (VoiceCaptureMode) -> Unit,
    onRequestPermission: () -> Unit,
    onLaunchSystemSpeech: () -> Unit,
    onDownloadOfflinePack: () -> Unit,
    onOpenVoiceSettings: () -> Unit,
    onScanReceiptCamera: () -> Unit,
    onPickReceiptGallery: () -> Unit,
    onSpeakSummary: () -> Unit,
    onDismissFeedback: () -> Unit,
    onDismissVoiceError: () -> Unit,
    onTogglePurchased: (ExpenseEntry) -> Unit,
    onDeleteExpense: (ExpenseEntry) -> Unit,
    onEditStore: (ExpenseEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isAnalyzing = voiceProcessing is VoiceProcessingState.Analyzing
    val haptics = LocalHapticFeedback.current

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item(key = "hero_budget_card") {
                BudgetHeroCard(
                    totalSpent = dashboard.totalSpent,
                    monthlyBudget = dashboard.monthlyBudget,
                    remainingBudget = dashboard.remainingBudget,
                    spentRatio = dashboard.spentRatio,
                    isOverBudget = dashboard.isOverBudget,
                    currency = dashboard.currency,
                    onSpeakSummary = onSpeakSummary,
                )
            }

            // Voice-Only Interaction Stage
            item(key = "voice_stage") {
                Surface(
                    shape = RoundedCornerShape(30.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        // Quick voice mode toggle
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            VoiceCaptureMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = voiceState.captureMode == mode,
                                    onClick = {
                                        if (!voiceState.isListening && !isAnalyzing) {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onModeSelected(mode)
                                        }
                                    },
                                    enabled = !voiceState.isListening && !isAnalyzing,
                                    label = { Text(mode.arabicLabel) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = when (mode) {
                                                VoiceCaptureMode.SMART_AUDIO -> Icons.Rounded.AutoAwesome
                                                VoiceCaptureMode.INSTANT_SPEECH -> Icons.Rounded.GraphicEq
                                                VoiceCaptureMode.LOCAL_OFFLINE -> Icons.Rounded.CloudOff
                                            },
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    },
                                    modifier = Modifier.testTag("voice_mode_${mode.name}"),
                                )
                            }
                        }

                        if (voiceState.captureMode == VoiceCaptureMode.LOCAL_OFFLINE) {
                            Spacer(Modifier.height(8.dp))
                            OfflinePackStatusCard(
                                voiceState = voiceState,
                                onDownloadOfflinePack = onDownloadOfflinePack,
                                onOpenVoiceSettings = onOpenVoiceSettings,
                                onSwitchToSmartAudio = { onModeSelected(VoiceCaptureMode.SMART_AUDIO) },
                            )
                        }

                        Spacer(Modifier.height(10.dp))

                        val statusLabel = when {
                            isAnalyzing -> stringResource(R.string.voice_analyzing)
                            voiceState.isSpeaking -> "يتحدث التطبيق الآن… اضغط للإيقاف"
                            voiceState.isListening && voiceState.captureMode == VoiceCaptureMode.SMART_AUDIO -> {
                                val sec = String.format(Locale.US, "00:%02d", voiceState.recordingSeconds)
                                "جاري التسجيل بجودة عالية ($sec) • اضغط للإرسال"
                            }
                            voiceState.isListening && voiceState.captureMode == VoiceCaptureMode.LOCAL_OFFLINE -> {
                                "جاري الاستماع محلياً بدون نت…"
                            }
                            voiceState.isListening -> stringResource(R.string.voice_listening)
                            else -> stringResource(R.string.voice_tap_to_speak)
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (voiceState.isSpeaking) {
                                Icon(
                                    imageVector = Icons.Rounded.VolumeUp,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Text(
                                text = statusLabel,
                                style = MaterialTheme.typography.titleMedium,
                                color = when {
                                    voiceState.isListening -> MaterialTheme.colorScheme.secondary
                                    voiceState.isSpeaking -> MaterialTheme.colorScheme.tertiary
                                    isAnalyzing -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.onSurface
                                },
                                textAlign = TextAlign.Center,
                            )
                        }

                        Spacer(Modifier.height(4.dp))

                        VoiceOrb(
                            isListening = voiceState.isListening,
                            isSpeaking = voiceState.isSpeaking,
                            isAnalyzing = isAnalyzing,
                            rmsLevel = voiceState.rmsLevel,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onMicClick()
                            },
                        )

                        // Live partial transcript (Instant Speech & Local Offline modes)
                        AnimatedVisibility(
                            visible = voiceState.partialTranscript.isNotBlank() &&
                                (voiceState.isListening || isAnalyzing) &&
                                voiceState.captureMode != VoiceCaptureMode.SMART_AUDIO,
                            enter = fadeIn(),
                            exit = fadeOut(),
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp),
                            ) {
                                Text(
                                    text = "«${voiceState.partialTranscript}»",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                )
                            }
                        }

                        // Permission warning card
                        if (!hasAudioPermission) {
                            Spacer(Modifier.height(10.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.voice_permission_required),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        textAlign = TextAlign.Center,
                                    )
                                    Button(
                                        onClick = onRequestPermission,
                                        modifier = Modifier.testTag("grant_mic_permission_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Mic,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.voice_permission_button))
                                    }
                                }
                            }
                        }

                        // System recognizer fallback when direct speech service missing
                        if (hasAudioPermission &&
                            voiceState.captureMode != VoiceCaptureMode.SMART_AUDIO &&
                            !voiceState.isRecognitionAvailable &&
                            !(voiceState.captureMode == VoiceCaptureMode.LOCAL_OFFLINE && voiceState.isOnDeviceAvailable)
                        ) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = stringResource(R.string.voice_unavailable),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = onLaunchSystemSpeech,
                                modifier = Modifier.testTag("system_speech_fallback_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.RecordVoiceOver,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.voice_system_dialog_button))
                            }
                        }

                        // Voice error banner
                        AnimatedVisibility(visible = !voiceState.errorMessage.isNullOrBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = voiceState.errorMessage.orEmpty(),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.weight(1f),
                                    )
                                    IconButton(onClick = onDismissVoiceError) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.close),
                                            tint = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }

                        // AI parsed feedback banner with exact heard transcript
                        AnimatedVisibility(visible = voiceProcessing is VoiceProcessingState.Feedback) {
                            val feedback = voiceProcessing as? VoiceProcessingState.Feedback
                            if (feedback != null) {
                                Surface(
                                    color = if (feedback.isError) {
                                        MaterialTheme.colorScheme.errorContainer
                                    } else {
                                        MaterialTheme.colorScheme.primaryContainer
                                    },
                                    shape = RoundedCornerShape(18.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 10.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = if (feedback.isError) {
                                                Icons.Rounded.ErrorOutline
                                            } else {
                                                Icons.Rounded.CheckCircleOutline
                                            },
                                            contentDescription = null,
                                            tint = if (feedback.isError) {
                                                MaterialTheme.colorScheme.error
                                            } else {
                                                MaterialTheme.colorScheme.primary
                                            },
                                            modifier = Modifier.size(22.dp),
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            if (!feedback.heardTranscript.isNullOrBlank()) {
                                                Text(
                                                    text = "«${feedback.heardTranscript}»",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                                                )
                                            }
                                            Text(
                                                text = feedback.message,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = if (feedback.isError) {
                                                    MaterialTheme.colorScheme.onErrorContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onPrimaryContainer
                                                },
                                            )
                                        }
                                        IconButton(onClick = onDismissFeedback) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = stringResource(R.string.close),
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        // Receipt scanning actions (Camera + zero-permission Photo Picker)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onScanReceiptCamera()
                                },
                                enabled = !voiceState.isListening && !isAnalyzing,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.testTag("scan_receipt_camera_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CameraAlt,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("تصوير فاتورة")
                            }
                            OutlinedButton(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onPickReceiptGallery()
                                },
                                enabled = !voiceState.isListening && !isAnalyzing,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.testTag("pick_receipt_gallery_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PhotoLibrary,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("من المعرض")
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            VoiceHintPill("«اشتريت خضار بـ 85»")
                            VoiceHintPill("«حليب بـ 12 من مرجان»")
                            VoiceHintPill("«أحتاج زيت وطحين بـ 60»")
                            VoiceHintPill("«الميزانية 6000»")
                            VoiceHintPill("«كم بقي من الميزانية؟»")
                        }
                    }
                }
            }

            // Recent entries header
            item(key = "recent_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.recent_entries_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    if (dashboard.expenses.isNotEmpty()) {
                        Text(
                            text = "${dashboard.expenses.size} عملية",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (dashboard.errorMessage != null) {
                item(key = "db_error") {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = dashboard.errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
            }

            val recentItems = dashboard.expenses.take(6)
            if (recentItems.isEmpty() && !dashboard.isLoading) {
                item(key = "empty_state") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                            Text(
                                text = stringResource(R.string.empty_expenses_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = stringResource(R.string.empty_expenses_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            } else {
                items(items = recentItems, key = { it.id }) { entry ->
                    ExpenseRow(
                        entry = entry,
                        currency = dashboard.currency,
                        onDelete = { onDeleteExpense(entry) },
                        onTogglePurchased = { onTogglePurchased(entry) },
                        onEditStore = { onEditStore(entry) },
                    )
                }
            }

            item(key = "bottom_spacer") {
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OfflinePackStatusCard(
    voiceState: VoiceUiState,
    onDownloadOfflinePack: () -> Unit,
    onOpenVoiceSettings: () -> Unit,
    onSwitchToSmartAudio: () -> Unit,
) {
    val status = voiceState.offlinePackStatus
    val isReady = status == OfflinePackStatus.READY
    val isDownloading = status == OfflinePackStatus.DOWNLOADING
    val needsAction = status == OfflinePackStatus.DOWNLOADABLE ||
        status == OfflinePackStatus.UNSUPPORTED ||
        status == OfflinePackStatus.SCHEDULED

    val containerColor = when {
        isReady -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        needsAction -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val contentColor = when {
        isReady -> MaterialTheme.colorScheme.onPrimaryContainer
        needsAction -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        color = containerColor,
        shape = if (needsAction || isDownloading) RoundedCornerShape(18.dp) else RoundedCornerShape(50),
        modifier = if (needsAction || isDownloading) Modifier.fillMaxWidth() else Modifier,
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = 12.dp,
                vertical = if (needsAction || isDownloading) 10.dp else 5.dp,
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = if (isReady) Icons.Rounded.CheckCircleOutline else Icons.Rounded.CloudOff,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(16.dp),
                )
                val statusText = when (status) {
                    OfflinePackStatus.READY -> {
                        val tag = voiceState.installedOfflineLocale?.let { " ($it)" }.orEmpty()
                        "الوضع المحلي جاهز$tag • بدون إنترنت"
                    }
                    OfflinePackStatus.CHECKING -> "جاري فحص حزمة العربية المحلية…"
                    OfflinePackStatus.DOWNLOADING -> {
                        val pct = voiceState.offlineDownloadProgress ?: 0
                        "جاري تحميل حزمة العربية المحلية ($pct%)…"
                    }
                    OfflinePackStatus.SCHEDULED ->
                        "تمت جدولة تحميل حزمة العربية • يُستكمل عند توفر الشبكة"
                    OfflinePackStatus.DOWNLOADABLE ->
                        "حزمة العربية المحلية غير مثبّتة على الجهاز بعد"
                    OfflinePackStatus.UNSUPPORTED ->
                        "حزمة العربية المحلية غير مدعومة على هذا الجهاز حالياً"
                    OfflinePackStatus.UNKNOWN ->
                        if (voiceState.isOnDeviceAvailable) {
                            "الوضع المحلي • سيجرب تلقائياً أفضل حزمة عربية متوفرة"
                        } else {
                            "الوضع المحلي • يعتمد على حزمة الصوت العربية المثبّتة"
                        }
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor,
                    textAlign = TextAlign.Center,
                )
            }

            if (isDownloading) {
                val progress = ((voiceState.offlineDownloadProgress ?: 0) / 100f).coerceIn(0f, 1f)
                if (progress > 0f) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }

            if (needsAction) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (status == OfflinePackStatus.DOWNLOADABLE) {
                        FilledTonalButton(
                            onClick = onDownloadOfflinePack,
                            modifier = Modifier.testTag("download_offline_arabic_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("تحميل حزمة العربية")
                        }
                    }
                    OutlinedButton(
                        onClick = onOpenVoiceSettings,
                        modifier = Modifier.testTag("open_voice_settings_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("إعدادات الصوت")
                    }
                    OutlinedButton(
                        onClick = onSwitchToSmartAudio,
                        modifier = Modifier.testTag("switch_to_smart_audio_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("صوت ذكي AI")
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceHintPill(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(50),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}
