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
import org.contourgara.domain.EventSendClient
import org.contourgara.eventlistener.ShowBalanceFeature.requestShowBalance
import org.contourgara.module
import org.koin.test.KoinTest
import org.koin.test.mock.declareMock
import org.contourgara.domain.User as DomainUser

class ShowBalanceFeatureTest : KoinTest, FunSpec() {
    init {
        extensions(
            KoinExtension(DiscordBotModule().module()) {
                mockkClass(type = it)
            },
        )

        context("残高を問い合わせるコマンドを実行した場合") {
            test("請求者になれない利用者なら、理由を表示する") {
                // setup
                declareMock<DiscordBotConfig> {
                    every { channelId } returns FakeDiscord.CHANNEL_ID
                }
                val discord = FakeDiscord(userId = 60)

                // execute
                discord.executeCommand().requestShowBalance()

                // assert
                discord.display shouldBe Display(
                    content = "リクエストが失敗したっピ",
                    fields = mapOf("lender" to "請求者は gara か yuki でないとならない: undefined"),
                    enabledComponents = emptySet(),
                    isError = true,
                )
            }

            test("依頼を送り終えるまで、考え中と表示する") {
                // setup
                declareMock<DiscordBotConfig> {
                    every { channelId } returns FakeDiscord.CHANNEL_ID
                }
                val discord = FakeDiscord(userId = User.GARA.id)
                lateinit var displayWhileSending: Display
                declareMock<EventSendClient> {
                    coEvery { showBalance(lender = DomainUser.GARA, borrower = DomainUser.YUKI) } coAnswers { displayWhileSending = discord.display }
                }

                // execute
                discord.executeCommand().requestShowBalance()

                // assert
                displayWhileSending shouldBe FakeDiscord.THINKING
            }

            test("依頼を送れたら、受け付けたことを表示する") {
                // setup
                declareMock<DiscordBotConfig> {
                    every { channelId } returns FakeDiscord.CHANNEL_ID
                }
                val discord = FakeDiscord(userId = User.GARA.id)
                declareMock<EventSendClient> {
                    coEvery { showBalance(lender = DomainUser.GARA, borrower = DomainUser.YUKI) } just runs
                }

                // execute
                discord.executeCommand().requestShowBalance()

                // assert
                discord.display shouldBe Display(content = "残高の問い合わせを受け付けたっピ 結果は後で知らせるっピ", fields = emptyMap(), enabledComponents = emptySet())
            }

            test("依頼を送れなかったら、失敗したことを表示する") {
                // setup
                declareMock<DiscordBotConfig> {
                    every { channelId } returns FakeDiscord.CHANNEL_ID
                }
                val discord = FakeDiscord(userId = User.GARA.id)
                declareMock<EventSendClient> {
                    coEvery { showBalance(lender = DomainUser.GARA, borrower = DomainUser.YUKI) } throws RuntimeException("Bad Request")
                }

                // execute
                discord.executeCommand().requestShowBalance()

                // assert
                discord.display shouldBe Display(content = "残高の問い合わせの依頼を送れなかったっピ もう一度コマンドを実行してっピ", fields = emptyMap(), enabledComponents = emptySet())
            }
        }
    }
}
