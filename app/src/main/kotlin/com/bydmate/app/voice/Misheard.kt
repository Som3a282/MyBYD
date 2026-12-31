package com.bydmate.app.voice

/**
 * "Fooled the merrors" is "fold the mirrors": a sentence no rule knows is tried again with its odd words
 * replaced by command words that sound the same. The result is an ordinary sentence, shown as such and
 * run through every check of a spoken one. Strict on purpose: whatever sounds like two different
 * commands stays unknown. English and Arabic. Pure.
 */
internal object Misheard {
    private const val MAX_WORDS = 8
    private const val MAX_FIXED = 2
    private const val MAX_TRIES = 160
    private const val MIN_LETTERS = 4
    private const val LONG_WORD = 7

    private class Option(val word: String, val cost: Int)

    // Heard in the car: a real word, but not next to "mirrors".
    private val EN_FOLD = setOf("full", "fooled", "fault", "fall", "fell", "fuel", "food", "phone", "hold", "called", "old", "bold", "fork", "for", "fool")
    // Taken for "mirrors" only right after one of those: "fooled the matters".
    private val EN_AFTER_FOLD = setOf("mitters", "mitter", "matters", "matter", "meters", "meter", "murders", "motors")
    private val EN_MIRRORS = setOf("merror", "merrors", "mirrow", "mirrows", "miror", "mirors", "mira", "miras", "mirrored", "murrors", "meerers", "mere")
    private val AR_MIRRORS = setOf("مراد", "مرات", "مراه", "مريات", "مرايه", "مرادي", "مراية", "مرئيات", "مرتبات", "ميرات", "مرييات")
    private val AR_MIRROR_VERBS = setOf("افتح", "اقفل", "قفل", "ضم", "اطوي", "لم", "افرد", "اغلق")

    /**
     * [text] as the command it sounds like, or null. [vocabulary]: the command words of [language].
     * [understand]: what a sentence runs, null for nothing; equal results are the same command.
     */
    fun correct(text: String, language: VoiceLanguage, vocabulary: Set<String>, understand: (String) -> Any?): String? {
        val pack = VoiceLangPack.of(language) ?: return null
        val raw = text.trim().trimEnd('.', '!', '?', '؟', '،', ',').split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (raw.isEmpty() || raw.size > MAX_WORDS) return null
        val words = byContext(raw, language, pack)
        val options = words.mapIndexed { i, word -> optionsFor(word, words[i] != raw[i], pack, vocabulary) }
        val found = sentences(options)
            .mapNotNull { (sentence, cost) -> understand(sentence)?.let { Triple(sentence, cost, it) } }
            .toList()
        val best = found.minOfOrNull { it.second } ?: return null
        val cheapest = found.filter { it.second == best }
        val same = cheapest.map { it.third }.distinct().size == 1
        return cheapest.first().first.takeIf { same && it != text }?.replaceFirstChar(Char::uppercaseChar)
    }

    /**
     * «فولد ذا ميرورز» is "fold the mirrors": English that the Arabic recognizer wrote in its own letters.
     * Every word must sound exactly like an English command word, and all readings must be one command.
     */
    fun englishInArabic(text: String, vocabulary: Set<String>, understand: (String) -> Any?): String? {
        val words = MeaningText.normalize(text).split(' ').filter { it.isNotEmpty() }
        if (words.size !in 2..MAX_WORDS || words.any { word -> word.any { it !in 'ء'..'ي' } }) return null
        val known = vocabulary.filter { word -> word.all { it in 'a'..'z' } } + "the" + "full"
        val bySound = known.groupBy(SoundKey::of)
        // «ذا» is "the" and never "out", which would turn "fold" round.
        val options = words.map { word ->
            val same = bySound[SoundKey.of(word)].orEmpty()
            (if ("the" in same) listOf("the") else same).map { Option(it, 0) }
        }
        if (options.any { it.isEmpty() }) return null
        val found = sentences(options).mapNotNull { (said, _) ->
            val sentence = if (understand(said) != null) said else correct(said, VoiceLanguage.EN, vocabulary, understand)
            sentence?.let { s -> understand(s)?.let { s to it } }
        }.toList()
        return found.firstOrNull()?.first?.takeIf { found.map { it.second }.distinct().size == 1 }?.replaceFirstChar(Char::uppercaseChar)
    }

