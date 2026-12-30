package org.contourgara.application

import com.ninja_squad.dbsetup.destination.DriverManagerDestination
import com.ninja_squad.dbsetup_kotlin.dbSetup
import dev.kord.common.entity.Snowflake
import io.kotest.assertions.throwables.shouldThrowExactly
import io.kotest.core.extensions.install
import io.kotest.core.spec.style.FunSpec
import io.kotest.extensions.testcontainers.TestContainerSpecExtension
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import org.contourgara.domain.ExpenseClient
import org.contourgara.domain.ExpenseEventId
import org.contourgara.domain.ExpenseId
import org.contourgara.domain.MessageClient
import org.contourgara.domain.MessageId
import org.contourgara.domain.UnrecoverableException
import org.contourgara.infrastructure.DbTestHelper
import org.contourgara.infrastructure.ExpenseIdRepositoryImpl
import org.testcontainers.mysql.MySQLContainer
import ulid.ULID

class DeleteExpenseUseCaseTest : FunSpec({
    val mysql = install(ext = TestContainerSpecExtension(container = MySQLContainer("mysql:8.0.43-oraclelinux9")))
        .apply { startupAttempts = 1 }

    val deleteMessageId = MessageId(value = Snowflake(value = 1478034413110427843))
    val expenseId = ExpenseId(value = ULID.parseULID(ulidString = "01K4MXEKC0PMTJ8FA055N4SH79"))
    val expenseEventId = ExpenseEventId(value = ULID.parseULID(ulidString = "01KD27JEZQQY88RG18034YZHBV"))
    val param = DeleteExpenseParam(
        createMessageId = 1478034413110427842uL,
        deleteMessageId = 1478034413110427843uL,
    )

    beforeSpec {
        DbTestHelper.migrateAndConnect(mysql)
    }

    beforeTest {
        DbTestHelper.deleteAllData(mysql.jdbcUrl, mysql.username, mysql.password)
        dbSetup(
            to = DriverManagerDestination(mysql.jdbcUrl, mysql.username, mysql.password),
        ) {
            insertInto("processed_message_id") {
                columns("message_id")
                values("1478034413110427842")
            }
            insertInto("expense_id") {
                columns("expense_id", "message_id")
                values("01K4MXEKC0PMTJ8FA055N4SH79", "1478034413110427842")
            }
        }
            .launch()
    }

    test("支出を削除し、削除メッセージに返信する") {
        // setup
        val expenseClient = mockk<ExpenseClient>()
        coEvery { expenseClient.delete(expenseId = expenseId) } returns expenseEventId
        val messageClient = mockk<MessageClient>(relaxUnitFun = true)

        val sut = DeleteExpenseUseCase(
            expenseIdRepository = ExpenseIdRepositoryImpl,
            expenseClient = expenseClient,
            messageClient = messageClient,
        )

        // execute
        sut.execute(param = param)

        // assert
        coVerify {
            messageClient.replySuccessDeleteExpense(messageId = deleteMessageId, expenseId = expenseId, expenseEventId = expenseEventId)
        }
    }

    test("返信の間に DB 接続が切れた場合も、1 回だけ返信する") {
        // setup
        val expenseClient = mockk<ExpenseClient>()
        coEvery { expenseClient.delete(expenseId = expenseId) } returns expenseEventId
        val messageClient = mockk<MessageClient>()
        coEvery {
            messageClient.replySuccessDeleteExpense(messageId = deleteMessageId, expenseId = expenseId, expenseEventId = expenseEventId)
        } answers { DbTestHelper.killAllConnections(mysql.jdbcUrl, mysql.username, mysql.password) } andThen Unit

        val sut = DeleteExpenseUseCase(
            expenseIdRepository = ExpenseIdRepositoryImpl,
            expenseClient = expenseClient,
            messageClient = messageClient,
        )

        // execute
        sut.execute(param = param)

        // assert
        coVerify(exactly = 1) {
            messageClient.replySuccessDeleteExpense(messageId = deleteMessageId, expenseId = expenseId, expenseEventId = expenseEventId)
        }
    }

    test("支出の削除が何度やっても直らない失敗の場合、理由を削除メッセージに返信して正常に終わる") {
        // setup
        val expenseClient = mockk<ExpenseClient>()
        coEvery { expenseClient.delete(expenseId = expenseId) } throws UnrecoverableException(message = "test")
        val messageClient = mockk<MessageClient>()
        coEvery { messageClient.replyFailureDeleteExpense(messageId = deleteMessageId, reason = "test") } returns Unit

        val sut = DeleteExpenseUseCase(
            expenseIdRepository = ExpenseIdRepositoryImpl,
            expenseClient = expenseClient,
            messageClient = messageClient,
        )

        // execute
        sut.execute(param = param)

        // assert
        coVerify { messageClient.replyFailureDeleteExpense(messageId = deleteMessageId, reason = "test") }
    }

    test("メッセージ ID に紐づいた支出 ID がない場合、支出を削除せず、理由を削除メッセージに返信して正常に終わる") {
        // setup
        val messageClient = mockk<MessageClient>(relaxUnitFun = true)

        val sut = DeleteExpenseUseCase(
            expenseIdRepository = ExpenseIdRepositoryImpl,
            expenseClient = mockk<ExpenseClient>(),
            messageClient = messageClient,
        )

        // execute
        sut.execute(param = param.copy(createMessageId = 1478034413110427844uL))

        // assert
        coVerify {
            messageClient.replyFailureDeleteExpense(
                messageId = deleteMessageId,
                reason = "The expense ID for the given message was not found.: messageId = 1478034413110427844",
            )
        }
    }

    test("支出の削除がそれ以外の失敗の場合、返信せずに例外を投げる") {
        // setup
        val expenseClient = mockk<ExpenseClient>()
        coEvery { expenseClient.delete(expenseId = expenseId) } throws RuntimeException("test")

        val sut = DeleteExpenseUseCase(
            expenseIdRepository = ExpenseIdRepositoryImpl,
            expenseClient = expenseClient,
            messageClient = mockk<MessageClient>(),
        )

        // execute & assert
        shouldThrowExactly<RuntimeException> { sut.execute(param = param) }.message shouldBe "test"
    }
})
