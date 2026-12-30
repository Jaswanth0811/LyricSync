package com.shazam.clone.lyrics

import android.icu.text.Transliterator
import android.os.Build
import com.shazam.clone.data.NetworkClient
import com.shazam.clone.data.Storage
import com.shazam.clone.model.LyricLine
import com.shazam.clone.model.LyricWord
import com.shazam.clone.model.LyricsResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.URLEncoder

class LyricsTransformService(private val storage: Storage) {

    fun needsRomanization(result: LyricsResult): Boolean {
        return result.lines.any { line ->
            !line.romanized.isNullOrBlank() || hasNonLatinScript(line.text)
        }
    }

    /**
     * Synchronously returns an embedded romanization list if the lyrics source already shipped
     * official `<transliterations>` (zero latency, zero network calls).
     */
    fun embeddedRomanization(result: LyricsResult): List<String>? {
        if (result.lines.none { !it.romanized.isNullOrBlank() }) return null
        return result.lines.map { it.romanized.orEmpty() }
    }

    /**
     * Synchronously returns embedded English translations if the lyrics source shipped
     * official `<translations>`.
     */
    fun embeddedTranslation(result: LyricsResult, targetLangCode: String): List<String>? {
        val base = targetLangCode.trim().substringBefore("-").lowercase().ifBlank { "en" }
        if (base != "en") return null
        if (result.lines.none { !it.translated.isNullOrBlank() }) return null
        return result.lines.map { it.translated.orEmpty() }
    }

    suspend fun romanize(
        trackKey: String,
        result: LyricsResult,
    ): List<String>? = withContext(Dispatchers.IO) {
        if (!needsRomanization(result)) return@withContext null

        // Priority #1: Official embedded TTML <transliterations> (Apple Music / lrc.red)
        val embedded = result.lines.map { it.romanized.orEmpty() }
        val hasEmbedded = embedded.any { it.isNotBlank() }
        val missingNonLatin = result.lines.indices.filter { idx ->
            embedded[idx].isBlank() && hasNonLatinScript(result.lines[idx].text)
        }
        if (hasEmbedded && missingNonLatin.isEmpty()) {
            return@withContext embedded
        }

        val cacheKey = "$trackKey::${result.source.id}::rm2"
        storage.loadTransformCache(cacheKey)?.let { cached ->
            if (cached.size == result.lines.size && cached.any { it.isNotBlank() }) {
                return@withContext cached
            }
        }

        val rawLines = result.lines.map { it.text }
        val finalLines: List<String>? = if (hasEmbedded) {
            // Keep official embedded romanization and fill only missing non-Latin lines
            val merged = embedded.toMutableList()
            val subsetTexts = missingNonLatin.map { rawLines[it] }
            val fetched = fetchRomanizedInChunks(subsetTexts) ?: offlineTransliterate(subsetTexts)
            if (fetched != null && fetched.size == subsetTexts.size) {
                missingNonLatin.forEachIndexed { subIdx, lineIdx ->
                    if (fetched[subIdx].isNotBlank()) merged[lineIdx] = fetched[subIdx]
                }
            }
            merged
        } else {
            // Only send non-Latin lines so Google Translate dt=rm never drops English lines or collapses blank rows
            val nonLatinIndices = result.lines.indices.filter { hasNonLatinScript(rawLines[it]) }
            val subsetTexts = nonLatinIndices.map { rawLines[it] }
            val online = fetchRomanizedInChunks(subsetTexts)
            val resolvedSubset = if (online != null && online.size == subsetTexts.size && online.any { it.isNotBlank() }) {
                online
            } else {
                offlineTransliterate(subsetTexts)
            }
            if (resolvedSubset != null && resolvedSubset.size == subsetTexts.size) {
                val out = MutableList(rawLines.size) { "" }
                nonLatinIndices.forEachIndexed { subIdx, lineIdx ->
                    out[lineIdx] = resolvedSubset[subIdx]
                }
                out
            } else {
                null
            }
        }

        if (finalLines != null && finalLines.any { it.isNotBlank() }) {
            storage.saveTransformCache(cacheKey, finalLines)
        }
        finalLines
    }

