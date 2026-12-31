package com.bydmate.app.voice

/**
 * Everyday things people say to an assistant, answered without internet. A phrase counts only when it
 * is one of these as a whole, so no command and no sentence between passengers is taken for one. Pure.
 */
internal object SmallTalk {

    /** [id] goes to the journal, never what was said. */
    class Reply(val id: String, val text: String)

    private class Topic(val id: String, val en: Pair<Regex, List<String>>, ar: Pair<List<String>, List<String>>) {
        val arPhrases: Set<List<String>> = ar.first.map(::arabic).toSet()
        val arReplies: List<String> = ar.second
    }

    private val TOPICS = listOf(
        // Never "thank you" in an answer: the driver's own "thank you" right after it would pass for its echo.
        Topic(
            "how_are_you",
            Regex("(and )?how (are|re) you( doing| going)?( today| now)?|how you doing|hows it going|how is it going|" +
                "are you (ok|okay|good|fine)|whats up|what is up|how do you do") to
                listOf("I'm doing great! How can I help?", "Very well! Where are we going today?"),
            listOf(
                "ازيك", "ازيك عامل ايه", "ازيك عاملة ايه", "ازيك النهاردة", "عامل ايه", "عاملة ايه", "عامل ايه النهاردة",
                "اخبارك ايه", "ايه اخبارك", "اخبارك", "ازيك اخبارك ايه", "كيف حالك", "كيف الحال", "كيفك", "شلونك", "انت كويس",
            ) to listOf("أنا بخير الحمد لله. أقدر أساعدك في إيه؟", "الحمد لله تمام. تحب نروح فين النهاردة؟"),
        ),
        Topic(
            "thanks",
            Regex("(ok |okay )?(thanks|thank you|thank you very much|thank you so much|thanks a lot|many thanks)|(good|great|nice) (job|work)|" +
                "well done") to listOf("You're welcome.", "Any time."),
            listOf(
                "شكرا", "اوكي شكرا", "طيب شكرا", "تمام شكرا", "ماشي شكرا", "شكرا ليك", "شكرا ليكي", "شكرا يا حبيبتي", "شكرا لك", "شكرا جزيلا", "الف شكر", "متشكر", "متشكرة", "تسلم", "تسلمي", "الله يخليك",
                "برافو", "برافو عليك",
            ) to listOf("العفو.", "تحت أمرك."),
        ),
        Topic(
            "nothing_more",
            Regex("(no |ok |okay )?(nothing|nothing else|thats all|that is all|thats it|never mind|im good|im done|no thanks|no thank you)" +
                "( for now)?( thanks| thank you)?") to listOf("Okay."),
            listOf(
                "مفيش حاجة", "ولا حاجة", "ولا حاجة شكرا", "لا شكرا", "خلاص", "خلاص شكرا", "خلاص كده", "كفاية", "كفاية كده", "مش عايز حاجة",
                "مش عايزة حاجة", "بس كده", "بس كده شكرا",
            ) to listOf("تمام."),
        ),
        Topic(
            "hello",
            Regex("(hello|hi|hey)( there)?( again)?") to listOf("Hello! How can I help?"),
            listOf("اهلا", "اهلا وسهلا", "مرحبا", "هاي", "الو", "هلو") to listOf("أهلا بيك. أقدر أساعدك في إيه؟"),
        ),
        Topic(
            "salam",
            Regex("(al )?(salam|salaam)( alaikum| aleikum)?") to listOf("Wa alaikum assalam."),
            listOf("السلام عليكم", "سلام عليكم", "السلام عليكم ورحمة الله وبركاته") to listOf("وعليكم السلام ورحمة الله."),
        ),
        Topic(
            "good_morning",
            Regex("good morning") to listOf("Good morning! Have a safe drive."),
            listOf("صباح الخير", "صباح النور", "صباح الفل") to listOf("صباح النور! رحلة سعيدة."),
        ),
        Topic(
            "good_evening",
            Regex("good (evening|afternoon)") to listOf("Good evening! Have a safe drive."),
            listOf("مساء الخير", "مساء النور") to listOf("مساء النور! رحلة سعيدة."),
        ),
        Topic(
            "goodbye",
            Regex("(ok |okay )?(bye|goodbye|good bye|bye bye|see you|see you later|good night|гудбай|бай|бай бай)") to listOf("Goodbye. Drive safely."),
            listOf("باي", "باي باي", "جود باي", "جودباي", "مع السلامة", "سلام", "تصبح على خير", "تصبحي على خير") to listOf("مع السلامة."),
        ),
        Topic(
            "who_are_you",
            Regex("who are you|what are you|(whats|what is) your name|introduce yourself") to
                listOf("I'm your car's assistant. I open windows, set the climate and answer questions about the car."),
            listOf("انت مين", "مين انت", "انتي مين", "اسمك ايه", "ايه اسمك", "ما اسمك", "من انت", "عرفني بنفسك") to
                listOf("أنا مساعد العربية. بفتح الشبابيك وبظبط التكييف وبرد على أسئلتك عن العربية."),
        ),
        Topic(
            "what_can_you_do",
            Regex("what can you do|what do you do|(how )?can you help me|help|help me|what can i (say|ask)") to
                listOf("Try: open my window, set the temperature to 22, open the sunroof, or how much range is left."),
            listOf(
                "تقدر تعمل ايه", "تقدري تعملي ايه", "بتعمل ايه", "ممكن تعمل ايه", "بتعرف تعمل ايه", "ساعدني", "ساعديني",
                "ماذا تستطيع ان تفعل",
            ) to listOf("جرب: افتح شباكي، خلي التكييف على 22، افتح فتحة السقف، أو فاضل كام كيلو."),
        ),
        Topic(
            "i_love_you",
            Regex("i love you|you are (great|good|amazing|awesome|the best|smart)") to listOf("That's very kind. I like our trips too."),
            listOf("بحبك", "انا بحبك", "انت جميل", "انت شاطر", "انت ممتاز") to listOf("ده من ذوقك. وأنا كمان بحب مشاويرنا."),
        ),
        Topic(
            "joke",
            Regex("tell me a joke|(another|a) joke|make me laugh|say something funny") to listOf(
                "Why don't electric cars ever get tired? They always take time to recharge.",
                "I wanted to tell you a petrol joke, but I ran out of gas.",
            ),
            listOf("قول نكتة", "قولي نكتة", "قولي نكته تانية", "احكيلي نكتة", "نكتة", "ضحكني", "ضحكيني") to
                listOf("مرة عربية كهربا راحت للدكتور، قالها: إنتي محتاجة ترتاحي وتشحني."),
        ),
    )

    /** After these nobody waits for more: the assistant answers and goes. */
    fun ends(id: String): Boolean = id in setOf("thanks", "goodbye", "nothing_more")

    /** Every answer, to have them spoken ahead of time. */
    fun answers(language: VoiceLanguage): List<String> =
        TOPICS.flatMap { if (language == VoiceLanguage.AR) it.arReplies else it.en.second }

    /** The answer to [text], or null when it is none of these. [turn] picks between two wordings. */
    fun reply(text: String, language: VoiceLanguage, turn: Int = 0): Reply? = when (language) {
        VoiceLanguage.EN -> {
            val said = VoiceText.fold(text)
            TOPICS.firstOrNull { it.en.first.matches(said) }?.let { Reply(it.id, it.en.second.pick(turn)) }
        }
        VoiceLanguage.AR -> {
            val said = arabic(text)
            TOPICS.firstOrNull { said in it.arPhrases }?.let { Reply(it.id, it.arReplies.pick(turn)) }
        }
        else -> null
    }

    private fun List<String>.pick(turn: Int): String = this[Math.floorMod(turn, size)]

    private fun arabic(text: String): List<String> = ArabicVoiceText.tokens(text)
}
