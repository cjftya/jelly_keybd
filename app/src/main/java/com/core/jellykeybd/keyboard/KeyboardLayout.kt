package com.core.jellykeybd.keyboard

internal enum class Board { KOREAN, ENGLISH, NUMBERS, SYMBOLS, PHONE }
internal enum class KeyAction { TEXT, VOWEL, CONSONANT, DELETE, ENTER, LANGUAGE, NUMBER, SYMBOL, SHIFT, SPACE, PICKER }

internal data class Key(
    val label: String,
    val action: KeyAction = KeyAction.TEXT,
    val value: String = label,
    val weight: Float = 1f,
    val alternate: String? = null
)

internal data class KeyRow(
    val keys: List<Key>,
    val sideInset: Float = 0f,
    val heightWeight: Float = 1f
)

internal fun keyboardRows(board: Board, shifted: Boolean, enterLabel: String): List<KeyRow> {
    val delete = Key("⌫", KeyAction.DELETE)
    val enter = Key(enterLabel, KeyAction.ENTER)
    val language = Key("한/영", KeyAction.LANGUAGE)
    val numbers = Key("123", KeyAction.NUMBER)
    val symbols = Key("!#1", KeyAction.SYMBOL)
    val space = Key("⎵", KeyAction.SPACE)
    fun text(row: String) = row.map { Key(it.toString()) }
    fun consonants(digits: String, vararg groups: String) = groups.mapIndexed { index, group ->
        Key(group.take(2), KeyAction.CONSONANT, group, alternate = digits[index].toString())
    }

    return when (board) {
        Board.KOREAN -> listOf(
            KeyRow("ㅣㆍㅡ".mapIndexed { index, vowel ->
                Key(vowel.toString(), KeyAction.VOWEL, alternate = (index + 1).toString())
            } + delete),
            KeyRow(consonants("456", "ㄱㅋㄲ", "ㄴㄹ", "ㄷㅌㄸ") + enter),
            KeyRow(consonants("789", "ㅂㅍㅃ", "ㅅㅎㅆ", "ㅈㅊㅉ") + Key(".,?!", KeyAction.SYMBOL)),
            KeyRow(
                listOf(numbers.copy(weight = .5f), language.copy(weight = .5f)) +
                    consonants("0", "ㅇㅁ") + space + Key("'")
            )
        )
        Board.ENGLISH -> listOf(
            KeyRow(text("1234567890"), heightWeight = .8f),
            KeyRow(text(if (shifted) "QWERTYUIOP" else "qwertyuiop")),
            KeyRow(text(if (shifted) "ASDFGHJKL" else "asdfghjkl"), sideInset = .5f),
            KeyRow(
                listOf(Key("⇧", KeyAction.SHIFT, weight = 1.5f)) +
                    text(if (shifted) "ZXCVBNM" else "zxcvbnm") + delete.copy(weight = 1.5f)
            ),
            KeyRow(
                listOf(
                    symbols.copy(weight = 1.35f), language, Key("'", alternate = ","),
                    space.copy(weight = 4.3f), Key("."), enter.copy(weight = 1.35f)
                )
            )
        )
        Board.NUMBERS, Board.PHONE -> listOf(
            KeyRow(text("123") + delete.copy(weight = 1.18f)),
            KeyRow(text("456") + Key(if (board == Board.PHONE) "+" else "-")),
            KeyRow(text("789") + Key(if (board == Board.PHONE) "#" else ".")),
            KeyRow(listOf(symbols) + text(if (board == Board.PHONE) "*0" else ",0") + enter.copy(weight = 1.35f)),
            KeyRow(listOf(language.copy(weight = 1.15f), space.copy(weight = 3f)))
        )
        Board.SYMBOLS -> listOf(
            KeyRow(text(".,?!@#$%&*") + delete.copy(weight = 1.18f)),
            KeyRow(text("+-=()[]/")),
            KeyRow(text(":;\"'_~") + enter.copy(weight = 1.35f)),
            KeyRow(listOf(numbers, language.copy(weight = 1.15f), space.copy(weight = 3f)))
        )
    }
}
