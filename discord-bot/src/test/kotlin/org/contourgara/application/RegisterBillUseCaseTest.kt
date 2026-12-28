package org.contourgara.application

import io.kotest.core.spec.style.StringSpec
import io.kotest.koin.KoinExtension
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockkClass
import org.contourgara.DiscordBotModule
import org.contourgara.domain.Bill
import org.contourgara.domain.EventSendClient
import org.contourgara.domain.UlidGenerator
import org.contourgara.module
import org.koin.test.KoinTest
import org.koin.test.inject
import org.koin.test.mock.declareMock
import ulid.ULID

class RegisterBillUseCaseTest : KoinTest, StringSpec() {
    init {
        extensions(
            KoinExtension(DiscordBotModule().module()) {
                mockkClass(it, relaxed = true)
            },
        )

        "生成される ULID が 01K5EZVS4SQ695EMPX61GM7KHW の場合" {
            // setup
            val ulid = ULID.parseULID("01K5EZVS4SQ695EMPX61GM7KHW")

            declareMock<UlidGenerator> {
                coEvery { nextUlid() } returns ulid
            }

            val eventSendClient = declareMock<EventSendClient> {}

            val sut: RegisterBillUseCase by inject()

            val registerBillParam = RegisterBillParam(1, "yuki", "gara", "memo")

            // execute
            val actual = sut.execute(registerBillParam)

            // assert
            val expected = RegisterBillDto("01K5EZVS4SQ695EMPX61GM7KHW", 1, "yuki", "gara", "memo")
            coVerify(exactly = 1) {
                eventSendClient.registerBill(
                    Bill.of(ulid, 1, "yuki", "gara", "memo"),
                )
            }
            actual shouldBe expected
        }

        "生成される ULID が 01K5C11Z3TPPZ5H95MMTQV77RP の場合" {
            // setup
            val ulid = ULID.parseULID("01K5C11Z3TPPZ5H95MMTQV77RP")

            declareMock<UlidGenerator> {
                coEvery { nextUlid() } returns ulid
            }

            val eventSendClient = declareMock<EventSendClient> {}

            val sut: RegisterBillUseCase by inject()

            val registerBillParam = RegisterBillParam(1, "yuki", "gara", "memo")

            // execute
            val actual = sut.execute(registerBillParam)

            // assert
            val expected = RegisterBillDto("01K5C11Z3TPPZ5H95MMTQV77RP", 1, "yuki", "gara", "memo")
            coVerify(exactly = 1) {
                eventSendClient.registerBill(
                    Bill.of(ulid, 1, "yuki", "gara", "memo"),
                )
            }
            actual shouldBe expected
        }
    }
}
