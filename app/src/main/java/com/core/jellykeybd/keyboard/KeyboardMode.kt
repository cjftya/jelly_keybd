package com.core.jellykeybd.keyboard

internal class KeyboardMode {
    var board = Board.KOREAN
        private set
    var alphabet = Board.KOREAN
        private set
    var symbolPage = 0
        private set

    fun reset(initial: Board, preferredLanguage: Board) {
        board = initial
        alphabet = when (initial) {
            Board.KOREAN, Board.ENGLISH -> initial
            else -> preferredLanguage
        }
        symbolPage = 0
    }

    fun select(action: KeyAction) {
        if (action == KeyAction.NEXT_SYMBOL_PAGE) {
            if (board.symbolPages > 0) symbolPage = (symbolPage + 1) % board.symbolPages
            return
        }

        board = when (action) {
            KeyAction.LANGUAGE -> {
                alphabet = if (alphabet == Board.KOREAN) Board.ENGLISH else Board.KOREAN
                alphabet
            }
            KeyAction.RETURN_TO_LETTERS -> alphabet
            KeyAction.NUMBER -> Board.NUMBERS
            KeyAction.SYMBOL -> if (board == Board.ENGLISH) Board.QWERTY_SYMBOLS else Board.SYMBOLS
            else -> return
        }
        symbolPage = 0
    }
}
