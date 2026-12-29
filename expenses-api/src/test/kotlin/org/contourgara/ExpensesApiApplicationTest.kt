package org.contourgara

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock
import com.github.tomakehurst.wiremock.client.WireMock.ok
import com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo
import com.github.tomakehurst.wiremock.core.WireMockConfiguration.options
import com.github.tomakehurst.wiremock.stubbing.Scenario
import io.kotest.assertions.ktor.client.shouldHaveStatus
import io.kotest.core.extensions.install
import io.kotest.core.spec.style.FunSpec
import io.kotest.extensions.testcontainers.TestContainerSpecExtension
import io.kotest.extensions.wiremock.ListenerMode
import io.kotest.extensions.wiremock.WireMockListener
import io.kotest.matchers.shouldBe
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.server.config.MapApplicationConfig
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.assertj.db.api.Assertions.assertThat
import org.assertj.db.type.AssertDbConnection
import org.assertj.db.type.AssertDbConnectionFactory
import org.contourgara.infrastructure.repository.DbTestHelper
import org.testcontainers.mysql.MySQLContainer

class ExpensesApiApplicationTest : FunSpec({
    lateinit var assertDbConnection: AssertDbConnection

    val mysql = install(ext = TestContainerSpecExtension(container = MySQLContainer("mysql:8.0.43-oraclelinux9")))
        .apply { startupAttempts = 1 }

    val wireMockServer = WireMockServer(options().dynamicPort())

    extensions(
        WireMockListener(wireMockServer, ListenerMode.PER_SPEC),
    )

    beforeSpec {
        DbTestHelper.migrateAndConnect(mysql)
        assertDbConnection = AssertDbConnectionFactory.of(mysql.jdbcUrl, mysql.username, mysql.password).create()
    }

    beforeTest {
        DbTestHelper.deleteAllData(mysql.jdbcUrl, mysql.username, mysql.password)
        wireMockServer.resetAll()
        wireMockServer
            .stubFor(
                WireMock
                    .get(urlPathEqualTo("/next-ulid"))
                    .inScenario("ulid")
                    .whenScenarioStateIs(Scenario.STARTED)
                    .willSetStateTo("next")
                    .willReturn(ok("01K4MXEKC0PMTJ8FA055N4SH79")),
            )
        wireMockServer
            .stubFor(
                WireMock
                    .get(urlPathEqualTo("/next-ulid"))
                    .inScenario("ulid")
                    .whenScenarioStateIs("next")
                    .willReturn(ok("01KD27JEZQQY88RG18034YZHBV")),
            )
    }

    test("health エンドポイントにアクセスすると、'Expenses API is running!' が取得できる") {
        testApplication {
            // setup
            application {
                module()
            }

            environment {
                config = MapApplicationConfig(
                    "application.datasource.url" to mysql.jdbcUrl,
                    "application.datasource.username" to mysql.username,
                    "application.datasource.password" to mysql.password,
                    "application.ulid-sequencer.base-url" to wireMockServer.baseUrl(),
                )
            }

            // execute
            val actual = client.get("/health")

            // assert
            actual shouldHaveStatus 200
            actual.bodyAsText() shouldBe "Expenses API is running!"
        }
    }

    test("支出登録で、支出情報を受け取り、支出 ID と支出イベント ID を返す") {
        testApplication {
            // setup
            application {
                module()
            }

            environment {
                config = MapApplicationConfig(
                    "application.datasource.url" to mysql.jdbcUrl,
                    "application.datasource.username" to mysql.username,
                    "application.datasource.password" to mysql.password,
                    "application.ulid-sequencer.base-url" to wireMockServer.baseUrl(),
                )
            }

            // execute
            val actual = client.post("/expense") {
                contentType(ContentType.Application.Json)
                setBody(
                    """
                    {
                      "amount": 1000,
                      "payer":"DIRECT_DEBIT",
                      "category":"RENT",
                      "date":"2026-01-01",
                      "memo":"test"
                    }
                    """.trimIndent(),
                )
            }

            // assert
            actual shouldHaveStatus 201
            actual.bodyAsText() shouldBe "{\"expenseId\":\"01K4MXEKC0PMTJ8FA055N4SH79\",\"expenseEventId\":\"01KD27JEZQQY88RG18034YZHBV\"}"
        }
    }

    fun ApplicationTestBuilder.configureExpensesApi() {
        application {
            module()
        }

        environment {
            config = MapApplicationConfig(
                "application.datasource.url" to mysql.jdbcUrl,
                "application.datasource.username" to mysql.username,
                "application.datasource.password" to mysql.password,
                "application.ulid-sequencer.base-url" to wireMockServer.baseUrl(),
            )
        }
    }

    suspend fun ApplicationTestBuilder.createExpense(): HttpResponse =
        client.post("/expense") {
            contentType(ContentType.Application.Json)
            header("Idempotency-Key", "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa")
            setBody(
                """
                {
                  "amount": 1000,
                  "payer":"DIRECT_DEBIT",
                  "category":"RENT",
                  "date":"2026-01-01",
                  "memo":"test"
                }
                """.trimIndent(),
            )
        }

    fun stubSequentialUlid() {
        wireMockServer.stubFor(
            WireMock
                .get(urlPathEqualTo("/next-ulid"))
                .willReturn(
                    ok("01K4MXEKC0{{now format='epoch'}}{{randomValue length=3 type='NUMERIC'}}")
                        .withTransformers("response-template")
                        .withFixedDelay(300),
                ),
        )
    }

    context("支出登録で、同じ冪等キーのリクエストが複数来た場合") {
        fun assertCreatedOnce() {
            assertThat(assertDbConnection.table("expense_id").build()).hasNumberOfRows(1)
            assertThat(assertDbConnection.table("expenses_amount").build())
                .hasNumberOfRows(1)
                .row(0)
                .value("amount").isEqualTo(1000)
        }

        beforeTest {
            stubSequentialUlid()
        }

        test("順番に 2 件来ると、同じ応答を返し、支出を 1 件だけ登録する") {
            testApplication {
                // setup
                configureExpensesApi()

                // execute
                val (first, second) = List(size = 2) { createExpense() }

                // assert
                first shouldHaveStatus 201
                second shouldHaveStatus 201
                second.bodyAsText() shouldBe first.bodyAsText()
                assertCreatedOnce()
            }
        }

        test("同時に 2 件来ると、同じ応答を返し、支出を 1 件だけ登録する") {
            testApplication {
                // setup
                configureExpensesApi()

                // execute
                val (first, second) = coroutineScope {
                    List(size = 2) { async { createExpense() } }.awaitAll()
                }

                // assert
                first shouldHaveStatus 201
                second shouldHaveStatus 201
                second.bodyAsText() shouldBe first.bodyAsText()
                assertCreatedOnce()
            }
        }
    }

    test("支出削除で、同じ支出のリクエストが同時に 2 件来た場合、同じ応答を返し、1 回だけ削除する") {
        testApplication {
            // setup
            stubSequentialUlid()
            configureExpensesApi()
            createExpense() shouldHaveStatus 201
            val expenseId = assertDbConnection.table("expense_id").build().getRow(0).getColumnValue("expense_id").value

            // execute
            val (first, second) = coroutineScope {
                List(size = 2) { async { client.delete("/expense/$expenseId") } }.awaitAll()
            }

            // assert
            first shouldHaveStatus 200
            second shouldHaveStatus 200
            second.bodyAsText() shouldBe first.bodyAsText()
            assertThat(assertDbConnection.request("SELECT * FROM expense_event_category WHERE event_category = 'DELETE'").build()).hasNumberOfRows(1)
            assertThat(assertDbConnection.request("SELECT * FROM expenses_amount ORDER BY last_event_id DESC").build())
                .hasNumberOfRows(2)
                .row(0)
                .value("amount").isEqualTo(0)
        }
    }
})
