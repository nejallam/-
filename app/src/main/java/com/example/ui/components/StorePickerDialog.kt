package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

private val DefaultPlacePresets = listOf(
    "السوق",
    "البقالة",
    "سوبر ماركت",
    "الصيدلية",
    "محطة الوقود",
    "المطعم",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StorePickerDialog(
    title: String,
    initialStoreName: String?,
    knownStores: List<String>,
    onSave: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var storeText by remember(initialStoreName) { mutableStateOf(initialStoreName.orEmpty()) }
    val suggestions = remember(knownStores) {
        (knownStores + DefaultPlacePresets)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(10)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Storefront,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(title)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = storeText,
                    onValueChange = { if (it.length <= 80) storeText = it },
                    label = { Text("اسم المتجر أو مكان الشراء") },
                    placeholder = { Text("مثال: مرجان، السوق المركزي، صيدلية الأمل") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("store_name_input"),
                )

                Text(
                    text = if (knownStores.isNotEmpty()) "أماكنك واقتراحات سريعة" else "اقتراحات سريعة",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    suggestions.forEach { suggestion ->
                        FilterChip(
                            selected = storeText.trim().equals(suggestion, ignoreCase = true),
                            onClick = { storeText = suggestion },
                            label = { Text(suggestion, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("store_chip_$suggestion"),
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(storeText.trim().ifBlank { null }) },
                modifier = Modifier.testTag("save_store_button"),
            ) {
                Text("حفظ")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!initialStoreName.isNullOrBlank()) {
                    TextButton(
                        onClick = { onSave(null) },
                        modifier = Modifier.testTag("clear_store_button"),
                    ) {
                        Text("إزالة", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("إلغاء")
                }
            }
        },
    )
}
