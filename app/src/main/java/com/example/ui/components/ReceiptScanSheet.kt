package com.example.ui.components

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ExpenseCategory
import com.example.data.model.ParsedReceiptResult
import com.example.data.model.ReceiptItemDraft
import com.example.data.model.formatMoney
import com.example.ui.viewmodel.ReceiptScanUiState
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReceiptScanSheet(
    scanState: ReceiptScanUiState,
    currency: String,
    knownStores: List<String>,
    onToggleItem: (String) -> Unit,
    onEditItem: (itemId: String, title: String, amount: Double, category: ExpenseCategory) -> Unit,
    onEditMerchantName: (String?) -> Unit,
    onRemoveItem: (String) -> Unit,
    onSaveSelected: () -> Unit,
    onRetakePhoto: () -> Unit,
    onPickFromGallery: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var editingItem by remember { mutableStateOf<ReceiptItemDraft?>(null) }
    var editingMerchant by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = {
            if (scanState !is ReceiptScanUiState.Saving) {
                onDismiss()
            }
        },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ReceiptLong,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column {
                    Text(
                        text = "قراءة الفاتورة",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "راجع المشتريات والأثمنة قبل الحفظ",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            when (scanState) {
                is ReceiptScanUiState.Idle -> Unit

                is ReceiptScanUiState.Scanning -> {
                    ReceiptScanningBody(previewThumbnail = scanState.previewThumbnail)
                }

                is ReceiptScanUiState.Error -> {
                    ReceiptErrorBody(
                        message = scanState.message,
                        previewThumbnail = scanState.previewThumbnail,
                        onRetakePhoto = onRetakePhoto,
                        onPickFromGallery = onPickFromGallery,
                        onDismiss = onDismiss,
                    )
                }

                is ReceiptScanUiState.Review -> {
                    ReceiptReviewBody(
                        result = scanState.result,
                        previewThumbnail = scanState.previewThumbnail,
                        currency = currency,
                        isSaving = false,
                        onToggleItem = onToggleItem,
                        onEditClick = { editingItem = it },
                        onEditMerchantClick = { editingMerchant = true },
                        onRemoveItem = onRemoveItem,
                        onSaveSelected = onSaveSelected,
                        onRetakePhoto = onRetakePhoto,
                    )
                }

                is ReceiptScanUiState.Saving -> {
                    ReceiptReviewBody(
                        result = scanState.result,
                        previewThumbnail = scanState.previewThumbnail,
                        currency = currency,
                        isSaving = true,
                        onToggleItem = {},
                        onEditClick = {},
                        onEditMerchantClick = {},
                        onRemoveItem = {},
                        onSaveSelected = {},
                        onRetakePhoto = {},
                    )
                }
            }
        }
    }

    if (editingMerchant) {
        val currentReview = scanState as? ReceiptScanUiState.Review
        if (currentReview != null) {
            StorePickerDialog(
                title = "مكان شراء الفاتورة",
                initialStoreName = currentReview.result.merchantName,
                knownStores = knownStores,
                onSave = { newStore ->
                    onEditMerchantName(newStore)
                    editingMerchant = false
                },
                onDismiss = { editingMerchant = false },
            )
        }
    }

    editingItem?.let { item ->
        EditReceiptItemDialog(
            item = item,
            currency = currency,
            onConfirm = { newTitle, newAmount, newCategory ->
                onEditItem(item.id, newTitle, newAmount, newCategory)
                editingItem = null
            },
            onDismiss = { editingItem = null },
        )
    }
}