    suspend fun translate(
        trackKey: String,
        result: LyricsResult,
        targetLangCode: String,
    ): List<String>? = withContext(Dispatchers.IO) {
        val lang = targetLangCode.trim().ifBlank { "en" }
        val targetBase = lang.substringBefore("-").lowercase()

        // Priority #1: Official embedded TTML <translations> when target language is English
        if (targetBase == "en") {
            val embedded = result.lines.map { it.translated.orEmpty() }
            if (embedded.any { it.isNotBlank() }) {
                val nonLatinMissing = result.lines.indices.filter { idx ->
                    embedded[idx].isBlank() && hasNonLatinScript(result.lines[idx].text)
                }
                if (nonLatinMissing.isEmpty()) {
                    return@withContext embedded
                }
                val cacheKey = "$trackKey::${result.source.id}::tr2::$lang"
                storage.loadTransformCache(cacheKey)?.let { cached ->
                    if (cached.size == result.lines.size && cached.any { it.isNotBlank() }) {
                        return@withContext cached
                    }
                }
                val merged = embedded.toMutableList()
                val subsetTexts = nonLatinMissing.map { result.lines[it].text }
                val fetched = fetchTranslatedInChunks(subsetTexts, lang)
                if (fetched != null && fetched.size == subsetTexts.size) {
                    nonLatinMissing.forEachIndexed { subIdx, lineIdx ->
                        if (fetched[subIdx].isNotBlank()) merged[lineIdx] = fetched[subIdx]
                    }
                }
                if (merged.any { it.isNotBlank() }) {
                    storage.saveTransformCache(cacheKey, merged)
                }
                return@withContext merged
            }
        }

        val cacheKey = "$trackKey::${result.source.id}::tr2::$lang"
        storage.loadTransformCache(cacheKey)?.let { cached ->
            if (cached.size == result.lines.size && cached.any { it.isNotBlank() }) {
                return@withContext cached
            }
        }

        val rawLines = result.lines.map { it.text }
        val translated = fetchTranslatedInChunks(rawLines, lang) ?: return@withContext null
        if (translated.size == rawLines.size && translated.any { it.isNotBlank() }) {
            storage.saveTransformCache(cacheKey, translated)
        }
        translated
    }

    private fun fetchRomanizedInChunks(lines: List<String>): List<String>? {
        if (lines.isEmpty()) return emptyList()
        val output = ArrayList<String>(lines.size)
        val chunks = chunkLines(lines, maxChars = 1200)
        for (chunk in chunks) {
            val joined = chunk.joinToString("\n")
            val enc = URLEncoder.encode(joined, "UTF-8")
            val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=en&dt=rm&q=$enc"
            val resp = NetworkClient.getString(url, headers = mapOf("User-Agent" to "Mozilla/5.0"))
            if (!resp.success || resp.body.isBlank()) {
                val offline = offlineTransliterate(chunk) ?: return null
                output.addAll(offline)
                continue
            }
            val romanizedBlock = parseRomanizationResponse(resp.body)
            val split = romanizedBlock?.split("\n").orEmpty()
            if (split.size == chunk.size) {
                output.addAll(split.map { it.trim() })
            } else {
                // Japanese (and occasionally Chinese) collapses newlines in dt=rm batch requests.
                // Retry line-by-line so every single line gets accurate Google romaji/pinyin!
                for (single in chunk) {
                    val singleRm = if (hasNonLatinScript(single)) {
                        fetchSingleRomanizedLine(single) ?: offlineTransliterate(listOf(single))?.firstOrNull().orEmpty()
                    } else {
                        ""
                    }
                    output.add(singleRm.trim())
                }
            }
        }
        return output
    }

