package org.contourgara.application

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.toEitherNel
import org.contourgara.domain.EventCategory
import org.contourgara.domain.ExpenseEvent
import org.contourgara.domain.ExpenseId
import org.contourgara.domain.infrastructure.ExpenseEventRepository
import org.contourgara.domain.infrastructure.ExpenseRepository
import org.contourgara.domain.infrastructure.ExpensesRepository
import org.contourgara.domain.infrastructure.IdClient
import org.contourgara.domain.toException
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import ulid.ULID

class DeleteExpenseUseCase(
    private val expenseRepository: ExpenseRepository,
    private val expenseEventRepository: ExpenseEventRepository,
    private val expensesRepository: ExpensesRepository,
    private val idClient: IdClient,
) {
    fun execute(expenseId: String): ULID =
        transaction {
            ExpenseId
                .of(value = expenseId)
                .flatMap {
                    expenseEventRepository
                        .findByExpenseId(expenseId = it)
                        .toEitherNel()
                }
                .map {
                    when (it.eventCategory) {
                        EventCategory.CREATE -> delete(expenseEvent = it)
                        EventCategory.DELETE -> it
                    }
                }
                .let {
                    when (it) {
                        is Either.Left -> throw it.value.toException()
                        is Either.Right -> it.value.expenseEventId.value
                    }
                }
        }

    private fun delete(expenseEvent: ExpenseEvent): ExpenseEvent =
        expenseEvent
            .delete(deleteEventId = idClient.nextExpensesEventId())
            .let { expenseEventRepository.save(expenseEvent = it) }
            .also { (expenseEventId, expenseId, _) ->
                expenseRepository
                    .findById(expenseId = expenseId)
                    ?.let { expense ->
                        expensesRepository.findLatestExpenses(
                            year = expense.date.year,
                            month = expense.date.month,
                            payer = expense.payer,
                            category = expense.category,
                        )
                            ?.deleteExpense(expense = expense, deleteEventId = expenseEventId)
                    }
                    ?.let { expensesRepository.save(expenses = it) }
            }
}
