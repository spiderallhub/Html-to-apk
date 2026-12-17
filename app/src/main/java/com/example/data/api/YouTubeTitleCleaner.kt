package com.example.data.api

/**
 * Normalizes noisy YouTube video titles and channel names into clean track/artist search queries
 * and provides Romanized Hindi/English tolerant title matching.
 */
object YouTubeTitleCleaner {
    private val LABEL_KEYWORDS = setOf(
        "t-series", "t series", "tseries", "zee music", "zeemusic", "yrf", "yash raj",
        "sony music", "sonymusic", "tips", "saregama", "speed records", "white hill",
        "desi music", "vevo", "topic", "records", "official", "films", "productions",
        "studio", "entertainment", "soundtrack", "jukebox", "tv", "music india",
        "shemaroo", "venus", "eros", "times music", "jatt", "crown records", "geet mp3",
    )

    private val NOISE_REGEX = Regex(
        """\b(official\s*(?:music\s*)?(?:video|audio)|music\s*video|lyric(?:al|s)?\s*(?:video)?|full\s*(?:video|audio|song|track)|video\s*song|audio\s*song|hd\s*video|4k\s*(?:video|uhd)?|8k|uhd|hd|teaser|trailer|promo|reprise|unplugged|acoustic|live\s*performance|starring|feat\.?|ft\.?|prod\.?|new\s*song|latest\s*song|hit\s*song|trending|whatsapp\s*status|status|shorts?|reels?|song|songs|gaana|gana)\b""",
        RegexOption.IGNORE_CASE,
    )

    fun isTopicChannel(channelName: String): Boolean {
        val lower = channelName.lowercase().trim()
        if (lower.isBlank()) return false
        return lower == "topic" ||
            lower.endsWith("- topic") ||
            lower.endsWith("– topic") ||
            lower.endsWith("— topic")
    }

