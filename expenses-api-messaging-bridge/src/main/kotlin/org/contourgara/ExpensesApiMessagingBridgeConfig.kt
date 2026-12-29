package org.contourgara

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

data class ExpensesApiMessagingBridgeConfig(
    val datasourceUrl: String,
    val datasourceUser: String,
    val datasourcePassword: String,
    val expensesApiBaseUrl: String,
    val discordBotToken: String,
    val discordChannelId: String,
    val kafkaBootstrapServer: String,
    val consumerAutoOffsetReset: String,
    val topicName: String = "expenses-api-messaging-bridge",
    val consumerGroupId: String = "expenses-api-messaging-bridge",
    val expensesApiRequestTimeout: Duration = 90.seconds,
) {
    companion object {
        fun fromEnvironment(): ExpensesApiMessagingBridgeConfig =
            ExpensesApiMessagingBridgeConfig(
                datasourceUrl = System.getenv("DATASOURCE_URL"),
                datasourceUser = System.getenv("DATASOURCE_USERNAME"),
                datasourcePassword = System.getenv("DATASOURCE_PASSWORD"),
                expensesApiBaseUrl = System.getenv("EXPENSES_API_BASE_URL"),
                discordBotToken = System.getenv("DISCORD_BOT_TOKEN"),
                discordChannelId = System.getenv("DISCORD_CHANNEL_ID"),
                kafkaBootstrapServer = System.getenv("KAFKA_BOOTSTRAP_SERVERS"),
                consumerAutoOffsetReset = System.getenv("CONSUMER_AUTO_OFFSET_RESET"),
            )
    }
}
