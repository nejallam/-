package com.example.data.model

import androidx.annotation.Keep
import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Checkroom
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocalHospital
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.ShoppingBasket
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.R
import com.example.ui.theme.CategoryBillsColor
import com.example.ui.theme.CategoryEntertainmentColor
import com.example.ui.theme.CategoryFoodColor
import com.example.ui.theme.CategoryHealthColor
import com.example.ui.theme.CategoryHomeColor
import com.example.ui.theme.CategoryOtherColor
import com.example.ui.theme.CategoryShoppingColor
import com.example.ui.theme.CategoryTransportColor
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.text.NumberFormat
import java.util.Calendar
import java.util.Locale

enum class ExpenseCategory(
    @StringRes val labelRes: Int,
    val arabicName: String,
    val accentColor: Color,
    val icon: ImageVector,
) {
    FOOD(R.string.cat_food, "طعام وبقالة", CategoryFoodColor, Icons.Rounded.ShoppingBasket),
    BILLS(R.string.cat_bills, "فواتير وخدمات", CategoryBillsColor, Icons.Rounded.ReceiptLong),
    TRANSPORT(R.string.cat_transport, "مواصلات ووقود", CategoryTransportColor, Icons.Rounded.DirectionsCar),
    HOME(R.string.cat_home, "سكن ومنزل", CategoryHomeColor, Icons.Rounded.Home),
    HEALTH(R.string.cat_health, "صحة وصيدلية", CategoryHealthColor, Icons.Rounded.LocalHospital),
    SHOPPING(R.string.cat_shopping, "ملابس وتسوّق", CategoryShoppingColor, Icons.Rounded.Checkroom),
    ENTERTAINMENT(R.string.cat_entertainment, "ترفيه ومطاعم", CategoryEntertainmentColor, Icons.Rounded.Restaurant),
    OTHER(R.string.cat_other, "متطلبات أخرى", CategoryOtherColor, Icons.Rounded.Category);

    companion object {
        fun fromRaw(raw: String?): ExpenseCategory =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: OTHER
    }
}

enum class EntryType(val arabicLabel: String) {
    PURCHASE("شراء"),
    REQUIREMENT("متطلب");

    companion object {
        fun fromRaw(raw: String?): EntryType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PURCHASE
    }
}

