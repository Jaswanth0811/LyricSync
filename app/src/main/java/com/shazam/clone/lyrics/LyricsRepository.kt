package com.shazam.clone.lyrics

import com.shazam.clone.data.Storage
import com.shazam.clone.model.AppSettings
import com.shazam.clone.model.LyricsResult
import com.shazam.clone.model.LyricsSourceId
import com.shazam.clone.model.TrackItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

data class LyricsSearchUpdate(
    val winner: LyricsResult? = null,
    val recommendedSource: LyricsSourceId? = null,
    val alternatives: Map<LyricsSourceId, LyricsResult> = emptyMap(),
    val tryingSource: LyricsSourceId? = null,
    val completed: Boolean = false,
)

class LyricsRepository(private val storage: Storage) {

    suspend fun resolveLyrics(
        track: TrackItem,
        settings: AppSettings,
        forcedSource: LyricsSourceId? = null,
        onProgress: (LyricsSearchUpdate) -> Unit = {},
    ): LyricsSearchUpdate = withContext(Dispatchers.IO) {
        val enabledOrdered = if (forcedSource != null) {
            listOf(forcedSource)
        } else {
            settings.lyricsSources.filter { it.enabled }.map { it.source }
        }
        if (enabledOrdered.isEmpty()) {
            val done = LyricsSearchUpdate(completed = true)
            onProgress(done)
            return@withContext done
        }

        val orderIndex = enabledOrdered.withIndex().associate { (i, src) -> src to i }

        fun sortAlternatives(map: Map<LyricsSourceId, LyricsResult>): Map<LyricsSourceId, LyricsResult> {
            val sortedEntries = map.entries.sortedWith(
                compareByDescending<Map.Entry<LyricsSourceId, LyricsResult>> {
                    if (settings.prioritizeSyllableLyrics) it.value.timingType.rank else 0
                }.thenBy {
                    orderIndex[it.key] ?: Int.MAX_VALUE
                }
            )
            return LinkedHashMap<LyricsSourceId, LyricsResult>(sortedEntries.size).apply {
                sortedEntries.forEach { put(it.key, it.value) }
            }
        }

        fun pickBest(map: Map<LyricsSourceId, LyricsResult>): LyricsResult? {
            if (map.isEmpty()) return null
            if (forcedSource != null) return map[forcedSource]
            return if (settings.prioritizeSyllableLyrics) {
                // Strictly prefer SYLLABLE (3) > WORD (2) > LINE (1) > PLAIN (0), ties broken by user's drag order
                map.values.maxWithOrNull(
                    compareBy<LyricsResult> { it.timingType.rank }
                        .thenByDescending { -(orderIndex[it.source] ?: Int.MAX_VALUE) }
                )
            } else {
                // Respect exact user drag order: first source with lyrics wins
                enabledOrdered.firstNotNullOfOrNull { map[it] }
            }
        }

        if (forcedSource != null) {
            onProgress(LyricsSearchUpdate(tryingSource = forcedSource, completed = false))
            val cached = storage.loadCachedLyrics(track.cacheKey, forcedSource)
            val result = cached ?: LyricsProviders.fetch(
                source = forcedSource,
                track = track,
                betterLyricsApiKey = settings.betterLyricsApiKey,
            )?.also {
                storage.saveCachedLyrics(track.cacheKey, forcedSource, it)
            }
            val map = if (result != null) mapOf(forcedSource to result) else emptyMap()
            val done = LyricsSearchUpdate(
                winner = result,
                recommendedSource = result?.source,
                alternatives = map,
                tryingSource = null,
                completed = true,
            )
            onProgress(done)
            return@withContext done
        }

        // Fetch ALL enabled sources concurrently (bounded to 4 in flight) so:
        // 1. First usable match renders immediately
        // 2. Syllable/Word matches ALWAYS beat Line/Plain matches (never aborting too early)
        // 3. Every available version is collected for the in-song Sources version picker
        val mutex = Mutex()
        val semaphore = Semaphore(4)
        val collected = mutableMapOf<LyricsSourceId, LyricsResult>()
        var lastTrying: LyricsSourceId? = enabledOrdered.firstOrNull()

        onProgress(
            LyricsSearchUpdate(
                winner = null,
                recommendedSource = null,
                alternatives = emptyMap(),
                tryingSource = lastTrying,
                completed = false,
            )
        )

        coroutineScope {
            enabledOrdered.map { source ->
                async {
                    semaphore.withPermit {
                        mutex.withLock {
                            lastTrying = source
                            onProgress(
                                LyricsSearchUpdate(
                                    winner = pickBest(collected),
                                    recommendedSource = pickBest(collected)?.source,
                                    alternatives = sortAlternatives(collected),
                                    tryingSource = lastTrying,
                                    completed = false,
                                )
                            )
                        }

                        val cached = storage.loadCachedLyrics(track.cacheKey, source)
                        val result = cached ?: LyricsProviders.fetch(
                            source = source,
                            track = track,
                            betterLyricsApiKey = settings.betterLyricsApiKey,
                        )?.also {
                            storage.saveCachedLyrics(track.cacheKey, source, it)
                        }

                        if (result != null) {
                            mutex.withLock {
                                collected[source] = result
                                val best = pickBest(collected)
                                onProgress(
                                    LyricsSearchUpdate(
                                        winner = best,
                                        recommendedSource = best?.source,
                                        alternatives = sortAlternatives(collected),
                                        tryingSource = lastTrying,
                                        completed = false,
                                    )
                                )
                            }
                        }
                    }
                }
            }.awaitAll()
        }

        val sortedFinal = sortAlternatives(collected)
        val bestFinal = pickBest(sortedFinal)
        val finalUpdate = LyricsSearchUpdate(
            winner = bestFinal,
            recommendedSource = bestFinal?.source,
            alternatives = sortedFinal,
            tryingSource = null,
            completed = true,
        )
        onProgress(finalUpdate)
        finalUpdate
    }
}
