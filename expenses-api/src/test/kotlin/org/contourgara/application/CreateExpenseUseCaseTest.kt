package org.contourgara.application

import arrow.core.Either
import io.kotest.assertions.throwables.shouldThrowExactly
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.datetime.LocalDate
import org.contourgara.domain.Amount
import org.contourgara.domain.Category
import org.contourgara.domain.EventCategory
import org.contourgara.domain.Expense
import org.contourgara.domain.ExpenseEvent
import org.contourgara.domain.ExpenseEventId
import org.contourgara.domain.ExpenseId
import org.contourgara.domain.Expenses
import org.contourgara.domain.IdempotencyKey
import org.contourgara.domain.IdempotencyKeyReusedException
import org.contourgara.domain.Memo
import org.contourgara.domain.Month
import org.contourgara.domain.Payer
import org.contourgara.domain.ValidatedDate
import org.contourgara.domain.ValidationException
import org.contourgara.domain.Year
import org.contourgara.domain.infrastructure.ExpenseEventRepository
import org.contourgara.domain.infrastructure.ExpenseRepository
import org.contourgara.domain.infrastructure.ExpensesRepository
import org.contourgara.domain.infrastructure.IdClient
import org.contourgara.domain.infrastructure.IdempotencyKeyRepository
import org.jetbrains.exposed.v1.jdbc.Database
import ulid.ULID
import java.sql.SQLException
import kotlin.uuid.Uuid

