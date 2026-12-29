package org.contourgara

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import org.flywaydb.core.Flyway
import org.jetbrains.exposed.v1.jdbc.Database
import kotlin.time.Duration.Companion.seconds

fun Application.setUpDatabase(appConfig: AppConfig) {
    // 時間のかかる DDL が socketTimeout で切られないよう、マイグレーションには接続プールを使わない
    Flyway
        .configure()
        .dataSource(
            appConfig.datasourceUrl,
            appConfig.datasourceUser,
            appConfig.datasourcePassword,
        )
        .driver("com.mysql.cj.jdbc.Driver")
        .load()
        .migrate()

    val dataSource = createDataSource(appConfig = appConfig)
    monitor.subscribe(ApplicationStopped) { dataSource.close() }

    Database.connect(datasource = dataSource)
}

private fun createDataSource(appConfig: AppConfig): HikariDataSource =
    HikariDataSource(
        HikariConfig().apply {
            jdbcUrl = appConfig.datasourceUrl
            username = appConfig.datasourceUser
            password = appConfig.datasourcePassword
            addDataSourceProperty("socketTimeout", 10.seconds.inWholeMilliseconds.toString())
        },
    )
