package com.shazam.clone.lyrics

import android.util.Xml
import com.shazam.clone.model.LyricLine
import com.shazam.clone.model.LyricTimingType
import com.shazam.clone.model.LyricWord
import com.shazam.clone.model.LyricsAttribution
import com.shazam.clone.model.LyricsResult
import com.shazam.clone.model.LyricsSourceId
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader

object LyricsParsers {

    private data class SpanFrame(
        val beginMs: Long,
        val endMs: Long,
        val isBg: Boolean,
        val isIgnored: Boolean,
        val text: StringBuilder = StringBuilder(),
        var hadChildSpans: Boolean = false,
    )

    private data class MetaSpanToken(
        val text: String,
        val beginMs: Long,
        val endMs: Long,
        val isBg: Boolean,
        var trailingWsLen: Int = 0,
    )

    private data class MetaLineData(
        val text: String,
        val words: List<LyricWord>,
    )

    /**
     * Stack-based TTML parser fixing missing/misordered/merged syllable lines AND extracting
     * official embedded `<head>` `<transliterations>` (exact syllable timing!) and `<translations>`:
     * - Handles nested <span> elements (e.g. word spans inside <span ttm:role="x-bg">).
     * - Supports both `ko-Latn` double-space word boundaries (`<span>bo</span> <span>go</span>  <span>sip</span>`)
     *   and `ja-Latn` single-space word boundaries (`<span>boku</span><span>ra</span> <span>deaeta</span>`).
     * - Ignores non-lyric metadata spans (<span ttm:role="x-translation"> / "x-roman") inside `<body>`.
     * - Supports both `end` and `dur` attributes and derives missing <p begin> / <p end> from inner spans.
     * - Matches `<text for="KEY">` against `<p lrc:key="KEY">` / `<p itunes:key="KEY">`.
     */
    fun parseTtml(
        ttmlXml: String,
        source: LyricsSourceId,
        attribution: LyricsAttribution? = null,
        isrc: String? = null,
    ): LyricsResult? {
        if (ttmlXml.isBlank() || !ttmlXml.contains("<p", ignoreCase = true)) return null
        return try {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(StringReader(ttmlXml))

            val lines = mutableListOf<LyricLine>()
            var timingHint = ""
            var divBeginOffset = 0L

            // Head metadata maps keyed by line key (e.g. "L1")
            val translitMain = mutableMapOf<String, MetaLineData>()
            val translitBg = mutableMapOf<String, MetaLineData>()
            var translitMainIsLatn = false
            val translMain = mutableMapOf<String, String>()
            val translBg = mutableMapOf<String, String>()
            var translMainIsEn = false

            var inHead = false
            var inTransliteration = false
            var currentTranslitIsLatn = false
            var inTranslation = false
            var currentTranslIsEn = false
            var currentMetaKey: String? = null
            val metaSpanStack = ArrayDeque<SpanFrame>()
            val metaTokens = mutableListOf<MetaSpanToken>()
            val metaPlainMain = StringBuilder()
            val metaPlainBg = StringBuilder()

            var inP = false
            var pKey: String? = null
            var pBegin = -1L
            var pEnd = -1L
            var pAgent: String? = null
            var pWords = mutableListOf<LyricWord>()
            val pTextBuilder = StringBuilder()

            val bgWords = mutableListOf<LyricWord>()
            val bgTextBuilder = StringBuilder()
            var bgBegin = -1L
            var bgEnd = -1L
            var hasAnyBg = false

            val spanStack = ArrayDeque<SpanFrame>()

            fun appendTrailingSpace(target: MutableList<LyricWord>) {
                if (target.isNotEmpty() && !target.last().text.endsWith(" ")) {
                    val last = target.removeAt(target.lastIndex)
                    target.add(last.copy(text = last.text + " "))
                }
            }

            fun currentBg(): Boolean = spanStack.any { it.isBg }
            fun currentIgnored(): Boolean = spanStack.any { it.isIgnored }
            fun currentMetaBg(): Boolean = metaSpanStack.any { it.isBg }

            fun finalizeMetaTokens(tokens: List<MetaSpanToken>, fallbackPlain: String): MetaLineData? {
                if (tokens.isEmpty()) {
                    val clean = fallbackPlain.replace(Regex("\\s+"), " ").trim()
                    return if (clean.isNotBlank()) MetaLineData(clean, emptyList()) else null
                }
                // Check if this line uses Apple's double-space convention for word breaks (e.g. Korean ko-Latn)
                val usesDoubleSpace = tokens.any { it.trailingWsLen >= 2 }
                val words = mutableListOf<LyricWord>()
                val sb = StringBuilder()
                for (i in tokens.indices) {
                    val tok = tokens[i]
                    val cleaned = tok.text.replace(Regex("[\\r\\n\\t]+"), " ").trim()
                    if (cleaned.isEmpty()) continue
                    val isLast = i == tokens.lastIndex
                    val isWordEnd = !isLast && if (usesDoubleSpace) tok.trailingWsLen >= 2 else tok.trailingWsLen >= 1
                    val piece = if (isWordEnd) "$cleaned " else cleaned
                    sb.append(piece)
                    if (tok.beginMs >= 0L) {
                        words.add(
                            LyricWord(
                                text = piece,
                                startMs = tok.beginMs,
                                endMs = maxOf(tok.endMs, tok.beginMs + 50L),
                            )
                        )
                    }
                }
                val finalText = sb.toString().replace(Regex("\\s+"), " ").trim()
                if (finalText.isBlank()) return null
                return MetaLineData(
                    text = finalText,
                    words = finalizeWordList(words, finalText),
                )
            }

            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val name = parser.name?.lowercase().orEmpty()
                        when (name) {
                            "tt" -> {
                                for (i in 0 until parser.attributeCount) {
                                    val attrName = parser.getAttributeName(i).lowercase()
                                    if (attrName.endsWith(":timing") || attrName == "timing") {
                                        timingHint = parser.getAttributeValue(i).lowercase()
                                    }
                                }
                            }
                            "head" -> inHead = true
                            "transliteration" -> if (inHead) {
                                inTransliteration = true
                                val lang = getAttrEndingWith(parser, "lang").orEmpty().lowercase()
                                currentTranslitIsLatn = lang.isBlank() || lang.contains("latn") || lang.startsWith("en")
                            }
                            "translation" -> if (inHead) {
                                inTranslation = true
                                val lang = getAttrEndingWith(parser, "lang").orEmpty().lowercase()
                                currentTranslIsEn = lang.isBlank() || lang == "en" || lang.startsWith("en-") || lang.startsWith("en_")
                            }
                            "text" -> if (inHead && (inTransliteration || inTranslation)) {
                                currentMetaKey = parser.getAttributeValue(null, "for")?.trim()
                                    ?: getAttrEndingWith(parser, "for")?.trim()
                                metaSpanStack.clear()
                                metaTokens.clear()
                                metaPlainMain.clear()
                                metaPlainBg.clear()
                            }
                            "div" -> if (!inHead) {
                                val db = parseTimestampMs(parser.getAttributeValue(null, "begin"), default = -1L)
                                if (db >= 0L) divBeginOffset = db
                            }
                            "p" -> if (!inHead) {
                                inP = true
                                spanStack.clear()
                                pKey = getAttrEndingWith(parser, "key")?.trim()
                                pBegin = parseTimestampMs(parser.getAttributeValue(null, "begin"), default = -1L)
                                pEnd = parseTimestampMs(parser.getAttributeValue(null, "end"), default = -1L)
                                if (pEnd < 0L && pBegin >= 0L) {
                                    val pDur = parseTimestampMs(parser.getAttributeValue(null, "dur"), default = -1L)
                                    if (pDur > 0L) pEnd = pBegin + pDur
                                }
                                pAgent = getAttrEndingWith(parser, "agent")
                                pWords = mutableListOf()
                                pTextBuilder.clear()
                                bgWords.clear()
                                bgTextBuilder.clear()
                                bgBegin = -1L
                                bgEnd = -1L
                                hasAnyBg = false
                            }
                            "span" -> if (inHead && currentMetaKey != null) {
                                val role = getAttrEndingWith(parser, "role").orEmpty().lowercase()
                                val isBgRole = role == "x-bg"
                                val sBegin = parseTimestampMs(parser.getAttributeValue(null, "begin"), default = -1L)
                                var sEnd = parseTimestampMs(parser.getAttributeValue(null, "end"), default = -1L)
                                if (sEnd < 0L && sBegin >= 0L) {
                                    val sDur = parseTimestampMs(parser.getAttributeValue(null, "dur"), default = -1L)
                                    if (sDur > 0L) sEnd = sBegin + sDur
                                }
                                metaSpanStack.lastOrNull()?.hadChildSpans = true
                                metaSpanStack.addLast(
                                    SpanFrame(
                                        beginMs = sBegin,
                                        endMs = sEnd,
                                        isBg = isBgRole,
                                        isIgnored = false,
                                    )
                                )
                            } else if (inP) {
                                val role = getAttrEndingWith(parser, "role").orEmpty().lowercase()
                                val isBgRole = role == "x-bg"
                                val isIgnoredRole = role == "x-translation" || role == "x-roman"
                                if (isBgRole) hasAnyBg = true

                                val sBegin = parseTimestampMs(parser.getAttributeValue(null, "begin"), default = -1L)
                                var sEnd = parseTimestampMs(parser.getAttributeValue(null, "end"), default = -1L)
                                if (sEnd < 0L && sBegin >= 0L) {
                                    val sDur = parseTimestampMs(parser.getAttributeValue(null, "dur"), default = -1L)
                                    if (sDur > 0L) sEnd = sBegin + sDur
                                }
                                if (isBgRole) {
                                    if (sBegin >= 0L && (bgBegin < 0L || sBegin < bgBegin)) bgBegin = sBegin
                                    if (sEnd > bgEnd) bgEnd = sEnd
                                }
                                spanStack.lastOrNull()?.hadChildSpans = true
                                spanStack.addLast(
                                    SpanFrame(
                                        beginMs = sBegin,
                                        endMs = sEnd,
                                        isBg = isBgRole,
                                        isIgnored = isIgnoredRole,
                                    )
                                )
                            }
                        }
                    }

                    XmlPullParser.TEXT -> if (inHead && currentMetaKey != null) {
                        val raw = parser.text.orEmpty()
                        if (raw.isNotEmpty()) {
                            val top = metaSpanStack.lastOrNull()
                            val insideBg = currentMetaBg()
                            if (top != null && !top.hadChildSpans) {
                                top.text.append(raw)
                                if (insideBg) metaPlainBg.append(raw) else metaPlainMain.append(raw)
                            } else if (raw.isBlank()) {
                                val lastTok = metaTokens.lastOrNull { it.isBg == insideBg }
                                if (lastTok != null) {
                                    lastTok.trailingWsLen += raw.length
                                }
                                val target = if (insideBg) metaPlainBg else metaPlainMain
                                if (target.isNotEmpty() && !target.endsWith(" ")) target.append(" ")
                            } else {
                                val cleaned = raw.replace(Regex("\\s+"), " ")
                                if (insideBg) metaPlainBg.append(cleaned) else metaPlainMain.append(cleaned)
                            }
                        }
                    } else if (inP && !currentIgnored()) {
                        val raw = parser.text.orEmpty()
                        if (raw.isNotEmpty()) {
                            val insideBg = currentBg()
                            val top = spanStack.lastOrNull()
                            val isWhitespaceOnly = raw.isBlank()

                            if (top != null && !top.hadChildSpans) {
                                // Text inside a leaf span (word/syllable)
                                if (insideBg) {
                                    bgTextBuilder.append(raw)
                                } else {
                                    pTextBuilder.append(raw)
                                }
                                top.text.append(raw)
                            } else if (isWhitespaceOnly) {
                                // Space/newline between spans marks a real word boundary!
                                if (insideBg) {
                                    if (bgTextBuilder.isNotEmpty() && !bgTextBuilder.endsWith(" ")) bgTextBuilder.append(" ")
                                    appendTrailingSpace(bgWords)
                                } else {
                                    if (pTextBuilder.isNotEmpty() && !pTextBuilder.endsWith(" ")) pTextBuilder.append(" ")
                                    appendTrailingSpace(pWords)
                                }
                            } else {
                                // Unwrapped lyric text directly inside <p> or a wrapper <span>
                                val cleaned = raw.replace(Regex("\\s+"), " ")
                                if (insideBg) {
                                    bgTextBuilder.append(cleaned)
                                } else {
                                    pTextBuilder.append(cleaned)
                                }
                            }
                        }
                    }

                    XmlPullParser.END_TAG -> {
                        val name = parser.name?.lowercase().orEmpty()
                        when (name) {
                            "head" -> {
                                inHead = false
                                inTransliteration = false
                                inTranslation = false
                                currentMetaKey = null
                                metaSpanStack.clear()
                            }
                            "transliteration" -> if (inHead) {
                                inTransliteration = false
                                currentMetaKey = null
                                metaSpanStack.clear()
                            }
                            "translation" -> if (inHead) {
                                inTranslation = false
                                currentMetaKey = null
                                metaSpanStack.clear()
                            }
                            "span" -> if (inHead && currentMetaKey != null && metaSpanStack.isNotEmpty()) {
                                val frame = metaSpanStack.removeLast()
                                val insideBgAfterPop = frame.isBg || currentMetaBg()
                                if (!frame.hadChildSpans) {
                                    val chunk = frame.text.toString()
                                    if (chunk.isNotBlank()) {
                                        val endVal = if (frame.beginMs >= 0L && frame.endMs > frame.beginMs) {
                                            frame.endMs
                                        } else if (frame.beginMs >= 0L) {
                                            frame.beginMs + 320L
                                        } else {
                                            -1L
                                        }
                                        metaTokens.add(
                                            MetaSpanToken(
                                                text = chunk,
                                                beginMs = frame.beginMs,
                                                endMs = endVal,
                                                isBg = insideBgAfterPop,
                                            )
                                        )
                                    }
                                }
                            } else if (inP && spanStack.isNotEmpty()) {
                                val frame = spanStack.removeLast()
                                val insideBgAfterPop = frame.isBg || currentBg()
                                val ignored = frame.isIgnored || currentIgnored()
                                if (!ignored && !frame.hadChildSpans) {
                                    val chunk = frame.text.toString()
                                    if (frame.beginMs >= 0L && chunk.isNotEmpty() && chunk.isNotBlank()) {
                                        val endVal = if (frame.endMs > frame.beginMs) frame.endMs else frame.beginMs + 320L
                                        val targetList = if (insideBgAfterPop) bgWords else pWords
                                        targetList.add(LyricWord(chunk, frame.beginMs, endVal))
                                        if (insideBgAfterPop) {
                                            if (bgBegin < 0L || frame.beginMs < bgBegin) bgBegin = frame.beginMs
                                            if (endVal > bgEnd) bgEnd = endVal
                                        }
                                    }
                                }
                            }
                            "text" -> if (inHead && currentMetaKey != null) {
                                val key = currentMetaKey.orEmpty()
                                if (inTransliteration && (currentTranslitIsLatn || !translitMainIsLatn)) {
                                    val shouldWrite = currentTranslitIsLatn || !translitMain.containsKey(key)
                                    if (shouldWrite) {
                                        if (currentTranslitIsLatn) translitMainIsLatn = true
                                        finalizeMetaTokens(metaTokens.filter { !it.isBg }, metaPlainMain.toString())?.let {
                                            translitMain[key] = it
                                        }
                                        finalizeMetaTokens(metaTokens.filter { it.isBg }, metaPlainBg.toString())?.let {
                                            translitBg[key] = it
                                        }
                                    }
                                } else if (inTranslation && (currentTranslIsEn || !translMainIsEn)) {
                                    val shouldWrite = currentTranslIsEn || !translMain.containsKey(key)
                                    if (shouldWrite) {
                                        if (currentTranslIsEn) translMainIsEn = true
                                        val mText = metaPlainMain.toString().replace(Regex("\\s+"), " ").trim()
                                        if (mText.isNotBlank()) translMain[key] = mText
                                        val bText = metaPlainBg.toString().replace(Regex("\\s+"), " ").trim()
                                            .removePrefix("(").removeSuffix(")").trim()
                                        if (bText.isNotBlank()) translBg[key] = bText
                                    }
                                }
                                currentMetaKey = null
                                metaSpanStack.clear()
                                metaTokens.clear()
                            }
                            "div" -> if (!inHead) divBeginOffset = 0L
                            "p" -> if (inP) {
                                inP = false
                                spanStack.clear()

                                // If <p> had no begin attribute, derive it from its first word span so it never sorts to 00:00!
                                val derivedPBegin = when {
                                    pBegin >= 0L -> pBegin
                                    pWords.isNotEmpty() -> pWords.minOf { it.startMs }
                                    bgBegin >= 0L -> bgBegin
                                    divBeginOffset > 0L -> divBeginOffset
                                    else -> -1L
                                }
                                val derivedPEnd = when {
                                    pEnd > derivedPBegin && derivedPBegin >= 0L -> pEnd
                                    pWords.isNotEmpty() -> pWords.maxOf { it.endMs }
                                    derivedPBegin >= 0L -> derivedPBegin + 3500L
                                    else -> 0L
                                }

                                val lineText = pTextBuilder.toString()
                                    .replace(Regex("\\s+"), " ")
                                    .trim()
                                    .ifBlank { pWords.joinToString("") { it.text }.replace(Regex("\\s+"), " ").trim() }

                                val rmMeta = pKey?.let { translitMain[it] }
                                val rmText = rmMeta?.text?.takeIf { it.isNotBlank() && !it.equals(lineText, ignoreCase = true) }
                                val rmWords = if (rmText != null && rmMeta.words.isNotEmpty()) rmMeta.words else emptyList()
                                val trText = pKey?.let { translMain[it] }?.takeIf { it.isNotBlank() && !it.equals(lineText, ignoreCase = true) }

                                if (lineText.isNotBlank() && derivedPBegin >= 0L) {
                                    val finalizedWords = finalizeWordList(pWords, lineText)
                                    lines.add(
                                        LyricLine(
                                            text = lineText,
                                            startMs = derivedPBegin,
                                            endMs = maxOf(derivedPEnd, derivedPBegin + 300L),
                                            words = finalizedWords,
                                            isBackground = false,
                                            agent = pAgent,
                                            romanized = rmText,
                                            romanizedWords = rmWords,
                                            translated = trText,
                                        )
                                    )
                                }

                                if (hasAnyBg) {
                                    val bgText = bgTextBuilder.toString()
                                        .replace(Regex("\\s+"), " ")
                                        .trim()
                                        .ifBlank { bgWords.joinToString("") { it.text }.replace(Regex("\\s+"), " ").trim() }
                                    val dBgBegin = when {
                                        bgBegin >= 0L -> bgBegin
                                        bgWords.isNotEmpty() -> bgWords.minOf { it.startMs }
                                        derivedPBegin >= 0L -> derivedPBegin
                                        else -> -1L
                                    }
                                    val dBgEnd = when {
                                        bgEnd > dBgBegin && dBgBegin >= 0L -> bgEnd
                                        bgWords.isNotEmpty() -> bgWords.maxOf { it.endMs }
                                        derivedPEnd > dBgBegin -> derivedPEnd
                                        else -> dBgBegin + 2500L
                                    }
                                    val bgRmMeta = pKey?.let { translitBg[it] }
                                    val bgRmText = bgRmMeta?.text?.takeIf { it.isNotBlank() && !it.equals(bgText, ignoreCase = true) }
                                    val bgRmWords = if (bgRmText != null && bgRmMeta.words.isNotEmpty()) bgRmMeta.words else emptyList()
                                    val bgTrText = pKey?.let { translBg[it] }?.takeIf { it.isNotBlank() && !it.equals(bgText, ignoreCase = true) }
                                    if (bgText.isNotBlank() && dBgBegin >= 0L) {
                                        lines.add(
                                            LyricLine(
                                                text = bgText,
                                                startMs = dBgBegin,
                                                endMs = maxOf(dBgEnd, dBgBegin + 300L),
                                                words = finalizeWordList(bgWords, bgText),
                                                isBackground = true,
                                                agent = pAgent,
                                                romanized = bgRmText,
                                                romanizedWords = bgRmWords,
                                                translated = bgTrText,
                                            )
                                        )
                                    }
                                }
                                pKey = null
                            }
                        }
                    }
                }
                event = parser.next()
            }

            if (lines.isEmpty()) return null
            val sorted = lines.sortedWith(compareBy<LyricLine> { it.startMs }.thenBy { it.isBackground })
            val hasWords = sorted.any { it.words.size >= 2 }
            val timingType = when {
                hasWords && (timingHint.contains("word") || timingHint.contains("syllable") || timingHint.isBlank()) -> LyricTimingType.SYLLABLE
                hasWords -> LyricTimingType.WORD
                sorted.any { it.startMs > 0L } -> LyricTimingType.LINE
                else -> LyricTimingType.PLAIN
            }
            LyricsResult(
                source = source,
                timingType = timingType,
                lines = sorted,
                plainText = sorted.joinToString("\n") { it.text },
                attribution = attribution,
                isrc = isrc,
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Ensures word tokens preserve exact TTML word spacing without inserting fake spaces
     * between syllables of the same word. If TTML omitted word spans for part of the line,
     * falls back cleanly to line-level text (empty words) so no words ever go missing!
     */
    private fun finalizeWordList(rawWords: List<LyricWord>, fullLineText: String): List<LyricWord> {
        if (rawWords.isEmpty()) return emptyList()
        val cleaned = rawWords.mapNotNull { w ->
            val t = w.text.replace(Regex("[\\r\\n\\t]+"), " ")
            if (t.isBlank()) null else w.copy(text = t)
        }
        if (cleaned.isEmpty()) return emptyList()

        // Drop word timings only if spans clearly missed a huge chunk of the line text
        val wordsCompact = cleaned.joinToString("") { it.text }.replace(Regex("\\s+"), "").lowercase()
        val lineCompact = fullLineText.replace(Regex("\\s+"), "").lowercase()
        if (lineCompact.length > 4 && wordsCompact.length < (lineCompact.length * 0.72f).toInt()) {
            return emptyList()
        }

        return cleaned.sortedBy { it.startMs }
    }

    fun parseLrc(
        rawLrc: String,
        source: LyricsSourceId,
        attribution: LyricsAttribution? = null,
    ): LyricsResult? {
        if (rawLrc.isBlank()) return null
        val lineTagRegex = Regex("""^\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?](.*)$""")
        val wordTagRegex = Regex("""<(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?>([^<]*)""")
        val parsed = mutableListOf<LyricLine>()

        rawLrc.lineSequence().forEach { rawLine ->
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) return@forEach
            val match = lineTagRegex.matchEntire(trimmed) ?: return@forEach
            val startMs = toMs(match.groupValues[1], match.groupValues[2], match.groupValues[3])
            val content = match.groupValues[4].trim()
            if (content.isBlank()) return@forEach

            val wordMatches = wordTagRegex.findAll(content).toList()
            if (wordMatches.isNotEmpty()) {
                val words = mutableListOf<LyricWord>()
                for (i in wordMatches.indices) {
                    val wm = wordMatches[i]
                    val wStart = toMs(wm.groupValues[1], wm.groupValues[2], wm.groupValues[3])
                    val wText = wm.groupValues[4]
                    if (wText.isBlank()) continue
                    val wEnd = if (i + 1 < wordMatches.size) {
                        val next = wordMatches[i + 1]
                        toMs(next.groupValues[1], next.groupValues[2], next.groupValues[3])
                    } else {
                        wStart + 500L
                    }
                    words.add(LyricWord(wText, wStart, maxOf(wEnd, wStart + 60L)))
                }
                val plainLine = words.joinToString("") { it.text }.trim()
                if (plainLine.isNotBlank()) {
                    parsed.add(
                        LyricLine(
                            text = plainLine,
                            startMs = startMs,
                            endMs = words.lastOrNull()?.endMs ?: (startMs + 3000L),
                            words = words,
                        )
                    )
                }
            } else {
                parsed.add(
                    LyricLine(
                        text = content,
                        startMs = startMs,
                        endMs = startMs + 3000L,
                    )
                )
            }
        }

        if (parsed.isEmpty()) return null
        val sorted = parsed.sortedBy { it.startMs }.toMutableList()
        for (i in 0 until sorted.lastIndex) {
            val nextStart = sorted[i + 1].startMs
            if (nextStart > sorted[i].startMs) {
                sorted[i] = sorted[i].copy(endMs = nextStart)
            }
        }
        val hasWords = sorted.any { it.words.size >= 2 }
        return LyricsResult(
            source = source,
            timingType = if (hasWords) LyricTimingType.WORD else LyricTimingType.LINE,
            lines = sorted,
            plainText = sorted.joinToString("\n") { it.text },
            attribution = attribution,
        )
    }

    fun parseLyricsPlusJson(
        jsonBody: String,
        source: LyricsSourceId = LyricsSourceId.LYRICS_PLUS,
    ): LyricsResult? {
        return try {
            val root = JSONObject(jsonBody)
            val typeStr = root.optString("type").lowercase()
            val arr = root.optJSONArray("lyrics") ?: return null
            if (arr.length() == 0) return null

            val meta = root.optJSONObject("metadata")
            val sourceName = meta?.optString("source").orEmpty()
            val sourceUrl = meta?.optString("sourceUrl").orEmpty().takeIf { it.isNotBlank() }
            val attr = when {
                sourceUrl?.contains("lrc.red") == true -> LyricsAttribution("LyricsPlus · lrc.red", sourceUrl)
                sourceName.isNotBlank() -> LyricsAttribution("LyricsPlus · $sourceName", sourceUrl)
                else -> LyricsAttribution("LyricsPlus")
            }

            val lines = mutableListOf<LyricLine>()
            for (i in 0 until arr.length()) {
                val lo = arr.optJSONObject(i) ?: continue
                val text = lo.optString("text").trim()
                if (text.isBlank()) continue
                val startMs = lo.optLong("time", 0L)
                val durMs = lo.optLong("duration", 3000L).coerceAtLeast(300L)
                val sylArr = lo.optJSONArray("syllabus")
                val rawWords = buildList {
                    if (sylArr != null) {
                        for (j in 0 until sylArr.length()) {
                            val wo = sylArr.optJSONObject(j) ?: continue
                            val wt = wo.optString("text")
                            if (wt.isEmpty()) continue
                            val ws = wo.optLong("time", startMs)
                            val wd = wo.optLong("duration", 200L).coerceAtLeast(40L)
                            add(LyricWord(wt, ws, ws + wd))
                        }
                    }
                }
                val isBg = lo.optJSONObject("element")?.optBoolean("isBackground", false) ?: false
                val agent = lo.optJSONObject("element")?.optString("singer")?.takeIf { it.isNotBlank() }
                lines.add(
                    LyricLine(
                        text = text,
                        startMs = startMs,
                        endMs = startMs + durMs,
                        words = finalizeWordList(rawWords, text),
                        isBackground = isBg,
                        agent = agent,
                    )
                )
            }
            if (lines.isEmpty()) return null
            val sorted = lines.sortedWith(compareBy<LyricLine> { it.startMs }.thenBy { it.isBackground })
            val hasWords = sorted.any { it.words.size >= 2 }
            val timingType = when {
                hasWords && (typeStr.contains("word") || typeStr.contains("syllable")) -> LyricTimingType.SYLLABLE
                hasWords -> LyricTimingType.WORD
                else -> LyricTimingType.LINE
            }
            LyricsResult(
                source = source,
                timingType = timingType,
                lines = sorted,
                plainText = sorted.joinToString("\n") { it.text },
                attribution = attr,
            )
        } catch (_: Exception) {
            null
        }
    }

    fun parseYouTubeJson3(jsonBody: String, source: LyricsSourceId): LyricsResult? {
        return try {
            val root = JSONObject(jsonBody)
            val events = root.optJSONArray("events") ?: return null
            val lines = mutableListOf<LyricLine>()
            for (i in 0 until events.length()) {
                val ev = events.optJSONObject(i) ?: continue
                val segs = ev.optJSONArray("segs") ?: continue
                val text = buildString {
                    for (j in 0 until segs.length()) {
                        append(segs.optJSONObject(j)?.optString("utf8").orEmpty())
                    }
                }.replace("\n", " ").trim()
                if (text.isBlank() || text == "♪" || text == "[Music]") continue
                val startMs = ev.optLong("tStartMs", 0L)
                val durMs = ev.optLong("dDurationMs", 3000L).coerceAtLeast(400L)
                lines.add(LyricLine(text = text, startMs = startMs, endMs = startMs + durMs))
            }
            if (lines.isEmpty()) return null
            LyricsResult(
                source = source,
                timingType = LyricTimingType.LINE,
                lines = lines,
                plainText = lines.joinToString("\n") { it.text },
                attribution = LyricsAttribution("YouTube Captions"),
            )
        } catch (_: Exception) {
            null
        }
    }

    fun parsePlainText(
        rawText: String,
        source: LyricsSourceId,
        attribution: LyricsAttribution? = null,
    ): LyricsResult? {
        val clean = rawText
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .trim()
        if (clean.isBlank()) return null
        val lines = clean.split("\n")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapIndexed { idx, line ->
                LyricLine(text = line, startMs = idx * 3200L, endMs = (idx + 1) * 3200L)
            }
        if (lines.isEmpty()) return null
        return LyricsResult(
            source = source,
            timingType = LyricTimingType.PLAIN,
            lines = lines,
            plainText = clean,
            attribution = attribution,
        )
    }

    private fun getAttrEndingWith(parser: XmlPullParser, suffix: String): String? {
        val target = suffix.lowercase()
        for (i in 0 until parser.attributeCount) {
            val n = parser.getAttributeName(i).lowercase()
            if (n == target || n.endsWith(":$target")) {
                return parser.getAttributeValue(i)
            }
        }
        return null
    }

    private fun parseTimestampMs(raw: String?, default: Long = 0L): Long {
        if (raw.isNullOrBlank()) return default
        val s = raw.trim()
        if (s.endsWith("ms")) {
            return s.removeSuffix("ms").toDoubleOrNull()?.toLong() ?: default
        }
        if (s.endsWith("s")) {
            return ((s.removeSuffix("s").toDoubleOrNull() ?: return default) * 1000.0).toLong()
        }
        val parts = s.split(":")
        return try {
            when (parts.size) {
                3 -> {
                    val h = parts[0].toLong()
                    val m = parts[1].toLong()
                    val sec = parts[2].toDouble()
                    (h * 3600 + m * 60) * 1000L + (sec * 1000.0).toLong()
                }
                2 -> {
                    val m = parts[0].toLong()
                    val sec = parts[1].toDouble()
                    m * 60_000L + (sec * 1000.0).toLong()
                }
                1 -> (parts[0].toDouble() * 1000.0).toLong()
                else -> default
            }
        } catch (_: Exception) {
            default
        }
    }

    private fun toMs(minStr: String, secStr: String, fracStr: String): Long {
        val m = minStr.toLongOrNull() ?: 0L
        val s = secStr.toLongOrNull() ?: 0L
        val ms = when (fracStr.length) {
            0 -> 0L
            1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
            2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
            else -> fracStr.take(3).toLongOrNull() ?: 0L
        }
        return m * 60_000L + s * 1000L + ms
    }
}
