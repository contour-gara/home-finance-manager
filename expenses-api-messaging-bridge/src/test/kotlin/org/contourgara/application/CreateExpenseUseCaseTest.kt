package org.contourgara.application

import dev.kord.common.entity.Snowflake
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.throwables.shouldThrowExactly
import io.kotest.core.extensions.install
import io.kotest.core.spec.style.FunSpec
import io.kotest.extensions.testcontainers.TestContainerSpecExtension
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.datetime.LocalDate
import org.assertj.db.api.Assertions.assertThat
import org.assertj.db.type.AssertDbConnection
import org.assertj.db.type.AssertDbConnectionFactory
import org.contourgara.domain.Expense
import org.contourgara.domain.ExpenseClient
import org.contourgara.domain.ExpenseEventId
import org.contourgara.domain.ExpenseId
import org.contourgara.domain.ExpenseIdRepository
import org.contourgara.domain.IdempotencyKey
import org.contourgara.domain.MessageClient
import org.contourgara.domain.MessageId
import org.contourgara.domain.MessageNotFoundException
import org.contourgara.domain.UnrecoverableException
import org.contourgara.infrastructure.DbTestHelper
import org.contourgara.infrastructure.ExpenseIdRepositoryImpl
import org.contourgara.infrastructure.ProcessedMessageIdRepositoryImpl
import org.testcontainers.mysql.MySQLContainer
import ulid.ULID
import java.sql.SQLException
import kotlin.uuid.Uuid

