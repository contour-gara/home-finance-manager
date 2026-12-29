package org.contourgara.domain.infrastructure

import org.contourgara.domain.ExpenseId
import org.contourgara.domain.IdempotencyKey

interface IdempotencyKeyRepository {
    fun save(idempotencyKey: IdempotencyKey, expenseId: ExpenseId)
    fun findExpenseId(idempotencyKey: IdempotencyKey): ExpenseId?
}
