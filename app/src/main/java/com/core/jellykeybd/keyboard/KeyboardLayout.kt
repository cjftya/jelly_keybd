package com.core.jellykeybd.keyboard

internal enum class Board { KOREAN, ENGLISH, NUMBERS, SYMBOLS, PHONE }
internal enum class KeyAction { TEXT, VOWEL, CONSONANT, DELETE, ENTER, LANGUAGE, NUMBER, SYMBOL, SHIFT, SPACE, PICKER }

internal data class Key(
    val label: String,
    val action: KeyAction = KeyAction.TEXT,
    val value: String = label,
    val weight: Float = 1f
)

internal fun keyboardRows(board: Board, shifted: Boolean, enterLabel: String): List<List<Key>> {
    val delete = Key("⌫", KeyAction.DELETE, weight = 1.18f)
    val enter = Key(enterLabel, KeyAction.ENTER, weight = 1.35f)
    val language = Key("한/영", KeyAction.LANGUAGE, weight = 1.15f)
    val numbers = Key("123", KeyAction.NUMBER)
    val symbols = Key("#+=", KeyAction.SYMBOL)
    val space = Key("공백", KeyAction.SPACE, weight = 3f)
    val picker = Key("◎", KeyAction.PICKER)
    fun text(row: String) = row.map { Key(it.toString()) }
    fun consonants(vararg groups: String) = groups.map { Key(it.take(2), KeyAction.CONSONANT, it) }
    fun vowels(row: String) = row.map { Key(it.toString(), KeyAction.VOWEL) }

    return when (board) {
        Board.KOREAN -> listOf(
            vowels("ㅣㆍㅡ") + delete,
            consonants("ㄱㅋㄲ", "ㄴㄹ", "ㄷㅌㄸ") + numbers,
            consonants("ㅂㅍㅃ", "ㅅㅎㅆ", "ㅈㅊㅉ") + enter,
            listOf(symbols) + consonants("ㅇㅁ") + space.copy(weight = 1.45f) + language,
            listOf(picker, Key(","), Key("."), Key("?"))
        )
        Board.ENGLISH -> listOf(
            text(if (shifted) "QWERTYUIOP" else "qwertyuiop"),
            text(if (shifted) "ASDFGHJKL" else "asdfghjkl"),
            listOf(Key("⇧", KeyAction.SHIFT, weight = 1.35f)) +
                text(if (shifted) "ZXCVBNM" else "zxcvbnm") + delete,
            listOf(picker, numbers, language, Key(","), space, Key("."), enter)
        )
        Board.NUMBERS, Board.PHONE -> listOf(
            text("123") + delete,
            text("456") + Key(if (board == Board.PHONE) "+" else "-"),
            text("789") + Key(if (board == Board.PHONE) "#" else "."),
            listOf(symbols) + text(if (board == Board.PHONE) "*0" else ",0") + enter,
            listOf(picker, language, space)
        )
        Board.SYMBOLS -> listOf(
            text("!@#$%&*") + delete,
            text("+-=()[]/"),
            text(":;?\"'_~") + enter,
            listOf(picker, numbers, language, Key(","), space, Key("."))
        )
    }
}
