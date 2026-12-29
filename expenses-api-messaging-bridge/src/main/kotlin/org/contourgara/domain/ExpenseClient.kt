package org.contourgara.domain

interface ExpenseClient {
    fun create(expense: Expense, idempotencyKey: IdempotencyKey): Pair<ExpenseId, ExpenseEventId>
    fun delete(expenseId: ExpenseId): ExpenseEventId
}
