package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.DriveEventRecord
import com.example.data.DriveSession
import org.json.JSONArray
import org.json.JSONObject

@Entity(tableName = "drives")
data class DriveEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val startedAtMs: Long,
    val durationSec: Long,
    val distanceKm: Double,
    val avgSpeedKmh: Double,
    val maxSpeedKmh: Double,
    val ecoScore: Long,
    val harshAccelCount: Long,
    val harshBrakeCount: Long,
    val sharpTurnCount: Long,
    val peakAccelG: Double,
    val peakBrakeG: Double,
    val peakLateralG: Double,
    val sensorSource: String,
    val eventsJson: String,
    val coachingSummary: String?,
    val coachingHighlight: String?,
    val coachingTipsJson: String,
    val estimatedFuelSavedPct: Double?,
    val createdAtMs: Long,
    val updatedAtMs: Long
) {
    fun toDomain(): DriveSession = DriveSession(
        id = id,
        startedAtMs = startedAtMs,
        durationSec = durationSec,
        distanceKm = distanceKm,
        avgSpeedKmh = avgSpeedKmh,
        maxSpeedKmh = maxSpeedKmh,
        ecoScore = ecoScore,
        harshAccelCount = harshAccelCount,
        harshBrakeCount = harshBrakeCount,
        sharpTurnCount = sharpTurnCount,
        peakAccelG = peakAccelG,
        peakBrakeG = peakBrakeG,
        peakLateralG = peakLateralG,
        sensorSource = sensorSource,
        events = decodeEvents(eventsJson),
        coachingSummary = coachingSummary,
        coachingHighlight = coachingHighlight,
        coachingTips = decodeTips(coachingTipsJson),
        estimatedFuelSavedPct = estimatedFuelSavedPct,
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs
    )

    companion object {
        fun fromDomain(session: DriveSession): DriveEntity = DriveEntity(
            id = session.id,
            startedAtMs = session.startedAtMs.coerceAtLeast(1L),
            durationSec = session.durationSec.coerceIn(0L, 86400L),
            distanceKm = session.distanceKm.coerceIn(0.0, 5000.0),
            avgSpeedKmh = session.avgSpeedKmh.coerceIn(0.0, 350.0),
            maxSpeedKmh = session.maxSpeedKmh.coerceIn(0.0, 350.0),
            ecoScore = session.ecoScore.coerceIn(0L, 100L),
            harshAccelCount = session.harshAccelCount.coerceIn(0L, 1000L),
            harshBrakeCount = session.harshBrakeCount.coerceIn(0L, 1000L),
            sharpTurnCount = session.sharpTurnCount.coerceIn(0L, 1000L),
            peakAccelG = session.peakAccelG.coerceIn(0.0, 10.0),
            peakBrakeG = session.peakBrakeG.coerceIn(0.0, 10.0),
            peakLateralG = session.peakLateralG.coerceIn(0.0, 10.0),
            sensorSource = if (session.sensorSource == "GPS_AND_SENSORS") "GPS_AND_SENSORS" else "SENSORS",
            eventsJson = encodeEvents(session.events),
            coachingSummary = session.coachingSummary?.take(1200),
            coachingHighlight = session.coachingHighlight?.take(400),
            coachingTipsJson = encodeTips(session.coachingTips),
            estimatedFuelSavedPct = session.estimatedFuelSavedPct?.coerceIn(0.0, 50.0),
            createdAtMs = session.createdAtMs,
            updatedAtMs = session.updatedAtMs
        )

        fun encodeEvents(events: List<DriveEventRecord>): String {
            val array = JSONArray()
            events.take(50).forEach { ev ->
                array.put(
                    JSONObject().apply {
                        put("type", ev.type)
                        put("intensityG", ev.intensityG.coerceIn(0.0, 10.0))
                        put("speedKmh", ev.speedKmh.coerceIn(0.0, 350.0))
                        put("offsetSec", ev.offsetSec.coerceAtLeast(0L))
                    }
                )
            }
            return array.toString()
        }

        fun decodeEvents(json: String): List<DriveEventRecord> = try {
            val array = JSONArray(json)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    add(
                        DriveEventRecord(
                            type = obj.optString("type", "HARSH_ACCEL"),
                            intensityG = obj.optDouble("intensityG", 0.0),
                            speedKmh = obj.optDouble("speedKmh", 0.0),
                            offsetSec = obj.optLong("offsetSec", 0L)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }

        fun encodeTips(tips: List<String>): String {
            val array = JSONArray()
            tips.take(8).forEach { tip ->
                val cleaned = tip.trim().take(500)
                if (cleaned.isNotEmpty()) array.put(cleaned)
            }
            return array.toString()
        }

        fun decodeTips(json: String): List<String> = try {
            val array = JSONArray(json)
            buildList {
                for (i in 0 until array.length()) {
                    val value = array.optString(i).trim()
                    if (value.isNotEmpty()) add(value)
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
