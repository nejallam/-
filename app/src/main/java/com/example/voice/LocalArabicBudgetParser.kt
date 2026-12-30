package com.example.voice

import com.example.data.ai.ParsedVoiceEnvelope
import com.example.data.model.CategoryBreakdown
import com.example.data.model.EntryType
import com.example.data.model.ExpenseCategory
import com.example.data.model.ParsedVoiceItem
import com.example.data.model.VoiceActionResult
import com.example.data.model.formatMoney

object LocalArabicBudgetParser {

    private val ARABIC_DIGITS = mapOf(
        '٠' to '0', '١' to '1', '٢' to '2', '٣' to '3', '٤' to '4',
        '٥' to '5', '٦' to '6', '٧' to '7', '٨' to '8', '٩' to '9',
        '٫' to '.', '٬' to ',',
    )

    private val UNITS = mapOf(
        "واحد" to 1.0, "واحدة" to 1.0, "وحدة" to 1.0,
        "اثنين" to 2.0, "اثنان" to 2.0, "اتنين" to 2.0, "جوج" to 2.0, "زوج" to 2.0,
        "ثلاثة" to 3.0, "ثلاث" to 3.0, "تلاتة" to 3.0, "تلات" to 3.0,
        "أربعة" to 4.0, "اربعة" to 4.0, "أربع" to 4.0, "اربع" to 4.0, "ربعا" to 4.0,
        "خمسة" to 5.0, "خمس" to 5.0,
        "ستة" to 6.0, "ست" to 6.0,
        "سبعة" to 7.0, "سبع" to 7.0,
        "ثمانية" to 8.0, "ثمان" to 8.0, "تمنية" to 8.0, "تمن" to 8.0,
        "تسعة" to 9.0, "تسع" to 9.0,
        "عشرة" to 10.0, "عشر" to 10.0,
        "احدعش" to 11.0, "حدعش" to 11.0, "حداش" to 11.0, "احداشر" to 11.0,
        "اثناعش" to 12.0, "طناش" to 12.0, "اتناشر" to 12.0,
        "تلطاش" to 13.0, "تلاتاشر" to 13.0,
        "ربعطاش" to 14.0, "اربعتاشر" to 14.0,
        "خمسطاش" to 15.0, "خمستاشر" to 15.0,
        "سطاش" to 16.0, "ستاشر" to 16.0,
        "سبعطاش" to 17.0, "سبعتاشر" to 17.0,
        "تمنطاش" to 18.0, "تمنتاشر" to 18.0,
        "تسعطاش" to 19.0, "تسعتاشر" to 19.0,
    )

    private val TENS = mapOf(
        "عشرين" to 20.0, "عشرون" to 20.0,
        "ثلاثين" to 30.0, "ثلاثون" to 30.0, "تلاتين" to 30.0,
        "أربعين" to 40.0, "اربعين" to 40.0, "أربعون" to 40.0, "اربعون" to 40.0,
        "خمسين" to 50.0, "خمسون" to 50.0,
        "ستين" to 60.0, "ستون" to 60.0,
        "سبعين" to 70.0, "سبعون" to 70.0,
        "ثمانين" to 80.0, "ثمانون" to 80.0, "تمانين" to 80.0,
        "تسعين" to 90.0, "تسعون" to 90.0,
    )

    private val HUNDREDS = mapOf(
        "مئة" to 100.0, "مائة" to 100.0, "ميه" to 100.0, "مية" to 100.0,
        "مئتين" to 200.0, "مائتين" to 200.0, "ميتين" to 200.0, "متين" to 200.0,
        "ثلاثمئة" to 300.0, "ثلاثمائة" to 300.0, "تلتمية" to 300.0,
        "أربعمئة" to 400.0, "اربعمائة" to 400.0, "اربعمية" to 400.0,
        "خمسمئة" to 500.0, "خمسمائة" to 500.0, "خمسمية" to 500.0,
        "ستمئة" to 600.0, "ستمائة" to 600.0, "ستمية" to 600.0,
        "سبعمئة" to 700.0, "سبعمائة" to 700.0, "سبعمية" to 700.0,
        "ثمانمئة" to 800.0, "ثمانمائة" to 800.0, "تمنمية" to 800.0,
        "تسعمئة" to 900.0, "تسعمائة" to 900.0, "تسعمية" to 900.0,
    )

