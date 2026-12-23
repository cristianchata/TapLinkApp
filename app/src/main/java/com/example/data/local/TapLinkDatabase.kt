package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

/**
 * Persiste confirmaciones de pasos en curso para reintentar exactamente los mismos
 * IDs (cuenta, viaje, paso, incluidas) ante pérdida de red o cierre de la app.
 */
@Entity(tableName = "pending_confirmations")
data class PendingConfirmationEntity(
  @PrimaryKey val key: String, // "$accountId:$viajeId:$paradaId"
  val accountId: Long,
  val viajeId: Int,
  val paradaId: Int,
  val incluidasCsv: String,
  val createdAtMs: Long,
) {
  fun incluidasList(): List<Int> =
    incluidasCsv.split(",").mapNotNull { it.trim().toIntOrNull() }
}

/**
 * Persiste la clave UUID de idempotencia para retiros confirmados por el usuario.
 * Si hay interrupción de red, se reutiliza la misma clave, monto y destino.
 */
@Entity(tableName = "pending_withdrawals")
data class PendingWithdrawalEntity(
  @PrimaryKey val claveUuid: String,
  val accountId: Long,
  val montoCentimos: Int,
  val destino: String,
  val createdAtMs: Long,
)

@Dao
interface OperationalQueueDao {
  @Query("SELECT * FROM pending_confirmations WHERE accountId = :accountId ORDER BY createdAtMs ASC")
  fun observeConfirmationsForAccount(accountId: Long): Flow<List<PendingConfirmationEntity>>

  @Query("SELECT * FROM pending_confirmations WHERE accountId = :accountId AND viajeId = :viajeId AND paradaId = :paradaId LIMIT 1")
  suspend fun findConfirmation(accountId: Long, viajeId: Int, paradaId: Int): PendingConfirmationEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertConfirmation(entity: PendingConfirmationEntity)

  @Query("DELETE FROM pending_confirmations WHERE key = :key")
  suspend fun deleteConfirmation(key: String)

  @Query("DELETE FROM pending_confirmations WHERE accountId = :accountId")
  suspend fun clearConfirmationsForAccount(accountId: Long)

  @Query("SELECT * FROM pending_withdrawals WHERE accountId = :accountId ORDER BY createdAtMs DESC LIMIT 1")
  fun observePendingWithdrawal(accountId: Long): Flow<PendingWithdrawalEntity?>

  @Query("SELECT * FROM pending_withdrawals WHERE accountId = :accountId ORDER BY createdAtMs DESC LIMIT 1")
  suspend fun getPendingWithdrawal(accountId: Long): PendingWithdrawalEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertWithdrawal(entity: PendingWithdrawalEntity)

  @Query("DELETE FROM pending_withdrawals WHERE claveUuid = :claveUuid")
  suspend fun deleteWithdrawal(claveUuid: String)

  @Query("DELETE FROM pending_withdrawals WHERE accountId = :accountId")
  suspend fun clearWithdrawalsForAccount(accountId: Long)
}

@Database(
  entities = [PendingConfirmationEntity::class, PendingWithdrawalEntity::class],
  version = 1,
  exportSchema = false,
)
abstract class TapLinkDatabase : RoomDatabase() {
  abstract fun operationalQueueDao(): OperationalQueueDao

  companion object {
    const val DB_NAME = "taplink_courier.db"

    @Volatile
    private var INSTANCE: TapLinkDatabase? = null

    fun getInstance(context: Context): TapLinkDatabase {
      return INSTANCE ?: synchronized(this) {
        INSTANCE ?: Room.databaseBuilder(
          context.applicationContext,
          TapLinkDatabase::class.java,
          DB_NAME,
        )
          .fallbackToDestructiveMigration(dropAllTables = true)
          .build()
          .also { INSTANCE = it }
      }
    }
  }
}
