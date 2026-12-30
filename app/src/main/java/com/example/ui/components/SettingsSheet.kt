package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.SupportedCurrencies
import com.example.data.model.SupportedVoiceLocales
import com.example.voice.ArabicVoiceOption
import com.example.voice.OfflinePackStatus
import com.example.voice.SpeechRatePreset
import com.example.voice.VoiceCaptureMode
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsSheet(
    userEmail: String?,
    selectedCurrency: String,
    selectedLocale: String,
    ttsEnabled: Boolean,
    captureMode: VoiceCaptureMode,
    isOnDeviceAvailable: Boolean,
    offlinePackStatus: OfflinePackStatus,
    installedOfflineLocale: String?,
    offlineDownloadProgress: Int?,
    speechRate: Float,
    chimesEnabled: Boolean,
    availableArabicVoices: List<ArabicVoiceOption>,
    selectedVoiceName: String?,
    onCurrencySelected: (String) -> Unit,
    onLocaleSelected: (String) -> Unit,
    onTtsToggle: (Boolean) -> Unit,
    onCaptureModeSelected: (VoiceCaptureMode) -> Unit,
    onCheckOfflinePack: () -> Unit,
    onDownloadOfflinePack: () -> Unit,
    onOpenVoiceSettings: () -> Unit,
    onSpeechRateSelected: (Float) -> Unit,
    onChimesToggle: (Boolean) -> Unit,
    onVoiceSelected: (String?) -> Unit,
    onTestVoice: () -> Unit,
    onSignOut: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            if (!userEmail.isNullOrBlank()) {
                Text(
                    text = userEmail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.settings_voice_budget_tip),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }

            // Voice recognition mode
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "وضع الاستماع والتعرف الصوتي",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    VoiceCaptureMode.entries.forEach { mode ->
                        FilterChip(
                            selected = mode == captureMode,
                            onClick = { onCaptureModeSelected(mode) },
                            label = { Text("${mode.arabicLabel} • ${mode.subtitle}") },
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
                            modifier = Modifier.testTag("settings_mode_${mode.name}"),
                        )
                    }
                }
                if (captureMode == VoiceCaptureMode.LOCAL_OFFLINE) {
                    val caption = when (offlinePackStatus) {
                        OfflinePackStatus.READY -> {
                            val tag = installedOfflineLocale?.let { " ($it)" }.orEmpty()
                            "حزمة العربية المحلية مثبّتة وجاهزة$tag. التطبيق يعمل محلياً بالكامل للتعرف والتصنيف."
                        }
                        OfflinePackStatus.CHECKING -> "جاري فحص حزم اللغة العربية المثبّتة على الجهاز…"
                        OfflinePackStatus.DOWNLOADING ->
                            "جاري تحميل حزمة اللغة العربية المحلية (${offlineDownloadProgress ?: 0}%)…"
                        OfflinePackStatus.SCHEDULED ->
                            "تمت جدولة تحميل حزمة العربية في النظام. افتح الاتصال بالإنترنت لإكمال التثبيت."
                        OfflinePackStatus.DOWNLOADABLE ->
                            "حزمة العربية المحلية غير مثبّتة بعد ولكنها متاحة للتحميل على هذا الجهاز."
                        OfflinePackStatus.UNSUPPORTED ->
                            "محرك التعرف المحلي على هذا الجهاز لا يوفر حزمة عربية حالياً. يمكنك استخدام «صوت ذكي AI»."
                        OfflinePackStatus.UNKNOWN ->
                            if (isOnDeviceAvailable) {
                                "هذا الجهاز يدعم التعرف المحلي. اضغط فحص أو تأكد من تثبيت حزمة العربية في إعدادات الصوت."
                            } else {
                                "التعرف المحلي المدمج غير متاح على إصدار النظام هذا؛ سيُطلب تفضيل الوضع غير المتصل باستخدام حزمة العربية المثبّتة."
                            }
                    }
                    Text(
                        text = caption,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (offlinePackStatus == OfflinePackStatus.DOWNLOADABLE) {
                            FilledTonalButton(
                                onClick = onDownloadOfflinePack,
                                modifier = Modifier.testTag("settings_download_offline_button"),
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
                            onClick = onCheckOfflinePack,
                            modifier = Modifier.testTag("settings_check_offline_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("فحص الحزمة")
                        }
                        OutlinedButton(
                            onClick = onOpenVoiceSettings,
                            modifier = Modifier.testTag("settings_open_voice_settings_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("إعدادات الصوت")
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.settings_tts),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Switch(
                    checked = ttsEnabled,
                    onCheckedChange = onTtsToggle,
                    modifier = Modifier.testTag("tts_toggle_switch"),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "نغمات البدء وتأكيد الحفظ",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Switch(
                    checked = chimesEnabled,
                    onCheckedChange = onChimesToggle,
                    modifier = Modifier.testTag("chimes_toggle_switch"),
                )
            }

            // Speech rate & test button
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "سرعة القراءة الصوتية",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SpeechRatePreset.entries.forEach { preset ->
                        FilterChip(
                            selected = abs(speechRate - preset.rate) < 0.05f,
                            onClick = { onSpeechRateSelected(preset.rate) },
                            label = { Text(preset.arabicLabel) },
                            modifier = Modifier.testTag("speech_rate_${preset.name}"),
                        )
                    }
                }

                if (availableArabicVoices.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "اختيار الصوت العربي المثبّت",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = selectedVoiceName == null,
                            onClick = { onVoiceSelected(null) },
                            label = { Text("تلقائي (أفضل جودة)") },
                            modifier = Modifier.testTag("tts_voice_auto"),
                        )
                        availableArabicVoices.forEach { option ->
                            FilterChip(
                                selected = selectedVoiceName == option.id,
                                onClick = { onVoiceSelected(option.id) },
                                label = { Text(option.displayName) },
                                modifier = Modifier.testTag("tts_voice_${option.id}"),
                            )
                        }
                    }
                }

                FilledTonalButton(
                    onClick = onTestVoice,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("test_voice_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VolumeUp,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("تجربة الصوت الآن")
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.settings_currency),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SupportedCurrencies.forEach { option ->
                        FilterChip(
                            selected = option.symbol == selectedCurrency,
                            onClick = { onCurrencySelected(option.symbol) },
                            label = { Text("${option.symbol} (${option.arabicLabel})") },
                            modifier = Modifier.testTag("currency_chip_${option.symbol}"),
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.settings_dialect),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SupportedVoiceLocales.forEach { option ->
                        FilterChip(
                            selected = option.tag == selectedLocale,
                            onClick = { onLocaleSelected(option.tag) },
                            label = { Text(option.arabicLabel) },
                            modifier = Modifier.testTag("locale_chip_${option.tag}"),
                        )
                    }
                }
            }

            Spacer(Modifier.height(4.dp))

            OutlinedButton(
                onClick = onSignOut,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("sign_out_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Logout,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.settings_sign_out))
            }
        }
    }
}