    private val THOUSANDS = mapOf(
        "ألف" to 1000.0, "الف" to 1000.0,
        "ألفين" to 2000.0, "الفين" to 2000.0,
        "آلاف" to 1000.0, "الاف" to 1000.0, "تلاف" to 1000.0,
    )

    private val STATUS_KEYWORDS = listOf(
        "كم صرفت", "كم أنفقت", "كم انفقت", "كم بقي", "كم باقي", "كم تبقى",
        "شحال صرفت", "شحال بقى", "شحال بقي", "أد إيه صرفت", "كام صرفت",
        "المتبقي", "الباقي", "إجمالي المصروف", "اجمالي المصروف", "ملخص الشهر",
        "تقرير", "أعلى صنف", "اعلى صنف", "حالة الميزانية", "رصيد الميزانية",
    )

    private val BUDGET_SET_KEYWORDS = listOf(
        "حدد ميزانية", "حدد الميزانية", "اجعل الميزانية", "اجعل ميزانية",
        "غير الميزانية", "غيّر الميزانية", "عدل الميزانية", "عدّل الميزانية",
        "ميزانية الشهر", "ميزانيتي", "الميزانية الشهرية", "ضبط الميزانية",
        "دير الميزانية", "خلي الميزانية", "حط الميزانية",
    )

    private val REQUIREMENT_KEYWORDS = listOf(
        "أحتاج", "احتاج", "نحتاج", "خاصني", "خصني", "خاصنا", "خصنا",
        "باغي نشري", "ابغى اشتري", "أبغى أشتري", "عايز اشتري", "عايز أشتري",
        "أريد شراء", "اريد شراء", "لازم", "ناقص", "مطلوب", "متطلبات", "قائمة شراء",
    )

