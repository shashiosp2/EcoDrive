package com.example.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import com.example.data.DatabaseTransferSummary
import com.example.data.DriveSession
import com.example.data.EcoCoachingResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

class LocalDriveRepository(
    context: Context,
    private val database: EcoDriveDatabase
) {
    private val appContext = context.applicationContext
    private val driveDao = database.driveDao()

    fun observeDrives(): Flow<List<DriveSession>> =
        driveDao.observeAllDrives().map { entities ->
            entities.map { it.toDomain() }
        }

    suspend fun saveDrive(session: DriveSession): Result<Long> = try {
        val now = System.currentTimeMillis()
        val entity = DriveEntity.fromDomain(
            session.copy(id = 0L, createdAtMs = now, updatedAtMs = now)
        )
        val rowId = driveDao.insertDrive(entity)
        Result.success(rowId)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun updateCoaching(
        driveId: Long,
        coaching: EcoCoachingResult
    ): Result<Unit> = try {
        require(driveId > 0L) { "Invalid local drive ID." }
        driveDao.updateCoaching(
            id = driveId,
            summary = coaching.summary.take(1200),
            highlight = coaching.highlight.take(400),
            tipsJson = DriveEntity.encodeTips(coaching.tips),
            estimatedFuelSavedPct = coaching.estimatedFuelSavedPct.coerceIn(0.0, 50.0),
            updatedAtMs = System.currentTimeMillis()
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun deleteDrive(driveId: Long): Result<Unit> = try {
        driveDao.deleteDriveById(driveId)
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun clearAllDrives(): Result<Unit> = try {
        driveDao.deleteAllDrives()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun exportJsonBackup(destinationUri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val entities = driveDao.getAllDrivesOnce()
            val drivesArray = JSONArray()
            entities.forEach { entity ->
                val session = entity.toDomain()
                drivesArray.put(
                    JSONObject().apply {
                        put("startedAtMs", session.startedAtMs)
                        put("durationSec", session.durationSec)
                        put("distanceKm", session.distanceKm)
                        put("avgSpeedKmh", session.avgSpeedKmh)
                        put("maxSpeedKmh", session.maxSpeedKmh)
                        put("ecoScore", session.ecoScore)
                        put("harshAccelCount", session.harshAccelCount)
                        put("harshBrakeCount", session.harshBrakeCount)
                        put("sharpTurnCount", session.sharpTurnCount)
                        put("peakAccelG", session.peakAccelG)
                        put("peakBrakeG", session.peakBrakeG)
                        put("peakLateralG", session.peakLateralG)
                        put("sensorSource", session.sensorSource)
                        put("events", JSONArray(entity.eventsJson))
                        if (entity.coachingSummary != null) {
                            put("coachingSummary", entity.coachingSummary)
                        }
                        if (entity.coachingHighlight != null) {
                            put("coachingHighlight", entity.coachingHighlight)
                        }
                        put("coachingTips", JSONArray(entity.coachingTipsJson))
                        if (entity.estimatedFuelSavedPct != null) {
                            put("estimatedFuelSavedPct", entity.estimatedFuelSavedPct)
                        }
                        put("createdAtMs", entity.createdAtMs)
                        put("updatedAtMs", entity.updatedAtMs)
                    }
                )
            }

            val root = JSONObject().apply {
                put("app", "EcoDrive")
                put("schemaVersion", 1)
                put("exportedAtMs", System.currentTimeMillis())
                put("driveCount", entities.size)
                put("drives", drivesArray)
            }

            val output = appContext.contentResolver.openOutputStream(destinationUri)
                ?: return@withContext Result.failure(IllegalStateException("Unable to open selected file for writing."))
            output.use { stream ->
                stream.write(root.toString(2).toByteArray(Charsets.UTF_8))
                stream.flush()
            }
            Result.success(entities.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun exportSqliteDatabase(destinationUri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val count = driveDao.getAllDrivesOnce().size
            // Flush WAL pages into the main .db file so the exported copy is self-contained.
            val db = database.openHelper.writableDatabase
            db.query("PRAGMA wal_checkpoint(FULL)").use { cursor ->
                if (cursor.moveToFirst()) {
                    // Checkpoint completed
                }
            }

            val dbFile = appContext.getDatabasePath(EcoDriveDatabase.DB_NAME)
            if (!dbFile.exists()) {
                return@withContext Result.failure(IllegalStateException("Local database file not found."))
            }

            val output = appContext.contentResolver.openOutputStream(destinationUri)
                ?: return@withContext Result.failure(IllegalStateException("Unable to open selected file for writing."))
            FileInputStream(dbFile).use { input ->
                output.use { out ->
                    input.copyTo(out)
                    out.flush()
                }
            }
            Result.success(count)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun importBackup(sourceUri: Uri): Result<DatabaseTransferSummary> = withContext(Dispatchers.IO) {
        try {
            val bytes = appContext.contentResolver.openInputStream(sourceUri)?.use { it.readBytes() }
                ?: return@withContext Result.failure(IllegalStateException("Unable to read the selected file."))

            if (bytes.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("The selected file is empty."))
            }

            val parsedEntities = if (isSqliteHeader(bytes)) {
                readEntitiesFromSqliteBytes(bytes)
            } else {
                readEntitiesFromJsonBytes(bytes)
            }

            val existingKeys = driveDao.getAllDrivesOnce()
                .mapTo(mutableSetOf()) { it.startedAtMs to it.durationSec }

            val newEntities = mutableListOf<DriveEntity>()
            var skipped = 0
            parsedEntities.forEach { entity ->
                val key = entity.startedAtMs to entity.durationSec
                if (key in existingKeys) {
                    skipped++
                } else {
                    existingKeys.add(key)
                    newEntities.add(entity.copy(id = 0L))
                }
            }

            if (newEntities.isNotEmpty()) {
                driveDao.insertDrives(newEntities)
            }

            Result.success(
                DatabaseTransferSummary(
                    importedCount = newEntities.size,
                    skippedCount = skipped
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun isSqliteHeader(bytes: ByteArray): Boolean {
        if (bytes.size < 16) return false
        val header = String(bytes, 0, 16, Charsets.US_ASCII)
        return header == "SQLite format 3\u0000"
    }

    private fun readEntitiesFromJsonBytes(bytes: ByteArray): List<DriveEntity> {
        val text = String(bytes, Charsets.UTF_8)
        val root = JSONObject(text)
        val drivesArray = root.getJSONArray("drives")
        val now = System.currentTimeMillis()
        return buildList {
            for (i in 0 until drivesArray.length()) {
                val obj = drivesArray.optJSONObject(i) ?: continue
                val startedAtMs = obj.optLong("startedAtMs", 0L)
                if (startedAtMs <= 0L) continue
                val eventsArray = obj.optJSONArray("events") ?: JSONArray()
                val tipsArray = obj.optJSONArray("coachingTips") ?: JSONArray()
                val fuelSaved = if (obj.has("estimatedFuelSavedPct") && !obj.isNull("estimatedFuelSavedPct")) {
                    obj.optDouble("estimatedFuelSavedPct").coerceIn(0.0, 50.0)
                } else {
                    null
                }
                val summary = if (obj.has("coachingSummary") && !obj.isNull("coachingSummary")) {
                    obj.optString("coachingSummary").take(1200)
                } else {
                    null
                }
                val highlight = if (obj.has("coachingHighlight") && !obj.isNull("coachingHighlight")) {
                    obj.optString("coachingHighlight").take(400)
                } else {
                    null
                }
                val sensorRaw = obj.optString("sensorSource", "SENSORS")
                val safeSensor = if (sensorRaw == "GPS_AND_SENSORS") "GPS_AND_SENSORS" else "SENSORS"

                add(
                    DriveEntity(
                        id = 0L,
                        startedAtMs = startedAtMs,
                        durationSec = obj.optLong("durationSec", 0L).coerceIn(0L, 86400L),
                        distanceKm = obj.optDouble("distanceKm", 0.0).coerceIn(0.0, 5000.0),
                        avgSpeedKmh = obj.optDouble("avgSpeedKmh", 0.0).coerceIn(0.0, 350.0),
                        maxSpeedKmh = obj.optDouble("maxSpeedKmh", 0.0).coerceIn(0.0, 350.0),
                        ecoScore = obj.optLong("ecoScore", 100L).coerceIn(0L, 100L),
                        harshAccelCount = obj.optLong("harshAccelCount", 0L).coerceIn(0L, 1000L),
                        harshBrakeCount = obj.optLong("harshBrakeCount", 0L).coerceIn(0L, 1000L),
                        sharpTurnCount = obj.optLong("sharpTurnCount", 0L).coerceIn(0L, 1000L),
                        peakAccelG = obj.optDouble("peakAccelG", 0.0).coerceIn(0.0, 10.0),
                        peakBrakeG = obj.optDouble("peakBrakeG", 0.0).coerceIn(0.0, 10.0),
                        peakLateralG = obj.optDouble("peakLateralG", 0.0).coerceIn(0.0, 10.0),
                        sensorSource = safeSensor,
                        eventsJson = eventsArray.toString(),
                        coachingSummary = summary,
                        coachingHighlight = highlight,
                        coachingTipsJson = tipsArray.toString(),
                        estimatedFuelSavedPct = fuelSaved,
                        createdAtMs = obj.optLong("createdAtMs", now),
                        updatedAtMs = obj.optLong("updatedAtMs", now)
                    )
                )
            }
        }
    }

    private fun readEntitiesFromSqliteBytes(bytes: ByteArray): List<DriveEntity> {
        val tempFile = File(appContext.cacheDir, "import_temp_${System.currentTimeMillis()}.db")
        return try {
            FileOutputStream(tempFile).use { it.write(bytes) }
            val sqlite = SQLiteDatabase.openDatabase(
                tempFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            )
            sqlite.use { db ->
                val cursor = db.rawQuery(
                    """
                    SELECT startedAtMs, durationSec, distanceKm, avgSpeedKmh, maxSpeedKmh,
                           ecoScore, harshAccelCount, harshBrakeCount, sharpTurnCount,
                           peakAccelG, peakBrakeG, peakLateralG, sensorSource, eventsJson,
                           coachingSummary, coachingHighlight, coachingTipsJson,
                           estimatedFuelSavedPct, createdAtMs, updatedAtMs
                    FROM drives
                    """.trimIndent(),
                    null
                )
                cursor.use { c ->
                    buildList {
                        while (c.moveToNext()) {
                            val fuelIdx = 17
                            val summaryIdx = 14
                            val highlightIdx = 15
                            add(
                                DriveEntity(
                                    id = 0L,
                                    startedAtMs = c.getLong(0).coerceAtLeast(1L),
                                    durationSec = c.getLong(1).coerceIn(0L, 86400L),
                                    distanceKm = c.getDouble(2).coerceIn(0.0, 5000.0),
                                    avgSpeedKmh = c.getDouble(3).coerceIn(0.0, 350.0),
                                    maxSpeedKmh = c.getDouble(4).coerceIn(0.0, 350.0),
                                    ecoScore = c.getLong(5).coerceIn(0L, 100L),
                                    harshAccelCount = c.getLong(6).coerceIn(0L, 1000L),
                                    harshBrakeCount = c.getLong(7).coerceIn(0L, 1000L),
                                    sharpTurnCount = c.getLong(8).coerceIn(0L, 1000L),
                                    peakAccelG = c.getDouble(9).coerceIn(0.0, 10.0),
                                    peakBrakeG = c.getDouble(10).coerceIn(0.0, 10.0),
                                    peakLateralG = c.getDouble(11).coerceIn(0.0, 10.0),
                                    sensorSource = c.getString(12) ?: "SENSORS",
                                    eventsJson = c.getString(13) ?: "[]",
                                    coachingSummary = if (c.isNull(summaryIdx)) null else c.getString(summaryIdx),
                                    coachingHighlight = if (c.isNull(highlightIdx)) null else c.getString(highlightIdx),
                                    coachingTipsJson = c.getString(16) ?: "[]",
                                    estimatedFuelSavedPct = if (c.isNull(fuelIdx)) null else c.getDouble(fuelIdx),
                                    createdAtMs = c.getLong(18),
                                    updatedAtMs = c.getLong(19)
                                )
                            )
                        }
                    }
                }
            }
        } finally {
            tempFile.delete()
        }
    }
}