    private fun fetchSingleRomanizedLine(line: String): String? {
        val enc = URLEncoder.encode(line.trim(), "UTF-8")
        val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=en&dt=rm&q=$enc"
        val resp = NetworkClient.getString(url, headers = mapOf("User-Agent" to "Mozilla/5.0"))
        if (!resp.success || resp.body.isBlank()) return null
        return parseRomanizationResponse(resp.body)?.replace("\n", " ")?.trim()
    }

    private fun fetchTranslatedInChunks(lines: List<String>, targetLang: String): List<String>? {
        if (lines.isEmpty()) return emptyList()
        val output = ArrayList<String>(lines.size)
        val chunks = chunkLines(lines, maxChars = 1400)
        val targetBase = targetLang.substringBefore("-").lowercase()
        val hasAnyNonLatin = lines.any { hasNonLatinScript(it) }

        for (chunk in chunks) {
            val joined = chunk.joinToString("\n")
            val enc = URLEncoder.encode(joined, "UTF-8")
            val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=${URLEncoder.encode(targetLang, "UTF-8")}&dt=t&q=$enc"
            val resp = NetworkClient.getString(url, headers = mapOf("User-Agent" to "Mozilla/5.0"))
            if (!resp.success || resp.body.isBlank()) return null
            val (translatedBlock, detectedLang) = parseTranslationResponse(resp.body) ?: return null
            val detectedBase = detectedLang.substringBefore("-").lowercase()
            if (!hasAnyNonLatin && detectedBase.isNotBlank() && detectedBase == targetBase) {
                // Song is already in the user's preferred language — no redundant duplicate lines
                return null
            }
            val split = translatedBlock.split("\n")
            for (i in chunk.indices) {
                val cand = split.getOrNull(i)?.trim().orEmpty()
                output.add(if (cand.equals(chunk[i].trim(), ignoreCase = true)) "" else cand)
            }
        }
        return output
    }

