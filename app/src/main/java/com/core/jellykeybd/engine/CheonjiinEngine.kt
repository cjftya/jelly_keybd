package com.core.jellykeybd.engine

/** The editor replaces its current composing range with committed + composing. */
data class CompositionUpdate(val committed: String, val composing: String)

class CheonjiinEngine {
    private var initial: Char? = null
    private var vowelKeys = ""
    private var finalFirst: Char? = null
    private var finalSecond: Char? = null
    private var pendingInitial: Char? = null
    private var punctuation: Char? = null
    private var lastGroup = ""
    private var lastTap = 0L

    val composing: String
        get() {
            punctuation?.let { return it.toString() }
            val vowel = vowels[vowelKeys] ?: return "${initial ?: ""}$vowelKeys"
            val first = initial ?: return vowel.toString()
            val tail = finalSecond?.let { clusters.getValue("${finalFirst}$it") } ?: finalFirst
            return HangulComposer.compose(first, vowel, tail) + (pendingInitial?.toString() ?: "")
        }

    val isComposingHangul: Boolean
        get() = punctuation == null && composing.isNotEmpty()

    fun punctuation(group: String, time: Long, interval: Long): CompositionUpdate {
        val current = punctuation
        val repeat = current != null && group == lastGroup && time - lastTap in 0..interval
        val committed = if (repeat) "" else composing
        if (!repeat) reset()
        punctuation = if (repeat) next(group, checkNotNull(current)) else group.first()
        lastGroup = group
        lastTap = time
        return CompositionUpdate(committed, composing)
    }

    fun consonant(group: String, time: Long, interval: Long): CompositionUpdate {
        require(group.isNotEmpty())
        val vowel = vowels[vowelKeys]
        val repeat = lastGroup == group && time - lastTap in 0..interval
        var committed = ""
        when {
            punctuation != null -> {
                committed = composing
                reset()
                initial = group.first()
            }
            initial == null && vowelKeys.isEmpty() -> initial = group.first()
            vowelKeys.isEmpty() && repeat -> initial = next(group, initial!!)
            vowel == null || initial == null -> {
                committed = composing
                reset()
                initial = group.first()
            }
            pendingInitial != null -> {
                if (repeat) {
                    val candidate = next(group, pendingInitial!!)
                    if ("${finalFirst}$candidate" in clusters) {
                        finalSecond = candidate
                        pendingInitial = null
                    } else {
                        pendingInitial = candidate
                    }
                } else {
                    committed = composing
                    reset()
                    initial = group.first()
                }
            }
            finalFirst == null && group.first() in HangulComposer.finals -> finalFirst = group.first()
            finalSecond != null && repeat -> {
                val candidate = next(group, finalSecond!!)
                if ("${finalFirst}$candidate" in clusters) {
                    finalSecond = candidate
                } else {
                    val first = initial!!
                    val oldTail = finalFirst
                    committed = HangulComposer.compose(first, vowel, oldTail)
                    reset()
                    initial = candidate
                }
            }
            finalFirst != null && finalSecond == null && repeat -> {
                val candidate = next(group, finalFirst!!)
                if (candidate in HangulComposer.finals) {
                    finalFirst = candidate
                } else {
                    committed = HangulComposer.compose(initial!!, vowel, null)
                    reset()
                    initial = candidate
                }
            }
            finalSecond == null && "${finalFirst}${group.first()}" in clusters ->
                finalSecond = group.first()
            finalFirst != null && finalSecond == null && group.any { "${finalFirst}$it" in clusters } ->
                pendingInitial = group.first()
            else -> {
                committed = composing
                reset()
                initial = group.first()
            }
        }
        lastGroup = group
        lastTap = time
        return CompositionUpdate(committed, composing)
    }

