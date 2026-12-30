package org.contourgara.application

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.toEitherNel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.contourgara.domain.EventCategory
import org.contourgara.domain.ExpenseEvent
import org.contourgara.domain.ExpenseEventId
import org.contourgara.domain.ExpenseId
import org.contourgara.domain.infrastructure.ExpenseEventRepository
import org.contourgara.domain.infrastructure.ExpenseRepository
import org.contourgara.domain.infrastructure.ExpensesRepository
import org.contourgara.domain.infrastructure.IdClient
import org.contourgara.domain.toException
import org.jetbrains.exposed.v1.jdbc.transactions.suspendTransaction
import ulid.ULID

class DeleteExpenseUseCase(
    private val expenseRepository: ExpenseRepository,
    private val expenseEventRepository: ExpenseEventRepository,
    private val expensesRepository: ExpensesRepository,
    private val idClient: IdClient,
) {
    suspend fun execute(expenseId: String): ULID =
        withContext(context = Dispatchers.IO) {
            suspendTransaction {
                idClient
                    .nextExpensesEventId()
                    .let { deleteEventId ->
                        ExpenseId
                            .of(value = expenseId)
                            .flatMap {
                                expenseEventRepository
                                    .findByExpenseId(expenseId = it)
                                    .toEitherNel()
                            }
                            .map {
                                when (it.eventCategory) {
                                    EventCategory.CREATE -> delete(expenseEvent = it, deleteEventId = deleteEventId)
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
            }
        }

    private fun delete(expenseEvent: ExpenseEvent, deleteEventId: ExpenseEventId): ExpenseEvent =
        expenseEvent
            .delete(deleteEventId = deleteEventId)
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
