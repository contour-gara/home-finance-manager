package org.contourgara.presentation

import io.kotest.assertions.ktor.client.shouldHaveStatus
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.request.delete
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.testing.testApplication
import io.mockk.every
import io.mockk.mockk
import org.contourgara.application.CreateExpenseUseCase
import org.contourgara.application.DeleteExpenseUseCase
import org.contourgara.domain.ExpenseAlreadyDeletedException
import org.contourgara.domain.ExpenseNotFoundException
import org.contourgara.domain.IdempotencyKeyReusedException
import org.contourgara.domain.ValidationException

class GlobalExceptionHandlerTest : FunSpec({
    test("リクエストのフィールド不足で BadRequestException が発生した場合、ステータス 400 と適切なエラーレスポンスが返却される") {
        testApplication {
            // setup
            val createExpenseUseCase = mockk<CreateExpenseUseCase>()
            val deleteExpenseUseCase = mockk<DeleteExpenseUseCase>()

            application {
                install(plugin = ContentNegotiation) {
                    json()
                }
                configureExpenseRouting(createExpenseUseCase = createExpenseUseCase, deleteExpenseUseCase = deleteExpenseUseCase)
                configureGlobalExceptionHandler()
            }

            // execute
            val actual = client.post("/expense") {
                contentType(ContentType.Application.Json)
                setBody(
                    """
                    {
                      "amount": 1000,
                      "payer":"DIRECT_DEBIT",
                      "category":"RENT"
                    }
                    """.trimIndent(),
                )
            }

            // assert
            actual shouldHaveStatus 400
            actual.bodyAsText() shouldBe
                """{"type":"kotlinx.serialization.MissingFieldException","title":"Missing Field Error","errors":[{"detail":"Missing required field: date"},{"detail":"Missing required field: memo"}]}"""
        }
    }

    test("SerializationException が発生した場合、ステータス 400 と適切なエラーレスポンスが返却される") {
        testApplication {
            // setup
            val createExpenseUseCase = mockk<CreateExpenseUseCase>()
            val deleteExpenseUseCase = mockk<DeleteExpenseUseCase>()

            application {
                install(plugin = ContentNegotiation) {
                    json()
                }
                configureExpenseRouting(createExpenseUseCase = createExpenseUseCase, deleteExpenseUseCase = deleteExpenseUseCase)
                configureGlobalExceptionHandler()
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
                      "memo":"test",
                      "test":"test
                    }
                    """.trimIndent(),
                )
            }

            // assert
            actual shouldHaveStatus 400
            actual.bodyAsText() shouldBe
                """{"type":"kotlinx.serialization.json.JsonDecodingException","title":"Serialization Error","errors":[{"detail":"Unexpected JSON token at offset 110: Encountered an unknown key 'test' at path: $\nUse 'ignoreUnknownKeys = true' in 'Json {}' builder or '@JsonIgnoreUnknownKeys' annotation to ignore unknown keys.\nJSON input: {\n  \"amount\": 1000,\n  \"payer\":\"DIRECT_DEBIT\",\n  \"category\":\"RENT\",\n  \"date\":\"2026-01-01\",\n  \"memo\":\"test\",\n  \"test\":\"test\n}"}]}"""
        }
    }

    test("ValidationException が発生した場合、ステータス 400 と適切なエラーレスポンスが返却される") {
        testApplication {
            // setup
            val deleteExpenseUseCase = mockk<DeleteExpenseUseCase>()
            val createExpenseUseCase = mockk<CreateExpenseUseCase>()
            every { createExpenseUseCase.execute(any()) } throws
                ValidationException(
                    title = "test",
                    errors = listOf("test"),
                )

            application {
                install(plugin = ContentNegotiation) {
                    json()
                }
                configureExpenseRouting(createExpenseUseCase = createExpenseUseCase, deleteExpenseUseCase = deleteExpenseUseCase)
                configureGlobalExceptionHandler()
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
            actual shouldHaveStatus 400
            actual.bodyAsText() shouldBe
                """{"type":"org.contourgara.domain.ValidationException","title":"test","errors":[{"detail":"test"}]}"""
        }
    }

    test("ExpenseNotFoundException が発生した場合、ステータス 404 と適切なエラーレスポンスが返却される") {
        testApplication {
            // setup
            val deleteExpenseUseCase = mockk<DeleteExpenseUseCase>()
            every { deleteExpenseUseCase.execute(expenseId = "01K4MXEKC0PMTJ8FA055N4SH79") } throws ExpenseNotFoundException(title = "test", errors = listOf("test"))
            val createExpenseUseCase = mockk<CreateExpenseUseCase>()

            application {
                install(plugin = ContentNegotiation) {
                    json()
                }
                configureExpenseRouting(createExpenseUseCase = createExpenseUseCase, deleteExpenseUseCase = deleteExpenseUseCase)
                configureGlobalExceptionHandler()
            }

            // execute
            val actual = client.delete("/expense/01K4MXEKC0PMTJ8FA055N4SH79")

            // assert
            actual shouldHaveStatus 404
            actual.bodyAsText() shouldBe
                """{"type":"org.contourgara.domain.ExpenseNotFoundException","title":"test","errors":[{"detail":"test"}]}"""
        }
    }

    test("ExpenseAlreadyDeletedException が発生した場合、ステータス 400 と適切なエラーレスポンスが返却される") {
        testApplication {
            // setup
            val deleteExpenseUseCase = mockk<DeleteExpenseUseCase>()
            every { deleteExpenseUseCase.execute(expenseId = "01K4MXEKC0PMTJ8FA055N4SH79") } throws ExpenseAlreadyDeletedException(title = "test", errors = listOf("test"))
            val createExpenseUseCase = mockk<CreateExpenseUseCase>()

            application {
                install(plugin = ContentNegotiation) {
                    json()
                }
                configureExpenseRouting(createExpenseUseCase = createExpenseUseCase, deleteExpenseUseCase = deleteExpenseUseCase)
                configureGlobalExceptionHandler()
            }

            // execute
            val actual = client.delete("/expense/01K4MXEKC0PMTJ8FA055N4SH79")

            // assert
            actual shouldHaveStatus 400
            actual.bodyAsText() shouldBe
                """{"type":"org.contourgara.domain.ExpenseAlreadyDeletedException","title":"test","errors":[{"detail":"test"}]}"""
        }
    }

    test("IdempotencyKeyReusedException が発生した場合、ステータス 422 と適切なエラーレスポンスが返却される") {
        testApplication {
            // setup
            val deleteExpenseUseCase = mockk<DeleteExpenseUseCase>()
            val createExpenseUseCase = mockk<CreateExpenseUseCase>()
            every { createExpenseUseCase.execute(any()) } throws IdempotencyKeyReusedException(title = "test", errors = listOf("test"))

            application {
                install(plugin = ContentNegotiation) {
                    json()
                }
                configureExpenseRouting(createExpenseUseCase = createExpenseUseCase, deleteExpenseUseCase = deleteExpenseUseCase)
                configureGlobalExceptionHandler()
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
            actual shouldHaveStatus 422
            actual.bodyAsText() shouldBe
                """{"type":"org.contourgara.domain.IdempotencyKeyReusedException","title":"test","errors":[{"detail":"test"}]}"""
        }
    }

    test("RuntimeException が発生した場合、ステータス 500 と適切なエラーレスポンスが返却される") {
        testApplication {
            // setup
            val deleteExpenseUseCase = mockk<DeleteExpenseUseCase>()
            val createExpenseUseCase = mockk<CreateExpenseUseCase>()
            every { createExpenseUseCase.execute(any()) } throws RuntimeException("test")

            application {
                install(plugin = ContentNegotiation) {
                    json()
                }
                configureExpenseRouting(createExpenseUseCase = createExpenseUseCase, deleteExpenseUseCase = deleteExpenseUseCase)
                configureGlobalExceptionHandler()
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
            actual shouldHaveStatus 500
            actual.bodyAsText() shouldBe
                """{"type":"java.lang.RuntimeException","title":"An unexpected error occurred","errors":[{"detail":"test"}]}"""
        }
    }
})