    /** Words that are fine on their own and wrong only beside "mirrors". */
    private fun byContext(raw: List<String>, language: VoiceLanguage, pack: VoiceLangPack): List<String> {
        val plain = raw.map { pack.tokens(it).singleOrNull() ?: it }
        return when (language) {
            VoiceLanguage.EN -> englishMirrors(raw, plain)
            VoiceLanguage.AR -> arabicMirrors(raw, plain)
            else -> raw
        }
    }

    private fun englishMirrors(raw: List<String>, plain: List<String>): List<String> {
        val foldFirst = plain.first() in EN_FOLD || plain.first() == "fold"
        val likeMirrors = if (foldFirst && plain.last() in EN_AFTER_FOLD) EN_MIRRORS + plain.last() else EN_MIRRORS
        val mirrors = plain.map { if (it in likeMirrors) "mirrors" else it }
        if (mirrors.none { it.startsWith("mirror") }) return raw
        return raw.mapIndexed { i, word ->
            when {
                mirrors[i] != plain[i] -> "mirrors"
                i < mirrors.lastIndex && plain[i] in EN_FOLD -> "fold"
                else -> word
            }
        }
    }

    private fun arabicMirrors(raw: List<String>, plain: List<String>): List<String> {
        val verb = plain.getOrNull(plain.lastIndex - 1) in AR_MIRROR_VERBS
        return if (verb && plain.last() in AR_MIRRORS) raw.dropLast(1) + "المرايات" else raw
    }

    private fun optionsFor(word: String, settled: Boolean, pack: VoiceLangPack, vocabulary: Set<String>): List<Option> {
        val keep = Option(word, 0)
        val plain = pack.tokens(word).singleOrNull() ?: return listOf(keep)
        val known = settled || plain in vocabulary
        if (known || plain.length < MIN_LETTERS || plain.any(Char::isDigit)) return listOf(keep)
        val key = SoundKey.of(plain)
        val near = vocabulary.mapNotNull { known -> cost(plain, key, known)?.let { Option(withArticle(word, known), it) } }
        return listOf(keep) + near.sortedBy { it.cost }.take(MAX_NEAR)
    }

    private fun cost(word: String, key: String, known: String): Int? {
        if (known.length < MIN_LETTERS || key.isEmpty()) return null
        val letters = SoundKey.distance(word, known)
        val sameStart = SoundKey.of(known).firstOrNull() == key.first()
        val sounds = SoundKey.of(known) == key && key.length > 1
        return when {
            letters == 1 && sameStart -> 1
            sounds && letters <= 2 -> 1
            sounds && letters <= MIN_LETTERS -> 2
            letters == 2 && sameStart && minOf(word.length, known.length) >= LONG_WORD -> 2
            else -> null
        }
    }

    private fun withArticle(heard: String, known: String): String =
        if (heard.startsWith("ال") && !known.startsWith("ال")) "ال$known" else known

    /** Every sentence with one to [MAX_FIXED] replaced words, or with a word settled by its context. */
    private fun sentences(options: List<List<Option>>): Sequence<Pair<String, Int>> {
        var made = listOf(Triple(emptyList<String>(), 0, 0))
        for (choices in options) {
            made = made.flatMap { (words, cost, fixed) ->
                choices.map { Triple(words + it.word, cost + it.cost, fixed + if (it.cost > 0) 1 else 0) }
            }.filter { it.third <= MAX_FIXED }.sortedBy { it.second }.take(MAX_TRIES)
        }
        return made.asSequence().map { (words, cost, _) -> words.joinToString(" ") to cost }
    }

    private const val MAX_NEAR = 5
}
