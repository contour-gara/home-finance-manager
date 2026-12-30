package org.contourgara.domain

interface ExpenseClient {
    suspend fun create(expense: Expense, idempotencyKey: IdempotencyKey): Pair<ExpenseId, ExpenseEventId>
    suspend fun delete(expenseId: ExpenseId): ExpenseEventId
}
