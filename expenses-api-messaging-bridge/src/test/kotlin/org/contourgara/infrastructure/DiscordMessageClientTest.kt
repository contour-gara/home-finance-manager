package org.contourgara.infrastructure

import dev.kord.common.entity.DiscordMessage
import dev.kord.common.entity.Snowflake
import dev.kord.rest.request.Request
import dev.kord.rest.request.RequestBuilder
import dev.kord.rest.request.RequestHandler
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.slot
import kotlinx.serialization.json.Json
import org.contourgara.ExpensesApiMessagingBridgeConfig
import org.contourgara.domain.ExpenseEventId
import org.contourgara.domain.ExpenseId
import org.contourgara.domain.MessageId
import ulid.ULID

class DiscordMessageClientTest : FunSpec({
    val expensesApiMessagingBridgeConfig = ExpensesApiMessagingBridgeConfig(
        datasourceUrl = "test",
        datasourceUser = "test",
        datasourcePassword = "test",
        expensesApiBaseUrl = "test",
        discordBotToken = "test",
        discordChannelId = "1",
        kafkaBootstrapServer = "test",
        consumerAutoOffsetReset = "test",
    )
    val messageId = MessageId(value = Snowflake(value = 1478034413110427842))

    val request = slot<Request<Any, Any>>()
    val requestHandler = mockk<RequestHandler>()
    coEvery { requestHandler.intercept(any<RequestBuilder<Any>>()) } returns Unit
    coEvery { requestHandler.handle(request = capture(request)) } returns mockk<DiscordMessage>()

    val sut = DiscordMessageClient(
        expensesApiMessagingBridgeConfig = expensesApiMessagingBridgeConfig,
        requestHandler = requestHandler,
    )

    fun sentBody(): String =
        request.captured.body!!.let { Json.encodeToString(serializer = it.strategy, value = it.body) }

    test("支出の登録の成功を返信する。返信先のメッセージがない場合も投稿する") {
        // execute
        sut.replySuccessCreateExpense(
            messageId = messageId,
            expenseId = ExpenseId(value = ULID.parseULID(ulidString = "01K4MXEKC0PMTJ8FA055N4SH79")),
            expenseEventId = ExpenseEventId(value = ULID.parseULID(ulidString = "01KD27JEZQQY88RG18034YZHBV")),
        )

        // assert
        sentBody() shouldBe
            """{"content":"支出を登録したっピ！","embeds":[{"title":"詳細っピ","type":"embed","color":65280,"fields":[{"name":"支出 ID","value":"01K4MXEKC0PMTJ8FA055N4SH79"},{"name":"イベント ID","value":"01KD27JEZQQY88RG18034YZHBV"}]}],"message_reference":{"message_id":1478034413110427842,"fail_if_not_exists":false}}"""
    }

    test("支出の登録の失敗を、理由を付けて返信する") {
        // execute
        sut.replyFailureCreateExpense(messageId = messageId, reason = "test")

        // assert
        sentBody() shouldBe
            """{"content":"支出の登録に失敗したっピ","embeds":[{"title":"理由っピ","type":"embed","description":"test","color":16711680}],"message_reference":{"message_id":1478034413110427842,"fail_if_not_exists":false}}"""
    }

    test("支出の削除の失敗を、理由を付けて返信する") {
        // execute
        sut.replyFailureDeleteExpense(messageId = messageId, reason = "test")

        // assert
        sentBody() shouldBe
            """{"content":"支出の削除に失敗したっピ","embeds":[{"title":"理由っピ","type":"embed","description":"test","color":16711680}],"message_reference":{"message_id":1478034413110427842,"fail_if_not_exists":false}}"""
    }
})
