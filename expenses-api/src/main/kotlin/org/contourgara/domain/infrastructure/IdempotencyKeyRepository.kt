package org.contourgara.domain.infrastructure

import org.contourgara.domain.ExpenseEvent
import org.contourgara.domain.ExpenseEventId
import org.contourgara.domain.IdempotencyKey

interface IdempotencyKeyRepository {
    fun save(idempotencyKey: IdempotencyKey, expenseEventId: ExpenseEventId)
    fun findExpenseEvent(idempotencyKey: IdempotencyKey): ExpenseEvent?
}
