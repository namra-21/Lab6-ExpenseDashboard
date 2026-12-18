package com.example.expensedashboard

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.expensedashboard.data.ExpenseRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** The one UI state for the screen: loading, the list, or an error. */
sealed interface ExpensesUiState {
    data object Loading : ExpensesUiState
    data class Success(val expenses: List<Expense>) : ExpensesUiState
    data object Error : ExpensesUiState
}

/**
 * Asks the repository for the expenses and keeps the UI state.
 * Every change shows in the list at once; if the server then says no,
 * the change is put back and onResult(false) lets the screen say so.
 *
 * All parameters have defaults, so viewModel() can create it with no factory.
 */
class ExpenseViewModel(
    private val repository: ExpenseRepository = ExpenseRepository()
) : ViewModel() {

    var uiState by mutableStateOf<ExpensesUiState>(ExpensesUiState.Loading)
        private set

    /** The current list, or empty while loading or on error. */
    private val expenses: List<Expense>
        get() = (uiState as? ExpensesUiState.Success)?.expenses.orEmpty()

    init {
        load()
    }

    /** Loads the list from the API. Retry calls it again. */
    fun load() {
        uiState = ExpensesUiState.Loading
        viewModelScope.launch {
            uiState = try {
                val list = repository.getExpenses().sortedByDescending { it.date }
                Log.d(TAG, "Loaded ${list.size} expenses")
                ExpensesUiState.Success(list)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Load failed", e)
                ExpensesUiState.Error
            }
        }
    }

    fun find(id: String): Expense? = expenses.firstOrNull { it.id == id }

    /** Save: POST for a new expense, PUT for an edit (same id already in the list). */
    fun save(expense: Expense, onResult: (Boolean) -> Unit) {
        val old = find(expense.id)
        val isNew = old == null

        // Show it at once.
        setList(
            if (isNew) listOf(expense) + expenses
            else expenses.map { if (it.id == expense.id) expense else it }
        )

        viewModelScope.launch {
            val ok = request("${if (isNew) "POST" else "PUT"} ${expense.id}") {
                if (isNew) repository.addExpense(expense) else repository.updateExpense(expense)
            }
            if (!ok) {
                // Put the list back the way it was.
                setList(
                    if (isNew) expenses.filterNot { it.id == expense.id }
                    else expenses.map { if (it.id == expense.id && old != null) old else it }
                )
            }
            onResult(ok)
        }
    }

    /** Delete: DELETE. Returns the old position so Undo can put it back there, or -1. */
    fun delete(expense: Expense, onResult: (Boolean) -> Unit): Int {
        val index = expenses.indexOfFirst { it.id == expense.id }
        if (index < 0) return -1

        setList(expenses.filterNot { it.id == expense.id })

        viewModelScope.launch {
            val ok = request("DELETE ${expense.id}") { repository.deleteExpense(expense.id) }
            if (!ok) restoreLocally(index, expense)
            onResult(ok)
        }
        return index
    }

    /** Undo: sends the same expense back with POST. */
    fun restore(index: Int, expense: Expense, onResult: (Boolean) -> Unit) {
        if (find(expense.id) != null) return
        restoreLocally(index, expense)

        viewModelScope.launch {
            val ok = request("POST (undo) ${expense.id}") { repository.addExpense(expense) }
            if (!ok) setList(expenses.filterNot { it.id == expense.id })
            onResult(ok)
        }
    }

    // ---- helpers -------------------------------------------------------------

    private fun restoreLocally(index: Int, expense: Expense) {
        val list = expenses.toMutableList()
        list.add(index.coerceIn(0, list.size), expense)
        setList(list)
    }

    private fun setList(list: List<Expense>) {
        uiState = ExpensesUiState.Success(list)
    }

    /** Runs one request; true when it worked. */
    private suspend fun request(what: String, block: suspend () -> Unit): Boolean =
        try {
            block()
            Log.d(TAG, "$what: OK")
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "$what: failed", e)
            false
        }
}
