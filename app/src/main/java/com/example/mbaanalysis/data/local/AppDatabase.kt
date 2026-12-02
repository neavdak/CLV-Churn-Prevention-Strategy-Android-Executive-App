package com.example.mbaanalysis.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "campaign_actions",
    primaryKeys = ["datasetKey", "customerId"],
)
data class CampaignActionEntity(
    val datasetKey: String,
    val customerId: String,
    val status: String,
    val note: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis(),
)

@Entity(tableName = "analysis_runs")
data class AnalysisRunEntity(
    @androidx.room.PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val datasetName: String,
    val accountCount: Int,
    val targetFraction: Double,
    val discountRate: Double,
    val retentionLift: Double,
    val netRevenueSaved: Double,
    val currencySymbol: String,
    val timestampMillis: Long = System.currentTimeMillis(),
)

@Entity(tableName = "imported_datasets")
data class ImportedDatasetEntity(
    @androidx.room.PrimaryKey
    val id: Int = 1,
    val name: String,
    val csvContent: String,
    val rowCount: Int,
    val importedAtMillis: Long = System.currentTimeMillis(),
)

@Dao
interface AnalyticsDao {
    @Query("SELECT * FROM campaign_actions WHERE datasetKey = :datasetKey")
    fun observeCampaignActions(datasetKey: String): Flow<List<CampaignActionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCampaignAction(entity: CampaignActionEntity)

    @Query("DELETE FROM campaign_actions WHERE datasetKey = :datasetKey")
    suspend fun clearCampaignActions(datasetKey: String)

    @Query("SELECT * FROM analysis_runs ORDER BY timestampMillis DESC LIMIT 20")
    fun observeSavedRuns(): Flow<List<AnalysisRunEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRun(run: AnalysisRunEntity)

    @Query("DELETE FROM analysis_runs WHERE id = :id")
    suspend fun deleteRun(id: Long)

    @Query("SELECT * FROM imported_datasets WHERE id = 1 LIMIT 1")
    suspend fun getLatestImportedDataset(): ImportedDatasetEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveImportedDataset(dataset: ImportedDatasetEntity)
}

@Database(
    entities = [
        CampaignActionEntity::class,
        AnalysisRunEntity::class,
        ImportedDatasetEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun analyticsDao(): AnalyticsDao
}
