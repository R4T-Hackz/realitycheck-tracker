package com.tracker.realitycheck.report

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.tracker.realitycheck.model.ActivityReport
import com.tracker.realitycheck.model.Formatters
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

data class GeminiAnalysisResult(
    val reportText: String?,
    val errorMessage: String? = null
)

object GeminiReportAnalyzer {
    private const val DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com"

    private val defaultClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val gson = Gson()

    fun analyzeSessionWithGemini(
        report: ActivityReport,
        apiKey: String,
        model: String,
        baseUrl: String = DEFAULT_BASE_URL,
        httpClient: OkHttpClient = defaultClient
    ): GeminiAnalysisResult {
        val cleanKey = apiKey.trim()
        val cleanModel = model.trim().ifBlank { "gemini-2.5-flash" }
        if (cleanKey.isBlank()) {
            return GeminiAnalysisResult(null, "No Gemini API key configured.")
        }

        val prompt = buildImprovementPrompt(report)
        val payload = buildPayloadJson(prompt)
        val cleanBase = baseUrl.trimEnd('/')
        val endpoint = "$cleanBase/v1beta/models/$cleanModel:generateContent"

        val request = Request.Builder()
            .url(endpoint)
            .header("x-goog-api-key", cleanKey)
            .header("Content-Type", "application/json")
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        return try {
            httpClient.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val errDetail = extractErrorMessage(body)
                    val friendly = when (resp.code) {
                        401, 403 -> "Invalid or unauthorized Gemini API key (HTTP ${resp.code}). Local logs remain safe."
                        400 -> if (errDetail.contains("API key", ignoreCase = true)) {
                            "Invalid Gemini API key: $errDetail"
                        } else {
                            "Gemini rejected request (HTTP 400): ${errDetail.ifBlank { "Bad request" }}"
                        }
                        429 -> "Gemini rate limit exceeded (HTTP 429). Please retry later; local logs are saved."
                        in 500..599 -> "Gemini service temporarily unavailable (HTTP ${resp.code}). Local logs and offline report are safe."
                        else -> "Gemini API error (HTTP ${resp.code}): ${errDetail.ifBlank { "Unexpected status" }}"
                    }
                    return GeminiAnalysisResult(null, friendly)
                }

                val parsed = parseResponseOrError(body)
                parsed
            }
        } catch (_: SocketTimeoutException) {
            GeminiAnalysisResult(null, "Gemini request timed out. Local logs and offline report are safe.")
        } catch (_: InterruptedIOException) {
            GeminiAnalysisResult(null, "Gemini request timed out or was interrupted. Local logs remain safe.")
        } catch (_: UnknownHostException) {
            GeminiAnalysisResult(null, "No internet connection. Local logs and offline report are safely stored.")
        } catch (_: ConnectException) {
            GeminiAnalysisResult(null, "Could not reach Gemini server. Local logs remain safe.")
        } catch (ex: Throwable) {
            GeminiAnalysisResult(null, "Gemini analysis failed: ${ex.message ?: "Unknown network error"}")
        }
    }

    internal fun buildPayloadJson(prompt: String): String {
        val parts = JsonArray().apply {
            add(JsonObject().apply {
                addProperty("text", prompt)
            })
        }
        val root = JsonObject().apply {
            add("contents", JsonArray().apply {
                add(JsonObject().apply {
                    addProperty("role", "user")
                    add("parts", parts)
                })
            })
            add("generationConfig", JsonObject().apply {
                addProperty("temperature", 0.35)
                addProperty("maxOutputTokens", 1600)
            })
        }
        return gson.toJson(root)
    }

    internal fun parseResponseText(responseJson: String): String? =
        parseResponseOrError(responseJson).reportText

    internal fun parseResponseOrError(responseJson: String): GeminiAnalysisResult {
        if (responseJson.isBlank()) {
            return GeminiAnalysisResult(null, "Gemini returned an empty response.")
        }
        val obj = runCatching { gson.fromJson(responseJson, JsonObject::class.java) }.getOrNull()
            ?: return GeminiAnalysisResult(null, "Received malformed JSON from Gemini.")

        val candidates = obj.getAsJsonArray("candidates")
            ?: return GeminiAnalysisResult(null, "Gemini response contained no candidates.")
        val first = candidates.firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject
            ?: return GeminiAnalysisResult(null, "Gemini returned an empty candidate list.")

        val finishReason = first.get("finishReason")?.asString.orEmpty()
        val content = first.getAsJsonObject("content")
        val parts = content?.getAsJsonArray("parts")
        val joined = parts?.mapNotNull { el ->
            if (el.isJsonObject) el.asJsonObject.get("text")?.asString else null
        }?.joinToString("\n")?.trim().orEmpty()

        return if (joined.isNotBlank()) {
            GeminiAnalysisResult(joined, null)
        } else if (finishReason.isNotBlank()) {
            GeminiAnalysisResult(null, "Gemini returned no text (finishReason=$finishReason).")
        } else {
            GeminiAnalysisResult(null, "Gemini returned an empty response.")
        }
    }

    internal fun extractErrorMessage(responseJson: String): String {
        return runCatching {
            val obj = gson.fromJson(responseJson, JsonObject::class.java)
            obj.getAsJsonObject("error")?.get("message")?.asString.orEmpty()
        }.getOrDefault("")
    }

    internal fun buildImprovementPrompt(report: ActivityReport): String = buildString {
        appendLine("You are an analytical personal productivity coach.")
        appendLine("Below is a user's 24-hour Android app usage and optional Accessibility context text summary (lightweight JSON logs, no screenshots), paired with their self-reported estimate of how they spent the day.")
        appendLine("Generate a detailed daily productivity improvement report that clearly explains what actually happened vs. what they estimated, and specifically tells them what they SHOULD HAVE DONE INSTEAD during wasted or fragmented time blocks.")
        appendLine()
        appendLine("=== 24-HOUR OVERVIEW ===")
        appendLine("Active Screen Time: ${Formatters.formatDurationMinutes(report.totalActiveScreenMinutes)}")
        appendLine("Self-Reported Estimate: ${Formatters.formatDurationMinutes(report.totalEstimatedScreenMinutes)}")
        appendLine("Net Gap (Actual - Estimate): ${Formatters.formatSignedMinutes(report.netEstimateDeltaMinutes)}")
        appendLine("Estimate Accuracy Score: ${report.estimateAccuracyScore}%")
        appendLine("Screen Off Time: ${Formatters.formatDurationMinutes(report.totalScreenOffMinutes)}")
        appendLine("Context Switches: ${report.contextSwitches} · Longest Focus Block: ${Formatters.formatDurationMinutes(report.longestFocusMinutes)} (${report.longestFocusApp})")
        report.deviceWellbeing?.takeIf { it.hasUsagePermission }?.let { wb ->
            val osScreenMin = wb.totalScreenTimeMs / 60_000.0
            appendLine()
            appendLine("=== DEVICE WELLBEING TELEMETRY (OS USAGE EVENTS) ===")
            appendLine("OS Foreground Screen Time: ${Formatters.formatDurationMinutes(osScreenMin)} (vs. Self-Reported Estimate ${Formatters.formatDurationMinutes(report.totalEstimatedScreenMinutes)})")
            appendLine("Phone Unlocks: ${wb.phoneUnlocks} · App Launches: ${wb.totalAppLaunches} · Screen On/Off: ${wb.screenOnCount}/${wb.screenOffCount}")
            if (wb.notificationAccessGranted) {
                appendLine("Notifications Received (count only): ${wb.totalNotifications}")
            }
        }
        if (report.dailyIntentNote.isNotBlank()) {
            appendLine("User's Self-Reported Note: \"${report.dailyIntentNote}\"")
        }
        appendLine()
        appendLine("=== CATEGORY COMPARISON (ESTIMATED vs ACTUAL) ===")
        report.categoryComparisons.forEach { c ->
            appendLine("- ${c.category.displayName}: Est=${Formatters.formatDurationMinutes(c.estimatedMinutes)}, Actual=${Formatters.formatDurationMinutes(c.actualMinutes)}, Delta=${Formatters.formatSignedMinutes(c.deltaMinutes)}")
        }
        appendLine()
        appendLine("=== TOP APPS & TEXT CONTEXT ===")
        report.appBreakdowns.take(15).forEach { app ->
            val estStr = app.estimatedMinutes?.let { Formatters.formatDurationMinutes(it) } ?: "none"
            val kw = if (app.topKeywords.isEmpty()) "none" else app.topKeywords.joinToString(", ")
            val ctx = if (app.sampleContexts.isEmpty()) "" else " | Samples: ${app.sampleContexts.joinToString(" ; ")}"
            appendLine("- ${app.appLabel} (${app.category.shortLabel}): ${Formatters.formatDurationMinutes(app.actualMinutes)}, est=$estStr, switches=${app.switchCount}, topics=[$kw]$ctx")
        }
        appendLine()
        appendLine("=== HOURLY TIMELINE ===")
        report.hourlySummaries.take(24).forEach { h ->
            appendLine("- ${h.hourLabel}: ${h.narrative}")
        }
        appendLine()
        appendLine("=== REQUIRED REPORT SECTIONS ===")
        appendLine("1. **Reality vs. Your Estimate**: Highlight where your time perception matched reality and your biggest blind spots.")
        appendLine("2. **What You Should Have Done Instead**: Identify the specific low-value apps, hours, and fragmented context-switching bursts above, and state concretely what higher-leverage activity or workflow you should have done instead during those windows.")
        appendLine("3. **Focus & Context-Switching Diagnosis**: Diagnose attention fragmentation using exact switch counts and longest streak data.")
        appendLine("4. **Tomorrow's Concrete Improvement Rules**: Provide 4 specific, actionable rules (time budgets, batching windows, app cutoffs) tailored to these exact apps.")
    }
}