    private val CATEGORY_KEYWORDS: List<Pair<ExpenseCategory, List<String>>> = listOf(
        ExpenseCategory.BILLS to listOf(
            "فاتورة", "فواتير", "كهرباء", "كهربا", "الضو", "ضو", "انترنت", "أنترنت",
            "نت", "واي فاي", "ويفي", "هاتف", "تليفون", "تلفون", "جوال", "موبايل",
            "رصيد", "تعبئة", "شحن", "اشتراك", "غاز", "بوطة", "اتصالات", "تأمين",
            "ضريبة", "ضرائب", "نتفليكس", "رسوم",
        ),
        ExpenseCategory.TRANSPORT to listOf(
            "بنزين", "بترول", "ليسانس", "مازوط", "مازوت", "ديزل", "وقود", "محروقات",
            "طاكسي", "تاكسي", "أوبر", "اوبر", "كريم", "ان درايف", "مواصلات", "تنقل",
            "حافلة", "باص", "طوبيس", "قطار", "ترام", "مترو", "تذكرة", "سيارة",
            "غسيل السيارة", "موقف", "باركينغ", "طريق سيار", "إطارات", "بنشر", "ميكانيك",
        ),
        ExpenseCategory.HOME to listOf(
            "إيجار", "ايجار", "كراء", "سكن", "منزل", "بيت", "دار", "أثاث", "اثاث",
            "مفروشات", "منظف", "منظفات", "صابون", "جافيل", "مسحوق", "غسيل",
            "سباك", "صيانة", "إصلاح", "اصلاح", "طلاء", "صباغة", "مطبخ", "ثلاجة",
            "غسالة", "ستائر", "لمبة", "مصباح", "أدوات منزلية",
        ),
        ExpenseCategory.HEALTH to listOf(
            "دواء", "دوا", "أدوية", "ادوية", "صيدلية", "فارماسي", "طبيب", "دكتور",
            "عيادة", "مستشفى", "كلينيك", "تحليل", "تحاليل", "فحص", "أشعة", "اشعة",
            "أسنان", "اسنان", "نظارات", "فيتامين", "علاج", "كمامة", "مصل",
        ),
        ExpenseCategory.SHOPPING to listOf(
            "ملابس", "حوايج", "لباس", "قميص", "سروال", "بنطلون", "فستان", "جلابة",
            "معطف", "جاكيت", "حذاء", "احذية", "صباط", "سبرديلة", "شنطة", "حقيبة",
            "عطر", "برفان", "مكياج", "ماكياج", "هدية", "ساعة", "اكسسوار", "كتاب",
            "كتب", "قرطاسية", "إلكترونيات", "الكترونيات", "سماعات", "شاحن", "تسوق",
        ),
        ExpenseCategory.ENTERTAINMENT to listOf(
            "مطعم", "مقهى", "كافيه", "قهوة", "بيتزا", "برغر", "برجر", "شاورما",
            "ساندويتش", "تاكوس", "عشاء", "غداء", "فطور", "سينما", "فيلم", "لعب",
            "لعبة", "رحلة", "سفر", "فندق", "نزهة", "ترفيه", "حفلة", "حلوى", "كيك",
        ),
        ExpenseCategory.FOOD to listOf(
            "خضار", "خضر", "خضرة", "فواكه", "فواكيه", "ديسير", "خبز", "عيش",
            "حليب", "لبن", "رايب", "لحم", "لحمة", "دجاج", "فراخ", "سمك", "حوت",
            "بيض", "جبن", "فرماج", "زبدة", "زيت", "سكر", "شاي", "أتاي", "اتاي",
            "بن", "أرز", "ارز", "روز", "طحين", "دقيق", "معكرونة", "مكرونة", "عدس",
            "لوبيا", "حمص", "بقالة", "حانوت", "سوبر ماركت", "مرجان", "بيم",
            "كارفور", "مطيشة", "طماطم", "بطاطا", "بطاطس", "بصل", "ثوم", "تفاح",
            "موز", "برتقال", "ليمون", "ماء", "مياه", "عصير", "عسل", "تمر", "معلبات",
            "توابل", "بهارات", "مؤونة", "مقاضي", "مشتريات البيت", "طعام", "أكل", "اكل",
        ),
    )

    private val FILLER_PREFIXES = Regex(
        "^(?:لقد\\s+|و\\s+|ثم\\s+|كذلك\\s+|أيضاً\\s+|ايضا\\s+)?" +
            "(?:اشتريت|شريت|أضف|اضف|سجل|سجّل|دفعت|خلصت|أخذت|اخذت|جبت|أحتاج\\s+شراء|احتاج\\s+شراء|" +
            "أحتاج|احتاج|نحتاج|خاصني|خصني|باغي\\s+نشري|أريد\\s+شراء|اريد\\s+شراء|عايز\\s+اشتري|شراء|دفع|مبلغ)\\s+"
    )

    private val CURRENCY_WORDS_PATTERN =
        "(?:درهم(?:اً|ا|ين)?|دراهم|ريال(?:اً|ا|ين)?|ريالات|جنيه(?:اً|ا|ات)?|دينار(?:اً|ا)?|دنانير|دولار(?:اً|ا|ات)?|يورو|أورو|اورو|د\\.م\\.?|ر\\.س\\.?|ج\\.م\\.?|د\\.إ\\.?|د\\.ك\\.?|د\\.أ\\.?|د\\.ج\\.?|dh|mad|sar|egp|aed)"

    private val CURRENCY_WORDS_REGEX = Regex(
        "(?<=^|[\\s,;.!?()])$CURRENCY_WORDS_PATTERN(?=$|[\\s,;.!?()])",
        RegexOption.IGNORE_CASE,
    )

