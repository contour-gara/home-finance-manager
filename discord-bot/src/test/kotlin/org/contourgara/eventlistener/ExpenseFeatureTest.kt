package org.contourgara.eventlistener

import dev.kord.common.entity.Snowflake
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import kotlinx.datetime.LocalDate
import org.contourgara.DiscordBotConfig
import org.contourgara.DiscordBotModule
import org.contourgara.domain.EventSendClient
import org.contourgara.domain.Expense
import org.contourgara.eventlistener.ExpenseFeature.submitCreateExpense
import org.contourgara.eventlistener.ExpenseFeature.submitDeleteExpense
import org.contourgara.module
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module

class ExpenseFeatureTest : FunSpec({
    val eventSendClient = mockk<EventSendClient>()

    beforeSpec {
        startKoin {
            modules(
                DiscordBotModule().module(),
                module {
                    single<EventSendClient> { eventSendClient }
                    single<DiscordBotConfig> { mockk { every { channelId } returns FakeDiscord.CHANNEL_ID } }
                },
            )
        }
    }

    beforeTest {
        clearMocks(eventSendClient)
    }

    afterSpec {
        stopKoin()
    }

    context("支出の登録のボタンを押した場合") {
        val fields = mapOf(
            "支出金額" to "1,000 円",
            "支払い者" to "GARA",
            "支出カテゴリー" to "FOOD",
            "日付" to "2026 年 4 月 18 日",
            "メモ" to "test",
        )
        val messageId = Snowflake(FakeDiscord.MESSAGE_ID)
        val expense = Expense(amount = 1000, category = "FOOD", payer = "GARA", localDate = LocalDate(year = 2026, month = 4, day = 18), memo = "test")

        test("存在しない日付なら、日付が不正であることを表示する") {
            // setup
            val discord = FakeDiscord(fields = fields + ("日付" to "2026 年 2 月 29 日"), buttonId = "submit-button")

            // execute
            discord.pushButton().submitCreateExpense()

            // assert
            discord.display shouldBe Display(
                content = "存在しない日付: 2026 年 2 月 29 日",
                fields = fields + ("日付" to "2026 年 2 月 29 日"),
                enabledComponents = setOf("submit-button"),
            )
        }

        test("依頼を送り終えるまで、処理中と表示し、ボタンを押せない") {
            // setup
            val discord = FakeDiscord(fields = fields, buttonId = "submit-button")
            lateinit var displayWhileSending: Display
            coEvery { eventSendClient.createExpense(messageId = messageId, expense = expense) } coAnswers { displayWhileSending = discord.display }

            // execute
            discord.pushButton().submitCreateExpense()

            // assert
            displayWhileSending shouldBe Display(content = "支出の登録を処理中っピ", fields = fields, enabledComponents = emptySet())
        }

        test("依頼を送れたら、受け付けたことを表示する") {
            // setup
            val discord = FakeDiscord(fields = fields, buttonId = "submit-button")
            coEvery { eventSendClient.createExpense(messageId = messageId, expense = expense) } just runs

            // execute
            discord.pushButton().submitCreateExpense()

            // assert
            discord.display shouldBe Display(
                content = "支出の登録を受け付けたっピ 結果は後で知らせるっピ",
                fields = fields,
                enabledComponents = emptySet(),
            )
        }

        test("依頼を送れなかったら、失敗したことを表示し、もう一度ボタンを押せる") {
            // setup
            val discord = FakeDiscord(fields = fields, buttonId = "submit-button")
            coEvery { eventSendClient.createExpense(messageId = messageId, expense = expense) } throws RuntimeException("Bad Request")

            // execute
            discord.pushButton().submitCreateExpense()

            // assert
            discord.display shouldBe Display(
                content = "支出の登録の依頼を送れなかったっピ もう一度ボタンを押してっピ",
                fields = fields,
                enabledComponents = setOf("submit-button"),
            )
        }
    }

    context("支出の削除のボタンを押した場合") {
        val fields = mapOf("支出作成メッセージ ID" to "70")
        val createMessageId = Snowflake(value = 70)
        val deleteMessageId = Snowflake(FakeDiscord.MESSAGE_ID)

        test("依頼を送り終えるまで、処理中と表示し、ボタンを押せない") {
            // setup
            val discord = FakeDiscord(fields = fields, buttonId = "delete-expense-button")
            lateinit var displayWhileSending: Display
            coEvery { eventSendClient.deleteExpense(createMessageId = createMessageId, deleteMessageId = deleteMessageId) } coAnswers { displayWhileSending = discord.display }

            // execute
            discord.pushButton().submitDeleteExpense()

            // assert
            displayWhileSending shouldBe Display(content = "支出の削除を処理中っピ", fields = fields, enabledComponents = emptySet())
        }

        test("依頼を送れたら、受け付けたことを表示する") {
            // setup
            val discord = FakeDiscord(fields = fields, buttonId = "delete-expense-button")
            coEvery { eventSendClient.deleteExpense(createMessageId = createMessageId, deleteMessageId = deleteMessageId) } just runs

            // execute
            discord.pushButton().submitDeleteExpense()

            // assert
            discord.display shouldBe Display(
                content = "https://discord.com/channels/889318150615744523/40/70 の支出の削除を受け付けたっピ 結果は後で知らせるっピ",
                fields = fields,
                enabledComponents = emptySet(),
            )
        }

        test("依頼を送れなかったら、失敗したことを表示し、もう一度ボタンを押せる") {
            // setup
            val discord = FakeDiscord(fields = fields, buttonId = "delete-expense-button")
            coEvery { eventSendClient.deleteExpense(createMessageId = createMessageId, deleteMessageId = deleteMessageId) } throws RuntimeException("Bad Request")

            // execute
            discord.pushButton().submitDeleteExpense()

            // assert
            discord.display shouldBe Display(
                content = "支出の削除の依頼を送れなかったっピ もう一度ボタンを押してっピ",
                fields = fields,
                enabledComponents = setOf("delete-expense-button"),
            )
        }
    }
})
