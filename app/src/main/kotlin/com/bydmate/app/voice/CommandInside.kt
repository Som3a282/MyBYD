package com.bydmate.app.voice

/**
 * A command in the middle of a longer sentence: "man, it's stuffy, open my window for a bit". Only for
 * words said straight to the assistant; talk about a command ("he said open the window"), a "don't" and
 * a command whose rest changes its meaning ("open the window … on the left") are left alone. Pure.
 */
internal object CommandInside {
    private val LANGUAGES = setOf(VoiceLanguage.EN, VoiceLanguage.AR)
    private const val MAX_WORDS = 30
    private const val MIN_SPAN = 2
    private const val NEAR = 3
    private const val EDGES = ".,!?؟،;:\""

    /** Words that sound like talk but only lead a request. */
    private val LEADS = Regex("(^| )(i (told|asked) you( to)?|i said|if you (can|could|dont mind)|if possible|لو (سمحت|سمحتي|ممكن|تقدر|تقدري)|قلتلك|بقولك)( |$)")
    private val TALK = Regex(
        "(^| )(said|says|told|tells|asked|yesterday|tomorrow|later|why|did|didnt|does|how|what|where|who|unless|if|when|he|she|they|" +
            "قال|قالي|قالت|قالتلي|قلت|قلتله|قلتلها|امبارح|بكره|بعدين|ليه|لو|لما|هو|هي|مين|كان|كانت|كنت|ازاي|فين|هل)( |$)",
    )
    private val CHANGES = Regex(
        "(^| )([0-9٠-٩]+|percent|passengers?|drivers?|rear|back|left|right|front|other|his|her|their|" +
            "(ال)?(سواق|راكب|ورا|وراني|خلفي|يمين|شمال|تاني|تانيه|اللي))( |$)",
    )

    private class Span(val from: Int, val to: Int)

    /** The command or commands said inside [text], as one sentence; [isCommand] tells whether some words are one. */
    fun find(text: String, language: VoiceLanguage, isCommand: (String) -> Boolean): String? {
        val words = text.split(Regex("\\s+")).map { it.trim { c -> c in EDGES } }.filter { it.isNotEmpty() }
        val said = MeaningText.normalize(text)
        val isTalk = MeaningText.forbids(said) || TALK.containsMatchIn(said.replace(LEADS, "  "))
        if (language !in LANGUAGES || words.size !in MIN_SPAN + 1..MAX_WORDS || isTalk) return null
        val spans = spans(words, isCommand)
        if (spans.isEmpty() || !rest(words, spans).all { isHarmless(it) }) return null
        val and = if (language == VoiceLanguage.AR) " و" else " and "
        val parts = spans.map { words.subList(it.from, it.to).joinToString(" ") }
        return parts.joinToString(and).takeIf { parts.size == 1 || isCommand(it) } ?: parts.first()
    }

    /** From the left, each time the longest words that make a command. */
    private fun spans(words: List<String>, isCommand: (String) -> Boolean): List<Span> {
        val found = mutableListOf<Span>()
        var from = 0
        while (from <= words.size - MIN_SPAN) {
            val to = (words.size downTo from + MIN_SPAN).firstOrNull { isCommand(words.subList(from, it).joinToString(" ")) }
            if (to != null) found += Span(from, to)
            from = to ?: (from + 1)
        }
        return found
    }

    /** What is said before the first command and after each one. */
    private fun rest(words: List<String>, spans: List<Span>): List<Pair<List<String>, List<String>>> =
        listOf(words.subList(0, spans.first().from) to emptyList<String>()) + spans.mapIndexed { i, span ->
            val after = words.subList(span.to, spans.getOrNull(i + 1)?.from ?: words.size)
            after to after.take(NEAR)
        }

    private fun isHarmless(rest: Pair<List<String>, List<String>>): Boolean =
        !MeaningText.isDoubtful(MeaningText.normalize(rest.first.joinToString(" "))) &&
            !CHANGES.containsMatchIn(MeaningText.normalize(rest.second.joinToString(" ")))
}
