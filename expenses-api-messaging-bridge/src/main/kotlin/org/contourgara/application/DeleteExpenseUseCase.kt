package org.contourgara.application

import org.contourgara.domain.ExpenseClient
import org.contourgara.domain.ExpenseIdRepository
import org.contourgara.domain.MessageClient
import org.contourgara.domain.MessageId
import org.contourgara.domain.UnrecoverableException
import org.jetbrains.exposed.v1.jdbc.transactions.transaction

class DeleteExpenseUseCase(
    private val expenseIdRepository: ExpenseIdRepository,
    private val expenseClient: ExpenseClient,
    private val messageClient: MessageClient,
) {
    fun execute(param: DeleteExpenseParam) =
        param
            .toModel()
            .let { (createMessageId, deleteMessageId) ->
                try {
                    delete(createMessageId = createMessageId, deleteMessageId = deleteMessageId)
                } catch (e: UnrecoverableException) {
                    messageClient.replyFailureDeleteExpense(messageId = deleteMessageId, reason = e.message)
                }
            }

    private fun delete(createMessageId: MessageId, deleteMessageId: MessageId) =
        transaction { expenseIdRepository.findByMessageId(messageId = createMessageId) }
            .let { Pair(first = it, second = expenseClient.delete(expenseId = it)) }
            .let { (expenseId, expenseEventId) ->
                messageClient.replySuccessDeleteExpense(messageId = deleteMessageId, expenseId = expenseId, expenseEventId = expenseEventId)
            }
}

data class DeleteExpenseParam(
    private val createMessageId: String,
    private val deleteMessageId: String,
) {
    fun toModel(): Pair<MessageId, MessageId> =
        Pair(
            first = MessageId.of(value = createMessageId),
            second = MessageId.of(value = deleteMessageId),
        )
}
