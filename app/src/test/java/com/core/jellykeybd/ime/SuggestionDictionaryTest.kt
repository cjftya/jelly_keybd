package com.core.jellykeybd.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SuggestionDictionaryTest {
    @Test fun completesTheWholeKoreanWordWhileTheLastSyllableIsStillComposing() {
        val dictionary = SuggestionDictionary(
            sequenceOf("안녕하세요\t10", "안녕히\t4", "안녕\t6", "안전\t90"), korean = true
        )
        val context = checkNotNull(SuggestionContext.read("오늘 안녀", "", korean = true))

        assertEquals("안녀", context.prefix)
        assertEquals(listOf("안녕하세요", "안녕", "안녕히"), dictionary.suggest(context))
    }

    @Test fun ranksEnglishCompletionsAndPreservesTheTypedCase() {
        val dictionary = SuggestionDictionary(
            sequenceOf("application\t18", "apple\t24", "apply\t21", "apples\t6"), korean = false
        )
        val context = checkNotNull(SuggestionContext.read("Try APPL", "", korean = false))

        assertEquals(listOf("APPLE", "APPLY", "APPLICATION"), dictionary.suggest(context))
    }

    @Test fun switchesToNextWordSuggestionsAfterAWordAndSpace() {
        val dictionary = SuggestionDictionary(emptySequence(), korean = false)
        val context = checkNotNull(SuggestionContext.read("Apply ", "", korean = false))

        assertEquals(SuggestionContext("", "apply"), context)
        assertEquals(listOf("for", "to", "the"), dictionary.suggest(context))
    }

    @Test fun doesNotOfferCompletionsInTheMiddleOfAnExistingWord() {
        assertNull(SuggestionContext.read("app", "l", korean = false))
        assertNull(SuggestionContext.read("안", "녕", korean = true))
    }
}
