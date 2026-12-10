package com.pingmee.app.ui.data

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.time.DateTimeException
import java.time.LocalDate
import java.time.YearMonth
import java.util.Currency
import java.util.UUID

data class Expense(val id: String, val title: String, val amount: BigDecimal, val category: String,
                   val date: LocalDate, val currency: Currency?)
data class ExpenseDraft(val original: Expense?, val title: String, val amount: BigDecimal,
                        val category: String, val date: LocalDate, val currency: Currency?)
class ExpenseDataException : IllegalArgumentException()

internal class ExpensesRepository(private val store: NativeUtilityStore) {
    fun load(): List<Expense> = expenses(store.read(KIND))

    fun save(draft: ExpenseDraft) {
        val title = draft.title.trim()
        val category = draft.category.trim()
        val currency = draft.currency
        val old = draft.original
        if (title.isEmpty() || title.length > 80 || category.isEmpty() || category.length > 24 ||
            !ExpenseValues.validAmount(draft.amount) || draft.date.year !in 1900..2100 ||
            (old == null && currency == null) ||
            (old?.currency != null && old.currency != currency)) throw ExpenseDataException()
        val raw = store.read(KIND)
        val before = old?.let { expense -> decode(raw).firstOrNull { it.first == expense }?.second
            ?: throw ExpenseDataException() }
        val id = old?.id ?: UUID.randomUUID().toString()
        val updated = before?.let { JSONObject(it.toString()) } ?: JSONObject().put("id", id)
        updated.put("title", title).put("amount", draft.amount)
            .put("cat", category).put("date", draft.date.toString())
        if (currency != null) {
            updated.put("currency_code", currency.currencyCode)
            if (updated.has("currency")) updated.put("currency", currency.currencyCode)
            if (old != null && old.currency == null) {
                if (old.amount.compareTo(draft.amount) != 0) throw ExpenseDataException()
                updated.put("ws08OriginalCurrency", JSONObject()
                    .put("currency", before?.opt("currency") ?: JSONObject.NULL)
                    .put("currency_code", before?.opt("currency_code") ?: JSONObject.NULL)
                    .put("amount", old.amount))
            }
        }
        val mutation = if (currency != null && canSync(id)) {
            if (draft.amount.stripTrailingZeros().scale() > 2) throw ExpenseDataException()
            UtilityMutation(if (old == null) "insert_expense" else "edit_expense",
                JSONObject().put("id", id).put("mutation_id", UUID.randomUUID().toString())
                    .put("title", title).put("amount", draft.amount)
                    .put("cat", category).put("date", draft.date.toString())
                    .put("currency_code", currency.currencyCode))
        } else null
        val rows = JSONArray(raw)
        val next = JSONArray()
        if (before == null) {
            decode(raw)
            next.put(updated)
        }
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            next.put(if (row.get("id").toString() == id) updated else row)
        }
        store.write(KIND, raw, next.toString(), mutation)
    }

    fun delete(expense: Expense) {
        val raw = store.read(KIND)
        if (decode(raw).none { it.first == expense }) throw ExpenseDataException()
        val rows = JSONArray(raw)
        val next = JSONArray()
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            if (row.get("id").toString() != expense.id) next.put(row)
        }
        val mutation = if (canSync(expense.id)) UtilityMutation("delete_expense",
            JSONObject().put("id", expense.id).put("mutation_id", UUID.randomUUID().toString())) else null
        store.write(KIND, raw, next.toString(), mutation)
    }

    private fun canSync(id: String) = UUID_TEXT.matches(store.scope.owner) && UUID_TEXT.matches(id)

    companion object {
        const val KIND = "expenses"
        private val UUID_TEXT = Regex("^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$")
        fun expenses(raw: String): List<Expense> = decode(raw).map { it.first }
        private fun decode(raw: String): List<Pair<Expense, JSONObject>> {
            val array = JSONArray(raw)
            val ids = HashSet<String>()
            return buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val storedId = obj.get("id")
                    if (storedId !is Number && storedId !is String) throw ExpenseDataException()
                    val id = storedId.toString()
                    if (id.isBlank() || !ids.add(id)) throw ExpenseDataException()
                    if (obj.optBoolean("_deleted", false)) continue
                    val value = obj.get("amount")
                    if (value !is Number && value !is String) throw ExpenseDataException()
                    val amount = value.toString().toBigDecimalOrNull() ?: throw ExpenseDataException()
                    if (!ExpenseValues.validAmount(amount)) throw ExpenseDataException()
                    val title = obj.get("title") as? String ?: throw ExpenseDataException()
                    val category = obj.get("cat") as? String ?: throw ExpenseDataException()
                    if (title.isBlank() || category.isBlank()) throw ExpenseDataException()
                    val date = try {
                        ExpenseValues.storedDate(obj.get("date") as? String ?: throw ExpenseDataException())
                    } catch (_: DateTimeException) { throw ExpenseDataException() }
                      catch (_: IllegalArgumentException) { throw ExpenseDataException() }
                    val currency = listOf("currency_code", "currency").mapNotNull { obj.opt(it) as? String }
                        .filter(String::isNotBlank).mapNotNull(ExpenseValues::currency).distinct().singleOrNull()
                    add(Expense(id, title, amount, category, date, currency) to obj)
                }
            }
        }
        fun monthly(rows: List<Expense>, month: YearMonth) = rows.filter { YearMonth.from(it.date) == month }
        fun totals(rows: List<Expense>): Map<Currency?, BigDecimal> = rows
            .groupingBy(Expense::currency).fold(BigDecimal.ZERO) { total, row -> total.add(row.amount) }
    }
}