    fun vowel(stroke: Char): CompositionUpdate {
        lastGroup = ""
        var committed = ""
        val combined = vowelKeys + stroke
        when {
            pendingInitial != null -> {
                val carried = pendingInitial
                committed = HangulComposer.compose(initial!!, vowels.getValue(vowelKeys), finalFirst)
                reset()
                initial = carried
                vowelKeys = stroke.toString()
            }
            finalFirst != null -> {
                val carried = finalSecond ?: finalFirst
                committed = HangulComposer.compose(
                    initial!!, vowels.getValue(vowelKeys), finalFirst.takeIf { finalSecond != null }
                )
                reset()
                initial = carried
                vowelKeys = stroke.toString()
            }
            punctuation == null && combined in prefixes -> vowelKeys = combined
            else -> {
                committed = composing
                reset()
                vowelKeys = stroke.toString()
            }
        }
        return CompositionUpdate(committed, composing)
    }

    fun backspace(): CompositionUpdate? {
        if (composing.isEmpty()) return null
        lastGroup = ""
        when {
            punctuation != null -> punctuation = null
            pendingInitial != null -> pendingInitial = null
            finalSecond != null -> finalSecond = null
            finalFirst != null -> finalFirst = null
            vowelKeys.isNotEmpty() -> vowelKeys = vowelKeys.dropLast(1)
            else -> initial = null
        }
        return CompositionUpdate("", composing)
    }

    fun reset() {
        initial = null
        vowelKeys = ""
        finalFirst = null
        finalSecond = null
        pendingInitial = null
        punctuation = null
        lastGroup = ""
        lastTap = 0
    }

    private fun next(group: String, current: Char) = group[(group.indexOf(current) + 1) % group.length]

    private companion object {
        val vowels = mapOf(
            "ㅣ" to 'ㅣ', "ㅡ" to 'ㅡ',
            "ㅣㆍ" to 'ㅏ', "ㅣㆍㆍ" to 'ㅑ', "ㆍㅣ" to 'ㅓ', "ㆍㆍㅣ" to 'ㅕ',
            "ㆍㅡ" to 'ㅗ', "ㆍㆍㅡ" to 'ㅛ', "ㅡㆍ" to 'ㅜ', "ㅡㆍㆍ" to 'ㅠ',
            "ㅣㆍㅣ" to 'ㅐ', "ㅣㆍㆍㅣ" to 'ㅒ', "ㆍㅣㅣ" to 'ㅔ', "ㆍㆍㅣㅣ" to 'ㅖ',
            "ㆍㅡㅣㆍ" to 'ㅘ', "ㆍㅡㅣㆍㅣ" to 'ㅙ', "ㆍㅡㅣ" to 'ㅚ',
            "ㅡㆍㆍㅣ" to 'ㅝ', "ㅡㆍㆍㅣㅣ" to 'ㅞ', "ㅡㆍㅣ" to 'ㅟ', "ㅡㅣ" to 'ㅢ'
        )
        val prefixes = vowels.keys.flatMap { keys -> (1..keys.length).map(keys::take) }.toSet()
        val clusters = mapOf(
            "ㄱㅅ" to 'ㄳ', "ㄴㅈ" to 'ㄵ', "ㄴㅎ" to 'ㄶ', "ㄹㄱ" to 'ㄺ', "ㄹㅁ" to 'ㄻ',
            "ㄹㅂ" to 'ㄼ', "ㄹㅅ" to 'ㄽ', "ㄹㅌ" to 'ㄾ', "ㄹㅍ" to 'ㄿ',
            "ㄹㅎ" to 'ㅀ', "ㅂㅅ" to 'ㅄ'
        )
    }
}

internal object HangulComposer {
    private const val INITIALS = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ"
    private const val VOWELS = "ㅏㅐㅑㅒㅓㅔㅕㅖㅗㅘㅙㅚㅛㅜㅝㅞㅟㅠㅡㅢㅣ"
    const val finals = " ㄱㄲㄳㄴㄵㄶㄷㄹㄺㄻㄼㄽㄾㄿㅀㅁㅂㅄㅅㅆㅇㅈㅊㅋㅌㅍㅎ"

    fun compose(initial: Char, vowel: Char, tail: Char?): String {
        val offset = (INITIALS.indexOf(initial) * 21 + VOWELS.indexOf(vowel)) * 28
        return (0xAC00 + offset + finals.indexOf(tail ?: ' ')).toChar().toString()
    }
}
