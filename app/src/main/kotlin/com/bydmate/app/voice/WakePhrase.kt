package com.bydmate.app.voice

/**
 * The words of the first phrase after "BYD" woke the assistant. The recording starts at the wake
 * phrase itself, so nothing said in one breath is lost, and its text has to come off again. The
 * spellings are the ones the recognizers really wrote for calls recorded in the car. Pure.
 */
internal object WakePhrase {
    /** "BYD" written clearly: joined letters of up to [MAX_WORDS] words. */
    private val NAME = Regex(
        "(h|ha|hy|he|hey|hi|a|i|e|ey|k|kay)?(b|be|bee|bi|bl+|p|pi|d|v|vi|vie|vee)" +
            "(y|why|wy|wai|way|vay|vai|uy|uai|yi)(d|de|dee|di|dy)" +
            "|(б|би|бе|пи)(уай|вай|вой|ай|ый)(д|ди|де)" +
            "|(ه|ها|هاي|هي|اي)?(ب|بي)(واي|وا|وي|اي|وايي)(د|دي|ديه|ده|دين)",
    )

    /** "AB ID", "V ID", "BID": the middle letter got lost. No "a" in the middle: the English model writes
     *  Arabic «بعيد» and «بدي» as "baid" and "badi". */
    private val WORN = Regex("(h|ha|hy|he|hey|hi|a|i|e|ey|y)?(b|be|bi|v|vi|vie|view|ve)(i|y|ii|ie)(d|di)")

    /** After "hey" even more is a call: "Hey BAD", "Hey VED", "Hi Bd", "Hey bi dear". */
    private val AFTER_HEY = Regex("(b|v|vi|ve|be)(i|ie|a|ai|e|y|ya|ii)(d|di|dear|deer)|bd")
    private val HEY = setOf("hey", "hay", "hi", "hy", "he", "hig", "ha", "ey")
    private val GREETING = setOf("hey", "hay", "hi", "ok", "okay", "a", "эй", "хей", "хай", "يا", "هاي", "هي", "اي")
    private val NEGATION = setOf("not", "dont", "don't", "no", "never", "لا", "ما", "مش", "بلاش", "اوعي", "اوعى", "لم", "لن", "متفتحش", "متقفلش", "не", "нет")

    /** The English model also knows Russian and mixes its letters into a call: "BиID". */
    private val LATIN = mapOf(
        'а' to 'a', 'е' to 'e', 'о' to 'o', 'и' to 'i', 'й' to 'i', 'в' to 'v', 'б' to 'b', 'д' to 'd', 'у' to 'u',
    )
    private const val MAX_WORDS = 4
    private const val MAX_LEAD = 3
    private const val CALL_WORDS = 3

    /** What follows the wake phrase ("" when nothing does), or null when [text] does not start with it. */
    fun after(text: String): String? {
        val raw = text.trim().split(Regex("[\\s,.!?،؟-]+")).filter { it.isNotEmpty() }
        val words = raw.map { VoiceText.fold(it).filter { c -> c.isLetterOrDigit() } }
        val start = if (words.firstOrNull() in GREETING) 1 else 0
        val lead = minOf(start + MAX_LEAD, words.lastIndex)
        // The clear spelling first, wherever it is, then the worn ones at the very beginning.
        return cut(raw, words, start..lead) { _, joined -> NAME.matches(joined) || NAME.matches(latin(joined)) }
            ?: cut(raw, words, 0..minOf(1, words.lastIndex)) { from, joined ->
                val plain = latin(joined)
                WORN.matches(plain) || from == 1 && words[0] in HEY && AFTER_HEY.matches(plain)
            }
    }

    private fun cut(raw: List<String>, words: List<String>, starts: IntRange, isName: (Int, String) -> Boolean): String? {
        for (from in starts) {
            // Longest first: "b y d" must not stop at "b y".
            for (count in minOf(MAX_WORDS, words.size - from) downTo 1) {
                if (isName(from, words.subList(from, from + count).joinToString(""))) {
                    return raw.drop(from + count).joinToString(" ")
                }
            }
        }
        return null
    }

    private fun latin(word: String): String = buildString(word.length) { word.forEach { append(LATIN[it] ?: it) } }

    /** Shorter and shorter endings of [text], for a wake phrase the recognizer garbled. Nothing after
     *  a "don't": cutting it off would turn the command round. */
    fun endings(text: String): List<String> {
        val words = text.trim().split(Regex("\\s+"))
        return (1..minOf(MAX_WORDS, words.size - 2))
            .takeWhile { cut -> VoiceText.fold(words[cut - 1]).filter { it.isLetter() || it == '\'' } !in NEGATION }
            .map { words.drop(it).joinToString(" ") }
    }

    /** The first phrase after a wake-up is too short to be a command of its own: only the call, garbled. */
    fun isOnlyCall(text: String): Boolean =
        after(text)?.isEmpty() ?: (text.trim().split(Regex("\\s+")).size <= CALL_WORDS)
}
