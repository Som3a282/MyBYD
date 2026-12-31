package com.bydmate.app.voice

/** How a word sounds, roughly: the letters a recognizer mixes up become one, vowels go. English and
 *  Arabic. Pure. */
internal object SoundKey {
    private val PAIRS = listOf("ph" to "f", "ck" to "k", "sh" to "s", "th" to "t", "wh" to "w", "gh" to "g")
    private val SAME = buildMap {
        fun put(sound: Char, letters: String) = letters.forEach { put(it, sound) }
        put('k', "cqkك")
        put('k', "ق")
        put('s', "szxسصزثظ")
        put('t', "tdتطدضذ")
        put('p', "bpب")
        put('f', "fvف")
        put('j', "gjجغ")
        put('h', "هحخ")
        put('m', "mم")
        put('n', "nن")
        put('l', "lل")
        put('r', "rر")
        put('c', "ش")
    }

    fun of(text: String): String {
        var word = MeaningText.normalize(text)
        for ((from, to) in PAIRS) word = word.replace(from, to)
        val out = StringBuilder()
        for (c in word) {
            val sound = SAME[c] ?: c.takeIf { it.isDigit() } ?: continue
            if (out.lastOrNull() != sound) out.append(sound)
        }
        return out.toString()
    }

    /** Letters to add, drop or change to turn [a] into [b]. */
    fun distance(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val row = IntArray(b.length + 1)
            row[0] = i + 1
            for (j in b.indices) {
                val change = previous[j] + if (a[i] == b[j]) 0 else 1
                row[j + 1] = minOf(change, row[j] + 1, previous[j + 1] + 1)
            }
            previous = row
        }
        return previous[b.length]
    }
}
