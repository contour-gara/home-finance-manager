package org.contourgara.infrastructure

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.delete
import com.github.tomakehurst.wiremock.client.WireMock.equalTo
import com.github.tomakehurst.wiremock.client.WireMock.post
import com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo
import com.github.tomakehurst.wiremock.core.WireMockConfiguration.options
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.throwables.shouldThrowExactly
import io.kotest.core.spec.style.FunSpec
import io.kotest.extensions.wiremock.ListenerMode
import io.kotest.extensions.wiremock.WireMockListener
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldNotBeInstanceOf
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.datetime.LocalDate
import org.contourgara.ExpensesApiMessagingBridgeConfig
import org.contourgara.domain.Expense
import org.contourgara.domain.ExpenseEventId
import org.contourgara.domain.ExpenseId
import org.contourgara.domain.IdempotencyKey
import org.contourgara.domain.UnrecoverableException
import ulid.ULID
import wiremock.com.google.common.net.HttpHeaders
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

class ExpenseClientImplTest : FunSpec({
    val wireMockServer = WireMockServer(options().dynamicPort())
    extensions(WireMockListener(wireMockServer, ListenerMode.PER_SPEC))

    test("支出作成エンドポイントに冪等キー付きでリクエストを行い、201 が返る場合、支出と支出イベント ID を返す") {
        // setup
        val expensesApiMessagingBridgeConfig = ExpensesApiMessagingBridgeConfig(
            datasourceUrl = "test",
            datasourceUser = "test",
            datasourcePassword = "test",
            expensesApiBaseUrl = wireMockServer.baseUrl(),
            discordBotToken = "test",
            discordChannelId = "test",
            kafkaBootstrapServer = "test",
            consumerAutoOffsetReset = "test",
        )

        wireMockServer.stubFor(
            post(urlPathEqualTo("/expense"))
                .withHeader(HttpHeaders.CONTENT_TYPE, equalTo("application/json"))
                .withHeader("Idempotency-Key", equalTo("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"))
                .withRequestBody(equalTo("{\"amount\":1000,\"category\":\"FOOD\",\"payer\":\"YUKI\",\"date\":\"2026-01-01\",\"memo\":\"memo\"}"))
                .willReturn(
                    aResponse()
                        .withStatus(201)
                        .withHeader(HttpHeaders.CONTENT_TYPE, "application/json")
                        .withBody("{\"expenseId\":\"01K5EZVS4SQ695EMPX61GM7KHW\",\"expenseEventId\":\"01KD27JEZQQY88RG18034YZHBV\"}"),
                ),
        )

        val expense = Expense(
            amount = 1000,
            category = "FOOD",
            payer = "YUKI",
            date = LocalDate(year = 2026, month = 1, day = 1),
            memo = "memo",
        )

        val sut = ExpenseClientImpl(expensesApiMessagingBridgeConfig)

        // execute
        val actual = sut.create(expense = expense, idempotencyKey = IdempotencyKey(value = Uuid.parse(uuidString = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa")))

        // assert
        val expected = Pair(
            first = ExpenseId(value = ULID.parseULID(ulidString = "01K5EZVS4SQ695EMPX61GM7KHW")),
            second = ExpenseEventId(value = ULID.parseULID(ulidString = "01KD27JEZQQY88RG18034YZHBV")),
        )
        actual shouldBe expected
    }

    listOf(400, 422).forEach { status ->
        test("支出作成エンドポイントにリクエストを行い、$status が返る場合、理由を含む UnrecoverableException を投げる") {
            // setup
            val expensesApiMessagingBridgeConfig = ExpensesApiMessagingBridgeConfig(
                datasourceUrl = "test",
                datasourceUser = "test",
                datasourcePassword = "test",
                expensesApiBaseUrl = wireMockServer.baseUrl(),
                discordBotToken = "test",
                discordChannelId = "test",
                kafkaBootstrapServer = "test",
                consumerAutoOffsetReset = "test",
            )

            wireMockServer.stubFor(
                post(urlPathEqualTo("/expense"))
                    .willReturn(
                        aResponse()
                            .withStatus(status)
                            .withHeader(HttpHeaders.CONTENT_TYPE, "application/json")
                            .withBody("{\"type\":\"org.contourgara.domain.ValidationException\",\"title\":\"test\",\"errors\":[{\"detail\":\"test1\"},{\"detail\":\"test2\"}]}"),
                    ),
            )

            val expense = Expense(
                amount = 1000,
                category = "FOOD",
                payer = "YUKI",
                date = LocalDate(year = 2026, month = 1, day = 1),
                memo = "memo",
            )

            val sut = ExpenseClientImpl(expensesApiMessagingBridgeConfig)

            // execute & assert
            shouldThrowExactly<UnrecoverableException> {
                sut.create(expense = expense, idempotencyKey = IdempotencyKey(value = Uuid.parse(uuidString = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa")))
            }.message shouldBe "test1\ntest2"
        }
    }

    listOf(404, 500).forEach { status ->
        test("支出作成エンドポイントにリクエストを行い、$status が返る場合、ステータスを含む RuntimeException を投げる") {
            // setup
            val expensesApiMessagingBridgeConfig = ExpensesApiMessagingBridgeConfig(
                datasourceUrl = "test",
                datasourceUser = "test",
                datasourcePassword = "test",
                expensesApiBaseUrl = wireMockServer.baseUrl(),
                discordBotToken = "test",
                discordChannelId = "test",
                kafkaBootstrapServer = "test",
                consumerAutoOffsetReset = "test",
            )

            wireMockServer.stubFor(
                post(urlPathEqualTo("/expense"))
                    .willReturn(
                        aResponse()
                            .withStatus(status),
                    ),
            )

            val expense = Expense(
                amount = 1000,
                category = "FOOD",
                payer = "YUKI",
                date = LocalDate(year = 2026, month = 1, day = 1),
                memo = "memo",
            )

            val sut = ExpenseClientImpl(expensesApiMessagingBridgeConfig)

            // execute & assert
            shouldThrowExactly<RuntimeException> {
                sut.create(expense = expense, idempotencyKey = IdempotencyKey(value = Uuid.parse(uuidString = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa")))
            }.message shouldContain "status = $status"
        }
    }

    test("支出削除エンドポイントにリクエストを行い、200 が返る場合、支出と支出イベント ID を返す") {
        // setup
        val expensesApiMessagingBridgeConfig = ExpensesApiMessagingBridgeConfig(
            datasourceUrl = "test",
            datasourceUser = "test",
            datasourcePassword = "test",
            expensesApiBaseUrl = wireMockServer.baseUrl(),
            discordBotToken = "test",
            discordChannelId = "test",
            kafkaBootstrapServer = "test",
            consumerAutoOffsetReset = "test",
        )

        wireMockServer.stubFor(
            delete(urlPathEqualTo("/expense/01K5EZVS4SQ695EMPX61GM7KHW"))
                .willReturn(
                    aResponse()
                        .withStatus(200)
                        .withHeader(HttpHeaders.CONTENT_TYPE, "application/json")
                        .withBody("{\"expenseEventId\":\"01KD27JEZQQY88RG18034YZHBV\"}"),
                ),
        )

        val expenseId = ExpenseId(value = ULID.parseULID(ulidString = "01K5EZVS4SQ695EMPX61GM7KHW"))

        val sut = ExpenseClientImpl(expensesApiMessagingBridgeConfig)

        // execute
        val actual = sut.delete(expenseId = expenseId)

        // assert
        val expected = ExpenseEventId(value = ULID.parseULID(ulidString = "01KD27JEZQQY88RG18034YZHBV"))
        actual shouldBe expected
    }

    listOf(400, 404).forEach { status ->
        test("支出削除エンドポイントにリクエストを行い、$status が返る場合、理由を含む UnrecoverableException を投げる") {
            // setup
            val expensesApiMessagingBridgeConfig = ExpensesApiMessagingBridgeConfig(
                datasourceUrl = "test",
                datasourceUser = "test",
                datasourcePassword = "test",
                expensesApiBaseUrl = wireMockServer.baseUrl(),
                discordBotToken = "test",
                discordChannelId = "test",
                kafkaBootstrapServer = "test",
                consumerAutoOffsetReset = "test",
            )

            wireMockServer.stubFor(
                delete(urlPathEqualTo("/expense/01K5EZVS4SQ695EMPX61GM7KHW"))
                    .willReturn(
                        aResponse()
                            .withStatus(status)
                            .withHeader(HttpHeaders.CONTENT_TYPE, "application/json")
                            .withBody("{\"type\":\"org.contourgara.domain.ExpenseNotFoundException\",\"title\":\"test\",\"errors\":[{\"detail\":\"test\"}]}"),
                    ),
            )

            val expenseId = ExpenseId(value = ULID.parseULID(ulidString = "01K5EZVS4SQ695EMPX61GM7KHW"))

            val sut = ExpenseClientImpl(expensesApiMessagingBridgeConfig)

            // execute & assert
            shouldThrowExactly<UnrecoverableException> {
                sut.delete(expenseId = expenseId)
            }.message shouldBe "test"
        }
    }

    test("支出削除エンドポイントにリクエストを行い、エラーの内容がない 404 が返る場合、UnrecoverableException 以外の例外を投げる") {
        // setup
        val expensesApiMessagingBridgeConfig = ExpensesApiMessagingBridgeConfig(
            datasourceUrl = "test",
            datasourceUser = "test",
            datasourcePassword = "test",
            expensesApiBaseUrl = wireMockServer.baseUrl(),
            discordBotToken = "test",
            discordChannelId = "test",
            kafkaBootstrapServer = "test",
            consumerAutoOffsetReset = "test",
        )

        wireMockServer.stubFor(
            delete(urlPathEqualTo("/expense/01K5EZVS4SQ695EMPX61GM7KHW"))
                .willReturn(
                    aResponse()
                        .withStatus(404),
                ),
        )

        val expenseId = ExpenseId(value = ULID.parseULID(ulidString = "01K5EZVS4SQ695EMPX61GM7KHW"))

        val sut = ExpenseClientImpl(expensesApiMessagingBridgeConfig)

        // execute & assert
        shouldThrow<RuntimeException> {
            sut.delete(expenseId = expenseId)
        }.shouldNotBeInstanceOf<UnrecoverableException>()
    }

    test("支出削除エンドポイントにリクエストを行い、500 が返る場合、ステータスを含む RuntimeException を投げる") {
        // setup
        val expensesApiMessagingBridgeConfig = ExpensesApiMessagingBridgeConfig(
            datasourceUrl = "test",
            datasourceUser = "test",
            datasourcePassword = "test",
            expensesApiBaseUrl = wireMockServer.baseUrl(),
            discordBotToken = "test",
            discordChannelId = "test",
            kafkaBootstrapServer = "test",
            consumerAutoOffsetReset = "test",
        )

        wireMockServer.stubFor(
            delete(urlPathEqualTo("/expense/01K5EZVS4SQ695EMPX61GM7KHW"))
                .willReturn(
                    aResponse()
                        .withStatus(500),
                ),
        )

        val expenseId = ExpenseId(value = ULID.parseULID(ulidString = "01K5EZVS4SQ695EMPX61GM7KHW"))

        val sut = ExpenseClientImpl(expensesApiMessagingBridgeConfig)

        // execute & assert
        shouldThrowExactly<RuntimeException> {
            sut.delete(expenseId = expenseId)
        }.message shouldContain "status = 500"
    }

    test("支出作成エンドポイントの応答がタイムアウトより遅い場合、例外を投げる") {
        // setup
        val expensesApiMessagingBridgeConfig = ExpensesApiMessagingBridgeConfig(
            datasourceUrl = "test",
            datasourceUser = "test",
            datasourcePassword = "test",
            expensesApiBaseUrl = wireMockServer.baseUrl(),
            discordBotToken = "test",
            discordChannelId = "test",
            kafkaBootstrapServer = "test",
            consumerAutoOffsetReset = "test",
            expensesApiRequestTimeout = 500.milliseconds,
        )

        wireMockServer.stubFor(
            post(urlPathEqualTo("/expense"))
                .willReturn(
                    aResponse()
                        .withStatus(201)
                        .withFixedDelay(2.seconds.inWholeMilliseconds.toInt())
                        .withHeader(HttpHeaders.CONTENT_TYPE, "application/json")
                        .withBody("{\"expenseId\":\"01K5EZVS4SQ695EMPX61GM7KHW\",\"expenseEventId\":\"01KD27JEZQQY88RG18034YZHBV\"}"),
                ),
        )

        val expense = Expense(
            amount = 1000,
            category = "FOOD",
            payer = "YUKI",
            date = LocalDate(year = 2026, month = 1, day = 1),
            memo = "memo",
        )

        val sut = ExpenseClientImpl(expensesApiMessagingBridgeConfig)

        // execute & assert
        shouldThrowExactly<HttpRequestTimeoutException> {
            sut.create(expense = expense, idempotencyKey = IdempotencyKey(value = Uuid.parse(uuidString = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa")))
        }
    }
})
