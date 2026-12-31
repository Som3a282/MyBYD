package com.bydmate.app.voice

/**
 * "My window" and "my seat" for whoever is speaking: replaces the speaker's own words with the name
 * of their seat before the phrase meets the offline table, so half, a little, percentages and
 * "except mine" keep working. English and Arabic. Pure.
 */
@Suppress("TooManyFunctions") // small word-list lookups that share the private tables
internal object OwnPlace {

    @Suppress("LongParameterList") // one language's word lists, always passed by name
    private class Words(
        val pack: VoiceLangPack,
        ownWindow: List<String>,
        ownWindowAfter: Map<String, List<String>>,
        ownSeat: List<String>,
        windows: Map<SpeakerSeat, String>,
        seats: Map<SpeakerSeat, String>,
        answers: Map<SpeakerSeat, List<String>>,
        val bareWindow: Set<String>,
        val namedBefore: Set<String>,
        val namedAfter: Set<String>,
        mine: List<String>,
        val question: String,
        val questionHint: String,
    ) {
        // Longest first: "window next to me" before a shorter phrase it could contain.
        val ownWindow = ownWindow.map(pack::words).sortedByDescending { it.size }
        val ownWindowAfter = ownWindowAfter.mapValues { (_, v) -> v.map(pack::words) }
        val ownSeat = ownSeat.map(pack::words).sortedByDescending { it.size }
        val windows = windows.mapValues { pack.words(it.value) }
        val seats = seats.mapValues { pack.words(it.value) }
        val mine = mine.map(pack::words)
        val answers = answers.flatMap { (seat, list) -> list.map { pack.words(it) to seat } }.toMap()
    }

    private val EN = Words(
        pack = VoiceLangPack.EN,
        ownWindow = listOf("my window", "my side window", "window next to me", "window beside me", "window on my side"),
        ownWindowAfter = mapOf("except" to listOf("mine")),
        ownSeat = listOf("my seat"),
        windows = mapOf(
            SpeakerSeat.DRIVER to "driver window", SpeakerSeat.PASSENGER to "passenger window",
            SpeakerSeat.REAR_LEFT to "rear left window", SpeakerSeat.REAR_RIGHT to "rear right window",
        ),
        seats = mapOf(
            SpeakerSeat.DRIVER to "driver seat", SpeakerSeat.PASSENGER to "passenger seat",
            SpeakerSeat.REAR_LEFT to "rear left seat", SpeakerSeat.REAR_RIGHT to "rear right seat",
        ),
        answers = mapOf(
            SpeakerSeat.DRIVER to variants(listOf("driver", "driver's", "drivers", "front left")),
            SpeakerSeat.PASSENGER to variants(listOf("passenger", "passenger's", "passengers", "front passenger", "front right")),
            SpeakerSeat.REAR_LEFT to variants(listOf("rear left", "back left", "left rear", "left back", "behind the driver")),
            SpeakerSeat.REAR_RIGHT to
                variants(listOf("rear right", "back right", "right rear", "right back", "behind the passenger")),
        ),
        bareWindow = setOf("window"),
        namedBefore = setOf(
            "driver", "drivers", "passenger", "passengers", "left", "right", "front", "rear", "back", "every", "all",
            "each", "other", "her", "his", "their", "your", "side",
        ),
        namedAfter = setOf("on", "in", "next", "beside", "behind", "of", "for"),
        mine = listOf("mine", "my one", "my side"),
        question = "Which window?",
        questionHint = "Which window? Driver, passenger, rear left or rear right",
    )

    private val AR = Words(
        pack = VoiceLangPack.AR,
        ownWindow = listOf("شباكي", "نافذتي", "ازازي", "قزازي", "زجاجي") +
            listOf("شباك", "نافذة", "ازاز", "قزاز", "زجاج").flatMap { w ->
                listOf("$w بتاعي", "$w بتاعتي", "$w جنبي", "$w اللي جنبي", "$w بجانبي", "$w بجواري")
            },
        ownWindowAfter = emptyMap(),
        ownSeat = listOf("كرسيي", "مقعدي", "كرسي بتاعي", "مقعد بتاعي"),
        windows = mapOf(
            SpeakerSeat.DRIVER to "شباك السواق", SpeakerSeat.PASSENGER to "شباك الراكب",
            SpeakerSeat.REAR_LEFT to "شباك خلفي شمال", SpeakerSeat.REAR_RIGHT to "شباك خلفي يمين",
        ),
        seats = mapOf(
            SpeakerSeat.DRIVER to "كرسي السواق", SpeakerSeat.PASSENGER to "كرسي الراكب",
            SpeakerSeat.REAR_LEFT to "كرسي خلفي شمال", SpeakerSeat.REAR_RIGHT to "كرسي خلفي يمين",
        ),
        answers = mapOf(
            SpeakerSeat.DRIVER to listOf("السواق", "السائق", "شباك السواق", "شباك السائق", "نافذة السائق", "امامي شمال", "قدام شمال"),
            SpeakerSeat.PASSENGER to listOf("الراكب", "شباك الراكب", "نافذة الراكب", "امامي يمين", "قدام يمين", "جنب السواق"),
            SpeakerSeat.REAR_LEFT to rearAnswers(listOf("شمال", "يسار"), "ورا السواق", "خلف السائق"),
            SpeakerSeat.REAR_RIGHT to rearAnswers(listOf("يمين"), "ورا الراكب", "خلف الراكب"),
        ),
        bareWindow = setOf("شباك", "نافذه"),
        namedBefore = emptySet(),
        namedAfter = setOf(
            "سواق", "سائق", "سايق", "راكب", "امامي", "اماميه", "قدام", "قدامي", "قداماني", "خلفي", "خلفيه", "ورا", "وراني",
            "ورانيه", "شمال", "يسار", "ايسر", "يسري", "يمين", "ايمن", "يمني", "اللي", "تاني", "ثاني",
        ),
        mine = listOf("بتاعي", "بتاعتي", "اللي جنبي", "جنبي"),
        question = "أي شباك؟",
        questionHint = "أي شباك؟ السواق، الراكب، ورا شمال أو ورا يمين",
    )

