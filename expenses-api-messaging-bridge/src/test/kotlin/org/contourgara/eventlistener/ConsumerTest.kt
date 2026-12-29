package org.contourgara.eventlistener

import io.kotest.core.extensions.install
import io.kotest.core.spec.style.FunSpec
import io.kotest.extensions.testcontainers.TestContainerSpecExtension
import io.kotest.matchers.shouldBe
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.datetime.LocalDate
import org.apache.kafka.clients.producer.KafkaProducer
import org.apache.kafka.clients.producer.ProducerConfig
import org.apache.kafka.clients.producer.ProducerRecord
import org.apache.kafka.common.header.internals.RecordHeader
import org.apache.kafka.common.serialization.StringSerializer
import org.awaitility.kotlin.atMost
import org.awaitility.kotlin.await
import org.awaitility.kotlin.untilAsserted
import org.awaitility.kotlin.withPollDelay
import org.contourgara.ExpensesApiMessagingBridgeConfig
import org.contourgara.KafkaInitializer
import org.contourgara.application.CreateExpenseParam
import org.contourgara.application.CreateExpenseUseCase
import org.contourgara.application.DeleteExpenseParam
import org.contourgara.application.DeleteExpenseUseCase
import org.testcontainers.kafka.ConfluentKafkaContainer
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

