package org.contourgara.eventlistener

import io.kotest.core.spec.style.FunSpec
import io.kotest.koin.KoinExtension
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockkClass
import io.mockk.runs
import org.contourgara.DiscordBotConfig
import org.contourgara.DiscordBotModule
import org.contourgara.domain.BillId
import org.contourgara.domain.EventSendClient
import org.contourgara.eventlistener.DeleteBillFeature.pushDeleteBillButton
import org.contourgara.module
import org.koin.test.KoinTest
import org.koin.test.mock.declareMock
import ulid.ULID

class DeleteBillFeatureTest : KoinTest, FunSpec() {
    init {
        extensions(
            KoinExtension(DiscordBotModule().module()) {
                mockkClass(type = it)
            },
        )

        context("請求の削除のボタンを押した場合") {
            val fields = mapOf("請求 ID" to "01K4MXEKC0PMTWA8FA055N4SH1", "請求登録メッセージ ID" to "70")
            val billId = BillId(ULID.parseULID("01K4MXEKC0PMTWA8FA055N4SH1"))

            test("依頼を送れたら、受け付けたことを表示する") {
                // setup
                declareMock<DiscordBotConfig> {
                    every { channelId } returns FakeDiscord.CHANNEL_ID
                }
                val discord = FakeDiscord(fields = fields, buttonId = "delete-bill-button")
                declareMock<EventSendClient> {
                    coEvery { deleteBill(billId = billId) } just runs
                }

                // execute
                discord.pushButton().pushDeleteBillButton()

                // assert
                discord.display shouldBe Display(
                    content = "https://discord.com/channels/889318150615744523/40/70 の請求の削除を受け付けたっピ 結果は後で知らせるっピ",
                    fields = fields,
                    enabledComponents = emptySet(),
                )
            }

            test("依頼を送り終えるまで、処理中と表示し、ボタンを押せない") {
                // setup
                declareMock<DiscordBotConfig> {
                    every { channelId } returns FakeDiscord.CHANNEL_ID
                }
                val discord = FakeDiscord(fields = fields, buttonId = "delete-bill-button")
                lateinit var displayWhileSending: Display
                declareMock<EventSendClient> {
                    coEvery { deleteBill(billId = billId) } coAnswers { displayWhileSending = discord.display }
                }

                // execute
                discord.pushButton().pushDeleteBillButton()

                // assert
                displayWhileSending shouldBe Display(content = "請求の削除を処理中っピ", fields = fields, enabledComponents = emptySet())
            }

            test("依頼を送れなかったら、失敗したことを表示し、もう一度ボタンを押せる") {
                // setup
                declareMock<DiscordBotConfig> {
                    every { channelId } returns FakeDiscord.CHANNEL_ID
                }
                val discord = FakeDiscord(fields = fields, buttonId = "delete-bill-button")
                declareMock<EventSendClient> {
                    coEvery { deleteBill(billId = billId) } throws RuntimeException("Bad Request")
                }

                // execute
                discord.pushButton().pushDeleteBillButton()

                // assert
                discord.display shouldBe Display(
                    content = "請求の削除の依頼を送れなかったっピ もう一度ボタンを押してっピ",
                    fields = fields,
                    enabledComponents = setOf("delete-bill-button"),
                )
            }
        }
    }
}
