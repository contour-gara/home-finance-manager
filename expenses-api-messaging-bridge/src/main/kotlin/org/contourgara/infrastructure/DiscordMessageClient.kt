package org.contourgara.infrastructure

import dev.kord.common.Color
import dev.kord.common.entity.Snowflake
import dev.kord.rest.builder.message.EmbedBuilder
import dev.kord.rest.builder.message.embed
import dev.kord.rest.request.KtorRequestHandler
import dev.kord.rest.request.RequestHandler
import dev.kord.rest.service.RestClient
import kotlinx.coroutines.runBlocking
import org.contourgara.ExpensesApiMessagingBridgeConfig
import org.contourgara.domain.ExpenseEventId
import org.contourgara.domain.ExpenseId
import org.contourgara.domain.MessageClient
import org.contourgara.domain.MessageId

class DiscordMessageClient(
    private val expensesApiMessagingBridgeConfig: ExpensesApiMessagingBridgeConfig,
    private val requestHandler: RequestHandler = KtorRequestHandler(expensesApiMessagingBridgeConfig.discordBotToken),
) : MessageClient {
    private val restClient: RestClient by lazy {
        RestClient(requestHandler = requestHandler)
    }

    override fun replySuccessCreateExpense(
        messageId: MessageId,
        expenseId: ExpenseId,
        expenseEventId: ExpenseEventId,
    ) {
        replySuccess(messageId = messageId, expenseId = expenseId, expenseEventId = expenseEventId, messageContent = "支出を登録したっピ！")
    }

    override fun replySuccessDeleteExpense(
        messageId: MessageId,
        expenseId: ExpenseId,
        expenseEventId: ExpenseEventId,
    ) {
        replySuccess(messageId = messageId, expenseId = expenseId, expenseEventId = expenseEventId, messageContent = "支出を削除したっピ！")
    }

    override fun replyFailureCreateExpense(messageId: MessageId, reason: String) {
        replyFailure(messageId = messageId, reason = reason, messageContent = "支出の登録に失敗したっピ")
    }

    override fun replyFailureDeleteExpense(messageId: MessageId, reason: String) {
        replyFailure(messageId = messageId, reason = reason, messageContent = "支出の削除に失敗したっピ")
    }

    private fun replySuccess(
        messageId: MessageId,
        expenseId: ExpenseId,
        expenseEventId: ExpenseEventId,
        messageContent: String,
    ) {
        reply(messageId = messageId, messageContent = messageContent) {
            title = "詳細っピ"
            color = Color(0, 255, 0)
            field {
                name = "支出 ID"
                value = expenseId.value.toString()
            }
            field {
                name = "イベント ID"
                value = expenseEventId.value.toString()
            }
        }
    }

    private fun replyFailure(
        messageId: MessageId,
        reason: String,
        messageContent: String,
    ) {
        reply(messageId = messageId, messageContent = messageContent) {
            title = "理由っピ"
            color = Color(255, 0, 0)
            description = reason
        }
    }

    private fun reply(
        messageId: MessageId,
        messageContent: String,
        detail: EmbedBuilder.() -> Unit,
    ) {
        runBlocking {
            restClient
                .channel
                .createMessage(channelId = Snowflake(value = expensesApiMessagingBridgeConfig.discordChannelId)) {
                    messageReference = messageId.value
                    failIfNotExists = false
                    content = messageContent
                    embed(builder = detail)
                }
        }
    }
}
