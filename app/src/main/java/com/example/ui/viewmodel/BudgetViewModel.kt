package com.example.ui.viewmodel

import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.VoiceBudgetAiService
import com.example.data.firebase.BudgetRepository
import com.example.data.model.CategoryBreakdown
import com.example.data.model.EntryType
import com.example.data.model.ExpenseCategory
import com.example.data.model.ExpenseEntry
import com.example.data.model.ParsedReceiptResult
import com.example.data.model.ReceiptItemDraft
import com.example.data.model.StoreBreakdown
import com.example.data.model.UserPreferences
import com.example.data.model.VoiceActionResult
import com.example.data.model.VoiceInsight
import com.example.data.model.currentMonthKey
import com.example.data.model.formatMonthKeyArabic
import com.example.data.model.formatMoney
import com.example.data.model.shiftMonthKey
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "BudgetVM"
private const val STOP_TIMEOUT_MS = 5_000L

sealed interface VoiceProcessingState {
    data object Idle : VoiceProcessingState
    data object Analyzing : VoiceProcessingState
    data class Feedback(
        val message: String,
        val isError: Boolean = false,
        val savedCount: Int = 0,
        val heardTranscript: String? = null,
    ) : VoiceProcessingState
}

sealed interface InsightUiState {
    data object Idle : InsightUiState
    data object Loading : InsightUiState
    data class Ready(val insight: VoiceInsight) : InsightUiState
    data class Error(val message: String) : InsightUiState
}

sealed interface ReceiptScanUiState {
    data object Idle : ReceiptScanUiState
    data class Scanning(val previewThumbnail: ImageBitmap?) : ReceiptScanUiState
    data class Review(
        val result: ParsedReceiptResult,
        val previewThumbnail: ImageBitmap?,
    ) : ReceiptScanUiState
    data class Saving(
        val result: ParsedReceiptResult,
        val previewThumbnail: ImageBitmap?,
    ) : ReceiptScanUiState
    data class Error(
        val message: String,
        val previewThumbnail: ImageBitmap?,
    ) : ReceiptScanUiState
}

