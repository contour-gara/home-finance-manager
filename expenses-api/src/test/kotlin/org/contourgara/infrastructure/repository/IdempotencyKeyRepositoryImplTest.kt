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
import org.contourgara.domain.EventCategory
import org.contourgara.domain.ExpenseEvent
import org.contourgara.domain.ExpenseEventId
import org.contourgara.domain.ExpenseId
import org.contourgara.domain.IdempotencyKey
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.testcontainers.mysql.MySQLContainer
import ulid.ULID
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

    test("冪等キー保存メソッドが、冪等キーと支出イベント ID の対応を保存する") {
        // setup
        dbSetup(
            to = DriverManagerDestination(mysql.jdbcUrl, mysql.username, mysql.password),
        ) {
            insertInto("expense_event_id") {
                columns("expense_event_id")
                values("01KD27JEZQQY88RG18034YZHBV")
            }
        }
            .launch()

        // execute
        transaction {
            sut.save(
                idempotencyKey = IdempotencyKey(value = Uuid.parse(uuidString = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa")),
                expenseEventId = ExpenseEventId(value = ULID.parseULID(ulidString = "01KD27JEZQQY88RG18034YZHBV")),
            )
        }

        // assert
        assertThat(assertDbConnection.table("idempotency_key").build())
            .hasNumberOfRows(1)
            .row(0)
            .value("idempotency_key").isEqualTo("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa")
            .value("expense_event_id").isEqualTo("01KD27JEZQQY88RG18034YZHBV")
    }

    test("保存済みの冪等キーをもう一度保存する場合、例外を投げる") {
        // setup
        dbSetup(
            to = DriverManagerDestination(mysql.jdbcUrl, mysql.username, mysql.password),
        ) {
            insertInto("expense_event_id") {
                columns("expense_event_id")
                values("01KD27JEZQQY88RG18034YZHBV")
                values("01KDHVD5XTTR9XR4ZAFSSETGXS")
            }
            insertInto("idempotency_key") {
                columns("idempotency_key", "expense_event_id")
                values("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa", "01KD27JEZQQY88RG18034YZHBV")
            }
        }
            .launch()

        // execute & assert
        shouldThrow<SQLException> {
            transaction {
                sut.save(
                    idempotencyKey = IdempotencyKey(value = Uuid.parse(uuidString = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa")),
                    expenseEventId = ExpenseEventId(value = ULID.parseULID(ulidString = "01KDHVD5XTTR9XR4ZAFSSETGXS")),
                )
            }
        }
        assertThat(assertDbConnection.table("idempotency_key").build())
            .hasNumberOfRows(1)
            .row(0)
            .value("idempotency_key").isEqualTo("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa")
            .value("expense_event_id").isEqualTo("01KD27JEZQQY88RG18034YZHBV")
    }

    context("冪等キー検索") {
        test("該当する冪等キーが存在しない場合、null を返す") {
            // execute
            val actual = transaction { sut.findExpenseEvent(idempotencyKey = IdempotencyKey(value = Uuid.parse(uuidString = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"))) }

            // assert
            actual shouldBe null
        }

        test("該当する冪等キーが存在する場合、支出が削除済みでも作成時の支出イベントを返す") {
            // setup
            dbSetup(
                to = DriverManagerDestination(mysql.jdbcUrl, mysql.username, mysql.password),
            ) {
                insertInto("expense_id") {
                    columns("expense_id")
                    values("01K4MXEKC0PMTJ8FA055N4SH79")
                }
                insertInto("expense_event_id") {
                    columns("expense_event_id")
                    values("01KD27JEZQQY88RG18034YZHBV")
                    values("01KDHVD5XTTR9XR4ZAFSSETGXS")
                }
                insertInto("expense_event") {
                    columns("expense_event_id", "expense_id")
                    values("01KD27JEZQQY88RG18034YZHBV", "01K4MXEKC0PMTJ8FA055N4SH79")
                    values("01KDHVD5XTTR9XR4ZAFSSETGXS", "01K4MXEKC0PMTJ8FA055N4SH79")
                }
                insertInto("expense_event_category") {
                    columns("expense_event_id", "event_category")
                    values("01KD27JEZQQY88RG18034YZHBV", "CREATE")
                    values("01KDHVD5XTTR9XR4ZAFSSETGXS", "DELETE")
                }
                insertInto("idempotency_key") {
                    columns("idempotency_key", "expense_event_id")
                    values("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa", "01KD27JEZQQY88RG18034YZHBV")
                }
            }
                .launch()

            // execute
            val actual = transaction { sut.findExpenseEvent(idempotencyKey = IdempotencyKey(value = Uuid.parse(uuidString = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"))) }

            // assert
            val expected = ExpenseEvent(
                expenseEventId = ExpenseEventId(value = ULID.parseULID(ulidString = "01KD27JEZQQY88RG18034YZHBV")),
                expenseId = ExpenseId(value = "01K4MXEKC0PMTJ8FA055N4SH79"),
                eventCategory = EventCategory.CREATE,
            )
            actual shouldBe expected
        }
    }
})
