package com.bydmate.app.voice

import kotlin.random.Random

/** The three personalities in the assistant's offline languages; the Russian ones live in
 *  [AgentPersona]. The calm one keeps the plain words of [VoiceLanguage]. Pure. */
internal object PersonaPhrases {
    private const val DONE = "Готово"
    private const val FAILED = "Не получилось"
    private const val NOT_UNDERSTOOD = "Не понял"
    private const val ERROR = "Ошибка"
    private const val WORKING = "Выполняю"

    private val EN = mapOf(
        AgentPersona.SNARKY to mapOf(
            DONE to listOf("Done. You're welcome.", "There. Like magic.", "Done, boss.", "Easy. Next?"),
            FAILED to listOf("Nope. The car said no.", "Didn't work. Not my fault."),
            NOT_UNDERSTOOD to listOf("Once more, in human words?", "What was that?"),
        ),
        AgentPersona.ENGINEER to mapOf(
            DONE to listOf("Confirmed.", "Executed.", "Complete."),
            FAILED to listOf("Command failed.", "Negative. No response."),
            NOT_UNDERSTOOD to listOf("Unclear. Repeat the command.", "Say again."),
        ),
    )
    private val AR = mapOf(
        AgentPersona.SNARKY to mapOf(
            DONE to listOf("خلاص، عملتها. العفو.", "أهو، زي السحر.", "تمام يا باشا.", "سهلة. إيه تاني؟"),
            FAILED to listOf("لأ، العربية مش راضية.", "ما نفعتش، ومش غلطتي."),
            NOT_UNDERSTOOD to listOf("قولها تاني براحة؟", "إيه ده؟ قول تاني."),
        ),
        AgentPersona.ENGINEER to mapOf(
            DONE to listOf("تم.", "تم التنفيذ.", "اكتمل."),
            FAILED to listOf("فشل التنفيذ.", "لا يوجد رد من السيارة."),
            NOT_UNDERSTOOD to listOf("غير واضح. كرر الأمر.", "أعد من فضلك."),
        ),
    )

    private fun of(persona: AgentPersona, language: VoiceLanguage): Map<String, List<String>>? = when (language) {
        VoiceLanguage.EN -> EN[persona]
        VoiceLanguage.AR -> AR[persona]
        else -> null
    }

    /** What [persona] says for the outcome [key], or null when it has no words of its own. */
    fun say(key: String, persona: AgentPersona, language: VoiceLanguage, random: Random = Random.Default): String? {
        val outcome = when (key) {
            WORKING -> DONE
            ERROR -> FAILED
            else -> key
        }
        return of(persona, language)?.get(outcome)?.random(random)
    }

    fun all(persona: AgentPersona, language: VoiceLanguage): List<String> = of(persona, language)?.values?.flatten().orEmpty()
}