class CreateExpenseUseCaseTest : FunSpec({
    lateinit var assertDbConnection: AssertDbConnection

    val mysql = install(ext = TestContainerSpecExtension(container = MySQLContainer("mysql:8.0.43-oraclelinux9")))
        .apply { startupAttempts = 1 }

    val messageId = MessageId(value = Snowflake(value = 1478034413110427842))
    val idempotencyKey = IdempotencyKey(value = Uuid.parse(uuidString = "2c1e8bfa-dedb-3064-a6df-82dbfadeeb33"))
    val expenseId = ExpenseId(value = ULID.parseULID(ulidString = "01K4MXEKC0PMTJ8FA055N4SH79"))
    val expenseEventId = ExpenseEventId(value = ULID.parseULID(ulidString = "01KD27JEZQQY88RG18034YZHBV"))
    val expense = Expense(
        amount = 1000,
        payer = "DIRECT_DEBIT",
        category = "RENT",
        date = LocalDate(year = 2026, month = 1, day = 1),
        memo = "test",
    )
    val param = CreateExpenseParam(
        messageId = 1478034413110427842uL,
        amount = 1000,
        payer = "DIRECT_DEBIT",
        category = "RENT",
        date = LocalDate(year = 2026, month = 1, day = 1),
        memo = "test",
    )

    beforeSpec {
        DbTestHelper.migrateAndConnect(mysql)
        assertDbConnection = AssertDbConnectionFactory.of(mysql.jdbcUrl, mysql.username, mysql.password).create()
    }

    beforeTest {
        DbTestHelper.deleteAllData(mysql.jdbcUrl, mysql.username, mysql.password)
    }

    test("支出を作成し、支出 ID とメッセージ ID の対応を保存して返信する") {
        // setup
        val expenseClient = mockk<ExpenseClient>()
        coEvery { expenseClient.create(expense = expense, idempotencyKey = idempotencyKey) } returns Pair(first = expenseId, second = expenseEventId)
        val messageClient = mockk<MessageClient>(relaxUnitFun = true)

        val sut = CreateExpenseUseCase(
            processedMessageIdRepository = ProcessedMessageIdRepositoryImpl,
            expenseClient = expenseClient,
            expenseIdRepository = ExpenseIdRepositoryImpl,
            messageClient = messageClient,
        )

        // execute
        sut.execute(param = param)

        // assert
        assertThat(assertDbConnection.table("expense_id").build())
            .hasNumberOfRows(1)
            .row(0)
            .value("expense_id").isEqualTo("01K4MXEKC0PMTJ8FA055N4SH79")
            .value("message_id").isEqualTo("1478034413110427842")
        coVerify(exactly = 1) {
            messageClient.replySuccessCreateExpense(messageId = messageId, expenseId = expenseId, expenseEventId = expenseEventId)
        }
    }

    test("対応の保存で DB エラーが起きた場合、支出を二重に作成しない") {
        // setup
        val expenseClient = mockk<ExpenseClient>()
        coEvery { expenseClient.create(expense = expense, idempotencyKey = idempotencyKey) } returns Pair(first = expenseId, second = expenseEventId)
        val expenseIdRepository = mockk<ExpenseIdRepository>()
        every { expenseIdRepository.save(expenseId = expenseId, messageId = messageId) } throws SQLException("test")

        val sut = CreateExpenseUseCase(
            processedMessageIdRepository = ProcessedMessageIdRepositoryImpl,
            expenseClient = expenseClient,
            expenseIdRepository = expenseIdRepository,
            messageClient = mockk<MessageClient>(),
        )

        // execute
        shouldThrow<SQLException> { sut.execute(param = param) }

        // assert
        coVerify(exactly = 1) { expenseClient.create(expense = expense, idempotencyKey = idempotencyKey) }
        assertThat(assertDbConnection.table("processed_message_id").build())
            .hasNumberOfRows(1)
            .row(0)
            .value("message_id").isEqualTo("1478034413110427842")
    }

    test("返信に失敗した場合も、支出を取り消さず、支出 ID とメッセージ ID の対応を残す") {
        // setup
        val expenseClient = mockk<ExpenseClient>()
        coEvery { expenseClient.create(expense = expense, idempotencyKey = idempotencyKey) } returns Pair(first = expenseId, second = expenseEventId)
        val messageClient = mockk<MessageClient>()
        coEvery {
            messageClient.replySuccessCreateExpense(messageId = messageId, expenseId = expenseId, expenseEventId = expenseEventId)
        } throws RuntimeException("test")

        val sut = CreateExpenseUseCase(
            processedMessageIdRepository = ProcessedMessageIdRepositoryImpl,
            expenseClient = expenseClient,
            expenseIdRepository = ExpenseIdRepositoryImpl,
            messageClient = messageClient,
        )

        // execute
        shouldThrow<RuntimeException> { sut.execute(param = param) }

        // assert
        coVerify(exactly = 0) { expenseClient.delete(expenseId = expenseId) }
        assertThat(assertDbConnection.table("expense_id").build())
            .hasNumberOfRows(1)
            .row(0)
            .value("expense_id").isEqualTo("01K4MXEKC0PMTJ8FA055N4SH79")
            .value("message_id").isEqualTo("1478034413110427842")
    }

    test("元のメッセージが消えていて返信できない場合、支出を削除し、取り消したことを投稿する") {
        // setup
        val expenseClient = mockk<ExpenseClient>()
        coEvery { expenseClient.create(expense = expense, idempotencyKey = idempotencyKey) } returns Pair(first = expenseId, second = expenseEventId)
        coEvery { expenseClient.delete(expenseId = expenseId) } returns ExpenseEventId(value = ULID.parseULID(ulidString = "01KD27JEZQQY88RG18034YZHBW"))
        val messageClient = mockk<MessageClient>()
        coEvery {
            messageClient.replySuccessCreateExpense(messageId = messageId, expenseId = expenseId, expenseEventId = expenseEventId)
        } throws MessageNotFoundException(message = "test")
        coEvery { messageClient.postCanceledCreateExpense(expenseId = expenseId, expense = expense) } returns Unit

        val sut = CreateExpenseUseCase(
            processedMessageIdRepository = ProcessedMessageIdRepositoryImpl,
            expenseClient = expenseClient,
            expenseIdRepository = ExpenseIdRepositoryImpl,
            messageClient = messageClient,
        )

        // execute
        sut.execute(param = param)

        // assert
        coVerify { expenseClient.delete(expenseId = expenseId) }
        coVerify { messageClient.postCanceledCreateExpense(expenseId = expenseId, expense = expense) }
    }

    test("支出の作成に失敗したメッセージをもう一度処理した場合、同じ冪等キーで支出を作成し、対応を保存して返信する") {
        // setup
        val expenseClient = mockk<ExpenseClient>()
        coEvery { expenseClient.create(expense = expense, idempotencyKey = idempotencyKey) } throws
            RuntimeException("test") andThen
            Pair(first = expenseId, second = expenseEventId)
        val messageClient = mockk<MessageClient>(relaxUnitFun = true)

        val sut = CreateExpenseUseCase(
            processedMessageIdRepository = ProcessedMessageIdRepositoryImpl,
            expenseClient = expenseClient,
            expenseIdRepository = ExpenseIdRepositoryImpl,
            messageClient = messageClient,
        )
        shouldThrow<RuntimeException> { sut.execute(param = param) }

        // execute
        sut.execute(param = param)

        // assert
        assertThat(assertDbConnection.table("expense_id").build())
            .hasNumberOfRows(1)
            .row(0)
            .value("expense_id").isEqualTo("01K4MXEKC0PMTJ8FA055N4SH79")
            .value("message_id").isEqualTo("1478034413110427842")
        coVerify {
            messageClient.replySuccessCreateExpense(messageId = messageId, expenseId = expenseId, expenseEventId = expenseEventId)
        }
    }

    test("返信に失敗したメッセージをもう一度処理した場合、エラーにならず、支出 ID とメッセージ ID の対応は 1 件のままになる") {
        // setup
        val expenseClient = mockk<ExpenseClient>()
        coEvery { expenseClient.create(expense = expense, idempotencyKey = idempotencyKey) } returns Pair(first = expenseId, second = expenseEventId)
        val messageClient = mockk<MessageClient>()
        coEvery {
            messageClient.replySuccessCreateExpense(messageId = messageId, expenseId = expenseId, expenseEventId = expenseEventId)
        } throws RuntimeException("test") andThen Unit

        val sut = CreateExpenseUseCase(
            processedMessageIdRepository = ProcessedMessageIdRepositoryImpl,
            expenseClient = expenseClient,
            expenseIdRepository = ExpenseIdRepositoryImpl,
            messageClient = messageClient,
        )
        shouldThrow<RuntimeException> { sut.execute(param = param) }

        // execute
        sut.execute(param = param)

        // assert
        assertThat(assertDbConnection.table("expense_id").build())
            .hasNumberOfRows(1)
            .row(0)
            .value("expense_id").isEqualTo("01K4MXEKC0PMTJ8FA055N4SH79")
            .value("message_id").isEqualTo("1478034413110427842")
    }

    test("支出の作成が何度やっても直らない失敗の場合、理由を返信して正常に終わる") {
        // setup
        val expenseClient = mockk<ExpenseClient>()
        coEvery { expenseClient.create(expense = expense, idempotencyKey = idempotencyKey) } throws UnrecoverableException(message = "test")
        val messageClient = mockk<MessageClient>()
        coEvery { messageClient.replyFailureCreateExpense(messageId = messageId, reason = "test") } returns Unit

        val sut = CreateExpenseUseCase(
            processedMessageIdRepository = ProcessedMessageIdRepositoryImpl,
            expenseClient = expenseClient,
            expenseIdRepository = ExpenseIdRepositoryImpl,
            messageClient = messageClient,
        )

        // execute
        sut.execute(param = param)

        // assert
        assertThat(assertDbConnection.table("expense_id").build()).hasNumberOfRows(0)
        coVerify { messageClient.replyFailureCreateExpense(messageId = messageId, reason = "test") }
    }

    test("支出の作成がそれ以外の失敗の場合、返信せずに例外を投げる") {
        // setup
        val expenseClient = mockk<ExpenseClient>()
        coEvery { expenseClient.create(expense = expense, idempotencyKey = idempotencyKey) } throws RuntimeException("test")

        val sut = CreateExpenseUseCase(
            processedMessageIdRepository = ProcessedMessageIdRepositoryImpl,
            expenseClient = expenseClient,
            expenseIdRepository = ExpenseIdRepositoryImpl,
            messageClient = mockk<MessageClient>(),
        )

        // execute & assert
        shouldThrowExactly<RuntimeException> { sut.execute(param = param) }.message shouldBe "test"
    }
})
