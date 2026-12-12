// Settings › Forecast › Summary: Gemini Nano, on the phone, through ML Kit's GenAI Prompt API (as mi. Budget uses it).
// The model belongs to the phone (Android's AICore service): mi. Weather downloads and stores nothing itself, and nothing
// leaves the phone. Phones without AICore (most before 2024) can't have it, and the setting says so.
package com.jlees.miweather.summary

import com.jlees.miweather.R

import com.jlees.miweather.ui.common.str

import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.ModelPreference
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import com.google.mlkit.genai.prompt.generationConfig
import com.google.mlkit.genai.prompt.modelConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Gemini Nano on this phone. [UNKNOWN]: AICore didn't answer this time (busy, updating), not the same as unsupported. */
enum class NanoStatus { UNSUPPORTED, NEEDS_DOWNLOAD, DOWNLOADING, READY, UNKNOWN }

/**
 * Which model to use, from AICore's answer about each (best model first; null = couldn't ask): the best answer wins
 * (ready, then being fetched, then fetchable), the earlier model on a tie; "unsupported" only when every model answered.
 * Returns the status and the model's index. (mi. Budget's rule.)
 */
internal fun pickNano(answers: List<NanoStatus?>): Pair<NanoStatus, Int> {
    fun rank(s: NanoStatus) = when (s) { NanoStatus.READY -> 4; NanoStatus.DOWNLOADING -> 3; NanoStatus.NEEDS_DOWNLOAD -> 2; NanoStatus.UNSUPPORTED -> 1; NanoStatus.UNKNOWN -> 0 }
    val best = answers.withIndex().filter { it.value != null }.maxByOrNull { rank(it.value!!) * 10 - it.index } ?: return NanoStatus.UNKNOWN to 0
    if (best.value == NanoStatus.UNSUPPORTED && answers.any { it == null }) return NanoStatus.UNKNOWN to 0
    return best.value!! to best.index
}

class WeatherNano(private val context: android.content.Context) {
    // ML Kit's own setup, no longer done at launch (the manifest removes it): here, the first time it's needed
    init { runCatching { com.google.mlkit.common.MlKit.initialize(context.applicationContext) } }

    // the full model first (it writes best), then the fast one, since a phone can offer only one of them
    private val clients = listOf(ModelPreference.FULL, ModelPreference.FAST).map { p ->
        lazy { Generation.getClient(generationConfig { modelConfig = modelConfig { preference = p } }) }
    }
    @Volatile private var chosen = 0
    private val model get() = clients[chosen].value

    /** The clients made, let go (the app's screen gone). */
    fun close() = clients.forEach { if (it.isInitialized()) runCatching { it.value.close() } }

    /** Asks AICore about each model and keeps the best answer; a failed check is UNKNOWN, never "unsupported". */
    suspend fun status(): NanoStatus {
        val aiCore = runCatching { context.packageManager.getApplicationInfo("com.google.android.aicore", 0).enabled }.getOrDefault(false)
        if (!aiCore) return NanoStatus.UNSUPPORTED
        val answers = mutableListOf<NanoStatus?>()
        for (client in clients) {
            answers += check(client)
            if (answers.last() == NanoStatus.READY) break
        }
        val (result, at) = pickNano(answers)
        if (result != NanoStatus.UNKNOWN) chosen = at
        return result
    }

    private suspend fun check(client: Lazy<GenerativeModel>): NanoStatus? = try {
        kotlinx.coroutines.withTimeoutOrNull(15_000L) { client.value.checkStatus() }?.let { code ->
            when (code) {
                FeatureStatus.AVAILABLE -> NanoStatus.READY
                FeatureStatus.DOWNLOADABLE -> NanoStatus.NEEDS_DOWNLOAD
                FeatureStatus.DOWNLOADING -> NanoStatus.DOWNLOADING
                FeatureStatus.UNAVAILABLE -> NanoStatus.UNSUPPORTED
                else -> null
            }
        }
    } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Throwable) { null }

    /** Asks the phone to fetch Gemini Nano: its progress ("120 MB downloaded"), then "done" or "failed". */
    fun download(): Flow<String> = model.download().map { s ->
        when (s) {
            is DownloadStatus.DownloadStarted -> str(R.string.starting)
            is DownloadStatus.DownloadProgress -> str(R.string.x_mb_downloaded, s.totalBytesDownloaded / 1_000_000)
            DownloadStatus.DownloadCompleted -> "done"
            is DownloadStatus.DownloadFailed -> "failed"
        }
    }

    /** Gemini Nano's answer to [prompt], or null when it couldn't (a stuck answer gives up after 20 seconds). */
    suspend fun write(prompt: String): String? = try {
        kotlinx.coroutines.withTimeoutOrNull(20_000L) {
            model.generateContent(generateContentRequest(TextPart(prompt)) { temperature = 0.3f; topK = 10; maxOutputTokens = 160 }).candidates.firstOrNull()?.text
        }
    } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Throwable) { null }
}
