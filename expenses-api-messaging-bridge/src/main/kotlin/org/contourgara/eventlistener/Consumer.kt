package org.contourgara.eventlistener

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.apache.kafka.clients.consumer.ConsumerConfig
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.apache.kafka.clients.consumer.KafkaConsumer
import org.apache.kafka.common.serialization.StringDeserializer
import org.contourgara.ExpensesApiMessagingBridgeConfig
import org.contourgara.application.CreateExpenseParam
import org.contourgara.application.CreateExpenseUseCase
import org.contourgara.application.DeleteExpenseParam
import org.contourgara.application.DeleteExpenseUseCase
import org.contourgara.domain.UnrecoverableException
import org.slf4j.LoggerFactory
import java.time.Duration

class Consumer(
    private val createExpenseUseCase: CreateExpenseUseCase,
    private val deleteExpenseUseCase: DeleteExpenseUseCase,
    private val expensesApiMessagingBridgeConfig: ExpensesApiMessagingBridgeConfig,
) {
    private val log = LoggerFactory.getLogger(Consumer::class.java)

    fun listen() =
        KafkaConsumer<String, String>(
            mapOf(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG to expensesApiMessagingBridgeConfig.kafkaBootstrapServer,
                ConsumerConfig.GROUP_ID_CONFIG to expensesApiMessagingBridgeConfig.consumerGroupId,
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG to StringDeserializer::class.java.name,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG to StringDeserializer::class.java.name,
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG to expensesApiMessagingBridgeConfig.consumerAutoOffsetReset,
            ),
        )
            .use { consumer ->
                consumer.subscribe(listOf(expensesApiMessagingBridgeConfig.topicName))
                while (true) {
                    consumer.poll(Duration.ofMillis(1000))
                        .forEach { record ->
                            try {
                                handle(record = record)
                            } catch (e: UnrecoverableException) {
                                log.error("Skipped: offset = ${record.offset()}", e)
                            }
                        }
                }
            }

    private fun handle(record: ConsumerRecord<String, String>) =
        when (val eventType = record.headers().lastHeader("event-type")?.value()?.let { String(bytes = it) }) {
            "create" ->
                createExpenseUseCase
                    .execute(
                        param = decode<CreateExpenseRequest>(value = record.value()).toParam(),
                    )

            "delete" ->
                deleteExpenseUseCase
                    .execute(
                        param = decode<DeleteExpenseRequest>(value = record.value()).toParam(),
                    )

            else -> log.debug("Unknown event-type: $eventType")
        }

    private inline fun <reified T> decode(value: String): T =
        try {
            Json.decodeFromString<T>(string = value)
        } catch (e: SerializationException) {
            throw UnrecoverableException(message = e.message.orEmpty())
        }
}

@Serializable
data class CreateExpenseRequest(
    private val messageId: String,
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
    private val createMessageId: String,
    private val deleteMessageId: String,
) {
    fun toParam(): DeleteExpenseParam =
        DeleteExpenseParam(
            createMessageId = createMessageId,
            deleteMessageId = deleteMessageId,
        )
}