data class BudgetDashboardState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val selectedMonthKey: String = currentMonthKey(),
    val monthLabel: String = formatMonthKeyArabic(currentMonthKey()),
    val monthlyBudget: Double = 5000.0,
    val currency: String = "د.م.",
    val voiceLocale: String = "ar-MA",
    val ttsEnabled: Boolean = true,
    val expenses: List<ExpenseEntry> = emptyList(),
    val purchases: List<ExpenseEntry> = emptyList(),
    val pendingRequirements: List<ExpenseEntry> = emptyList(),
    val totalSpent: Double = 0.0,
    val remainingBudget: Double = 5000.0,
    val spentRatio: Float = 0f,
    val isOverBudget: Boolean = false,
    val pendingRequirementsTotal: Double = 0.0,
    val categoryBreakdown: List<CategoryBreakdown> = emptyList(),
    val storeBreakdown: List<StoreBreakdown> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class BudgetViewModel(
    private val repository: BudgetRepository,
    private val aiService: VoiceBudgetAiService,
    val currentUserId: String,
) : ViewModel() {

    private val _selectedMonthKey = MutableStateFlow(currentMonthKey())
    val selectedMonthKey: StateFlow<String> = _selectedMonthKey.asStateFlow()

    private val _voiceProcessing = MutableStateFlow<VoiceProcessingState>(VoiceProcessingState.Idle)
    val voiceProcessing: StateFlow<VoiceProcessingState> = _voiceProcessing.asStateFlow()

    private val _insightState = MutableStateFlow<InsightUiState>(InsightUiState.Idle)
    val insightState: StateFlow<InsightUiState> = _insightState.asStateFlow()

    private val _receiptScanState = MutableStateFlow<ReceiptScanUiState>(ReceiptScanUiState.Idle)
    val receiptScanState: StateFlow<ReceiptScanUiState> = _receiptScanState.asStateFlow()

    private val _lastDeletedEntry = MutableStateFlow<ExpenseEntry?>(null)
    val lastDeletedEntry: StateFlow<ExpenseEntry?> = _lastDeletedEntry.asStateFlow()

    private val _uiNotice = MutableStateFlow<String?>(null)
    val uiNotice: StateFlow<String?> = _uiNotice.asStateFlow()

    private val preferencesFlow = repository.observePreferences(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Preferences observation error", firestoreError ?: error)
            emit(null)
        }

    private val expensesFlow = _selectedMonthKey.flatMapLatest { monthKey ->
        repository.observeExpenses(currentUserId, monthKey)
            .map<List<ExpenseEntry>, Result<List<ExpenseEntry>>> { Result.success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(TAG, "Expenses observation error", root)
                emit(Result.failure(root))
            }
    }

    private val monthBudgetFlow = _selectedMonthKey.flatMapLatest { monthKey ->
        repository.observeMonthlyBudget(currentUserId, monthKey)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                Log.w(TAG, "Monthly budget observation error", firestoreError ?: error)
                emit(null)
            }
    }

    val dashboardState: StateFlow<BudgetDashboardState> = combine(
        _selectedMonthKey,
        preferencesFlow,
        monthBudgetFlow,
        expensesFlow,
    ) { monthKey, prefs, monthBudget, expensesResult ->
        val resolvedPrefs = prefs ?: UserPreferences(userId = currentUserId)
        val effectiveBudget = monthBudget?.budgetLimit ?: resolvedPrefs.monthlyBudget

        val expenses = expensesResult.getOrNull().orEmpty()
        val errorMessage = expensesResult.exceptionOrNull()?.message

        val purchases = expenses.filter { it.purchased }
        val pendingRequirements = expenses.filter { !it.purchased }

        val totalSpent = purchases.sumOf { it.amount }
        val pendingTotal = pendingRequirements.sumOf { it.amount }
        val remaining = effectiveBudget - totalSpent
        val ratio = if (effectiveBudget > 0.0) (totalSpent / effectiveBudget).toFloat() else 0f

        val breakdown = ExpenseCategory.entries
            .mapNotNull { category ->
                val items = purchases.filter { it.categoryEnum == category }
                if (items.isEmpty()) return@mapNotNull null
                val sum = items.sumOf { it.amount }
                CategoryBreakdown(
                    category = category,
                    totalAmount = sum,
                    itemCount = items.size,
                    percentage = if (totalSpent > 0.0) (sum / totalSpent).toFloat() else 0f,
                )
            }
            .sortedByDescending { it.totalAmount }

        val storeBreakdown = purchases
            .mapNotNull { entry ->
                val name = entry.storeName?.trim()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                name to entry
            }
            .groupBy { it.first }
            .map { (name, list) ->
                StoreBreakdown(
                    storeName = name,
                    totalAmount = list.sumOf { it.second.amount },
                    itemCount = list.size,
                )
            }
            .sortedByDescending { it.totalAmount }

        BudgetDashboardState(
            isLoading = false,
            errorMessage = errorMessage,
            selectedMonthKey = monthKey,
            monthLabel = formatMonthKeyArabic(monthKey),
            monthlyBudget = effectiveBudget,
            currency = resolvedPrefs.currency,
            voiceLocale = resolvedPrefs.voiceLocale,
            ttsEnabled = resolvedPrefs.ttsEnabled,
            expenses = expenses,
            purchases = purchases,
            pendingRequirements = pendingRequirements,
            totalSpent = totalSpent,
            remainingBudget = remaining,
            spentRatio = ratio,
            isOverBudget = remaining < 0.0,
            pendingRequirementsTotal = pendingTotal,
            categoryBreakdown = breakdown,
            storeBreakdown = storeBreakdown,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = BudgetDashboardState(isLoading = true),
    )

    fun shiftMonth(deltaMonths: Int) {
        _selectedMonthKey.value = shiftMonthKey(_selectedMonthKey.value, deltaMonths)
        _insightState.value = InsightUiState.Idle
    }

    fun handleVoiceHypotheses(
        hypotheses: List<String>,
        onSpeakReply: (String) -> Unit,
        onSavedSuccess: () -> Unit = {},
    ) {
        val cleaned = hypotheses.map { it.trim() }.filter { it.isNotBlank() }
        if (cleaned.isEmpty()) return

        val snapshot = dashboardState.value
        _voiceProcessing.value = VoiceProcessingState.Analyzing

        viewModelScope.launch {
            val aiResult = aiService.parseVoiceHypotheses(
                hypotheses = cleaned,
                currency = snapshot.currency,
                monthLabel = snapshot.monthLabel,
                monthlyBudget = snapshot.monthlyBudget,
                totalSpent = snapshot.totalSpent,
                remaining = snapshot.remainingBudget,
                breakdown = snapshot.categoryBreakdown,
            )
            aiResult.onSuccess { envelope ->
                applyParsedEnvelope(
                    action = envelope.action,
                    transcript = envelope.heardTranscript.ifBlank { cleaned.first() },
                    snapshot = snapshot,
                    onSpeakReply = onSpeakReply,
                    onSavedSuccess = onSavedSuccess,
                )
            }.onFailure { error ->
                _voiceProcessing.value = VoiceProcessingState.Feedback(
                    message = error.localizedMessage ?: "تعذر تحليل الأمر الصوتي، حاول مجدداً.",
                    isError = true,
                )
            }
        }
    }

    fun handleLocalVoiceHypotheses(
        hypotheses: List<String>,
        onSpeakReply: (String) -> Unit,
        onSavedSuccess: () -> Unit = {},
    ) {
        val cleaned = hypotheses.map { it.trim() }.filter { it.isNotBlank() }
        if (cleaned.isEmpty()) return

        val snapshot = dashboardState.value
        _voiceProcessing.value = VoiceProcessingState.Analyzing

        viewModelScope.launch {
            val envelope = com.example.voice.LocalArabicBudgetParser.parse(
                hypotheses = cleaned,
                currency = snapshot.currency,
                monthLabel = snapshot.monthLabel,
                monthlyBudget = snapshot.monthlyBudget,
                totalSpent = snapshot.totalSpent,
                remaining = snapshot.remainingBudget,
                breakdown = snapshot.categoryBreakdown,
            )
            applyParsedEnvelope(
                action = envelope.action,
                transcript = envelope.heardTranscript.ifBlank { cleaned.first() },
                snapshot = snapshot,
                onSpeakReply = onSpeakReply,
                onSavedSuccess = onSavedSuccess,
            )
        }
    }

    fun handleVoiceAudio(
        audioBytes: ByteArray,
        onSpeakReply: (String) -> Unit,
        onSavedSuccess: () -> Unit = {},
    ) {
        if (audioBytes.isEmpty()) return
        val snapshot = dashboardState.value
        _voiceProcessing.value = VoiceProcessingState.Analyzing

        viewModelScope.launch {
            val aiResult = aiService.parseVoiceAudio(
                audioBytes = audioBytes,
                voiceLocale = snapshot.voiceLocale,
                currency = snapshot.currency,
                monthLabel = snapshot.monthLabel,
                monthlyBudget = snapshot.monthlyBudget,
                totalSpent = snapshot.totalSpent,
                remaining = snapshot.remainingBudget,
                breakdown = snapshot.categoryBreakdown,
            )
            aiResult.onSuccess { envelope ->
                applyParsedEnvelope(
                    action = envelope.action,
                    transcript = envelope.heardTranscript,
                    snapshot = snapshot,
                    onSpeakReply = onSpeakReply,
                    onSavedSuccess = onSavedSuccess,
                )
            }.onFailure { error ->
                _voiceProcessing.value = VoiceProcessingState.Feedback(
                    message = error.localizedMessage ?: "تعذر تحليل التسجيل الصوتي، حاول مجدداً.",
                    isError = true,
                )
            }
        }
    }

    private suspend fun applyParsedEnvelope(
        action: VoiceActionResult,
        transcript: String,
        snapshot: BudgetDashboardState,
        onSpeakReply: (String) -> Unit,
        onSavedSuccess: () -> Unit,
    ) {
        when (action) {
            is VoiceActionResult.AddedEntries -> {
                var savedCount = 0
                var lastFailure: Throwable? = null
                for (item in action.items) {
                    val saveRes = repository.addExpense(
                        userId = currentUserId,
                        title = item.title,
                        amount = item.amount,
                        category = item.category,
                        entryType = item.entryType,
                        monthKey = snapshot.selectedMonthKey,
                        transcript = transcript.takeIf { it.isNotBlank() },
                        storeName = item.storeName,
                    )
                    if (saveRes.isSuccess) {
                        savedCount++
                    } else {
                        lastFailure = saveRes.exceptionOrNull()
                    }
                }
                if (savedCount > 0) {
                    onSavedSuccess()
                    _voiceProcessing.value = VoiceProcessingState.Feedback(
                        message = action.replyMessage,
                        isError = false,
                        savedCount = savedCount,
                        heardTranscript = transcript.takeIf { it.isNotBlank() },
                    )
                    if (snapshot.ttsEnabled) {
                        onSpeakReply(action.replyMessage)
                    }
                } else {
                    val msg = lastFailure?.localizedMessage ?: "تعذر حفظ المشتريات في قاعدة البيانات."
                    _voiceProcessing.value = VoiceProcessingState.Feedback(msg, isError = true)
                }
            }

            is VoiceActionResult.UpdatedBudget -> {
                val saveRes = repository.saveMonthlyBudget(
                    userId = currentUserId,
                    monthKey = snapshot.selectedMonthKey,
                    budgetLimit = action.newBudget,
                )
                if (saveRes.isSuccess) {
                    onSavedSuccess()
                    _voiceProcessing.value = VoiceProcessingState.Feedback(
                        message = action.replyMessage,
                        isError = false,
                        heardTranscript = transcript.takeIf { it.isNotBlank() },
                    )
                    if (snapshot.ttsEnabled) {
                        onSpeakReply(action.replyMessage)
                    }
                } else {
                    val msg = saveRes.exceptionOrNull()?.localizedMessage ?: "تعذر تحديث الميزانية الشهرية."
                    _voiceProcessing.value = VoiceProcessingState.Feedback(msg, isError = true)
                }
            }

            is VoiceActionResult.StatusAnswer -> {
                _voiceProcessing.value = VoiceProcessingState.Feedback(
                    message = action.replyMessage,
                    isError = false,
                    heardTranscript = transcript.takeIf { it.isNotBlank() },
                )
                if (snapshot.ttsEnabled) {
                    onSpeakReply(action.replyMessage)
                }
            }
        }
    }

    fun buildSpokenSummaryMessage(): String {
        val state = dashboardState.value
        val spent = formatMoney(state.totalSpent, state.currency)
        val budget = formatMoney(state.monthlyBudget, state.currency)
        val status = if (state.isOverBudget) {
            "وقد تجاوزت الميزانية بمقدار ${formatMoney(-state.remainingBudget, state.currency)}."
        } else {
            "ويتبقى لديك ${formatMoney(state.remainingBudget, state.currency)}."
        }
        val topCat = state.categoryBreakdown.firstOrNull()?.let {
            " وأعلى صنف صرفاً هو ${it.category.arabicName} بمبلغ ${formatMoney(it.totalAmount, state.currency)}."
        }.orEmpty()
        return "في شهر ${state.monthLabel}، صرفت $spent من أصل $budget، $status$topCat"
    }

    fun requestMonthlyInsight(onSpeakReply: ((String) -> Unit)? = null) {
        val state = dashboardState.value
        _insightState.value = InsightUiState.Loading
        viewModelScope.launch {
            val result = aiService.generateMonthlyInsight(
                monthLabel = state.monthLabel,
                currency = state.currency,
                monthlyBudget = state.monthlyBudget,
                totalSpent = state.totalSpent,
                pendingRequirementsTotal = state.pendingRequirementsTotal,
                breakdown = state.categoryBreakdown,
            )
            result.onSuccess { insight ->
                _insightState.value = InsightUiState.Ready(insight)
                if (state.ttsEnabled) {
                    onSpeakReply?.invoke("${insight.summary} ${insight.tip}")
                }
            }.onFailure { error ->
                _insightState.value = InsightUiState.Error(
                    error.localizedMessage ?: "تعذر إعداد ملخص الشهر الآن."
                )
            }
        }
    }

    fun toggleRequirementPurchased(entry: ExpenseEntry) {
        viewModelScope.launch {
            val newPurchased = !entry.purchased
            val res = repository.markRequirementPurchased(currentUserId, entry.id, newPurchased)
            if (res.isFailure) {
                _uiNotice.value = res.exceptionOrNull()?.localizedMessage ?: "تعذر تحديث حالة المتطلب."
            }
        }
    }

    fun updateEntryStoreName(entry: ExpenseEntry, storeName: String?) {
        viewModelScope.launch {
            val res = repository.updateStoreName(currentUserId, entry.id, storeName)
            if (res.isFailure) {
                _uiNotice.value = res.exceptionOrNull()?.localizedMessage ?: "تعذر حفظ مكان الشراء."
            }
        }
    }

    fun deleteEntry(entry: ExpenseEntry) {
        viewModelScope.launch {
            val res = repository.deleteExpense(currentUserId, entry.id)
            if (res.isSuccess) {
                _lastDeletedEntry.value = entry
            } else {
                _uiNotice.value = res.exceptionOrNull()?.localizedMessage ?: "تعذر حذف العملية."
            }
        }
    }

    fun undoDelete() {
        val entry = _lastDeletedEntry.value ?: return
        _lastDeletedEntry.value = null
        viewModelScope.launch {
            val res = repository.restoreExpense(currentUserId, entry)
            if (res.isFailure) {
                _uiNotice.value = res.exceptionOrNull()?.localizedMessage ?: "تعذر استعادة العملية."
            }
        }
    }

    fun clearLastDeleted() {
        _lastDeletedEntry.value = null
    }

    fun clearVoiceFeedback() {
        _voiceProcessing.value = VoiceProcessingState.Idle
    }

    fun clearNotice() {
        _uiNotice.value = null
    }

    fun updateCurrency(currency: String) {
        val state = dashboardState.value
        viewModelScope.launch {
            val res = repository.savePreferences(
                userId = currentUserId,
                monthlyBudget = state.monthlyBudget,
                currency = currency,
                voiceLocale = state.voiceLocale,
                ttsEnabled = state.ttsEnabled,
            )
            if (res.isFailure) {
                _uiNotice.value = res.exceptionOrNull()?.localizedMessage ?: "تعذر حفظ العملة."
            }
        }
    }

    fun updateVoiceLocale(localeTag: String) {
        val state = dashboardState.value
        viewModelScope.launch {
            val res = repository.savePreferences(
                userId = currentUserId,
                monthlyBudget = state.monthlyBudget,
                currency = state.currency,
                voiceLocale = localeTag,
                ttsEnabled = state.ttsEnabled,
            )
            if (res.isFailure) {
                _uiNotice.value = res.exceptionOrNull()?.localizedMessage ?: "تعذر حفظ اللهجة."
            }
        }
    }

    fun updateTtsEnabled(enabled: Boolean) {
        val state = dashboardState.value
        viewModelScope.launch {
            val res = repository.savePreferences(
                userId = currentUserId,
                monthlyBudget = state.monthlyBudget,
                currency = state.currency,
                voiceLocale = state.voiceLocale,
                ttsEnabled = enabled,
            )
            if (res.isFailure) {
                _uiNotice.value = res.exceptionOrNull()?.localizedMessage ?: "تعذر حفظ إعداد النطق."
            }
        }
    }

    fun scanReceiptImage(
        jpegBytes: ByteArray,
        previewThumbnail: ImageBitmap?,
    ) {
        val snapshot = dashboardState.value
        _receiptScanState.value = ReceiptScanUiState.Scanning(previewThumbnail)
        viewModelScope.launch {
            val res = aiService.parseReceiptImage(
                jpegBytes = jpegBytes,
                currency = snapshot.currency,
            )
            res.onSuccess { parsed ->
                _receiptScanState.value = ReceiptScanUiState.Review(
                    result = parsed,
                    previewThumbnail = previewThumbnail,
                )
            }.onFailure { error ->
                _receiptScanState.value = ReceiptScanUiState.Error(
                    message = error.localizedMessage ?: "تعذر قراءة الفاتورة، حاول تصويرها بشكل أوضح.",
                    previewThumbnail = previewThumbnail,
                )
            }
        }
    }

    fun reportReceiptError(message: String) {
        _receiptScanState.value = ReceiptScanUiState.Error(
            message = message,
            previewThumbnail = null,
        )
    }

    fun toggleReceiptItem(itemId: String) {
        val current = _receiptScanState.value as? ReceiptScanUiState.Review ?: return
        val updated = current.result.items.map { item ->
            if (item.id == itemId) item.copy(selected = !item.selected) else item
        }
        _receiptScanState.value = current.copy(result = current.result.copy(items = updated))
    }

    fun updateReceiptItem(
        itemId: String,
        title: String,
        amount: Double,
        category: ExpenseCategory,
    ) {
        val current = _receiptScanState.value as? ReceiptScanUiState.Review ?: return
        val safeTitle = title.trim().ifBlank { return }
        val safeAmount = amount.coerceAtLeast(0.0)
        val updated = current.result.items.map { item ->
            if (item.id == itemId) {
                item.copy(title = safeTitle, amount = safeAmount, category = category)
            } else {
                item
            }
        }
        _receiptScanState.value = current.copy(result = current.result.copy(items = updated))
    }

    fun removeReceiptItem(itemId: String) {
        val current = _receiptScanState.value as? ReceiptScanUiState.Review ?: return
        val updated = current.result.items.filterNot { it.id == itemId }
        _receiptScanState.value = current.copy(result = current.result.copy(items = updated))
    }

    fun dismissReceiptScan() {
        _receiptScanState.value = ReceiptScanUiState.Idle
    }

    fun updateReceiptMerchantName(merchantName: String?) {
        val current = _receiptScanState.value as? ReceiptScanUiState.Review ?: return
        val cleaned = merchantName?.trim()?.take(80)?.takeIf { it.isNotBlank() }
        _receiptScanState.value = current.copy(result = current.result.copy(merchantName = cleaned))
    }

    fun saveSelectedReceiptItems(
        onSpeakReply: (String) -> Unit,
        onSavedSuccess: () -> Unit = {},
    ) {
        val current = _receiptScanState.value as? ReceiptScanUiState.Review ?: return
        val selectedItems = current.result.items.filter { it.selected }
        if (selectedItems.isEmpty()) {
            _uiNotice.value = "اختر عنصراً واحداً على الأقل للحفظ."
            return
        }

        val snapshot = dashboardState.value
        val storeName = current.result.merchantName?.trim()?.take(80)?.takeIf { it.isNotBlank() }
        val merchantLabel = storeName?.let { "فاتورة: $it" } ?: "فاتورة مصورة"
        _receiptScanState.value = ReceiptScanUiState.Saving(current.result, current.previewThumbnail)

        viewModelScope.launch {
            var savedCount = 0
            var savedTotal = 0.0
            var lastFailure: Throwable? = null
            for (item in selectedItems) {
                val res = repository.addExpense(
                    userId = currentUserId,
                    title = item.title,
                    amount = item.amount,
                    category = item.category,
                    entryType = EntryType.PURCHASE,
                    monthKey = snapshot.selectedMonthKey,
                    transcript = merchantLabel,
                    storeName = storeName,
                )
                if (res.isSuccess) {
                    savedCount++
                    savedTotal += item.amount
                } else {
                    lastFailure = res.exceptionOrNull()
                }
            }

            if (savedCount > 0) {
                _receiptScanState.value = ReceiptScanUiState.Idle
                onSavedSuccess()
                val msg = "تم حفظ $savedCount عنصر من الفاتورة بإجمالي ${formatMoney(savedTotal, snapshot.currency)}."
                _voiceProcessing.value = VoiceProcessingState.Feedback(
                    message = msg,
                    isError = false,
                    savedCount = savedCount,
                    heardTranscript = merchantLabel,
                )
                if (snapshot.ttsEnabled) {
                    onSpeakReply(msg)
                }
            } else {
                _receiptScanState.value = ReceiptScanUiState.Error(
                    message = lastFailure?.localizedMessage ?: "تعذر حفظ عناصر الفاتورة في قاعدة البيانات.",
                    previewThumbnail = current.previewThumbnail,
                )
            }
        }
    }
}
