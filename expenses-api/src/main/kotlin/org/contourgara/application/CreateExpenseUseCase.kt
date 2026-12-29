package org.contourgara.application

import arrow.core.EitherNel
import arrow.core.flatMap
import arrow.core.getOrElse
import arrow.core.nonEmptyListOf
import arrow.core.raise.either
import arrow.core.raise.ensure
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
import org.jetbrains.exposed.v1.jdbc.transactions.transaction

class CreateExpenseUseCase(
    private val expenseRepository: ExpenseRepository,
    private val idClient: IdClient,
    private val expenseEventRepository: ExpenseEventRepository,
    private val expensesRepository: ExpensesRepository,
    private val idempotencyKeyRepository: IdempotencyKeyRepository,
) {
    fun execute(param: CreateExpenseParam): CreateExpenseDto =
        transaction {
            param
                .idempotencyKey
                ?.let { IdempotencyKey.of(value = it) }
                ?.flatMap { createOnce(param = param, idempotencyKey = it) }
                .let { it ?: create(param = param) }
                .getOrElse { throw it.toException() }
        }

    // 同じ冪等キーの同時リクエストは後の保存が主キー重複で失敗し、transaction の再実行で検索からやり直して先に保存された結果を返す
    private fun createOnce(param: CreateExpenseParam, idempotencyKey: IdempotencyKey): EitherNel<Error, CreateExpenseDto> =
        idempotencyKeyRepository
            .findExpenseEvent(idempotencyKey = idempotencyKey)
            ?.let { findCreated(param = param, idempotencyKey = idempotencyKey, expenseEvent = it) }
            ?: create(param = param)
                .onRight {
                    idempotencyKeyRepository.save(
                        idempotencyKey = idempotencyKey,
                        expenseEventId = ExpenseEventId(value = it.expenseEventId),
                    )
                }

    private fun findCreated(
        param: CreateExpenseParam,
        idempotencyKey: IdempotencyKey,
        expenseEvent: ExpenseEvent,
    ): EitherNel<Error, CreateExpenseDto> =
        param
            .toModel(expenseId = expenseEvent.expenseId.value.toString())
            .flatMap {
                either {
                    ensure(condition = it == expenseRepository.findById(expenseId = expenseEvent.expenseId)) {
                        nonEmptyListOf(IdempotencyKeyReusedError(idempotencyKey = idempotencyKey.value))
                    }
                    CreateExpenseDto.of(expenseId = expenseEvent.expenseId, expenseEventId = expenseEvent.expenseEventId)
                }
            }

    private fun create(param: CreateExpenseParam): EitherNel<Error, CreateExpenseDto> =
        param
            .toModel(expenseId = idClient.nextExpensesId().value.toString())
            // TODO: Expenses の重複確認
            .map {
                Pair(
                    first = expenseRepository.create(it),
                    second = expenseEventRepository.save(
                        ExpenseEvent(
                            expenseEventId = idClient.nextExpensesEventId(),
                            expenseId = it.expenseId,
                            eventCategory = EventCategory.CREATE,
                        ),
                    ),
                )
            }.onRight { (expense, expenseEvent) ->
                findAndUpdateExpenses(expense = expense, expenseEvent = expenseEvent)
            }.map { (expense, expenseEvent) ->
                CreateExpenseDto.of(
                    expenseId = expense.expenseId,
                    expenseEventId = expenseEvent.expenseEventId,
                )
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