    private val STORE_PHRASE_REGEX = Regex(
        "(?<=^|\\s)(?:من\\s+عند|من\\s+متجر|من\\s+محل|من|في)\\s+([^,;\\d]{2,32}?)(?=\\s+(?:بـ|بمبلغ|بقيمة|بسعر|ثمن|مقابل|و\\s*(?:ب|\\d)|\\d)|[,;]|$)"
    )

    private fun extractStoreAndStrip(segment: String): Pair<String?, String> {
        val match = STORE_PHRASE_REGEX.find(segment) ?: return null to segment
        val rawStore = match.groupValues[1]
            .replace(CURRENCY_WORDS_REGEX, " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (rawStore.length < 2 || rawStore in listOf("الميزانية", "الشهر", "أصل", "اصل", "الباقي")) {
            return null to segment
        }
        val stripped = (segment.substring(0, match.range.first) + " " + segment.substring(match.range.last + 1))
            .replace(Regex("\\s+"), " ")
            .trim()
        return rawStore.take(80) to stripped
    }

    fun parse(
        hypotheses: List<String>,
        currency: String,
        monthLabel: String,
        monthlyBudget: Double,
        totalSpent: Double,
        remaining: Double,
        breakdown: List<CategoryBreakdown>,
    ): ParsedVoiceEnvelope {
        val primaryRaw = hypotheses.firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        if (primaryRaw.isBlank()) {
            return ParsedVoiceEnvelope(
                action = VoiceActionResult.StatusAnswer("لم أسمع نصاً واضحاً، حاول التحدث بصوت أوضح."),
                heardTranscript = "",
            )
        }

        val normalized = normalizeText(primaryRaw)

        // 1. Check status question
        if (STATUS_KEYWORDS.any { normalized.contains(it) }) {
            val statusText = if (remaining < 0.0) {
                "وقد تجاوزت الميزانية بمقدار ${formatMoney(-remaining, currency)}."
            } else {
                "ويتبقى لديك ${formatMoney(remaining, currency)}."
            }
            val topCat = breakdown.firstOrNull()?.let {
                " وأعلى صنف صرفاً هو ${it.category.arabicName} بمبلغ ${formatMoney(it.totalAmount, currency)}."
            }.orEmpty()
            return ParsedVoiceEnvelope(
                action = VoiceActionResult.StatusAnswer(
                    "في شهر $monthLabel صرفت ${formatMoney(totalSpent, currency)} من أصل ${formatMoney(monthlyBudget, currency)}، $statusText$topCat"
                ),
                heardTranscript = primaryRaw,
            )
        }

        // 2. Check monthly budget update
        if (BUDGET_SET_KEYWORDS.any { normalized.contains(it) }) {
            val newBudget = extractAmount(normalized)
            return if (newBudget != null && newBudget > 0.0) {
                ParsedVoiceEnvelope(
                    action = VoiceActionResult.UpdatedBudget(
                        newBudget = newBudget.coerceIn(0.0, 100_000_000.0),
                        replyMessage = "تم تحديث ميزانية شهر $monthLabel إلى ${formatMoney(newBudget, currency)}.",
                    ),
                    heardTranscript = primaryRaw,
                )
            } else {
                ParsedVoiceEnvelope(
                    action = VoiceActionResult.StatusAnswer("لم ألتقط مبلغ الميزانية، قل مثلاً: ميزانية الشهر 5000."),
                    heardTranscript = primaryRaw,
                )
            }
        }

        // 3. Parse one or more purchases / requirements
        val segments = splitIntoClauses(normalized)
        val defaultEntryType = if (REQUIREMENT_KEYWORDS.any { normalized.contains(it) }) {
            EntryType.REQUIREMENT
        } else {
            EntryType.PURCHASE
        }

        val items = buildList {
            for (seg in segments) {
                val amount = extractAmount(seg) ?: continue
                val entryType = if (REQUIREMENT_KEYWORDS.any { seg.contains(it) }) {
                    EntryType.REQUIREMENT
                } else {
                    defaultEntryType
                }
                val (storeName, segWithoutStore) = extractStoreAndStrip(seg)
                val title = cleanItemTitle(segWithoutStore)
                if (title.isBlank()) continue
                val category = classifyCategory(if (storeName != null) "$title $storeName" else title)
                add(ParsedVoiceItem(title = title, amount = amount, category = category, entryType = entryType, storeName = storeName))
            }
        }

        if (items.isEmpty()) {
            // Fallback: try whole text as one entry if an amount exists
            val wholeAmount = extractAmount(normalized)
            if (wholeAmount != null && wholeAmount >= 0.0) {
                val (storeName, stripped) = extractStoreAndStrip(normalized)
                val title = cleanItemTitle(stripped).ifBlank { "مصروف صوتي" }
                val category = classifyCategory(if (storeName != null) "$title $storeName" else title)
                val item = ParsedVoiceItem(title, wholeAmount, category, defaultEntryType, storeName)
                val verb = if (defaultEntryType == EntryType.REQUIREMENT) "إضافة متطلب" else "تسجيل"
                val storeSuffix = storeName?.let { " من $it" }.orEmpty()
                return ParsedVoiceEnvelope(
                    action = VoiceActionResult.AddedEntries(
                        items = listOf(item),
                        replyMessage = "تم $verb $title بمبلغ ${formatMoney(wholeAmount, currency)}$storeSuffix ضمن ${category.arabicName}.",
                    ),
                    heardTranscript = primaryRaw,
                )
            }

            // Last fallback: requirement without price
            if (defaultEntryType == EntryType.REQUIREMENT) {
                val (storeName, stripped) = extractStoreAndStrip(normalized)
                val title = cleanItemTitle(stripped).ifBlank { primaryRaw.take(60) }
                val category = classifyCategory(if (storeName != null) "$title $storeName" else title)
                val item = ParsedVoiceItem(title, 0.0, category, EntryType.REQUIREMENT, storeName)
                val storeSuffix = storeName?.let { " من $it" }.orEmpty()
                return ParsedVoiceEnvelope(
                    action = VoiceActionResult.AddedEntries(
                        items = listOf(item),
                        replyMessage = "تمت إضافة متطلب $title$storeSuffix ضمن ${category.arabicName}.",
                    ),
                    heardTranscript = primaryRaw,
                )
            }

            return ParsedVoiceEnvelope(
                action = VoiceActionResult.StatusAnswer(
                    "لم أجد مبلغاً واضحاً في كلامك. قل مثلاً: اشتريت خضار بـ 85."
                ),
                heardTranscript = primaryRaw,
            )
        }

        val totalAdded = items.sumOf { it.amount }
        val reply = if (items.size == 1) {
            val one = items.first()
            val verb = if (one.entryType == EntryType.REQUIREMENT) "إضافة متطلب" else "تسجيل"
            "تم $verb ${one.title} بمبلغ ${formatMoney(one.amount, currency)} ضمن ${one.category.arabicName}."
        } else {
            "تم تسجيل ${items.size} عناصر محلياً بإجمالي ${formatMoney(totalAdded, currency)}."
        }

        return ParsedVoiceEnvelope(
            action = VoiceActionResult.AddedEntries(items = items, replyMessage = reply),
            heardTranscript = primaryRaw,
        )
    }