class ConsumerTest : FunSpec({
    val confluentKafkaContainer = install(ext = TestContainerSpecExtension(container = ConfluentKafkaContainer("confluentinc/cp-kafka:8.0.1")))

    val expensesApiMessagingBridgeConfig = ExpensesApiMessagingBridgeConfig(
        datasourceUrl = "test",
        datasourceUser = "test",
        datasourcePassword = "test",
        expensesApiBaseUrl = "test",
        discordBotToken = "test",
        discordChannelId = "test",
        kafkaBootstrapServer = confluentKafkaContainer.bootstrapServers,
        consumerAutoOffsetReset = "earliest",
    )
    KafkaInitializer(expensesApiMessagingBridgeConfig = expensesApiMessagingBridgeConfig).createTopics()

    val producer = KafkaProducer<String, String>(
        mapOf(
            ProducerConfig.BOOTSTRAP_SERVERS_CONFIG to confluentKafkaContainer.bootstrapServers,
            ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG to StringSerializer::class.java.name,
            ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG to StringSerializer::class.java.name,
        ),
    )

    val createExpenseUseCase = mockk<CreateExpenseUseCase>()
    val deleteExpenseUseCase = mockk<DeleteExpenseUseCase>()

    beforeSpec {
        every { createExpenseUseCase.execute(param = any()) } returns Unit
        every { deleteExpenseUseCase.execute(param = any()) } returns Unit

        val sut = Consumer(
            createExpenseUseCase = createExpenseUseCase,
            deleteExpenseUseCase = deleteExpenseUseCase,
            expensesApiMessagingBridgeConfig = expensesApiMessagingBridgeConfig,
        )

        Thread(sut::listen, "kafka-consumer").apply {
            isDaemon = true
            start()
        }
    }

    beforeTest {
        clearMocks(createExpenseUseCase, deleteExpenseUseCase, answers = false)
    }

    fun sendDelete(topicName: String, deleteMessageId: Int) {
        producer.send(
            ProducerRecord(
                topicName,
                null,
                "key",
                "{\"createMessageId\": \"1477993825762017321\", \"deleteMessageId\": \"$deleteMessageId\"}",
                listOf(RecordHeader("event-type", "delete".toByteArray())),
            ),
        ).get()
    }

    fun startListening(name: String, deleteExpenseUseCase: DeleteExpenseUseCase): CompletableFuture<Throwable?> =
        CompletableFuture.supplyAsync {
            runCatching {
                Consumer(
                    createExpenseUseCase = mockk<CreateExpenseUseCase>(),
                    deleteExpenseUseCase = deleteExpenseUseCase,
                    expensesApiMessagingBridgeConfig = expensesApiMessagingBridgeConfig.copy(topicName = name, consumerGroupId = name),
                )
                    .listen()
            }
                .exceptionOrNull()
        }

    test("ヘッダーが作成の場合、支出作成ユースケースを実行する") {
        // execute
        producer.send(
            ProducerRecord(
                "expenses-api-messaging-bridge",
                null,
                "key",
                """
                    {
                        "messageId": "1477993825762017321",
                        "amount": 1000,
                        "payer":"DIRECT_DEBIT",
                        "category":"RENT",
                        "date":"2026-01-01",
                        "memo":"test"
                    }
                """.trimIndent(),
                listOf(
                    RecordHeader("event-type", "create".toByteArray()),
                ),
            ),
        ).get()

        // assert
        await withPollDelay (Duration.ofSeconds(1)) atMost (Duration.ofSeconds(10)) untilAsserted {
            verify(exactly = 1) {
                createExpenseUseCase
                    .execute(
                        param =
                        CreateExpenseParam(
                            messageId = 1477993825762017321uL,
                            amount = 1000,
                            payer = "DIRECT_DEBIT",
                            category = "RENT",
                            date = LocalDate(year = 2026, month = 1, day = 1),
                            memo = "test",
                        ),
                    )
            }
            verify(exactly = 0) { deleteExpenseUseCase.execute(param = any()) }
        }
    }

    test("ヘッダーが削除の場合、支出削除ユースケースを実行する") {
        // execute
        producer.send(
            ProducerRecord(
                "expenses-api-messaging-bridge",
                null,
                "key",
                "{\"createMessageId\": \"1477993825762017321\", \"deleteMessageId\": \"1\"}",
                listOf(
                    RecordHeader("event-type", "delete".toByteArray()),
                ),
            ),
        ).get()

        // assert
        await withPollDelay (Duration.ofSeconds(1)) atMost (Duration.ofSeconds(10)) untilAsserted {
            verify(exactly = 0) { createExpenseUseCase.execute(param = any()) }
            verify(exactly = 1) { deleteExpenseUseCase.execute(param = DeleteExpenseParam(createMessageId = 1477993825762017321uL, deleteMessageId = 1uL)) }
        }
    }

    test("無効なヘッダーの場合、何もしない") {
        // execute
        producer.send(ProducerRecord("expenses-api-messaging-bridge", "key", "{\"billId\": \"01K9HSSXN6VYPGG5E10Q1TFAGF\"}")).get()

        // assert
        await withPollDelay (Duration.ofSeconds(1)) atMost (Duration.ofSeconds(10)) untilAsserted {
            verify(exactly = 0) { createExpenseUseCase.execute(param = any()) }
            verify(exactly = 0) { deleteExpenseUseCase.execute(param = any()) }
        }
    }

    test("JSON が壊れている場合、読み飛ばして次のメッセージを処理する") {
        // execute
        listOf("{", "{\"createMessageId\": \"1477993825762017321\", \"deleteMessageId\": \"2\"}").forEach {
            producer.send(
                ProducerRecord("expenses-api-messaging-bridge", null, "key", it, listOf(RecordHeader("event-type", "delete".toByteArray()))),
            ).get()
        }

        // assert
        await withPollDelay (Duration.ofSeconds(1)) atMost (Duration.ofSeconds(10)) untilAsserted {
            verify { deleteExpenseUseCase.execute(param = DeleteExpenseParam(createMessageId = 1477993825762017321uL, deleteMessageId = 2uL)) }
        }
    }

    test("日付が不正な場合、読み飛ばして次のメッセージを処理する") {
        // execute
        listOf(
            "create" to "{\"messageId\": \"1477993825762017321\", \"amount\": 1000, \"payer\": \"DIRECT_DEBIT\", \"category\": \"RENT\", \"date\": \"2026-13-01\", \"memo\": \"test\"}",
            "delete" to "{\"createMessageId\": \"1477993825762017321\", \"deleteMessageId\": \"4\"}",
        ).forEach { (eventType, value) ->
            producer.send(
                ProducerRecord("expenses-api-messaging-bridge", null, "key", value, listOf(RecordHeader("event-type", eventType.toByteArray()))),
            ).get()
        }

        // assert
        await withPollDelay (Duration.ofSeconds(1)) atMost (Duration.ofSeconds(10)) untilAsserted {
            verify { deleteExpenseUseCase.execute(param = DeleteExpenseParam(createMessageId = 1477993825762017321uL, deleteMessageId = 4uL)) }
        }
    }

    test("メッセージ ID が数字でない場合、ユースケースを実行せずに次のメッセージを処理する") {
        // execute
        listOf(
            "create" to "{\"messageId\": \"test\", \"amount\": 1000, \"payer\": \"DIRECT_DEBIT\", \"category\": \"RENT\", \"date\": \"2026-01-01\", \"memo\": \"test\"}",
            "delete" to "{\"createMessageId\": \"test\", \"deleteMessageId\": \"3\"}",
            "delete" to "{\"createMessageId\": \"1477993825762017321\", \"deleteMessageId\": \"test\"}",
            "delete" to "{\"createMessageId\": \"1477993825762017321\", \"deleteMessageId\": \"3\"}",
        ).forEach { (eventType, value) ->
            producer.send(
                ProducerRecord("expenses-api-messaging-bridge", null, "key", value, listOf(RecordHeader("event-type", eventType.toByteArray()))),
            ).get()
        }

        // assert
        await withPollDelay (Duration.ofSeconds(1)) atMost (Duration.ofSeconds(10)) untilAsserted {
            verify(exactly = 0) { createExpenseUseCase.execute(param = any()) }
            verify(exactly = 1) { deleteExpenseUseCase.execute(param = any()) }
            verify { deleteExpenseUseCase.execute(param = DeleteExpenseParam(createMessageId = 1477993825762017321uL, deleteMessageId = 3uL)) }
        }
    }

    test("ユースケースが失敗した場合、例外を投げて終わり、再起動後に同じメッセージをもう一度処理する") {
        // setup
        val name = "retry-failed-message"
        val param = DeleteExpenseParam(createMessageId = 1477993825762017321uL, deleteMessageId = 1uL)
        val failingDeleteExpenseUseCase = mockk<DeleteExpenseUseCase>()
        every { failingDeleteExpenseUseCase.execute(param = param) } throws RuntimeException("test") andThen Unit
        every { failingDeleteExpenseUseCase.execute(param = param.copy(deleteMessageId = 2uL)) } throws RuntimeException("stop")

        // execute
        sendDelete(topicName = name, deleteMessageId = 1)
        startListening(name = name, deleteExpenseUseCase = failingDeleteExpenseUseCase).get(30, TimeUnit.SECONDS)?.message shouldBe "test"
        sendDelete(topicName = name, deleteMessageId = 2)
        startListening(name = name, deleteExpenseUseCase = failingDeleteExpenseUseCase).get(30, TimeUnit.SECONDS)?.message shouldBe "stop"

        // assert
        verify(exactly = 2) { failingDeleteExpenseUseCase.execute(param = param) }
    }

    test("ユースケースが成功した場合、再起動後に同じメッセージを処理しない") {
        // setup
        val name = "skip-succeeded-message"
        val param = DeleteExpenseParam(createMessageId = 1477993825762017321uL, deleteMessageId = 1uL)
        val failingDeleteExpenseUseCase = mockk<DeleteExpenseUseCase>()
        every { failingDeleteExpenseUseCase.execute(param = param) } returns Unit
        every { failingDeleteExpenseUseCase.execute(param = param.copy(deleteMessageId = 2uL)) } throws RuntimeException("stop")

        // execute
        sendDelete(topicName = name, deleteMessageId = 1)
        startListening(name = name, deleteExpenseUseCase = failingDeleteExpenseUseCase)
            .also {
                await atMost (Duration.ofSeconds(10)) untilAsserted { verify { failingDeleteExpenseUseCase.execute(param = param) } }
                sendDelete(topicName = name, deleteMessageId = 2)
            }
            .get(30, TimeUnit.SECONDS)?.message shouldBe "stop"
        startListening(name = name, deleteExpenseUseCase = failingDeleteExpenseUseCase).get(30, TimeUnit.SECONDS)?.message shouldBe "stop"

        // assert
        verify(exactly = 1) { failingDeleteExpenseUseCase.execute(param = param) }
    }

    test("まとめて受け取った 2 件のうち 2 件目だけ失敗した場合、再起動後に 2 件目からやり直す") {
        // setup
        val name = "retry-from-failed-message"
        val param = DeleteExpenseParam(createMessageId = 1477993825762017321uL, deleteMessageId = 1uL)
        val failingDeleteExpenseUseCase = mockk<DeleteExpenseUseCase>()
        every { failingDeleteExpenseUseCase.execute(param = param) } returns Unit
        every { failingDeleteExpenseUseCase.execute(param = param.copy(deleteMessageId = 2uL)) } throws RuntimeException("stop")

        // execute
        sendDelete(topicName = name, deleteMessageId = 1)
        sendDelete(topicName = name, deleteMessageId = 2)
        repeat(times = 2) {
            startListening(name = name, deleteExpenseUseCase = failingDeleteExpenseUseCase).get(30, TimeUnit.SECONDS)?.message shouldBe "stop"
        }

        // assert
        verify(exactly = 1) { failingDeleteExpenseUseCase.execute(param = param) }
        verify(exactly = 2) { failingDeleteExpenseUseCase.execute(param = param.copy(deleteMessageId = 2uL)) }
    }
})
