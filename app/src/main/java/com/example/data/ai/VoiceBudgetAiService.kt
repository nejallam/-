package com.example.data.ai

import android.util.Log
import com.example.data.model.CategoryBreakdown
import com.example.data.model.EntryType
import com.example.data.model.ExpenseCategory
import com.example.data.model.ParsedReceiptResult
import com.example.data.model.ParsedVoiceItem
import com.example.data.model.ReceiptItemDraft
import com.example.data.model.VoiceActionResult
import com.example.data.model.VoiceInsight
import com.example.data.model.formatMoney
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.UUID

private const val TAG = "VoiceBudgetAi"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class ParsedVoiceEnvelope(
    val action: VoiceActionResult,
    val heardTranscript: String,
)

class VoiceBudgetAiService {

    private val voiceCommandSchema = Schema.obj(
        properties = mapOf(
            "heardTranscript" to Schema.string(
                description = "Exact clean Arabic transcription of what the user said."
            ),
            "action" to Schema.enumeration(
                values = listOf("ADD_ITEMS", "SET_BUDGET", "ANSWER_STATUS"),
                description = "The intent of the spoken Arabic budget command."
            ),
            "newBudget" to Schema.double(
                description = "New monthly budget amount when action is SET_BUDGET.",
                nullable = true
            ),
            "replyMessage" to Schema.string(
                description = "A concise, warm, natural Arabic spoken confirmation or answer (1-2 short sentences)."
            ),
            "items" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Clean short Arabic item name."),
                        "amount" to Schema.double(description = "Numeric amount paid or estimated (>= 0)."),
                        "category" to Schema.enumeration(
                            values = ExpenseCategory.entries.map { it.name },
                            description = "Best matching expense category."
                        ),
                        "entryType" to Schema.enumeration(
                            values = listOf("PURCHASE", "REQUIREMENT"),
                            description = "PURCHASE if already bought/paid; REQUIREMENT if needed/planned to buy later."
                        ),
                        "storeName" to Schema.string(
                            description = "Optional store, supermarket, pharmacy, or place name if mentioned by the user (e.g., مرجان، كارفور، السوق، صيدلية الشفاء).",
                            nullable = true
                        ),
                    ),
                    optionalProperties = listOf("storeName")
                ),
                description = "Parsed expense or requirement entries when action is ADD_ITEMS."
            ),
        ),
        optionalProperties = listOf("newBudget", "items")
    )

    private val insightSchema = Schema.obj(
        properties = mapOf(
            "summary" to Schema.string(description = "Brief 1-2 sentence Arabic overview of monthly spending."),
            "topCategoryNote" to Schema.string(description = "One short Arabic note on the highest spending category."),
            "tip" to Schema.string(description = "One practical actionable Arabic saving tip."),
        )
    )

    private fun voiceSystemPrompt() = content {
        text(
            """
            أنت مساعد ذكي لتدبير الميزانية الشهرية باللغة العربية فقط (تطبيق ميزانيتي).
            مهمتك الاستماع بدقة إلى الصوت أو قراءة احتمالات الكلام المنطوق بلهجات عربية متعددة (فصحى، مغربية، سعودية، مصرية، إماراتية، شامية، جزائرية، تونسية) حتى لو تخللتها كلمات فرنسية أو إنجليزية أو أرقام بالعامية (مثل: ميتين درهم، ألف وخمسمية، خمسين ونص، cent dirhams):
            1. اكتب أولاً في heardTranscript نص الكلام المفهوم بوضوح بالعربية.
            2. إذا ذكر المستخدم مشتريات أو مصاريف تم دفعها (مثل: اشتريت خضار بـ 80، خلصت فاتورة الكهرباء 240، بنزين 100)، فاختر action = ADD_ITEMS واجعل entryType = PURCHASE لكل عنصر.
            3. إذا ذكر المستخدم احتياجات أو متطلبات لم يشترها بعد (مثل: أحتاج شراء زيت بـ 50، خاصني الحليب والخبز)، فاختر action = ADD_ITEMS واجعل entryType = REQUIREMENT.
            4. إذا ذُكرت عدة عناصر في جملة واحدة، افصل كل عنصر في كائن مستقل داخل items. إذا ذكر مبلغاً إجمالياً لعدة عناصر ولم يفصلها، اجمعها في عنصر واحد واضح.
            5. إذا طلب المستخدم تحديد أو تغيير ميزانية الشهر (مثل: اجعل ميزانية الشهر 5000، الميزانية 4500 درهم)، فاختر action = SET_BUDGET وضع الرقم في newBudget.
            6. إذا سأل المستخدم عن حالة الميزانية (مثل: كم صرفت؟، كم بقي من الميزانية؟، ما هو أعلى صنف؟)، فاختر action = ANSWER_STATUS وأجب بالاعتماد على الأرقام المرسلة في السياق.
            7. الأصناف المتاحة حصرياً: FOOD (طعام وبقالة), BILLS (فواتير وخدمات), TRANSPORT (مواصلات ووقود), HOME (سكن ومنزل), HEALTH (صحة وصيدلية), SHOPPING (ملابس وتسوّق), ENTERTAINMENT (ترفيه ومطاعم), OTHER (متطلبات أخرى).
            8. إذا ذكر المستخدم مكان الشراء (مثل: من مرجان، من عند الحانوت، من السوق، في صيدلية الأمل، من كارفور)، فاكتب اسم المكان مختصراً في storeName واحذفه من title؛ وإلا اترك storeName فارغاً (null).
            9. اجعل replyMessage مختصراً وودوداً ومناسباً للنطق الصوتي بالعربية الفصحى السلسة، واكتب اسم العملة كاملاً بدون نقاط (مثل: درهم مغربي أو ريال سعودي) ليُنطق بوضوح تام.
            """.trimIndent()
        )
    }

    private fun createVoiceModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = voiceSystemPrompt(),
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = voiceCommandSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private fun createInsightModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = insightSchema
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val receiptSchema = Schema.obj(
        properties = mapOf(
            "merchantName" to Schema.string(
                description = "Store, supermarket, or pharmacy name shown on the receipt, if readable.",
                nullable = true
            ),
            "receiptDate" to Schema.string(
                description = "Date shown on the receipt as short readable text, if visible.",
                nullable = true
            ),
            "detectedCurrency" to Schema.string(
                description = "Currency symbol or label printed on the receipt, if visible.",
                nullable = true
            ),
            "receiptTotal" to Schema.double(
                description = "Final grand total printed at the bottom of the receipt, if readable.",
                nullable = true
            ),
            "summaryMessage" to Schema.string(
                description = "Short natural Arabic summary describing what was extracted from the receipt."
            ),
            "items" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(
                            description = "Clean short Arabic item name (translate French/English receipt abbreviations into clear Arabic)."
                        ),
                        "amount" to Schema.double(
                            description = "Line total price for this item (>= 0), not unit price if quantity > 1."
                        ),
                        "quantity" to Schema.integer(
                            description = "Item quantity if explicitly listed on the receipt.",
                            nullable = true
                        ),
                        "category" to Schema.enumeration(
                            values = ExpenseCategory.entries.map { it.name },
                            description = "Best matching expense category for this item."
                        ),
                    ),
                    optionalProperties = listOf("quantity")
                ),
                description = "All purchased items extracted from the receipt."
            ),
        ),
        optionalProperties = listOf("merchantName", "receiptDate", "detectedCurrency", "receiptTotal")
    )

    private fun receiptSystemPrompt() = content {
        text(
            """
            أنت خبير دقيق في قراءة الفواتير وإيصالات الشراء (بالعربية أو الفرنسية أو الإنجليزية أو مختلطة) لتطبيق ميزانيتي.
            استخرج جميع المشتريات وأثمنتها من صورة الفاتورة وفق القواعد التالية:
            1. اكتب اسم كل عنصر بالعربية الواضحة والمختصرة داخل title (ترجم الاختصارات مثل LAIT إلى حليب، PAIN إلى خبز، HUILE إلى زيت، EAU إلى ماء مع الاحتفاظ باسم العلامة عند الحاجة).
            2. ضع السعر الإجمالي للسطر داخل amount (إذا اشتُريت قطعتان بسعر 10 للواحدة، ضع amount = 20 و quantity = 2).
            3. تعامل مع الفاصلة العشرية الفرنسية مثل 14,50 والأرقام الهندية مثل ١٤٫٥٠ بشكل صحيح كأرقام عشرية (14.5).
            4. تجاهل سطور المجموع الفرعي، الضريبة المضمنة، المبلغ المدفوع نقداً (ESPECES/CASH)، والباقي المعاد للزبون (RENDU/CHANGE)، والخصومات المكتوبة فقط كمعلومة؛ أما إن كان هناك خصم على منتج فاستخرج السعر النهائي المدفوع أو أضف سطراً باسم «خصم» فقط إذا كان واضحاً ولا يؤثر على فهم المستخدم.
            5. ضع الإجمالي النهائي المطبوع في الفاتورة في receiptTotal إن كان مقروءاً، واسم المتجر في merchantName، والتاريخ في receiptDate.
            6. صنف كل منتج بدقة ضمن أحد الأصناف الحصرية: FOOD (طعام وبقالة), BILLS (فواتير وخدمات), TRANSPORT (مواصلات ووقود), HOME (سكن، منظفات، ومنزل), HEALTH (صحة وصيدلية), SHOPPING (ملابس وتسوّق), ENTERTAINMENT (ترفيه ومطاعم), OTHER (متطلبات أخرى).
            7. إذا كانت الصورة غير واضحة أو ليست فاتورة، أرجع items فارغاً مع رسالة مهذبة ومختصرة في summaryMessage بالعربية.
            """.trimIndent()
        )
    }

    private fun createReceiptModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = receiptSystemPrompt(),
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = receiptSchema
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryReceiptModel by lazy {
        createReceiptModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackReceiptModel by lazy {
        createReceiptModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private val primaryVoiceModel by lazy {
        createVoiceModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackVoiceModel by lazy {
        createVoiceModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private val primaryInsightModel by lazy {
        createInsightModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackInsightModel by lazy {
        createInsightModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T,
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private fun buildContextBlock(
        currency: String,
        monthLabel: String,
        monthlyBudget: Double,
        totalSpent: Double,
        remaining: Double,
        breakdown: List<CategoryBreakdown>,
    ): String {
        val breakdownText = if (breakdown.isEmpty()) {
            "لا توجد مصاريف مسجلة بعد في هذا الشهر."
        } else {
            breakdown.joinToString(" | ") {
                "${it.category.arabicName}: ${formatMoney(it.totalAmount, currency)} (${it.itemCount} عناصر)"
            }
        }
        return """
            الشهر الحالي: $monthLabel
            العملة: $currency
            ميزانية الشهر: ${formatMoney(monthlyBudget, currency)}
            إجمالي المصروف الفعلي: ${formatMoney(totalSpent, currency)}
            المتبقي: ${formatMoney(remaining, currency)}
            توزيع الأصناف: $breakdownText
        """.trimIndent()
    }

    suspend fun parseVoiceAudio(
        audioBytes: ByteArray,
        voiceLocale: String,
        currency: String,
        monthLabel: String,
        monthlyBudget: Double,
        totalSpent: Double,
        remaining: Double,
        breakdown: List<CategoryBreakdown>,
    ): Result<ParsedVoiceEnvelope> {
        val contextText = buildContextBlock(currency, monthLabel, monthlyBudget, totalSpent, remaining, breakdown)
        val requestContent = content {
            inlineData(audioBytes, "audio/mp4")
            text(
                """
                استمع بعناية إلى التسجيل الصوتي التالي (اللهجة المتوقعة: $voiceLocale) واستخرج المشتريات أو المتطلبات أو أمر الميزانية بدقة.
                إذا كان الصوت فارغاً أو غير مفهوم، ضع heardTranscript فارغاً واجعل action = ANSWER_STATUS مع رسالة لطيفة تطلب إعادة التحدث.
                $contextText
                """.trimIndent()
            )
        }
        return executeVoiceParse(requestContent, fallbackTranscript = "")
    }

    suspend fun parseVoiceHypotheses(
        hypotheses: List<String>,
        currency: String,
        monthLabel: String,
        monthlyBudget: Double,
        totalSpent: Double,
        remaining: Double,
        breakdown: List<CategoryBreakdown>,
    ): Result<ParsedVoiceEnvelope> {
        val cleanedList = hypotheses.map { it.trim() }.filter { it.isNotBlank() }
        val primaryText = cleanedList.firstOrNull().orEmpty()
        val hypothesesBlock = if (cleanedList.size > 1) {
            cleanedList.mapIndexed { idx, s -> "${idx + 1}. \"$s\"" }.joinToString("\n")
        } else {
            "\"$primaryText\""
        }
        val contextText = buildContextBlock(currency, monthLabel, monthlyBudget, totalSpent, remaining, breakdown)
        val requestContent = content {
            text(
                """
                احتمالات النص المنطوق من المستخدم (اختر الاحتمال الأصح لغوياً ومالياً):
                $hypothesesBlock
                $contextText
                """.trimIndent()
            )
        }
        return executeVoiceParse(requestContent, fallbackTranscript = primaryText)
    }

    private suspend fun executeVoiceParse(
        requestContent: Content,
        fallbackTranscript: String,
    ): Result<ParsedVoiceEnvelope> {
        return try {
            val jsonText = runWithFallback(primaryVoiceModel, fallbackVoiceModel) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(requestContent).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString()
            }

            if (jsonText.isBlank()) {
                return Result.failure(IllegalStateException("لم يتم استلام استجابة واضحة من خدمة التحليل."))
            }

            val json = JSONObject(jsonText)
            val heardTranscript = json.optString("heardTranscript").trim().ifBlank { fallbackTranscript }
            val action = json.optString("action", "ADD_ITEMS")
            val replyMessage = json.optString("replyMessage").ifBlank { "تم تنفيذ الأمر بنجاح." }

            val parsed = when (action) {
                "SET_BUDGET" -> {
                    val budgetValue = json.optDouble("newBudget", Double.NaN)
                    if (budgetValue.isNaN() || budgetValue <= 0.0) {
                        VoiceActionResult.StatusAnswer("لم ألتقط قيمة واضحة للميزانية. قل مثلاً: حدد ميزانية الشهر خمسة آلاف.")
                    } else {
                        VoiceActionResult.UpdatedBudget(
                            newBudget = budgetValue.coerceIn(0.0, 100_000_000.0),
                            replyMessage = replyMessage,
                        )
                    }
                }
                "ANSWER_STATUS" -> VoiceActionResult.StatusAnswer(replyMessage)
                else -> {
                    val itemsArray = json.optJSONArray("items")
                    val items = buildList {
                        if (itemsArray != null) {
                            for (i in 0 until itemsArray.length()) {
                                val obj = itemsArray.optJSONObject(i) ?: continue
                                val title = obj.optString("title").trim()
                                val amount = obj.optDouble("amount", 0.0).let {
                                    if (it.isNaN() || it < 0.0) 0.0 else it
                                }
                                if (title.isBlank()) continue
                                val category = ExpenseCategory.fromRaw(obj.optString("category"))
                                val entryType = EntryType.fromRaw(obj.optString("entryType"))
                                val storeName = obj.optString("storeName").trim()
                                    .takeIf { it.isNotBlank() && it != "null" }
                                add(ParsedVoiceItem(title, amount, category, entryType, storeName))
                            }
                        }
                    }
                    if (items.isEmpty()) {
                        VoiceActionResult.StatusAnswer(replyMessage)
                    } else {
                        VoiceActionResult.AddedEntries(items, replyMessage)
                    }
                }
            }

            Result.success(ParsedVoiceEnvelope(action = parsed, heardTranscript = heardTranscript))
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Voice parsing timed out", e)
            Result.failure(Exception("استغرق تحليل الصوت وقتاً طويلاً. يرجى المحاولة مرة أخرى.", e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Voice command parsing failed", e)
            Result.failure(e)
        }
    }

    suspend fun generateMonthlyInsight(
        monthLabel: String,
        currency: String,
        monthlyBudget: Double,
        totalSpent: Double,
        pendingRequirementsTotal: Double,
        breakdown: List<CategoryBreakdown>,
    ): Result<VoiceInsight> {
        return try {
            val details = breakdown.joinToString("\n") {
                "- ${it.category.arabicName}: ${formatMoney(it.totalAmount, currency)} (${(it.percentage * 100).toInt()}%)"
            }.ifBlank { "لا توجد مصاريف مسجلة بعد." }

            val prompt = """
                حلّل الميزانية الشهرية التالية وقدّم نصائح مالية مختصرة وعملية بالعربية:
                الشهر: $monthLabel
                الميزانية: ${formatMoney(monthlyBudget, currency)}
                المصروف الفعلي: ${formatMoney(totalSpent, currency)}
                المتبقي: ${formatMoney(monthlyBudget - totalSpent, currency)}
                إجمالي المتطلبات القادمة: ${formatMoney(pendingRequirementsTotal, currency)}
                التوزيع حسب الأصناف:
                $details
            """.trimIndent()

            val jsonText = runWithFallback(primaryInsightModel, fallbackInsightModel) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString()
            }

            if (jsonText.isBlank()) {
                return Result.failure(IllegalStateException("لم يتم استلام ملخص من خدمة الذكاء الاصطناعي."))
            }

            val json = JSONObject(jsonText)
            Result.success(
                VoiceInsight(
                    summary = json.optString("summary").ifBlank { "إليك نظرة سريعة على مصاريفك هذا الشهر." },
                    topCategoryNote = json.optString("topCategoryNote").ifBlank { "تابع توزيع مصاريفك بانتظام." },
                    tip = json.optString("tip").ifBlank { "حاول تخصيص نسبة ثابتة للادخار مع بداية كل شهر." },
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Monthly insight timed out", e)
            Result.failure(Exception("انتهت مهلة تحليل الشهر. حاول مرة أخرى.", e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Monthly insight generation failed", e)
            Result.failure(e)
        }
    }

    suspend fun parseReceiptImage(
        jpegBytes: ByteArray,
        currency: String,
    ): Result<ParsedReceiptResult> {
        return try {
            val requestContent = content {
                inlineData(jpegBytes, "image/jpeg")
                text(
                    """
                    اقرأ صورة الفاتورة هذه واستخرج جميع المشتريات وأثمنتها وتصنيفاتها بدقة.
                    العملة المعتمدة في التطبيق: $currency
                    """.trimIndent()
                )
            }

            val jsonText = runWithFallback(primaryReceiptModel, fallbackReceiptModel) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(requestContent).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString()
            }

            if (jsonText.isBlank()) {
                return Result.failure(IllegalStateException("لم يتم استلام نتيجة من خدمة قراءة الفواتير."))
            }

            val json = JSONObject(jsonText)
            val merchantName = json.optString("merchantName").trim().takeIf { it.isNotBlank() && it != "null" }
            val receiptDate = json.optString("receiptDate").trim().takeIf { it.isNotBlank() && it != "null" }
            val detectedCurrency = json.optString("detectedCurrency").trim().takeIf { it.isNotBlank() && it != "null" }
            val receiptTotalRaw = json.optDouble("receiptTotal", Double.NaN)
            val receiptTotal = receiptTotalRaw.takeIf { !it.isNaN() && it >= 0.0 }
            val summaryMessage = json.optString("summaryMessage").trim()
                .ifBlank { "تمت قراءة الفاتورة بنجاح." }

            val itemsArray = json.optJSONArray("items")
            val items = buildList {
                if (itemsArray != null) {
                    for (i in 0 until itemsArray.length()) {
                        val obj = itemsArray.optJSONObject(i) ?: continue
                        val title = obj.optString("title").trim()
                        val amount = obj.optDouble("amount", Double.NaN)
                        if (title.isBlank() || amount.isNaN() || amount < 0.0) continue
                        val qty = obj.optInt("quantity", 1).coerceAtLeast(1)
                        val category = ExpenseCategory.fromRaw(obj.optString("category"))
                        add(
                            ReceiptItemDraft(
                                id = UUID.randomUUID().toString(),
                                title = title,
                                amount = amount,
                                category = category,
                                quantity = qty,
                                selected = true,
                            )
                        )
                    }
                }
            }

            if (items.isEmpty()) {
                return Result.failure(
                    IllegalStateException(
                        summaryMessage.ifBlank { "لم يتم العثور على مشتريات واضحة في الصورة. حاول التقاط صورة أوضح للفاتورة." }
                    )
                )
            }

            Result.success(
                ParsedReceiptResult(
                    merchantName = merchantName,
                    receiptDate = receiptDate,
                    detectedCurrency = detectedCurrency,
                    receiptTotal = receiptTotal,
                    summaryMessage = summaryMessage,
                    items = items,
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Receipt parsing timed out", e)
            Result.failure(Exception("استغرقت قراءة الفاتورة وقتاً طويلاً. يرجى المحاولة مرة أخرى.", e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Receipt parsing failed", e)
            Result.failure(e)
        }
    }
}