    private fun variants(names: List<String>): List<String> = names.flatMap { listOf(it, "$it window", "$it one", "$it side") }

    private fun rearAnswers(sides: List<String>, vararg more: String): List<String> =
        sides.flatMap { side ->
            listOf("خلفي", "خلفية", "ورا", "وراني").flatMap { rear ->
                listOf("$rear $side", "$side $rear", "$side في $rear", "شباك $rear $side", "شباك $side $rear")
            }
        } + more

    private fun wordsOf(language: VoiceLanguage): Words? = when (language) {
        VoiceLanguage.EN -> EN
        VoiceLanguage.AR -> AR
        else -> null
    }

    /** The speaker named their own window or seat, so the answer depends on where they sit. */
    fun mentionsWindow(text: String, language: VoiceLanguage): Boolean {
        val w = wordsOf(language) ?: return false
        val words = w.pack.words(text)
        return words.indices.any { ownWindowAt(w, words, it) > 0 }
    }

    fun mentionsSeat(text: String, language: VoiceLanguage): Boolean {
        val w = wordsOf(language) ?: return false
        val words = w.pack.words(text)
        return words.indices.any { i -> w.ownSeat.any { words.startsWithAt(i, it) } }
    }

    /** [words] with the speaker's own window and seat named by [seat]. */
    fun name(words: List<String>, language: VoiceLanguage, seat: SpeakerSeat): List<String> {
        val w = wordsOf(language) ?: return words
        val out = ArrayList<String>(words.size + 2)
        var i = 0
        while (i < words.size) {
            val window = ownWindowAt(w, words, i)
            val own = w.ownSeat.firstOrNull { words.startsWithAt(i, it) }
            when {
                window > 0 -> { out += w.windows.getValue(seat); i += window }
                own != null -> { out += w.seats.getValue(seat); i += own.size }
                else -> out += words[i++]
            }
        }
        return out
    }

    /** [words] with a window nobody named ("open the window") taken as the speaker's, or null when there is none. */
    fun nameBareWindow(words: List<String>, language: VoiceLanguage, seat: SpeakerSeat): List<String>? {
        val w = wordsOf(language) ?: return null
        val at = words.indices.filter { i ->
            words[i] in w.bareWindow && words.getOrNull(i - 1) !in w.namedBefore && !namedAfter(w, words, i + 1)
        }
        if (at.isEmpty()) return null
        return words.flatMapIndexed { i, word -> if (i in at) w.windows.getValue(seat) else listOf(word) }
    }

    /** "driver", "the rear left one", «ورا يمين»: the seat named in answer to [question], or null. */
    fun answer(text: String, language: VoiceLanguage): SpeakerSeat? {
        val w = wordsOf(language) ?: return null
        return w.answers[w.pack.words(text)]
    }

    /** "Mine", "my window": the answer of someone who expects their seat to be known. */
    fun isMine(text: String, language: VoiceLanguage): Boolean {
        val w = wordsOf(language) ?: return false
        val words = w.pack.words(text)
        return words in w.mine || words in w.ownWindow
    }

    /** The phrase for the agent, with where the speaker sits when they speak of their own place. */
    fun withSeatNote(text: String, language: VoiceLanguage, seat: SpeakerSeat?): String {
        if (!mentionsWindow(text, language) && !mentionsSeat(text, language)) return text
        val note = when (seat) {
            SpeakerSeat.DRIVER -> "the speaker is the driver"
            SpeakerSeat.PASSENGER -> "the speaker is the front passenger"
            SpeakerSeat.REAR_LEFT -> "the speaker sits rear left, behind the driver"
            SpeakerSeat.REAR_RIGHT -> "the speaker sits rear right, behind the front passenger"
            null -> "the speaker's seat is unknown, ask which one before acting"
        }
        return "$text ($note)"
    }

    /** What is said, and the longer text shown, when the speaker's seat is not clear. */
    fun question(language: VoiceLanguage): Pair<String, String> =
        (wordsOf(language) ?: EN).let { it.question to it.questionHint }

    private fun namedAfter(w: Words, words: List<String>, i: Int): Boolean {
        val next = words.getOrNull(i) ?: return false
        return next in w.namedAfter || next == "علي" && words.getOrNull(i + 1) in w.namedAfter
    }

    private fun ownWindowAt(w: Words, words: List<String>, i: Int): Int {
        w.ownWindow.firstOrNull { words.startsWithAt(i, it) }?.let { return it.size }
        val after = words.getOrNull(i - 1)?.let { w.ownWindowAfter[it] } ?: return 0
        return after.firstOrNull { words.startsWithAt(i, it) }?.size ?: 0
    }

    private fun List<String>.startsWithAt(start: Int, seq: List<String>): Boolean =
        seq.isNotEmpty() && start + seq.size <= size && seq.indices.all { this[start + it] == seq[it] }
}
