package com.shazam.clone.lyrics

import android.icu.text.Transliterator
import android.os.Build
import com.shazam.clone.data.ApiKeyVerifier
import com.shazam.clone.data.NetworkClient
import com.shazam.clone.data.Storage
import com.shazam.clone.model.LanguageOption
import com.shazam.clone.model.LyricLine
import com.shazam.clone.model.LyricWord
import com.shazam.clone.model.LyricsResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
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

        val cacheKey = "$trackKey::${result.source.id}::rm3"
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
        geminiApiKey: String = "",
    ): List<String>? = withContext(Dispatchers.IO) {
        val lang = targetLangCode.trim().ifBlank { "en" }
        val targetBase = lang.substringBefore("-").lowercase()
        val apiKey = geminiApiKey.trim()
        val modeTag = if (apiKey.isNotEmpty()) "ai" else "free"
        val cacheKey = "$trackKey::${result.source.id}::tr4::$modeTag::$lang"

        // Priority #1: Official embedded TTML <translations> when target language is English
        val embedded = if (targetBase == "en") {
            result.lines.map { it.translated.orEmpty() }
        } else {
            emptyList()
        }
        val hasEmbedded = embedded.any { it.isNotBlank() }

        if (hasEmbedded) {
            val missingIndices = result.lines.indices.filter { idx ->
                embedded[idx].isBlank() && result.lines[idx].text.isNotBlank() &&
                    (hasNonLatinScript(result.lines[idx].text) || apiKey.isNotEmpty())
            }
            if (missingIndices.isEmpty()) {
                return@withContext embedded
            }
            storage.loadTransformCache(cacheKey)?.let { cached ->
                if (cached.size == result.lines.size && cached.any { it.isNotBlank() }) {
                    return@withContext cached
                }
            }
            val merged = embedded.toMutableList()
            val subsetTexts = missingIndices.map { result.lines[it].text }
            val fetched = translateMissingLines(subsetTexts, lang, apiKey)
            if (fetched != null && fetched.size == subsetTexts.size) {
                missingIndices.forEachIndexed { subIdx, lineIdx ->
                    if (fetched[subIdx].isNotBlank()) merged[lineIdx] = fetched[subIdx]
                }
            }
            if (merged.any { it.isNotBlank() }) {
                storage.saveTransformCache(cacheKey, merged)
            }
            return@withContext merged
        }

        storage.loadTransformCache(cacheKey)?.let { cached ->
            if (cached.size == result.lines.size && cached.any { it.isNotBlank() }) {
                return@withContext cached
            }
        }

        val rawLines = result.lines.map { it.text }
        val translated = translateMissingLines(rawLines, lang, apiKey) ?: return@withContext null
        if (translated.size == rawLines.size && translated.any { it.isNotBlank() }) {
            storage.saveTransformCache(cacheKey, translated)
            return@withContext translated
        }
        null
    }

    private fun translateMissingLines(
        lines: List<String>,
        targetLang: String,
        geminiApiKey: String,
    ): List<String>? {
        if (lines.isEmpty()) return emptyList()
        if (geminiApiKey.isNotBlank()) {
            val aiResult = fetchTranslatedWithGemini(lines, targetLang, geminiApiKey)
            if (aiResult != null && aiResult.size == lines.size) {
                // If any non-blank lines were still left empty by Gemini, fill them with Google Translate
                val stillMissing = lines.indices.filter { idx ->
                    lines[idx].isNotBlank() && aiResult[idx].isBlank()
                }
                if (stillMissing.isEmpty()) {
                    return aiResult
                }
                val merged = aiResult.toMutableList()
                val fallback = fetchTranslatedInChunks(stillMissing.map { lines[it] }, targetLang)
                if (fallback != null && fallback.size == stillMissing.size) {
                    stillMissing.forEachIndexed { subIdx, origIdx ->
                        if (fallback[subIdx].isNotBlank()) merged[origIdx] = fallback[subIdx]
                    }
                }
                return if (merged.any { it.isNotBlank() }) merged else null
            }
        }
        return fetchTranslatedInChunks(lines, targetLang)
    }

    private fun fetchTranslatedWithGemini(
        lines: List<String>,
        targetLangCode: String,
        apiKey: String,
    ): List<String>? {
        val langOpt = LanguageOption.byCode(targetLangCode)
        val langDesc = if (langOpt.code.equals(targetLangCode, ignoreCase = true)) {
            "${langOpt.label} (${langOpt.nativeName}, BCP-47 code: ${langOpt.code})"
        } else {
            targetLangCode
        }
        val output = MutableList(lines.size) { "" }
        val batchSize = 40
        var anyBatchOk = false
        val mediaType = "application/json; charset=utf-8".toMediaType()
        var preferredModel: String? = null

        var start = 0
        while (start < lines.size) {
            val end = minOf(start + batchSize, lines.size)
            val batch = lines.subList(start, end)
            val nonBlankIndices = batch.indices.filter { batch[it].isNotBlank() }
            if (nonBlankIndices.isEmpty()) {
                start = end
                continue
            }
            val inputJson = JSONArray()
            nonBlankIndices.forEach { inputJson.put(batch[it]) }

            val prompt = buildString {
                append("Translate each song lyric line in the JSON array below into natural, poetic $langDesc. ")
                append("Return ONLY a JSON array of strings with EXACTLY ${nonBlankIndices.size} elements, preserving line order 1-to-1. ")
                append("If a line is already naturally written in $langDesc, return an empty string \"\" for that line. ")
                append("Do not include explanations, romanization, numbering, or markdown.\n")
                append(inputJson.toString())
            }

            val payload = JSONObject()
                .put(
                    "contents",
                    JSONArray().put(
                        JSONObject().put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", prompt)),
                        )
                    ),
                )
                .put(
                    "generationConfig",
                    JSONObject()
                        .put("temperature", 0.2)
                        .put("responseMimeType", "application/json"),
                )
                .toString()

            val models = if (preferredModel != null) {
                listOf(preferredModel) + ApiKeyVerifier.GEMINI_MODELS.filter { it != preferredModel }
            } else {
                ApiKeyVerifier.GEMINI_MODELS
            }

            var batchTranslated: List<String>? = null
            for (model in models) {
                val resp = NetworkClient.postBody(
                    url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent",
                    body = payload.toRequestBody(mediaType),
                    headers = mapOf(
                        "x-goog-api-key" to apiKey,
                        "Content-Type" to "application/json",
                    ),
                    client = NetworkClient.geminiHttp,
                )
                if (!resp.success || resp.body.isBlank()) {
                    if (resp.code == 401 || resp.code == 403 || resp.code == 429) {
                        // Key invalid or quota exhausted — stop trying Gemini and fall back to free translation
                        return if (anyBatchOk) output else null
                    }
                    continue
                }
                val parsed = parseGeminiJsonArray(resp.body)
                if (parsed != null && parsed.size == nonBlankIndices.size) {
                    preferredModel = model
                    batchTranslated = parsed
                    break
                }
            }

            if (batchTranslated != null) {
                anyBatchOk = true
                nonBlankIndices.forEachIndexed { subIdx, localIdx ->
                    val orig = batch[localIdx].trim()
                    val cand = batchTranslated[subIdx].trim()
                    output[start + localIdx] = if (cand.isBlank() || cand.equals(orig, ignoreCase = true)) "" else cand
                }
            }
            start = end
        }
        return if (anyBatchOk) output else null
    }

    private fun parseGeminiJsonArray(responseBody: String): List<String>? {
        return try {
            val root = JSONObject(responseBody)
            val candidates = root.optJSONArray("candidates") ?: return null
            if (candidates.length() == 0) return null
            val parts = candidates.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts") ?: return null
            val sb = StringBuilder()
            for (i in 0 until parts.length()) {
                val txt = parts.optJSONObject(i)?.optString("text").orEmpty()
                sb.append(txt)
            }
            var raw = sb.toString().trim()
            if (raw.startsWith("```")) {
                raw = raw.removePrefix("```json").removePrefix("```JSON").removePrefix("```")
                raw = raw.substringBeforeLast("```").trim()
            }
            val startIdx = raw.indexOf('[')
            val endIdx = raw.lastIndexOf(']')
            if (startIdx >= 0 && endIdx > startIdx) {
                raw = raw.substring(startIdx, endIdx + 1)
            }
            val arr = JSONArray(raw)
            List(arr.length()) { idx -> arr.optString(idx, "").trim() }
        } catch (_: Exception) {
            null
        }
    }

    private fun postTranslateForm(url: String, text: String): com.shazam.clone.data.HttpResult {
        val body = okhttp3.FormBody.Builder(Charsets.UTF_8)
            .add("q", text)
            .build()
        return NetworkClient.postBody(
            url = url,
            body = body,
            headers = mapOf(
                "User-Agent" to "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36",
                "Accept" to "application/json, text/plain, */*",
            ),
        )
    }

    private fun fetchRomanizedInChunks(lines: List<String>): List<String>? {
        if (lines.isEmpty()) return emptyList()
        val output = ArrayList<String>(lines.size)
        // Use small char chunks + POST so multi-byte scripts (Tamil/Telugu/Hindi/Korean/Japanese) never hit GET URL limits
        val chunks = chunkLines(lines, maxChars = 700)
        for (chunk in chunks) {
            val joined = chunk.joinToString("\n")
            val rmUrlGtx = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=en&dt=rm"
            val rmUrlExt = "https://translate.googleapis.com/translate_a/single?client=dict-chrome-ex&sl=auto&tl=en&dt=rm"
            val resp = postTranslateForm(rmUrlGtx, joined).takeIf { it.success && it.body.isNotBlank() }
                ?: postTranslateForm(rmUrlExt, joined).takeIf { it.success && it.body.isNotBlank() }
            if (resp == null) {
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
        val resp = postTranslateForm(
            "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=en&dt=rm",
            line.trim(),
        )
        if (!resp.success || resp.body.isBlank()) return null
        return parseRomanizationResponse(resp.body)?.replace("\n", " ")?.trim()
    }

    private fun fetchTranslatedInChunks(lines: List<String>, targetLang: String): List<String>? {
        if (lines.isEmpty()) return emptyList()
        val output = ArrayList<String>(lines.size)
        val encLang = URLEncoder.encode(targetLang, "UTF-8")
        // Smaller chunks + POST body completely eliminates HTTP 400/414 on Tamil/Telugu/Hindi/Korean/Japanese scripts
        val chunks = chunkLines(lines, maxChars = 750)
        var anyChunkSucceeded = false

        for (chunk in chunks) {
            val translatedLines = translateChunkWithFallbacks(chunk, encLang)
            if (translatedLines != null && translatedLines.size == chunk.size) {
                anyChunkSucceeded = true
                for (i in chunk.indices) {
                    val orig = chunk[i].trim()
                    val cand = translatedLines[i].trim()
                    output.add(if (cand.isBlank() || cand.equals(orig, ignoreCase = true)) "" else cand)
                }
            } else {
                // Recover line-by-line if a batch failed or collapsed newlines
                for (single in chunk) {
                    val orig = single.trim()
                    if (orig.isBlank()) {
                        output.add("")
                        continue
                    }
                    val one = translateChunkWithFallbacks(listOf(orig), encLang)?.firstOrNull()?.trim().orEmpty()
                    if (one.isNotBlank()) anyChunkSucceeded = true
                    output.add(if (one.isBlank() || one.equals(orig, ignoreCase = true)) "" else one)
                }
            }
        }
        return if (anyChunkSucceeded) output else null
    }

    private fun translateChunkWithFallbacks(chunk: List<String>, encLang: String): List<String>? {
        val joined = chunk.joinToString("\n")
        val endpoints = listOf(
            "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$encLang&dt=t" to false,
            "https://clients5.google.com/translate_a/t?client=dict-chrome-ex&sl=auto&tl=$encLang" to true,
            "https://translate.googleapis.com/translate_a/single?client=dict-chrome-ex&sl=auto&tl=$encLang&dt=t" to false,
        )
        for ((url, isClients5) in endpoints) {
            val resp = postTranslateForm(url, joined)
            if (!resp.success || resp.body.isBlank()) continue
            val block = if (isClients5) {
                parseClients5TranslationResponse(resp.body)
            } else {
                parseTranslationResponse(resp.body)?.first
            } ?: continue
            val split = block.replace("\r\n", "\n").split("\n")
            if (split.size == chunk.size) {
                return split
            }
            // Trim trailing empty line added by some responses
            if (split.size == chunk.size + 1 && split.last().isBlank()) {
                return split.dropLast(1)
            }
        }
        return null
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

    private fun parseClients5TranslationResponse(jsonBody: String): String? {
        return try {
            val root = JSONArray(jsonBody)
            if (root.length() == 0) return null
            val first = root.opt(0)
            when (first) {
                is JSONArray -> first.optString(0).takeIf { it.isNotBlank() && it != "null" }
                is String -> first.takeIf { it.isNotBlank() && it != "null" }
                else -> null
            }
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
