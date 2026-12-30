package org.contourgara.domain.infrastructure

import org.contourgara.domain.ExpenseEventId
import org.contourgara.domain.ExpenseId

interface IdClient {
    suspend fun nextExpensesId(): ExpenseId
    suspend fun nextExpensesEventId(): ExpenseEventId
}
