package com.core.jellykeybd.engine

internal class QwertyHangulEngine {
    private var initial: Char? = null
    private var vowel: Char? = null
    private var finalFirst: Char? = null
    private var finalSecond: Char? = null

    val composing: String
        get() {
            val first = initial ?: return vowel?.toString().orEmpty()
            val middle = vowel ?: return first.toString()
            val tail = finalSecond?.let { HangulComposer.clusters.getValue("$finalFirst$it") } ?: finalFirst
            return HangulComposer.compose(first, middle, tail)
        }

    fun input(jamo: Char): CompositionUpdate {
        val committed = if (jamo in HangulComposer.vowels) addVowel(jamo) else addConsonant(jamo)
        return CompositionUpdate(committed, composing)
    }

    fun backspace(): CompositionUpdate? {
        if (composing.isEmpty()) return null
        when {
            finalSecond != null -> finalSecond = null
            finalFirst != null -> finalFirst = null
            vowel != null -> vowel = compoundVowelStarts[checkNotNull(vowel)]
            else -> initial = null
        }
        return CompositionUpdate("", composing)
    }

    fun reset() {
        initial = null
        vowel = null
        finalFirst = null
        finalSecond = null
    }

    private fun addVowel(jamo: Char): String {
        if (vowel == null) {
            vowel = jamo
            return ""
        }

        val tail = finalFirst
        if (tail != null) {
            val carried = finalSecond ?: tail
            val remaining = tail.takeIf { finalSecond != null }
            val committed = HangulComposer.compose(checkNotNull(initial), checkNotNull(vowel), remaining)
            reset()
            initial = carried
            vowel = jamo
            return committed
        }

        val compound = compoundVowels["$vowel$jamo"]
        if (compound != null) {
            vowel = compound
            return ""
        }

        val committed = composing
        reset()
        vowel = jamo
        return committed
    }

    private fun addConsonant(jamo: Char): String {
        if (initial != null && vowel != null) {
            if (finalFirst == null && jamo in HangulComposer.finals) {
                finalFirst = jamo
                return ""
            }
            if (finalSecond == null && "$finalFirst$jamo" in HangulComposer.clusters) {
                finalSecond = jamo
                return ""
            }
        }

        val committed = composing
        reset()
        initial = jamo
        return committed
    }

    private companion object {
        val compoundVowels = mapOf(
            "ㅗㅏ" to 'ㅘ', "ㅗㅐ" to 'ㅙ', "ㅗㅣ" to 'ㅚ',
            "ㅜㅓ" to 'ㅝ', "ㅜㅔ" to 'ㅞ', "ㅜㅣ" to 'ㅟ', "ㅡㅣ" to 'ㅢ'
        )
        val compoundVowelStarts = compoundVowels.entries.associate { (keys, vowel) -> vowel to keys.first() }
    }
}