@Composable
private fun ReceiptScanningBody(previewThumbnail: ImageBitmap?) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (previewThumbnail != null) {
            Image(
                bitmap = previewThumbnail,
                contentDescription = "معاينة الفاتورة",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .height(170.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp)),
            )
        }
        CircularProgressIndicator(
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(38.dp),
        )
        Text(
            text = "جاري قراءة الفاتورة واستخراج المشتريات والأثمنة…",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            text = "يتم تصنيف كل منتج تلقائياً حسب صنفه",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReceiptErrorBody(
    message: String,
    previewThumbnail: ImageBitmap?,
    onRetakePhoto: () -> Unit,
    onPickFromGallery: () -> Unit,
    onDismiss: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (previewThumbnail != null) {
            Image(
                bitmap = previewThumbnail,
                contentDescription = "معاينة الفاتورة",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .height(130.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp)),
            )
        }
        Surface(
            color = MaterialTheme.colorScheme.errorContainer,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = onRetakePhoto,
                modifier = Modifier.testTag("receipt_retry_camera_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CameraAlt,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("تصوير أخرى")
            }
            OutlinedButton(
                onClick = onPickFromGallery,
                modifier = Modifier.testTag("receipt_retry_gallery_button"),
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
        TextButton(onClick = onDismiss) {
            Text("إغلاق")
        }
    }
}

@Composable
private fun ReceiptReviewBody(
    result: ParsedReceiptResult,
    previewThumbnail: ImageBitmap?,
    currency: String,
    isSaving: Boolean,
    onToggleItem: (String) -> Unit,
    onEditClick: (ReceiptItemDraft) -> Unit,
    onEditMerchantClick: () -> Unit,
    onRemoveItem: (String) -> Unit,
    onSaveSelected: () -> Unit,
    onRetakePhoto: () -> Unit,
) {
    val selectedItems = result.items.filter { it.selected }
    val selectedTotal = selectedItems.sumOf { it.amount }
    val printedTotal = result.receiptTotal
    val totalsMatch = printedTotal != null && abs(selectedTotal - printedTotal) < 0.05

    // Summary header card
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !isSaving, onClick = onEditMerchantClick),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (previewThumbnail != null) {
                Image(
                    bitmap = previewThumbnail,
                    contentDescription = "صورة الفاتورة",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(14.dp)),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Storefront,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = result.merchantName ?: "اضغط لتحديد مكان الشراء",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "تعديل مكان الشراء",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                }
                if (!result.receiptDate.isNullOrBlank()) {
                    Text(
                        text = result.receiptDate,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "المحدد: ${formatMoney(selectedTotal, currency)}",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    if (printedTotal != null) {
                        Icon(
                            imageVector = if (totalsMatch) Icons.Rounded.CheckCircleOutline else Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = if (totalsMatch) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = "المطبوع: ${formatMoney(printedTotal, currency)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                        )
                    }
                }
            }
        }
    }

    if (result.items.isEmpty()) {
        Text(
            text = "لا توجد عناصر متبقية في القائمة.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            textAlign = TextAlign.Center,
        )
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 310.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(items = result.items, key = { it.id }) { item ->
                ReceiptDraftRow(
                    item = item,
                    currency = currency,
                    enabled = !isSaving,
                    onToggle = { onToggleItem(item.id) },
                    onEdit = { onEditClick(item) },
                    onRemove = { onRemoveItem(item.id) },
                )
            }
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedButton(
            onClick = onRetakePhoto,
            enabled = !isSaving,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .height(50.dp)
                .testTag("receipt_rescan_button"),
        ) {
            Icon(
                imageVector = Icons.Rounded.CameraAlt,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text("أخرى")
        }

        Button(
            onClick = onSaveSelected,
            enabled = !isSaving && selectedItems.isNotEmpty(),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .weight(1f)
                .height(50.dp)
                .testTag("save_receipt_items_button"),
        ) {
            if (isSaving) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("جاري الحفظ…")
            } else {
                Text(
                    text = "حفظ (${selectedItems.size}) • ${formatMoney(selectedTotal, currency)}",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ReceiptDraftRow(
    item: ReceiptItemDraft,
    currency: String,
    enabled: Boolean,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
) {
    Surface(
        color = if (item.selected) {
            MaterialTheme.colorScheme.surfaceContainerLow
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.45f)
        },
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onEdit() },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = item.selected,
                onCheckedChange = { if (enabled) onToggle() },
                enabled = enabled,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = if (item.quantity > 1) "${item.title} (×${item.quantity})" else item.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(item.category.accentColor),
                    )
                    Text(
                        text = item.category.arabicName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = formatMoney(item.amount, currency),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
            IconButton(onClick = onEdit, enabled = enabled) {
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = "تعديل العنصر",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(onClick = onRemove, enabled = enabled) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "إزالة العنصر",
                    tint = MaterialTheme.colorScheme.error.copy(alpha = 0.85f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditReceiptItemDialog(
    item: ReceiptItemDraft,
    currency: String,
    onConfirm: (title: String, amount: Double, category: ExpenseCategory) -> Unit,
    onDismiss: () -> Unit,
) {
    var titleText by remember(item.id) { mutableStateOf(item.title) }
    var amountText by remember(item.id) {
        mutableStateOf(if (item.amount % 1.0 == 0.0) item.amount.toInt().toString() else item.amount.toString())
    }
    var selectedCategory by remember(item.id) { mutableStateOf(item.category) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تعديل العنصر") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = titleText,
                    onValueChange = { titleText = it },
                    label = { Text("اسم المشتريات") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("الثمن ($currency)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = "الصنف",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ExpenseCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat.arabicName, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsedAmount = amountText.replace(',', '.').toDoubleOrNull() ?: item.amount
                    onConfirm(titleText, parsedAmount, selectedCategory)
                },
                enabled = titleText.isNotBlank(),
            ) {
                Text("حفظ التعديل")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء")
            }
        },
    )
}
