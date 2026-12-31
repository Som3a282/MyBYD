package com.bydmate.app.voice

import android.util.Log

sealed interface ParseResult {
    /** One utterance can run several dispatchable commands (both seats, the windows "кроме"
     *  one, "A и B"). Single-command callers keep using [command]. */
    data class Command(val commands: List<String>) : ParseResult {
        constructor(command: String) : this(listOf(command))
        val command: String? get() = commands.singleOrNull()
    }
    data class RelativeTemp(val sign: Int) : ParseResult
    data class Volume(val payload: String) : ParseResult
    /** A question answered from the car's readings; nothing is dispatched. */
    data class Ask(val question: VehicleQuestion) : ParseResult
    /** Yandex Music's personal mix, started like the agent's play_music with no query. */
    data object Music : ParseResult
    /** A route to the driver's Home or Work ([shortcut] "home" / "work"), as the agent routes «домой». */
    data class Navigate(val shortcut: String, val go: Boolean = true) : ParseResult
    /** The navigator chosen for routes, launched like the agent's launch_app for «навигатор». */
    data object OpenNavigator : ParseResult
    data object Unrecognized : ParseResult
}

/**
 * Offline voice commands for languages with a built-in dictionary ([VoiceLangPack]). A phrase
 * runs only when it equals, word for word after normalization, a phrase of that pack's dictionary
 * ([VoiceDictionary]). Compounds joined by the pack's joiners run when every part is a dictionary
 * command of its own; anything else (including languages without an offline pack) is
 * [ParseResult.Unrecognized] and goes to the agent. Deterministic and pure.
 */
object NluParser {

    private const val TAG = "NluParser"
    private const val MIN_OPENING = 3

    private class CachedPack(val pack: VoiceLangPack, val dictionary: VoiceDictionary?)

    // Keep at most two language packs in memory, the active one and the one before it (English and
    // Arabic together), so switching languages never pins all packs permanently. A failed load is cached as null for the active pack and logged once; every
    // phrase after it goes to the agent instead.
    private val lock = Any()
    private val vocabularies = java.util.concurrent.ConcurrentHashMap<VoiceLanguage, Set<String>>()
    @Volatile private var activePack: CachedPack? = null
    private var previousPack: CachedPack? = null

    /** The words the commands of [language] are made of, empty without an offline table. */
    internal fun vocabulary(language: VoiceLanguage): Set<String> {
        vocabularies[language]?.let { return it }
        val pack = VoiceLangPack.of(language) ?: return emptySet()
        return dictionaryFor(pack)?.vocabulary().orEmpty().also { if (it.isNotEmpty()) vocabularies[language] = it }
    }

    /** True when [text] opens with a word some command of [language] opens with. */
    internal fun startsLikeCommand(text: String, language: VoiceLanguage): Boolean {
        val pack = VoiceLangPack.of(language) ?: return false
        val first = pack.words(text).firstOrNull()?.takeIf { it.length >= MIN_OPENING } ?: return false
        return dictionaryFor(pack)?.byFirstWord?.containsKey(first) == true || RouteRequest.of(text, language) != null
    }

    internal fun activeLanguageForTest(): VoiceLanguage? = activePack?.pack?.language

    private fun dictionaryFor(pack: VoiceLangPack): VoiceDictionary? {
        val cached = activePack
        if (cached != null && cached.pack == pack) return cached.dictionary
        return synchronized(lock) {
            val current = activePack
            if (current != null && current.pack == pack) {
                current.dictionary
            } else {
                val next = previousPack?.takeIf { it.pack == pack } ?: CachedPack(pack, loadDictionary(pack))
                previousPack = current
                activePack = next
                next.dictionary
            }
        }
    }

    private fun loadDictionary(pack: VoiceLangPack): VoiceDictionary? {
        val start = System.currentTimeMillis()
        return runCatching { VoiceDictionary.load(pack) }
            .onSuccess {
                val ms = System.currentTimeMillis() - start
                Log.i(
                    TAG,
                    "dictionary loaded (${pack.language.code}): templates=${it.templateCount} keys=${it.keyCount} in $ms ms",
                )
            }
            .onFailure { Log.e(TAG, "dictionary failed to load (${pack.language.code})", it) }
            .getOrNull()
    }

    /** Load the dictionary ahead of the first command so it never waits on the parse, and log a
     *  self-test so a car log settles whether it loaded without waiting for a real command. */
    fun warmUp(language: VoiceLanguage = VoiceLanguage.RU) {
        val pack = VoiceLangPack.of(language)
        if (pack == null) {
            Log.i(TAG, "warm-up skipped: no offline dictionary for ${language.code}")
            return
        }
        val dict = dictionaryFor(pack)
        if (dict == null) {
            Log.w(TAG, "self-test (${language.code}): dictionary unavailable")
            return
        }
        val result = parse(pack.selfTestPhrase, dict, pack)
        val summary = (result as? ParseResult.Command)?.commands?.joinToString(",") ?: result::class.simpleName
        Log.i(TAG, "self-test: ${pack.selfTestPhrase} -> $summary")
    }

    fun parse(text: String, language: VoiceLanguage = VoiceLanguage.RU): ParseResult {
        val pack = VoiceLangPack.of(language) ?: return ParseResult.Unrecognized
        return parse(text, dictionaryFor(pack), pack)
    }

    /** A phrase spoken from [seat]: "my window" is that seat's, and so is a window nobody named,
     *  as long as the phrase is still a command then. An unknown seat (null) is a plain [parse]. */
    internal fun parseFrom(text: String, language: VoiceLanguage, seat: SpeakerSeat?): ParseResult {
        if (seat == null) return parse(text, language)
        val pack = VoiceLangPack.of(language) ?: return ParseResult.Unrecognized
        val dict = dictionaryFor(pack) ?: return ParseResult.Unrecognized
        val words = OwnPlace.name(pack.words(text), language, seat)
        if (words.isEmpty()) return ParseResult.Unrecognized
        fun match(w: List<String>) = dict.match(w) ?: compound(w, dict, pack)
        val bare = OwnPlace.nameBareWindow(words, language, seat)?.let(::match)
        return bare ?: match(words) ?: ParseResult.Unrecognized
    }

    /** [dict] is the loaded dictionary or null, exposed here so a failed load can be exercised
     *  without pointing [NluParser] at a broken resource. */
    internal fun parse(
        text: String,
        dict: VoiceDictionary?,
        pack: VoiceLangPack = VoiceLangPack.RU,
    ): ParseResult {
        if (dict == null) {
            // Logged per call on purpose: the load itself may have happened before a log
            // recording started, and this line is what tells a load failure from a miss.
            Log.w(TAG, "dictionary unavailable, phrase goes to the agent")
            return ParseResult.Unrecognized
        }
        val words = pack.words(text)
        if (words.isEmpty()) return ParseResult.Unrecognized
        return dict.match(words) ?: compound(words, dict, pack) ?: ParseResult.Unrecognized
    }

    /** Every part between the pack's compound joiners as its commands, or null when some part is
     *  not a command of its own (a step, the volume, a question and a verbless phrase never are). */
    private fun compound(words: List<String>, dictionary: VoiceDictionary, pack: VoiceLangPack): ParseResult? {
        val parts = pack.split(words)
        if (parts.size < 2) return null
        val commands = parts.map { part ->
            (dictionary.match(part, inCompound = true) as? ParseResult.Command)?.commands ?: return null
        }
        return ParseResult.Command(commands.flatten())
    }
}