    fun cleanChannelArtist(channelName: String): String {
        return channelName
            .replace(Regex("""\s*[-–—]\s*topic\s*$""", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    fun isRecordLabelChannel(channelName: String): Boolean {
        val lower = channelName.lowercase().trim()
        if (lower.isBlank()) return true
        return LABEL_KEYWORDS.any { lower.contains(it) }
    }

    /**
     * Extracts all clean title segments across pipe (`|`) and dash/colon (`-`, `:`) separators
     * so both `Song Title - Movie` and `Artist - Song Title` formats are handled accurately.
     */
    fun extractCandidateTitles(rawTitle: String): List<String> {
        val withoutBrackets = stripBracketedTags(rawTitle)
        val pipeParts = withoutBrackets
            .split("|", "•", "//")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .take(3)

        return buildList {
            for (pipePart in pipeParts) {
                val subParts = pipePart.split(":", " - ", " – ", " — ")
                    .map { normalizeTitleForComparison(it) }
                    .filter { it.length >= 2 && !isRecordLabelChannel(it) }
                addAll(subParts)
                val normWhole = normalizeTitleForComparison(pipePart)
                if (normWhole.length >= 2 && !isRecordLabelChannel(normWhole)) {
                    add(normWhole)
                }
            }
        }.distinct()
    }

    /**
     * Produces ordered clean search queries from most specific to broadest song title.
     */
    fun buildSearchQueries(rawTitle: String, rawChannel: String): List<String> {
        val withoutBrackets = stripBracketedTags(rawTitle)
        val pipeParts = withoutBrackets
            .split("|", "•", "//")
            .map { it.trim() }
            .filter { it.isNotBlank() }
        val pipePrimary = pipeParts.firstOrNull().orEmpty()
        val pipeSecondary = pipeParts.getOrNull(1).orEmpty()

        val colonParts = pipePrimary.split(":", "-", "–", "—")
            .map { stripNoiseWords(it) }
            .filter { it.length >= 2 }

        val cleanedFull = stripNoiseWords(pipePrimary)
        val primarySegment = colonParts.firstOrNull().orEmpty()
        val secondarySegment = colonParts.getOrNull(1).orEmpty()
        val cleanedSecondaryPipe = stripNoiseWords(pipeSecondary)
            .split(":", "-", "–", "—")
            .firstOrNull()
            .orEmpty()
            .trim()
        val cleanArtist = if (isRecordLabelChannel(rawChannel)) {
            ""
        } else {
            stripNoiseWords(rawChannel.split(",", "&", "feat.", "ft.").firstOrNull().orEmpty())
        }

        return buildList {
            if (primarySegment.isNotBlank() && cleanArtist.isNotBlank()) {
                add("$primarySegment $cleanArtist")
            }
            if (primarySegment.isNotBlank() && secondarySegment.isNotBlank() && primarySegment != secondarySegment) {
                add("$primarySegment $secondarySegment")
            }
            if (cleanedFull.isNotBlank() && cleanArtist.isNotBlank()) {
                add("$cleanedFull $cleanArtist")
            }
            if (primarySegment.isNotBlank() && !isRecordLabelChannel(primarySegment)) {
                add(primarySegment)
            }
            if (secondarySegment.length >= 2 && !isRecordLabelChannel(secondarySegment)) {
                add(secondarySegment)
            }
            if (cleanedFull.isNotBlank() && cleanedFull != primarySegment && !isRecordLabelChannel(cleanedFull)) {
                add(cleanedFull)
            }
            if (cleanedSecondaryPipe.length >= 2 && !isRecordLabelChannel(cleanedSecondaryPipe)) {
                add(cleanedSecondaryPipe)
            }
        }
            .map { it.replace(MULTI_SPACE_REGEX, " ").trim() }
            .filter { it.length >= 2 }
            .distinct()
    }

    fun extractPrimaryTitle(rawTitle: String): String {
        val withoutBrackets = stripBracketedTags(rawTitle)
        val pipePrimary = withoutBrackets.split("|", "•", "//").firstOrNull().orEmpty()
        val firstSegment = pipePrimary.split(":", "-", "–", "—").firstOrNull().orEmpty()
        return normalizeTitleForComparison(firstSegment)
            .ifBlank { normalizeTitleForComparison(pipePrimary) }
    }

    fun normalizeTitleForComparison(input: String): String {
        val cleaned = stripNoiseWords(stripBracketedTags(input))
        return cleaned
            .lowercase()
            .replace(NON_ALNUM_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
    }

    /**
     * Collapses common Romanized vowel doublings (e.g., "maahi" -> "mahi", "raanjhanaa" -> "ranjhana")
     * so spelling variations between YouTube and catalog metadata match cleanly.
     */
    fun normalizePhonetic(input: String): String {
        return normalizeTitleForComparison(input)
            .replace("aa", "a")
            .replace("ee", "i")
            .replace("ii", "i")
            .replace("oo", "u")
            .replace("uu", "u")
    }

    fun isTitleMatch(rawYouTubeTitle: String, candidateTitle: String): Boolean {
        val cand = normalizePhonetic(candidateTitle)
        if (cand.isBlank()) return false

        val candidateTargets = buildList {
            add(normalizePhonetic(extractPrimaryTitle(rawYouTubeTitle)))
            add(normalizePhonetic(rawYouTubeTitle.split("|", "•", "//").firstOrNull().orEmpty()))
            extractCandidateTitles(rawYouTubeTitle).forEach { add(normalizePhonetic(it)) }
        }.filter { it.isNotBlank() }.distinct()

        for (target in candidateTargets) {
            if (cand == target) return true
            if (target.length >= 4 && cand.length >= 4 && (cand.contains(target) || target.contains(cand))) {
                return true
            }
            val targetTokens = target.split(" ").filter { it.length >= 3 }.toSet()
            val candTokens = cand.split(" ").filter { it.length >= 3 }.toSet()
            if (targetTokens.isNotEmpty() && candTokens.isNotEmpty()) {
                val overlap = targetTokens.intersect(candTokens).size
                val minNeeded = if (minOf(targetTokens.size, candTokens.size) == 1) 1 else 2
                if (overlap >= minNeeded) return true
            }
        }
        return false
    }

    private val PAREN_BRACKET_REGEX = Regex("""\([^)]*\)""")
    private val SQUARE_BRACKET_REGEX = Regex("""\[[^\]]*\]""")
    private val CURLY_BRACKET_REGEX = Regex("""\{[^}]*\}""")
    private val SOCIAL_TAG_REGEX = Regex("""[@#]\S+""")
    private val MULTI_SPACE_REGEX = Regex("""\s+""")
    private val NON_ALNUM_REGEX = Regex("""[^\p{L}0-9\s]""")
    private val NON_NOISE_CHAR_REGEX = Regex("""[^\p{L}0-9\s'&]""")

    private fun stripBracketedTags(input: String): String {
        return input
            .replace(PAREN_BRACKET_REGEX, " ")
            .replace(SQUARE_BRACKET_REGEX, " ")
            .replace(CURLY_BRACKET_REGEX, " ")
            .replace(SOCIAL_TAG_REGEX, " ")
    }

    private fun stripNoiseWords(input: String): String {
        return input
            .replace(NOISE_REGEX, " ")
            .replace(NON_NOISE_CHAR_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
    }
}