class CreateExpenseUseCaseTest : FunSpec({
    beforeSpec {
        Database.connect(
            url = "jdbc:h2:mem:test;DB_CLOSE_DELAY=-1",
            driver = "org.h2.Driver",
            user = "sa",
            password = "",
        )
    }

    test("支出作成メソッドが、支出とイベントを保存し、支出に該当する合計支出が存在しなかった場合は合計支出を作成して保存し、支出 ID とイベント ID を返す") {
        // setup
        val param = CreateExpenseParam(
            amount = 1000,
            payer = "DIRECT_DEBIT",
            category = "RENT",
            date = LocalDate(year = 2026, month = 1, day = 1),
            memo = "test",
        )

        val expenseId = ExpenseId(ULID.parseULID("01K4MXEKC0PMTJ8FA055N4SH79"))
        val expenseEventId = ExpenseEventId(ULID.parseULID("01KD27JEZQQY88RG18034YZHBV"))

        val expense = Expense(
            expenseId = expenseId,
            amount = Amount(value = 1000),
            payer = Payer.DIRECT_DEBIT,
            category = Category.RENT,
            date = ValidatedDate(value = LocalDate(year = 2026, month = 1, day = 1)),
            memo = Memo(value = "test"),
        )

        val expenseEvent = ExpenseEvent(
            expenseEventId = expenseEventId,
            expenseId = expenseId,
            eventCategory = EventCategory.CREATE,
        )

        val expenses = Expenses(
            lastEventId = expenseEventId,
            year = Year._2026,
            month = Month.JANUARY,
            payer = Payer.DIRECT_DEBIT,
            category = Category.RENT,
            amount = Amount(value = 1000),
        )

        val expenseRepository = mockk<ExpenseRepository>()
        every { expenseRepository.create(expense) } returns expense

        val idClient = mockk<IdClient>()
        coEvery { idClient.nextExpensesId() } returns expenseId
        coEvery { idClient.nextExpensesEventId() } returns expenseEventId

        val expenseEventRepository = mockk<ExpenseEventRepository>()
        every { expenseEventRepository.save(expenseEvent) } returns expenseEvent

        val expensesRepository = mockk<ExpensesRepository>()
        every { expensesRepository.findLatestExpenses(expense.date.year, expense.date.month, expense.payer, expense.category) } returns null
        every { expensesRepository.save(expenses) } returns expenses

        val sut = CreateExpenseUseCase(
            expenseRepository = expenseRepository,
            idClient = idClient,
            expenseEventRepository = expenseEventRepository,
            expensesRepository = expensesRepository,
            idempotencyKeyRepository = mockk<IdempotencyKeyRepository>(),
        )

        // execute
        val actual = sut.execute(param)

        // assert
        val expected = CreateExpenseDto(
            expenseId = expenseId.value,
            expenseEventId = expenseEventId.value,
        )
        actual shouldBe expected

        verify(exactly = 1) { expenseEventRepository.save(expenseEvent) }
        verify(exactly = 1) { expensesRepository.save(expenses) }
    }

    test("支出作成メソッドが、支出とイベントを保存し、その支出に該当する合計支出が存在した場合は合計支出を更新して保存し、支出 ID とイベント ID を返す") {
        // setup
        val param = CreateExpenseParam(
            amount = 1000,
            payer = "DIRECT_DEBIT",
            category = "RENT",
            date = LocalDate(year = 2026, month = 1, day = 1),
            memo = "test",
        )

        val expenseId = ExpenseId(ULID.parseULID("01K4MXEKC0PMTJ8FA055N4SH79"))
        val expenseEventId = ExpenseEventId(ULID.parseULID("01KD27JEZQQY88RG18034YZHBV"))

        val expense = Expense(
            expenseId = expenseId,
            amount = Amount(value = 1000),
            payer = Payer.DIRECT_DEBIT,
            category = Category.RENT,
            date = ValidatedDate(value = LocalDate(year = 2026, month = 1, day = 1)),
            memo = Memo(value = "test"),
        )

        val expenseEvent = ExpenseEvent(
            expenseEventId = expenseEventId,
            expenseId = expenseId,
            eventCategory = EventCategory.CREATE,
        )

        val oldExpenses = Expenses(
            lastEventId = ExpenseEventId(ULID.parseULID("01K4MXEKC0PMTJ8FA055N4SH78")),
            year = Year._2026,
            month = Month.JANUARY,
            payer = Payer.DIRECT_DEBIT,
            category = Category.RENT,
            amount = Amount(value = 500),
        )

        val newExpenses = Expenses(
            lastEventId = expenseEventId,
            year = Year._2026,
            month = Month.JANUARY,
            payer = Payer.DIRECT_DEBIT,
            category = Category.RENT,
            amount = Amount(value = 1500),
        )

        val expenseRepository = mockk<ExpenseRepository>()
        every { expenseRepository.create(expense) } returns expense

        val idClient = mockk<IdClient>()
        coEvery { idClient.nextExpensesId() } returns expenseId
        coEvery { idClient.nextExpensesEventId() } returns expenseEventId

        val expenseEventRepository = mockk<ExpenseEventRepository>()
        every { expenseEventRepository.save(expenseEvent) } returns expenseEvent

        val expensesRepository = mockk<ExpensesRepository>()
        every { expensesRepository.findLatestExpenses(expense.date.year, expense.date.month, expense.payer, expense.category) } returns oldExpenses
        every { expensesRepository.save(newExpenses) } returns newExpenses

        val sut = CreateExpenseUseCase(
            expenseRepository = expenseRepository,
            idClient = idClient,
            expenseEventRepository = expenseEventRepository,
            expensesRepository = expensesRepository,
            idempotencyKeyRepository = mockk<IdempotencyKeyRepository>(),
        )

        // execute
        val actual = sut.execute(param)

        // assert
        val expected = CreateExpenseDto(
            expenseId = expenseId.value,
            expenseEventId = expenseEventId.value,
        )
        actual shouldBe expected

        verify(exactly = 1) { expenseEventRepository.save(expenseEvent) }
        verify(exactly = 1) { expensesRepository.save(newExpenses) }
    }

    context("冪等キーがある場合") {
        val param = CreateExpenseParam(
            amount = 1000,
            payer = "DIRECT_DEBIT",
            category = "RENT",
            date = LocalDate(year = 2026, month = 1, day = 1),
            memo = "test",
            idempotencyKey = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
        )

        val idempotencyKey = IdempotencyKey(value = Uuid.parse(uuidString = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"))
        val expenseId = ExpenseId(ULID.parseULID("01K4MXEKC0PMTJ8FA055N4SH79"))
        val expenseEventId = ExpenseEventId(ULID.parseULID("01KD27JEZQQY88RG18034YZHBV"))

        val expense = Expense(
            expenseId = expenseId,
            amount = Amount(value = 1000),
            payer = Payer.DIRECT_DEBIT,
            category = Category.RENT,
            date = ValidatedDate(value = LocalDate(year = 2026, month = 1, day = 1)),
            memo = Memo(value = "test"),
        )

        val expenseEvent = ExpenseEvent(
            expenseEventId = expenseEventId,
            expenseId = expenseId,
            eventCategory = EventCategory.CREATE,
        )

        val expenses = Expenses(
            lastEventId = expenseEventId,
            year = Year._2026,
            month = Month.JANUARY,
            payer = Payer.DIRECT_DEBIT,
            category = Category.RENT,
            amount = Amount(value = 1000),
        )

        test("支出作成メソッドが、初めての冪等キーの場合は支出を作成し、冪等キーと支出 ID の対応を保存する") {
            // setup
            val expenseRepository = mockk<ExpenseRepository>()
            every { expenseRepository.create(expense) } returns expense

            val idClient = mockk<IdClient>()
            coEvery { idClient.nextExpensesId() } returns expenseId
            coEvery { idClient.nextExpensesEventId() } returns expenseEventId

            val expenseEventRepository = mockk<ExpenseEventRepository>()
            every { expenseEventRepository.save(expenseEvent) } returns expenseEvent

            val expensesRepository = mockk<ExpensesRepository>()
            every { expensesRepository.findLatestExpenses(expense.date.year, expense.date.month, expense.payer, expense.category) } returns null
            every { expensesRepository.save(expenses) } returns expenses

            val idempotencyKeyRepository = mockk<IdempotencyKeyRepository>()
            every { idempotencyKeyRepository.findExpenseId(idempotencyKey = idempotencyKey) } returns null
            every { idempotencyKeyRepository.save(idempotencyKey = idempotencyKey, expenseId = expenseId) } returns Unit

            val sut = CreateExpenseUseCase(
                expenseRepository = expenseRepository,
                idClient = idClient,
                expenseEventRepository = expenseEventRepository,
                expensesRepository = expensesRepository,
                idempotencyKeyRepository = idempotencyKeyRepository,
            )

            // execute
            val actual = sut.execute(param)

            // assert
            val expected = CreateExpenseDto(
                expenseId = expenseId.value,
                expenseEventId = expenseEventId.value,
            )
            actual shouldBe expected

            verify(exactly = 1) { expenseRepository.create(expense) }
            verify(exactly = 1) { idempotencyKeyRepository.save(idempotencyKey = idempotencyKey, expenseId = expenseId) }
        }

        test("支出作成メソッドが、保存済みの冪等キーで内容が同じ場合は支出を作成せず、最初の支出 ID とイベント ID を返す") {
            // setup
            val expenseRepository = mockk<ExpenseRepository>()
            every { expenseRepository.findById(expenseId = expenseId) } returns expense

            val idClient = mockk<IdClient>()
            coEvery { idClient.nextExpensesId() } returns ExpenseId(ULID.parseULID("01K4MXEKC0PMTJ8FA055N4SH80"))
            coEvery { idClient.nextExpensesEventId() } returns ExpenseEventId(ULID.parseULID("01KD27JEZQQY88RG18034YZHBW"))

            val expenseEventRepository = mockk<ExpenseEventRepository>()
            every { expenseEventRepository.findCreateEvent(expenseId = expenseId) } returns Either.Right(value = expenseEvent)

            val idempotencyKeyRepository = mockk<IdempotencyKeyRepository>()
            every { idempotencyKeyRepository.findExpenseId(idempotencyKey = idempotencyKey) } returns expenseId

            val sut = CreateExpenseUseCase(
                expenseRepository = expenseRepository,
                idClient = idClient,
                expenseEventRepository = expenseEventRepository,
                expensesRepository = mockk<ExpensesRepository>(),
                idempotencyKeyRepository = idempotencyKeyRepository,
            )

            // execute
            val actual = sut.execute(param)

            // assert
            val expected = CreateExpenseDto(
                expenseId = expenseId.value,
                expenseEventId = expenseEventId.value,
            )
            actual shouldBe expected
        }

        test("支出作成メソッドが、保存済みの冪等キーで内容が違う場合は例外を投げる") {
            // setup
            val expenseRepository = mockk<ExpenseRepository>()
            every { expenseRepository.findById(expenseId = expenseId) } returns expense.copy(amount = Amount(value = 500))

            val idClient = mockk<IdClient>()
            coEvery { idClient.nextExpensesId() } returns ExpenseId(ULID.parseULID("01K4MXEKC0PMTJ8FA055N4SH80"))
            coEvery { idClient.nextExpensesEventId() } returns expenseEventId

            val idempotencyKeyRepository = mockk<IdempotencyKeyRepository>()
            every { idempotencyKeyRepository.findExpenseId(idempotencyKey = idempotencyKey) } returns expenseId

            val sut = CreateExpenseUseCase(
                expenseRepository = expenseRepository,
                idClient = idClient,
                expenseEventRepository = mockk<ExpenseEventRepository>(),
                expensesRepository = mockk<ExpensesRepository>(),
                idempotencyKeyRepository = idempotencyKeyRepository,
            )

            // execute & assert
            shouldThrowExactly<IdempotencyKeyReusedException> {
                sut.execute(param)
            }.errors shouldBe listOf("The idempotency key was already used for a different request.: idempotencyKey = aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa")
        }

        test("支出作成メソッドが、冪等キーが不正な場合は支出を作成せず、例外を投げる") {
            // setup
            val idClient = mockk<IdClient>()
            coEvery { idClient.nextExpensesId() } returns expenseId
            coEvery { idClient.nextExpensesEventId() } returns expenseEventId

            val sut = CreateExpenseUseCase(
                expenseRepository = mockk<ExpenseRepository>(),
                idClient = idClient,
                expenseEventRepository = mockk<ExpenseEventRepository>(),
                expensesRepository = mockk<ExpensesRepository>(),
                idempotencyKeyRepository = mockk<IdempotencyKeyRepository>(),
            )

            // execute & assert
            shouldThrowExactly<ValidationException> {
                sut.execute(param.copy(idempotencyKey = ""))
            }.errors shouldBe listOf("value is not a valid UUID format.: idempotencyKey = ")
        }

        test("支出作成メソッドが、同じ冪等キーのリクエストが先に保存されていた場合は、先に保存された支出 ID とイベント ID を返す") {
            // setup
            val savedExpenseId = ExpenseId(ULID.parseULID("01K4MXEKC0PMTJ8FA055N4SH78"))
            val savedExpenseEventId = ExpenseEventId(ULID.parseULID("01KD27JEZQQY88RG18034YZHBT"))

            val expenseRepository = mockk<ExpenseRepository>()
            every { expenseRepository.create(expense) } returns expense
            every { expenseRepository.findById(expenseId = savedExpenseId) } returns expense.copy(expenseId = savedExpenseId)

            val idClient = mockk<IdClient>()
            coEvery { idClient.nextExpensesId() } returns expenseId
            coEvery { idClient.nextExpensesEventId() } returns expenseEventId

            val expenseEventRepository = mockk<ExpenseEventRepository>()
            every { expenseEventRepository.save(expenseEvent) } returns expenseEvent
            every { expenseEventRepository.findCreateEvent(expenseId = savedExpenseId) } returns
                Either.Right(value = ExpenseEvent(expenseEventId = savedExpenseEventId, expenseId = savedExpenseId, eventCategory = EventCategory.CREATE))

            val expensesRepository = mockk<ExpensesRepository>()
            every { expensesRepository.findLatestExpenses(expense.date.year, expense.date.month, expense.payer, expense.category) } returns null
            every { expensesRepository.save(expenses) } returns expenses

            val idempotencyKeyRepository = mockk<IdempotencyKeyRepository>()
            every { idempotencyKeyRepository.findExpenseId(idempotencyKey = idempotencyKey) } returnsMany listOf(
                null,
                savedExpenseId,
            )
            every { idempotencyKeyRepository.save(idempotencyKey = idempotencyKey, expenseId = expenseId) } throws SQLException("Duplicate entry")

            val sut = CreateExpenseUseCase(
                expenseRepository = expenseRepository,
                idClient = idClient,
                expenseEventRepository = expenseEventRepository,
                expensesRepository = expensesRepository,
                idempotencyKeyRepository = idempotencyKeyRepository,
            )

            // execute
            val actual = sut.execute(param)

            // assert
            val expected = CreateExpenseDto(
                expenseId = savedExpenseId.value,
                expenseEventId = savedExpenseEventId.value,
            )
            actual shouldBe expected
        }
    }
})