    private fun normalizeText(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            sb.append(ARABIC_DIGITS[ch] ?: ch)
        }
        return sb.toString()
            .replace(Regex("[\\u064B-\\u0652]"), "") // strip Arabic diacritics
            .replace("،", ",")
            .replace("؛", ";")
            .replace("؟", "")
            .replace("?", "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun splitIntoClauses(text: String): List<String> {
        // Explicit punctuation / conjunction splits first
        val rough = text.split(Regex("[,;]|\\s+(?:ثم|كذلك|أيضاً|ايضا|وكمان|بعدها)\\s+"))
            .map { it.trim() }
            .filter { it.isNotBlank() }

        val result = mutableListOf<String>()
        val priceToken = Regex("\\d+(?:\\.\\d+)?")
        for (chunk in rough) {
            val digitsCount = priceToken.findAll(chunk).count()
            if (digitsCount >= 2) {
                // Split after each numeric/currency token when followed by Arabic conjunction "و"
                val sub = chunk.split(
                    Regex("(?<=\\d)\\s+(?:$CURRENCY_WORDS_PATTERN\\s+)?و\\s*(?=[\\u0600-\\u06FF])", RegexOption.IGNORE_CASE)
                ).map { it.trim() }.filter { it.isNotBlank() }
                result.addAll(sub)
            } else {
                result.add(chunk)
            }
        }
        return result
    }

