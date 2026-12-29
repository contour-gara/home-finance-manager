package org.contourgara.application

import com.ninja_squad.dbsetup.destination.DriverManagerDestination
import com.ninja_squad.dbsetup_kotlin.dbSetup
import dev.kord.common.entity.Snowflake
import io.kotest.core.extensions.install
import io.kotest.core.spec.style.FunSpec
import io.kotest.extensions.testcontainers.TestContainerSpecExtension
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.contourgara.domain.ExpenseClient
import org.contourgara.domain.ExpenseEventId
import org.contourgara.domain.ExpenseId
import org.contourgara.domain.MessageClient
import org.contourgara.domain.MessageId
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
        createMessageId = "1478034413110427842",
        deleteMessageId = "1478034413110427843",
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
        every { expenseClient.delete(expenseId = expenseId) } returns expenseEventId
        val messageClient = mockk<MessageClient>(relaxUnitFun = true)

        val sut = DeleteExpenseUseCase(
            expenseIdRepository = ExpenseIdRepositoryImpl,
            expenseClient = expenseClient,
            messageClient = messageClient,
        )

        // execute
        sut.execute(param = param)

        // assert
        verify {
            messageClient.replySuccessDeleteExpense(messageId = deleteMessageId, expenseId = expenseId, expenseEventId = expenseEventId)
        }
    }

    test("返信の間に DB 接続が切れた場合も、1 回だけ返信する") {
        // setup
        val expenseClient = mockk<ExpenseClient>()
        every { expenseClient.delete(expenseId = expenseId) } returns expenseEventId
        val messageClient = mockk<MessageClient>()
        every {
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
        verify(exactly = 1) {
            messageClient.replySuccessDeleteExpense(messageId = deleteMessageId, expenseId = expenseId, expenseEventId = expenseEventId)
        }
    }
})
