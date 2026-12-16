package com.core.jellykeybd.keyboard

internal enum class Board(val symbolPages: Int = 0) {
    KOREAN, ENGLISH, NUMBERS, SYMBOLS(3), QWERTY_SYMBOLS(2), PHONE
}

internal enum class KeyAction {
    TEXT, VOWEL, CONSONANT, DELETE, ENTER, LANGUAGE, NUMBER, SYMBOL, SHIFT, SPACE, PICKER,
    RETURN_TO_LETTERS, NEXT_SYMBOL_PAGE, PUNCTUATION, CYCLE_PUNCTUATION, PASTE_CLIP, PANEL_PAGE, PANEL_STATUS, CLOSE_PANEL,
    CLIPBOARD_SYSTEM_PASTE, CLIPBOARD_CANCEL_SELECTION, CLIPBOARD_TOGGLE_SELECT_ALL, CLIPBOARD_DELETE_SELECTION, CLIPBOARD_PIN_SELECTION
}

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

internal fun keyboardRows(mode: KeyboardMode, shifted: Boolean, enterLabel: String): List<KeyRow> {
    val board = mode.board
    val symbolPage = mode.symbolPage
    val delete = Key("⌫", KeyAction.DELETE)
    val enter = Key(enterLabel, KeyAction.ENTER)
    val language = Key("한/영", KeyAction.LANGUAGE)
    val numbers = Key("123", KeyAction.NUMBER)
    val symbols = Key("!#1", KeyAction.SYMBOL)
    val space = Key("⎵", KeyAction.SPACE)
    val apostrophe = Key("'")
    val letters = Key(if (mode.alphabet == Board.KOREAN) "가" else "ABC", KeyAction.RETURN_TO_LETTERS)
    val punctuation = Key(".,?!", KeyAction.PUNCTUATION)
    fun text(row: String) = row.map { Key(it.toString()) }
    fun consonants(digits: String, vararg groups: String) = groups.mapIndexed { index, group ->
        Key(group.take(2), KeyAction.CONSONANT, group, alternate = digits[index].toString())
    }
    fun qwertyBottom(first: Key) = KeyRow(
        listOf(
            first.copy(weight = 1.35f), language, apostrophe.copy(alternate = ","),
            space.copy(weight = 4.3f), Key("."), enter.copy(weight = 1.35f)
        )
    )
    fun pageKey(weight: Float) =
        Key("${symbolPage + 1}/${board.symbolPages}", KeyAction.NEXT_SYMBOL_PAGE, weight = weight)

    return when (board) {
        Board.KOREAN -> listOf(
            KeyRow("ㅣㆍㅡ".mapIndexed { index, vowel ->
                Key(vowel.toString(), KeyAction.VOWEL, alternate = (index + 1).toString())
            } + delete),
            KeyRow(consonants("456", "ㄱㅋㄲ", "ㄴㄹ", "ㄷㅌㄸ") + enter),
            KeyRow(consonants("789", "ㅂㅍㅃ", "ㅅㅎㅆ", "ㅈㅊㅉ") + punctuation.copy(action = KeyAction.CYCLE_PUNCTUATION)),
            KeyRow(
                listOf(numbers.copy(weight = .5f), language.copy(weight = .5f)) +
                    consonants("0", "ㅇㅁ") + space + apostrophe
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
            qwertyBottom(symbols)
        )
        Board.NUMBERS -> listOf(
            KeyRow(text("123") + delete),
            KeyRow(text("456") + enter),
            KeyRow(text("789") + punctuation.copy(label = ".,-/", value = ".,-/")),
            KeyRow(
                listOf(symbols.copy(label = "!@#", weight = .5f), letters.copy(weight = .5f)) +
                    text("0") + space + apostrophe
            )
        )
        Board.PHONE -> listOf(
            KeyRow(text("123") + delete.copy(weight = 1.18f)),
            KeyRow(text("456") + Key("+")),
            KeyRow(text("789") + Key("#")),
            KeyRow(listOf(symbols) + text("*0") + enter.copy(weight = 1.35f)),
            KeyRow(listOf(letters.copy(weight = 1.15f), space.copy(weight = 3f)))
        )
        Board.SYMBOLS -> {
            val (first, second, third) = when (symbolPage) {
                0 -> Triple("!?.,()", "@:;/-♡", "*_%~^#")
                1 -> Triple("+×÷=\"'", "&♤☆♧\\₩", "<>{}[]")
                else -> Triple("`|$€£¥", "°○●□■◇", "※《》¤¡¿")
            }
            listOf(
                KeyRow(text(first) + delete),
                KeyRow(text(second) + enter),
                KeyRow(text(third) + punctuation),
                KeyRow(listOf(numbers, letters, pageKey(2f), space.copy(weight = 2f), apostrophe))
            )
        }
        Board.QWERTY_SYMBOLS -> {
            val (first, second, third) = if (symbolPage == 0) {
                Triple("+×÷=/_<>[]", "!@#$%^&*()", "-'\":;,?")
            } else {
                Triple("`~\\|{}€£¥₩", "°•○●□■♤♡◇♧", "☆▪¤《》¡¿")
            }
            listOf(
                KeyRow(text("1234567890"), heightWeight = .8f),
                KeyRow(text(first)),
                KeyRow(text(second)),
                KeyRow(listOf(pageKey(1.5f)) + text(third) + delete.copy(weight = 1.5f)),
                qwertyBottom(Key("ABC", KeyAction.RETURN_TO_LETTERS))
            )
        }
    }
}
