package org.contourgara.infrastructure

import dev.kord.common.Color
import dev.kord.common.entity.Snowflake
import dev.kord.rest.builder.message.EmbedBuilder
import dev.kord.rest.builder.message.create.UserMessageCreateBuilder
import dev.kord.rest.builder.message.embed
import dev.kord.rest.request.KtorRequestHandler
import dev.kord.rest.request.RequestHandler
import dev.kord.rest.request.RestRequestException
import dev.kord.rest.service.RestClient
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.number
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.contourgara.ExpensesApiMessagingBridgeConfig
import org.contourgara.domain.Expense
import org.contourgara.domain.ExpenseEventId
import org.contourgara.domain.ExpenseId
import org.contourgara.domain.MessageClient
import org.contourgara.domain.MessageId
import org.contourgara.domain.MessageNotFoundException
import java.util.Locale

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
        try {
            replySuccess(messageId = messageId, expenseId = expenseId, expenseEventId = expenseEventId, messageContent = "支出を登録したっピ！", failIfNotExists = true)
        } catch (e: RestRequestException) {
            throw if (e.isUnknownReplyTarget()) MessageNotFoundException(message = "The Discord message to reply to was not found.: messageId = ${messageId.value}") else e
        }
    }

    override fun replySuccessDeleteExpense(
        messageId: MessageId,
        expenseId: ExpenseId,
        expenseEventId: ExpenseEventId,
    ) {
        replySuccess(messageId = messageId, expenseId = expenseId, expenseEventId = expenseEventId, messageContent = "支出を削除したっピ！", failIfNotExists = false)
    }

    override fun replyFailureCreateExpense(messageId: MessageId, reason: String) {
        replyFailure(messageId = messageId, reason = reason, messageContent = "支出の登録に失敗したっピ")
    }

    override fun replyFailureDeleteExpense(messageId: MessageId, reason: String) {
        replyFailure(messageId = messageId, reason = reason, messageContent = "支出の削除に失敗したっピ")
    }

    override fun postCanceledCreateExpense(expenseId: ExpenseId, expense: Expense) {
        createMessage {
            content = "元のメッセージが消えていたので、支出の登録を取り消したっピ"
            embed {
                title = "詳細っピ"
                color = Color(255, 255, 0)
                field {
                    name = "支出 ID"
                    value = expenseId.value.toString()
                }
                field {
                    name = "支出金額"
                    value = "%,d 円".format(Locale.ROOT, expense.amount)
                }
                field {
                    name = "日付"
                    value = "${expense.date.year} 年 ${expense.date.month.number} 月 ${expense.date.day} 日"
                }
            }
        }
    }

    private fun replySuccess(
        messageId: MessageId,
        expenseId: ExpenseId,
        expenseEventId: ExpenseEventId,
        messageContent: String,
        failIfNotExists: Boolean,
    ) {
        reply(messageId = messageId, messageContent = messageContent, failIfNotExists = failIfNotExists) {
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
        reply(messageId = messageId, messageContent = messageContent, failIfNotExists = false) {
            title = "理由っピ"
            color = Color(255, 0, 0)
            description = reason
        }
    }

    private fun reply(
        messageId: MessageId,
        messageContent: String,
        failIfNotExists: Boolean,
        detail: EmbedBuilder.() -> Unit,
    ) {
        createMessage {
            messageReference = messageId.value
            this.failIfNotExists = failIfNotExists
            content = messageContent
            embed(builder = detail)
        }
    }

    private fun RestRequestException.isUnknownReplyTarget(): Boolean =
        error
            ?.errors
            ?.jsonObject
            ?.get("message_reference")
            ?.jsonObject
            ?.get("_errors")
            ?.jsonArray
            .orEmpty()
            .any { it.jsonObject["code"]?.jsonPrimitive?.content == "MESSAGE_REFERENCE_UNKNOWN_MESSAGE" }

    private fun createMessage(builder: UserMessageCreateBuilder.() -> Unit) {
        runBlocking {
            restClient
                .channel
                .createMessage(channelId = Snowflake(value = expensesApiMessagingBridgeConfig.discordChannelId), builder = builder)
        }
    }
}
