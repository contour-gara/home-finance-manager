package org.contourgara.eventlistener

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.apache.kafka.clients.consumer.ConsumerConfig
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.apache.kafka.clients.consumer.KafkaConsumer
import org.apache.kafka.clients.consumer.OffsetAndMetadata
import org.apache.kafka.common.TopicPartition
import org.apache.kafka.common.serialization.StringDeserializer
import org.contourgara.ExpensesApiMessagingBridgeConfig
import org.contourgara.application.CreateExpenseParam
import org.contourgara.application.CreateExpenseUseCase
import org.contourgara.application.DeleteExpenseParam
import org.contourgara.application.DeleteExpenseUseCase
import org.slf4j.LoggerFactory
import java.time.Duration

class Consumer(
    private val createExpenseUseCase: CreateExpenseUseCase,
    private val deleteExpenseUseCase: DeleteExpenseUseCase,
    private val expensesApiMessagingBridgeConfig: ExpensesApiMessagingBridgeConfig,
) {
    private val log = LoggerFactory.getLogger(Consumer::class.java)

    suspend fun listen() =
        withContext(context = Dispatchers.IO) {
            KafkaConsumer<String, String>(
                mapOf(
                    ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG to expensesApiMessagingBridgeConfig.kafkaBootstrapServer,
                    ConsumerConfig.GROUP_ID_CONFIG to expensesApiMessagingBridgeConfig.consumerGroupId,
                    ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG to StringDeserializer::class.java.name,
                    ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG to StringDeserializer::class.java.name,
                    ConsumerConfig.AUTO_OFFSET_RESET_CONFIG to expensesApiMessagingBridgeConfig.consumerAutoOffsetReset,
                    ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG to false,
                ),
            )
                .use { consumer ->
                    consumer.subscribe(listOf(expensesApiMessagingBridgeConfig.topicName))
                    while (true) {
                        consumer.poll(Duration.ofMillis(1000))
                            .forEach { record ->
                                when (val eventType = record.headers().lastHeader("event-type")?.value()?.let { String(bytes = it) }) {
                                    "create" ->
                                        decode<CreateExpenseRequest>(record = record)
                                            ?.let { createExpenseUseCase.execute(param = it.toParam()) }

                                    "delete" ->
                                        decode<DeleteExpenseRequest>(record = record)
                                            ?.let { deleteExpenseUseCase.execute(param = it.toParam()) }

                                    else -> log.debug("Unknown event-type: $eventType")
                                }
                                consumer.commitSync(mapOf(TopicPartition(record.topic(), record.partition()) to OffsetAndMetadata(record.offset() + 1)))
                            }
                    }
                }
        }

    private inline fun <reified T> decode(record: ConsumerRecord<String, String>): T? =
        try {
            Json.decodeFromString<T>(string = record.value())
        } catch (e: SerializationException) {
            log.error("Skipped: offset = ${record.offset()}", e)
            null
        }
}

@Serializable
data class CreateExpenseRequest(
    private val messageId: ULong,
    private val amount: Int,
    private val payer: String,
    private val category: String,
    private val date: LocalDate,
    private val memo: String,
) {
    fun toParam(): CreateExpenseParam =
        CreateExpenseParam(
            messageId = messageId,
            amount = amount,
            payer = payer,
            category = category,
            date = date,
            memo = memo,
        )
}

@Serializable
data class DeleteExpenseRequest(
    private val createMessageId: ULong,
    private val deleteMessageId: ULong,
) {
    fun toParam(): DeleteExpenseParam =
        DeleteExpenseParam(
            createMessageId = createMessageId,
            deleteMessageId = deleteMessageId,
        )
}
