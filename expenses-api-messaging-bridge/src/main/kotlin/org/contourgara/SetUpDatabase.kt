package org.contourgara

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import org.flywaydb.core.Flyway
import org.jetbrains.exposed.v1.jdbc.Database
import kotlin.time.Duration.Companion.seconds

fun setUpDatabase(expensesApiMessagingBridgeConfig: ExpensesApiMessagingBridgeConfig) {
    // 時間のかかる DDL が socketTimeout で切られないよう、マイグレーションには接続プールを使わない
    Flyway
        .configure()
        .dataSource(
            expensesApiMessagingBridgeConfig.datasourceUrl,
            expensesApiMessagingBridgeConfig.datasourceUser,
            expensesApiMessagingBridgeConfig.datasourcePassword,
        )
        .driver("com.mysql.cj.jdbc.Driver")
        .load()
        .migrate()

    Database.connect(
        datasource = HikariDataSource(
            HikariConfig().apply {
                jdbcUrl = expensesApiMessagingBridgeConfig.datasourceUrl
                username = expensesApiMessagingBridgeConfig.datasourceUser
                password = expensesApiMessagingBridgeConfig.datasourcePassword
                addDataSourceProperty("socketTimeout", 10.seconds.inWholeMilliseconds.toString())
            },
        ),
    )
}
