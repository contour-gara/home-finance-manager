package org.contourgara.infrastructure.repository

import org.contourgara.domain.EventCategory
import org.contourgara.domain.ExpenseEvent
import org.contourgara.domain.ExpenseEventId
import org.contourgara.domain.ExpenseId
import org.contourgara.domain.IdempotencyKey
import org.contourgara.domain.infrastructure.IdempotencyKeyRepository
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.innerJoin
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import ulid.ULID

object IdempotencyKeyRepositoryImpl : IdempotencyKeyRepository {
    override fun save(idempotencyKey: IdempotencyKey, expenseEventId: ExpenseEventId) =
        IdempotencyKeyTable
            .insert {
                it[this.idempotencyKey] = idempotencyKey.value.toString()
                it[this.expenseEventId] = expenseEventId.value.toString()
            }
            .let { Unit }

    override fun findExpenseEvent(idempotencyKey: IdempotencyKey): ExpenseEvent? =
        IdempotencyKeyTable
            .innerJoin(otherTable = ExpenseEventTable, onColumn = { IdempotencyKeyTable.expenseEventId }, otherColumn = { ExpenseEventTable.expenseEventId })
            .innerJoin(otherTable = ExpenseEventCategoryTable, onColumn = { IdempotencyKeyTable.expenseEventId }, otherColumn = { ExpenseEventCategoryTable.expenseEventId })
            .select(
                IdempotencyKeyTable.expenseEventId,
                ExpenseEventTable.expenseId,
                ExpenseEventCategoryTable.eventCategory,
            )
            .where { IdempotencyKeyTable.idempotencyKey eq idempotencyKey.value.toString() }
            .singleOrNull()
            ?.let {
                ExpenseEvent(
                    expenseEventId = ExpenseEventId(value = ULID.parseULID(ulidString = it[IdempotencyKeyTable.expenseEventId])),
                    expenseId = ExpenseId(value = it[ExpenseEventTable.expenseId]),
                    eventCategory = EventCategory.valueOf(value = it[ExpenseEventCategoryTable.eventCategory]),
                )
            }
}

private object IdempotencyKeyTable : Table("idempotency_key") {
    val idempotencyKey = varchar("idempotency_key", 36)
    val expenseEventId = varchar("expense_event_id", 26)
}
