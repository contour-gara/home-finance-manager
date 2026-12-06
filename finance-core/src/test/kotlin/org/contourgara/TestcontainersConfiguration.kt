package org.contourgara

import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.context.annotation.Bean
import org.testcontainers.kafka.ConfluentKafkaContainer
import org.testcontainers.tidb.TiDBContainer

@TestConfiguration(proxyBeanMethods = false)
class TestcontainersConfiguration {
    @Bean
    @ServiceConnection
    fun kafkaContainer(): ConfluentKafkaContainer =
        ConfluentKafkaContainer("confluentinc/cp-kafka:8.0.1")

    // 本番 (TiDB Cloud) と同じ TiDB で検証する
    @Bean
    @ServiceConnection
    fun tidbContainer(): TiDBContainer =
        TiDBContainer("pingcap/tidb:v8.5.3")
}
