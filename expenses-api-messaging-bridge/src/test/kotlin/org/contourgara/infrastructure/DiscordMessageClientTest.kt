package org.contourgara.infrastructure

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.post
import com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching
import com.github.tomakehurst.wiremock.core.WireMockConfiguration.options
import dev.kord.common.entity.DiscordMessage
import dev.kord.common.entity.Snowflake
import dev.kord.rest.request.KtorRequestException
import dev.kord.rest.request.KtorRequestHandler
import dev.kord.rest.request.Request
import dev.kord.rest.request.RequestBuilder
import dev.kord.rest.request.RequestHandler
import io.kotest.assertions.throwables.shouldThrowExactly
import io.kotest.core.spec.style.FunSpec
import io.kotest.extensions.wiremock.ListenerMode
import io.kotest.extensions.wiremock.WireMockListener
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.HttpRequestPipeline
import io.ktor.http.URLProtocol
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.slot
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import org.contourgara.ExpensesApiMessagingBridgeConfig
import org.contourgara.domain.Expense
import org.contourgara.domain.ExpenseEventId
import org.contourgara.domain.ExpenseId
import org.contourgara.domain.MessageId
import org.contourgara.domain.MessageNotFoundException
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

    val wireMockServer = WireMockServer(options().dynamicPort())
    extensions(WireMockListener(wireMockServer, ListenerMode.PER_SPEC))

    val sutWithWireMock by lazy {
        DiscordMessageClient(
            expensesApiMessagingBridgeConfig = expensesApiMessagingBridgeConfig,
            requestHandler = KtorRequestHandler(
                client = HttpClient(engineFactory = CIO).apply {
                    requestPipeline.intercept(phase = HttpRequestPipeline.Before) {
                        context.url {
                            protocol = URLProtocol.HTTP
                            host = "localhost"
                            port = wireMockServer.port()
                        }
                    }
                },
                token = "test",
            ),
        )
    }

    fun stubError(status: Int, body: String) {
        wireMockServer.stubFor(
            post(urlPathMatching(".*/channels/1/messages"))
                .willReturn(
                    aResponse()
                        .withStatus(status)
                        .withHeader("Content-Type", "application/json")
                        .withBody(body),
                ),
        )
    }

    fun sentBody(): String =
        request.captured.body!!.let { Json.encodeToString(serializer = it.strategy, value = it.body) }

    test("支出の登録の成功を返信する。返信先のメッセージがない場合は投稿しない") {
        // execute
        sut.replySuccessCreateExpense(
            messageId = messageId,
            expenseId = ExpenseId(value = ULID.parseULID(ulidString = "01K4MXEKC0PMTJ8FA055N4SH79")),
            expenseEventId = ExpenseEventId(value = ULID.parseULID(ulidString = "01KD27JEZQQY88RG18034YZHBV")),
        )

        // assert
        sentBody() shouldBe
            """{"content":"支出を登録したっピ！","embeds":[{"title":"詳細っピ","type":"embed","color":65280,"fields":[{"name":"支出 ID","value":"01K4MXEKC0PMTJ8FA055N4SH79"},{"name":"イベント ID","value":"01KD27JEZQQY88RG18034YZHBV"}]}],"message_reference":{"message_id":1478034413110427842,"fail_if_not_exists":true}}"""
    }

    test("支出の登録の成功を返信し、返信先のメッセージがないエラーが返る場合、MessageNotFoundException を投げる") {
        // setup
        stubError(
            status = 400,
            body = """{"message": "Invalid Form Body", "code": 50035, "errors": {"message_reference": {"_errors": [{"code": "MESSAGE_REFERENCE_UNKNOWN_MESSAGE", "message": "Unknown message"}]}}}""",
        )

        // execute & assert
        shouldThrowExactly<MessageNotFoundException> {
            sutWithWireMock.replySuccessCreateExpense(
                messageId = messageId,
                expenseId = ExpenseId(value = ULID.parseULID(ulidString = "01K4MXEKC0PMTJ8FA055N4SH79")),
                expenseEventId = ExpenseEventId(value = ULID.parseULID(ulidString = "01KD27JEZQQY88RG18034YZHBV")),
            )
        }.message shouldBe "The Discord message to reply to was not found.: messageId = 1478034413110427842"
    }

    listOf(
        Triple("返信先以外の項目が不正", 400, """{"message": "Invalid Form Body", "code": 50035, "errors": {"embeds": {"0": {"description": {"_errors": [{"code": "BASE_TYPE_REQUIRED", "message": "This field is required"}]}}}}}"""),
        Triple("返信先がない以外の理由で返信先が不正", 400, """{"message": "Invalid Form Body", "code": 50035, "errors": {"message_reference": {"_errors": [{"code": "TEST", "message": "test"}]}}}"""),
        Triple("権限がない", 403, """{"message": "Missing Permissions", "code": 50013}"""),
    ).forEach { (error, status, body) ->
        test("支出の登録の成功を返信し、${error}エラーが返る場合、KtorRequestException をそのまま投げる") {
            // setup
            stubError(status = status, body = body)

            // execute & assert
            shouldThrowExactly<KtorRequestException> {
                sutWithWireMock.replySuccessCreateExpense(
                    messageId = messageId,
                    expenseId = ExpenseId(value = ULID.parseULID(ulidString = "01K4MXEKC0PMTJ8FA055N4SH79")),
                    expenseEventId = ExpenseEventId(value = ULID.parseULID(ulidString = "01KD27JEZQQY88RG18034YZHBV")),
                )
            }
        }
    }

    test("支出の削除の成功を返信する。返信先のメッセージがない場合も投稿する") {
        // execute
        sut.replySuccessDeleteExpense(
            messageId = messageId,
            expenseId = ExpenseId(value = ULID.parseULID(ulidString = "01K4MXEKC0PMTJ8FA055N4SH79")),
            expenseEventId = ExpenseEventId(value = ULID.parseULID(ulidString = "01KD27JEZQQY88RG18034YZHBV")),
        )

        // assert
        sentBody() shouldBe
            """{"content":"支出を削除したっピ！","embeds":[{"title":"詳細っピ","type":"embed","color":65280,"fields":[{"name":"支出 ID","value":"01K4MXEKC0PMTJ8FA055N4SH79"},{"name":"イベント ID","value":"01KD27JEZQQY88RG18034YZHBV"}]}],"message_reference":{"message_id":1478034413110427842,"fail_if_not_exists":false}}"""
    }

    test("支出の登録を取り消したことを、返信ではないメッセージとして投稿する") {
        // execute
        sut.postCanceledCreateExpense(
            expenseId = ExpenseId(value = ULID.parseULID(ulidString = "01K4MXEKC0PMTJ8FA055N4SH79")),
            expense = Expense(
                amount = 1000,
                payer = "DIRECT_DEBIT",
                category = "RENT",
                date = LocalDate(year = 2026, month = 1, day = 1),
                memo = "test",
            ),
        )

        // assert
        sentBody() shouldBe
            """{"content":"元のメッセージが消えていたので、支出の登録を取り消したっピ","embeds":[{"title":"詳細っピ","type":"embed","color":16776960,"fields":[{"name":"支出 ID","value":"01K4MXEKC0PMTJ8FA055N4SH79"},{"name":"支出金額","value":"1,000 円"},{"name":"日付","value":"2026 年 1 月 1 日"}]}]}"""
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