@Keep
@IgnoreExtraProperties
data class UserPreferences(
    val userId: String = "",
    val monthlyBudget: Double = 5000.0,
    val currency: String = "د.م.",
    val voiceLocale: String = "ar-MA",
    val ttsEnabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class MonthlyBudget(
    @DocumentId val id: String = "",
    val userId: String = "",
    val monthKey: String = currentMonthKey(),
    val budgetLimit: Double = 5000.0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ExpenseEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val amount: Double = 0.0,
    val category: String = ExpenseCategory.OTHER.name,
    val entryType: String = EntryType.PURCHASE.name,
    val purchased: Boolean = true,
    val monthKey: String = currentMonthKey(),
    val transcript: String? = null,
    val storeName: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val categoryEnum: ExpenseCategory
        get() = ExpenseCategory.fromRaw(category)

    val entryTypeEnum: EntryType
        get() = EntryType.fromRaw(entryType)
}

data class CurrencyOption(
    val symbol: String,
    val arabicLabel: String,
)

val SupportedCurrencies = listOf(
    CurrencyOption("د.م.", "درهم مغربي"),
    CurrencyOption("ر.س.", "ريال سعودي"),
    CurrencyOption("ج.م.", "جنيه مصري"),
    CurrencyOption("د.إ.", "درهم إماراتي"),
    CurrencyOption("د.ك.", "دينار كويتي"),
    CurrencyOption("د.أ.", "دينار أردني"),
    CurrencyOption("د.ج.", "دينار جزائري"),
    CurrencyOption("$", "دولار"),
    CurrencyOption("€", "يورو"),
)

data class VoiceLocaleOption(
    val tag: String,
    val arabicLabel: String,
)

val SupportedVoiceLocales = listOf(
    VoiceLocaleOption("ar-MA", "المغرب"),
    VoiceLocaleOption("ar-SA", "السعودية"),
    VoiceLocaleOption("ar-EG", "مصر"),
    VoiceLocaleOption("ar-AE", "الإمارات"),
    VoiceLocaleOption("ar-JO", "الأردن"),
    VoiceLocaleOption("ar-DZ", "الجزائر"),
    VoiceLocaleOption("ar-TN", "تونس"),
)

data class CategoryBreakdown(
    val category: ExpenseCategory,
    val totalAmount: Double,
    val itemCount: Int,
    val percentage: Float,
)

sealed interface VoiceActionResult {
    data class AddedEntries(
        val items: List<ParsedVoiceItem>,
        val replyMessage: String,
    ) : VoiceActionResult

    data class UpdatedBudget(
        val newBudget: Double,
        val replyMessage: String,
    ) : VoiceActionResult

    data class StatusAnswer(
        val replyMessage: String,
    ) : VoiceActionResult
}

data class StoreBreakdown(
    val storeName: String,
    val totalAmount: Double,
    val itemCount: Int,
)

data class ParsedVoiceItem(
    val title: String,
    val amount: Double,
    val category: ExpenseCategory,
    val entryType: EntryType,
    val storeName: String? = null,
)

data class VoiceInsight(
    val summary: String,
    val tip: String,
    val topCategoryNote: String,
)

data class ReceiptItemDraft(
    val id: String,
    val title: String,
    val amount: Double,
    val category: ExpenseCategory,
    val quantity: Int = 1,
    val selected: Boolean = true,
)

data class ParsedReceiptResult(
    val merchantName: String?,
    val receiptDate: String?,
    val detectedCurrency: String?,
    val receiptTotal: Double?,
    val summaryMessage: String,
    val items: List<ReceiptItemDraft>,
)

fun currentMonthKey(): String {
    val cal = Calendar.getInstance()
    val year = cal.get(Calendar.YEAR)
    val month = cal.get(Calendar.MONTH) + 1
    return String.format(Locale.US, "%04d-%02d", year, month)
}

fun shiftMonthKey(monthKey: String, deltaMonths: Int): String {
    val parts = monthKey.split("-")
    val year = parts.getOrNull(0)?.toIntOrNull() ?: Calendar.getInstance().get(Calendar.YEAR)
    val month = (parts.getOrNull(1)?.toIntOrNull() ?: (Calendar.getInstance().get(Calendar.MONTH) + 1)) - 1
    val cal = Calendar.getInstance().apply {
        set(Calendar.YEAR, year)
        set(Calendar.MONTH, month)
        set(Calendar.DAY_OF_MONTH, 1)
        add(Calendar.MONTH, deltaMonths)
    }
    return String.format(Locale.US, "%04d-%02d", cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1)
}

private val ARABIC_MONTH_NAMES = listOf(
    "يناير", "فبراير", "مارس", "أبريل", "ماي", "يونيو",
    "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"
)

fun formatMonthKeyArabic(monthKey: String): String {
    val parts = monthKey.split("-")
    val year = parts.getOrNull(0)?.toIntOrNull() ?: return monthKey
    val monthIdx = (parts.getOrNull(1)?.toIntOrNull() ?: 1) - 1
    val name = ARABIC_MONTH_NAMES.getOrElse(monthIdx.coerceIn(0, 11)) { "" }
    return "$name $year"
}

fun formatMoney(amount: Double, currency: String): String {
    val nf = NumberFormat.getNumberInstance(Locale.US).apply {
        maximumFractionDigits = if (amount % 1.0 == 0.0) 0 else 2
        minimumFractionDigits = 0
    }
    return "${nf.format(amount)} $currency"
}

fun formatDayHeaderArabic(timestamp: Timestamp?): String {
    val ts = timestamp ?: return "اليوم"
    val entryCal = Calendar.getInstance().apply { time = ts.toDate() }
    val today = Calendar.getInstance()
    val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }

    return when {
        entryCal.get(Calendar.YEAR) == today.get(Calendar.YEAR) &&
            entryCal.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR) -> "اليوم"
        entryCal.get(Calendar.YEAR) == yesterday.get(Calendar.YEAR) &&
            entryCal.get(Calendar.DAY_OF_YEAR) == yesterday.get(Calendar.DAY_OF_YEAR) -> "أمس"
        entryCal.get(Calendar.YEAR) == today.get(Calendar.YEAR) -> {
            val day = entryCal.get(Calendar.DAY_OF_MONTH)
            val monthName = ARABIC_MONTH_NAMES.getOrElse(entryCal.get(Calendar.MONTH)) { "" }
            "$day $monthName"
        }
        else -> {
            val day = entryCal.get(Calendar.DAY_OF_MONTH)
            val monthName = ARABIC_MONTH_NAMES.getOrElse(entryCal.get(Calendar.MONTH)) { "" }
            val year = entryCal.get(Calendar.YEAR)
            "$day $monthName $year"
        }
    }
}

fun formatTimeArabic(timestamp: Timestamp?): String {
    val ts = timestamp ?: return ""
    val cal = Calendar.getInstance().apply { time = ts.toDate() }
    val hour = cal.get(Calendar.HOUR_OF_DAY)
    val minute = cal.get(Calendar.MINUTE)
    return String.format(Locale.US, "%02d:%02d", hour, minute)
}

fun formatDateTimeArabic(timestamp: Timestamp?): String {
    val ts = timestamp ?: return ""
    val dayLabel = formatDayHeaderArabic(ts)
    val timeLabel = formatTimeArabic(ts)
    return if (timeLabel.isNotBlank()) "$dayLabel • $timeLabel" else dayLabel
}

fun ExpenseEntry.displayTimestamp(): Timestamp? =
    if (purchased) (updatedAt ?: createdAt) else (createdAt ?: updatedAt)
