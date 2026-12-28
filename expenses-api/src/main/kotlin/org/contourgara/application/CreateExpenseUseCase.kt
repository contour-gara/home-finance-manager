package org.contourgara.application

import arrow.core.Either
import org.contourgara.domain.EventCategory
import org.contourgara.domain.Expense
import org.contourgara.domain.ExpenseEvent
import org.contourgara.domain.Expenses
import org.contourgara.domain.infrastructure.ExpenseEventRepository
import org.contourgara.domain.infrastructure.ExpenseRepository
import org.contourgara.domain.infrastructure.ExpensesRepository
import org.contourgara.domain.infrastructure.IdClient
import org.contourgara.domain.toException
import org.jetbrains.exposed.v1.jdbc.transactions.transaction

class CreateExpenseUseCase(
    private val expenseRepository: ExpenseRepository,
    private val idClient: IdClient,
    private val expenseEventRepository: ExpenseEventRepository,
    private val expensesRepository: ExpensesRepository,
) {
    fun execute(param: CreateExpenseParam): CreateExpenseDto =
        transaction {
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
                }.let {
                    when (it) {
                        is Either.Left -> throw it.value.toException()

                        is Either.Right -> CreateExpenseDto.of(
                            expenseId = it.value.first.expenseId,
                            expenseEventId = it.value.second.expenseEventId,
                        )
                    }
                }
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
