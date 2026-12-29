package org.contourgara.infrastructure.repository

import com.ninja_squad.dbsetup.destination.DriverManagerDestination
import com.ninja_squad.dbsetup_kotlin.dbSetup
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.extensions.install
import io.kotest.core.spec.style.FunSpec
import io.kotest.extensions.testcontainers.TestContainerSpecExtension
import io.kotest.matchers.shouldBe
import org.assertj.db.api.Assertions.assertThat
import org.assertj.db.type.AssertDbConnection
import org.assertj.db.type.AssertDbConnectionFactory
import org.contourgara.domain.ExpenseId
import org.contourgara.domain.IdempotencyKey
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.testcontainers.mysql.MySQLContainer
import java.sql.SQLException
import kotlin.uuid.Uuid

class IdempotencyKeyRepositoryImplTest : FunSpec({
    lateinit var assertDbConnection: AssertDbConnection

    val mysql = install(ext = TestContainerSpecExtension(container = MySQLContainer("mysql:8.0.43-oraclelinux9")))
        .apply { startupAttempts = 1 }

    val sut = IdempotencyKeyRepositoryImpl

    beforeSpec {
        DbTestHelper.migrateAndConnect(mysql)
        assertDbConnection = AssertDbConnectionFactory.of(mysql.jdbcUrl, mysql.username, mysql.password).create()
    }

    beforeTest {
        DbTestHelper.deleteAllData(mysql.jdbcUrl, mysql.username, mysql.password)
    }

    test("冪等キー保存メソッドが、冪等キーと支出 ID の対応を保存する") {
        // setup
        dbSetup(
            to = DriverManagerDestination(mysql.jdbcUrl, mysql.username, mysql.password),
        ) {
            insertInto("expense_id") {
                columns("expense_id")
                values("01K4MXEKC0PMTJ8FA055N4SH79")
            }
        }
            .launch()

        // execute
        transaction {
            sut.save(
                idempotencyKey = IdempotencyKey(value = Uuid.parse(uuidString = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa")),
                expenseId = ExpenseId(value = "01K4MXEKC0PMTJ8FA055N4SH79"),
            )
        }

        // assert
        assertThat(assertDbConnection.table("idempotency_key").build())
            .hasNumberOfRows(1)
            .row(0)
            .value("idempotency_key").isEqualTo("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa")
            .value("expense_id").isEqualTo("01K4MXEKC0PMTJ8FA055N4SH79")
    }

    test("保存済みの冪等キーをもう一度保存する場合、例外を投げる") {
        // setup
        dbSetup(
            to = DriverManagerDestination(mysql.jdbcUrl, mysql.username, mysql.password),
        ) {
            insertInto("expense_id") {
                columns("expense_id")
                values("01K4MXEKC0PMTJ8FA055N4SH79")
                values("01K4MXEKC0PMTJ8FA055N4SH80")
            }
            insertInto("idempotency_key") {
                columns("idempotency_key", "expense_id")
                values("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa", "01K4MXEKC0PMTJ8FA055N4SH79")
            }
        }
            .launch()

        // execute & assert
        shouldThrow<SQLException> {
            transaction {
                sut.save(
                    idempotencyKey = IdempotencyKey(value = Uuid.parse(uuidString = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa")),
                    expenseId = ExpenseId(value = "01K4MXEKC0PMTJ8FA055N4SH80"),
                )
            }
        }
        assertThat(assertDbConnection.table("idempotency_key").build())
            .hasNumberOfRows(1)
            .row(0)
            .value("idempotency_key").isEqualTo("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa")
            .value("expense_id").isEqualTo("01K4MXEKC0PMTJ8FA055N4SH79")
    }

    context("冪等キー検索") {
        test("該当する冪等キーが存在しない場合、null を返す") {
            // execute
            val actual = transaction { sut.findExpenseId(idempotencyKey = IdempotencyKey(value = Uuid.parse(uuidString = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"))) }

            // assert
            actual shouldBe null
        }

        test("該当する冪等キーが存在する場合、支出 ID を返す") {
            // setup
            dbSetup(
                to = DriverManagerDestination(mysql.jdbcUrl, mysql.username, mysql.password),
            ) {
                insertInto("expense_id") {
                    columns("expense_id")
                    values("01K4MXEKC0PMTJ8FA055N4SH79")
                }
                insertInto("idempotency_key") {
                    columns("idempotency_key", "expense_id")
                    values("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa", "01K4MXEKC0PMTJ8FA055N4SH79")
                }
            }
                .launch()

            // execute
            val actual = transaction { sut.findExpenseId(idempotencyKey = IdempotencyKey(value = Uuid.parse(uuidString = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"))) }

            // assert
            actual shouldBe ExpenseId(value = "01K4MXEKC0PMTJ8FA055N4SH79")
        }
    }
})
