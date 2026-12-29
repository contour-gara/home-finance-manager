package org.contourgara.application

import dev.kord.common.entity.Snowflake
import kotlinx.datetime.LocalDate
import org.contourgara.domain.Expense
import org.contourgara.domain.ExpenseClient
import org.contourgara.domain.ExpenseIdRepository
import org.contourgara.domain.IdempotencyKey
import org.contourgara.domain.MessageClient
import org.contourgara.domain.MessageId
import org.contourgara.domain.ProcessedMessageIdRepository
import org.jetbrains.exposed.v1.jdbc.transactions.transaction

class CreateExpenseUseCase(
    private val processedMessageIdRepository: ProcessedMessageIdRepository,
    private val expenseClient: ExpenseClient,
    private val expenseIdRepository: ExpenseIdRepository,
    private val messageClient: MessageClient,
) {
    fun execute(param: CreateExpenseParam) =
        param
            .toModel()
            .also { (messageId, _) ->
                println("execute usecase")
                transaction {
                    processedMessageIdRepository
                        .save(messageId = messageId)
                }
            }
            .let { (messageId, expense) ->
                // DB エラーで transaction が再実行され支出が重複登録されるため、支出の作成は外で呼ぶ
                val (expenseId, expenseEventId) = expenseClient
                    .create(expense = expense, idempotencyKey = IdempotencyKey.from(messageId = messageId))
                Triple(first = messageId, second = expenseId, third = expenseEventId)
            }
            .also { (messageId, expenseId, _) ->
                transaction {
                    expenseIdRepository
                        .save(expenseId = expenseId, messageId = messageId)
                }
            }
            .also { (messageId, expenseId, expenseEventId) ->
                messageClient
                    .replySuccessCreateExpense(messageId = messageId, expenseId = expenseId, expenseEventId = expenseEventId)
            }
            .let { Unit }
}

data class CreateExpenseParam(
    private val messageId: String,
    private val amount: Int,
    private val payer: String,
    private val category: String,
    private val date: LocalDate,
    private val memo: String,
) {
    fun toModel(): Pair<MessageId, Expense> =
        Pair(
            first = MessageId(value = Snowflake(value = messageId)),
            second = Expense(
                amount = amount,
                payer = payer,
                category = category,
                date = date,
                memo = memo,
            ),
        )
}
