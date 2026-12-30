package com.example.data.firebase

import android.content.Context
import com.example.R
import com.example.data.model.EntryType
import com.example.data.model.ExpenseCategory
import com.example.data.model.ExpenseEntry
import com.example.data.model.MonthlyBudget
import com.example.data.model.UserPreferences
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class BudgetRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(expectedUserId: String? = null): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("يجب تسجيل الدخول أولاً باستخدام حساب Google.")
        if (expectedUserId != null && uid != expectedUserId) {
            throw IllegalStateException("تغيّر الحساب النشط، تم إلغاء العملية لحماية البيانات.")
        }
        return uid
    }

    fun observeExpenses(userId: String, monthKey: String): Flow<List<ExpenseEntry>> = flow {
        val path = "users/$userId/expenses"
        emitAll(
            db.collection("users").document(userId).collection("expenses")
                .whereEqualTo("monthKey", monthKey)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ExpenseEntry::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeMonthlyBudget(userId: String, monthKey: String): Flow<MonthlyBudget?> = flow {
        val path = "users/$userId/budgets/$monthKey"
        emitAll(
            db.collection("users").document(userId).collection("budgets").document(monthKey)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            MonthlyBudget::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observePreferences(userId: String): Flow<UserPreferences?> = flow {
        val path = "users/$userId/settings/preferences"
        emitAll(
            db.collection("users").document(userId).collection("settings").document("preferences")
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserPreferences::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun addExpense(
        userId: String,
        title: String,
        amount: Double,
        category: ExpenseCategory,
        entryType: EntryType,
        monthKey: String,
        transcript: String? = null,
        storeName: String? = null,
    ): Result<String> {
        var docPath = "users/$userId/expenses"
        return try {
            val uid = requireUserId(userId)
            val safeTitle = title.trim().take(120).ifBlank { "مصروف صوتي" }
            val safeAmount = amount.coerceIn(0.0, 10_000_000.0)
            val safeTranscript = transcript?.trim()?.take(500)?.takeIf { it.isNotBlank() }
            val safeStoreName = storeName?.trim()?.take(80)?.takeIf { it.isNotBlank() }

            val docRef = db.collection("users").document(uid).collection("expenses").document()
            docPath = docRef.path

            val payload = buildMap<String, Any> {
                put("userId", uid)
                put("title", safeTitle)
                put("amount", safeAmount)
                put("category", category.name)
                put("entryType", entryType.name)
                put("purchased", entryType == EntryType.PURCHASE)
                put("monthKey", monthKey)
                if (safeTranscript != null) {
                    put("transcript", safeTranscript)
                }
                if (safeStoreName != null) {
                    put("storeName", safeStoreName)
                }
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }

            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun restoreExpense(userId: String, entry: ExpenseEntry): Result<Unit> {
        return addExpense(
            userId = userId,
            title = entry.title,
            amount = entry.amount,
            category = entry.categoryEnum,
            entryType = entry.entryTypeEnum,
            monthKey = entry.monthKey,
            transcript = entry.transcript,
            storeName = entry.storeName,
        ).map { Unit }
    }

    suspend fun updateStoreName(
        userId: String,
        expenseId: String,
        storeName: String?,
    ): Result<Unit> {
        val docPath = "users/$userId/expenses/$expenseId"
        return try {
            val uid = requireUserId(userId)
            require(expenseId.isNotBlank()) { "معرف العملية غير صالح" }
            val safeStore: Any? = storeName?.trim()?.take(80)?.takeIf { it.isNotBlank() }
            db.collection("users").document(uid).collection("expenses").document(expenseId)
                .update(
                    mapOf(
                        "storeName" to safeStore,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun markRequirementPurchased(
        userId: String,
        expenseId: String,
        purchased: Boolean,
    ): Result<Unit> {
        val docPath = "users/$userId/expenses/$expenseId"
        return try {
            val uid = requireUserId(userId)
            require(expenseId.isNotBlank()) { "معرف العملية غير صالح" }
            val newType = if (purchased) EntryType.PURCHASE.name else EntryType.REQUIREMENT.name
            db.collection("users").document(uid).collection("expenses").document(expenseId)
                .update(
                    mapOf(
                        "purchased" to purchased,
                        "entryType" to newType,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteExpense(userId: String, expenseId: String): Result<Unit> {
        val docPath = "users/$userId/expenses/$expenseId"
        return try {
            val uid = requireUserId(userId)
            require(expenseId.isNotBlank()) { "معرف العملية غير صالح" }
            db.collection("users").document(uid).collection("expenses").document(expenseId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveMonthlyBudget(
        userId: String,
        monthKey: String,
        budgetLimit: Double,
    ): Result<Unit> {
        val docPath = "users/$userId/budgets/$monthKey"
        return try {
            val uid = requireUserId(userId)
            val safeLimit = budgetLimit.coerceIn(0.0, 100_000_000.0)
            val docRef = db.collection("users").document(uid).collection("budgets").document(monthKey)
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "budgetLimit" to safeLimit,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "monthKey" to monthKey,
                        "budgetLimit" to safeLimit,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun savePreferences(
        userId: String,
        monthlyBudget: Double,
        currency: String,
        voiceLocale: String,
        ttsEnabled: Boolean,
    ): Result<Unit> {
        val docPath = "users/$userId/settings/preferences"
        return try {
            val uid = requireUserId(userId)
            val safeBudget = monthlyBudget.coerceIn(0.0, 100_000_000.0)
            val safeCurrency = currency.trim().take(12).ifBlank { "د.م." }
            val safeLocale = voiceLocale.trim().take(16).ifBlank { "ar-MA" }

            val docRef = db.collection("users").document(uid).collection("settings").document("preferences")
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "monthlyBudget" to safeBudget,
                        "currency" to safeCurrency,
                        "voiceLocale" to safeLocale,
                        "ttsEnabled" to ttsEnabled,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "monthlyBudget" to safeBudget,
                        "currency" to safeCurrency,
                        "voiceLocale" to safeLocale,
                        "ttsEnabled" to ttsEnabled,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }
}
