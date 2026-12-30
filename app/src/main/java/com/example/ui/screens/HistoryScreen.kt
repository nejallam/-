package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.ExpenseCategory
import com.example.data.model.ExpenseEntry
import com.example.data.model.formatDayHeaderArabic
import com.example.data.model.formatMoney
import com.example.ui.components.ExpenseRow
import com.example.ui.viewmodel.BudgetDashboardState
import com.example.ui.viewmodel.InsightUiState

private enum class TypeFilter(val labelRes: Int) {
    ALL(R.string.filter_all),
    PURCHASES(R.string.filter_purchases),
    REQUIREMENTS(R.string.filter_requirements),
}

@Composable
fun HistoryScreen(
    dashboard: BudgetDashboardState,
    insightState: InsightUiState,
    onRequestInsight: () -> Unit,
    onTogglePurchased: (ExpenseEntry) -> Unit,
    onDeleteExpense: (ExpenseEntry) -> Unit,
    onEditStore: (ExpenseEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedType by remember { mutableStateOf(TypeFilter.ALL) }
    var selectedCategory by remember { mutableStateOf<ExpenseCategory?>(null) }
    var selectedStore by remember { mutableStateOf<String?>(null) }

    val availableStoreNames = remember(dashboard.storeBreakdown) {
        dashboard.storeBreakdown.map { it.storeName }.toSet()
    }
    LaunchedEffect(availableStoreNames, selectedStore) {
        if (selectedStore != null && selectedStore !in availableStoreNames) {
            selectedStore = null
        }
    }

    val filteredEntries = remember(dashboard.expenses, selectedType, selectedCategory, selectedStore) {
        dashboard.expenses.filter { entry ->
            val matchesType = when (selectedType) {
                TypeFilter.ALL -> true
                TypeFilter.PURCHASES -> entry.purchased
                TypeFilter.REQUIREMENTS -> !entry.purchased
            }
            val matchesCategory = selectedCategory == null || entry.categoryEnum == selectedCategory
            val matchesStore = selectedStore == null || entry.storeName?.trim() == selectedStore
            matchesType && matchesCategory && matchesStore
        }
    }

    val groupedByDay = remember(filteredEntries) {
        filteredEntries.groupBy { formatDayHeaderArabic(it.createdAt) }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "history_title") {
                Text(
                    text = stringResource(R.string.history_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }

            // AI Monthly Budget Insight Card
            item(key = "ai_insight_card") {
                AiInsightCard(
                    insightState = insightState,
                    onRequestInsight = onRequestInsight,
                )
            }

            // Type filter chips
            item(key = "type_filters") {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TypeFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = selectedType == filter,
                            onClick = { selectedType = filter },
                            label = { Text(stringResource(filter.labelRes)) },
                            modifier = Modifier.testTag("type_filter_${filter.name}"),
                        )
                    }
                }
            }

            // Category filter row
            item(key = "category_filters") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = selectedCategory == null,
                        onClick = { selectedCategory = null },
                        label = { Text("كل الأصناف") },
                        modifier = Modifier.testTag("cat_filter_ALL"),
                    )
                    ExpenseCategory.entries.forEach { category ->
                        FilterChip(
                            selected = selectedCategory == category,
                            onClick = {
                                selectedCategory = if (selectedCategory == category) null else category
                            },
                            label = { Text(category.arabicName) },
                            modifier = Modifier.testTag("cat_filter_${category.name}"),
                        )
                    }
                }
            }

            // Store summary & filter row
            if (dashboard.storeBreakdown.isNotEmpty()) {
                item(key = "store_filters") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Storefront,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "أماكن الشراء",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterChip(
                                selected = selectedStore == null,
                                onClick = { selectedStore = null },
                                label = { Text("كل الأماكن") },
                                modifier = Modifier.testTag("store_filter_ALL"),
                            )
                            dashboard.storeBreakdown.forEach { store ->
                                val isSelected = selectedStore == store.storeName
                                FilterChip(
                                    selected = isSelected,
                                    onClick = {
                                        selectedStore = if (isSelected) null else store.storeName
                                    },
                                    label = {
                                        Text("${store.storeName} • ${formatMoney(store.totalAmount, dashboard.currency)}")
                                    },
                                    modifier = Modifier.testTag("store_filter_${store.storeName}"),
                                )
                            }
                        }
                    }
                }
            }

            if (groupedByDay.isEmpty()) {
                item(key = "empty_history") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(34.dp),
                            )
                            Text(
                                text = stringResource(R.string.empty_expenses_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            } else {
                groupedByDay.forEach { (dayLabel, entries) ->
                    item(key = "day_$dayLabel") {
                        Text(
                            text = dayLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp, start = 4.dp),
                        )
                    }
                    items(
                        items = entries,
                        key = { "hist_${it.id}" },
                    ) { entry ->
                        ExpenseRow(
                            entry = entry,
                            currency = dashboard.currency,
                            onDelete = { onDeleteExpense(entry) },
                            onTogglePurchased = { onTogglePurchased(entry) },
                            onEditStore = { onEditStore(entry) },
                            showFullDateTime = false,
                        )
                    }
                }
            }

            item(key = "history_bottom_pad") {
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun AiInsightCard(
    insightState: InsightUiState,
    onRequestInsight: () -> Unit,
) {
    val brush = Brush.linearGradient(
        colors = listOf(
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
        )
    )

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(brush),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.ai_insight_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            when (insightState) {
                is InsightUiState.Idle -> {
                    Text(
                        text = "احصل على قراءة ذكية ومختصرة لتوزيع مصاريف هذا الشهر ونصيحة عملية للتوفير.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = onRequestInsight,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.testTag("generate_insight_button"),
                    ) {
                        Text(stringResource(R.string.ai_insight_action))
                    }
                }
                is InsightUiState.Loading -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.5.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = stringResource(R.string.ai_insight_loading),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                is InsightUiState.Ready -> {
                    Text(
                        text = insightState.insight.summary,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = insightState.insight.topCategoryNote,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lightbulb,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = insightState.insight.tip,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
                is InsightUiState.Error -> {
                    Text(
                        text = insightState.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Button(
                        onClick = onRequestInsight,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.testTag("retry_insight_button"),
                    ) {
                        Text(stringResource(R.string.retry))
                    }
                }
            }
        }
    }
}
