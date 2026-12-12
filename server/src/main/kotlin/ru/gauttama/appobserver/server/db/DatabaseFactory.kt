package ru.gauttama.appobserver.server.db

import com.typesafe.config.ConfigFactory
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.ktor.server.config.HoconApplicationConfig
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.transactions.transaction
import ru.gauttama.appobserver.server.distribution.db.ApkVersionsTable
import ru.gauttama.appobserver.server.distribution.db.EmployeesTable

object DatabaseFactory {
    fun init(testing: Boolean = false) {
        val database = if (testing) {
            Database.connect(
                url = "jdbc:h2:mem:app_observer;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
                driver = "org.h2.Driver",
                user = "sa",
                password = "",
            )
        } else {
            val config = HoconApplicationConfig(ConfigFactory.load())
            val jdbcUrl = config.property("database.jdbcUrl").getString()
            val user = config.property("database.user").getString()
            val password = config.property("database.password").getString()
            val driver = config.property("database.driver").getString()
            val maxPool = config.propertyOrNull("database.maxPoolSize")?.getString()?.toIntOrNull() ?: 5

            val hikari = HikariConfig().apply {
                this.jdbcUrl = jdbcUrl
                this.username = user
                this.password = password
                this.driverClassName = driver
                maximumPoolSize = maxPool
                isAutoCommit = false
                transactionIsolation = "TRANSACTION_REPEATABLE_READ"
                validate()
            }
            Database.connect(HikariDataSource(hikari))
        }

        transaction(database) {
            SchemaUtils.createMissingTablesAndColumns(
                SessionsTable,
                EventsTable,
                IdempotencyTable,
                AnalysisResultsTable,
                TestRunsTable,
                // AO-3: только новые таблицы раздачи APK
                ApkVersionsTable,
                EmployeesTable,
                // AO-26: тоглы наблюдателя + аудит
                ObserverTogglesTable,
                ObserverToggleAuditTable,
            )
            // session_frames — отдельный канал; на прод не поднимаем без явного флага.
            // SQL: resources/db/optional/session_frames.sql (ручное применение).
            val enableFrames = System.getenv("ENABLE_SESSION_FRAMES")
                ?.equals("true", ignoreCase = true) == true
            if (enableFrames || testing) {
                SchemaUtils.createMissingTablesAndColumns(SessionFramesTable)
            }
        }
    }
}
