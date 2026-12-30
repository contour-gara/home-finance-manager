package org.contourgara.application

import dev.kord.common.entity.Snowflake
import kotlinx.datetime.LocalDate
import org.contourgara.domain.Expense
import org.contourgara.domain.ExpenseClient
import org.contourgara.domain.ExpenseIdRepository
import org.contourgara.domain.IdempotencyKey
import org.contourgara.domain.MessageClient
import org.contourgara.domain.MessageId
import org.contourgara.domain.MessageNotFoundException
import org.contourgara.domain.ProcessedMessageIdRepository
import org.contourgara.domain.UnrecoverableException
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.slf4j.LoggerFactory

class CreateExpenseUseCase(
    private val processedMessageIdRepository: ProcessedMessageIdRepository,
    private val expenseClient: ExpenseClient,
    private val expenseIdRepository: ExpenseIdRepository,
    private val messageClient: MessageClient,
) {
    private val log = LoggerFactory.getLogger(CreateExpenseUseCase::class.java)

    suspend fun execute(param: CreateExpenseParam) =
        param
            .toModel()
            .let { (messageId, expense) ->
                try {
                    create(messageId = messageId, expense = expense)
                } catch (e: UnrecoverableException) {
                    log.error("Skipped: messageId = ${messageId.value}", e)
                    messageClient.replyFailureCreateExpense(messageId = messageId, reason = e.message)
                }
            }

    private suspend fun create(messageId: MessageId, expense: Expense) {
        transaction {
            processedMessageIdRepository
                .save(messageId = messageId)
        }
        expenseClient
            .create(expense = expense, idempotencyKey = IdempotencyKey.from(messageId = messageId))
            .also { (expenseId, _) ->
                transaction {
                    expenseIdRepository
                        .save(expenseId = expenseId, messageId = messageId)
                }
            }
            .also { (expenseId, expenseEventId) ->
                try {
                    messageClient
                        .replySuccessCreateExpense(messageId = messageId, expenseId = expenseId, expenseEventId = expenseEventId)
                } catch (e: MessageNotFoundException) {
                    expenseClient.delete(expenseId = expenseId)
                    log.warn("Canceled: messageId = ${messageId.value}", e)
                    messageClient.postCanceledCreateExpense(expenseId = expenseId, expense = expense)
                }
            }
    }
}

data class CreateExpenseParam(
    private val messageId: ULong,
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
