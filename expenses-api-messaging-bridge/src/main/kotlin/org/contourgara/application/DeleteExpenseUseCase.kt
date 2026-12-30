package org.contourgara.application

import dev.kord.common.entity.Snowflake
import org.contourgara.domain.ExpenseClient
import org.contourgara.domain.ExpenseId
import org.contourgara.domain.ExpenseIdRepository
import org.contourgara.domain.MessageClient
import org.contourgara.domain.MessageId
import org.contourgara.domain.UnrecoverableException
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.slf4j.LoggerFactory

class DeleteExpenseUseCase(
    private val expenseIdRepository: ExpenseIdRepository,
    private val expenseClient: ExpenseClient,
    private val messageClient: MessageClient,
) {
    private val log = LoggerFactory.getLogger(DeleteExpenseUseCase::class.java)

    suspend fun execute(param: DeleteExpenseParam) =
        param
            .toModel()
            .let { (createMessageId, deleteMessageId) ->
                try {
                    delete(createMessageId = createMessageId, deleteMessageId = deleteMessageId)
                } catch (e: UnrecoverableException) {
                    log.error("Skipped: messageId = ${deleteMessageId.value}", e)
                    messageClient.replyFailureDeleteExpense(messageId = deleteMessageId, reason = e.message)
                }
            }

    private suspend fun delete(createMessageId: MessageId, deleteMessageId: MessageId) =
        findExpenseId(createMessageId = createMessageId)
            .let { Pair(first = it, second = expenseClient.delete(expenseId = it)) }
            .let { (expenseId, expenseEventId) ->
                messageClient.replySuccessDeleteExpense(messageId = deleteMessageId, expenseId = expenseId, expenseEventId = expenseEventId)
            }

    private fun findExpenseId(createMessageId: MessageId): ExpenseId =
        transaction { expenseIdRepository.findByMessageId(messageId = createMessageId) }
            ?: throw UnrecoverableException(message = "The expense ID for the given message was not found.: messageId = ${createMessageId.value}")
}

data class DeleteExpenseParam(
    private val createMessageId: ULong,
    private val deleteMessageId: ULong,
) {
    fun toModel(): Pair<MessageId, MessageId> =
        Pair(
            first = MessageId(value = Snowflake(value = createMessageId)),
            second = MessageId(value = Snowflake(value = deleteMessageId)),
        )
}