    private fun extractAmount(segment: String): Double? {
        // 1. Prefer explicit numeric digits first
        val numMatch = Regex("(\\d+(?:[.,]\\d{1,2})?)").find(segment)
        if (numMatch != null) {
            val value = numMatch.groupValues[1].replace(",", ".").toDoubleOrNull()
            if (value != null) {
                val hasHalf = Regex("(?<=^|[\\s,;.!?()])(?:ونصف|ونص)(?=$|[\\s,;.!?()])").containsMatchIn(segment)
                return if (hasHalf && value % 1.0 == 0.0) value + 0.5 else value
            }
        }

        // 2. Fallback: parse spoken Arabic number words
        val tokens = segment
            .replace(Regex("(?<=^|\\s)ب(?:ـ)?"), " ")
            .split(Regex("\\s+"))
            .map { it.trim().removePrefix("و") }
            .filter { it.isNotBlank() }

        var total = 0.0
        var current = 0.0
        var foundAny = false

        var i = 0
        while (i < tokens.size) {
            val w = tokens[i]
            when {
                w == "نصف" || w == "نص" -> {
                    if (foundAny) {
                        current += 0.5
                    }
                }
                w == "ربع" -> {
                    if (foundAny) {
                        current += 0.25
                    }
                }
                THOUSANDS.containsKey(w) -> {
                    val mult = THOUSANDS[w] ?: 1000.0
                    total += (if (current > 0.0) current else 1.0) * mult
                    current = 0.0
                    foundAny = true
                }
                HUNDREDS.containsKey(w) -> {
                    current += HUNDREDS[w] ?: 0.0
                    foundAny = true
                }
                TENS.containsKey(w) -> {
                    current += TENS[w] ?: 0.0
                    foundAny = true
                }
                UNITS.containsKey(w) -> {
                    current += UNITS[w] ?: 0.0
                    foundAny = true
                }
            }
            i++
        }

        val finalAmount = total + current
        return if (foundAny && finalAmount > 0.0) finalAmount else null
    }

    private fun cleanItemTitle(segment: String): String {
        var cleaned = segment
            .replace(CURRENCY_WORDS_REGEX, " ")
            .replace(Regex("(?<=^|[\\s,;.!?()])(?:بـ|بمبلغ|بقيمة|بسعر|ثمن|حوالي|مقابل|قدرها|قدره|ونصف|ونص|وربع)(?=$|[\\s,;.!?()])"), " ")
            .replace(Regex("(?<=^|\\s)ب(?=\\d)"), " ")
            .replace(Regex("\\d+(?:[.,]\\d{1,2})?"), " ")

        // Strip standalone spoken number words
        val numberWords = (UNITS.keys + TENS.keys + HUNDREDS.keys + THOUSANDS.keys).toSet()
        cleaned = cleaned.split(Regex("\\s+"))
            .filter { tok ->
                val bare = tok.removePrefix("و").trim()
                bare.isNotBlank() && bare !in numberWords
            }
            .joinToString(" ")
            .replace(FILLER_PREFIXES, "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .removePrefix("و")
            .trim()

        return cleaned.take(60)
    }

    private fun classifyCategory(title: String): ExpenseCategory {
        val lower = title.lowercase()
        for ((category, keywords) in CATEGORY_KEYWORDS) {
            if (keywords.any { lower.contains(it) }) {
                return category
            }
        }
        return ExpenseCategory.OTHER
    }
}
