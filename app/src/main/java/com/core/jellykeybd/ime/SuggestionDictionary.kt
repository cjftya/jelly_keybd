package com.core.jellykeybd.ime

import java.util.Locale

internal data class SuggestionContext(val prefix: String, val previousWord: String?) {
    companion object {
        fun read(before: String, after: String, korean: Boolean): SuggestionContext? {
            fun isWordChar(char: Char): Boolean = if (korean) {
                char in '가'..'힣' || char in 'ㄱ'..'ㅣ' || char == 'ㆍ' || char == 'ᆢ'
            } else {
                char in 'a'..'z' || char in 'A'..'Z' || char == '\''
            }
            if (after.firstOrNull()?.let { isWordChar(it) || it.isLetterOrDigit() } == true) return null
            val prefix = before.takeLastWhile(::isWordChar)
            if (prefix.length >= 32 || before.getOrNull(before.length - prefix.length - 1)
                    ?.isLetterOrDigit() == true
            ) return null
            if (prefix.isNotEmpty()) return SuggestionContext(prefix, null)
            if (before.lastOrNull() != ' ') return null
            val previous = before.trimEnd(' ').takeLastWhile(::isWordChar)
            return previous.takeIf { it.isNotEmpty() }?.let { SuggestionContext("", it.lowercase(Locale.ROOT)) }
        }
    }
}

internal class SuggestionDictionary(words: Sequence<String>, private val korean: Boolean) {
    private data class Word(val text: String, val key: String, val count: Int)

    private val entries = words.mapNotNull { line ->
        val word = line.substringBefore('\t')
        val count = line.substringAfter('\t', "").toIntOrNull() ?: return@mapNotNull null
        Word(word, lookupKey(word, korean), count)
    }.sortedBy(Word::key).toList()

    fun suggest(context: SuggestionContext): List<String> {
        if (context.prefix.isEmpty()) {
            return if (korean) koreanNext[context.previousWord].orEmpty() else englishNext[context.previousWord].orEmpty()
        }
        val key = lookupKey(context.prefix, korean)
        if (key.isEmpty()) return emptyList()
        val found = entries.binarySearchBy(key, selector = Word::key)
        var first = if (found < 0) -found - 1 else found
        while (first > 0 && entries[first - 1].key == key) first--
        val best = mutableListOf<Word>()
        for (index in first until entries.size) {
            val entry = entries[index]
            if (!entry.key.startsWith(key)) break
            val rank = best.indexOfFirst { entry.count > it.count }
            if (rank >= 0) best.add(rank, entry)
            else if (best.size < 3) best.add(entry)
            if (best.size > 3) best.removeAt(3)
        }
        return best.map { matchCase(it.text, context.prefix, korean) }
    }

    companion object {
        fun lookupKey(word: String, korean: Boolean): String = if (!korean) word.lowercase(Locale.ROOT) else buildString {
            for (char in word) {
                if (char !in '가'..'힣') {
                    append(char)
                    continue
                }
                val index = char - '가'
                append(INITIALS[index / 588])
                append(VOWELS[index % 588 / 28])
                val final = index % 28
                if (final != 0) append(FINALS[final - 1])
            }
        }

        fun matchCase(word: String, prefix: String, korean: Boolean): String = when {
            korean -> word
            prefix.length > 1 && prefix.filter(Char::isLetter).all(Char::isUpperCase) -> word.uppercase(Locale.ROOT)
            prefix.first().isUpperCase() -> word.replaceFirstChar(Char::uppercaseChar)
            else -> word
        }


        const val INITIALS = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ"
        const val VOWELS = "ㅏㅐㅑㅒㅓㅔㅕㅖㅗㅘㅙㅚㅛㅜㅝㅞㅟㅠㅡㅢㅣ"
        const val FINALS = "ㄱㄲㄳㄴㄵㄶㄷㄹㄺㄻㄼㄽㄾㄿㅀㅁㅂㅄㅅㅆㅇㅈㅊㅋㅌㅍㅎ"

        val koreanNext = mapOf(
            "안녕" to listOf("오늘", "오랜만이야", "잘"),
            "안녕하세요" to listOf("혹시", "오늘", "선생님"),
            "안녕히" to listOf("가세요", "계세요", "주무세요"),
            "오늘" to listOf("날씨", "저녁", "시간"),
            "내일" to listOf("아침", "오후", "봐요"),
            "지금" to listOf("어디", "바로", "가고"),
            "혹시" to listOf("시간", "지금", "아직"),
            "정말" to listOf("좋아요", "감사해요", "괜찮아요"),
            "감사합니다" to listOf("좋은", "덕분에", "오늘도"),
            "좋은" to listOf("하루", "생각", "아침"),
            "시간" to listOf("있어요", "되면", "좀"),
            "같이" to listOf("갈래요", "먹어요", "가요"),
            "밥" to listOf("먹었어요", "먹어요", "먹고"),
            "잘" to listOf("했어요", "지내요", "자요"),
            "다시" to listOf("한번", "해볼게요", "연락"),
            "확인" to listOf("부탁해요", "부탁드립니다", "했어요"),
            "먼저" to listOf("갈게요", "해볼게요", "연락"),
            "오늘도" to listOf("좋은", "힘내요", "고생했어요")
        )
        val englishNext = mapOf(
            "apply" to listOf("for", "to", "the"),
            "i" to listOf("am", "think", "will"),
            "you" to listOf("are", "can", "should"),
            "we" to listOf("can", "are", "will"),
            "can" to listOf("you", "we", "do"),
            "could" to listOf("you", "be", "have"),
            "thank" to listOf("you", "everyone", "them"),
            "thanks" to listOf("for", "again", "so"),
            "good" to listOf("morning", "night", "luck"),
            "see" to listOf("you", "the", "if"),
            "how" to listOf("are", "do", "about"),
            "are" to listOf("you", "we", "they"),
            "let" to listOf("me", "us", "them"),
            "looking" to listOf("for", "at", "forward"),
            "please" to listOf("let", "send", "check"),
            "want" to listOf("to", "a", "some"),
            "going" to listOf("to", "home", "out"),
            "have" to listOf("a", "to", "been")
        )
    }
}
