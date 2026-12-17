package com.example.remote

sealed interface VoiceIntent {
    data class Command(val action: RemoteAction) : VoiceIntent
    data class PlayQuery(val query: String) : VoiceIntent
    data class SearchQuery(val query: String) : VoiceIntent
}

object VoiceCommandParser {
    private val pauseWords = setOf("pause", "stop", "ruko", "ruk jao", "band karo")
    private val playWords = setOf("play", "resume", "chalu", "chalu karo", "chalao")
    private val nextWords = setOf("next", "next song", "skip", "agla", "agla gana", "aage")
    private val prevWords = setOf("previous", "prev", "previous song", "back", "pichla", "pichla gana")
    private val likeWords = setOf("like", "like song", "favorite", "favourite")

    fun parse(rawSpeech: String): VoiceIntent {
        val cleaned = rawSpeech.trim().replace(Regex("""\s+"""), " ")
        val lower = cleaned.lowercase()

        when {
            lower in pauseWords -> return VoiceIntent.Command(RemoteAction.PAUSE)
            lower in playWords -> return VoiceIntent.Command(RemoteAction.PLAY)
            lower in nextWords -> return VoiceIntent.Command(RemoteAction.NEXT)
            lower in prevWords -> return VoiceIntent.Command(RemoteAction.PREVIOUS)
            lower in likeWords -> return VoiceIntent.Command(RemoteAction.TOGGLE_LIKE)
        }

        val playPrefix = Regex("""^(?:play|bajao|chalao|sunao)\s+(.+)$""", RegexOption.IGNORE_CASE)
            .find(cleaned)?.groupValues?.getOrNull(1)?.trim()
        if (!playPrefix.isNullOrBlank()) {
            return VoiceIntent.PlayQuery(playPrefix)
        }

        val playSuffix = Regex("""^(.+?)\s+(?:bajao|chalao|play karo)$""", RegexOption.IGNORE_CASE)
            .find(cleaned)?.groupValues?.getOrNull(1)?.trim()
        if (!playSuffix.isNullOrBlank()) {
            return VoiceIntent.PlayQuery(playSuffix)
        }

        return VoiceIntent.SearchQuery(cleaned)
    }
}
