package org.contourgara.infrastructure

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logger
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.request.delete
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import org.contourgara.ExpensesApiMessagingBridgeConfig
import org.contourgara.domain.Expense
import org.contourgara.domain.ExpenseClient
import org.contourgara.domain.ExpenseEventId
import org.contourgara.domain.ExpenseId
import org.contourgara.domain.IdempotencyKey
import org.contourgara.domain.UnrecoverableException
import org.slf4j.LoggerFactory
import ulid.ULID

class ExpenseClientImpl(
    private val expensesApiMessagingBridgeConfig: ExpensesApiMessagingBridgeConfig,
) : ExpenseClient {
    private val httpClient: HttpClient by lazy {
        HttpClient(engineFactory = CIO) {
            engine {
                requestTimeout = expensesApiMessagingBridgeConfig.expensesApiRequestTimeout.inWholeMilliseconds
            }
            install(plugin = Logging) {
                logger = object : Logger {
                    override fun log(message: String) {
                        LoggerFactory.getLogger(HttpClient::class.java).debug(message)
                    }
                }
                level = LogLevel.ALL
            }
            install(plugin = ContentNegotiation) {
                json()
            }
            defaultRequest {
                url(urlString = expensesApiMessagingBridgeConfig.expensesApiBaseUrl)
                header(HttpHeaders.ContentType, ContentType.Application.Json)
            }
        }
    }

    override fun create(expense: Expense, idempotencyKey: IdempotencyKey): Pair<ExpenseId, ExpenseEventId> =
        runBlocking {
            httpClient
                .post(urlString = "/expense") {
                    contentType(type = ContentType.Application.Json)
                    header(key = "Idempotency-Key", value = idempotencyKey.value.toString())
                    setBody(body = CreateExpenseRequest.from(expense = expense))
                }
                .also {
                    if (it.status in setOf(HttpStatusCode.BadRequest, HttpStatusCode.UnprocessableEntity)) throw it.toUnrecoverableException()
                    if (!it.status.isSuccess()) throw RuntimeException("The expense API returned an unexpected HTTP status.: status = ${it.status}")
                }
                .body<CreateExpenseResponse>()
                .let {
                    Pair(
                        first = ExpenseId(value = ULID.parseULID(ulidString = it.expenseId)),
                        second = ExpenseEventId(value = ULID.parseULID(ulidString = it.expenseEventId)),
                    )
                }
        }

    override fun delete(expenseId: ExpenseId): ExpenseEventId =
        runBlocking {
            httpClient
                .delete(urlString = "/expense/${expenseId.value}")
                .also {
                    if (it.status in setOf(HttpStatusCode.BadRequest, HttpStatusCode.NotFound)) throw it.toUnrecoverableException()
                    if (!it.status.isSuccess()) throw RuntimeException("The expense API returned an unexpected HTTP status.: status = ${it.status}")
                }
                .body<DeleteExpenseResponse>()
                .let {
                    ExpenseEventId(value = ULID.parseULID(ulidString = it.expenseEventId))
                }
        }

    private suspend fun HttpResponse.toUnrecoverableException(): UnrecoverableException =
        UnrecoverableException(message = body<ErrorResponse>().errors.joinToString(separator = "\n") { it.detail })
}

@Serializable
data class CreateExpenseRequest(
    val amount: Int,
    val category: String,
    val payer: String,
    val date: LocalDate,
    val memo: String,
) {
    companion object {
        fun from(expense: Expense): CreateExpenseRequest =
            CreateExpenseRequest(
                amount = expense.amount,
                category = expense.category,
                payer = expense.payer,
                date = expense.date,
                memo = expense.memo,
            )
    }
}

@Serializable
data class CreateExpenseResponse(
    val expenseId: String,
    val expenseEventId: String,
)

@Serializable
data class DeleteExpenseResponse(
    val expenseEventId: String,
)

@Serializable
data class ErrorResponse(
    val type: String,
    val title: String,
    val errors: List<ErrorDetail>,
)

@Serializable
data class ErrorDetail(
    val detail: String,
)
