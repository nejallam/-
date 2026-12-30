package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.CategoryBreakdown
import com.example.data.model.ExpenseCategory
import com.example.data.model.ExpenseEntry
import com.example.data.model.formatMoney
import com.example.ui.components.CategoryDonutChart
import com.example.ui.components.ExpenseRow
import com.example.ui.viewmodel.BudgetDashboardState

@Composable
fun CategoriesScreen(
    dashboard: BudgetDashboardState,
    onTogglePurchased: (ExpenseEntry) -> Unit,
    onDeleteExpense: (ExpenseEntry) -> Unit,
    onEditStore: (ExpenseEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expandedCategory by remember { mutableStateOf<ExpenseCategory?>(null) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "categories_header") {
                Text(
                    text = stringResource(R.string.categories_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }

            item(key = "donut_chart") {
                CategoryDonutChart(
                    breakdown = dashboard.categoryBreakdown,
                    totalSpent = dashboard.totalSpent,
                    currency = dashboard.currency,
                )
            }

            if (dashboard.categoryBreakdown.isEmpty()) {
                item(key = "empty_categories") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(26.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Category,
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
                items(
                    items = dashboard.categoryBreakdown,
                    key = { "cat_${it.category.name}" },
                ) { item ->
                    val isExpanded = expandedCategory == item.category
                    val categoryEntries = remember(dashboard.purchases, item.category) {
                        dashboard.purchases.filter { it.categoryEnum == item.category }
                    }
                    ExpandableCategoryCard(
                        breakdown = item,
                        currency = dashboard.currency,
                        isExpanded = isExpanded,
                        entries = categoryEntries,
                        onToggleExpand = {
                            expandedCategory = if (isExpanded) null else item.category
                        },
                        onDeleteEntry = onDeleteExpense,
                        onEditStore = onEditStore,
                    )
                }
            }

            // Pending requirements section ("المتطلبات")
            item(key = "requirements_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.ShoppingBag,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.requirements_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    if (dashboard.pendingRequirementsTotal > 0.0) {
                        Text(
                            text = formatMoney(dashboard.pendingRequirementsTotal, dashboard.currency),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
            }

            if (dashboard.pendingRequirements.isEmpty()) {
                item(key = "empty_requirements") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.requirements_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(18.dp),
                        )
                    }
                }
            } else {
                items(
                    items = dashboard.pendingRequirements,
                    key = { "req_${it.id}" },
                ) { entry ->
                    ExpenseRow(
                        entry = entry,
                        currency = dashboard.currency,
                        onDelete = { onDeleteExpense(entry) },
                        onTogglePurchased = { onTogglePurchased(entry) },
                        onEditStore = { onEditStore(entry) },
                    )
                }
            }

            item(key = "bottom_pad") {
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun ExpandableCategoryCard(
    breakdown: CategoryBreakdown,
    currency: String,
    isExpanded: Boolean,
    entries: List<ExpenseEntry>,
    onToggleExpand: () -> Unit,
    onDeleteEntry: (ExpenseEntry) -> Unit,
    onEditStore: (ExpenseEntry) -> Unit,
) {
    val category = breakdown.category
    val animatedProgress by animateFloatAsState(
        targetValue = breakdown.percentage.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 240f),
        label = "cat_progress_${category.name}",
    )

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("category_card_${category.name}"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(category.accentColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = category.icon,
                        contentDescription = category.arabicName,
                        tint = category.accentColor,
                        modifier = Modifier.size(23.dp),
                    )
                }

                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = category.arabicName,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = formatMoney(breakdown.totalAmount, currency),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }

                    Spacer(Modifier.height(6.dp))

                    LinearProgressIndicator(
                        progress = { animatedProgress },
                        color = category.accentColor,
                        trackColor = category.accentColor.copy(alpha = 0.14f),
                        strokeCap = StrokeCap.Round,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(50)),
                    )

                    Spacer(Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "${breakdown.itemCount} عناصر",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "${(breakdown.percentage * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = category.accentColor,
                        )
                    }
                }

                Spacer(Modifier.width(6.dp))

                Icon(
                    imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }

            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    entries.forEach { entry ->
                        ExpenseRow(
                            entry = entry,
                            currency = currency,
                            onDelete = { onDeleteEntry(entry) },
                            onEditStore = { onEditStore(entry) },
                        )
                    }
                }
            }
        }
    }
}
