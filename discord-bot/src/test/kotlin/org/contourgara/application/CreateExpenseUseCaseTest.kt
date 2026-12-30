package org.contourgara.application

import dev.kord.common.entity.Snowflake
import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.FunSpec
import io.kotest.koin.KoinExtension
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockkClass
import kotlinx.datetime.LocalDate
import org.contourgara.DiscordBotModule
import org.contourgara.domain.EventSendClient
import org.contourgara.domain.Expense
import org.contourgara.domain.NonExistentDateError
import org.contourgara.domain.SystemClock
import org.contourgara.module
import org.koin.test.KoinTest
import org.koin.test.inject
import org.koin.test.mock.declareMock
import kotlin.getValue

class CreateExpenseUseCaseTest : KoinTest, FunSpec() {
    init {
        extensions(
            KoinExtension(DiscordBotModule().module()) {
                mockkClass(type = it)
            },
        )

        test("支出を登録できる") {
            // setup
            declareMock<SystemClock> {
                every { today() } returns LocalDate(year = 2026, month = 4, day = 18)
            }

            val expense = Expense(
                amount = 1000,
                category = "FOOD",
                payer = "gara",
                localDate = LocalDate(year = 2026, month = 1, day = 1),
                memo = "test",
            )
            val messageId = Snowflake(value = 0)
            val eventSendClient = declareMock<EventSendClient> {
                coEvery { createExpense(messageId = messageId, expense = expense) } returns Unit
            }

            val createExpenseParam = CreateExpenseParam(
                messageId = Snowflake(value = 0),
                amount = 1000,
                category = "FOOD",
                payer = "gara",
                year = 2026,
                month = 1,
                day = 1,
                memo = "test",
            )

            val sut: CreateExpenseUseCase by inject()

            // execute
            val actual = sut.execute(createExpenseParam)

            // assert
            val expected = CreateExpenseDto(
                amount = 1000,
                category = "FOOD",
                payer = "gara",
                localDate = LocalDate(year = 2026, month = 1, day = 1),
                memo = "test",
            )
            actual shouldBeRight expected
            coVerify(exactly = 1) { eventSendClient.createExpense(messageId = messageId, expense = expense) }
        }

        test("日付が未入力の場合、提出日で登録する") {
            // setup
            declareMock<SystemClock> {
                every { today() } returns LocalDate(year = 2026, month = 4, day = 18)
            }

            val expense = Expense(
                amount = 1000,
                category = "FOOD",
                payer = "gara",
                localDate = LocalDate(year = 2026, month = 4, day = 18),
                memo = "test",
            )
            val messageId = Snowflake(value = 0)
            val eventSendClient = declareMock<EventSendClient> {
                coEvery { createExpense(messageId = messageId, expense = expense) } returns Unit
            }

            val createExpenseParam = CreateExpenseParam(
                messageId = Snowflake(value = 0),
                amount = 1000,
                category = "FOOD",
                payer = "gara",
                year = null,
                month = null,
                day = null,
                memo = "test",
            )

            val sut: CreateExpenseUseCase by inject()

            // execute
            val actual = sut.execute(createExpenseParam)

            // assert
            val expected = CreateExpenseDto(
                amount = 1000,
                category = "FOOD",
                payer = "gara",
                localDate = LocalDate(year = 2026, month = 4, day = 18),
                memo = "test",
            )
            actual shouldBeRight expected
            coVerify(exactly = 1) { eventSendClient.createExpense(messageId = messageId, expense = expense) }
        }

        test("日のみ入力の場合、提出日の年月と入力した日で登録する") {
            // setup
            declareMock<SystemClock> {
                every { today() } returns LocalDate(year = 2026, month = 4, day = 18)
            }

            val expense = Expense(
                amount = 1000,
                category = "FOOD",
                payer = "gara",
                localDate = LocalDate(year = 2026, month = 4, day = 11),
                memo = "test",
            )
            val messageId = Snowflake(value = 0)
            val eventSendClient = declareMock<EventSendClient> {
                coEvery { createExpense(messageId = messageId, expense = expense) } returns Unit
            }

            val createExpenseParam = CreateExpenseParam(
                messageId = Snowflake(value = 0),
                amount = 1000,
                category = "FOOD",
                payer = "gara",
                year = null,
                month = null,
                day = 11,
                memo = "test",
            )

            val sut: CreateExpenseUseCase by inject()

            // execute
            val actual = sut.execute(createExpenseParam)

            // assert
            val expected = CreateExpenseDto(
                amount = 1000,
                category = "FOOD",
                payer = "gara",
                localDate = LocalDate(year = 2026, month = 4, day = 11),
                memo = "test",
            )
            actual shouldBeRight expected
            coVerify(exactly = 1) { eventSendClient.createExpense(messageId = messageId, expense = expense) }
        }

        test("月日のみ入力の場合、提出日の年と入力した月日で登録する") {
            // setup
            declareMock<SystemClock> {
                every { today() } returns LocalDate(year = 2026, month = 4, day = 18)
            }

            val expense = Expense(
                amount = 1000,
                category = "FOOD",
                payer = "gara",
                localDate = LocalDate(year = 2026, month = 8, day = 3),
                memo = "test",
            )
            val messageId = Snowflake(value = 0)
            val eventSendClient = declareMock<EventSendClient> {
                coEvery { createExpense(messageId = messageId, expense = expense) } returns Unit
            }

            val createExpenseParam = CreateExpenseParam(
                messageId = Snowflake(value = 0),
                amount = 1000,
                category = "FOOD",
                payer = "gara",
                year = null,
                month = 8,
                day = 3,
                memo = "test",
            )

            val sut: CreateExpenseUseCase by inject()

            // execute
            val actual = sut.execute(createExpenseParam)

            // assert
            val expected = CreateExpenseDto(
                amount = 1000,
                category = "FOOD",
                payer = "gara",
                localDate = LocalDate(year = 2026, month = 8, day = 3),
                memo = "test",
            )
            actual shouldBeRight expected
            coVerify(exactly = 1) { eventSendClient.createExpense(messageId = messageId, expense = expense) }
        }

        test("存在しない日付の場合、エラーを返し、支出を登録しない") {
            // setup
            declareMock<SystemClock> {
                every { today() } returns LocalDate(year = 2026, month = 4, day = 18)
            }

            val eventSendClient = declareMock<EventSendClient> {}

            val createExpenseParam = CreateExpenseParam(
                messageId = Snowflake(value = 0),
                amount = 1000,
                category = "FOOD",
                payer = "gara",
                year = 2026,
                month = 2,
                day = 29,
                memo = "test",
            )

            val sut: CreateExpenseUseCase by inject()

            // execute
            val actual = sut.execute(createExpenseParam)

            // assert
            actual shouldBeLeft NonExistentDateError(year = 2026, month = 2, day = 29)
            coVerify(exactly = 0) { eventSendClient.createExpense(messageId = any(), expense = any()) }
        }
    }
}
