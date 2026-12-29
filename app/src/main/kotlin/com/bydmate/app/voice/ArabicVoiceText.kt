package com.bydmate.app.voice

/**
 * Arabic (standard and Egyptian) normalization for the offline command table: one spelling per
 * word, no article, attached "و" and "لل" split off, number words as digits. Pure.
 */
internal object ArabicVoiceText {
    private val UNITS: Map<String, Int> = buildMap {
        fun put(n: Int, vararg forms: String) = forms.forEach { put(it, n) }
        put(0, "صفر")
        put(1, "واحد", "واحده", "احد", "احدي")
        put(2, "اثنان", "اثنين", "اتنين", "اثنا", "اثني", "اثنتين")
        put(3, "ثلاثه", "ثلاث", "تلاته", "تلات")
        put(4, "اربعه", "اربع")
        put(5, "خمسه", "خمس")
        put(6, "سته", "ست")
        put(7, "سبعه", "سبع")
        put(8, "ثمانيه", "ثماني", "ثمان", "تمانيه", "تمنيه", "تمن")
        put(9, "تسعه", "تسع")
    }
    private val TEENS: Map<String, Int> = mapOf(
        "عشره" to 10, "عشر" to 10, "حداشر" to 11, "اتناشر" to 12, "اطناشر" to 12, "تلتاشر" to 13, "تلاتاشر" to 13,
        "اربعتاشر" to 14, "خمستاشر" to 15, "ستاشر" to 16, "سبعتاشر" to 17, "تمنتاشر" to 18, "تمانتاشر" to 18,
        "تسعتاشر" to 19,
    )
    private val TENS: Map<String, Int> = mapOf(
        "عشرون" to 20, "عشرين" to 20, "ثلاثون" to 30, "ثلاثين" to 30, "تلاتين" to 30, "اربعون" to 40, "اربعين" to 40,
        "خمسون" to 50, "خمسين" to 50, "ستون" to 60, "ستين" to 60, "سبعون" to 70, "سبعين" to 70,
        "ثمانون" to 80, "ثمانين" to 80, "تمانين" to 80, "تسعون" to 90, "تسعين" to 90,
    )
    private val HUNDRED: Set<String> = setOf("ميه", "مايه")
    private val PERCENT: Set<String> = setOf("بالميه", "بالمايه")

    /** Words a joining "و" is split from even without "ال": the verbs and adverbs that start a second command. */
    private val AFTER_WA: Set<String> = TENS.keys + setOf(
        "افتح", "فتح", "نزل", "انزل", "اخفض", "خفض", "اقفل", "قفل", "اغلق", "سكر", "ارفع", "طلع", "وارب", "هوي",
        "اضبط", "ظبط", "خلي", "حط", "اجعل", "شغل", "فعل", "اطفي", "طفي", "وقف", "اوقف", "الغي", "عطل", "سخن", "دفي",
        "برد", "زود", "وطي", "قلل", "اكتم", "نور", "ولع", "شيل", "امسح", "حول", "خدني", "خذني", "وديني", "امن",
        "كمان", "ايضا", "بعدين", "بعدها",
    )
    private val TO_NUMBER = Regex("(?<!\\p{L})ل(?=\\p{Nd})")
    private const val MIN_ARTICLE_WORD = 5
    private val TEEN_SUFFIX: Set<String?> = setOf("عشر", "عشره")
    private val DEGREE = Regex("°[cC]?")

    /** [text] folded to one spelling and split into words; "و" and "لل" become words of their own. */
    fun tokens(text: String): List<String> {
        val folded = foldSpelling(VoiceText.fold(spellSymbols(text))).replace(TO_NUMBER, "ل ")
        val out = ArrayList<String>()
        for (raw in folded.split(' ')) {
            if (raw.isEmpty()) continue
            if (startsWithJoiningWaw(raw)) {
                out.add("و")
                addWord(raw.substring(1), out)
            } else {
                addWord(raw, out)
            }
        }
        return out
    }

    /** Number words as digits: خمسه و عشرين -> 25, خمسه عشر -> 15, حداشر -> 11. */
    fun digits(tokens: List<String>): List<String> {
        val out = ArrayList<String>(tokens.size)
        var i = 0
        while (i < tokens.size) {
            val unit = UNITS[tokens[i]]?.takeIf { it > 0 }
            val next = tokens.getOrNull(i + 1)
            val tens = if (next == "و") tokens.getOrNull(i + 2)?.let(TENS::get) else null
            if (unit != null && tens != null) {
                out.add((tens + unit).toString())
                i += 3
            } else if (unit != null && next in TEEN_SUFFIX) {
                out.add((10 + unit).toString())
                i += 2
            } else {
                out.add(singleDigit(tokens[i]) ?: tokens[i])
                i++
            }
        }
        return out
    }

    private fun singleDigit(token: String): String? =
        if (token in HUNDRED) "100" else (TENS[token] ?: TEENS[token] ?: UNITS[token])?.toString()

    private fun spellSymbols(text: String): String =
        text.replace(DEGREE, " درجه ").replace("%", " بالميه ").replace("٪", " بالميه ")

    private fun foldSpelling(text: String): String = buildString(text.length) {
        for (c in text) {
            when (c) {
                'ة' -> append('ه')
                'ئ' -> append('ي')
                'ؤ' -> append('و')
                'ء', 'ـ' -> Unit
                else -> append(c)
            }
        }
    }

    private fun startsWithJoiningWaw(word: String): Boolean {
        if (word.length < 2 || word[0] != 'و') return false
        val rest = word.substring(1)
        return rest in AFTER_WA || rest.startsWith("ال") && rest.length >= MIN_ARTICLE_WORD
    }

    /** One word without its article: "الشباك" -> "شباك", "للنص" -> "ل", "نص", "في الميه" -> "بالميه". */
    private fun addWord(word: String, out: MutableList<String>) {
        val bare = if (word.startsWith("ال") && word.length >= MIN_ARTICLE_WORD) word.substring(2) else word
        when {
            word in PERCENT -> out.add("بالميه")
            bare in HUNDRED && out.lastOrNull() == "في" -> out[out.lastIndex] = "بالميه"
            word.startsWith("لل") && word.length >= MIN_ARTICLE_WORD - 1 -> {
                out.add("ل")
                out.add(word.substring(2))
            }
            else -> out.add(bare)
        }
    }
}
