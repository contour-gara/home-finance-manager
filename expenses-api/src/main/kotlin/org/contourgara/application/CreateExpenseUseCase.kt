package org.contourgara.application

import arrow.core.Either
import arrow.core.EitherNel
import arrow.core.nonEmptyListOf
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.raise.zipOrAccumulate
import arrow.core.toEitherNel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.contourgara.domain.Error
import org.contourgara.domain.EventCategory
import org.contourgara.domain.Expense
import org.contourgara.domain.ExpenseEvent
import org.contourgara.domain.ExpenseEventId
import org.contourgara.domain.Expenses
import org.contourgara.domain.IdempotencyKey
import org.contourgara.domain.IdempotencyKeyReusedError
import org.contourgara.domain.infrastructure.ExpenseEventRepository
import org.contourgara.domain.infrastructure.ExpenseRepository
import org.contourgara.domain.infrastructure.ExpensesRepository
import org.contourgara.domain.infrastructure.IdClient
import org.contourgara.domain.infrastructure.IdempotencyKeyRepository
import org.contourgara.domain.toException
import org.jetbrains.exposed.v1.jdbc.transactions.suspendTransaction

class CreateExpenseUseCase(
    private val expenseRepository: ExpenseRepository,
    private val idClient: IdClient,
    private val expenseEventRepository: ExpenseEventRepository,
    private val expensesRepository: ExpensesRepository,
    private val idempotencyKeyRepository: IdempotencyKeyRepository,
) {
    suspend fun execute(param: CreateExpenseParam): CreateExpenseDto =
        withContext(context = Dispatchers.IO) {
            suspendTransaction {
                Pair(first = idClient.nextExpensesId(), second = idClient.nextExpensesEventId())
                    .let { (expenseId, expenseEventId) ->
                        either {
                            zipOrAccumulate(
                                action1 = { param.toModel(expenseId = expenseId.value.toString()).bindNel() },
                                action2 = { param.toIdempotencyKey().bindNel() },
                            ) { expense, idempotencyKey ->
                                idempotencyKey
                                    ?.let { findCreated(expense = expense, idempotencyKey = it).bind() }
                                    ?: create(expense = expense, expenseEventId = expenseEventId, idempotencyKey = idempotencyKey)
                            }
                        }.let {
                            when (it) {
                                is Either.Left -> throw it.value.toException()

                                is Either.Right -> CreateExpenseDto.of(
                                    expenseId = it.value.expenseId,
                                    expenseEventId = it.value.expenseEventId,
                                )
                            }
                        }
                    }
            }
        }

    private fun findCreated(expense: Expense, idempotencyKey: IdempotencyKey): EitherNel<Error, ExpenseEvent?> =
        either {
            idempotencyKeyRepository
                .findExpenseId(idempotencyKey = idempotencyKey)
                ?.also {
                    ensure(condition = expense.copy(expenseId = it) == expenseRepository.findById(expenseId = it)) {
                        nonEmptyListOf(IdempotencyKeyReusedError(idempotencyKey = idempotencyKey.value.toString()))
                    }
                }
                ?.let { expenseEventRepository.findCreateEvent(expenseId = it).toEitherNel().bind() }
        }

    private fun create(expense: Expense, expenseEventId: ExpenseEventId, idempotencyKey: IdempotencyKey?): ExpenseEvent =
        expenseRepository
            .create(expense)
            .let {
                expenseEventRepository.save(
                    ExpenseEvent(
                        expenseEventId = expenseEventId,
                        expenseId = it.expenseId,
                        eventCategory = EventCategory.CREATE,
                    ),
                )
            }
            .also { findAndUpdateExpenses(expense = expense, expenseEvent = it) }
            .also {
                idempotencyKey?.let { idempotencyKeyRepository.save(idempotencyKey = it, expenseId = expense.expenseId) }
            }

    private fun findAndUpdateExpenses(expense: Expense, expenseEvent: ExpenseEvent): Expenses =
        expensesRepository.findLatestExpenses(
            year = expense.date.year,
            month = expense.date.month,
            payer = expense.payer,
            category = expense.category,
        ).let {
            Expenses
                .from(
                    expenses = it,
                    expense = expense,
                    expenseEventId = expenseEvent.expenseEventId,
                )
        }.let { expensesRepository.save(expenses = it) }
}
