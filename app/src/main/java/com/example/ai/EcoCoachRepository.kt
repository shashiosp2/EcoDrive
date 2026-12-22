package com.example.ai

import android.util.Log
import com.example.data.DriveSession
import com.example.data.EcoCoachingResult
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.Locale

private const val TAG = "EcoCoachRepository"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

class EcoCoachRepository {
    private val coachingSchema = Schema.obj(
        properties = mapOf(
            "summary" to Schema.string(
                description = "A concise 2-sentence coaching summary evaluating how smooth and eco-friendly the drive was."
            ),
            "highlight" to Schema.string(
                description = "One specific positive observation from the trip metrics."
            ),
            "tips" to Schema.array(
                items = Schema.string(),
                description = "3 to 5 practical, actionable eco-driving tips directly tied to the drive's acceleration, braking, cornering, and speed data."
            ),
            "estimatedFuelSavedPct" to Schema.double(
                description = "Realistic estimated fuel or EV energy savings percentage (between 2.0 and 22.0) if the driver follows these tips."
            )
        )
    )

    private val coachSystemInstruction = content {
        text(
            "You are an encouraging, concise eco-driving coach. " +
                "Analyze real-world driving telemetry and give practical, safety-first advice " +
                "to reduce fuel consumption, tire/brake wear, and emissions. " +
                "Always tailor tips directly to the numbers provided. Keep tips under 18 words each."
        )
    }

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = coachingSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = coachSystemInstruction
        )
    }

    private val fallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = coachSystemInstruction
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase(Locale.ROOT)
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun generateEcoCoaching(session: DriveSession): Result<EcoCoachingResult> {
        val eventSummary = if (session.events.isEmpty()) {
            "No rash driving alerts triggered."
        } else {
            session.events.take(15).joinToString(separator = "; ") { event ->
                String.format(
                    Locale.US,
                    "%s at %.2fG (%.0f km/h, +%ds)",
                    event.eventType.label,
                    event.intensityG,
                    event.speedKmh,
                    event.offsetSec
                )
            }
        }

        val prompt = String.format(
            Locale.US,
            """
            Analyze this completed drive and generate eco-friendly driving tips:
            - Duration: %d seconds
            - Distance: %.2f km
            - Average Speed: %.1f km/h
            - Max Speed: %.1f km/h
            - Eco Score: %d / 100
            - Harsh Acceleration events: %d (peak %.2f G)
            - Hard Braking events: %d (peak %.2f G)
            - Sharp Cornering events: %d (peak %.2f G)
            - Telemetry source: %s
            - Sample event timeline: %s
            """.trimIndent(),
            session.durationSec,
            session.distanceKm,
            session.avgSpeedKmh,
            session.maxSpeedKmh,
            session.ecoScore,
            session.harshAccelCount,
            session.peakAccelG,
            session.harshBrakeCount,
            session.peakBrakeG,
            session.sharpTurnCount,
            session.peakLateralG,
            session.sensorSource,
            eventSummary
        )

        return try {
            val jsonString = runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString()
            }

            if (jsonString.isBlank()) {
                return Result.failure(IllegalStateException("Eco coach returned an empty response."))
            }

            val json = JSONObject(jsonString)
            val summary = json.getString("summary").trim()
            val highlight = json.optString("highlight", "Completed trip safely.").trim()
            val tipsArray = json.getJSONArray("tips")
            val tips = (0 until tipsArray.length())
                .map { tipsArray.getString(it).trim() }
                .filter { it.isNotEmpty() }
                .take(5)
            val estimatedFuelSavedPct = json.optDouble("estimatedFuelSavedPct", 5.0)
                .coerceIn(0.0, 50.0)

            Result.success(
                EcoCoachingResult(
                    summary = summary,
                    highlight = highlight,
                    tips = tips,
                    estimatedFuelSavedPct = estimatedFuelSavedPct
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Eco coaching generation timed out after fallback attempt", e)
            Result.failure(IllegalStateException("Coaching request timed out. Please retry."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to generate eco coaching tips", e)
            Result.failure(e)
        }
    }
}
