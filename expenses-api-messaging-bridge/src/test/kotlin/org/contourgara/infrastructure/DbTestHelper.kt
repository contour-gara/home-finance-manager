package org.contourgara.infrastructure

import com.ninja_squad.dbsetup.destination.DriverManagerDestination
import com.ninja_squad.dbsetup_kotlin.dbSetup
import org.flywaydb.core.Flyway
import org.jetbrains.exposed.v1.jdbc.Database
import org.testcontainers.mysql.MySQLContainer
import java.sql.DriverManager

object DbTestHelper {
    fun migrateAndConnect(mysql: MySQLContainer) {
        Flyway
            .configure()
            .dataSource(
                mysql.jdbcUrl,
                mysql.username,
                mysql.password,
            )
            .driver("com.mysql.cj.jdbc.Driver")
            .load()
            .migrate()

        Database.connect(
            url = mysql.jdbcUrl,
            driver = "com.mysql.cj.jdbc.Driver",
            user = mysql.username,
            password = mysql.password,
        )
    }

    fun deleteAllData(url: String, user: String, password: String) {
        dbSetup(
            to = DriverManagerDestination(url, user, password),
        ) {
            deleteAllFrom(
                "expense_id",
                "processed_message_id",
            )
        }.launch()
    }

    fun killAllConnections(url: String, user: String, password: String) =
        DriverManager.getConnection(url, user, password).use { connection ->
            connection
                .createStatement()
                .executeQuery("SELECT id FROM information_schema.processlist WHERE id <> CONNECTION_ID()")
                .use { generateSequence { if (it.next()) it.getLong("id") else null }.toList() }
                .forEach { connection.createStatement().execute("KILL $it") }
        }
}