    private fun parseRomanizationResponse(jsonBody: String): String? {
        return try {
            val root = JSONArray(jsonBody)
            val sentences = root.optJSONArray(0) ?: return null
            val sb = StringBuilder()
            for (i in 0 until sentences.length()) {
                val row = sentences.optJSONArray(i) ?: continue
                // Index 3 holds source-script romanization; index 2 holds target transliteration
                val rm = row.optString(3).takeIf { it.isNotBlank() && it != "null" }
                    ?: row.optString(2).takeIf { it.isNotBlank() && it != "null" }
                    ?: ""
                sb.append(rm)
            }
            sb.toString().takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseTranslationResponse(jsonBody: String): Pair<String, String>? {
        return try {
            val root = JSONArray(jsonBody)
            val sentences = root.optJSONArray(0) ?: return null
            val sb = StringBuilder()
            for (i in 0 until sentences.length()) {
                val row = sentences.optJSONArray(i) ?: continue
                val seg = row.optString(0)
                if (seg != "null") sb.append(seg)
            }
            val detected = root.optString(2, "")
            sb.toString() to detected
        } catch (_: Exception) {
            null
        }
    }

    private fun offlineTransliterate(lines: List<String>): List<String>? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return runCatching {
            val tr = Transliterator.getInstance("Any-Latin; Latin-ASCII")
            lines.map { line ->
                if (hasNonLatinScript(line)) tr.transliterate(line).trim() else ""
            }
        }.getOrNull()
    }

    private fun chunkLines(lines: List<String>, maxChars: Int): List<List<String>> {
        val result = mutableListOf<List<String>>()
        var current = mutableListOf<String>()
        var len = 0
        for (line in lines) {
            if (current.isNotEmpty() && len + line.length + 1 > maxChars) {
                result.add(current)
                current = mutableListOf()
                len = 0
            }
            current.add(line)
            len += line.length + 1
        }
        if (current.isNotEmpty()) result.add(current)
        return result
    }

    companion object {
        fun hasNonLatinScript(text: String): Boolean {
            for (ch in text) {
                val block = Character.UnicodeBlock.of(ch) ?: continue
                if (block != Character.UnicodeBlock.BASIC_LATIN &&
                    block != Character.UnicodeBlock.LATIN_1_SUPPLEMENT &&
                    block != Character.UnicodeBlock.LATIN_EXTENDED_A &&
                    block != Character.UnicodeBlock.LATIN_EXTENDED_B &&
                    block != Character.UnicodeBlock.GENERAL_PUNCTUATION &&
                    block != Character.UnicodeBlock.CURRENCY_SYMBOLS &&
                    block != Character.UnicodeBlock.LETTERLIKE_SYMBOLS &&
                    block != Character.UnicodeBlock.ARROWS &&
                    ch.isLetter()
                ) {
                    return true
                }
            }
            return false
        }

        /**
         * Maps romanized text onto the original line's EXACT syllable-by-syllable timing slots.
         * - Priority #1: If the source provided official TTML `<transliteration>` `romanizedWords`,
         *   returns them directly for 100% millisecond-accurate syllable sweep!
         * - When romanized word count matches original word groups, each word is split into its
         *   exact syllable timing count (keeping natural vowel boundaries).
         * - When word counts differ (e.g. Japanese/Chinese/merged words), distributes romanized
         *   chunks proportionally across the original syllable timestamps so every beat still hits.
         */
        fun buildSyncedRomanizedLine(origLine: LyricLine, rmText: String): LyricLine {
            val cleanRm = rmText.trim().ifBlank { origLine.romanized?.trim().orEmpty() }
            if (origLine.romanizedWords.isNotEmpty()) {
                return origLine.copy(
                    text = origLine.romanized?.takeIf { it.isNotBlank() } ?: cleanRm,
                    words = origLine.romanizedWords,
                )
            }
            if (cleanRm.isBlank()) return origLine
            val rmTokens = cleanRm.split(Regex("\\s+")).filter { it.isNotBlank() }
            if (rmTokens.isEmpty()) return origLine

            val origSyllables = origLine.words
            if (origSyllables.isEmpty()) {
                // Line-synced fallback: synthesize proportional chunks across line duration
                val spanStart = origLine.startMs
                val totalDur = (origLine.endMs - spanStart).coerceAtLeast(800L)
                val totalChars = rmTokens.sumOf { it.length }.coerceAtLeast(1)
                var cursor = spanStart
                val syn = rmTokens.mapIndexed { idx, tok ->
                    val slice = (totalDur * tok.length.toFloat() / totalChars.toFloat()).toLong().coerceAtLeast(80L)
                    val s = cursor
                    val e = if (idx == rmTokens.lastIndex) spanStart + totalDur else cursor + slice
                    cursor = e
                    LyricWord(
                        text = if (idx < rmTokens.lastIndex) "$tok " else tok,
                        startMs = s,
                        endMs = maxOf(e, s + 60L),
                    )
                }
                return origLine.copy(text = cleanRm, words = syn)
            }

            // Group original syllable tokens into whole words (preserving exact syllable timings inside each word!)
            val origWordGroups = mutableListOf<MutableList<LyricWord>>()
            var currentGroup = mutableListOf<LyricWord>()
            for (i in origSyllables.indices) {
                val w = origSyllables[i]
                currentGroup.add(w)
                if (w.text.endsWith(" ") || i == origSyllables.lastIndex) {
                    origWordGroups.add(currentGroup)
                    currentGroup = mutableListOf()
                }
            }

            val resultWords = mutableListOf<LyricWord>()
            if (rmTokens.size == origWordGroups.size) {
                // Exact 1-to-1 word alignment, keeping true syllable-by-syllable timings within each word!
                for (i in rmTokens.indices) {
                    val rmWord = rmTokens[i]
                    val slots = origWordGroups[i]
                    val chunks = splitWordIntoChunks(rmWord, slots.size)
                    val isLastWord = i == rmTokens.lastIndex
                    for (j in chunks.indices) {
                        val slot = slots[j]
                        val isLastChunkOfWord = j == chunks.lastIndex
                        val txt = if (isLastChunkOfWord && !isLastWord) "${chunks[j]} " else chunks[j]
                        resultWords.add(
                            LyricWord(
                                text = txt,
                                startMs = slot.startMs,
                                endMs = maxOf(slot.endMs, slot.startMs + 50L),
                            )
                        )
                    }
                }
            } else {
                // Word counts differ: map romanized syllables across exact original syllable timestamps
                val totalSlots = origSyllables.size
                val expanded = mutableListOf<Pair<String, Boolean>>() // (chunk, endsWithSpace)
                val targetSlotsPerWord = maxOf(1, totalSlots / rmTokens.size)
                var remainingExtra = (totalSlots - rmTokens.size * targetSlotsPerWord).coerceAtLeast(0)
                for (i in rmTokens.indices) {
                    val rmWord = rmTokens[i]
                    val isLastWord = i == rmTokens.lastIndex
                    val take = targetSlotsPerWord + if (remainingExtra > 0) {
                        remainingExtra--; 1
                    } else 0
                    val chunks = splitWordIntoChunks(rmWord, take.coerceAtMost(maxOf(1, rmWord.length)))
                    chunks.forEachIndexed { j, c ->
                        val addSpace = (j == chunks.lastIndex) && !isLastWord
                        expanded.add(c to addSpace)
                    }
                }

                val spanStart = origSyllables.first().startMs
                val spanEnd = maxOf(origSyllables.last().endMs, spanStart + 600L)
                val totalDur = (spanEnd - spanStart).coerceAtLeast(600L)

                if (expanded.size == origSyllables.size) {
                    expanded.forEachIndexed { idx, (chunk, addSpace) ->
                        val slot = origSyllables[idx]
                        resultWords.add(
                            LyricWord(
                                text = if (addSpace) "$chunk " else chunk,
                                startMs = slot.startMs,
                                endMs = maxOf(slot.endMs, slot.startMs + 50L),
                            )
                        )
                    }
                } else {
                    // Interpolate timestamps smoothly along the original syllable timeline
                    val m = expanded.size
                    for (idx in 0 until m) {
                        val (chunk, addSpace) = expanded[idx]
                        val sRatio = idx.toFloat() / m.toFloat()
                        val eRatio = (idx + 1).toFloat() / m.toFloat()
                        val sMs = spanStart + (totalDur * sRatio).toLong()
                        val eMs = spanStart + (totalDur * eRatio).toLong()
                        resultWords.add(
                            LyricWord(
                                text = if (addSpace) "$chunk " else chunk,
                                startMs = sMs,
                                endMs = maxOf(eMs, sMs + 50L),
                            )
                        )
                    }
                }
            }

            return origLine.copy(
                text = cleanRm,
                words = resultWords,
            )
        }

        /**
         * Splits a romanized word into `count` readable chunks near vowel/syllable boundaries.
         */
        private fun splitWordIntoChunks(word: String, count: Int): List<String> {
            val n = word.length
            if (count <= 1 || n <= 1) return listOf(word)
            val safeCount = count.coerceAtMost(n)
            val vowels = "aeiouyAEIOUY"
            val chunks = mutableListOf<String>()
            var start = 0
            for (part in 0 until safeCount) {
                if (part == safeCount - 1) {
                    chunks.add(word.substring(start))
                    break
                }
                val ideal = ((part + 1) * n) / safeCount
                val minCut = start + 1
                val maxCut = (n - (safeCount - part - 1)).coerceAtLeast(minCut)
                var cut = ideal.coerceIn(minCut, maxCut)
                // Prefer cutting right after a vowel for more natural syllable feel
                if (cut < maxCut && word[cut - 1] !in vowels && word[cut] in vowels) {
                    cut = (cut + 1).coerceAtMost(maxCut)
                }
                chunks.add(word.substring(start, cut))
                start = cut
            }
            return chunks.filter { it.isNotEmpty() }.ifEmpty { listOf(word) }
        }
    }
}
