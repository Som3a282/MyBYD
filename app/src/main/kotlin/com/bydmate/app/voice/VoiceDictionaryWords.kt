package com.bydmate.app.voice

/** Every single word some command of this dictionary is made of. */
internal fun VoiceDictionary.vocabulary(): Set<String> {
    val out = HashSet<String>()
    fun add(seq: CompiledSeq) {
        for (node in seq.nodes) {
            when (node) {
                is CompiledNode.Word -> out += node.text
                is CompiledNode.WordSet -> out += node.words
                is CompiledNode.Choice -> node.index.all.forEach(::add)
                is CompiledNode.Num, is CompiledNode.RuleRef, is CompiledNode.SlotRef -> Unit // listed below
            }
        }
    }
    byFirstWord.values.forEach { options -> options.forEach { add(it.seq) } }
    numStartOptions.forEach { add(it.seq) }
    for (rule in rules) {
        rule.wordSet?.let { out += it }
        rule.index?.all?.forEach(::add)
    }
    for (slot in slots) slot.phrases.all.forEach { add(it.seq) }
    return out
}
