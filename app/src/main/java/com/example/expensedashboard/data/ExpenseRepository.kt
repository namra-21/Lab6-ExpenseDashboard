package com.example.expensedashboard.data

import com.example.expensedashboard.Expense
import retrofit2.HttpException
import retrofit2.Response

/**
 * The only class that talks to the API. The ViewModel asks it; no screen calls it.
 * Every function throws if the request fails (no network, timeout, or a 4xx/5xx answer).
 */
class ExpenseRepository(private val api: ExpenseApi = NetworkModule.api) {

    suspend fun getExpenses(): List<Expense> =
        api.getExpenses().map { it.toExpense() }

    /** POST: a new expense (Save of a new one), or the old one back (Undo). */
    suspend fun addExpense(expense: Expense) {
        api.addExpense(expense.toDto()).throwIfFailed()
    }

    /** PUT: Save of an edit. The body carries every field. */
    suspend fun updateExpense(expense: Expense) {
        api.updateExpense(expense.id, expense.toDto()).throwIfFailed()
    }

    /** DELETE: Delete. */
    suspend fun deleteExpense(id: String) {
        api.deleteExpense(id).throwIfFailed()
    }

    private fun Response<Unit>.throwIfFailed() {
        if (!isSuccessful) throw HttpException(this)
    }
}
