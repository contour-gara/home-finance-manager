package org.contourgara.infrastructure.repository

import org.contourgara.domain.ExpenseId
import org.contourgara.domain.IdempotencyKey
import org.contourgara.domain.infrastructure.IdempotencyKeyRepository
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select

object IdempotencyKeyRepositoryImpl : IdempotencyKeyRepository {
    override fun save(idempotencyKey: IdempotencyKey, expenseId: ExpenseId) =
        IdempotencyKeyTable
            .insert {
                it[this.idempotencyKey] = idempotencyKey.value.toString()
                it[this.expenseId] = expenseId.value.toString()
            }
            .let { Unit }

    override fun findExpenseId(idempotencyKey: IdempotencyKey): ExpenseId? =
        IdempotencyKeyTable
            .select(IdempotencyKeyTable.expenseId)
            .where { IdempotencyKeyTable.idempotencyKey eq idempotencyKey.value.toString() }
            .singleOrNull()
            ?.let { ExpenseId(value = it[IdempotencyKeyTable.expenseId]) }
}

private object IdempotencyKeyTable : Table("idempotency_key") {
    val idempotencyKey = varchar("idempotency_key", 36)
    val expenseId = varchar("expense_id", 26)
}
