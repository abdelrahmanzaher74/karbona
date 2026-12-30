package io.github.abdelrahmanzaher74.karbona.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Upsert
import io.github.abdelrahmanzaher74.karbona.core.Company
import io.github.abdelrahmanzaher74.karbona.core.LocalVisit
import io.github.abdelrahmanzaher74.karbona.core.PastVisit
import io.github.abdelrahmanzaher74.karbona.core.Problem
import io.github.abdelrahmanzaher74.karbona.core.Technician
import io.github.abdelrahmanzaher74.karbona.core.Visit
import io.github.abdelrahmanzaher74.karbona.core.Work
import io.github.abdelrahmanzaher74.karbona.core.karbonaJson
import kotlinx.coroutines.flow.Flow

/** Who is signed in. There is only one row. Without a [server] it is the demo company. */
@Entity(tableName = "account")
data class Account(
    val technician: Technician,
    val company: Company,
    val server: String?,
    val token: String,
    val cursor: Long = 0,
    /** The last time everything went through. */
    val sentAt: Long? = null,
    val problem: Problem? = null,
    @PrimaryKey val id: Int = 1,
) {
    val demo get() = server == null
}

@Entity(tableName = "visits", indices = [Index("at")])
data class VisitRow(
    @PrimaryKey val id: String,
    val at: Long,
    val customer: String,
    val visit: Visit,
    val work: Work,
    val revision: Int,
    val away: Boolean,
) {
    constructor(local: LocalVisit) : this(local.visit.id, local.visit.at, local.visit.customer.id, local.visit, local.work, local.revision, local.away)

    fun local() = LocalVisit(visit, revision, work, away)
}

/** One line for each change that the office has not confirmed yet. */
@Entity(tableName = "outbox", indices = [Index("visit")])
data class OutboxRow(
    @PrimaryKey val id: String,
    val visit: String,
    val revision: Int,
    val work: Work,
    val createdAt: Long,
    /** The office said that it can never take this one. It stays here so that nothing disappears without a word. */
    val refused: Boolean = false,
)

/** A photo or a signature. The file itself is in the app's own folder, under the same name. */
@Entity(tableName = "files")
data class FileRow(@PrimaryKey val name: String, val visit: String, val signature: Boolean, val createdAt: Long, val sent: Boolean = false)

@Entity(tableName = "past", indices = [Index("customer")])
data class PastRow(@PrimaryKey val id: String, val customer: String, val at: Long, val past: PastVisit)

data class WaitingChange(val visit: String, val refused: Boolean)
data class WaitingFile(val visit: String, val signature: Boolean)

@Dao
interface KarbonaDao {
    @Query("SELECT * FROM account") fun watchAccount(): Flow<Account?>
    @Query("SELECT * FROM account") suspend fun account(): Account?
    @Upsert suspend fun save(account: Account)

    @Query("SELECT * FROM visits ORDER BY at") fun watchVisits(): Flow<List<VisitRow>>
    @Query("SELECT * FROM visits WHERE id = :id") fun watchVisit(id: String): Flow<VisitRow?>
    @Query("SELECT * FROM visits WHERE id = :id") suspend fun visit(id: String): VisitRow?
    @Query("SELECT * FROM visits WHERE customer = :customer ORDER BY at DESC") fun watchVisitsOf(customer: String): Flow<List<VisitRow>>
    @Upsert suspend fun save(visit: VisitRow)
    @Query("DELETE FROM visits WHERE id = :id") suspend fun deleteVisit(id: String)

    @Query("SELECT * FROM outbox WHERE NOT refused ORDER BY createdAt, revision LIMIT :limit") suspend fun waitingChanges(limit: Int): List<OutboxRow>
    @Query("SELECT COUNT(*) FROM outbox WHERE visit = :visit AND NOT refused") suspend fun waitingFor(visit: String): Int
    @Insert suspend fun add(change: OutboxRow)
    @Query("DELETE FROM outbox WHERE visit = :visit AND NOT refused") suspend fun dropOlder(visit: String)
    @Query("DELETE FROM outbox WHERE id IN (:ids)") suspend fun deleteChanges(ids: List<String>)
    @Query("UPDATE outbox SET refused = 1 WHERE id IN (:ids)") suspend fun refuseChanges(ids: List<String>)

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun add(file: FileRow)
    @Query("SELECT * FROM files WHERE NOT sent AND name NOT IN (:tried) ORDER BY createdAt LIMIT 1") suspend fun nextFile(tried: Set<String>): FileRow?
    @Query("UPDATE files SET sent = 1 WHERE name = :name") suspend fun fileSent(name: String)
    @Query("DELETE FROM files WHERE name = :name") suspend fun deleteFile(name: String)
    @Query("SELECT COUNT(*) FROM visits WHERE work LIKE '%' || :name || '%'") suspend fun visitsWithFile(name: String): Int

    @Query("SELECT (SELECT COUNT(*) FROM outbox) + (SELECT COUNT(*) FROM files WHERE NOT sent)") suspend fun unsentLines(): Int

    @Query("SELECT visit, refused FROM outbox") fun watchOutbox(): Flow<List<WaitingChange>>
    @Query("SELECT visit, signature FROM files WHERE NOT sent") fun watchWaitingFiles(): Flow<List<WaitingFile>>

    @Query("SELECT * FROM past WHERE customer = :customer ORDER BY at DESC") fun watchPast(customer: String): Flow<List<PastRow>>
    @Upsert suspend fun savePast(past: List<PastRow>)
}

class Converters {
    @TypeConverter fun visit(value: Visit) = karbonaJson.encodeToString(Visit.serializer(), value)
    @TypeConverter fun visit(value: String) = karbonaJson.decodeFromString(Visit.serializer(), value)
    @TypeConverter fun work(value: Work) = karbonaJson.encodeToString(Work.serializer(), value)
    @TypeConverter fun work(value: String) = karbonaJson.decodeFromString(Work.serializer(), value)
    @TypeConverter fun past(value: PastVisit) = karbonaJson.encodeToString(PastVisit.serializer(), value)
    @TypeConverter fun past(value: String) = karbonaJson.decodeFromString(PastVisit.serializer(), value)
    @TypeConverter fun company(value: Company) = karbonaJson.encodeToString(Company.serializer(), value)
    @TypeConverter fun company(value: String) = karbonaJson.decodeFromString(Company.serializer(), value)
    @TypeConverter fun technician(value: Technician) = karbonaJson.encodeToString(Technician.serializer(), value)
    @TypeConverter fun technician(value: String) = karbonaJson.decodeFromString(Technician.serializer(), value)
}

@Database(entities = [Account::class, VisitRow::class, OutboxRow::class, FileRow::class, PastRow::class], version = 1, exportSchema = false)
@TypeConverters(Converters::class)
abstract class KarbonaDatabase : RoomDatabase() {
    abstract fun dao(): KarbonaDao
}
