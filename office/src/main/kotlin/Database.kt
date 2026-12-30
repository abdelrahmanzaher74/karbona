package io.github.abdelrahmanzaher74.karbona.office

import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/** One SQLite file. One thread at a time is plenty for one office, and it makes every rule below simple to trust. */
class Database(file: File) : AutoCloseable {
    private val lock = ReentrantLock()
    private val connection: Connection = DriverManager.getConnection("jdbc:sqlite:${file.path}")

    init {
        connection.createStatement().use { sql ->
            // A finished sync must survive a power cut, so every commit goes to the disk
            sql.execute("PRAGMA journal_mode = WAL")
            sql.execute("PRAGMA synchronous = FULL")
            sql.execute("PRAGMA foreign_keys = ON")
            SCHEMA.split(';').map(String::trim).filter(String::isNotEmpty).forEach(sql::execute)
        }
        connection.autoCommit = false
    }

    /** All or nothing. */
    fun <T> transaction(work: Database.() -> T): T = lock.withLock {
        try {
            work().also { connection.commit() }
        } catch (error: Throwable) {
            connection.rollback()
            throw error
        }
    }

    fun <T> all(sql: String, vararg values: Any?, read: (ResultSet) -> T): List<T> = prepare(sql, values).use { statement ->
        statement.executeQuery().use { rows -> buildList { while (rows.next()) add(read(rows)) } }
    }

    fun <T> one(sql: String, vararg values: Any?, read: (ResultSet) -> T): T? = all(sql, *values, read = read).firstOrNull()

    fun run(sql: String, vararg values: Any?): Int = prepare(sql, values).use { it.executeUpdate() }

    private fun prepare(sql: String, values: Array<out Any?>): PreparedStatement =
        connection.prepareStatement(sql).also { statement -> values.forEachIndexed { index, value -> statement.setObject(index + 1, value) } }

    override fun close() = lock.withLock { connection.close() }

    private companion object {
        /**
         * version: every change that a phone should hear about gets the next number, and a phone asks for what is newer
         * than the last number it saw.
         */
        const val SCHEMA = """
            CREATE TABLE IF NOT EXISTS settings (name TEXT PRIMARY KEY, value TEXT NOT NULL);
            CREATE TABLE IF NOT EXISTS technicians (
                id TEXT PRIMARY KEY, name TEXT NOT NULL, code_hash TEXT, code_until INTEGER, token_hash TEXT, seen_at INTEGER);
            CREATE TABLE IF NOT EXISTS customers (id TEXT PRIMARY KEY, name TEXT NOT NULL, phone TEXT NOT NULL, address TEXT NOT NULL);
            CREATE TABLE IF NOT EXISTS devices (
                id TEXT PRIMARY KEY, customer TEXT NOT NULL REFERENCES customers, name TEXT NOT NULL, place TEXT NOT NULL, serial TEXT NOT NULL);
            CREATE TABLE IF NOT EXISTS visits (
                id TEXT PRIMARY KEY, number INTEGER NOT NULL UNIQUE, customer TEXT NOT NULL REFERENCES customers, device TEXT REFERENCES devices,
                job TEXT NOT NULL, at INTEGER NOT NULL, note TEXT NOT NULL, technician TEXT NOT NULL REFERENCES technicians,
                cancelled INTEGER NOT NULL DEFAULT 0, flag TEXT, version INTEGER NOT NULL);
            CREATE TABLE IF NOT EXISTS given (
                visit TEXT NOT NULL REFERENCES visits, technician TEXT NOT NULL REFERENCES technicians, PRIMARY KEY (visit, technician));
            CREATE TABLE IF NOT EXISTS works (
                visit TEXT NOT NULL REFERENCES visits, technician TEXT NOT NULL REFERENCES technicians, revision INTEGER NOT NULL,
                state TEXT NOT NULL, work TEXT NOT NULL, version INTEGER NOT NULL, PRIMARY KEY (visit, technician));
            CREATE TABLE IF NOT EXISTS changes (
                id TEXT PRIMARY KEY, visit TEXT NOT NULL, technician TEXT NOT NULL, revision INTEGER NOT NULL, work TEXT NOT NULL, at INTEGER NOT NULL);
            CREATE INDEX IF NOT EXISTS visits_by_time ON visits (at);
            CREATE INDEX IF NOT EXISTS visits_by_customer ON visits (customer)
        """
    }
}
