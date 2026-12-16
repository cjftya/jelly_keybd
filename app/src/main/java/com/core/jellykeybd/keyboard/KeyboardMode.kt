package com.core.jellykeybd.keyboard

internal class KeyboardMode {
    private var koreanBoard = Board.KOREAN

    var board = Board.KOREAN
        private set
    var alphabet = Board.KOREAN
        private set
    var symbolPage = 0
        private set

    fun reset(initial: Board, preferredLanguage: Board) {
        board = if (initial.isKorean) koreanBoard else initial
        alphabet = when {
            board.isKorean || board == Board.ENGLISH -> board
            preferredLanguage.isKorean -> koreanBoard
            else -> preferredLanguage
        }
        symbolPage = 0
    }

    fun setKoreanBoard(value: Board) {
        koreanBoard = value
        if (board.isKorean) board = value
        if (alphabet.isKorean) alphabet = value
    }

    fun select(action: KeyAction) {
        if (action == KeyAction.NEXT_SYMBOL_PAGE) {
            if (board.symbolPages > 0) symbolPage = (symbolPage + 1) % board.symbolPages
            return
        }

        board = when (action) {
            KeyAction.LANGUAGE -> {
                alphabet = if (alphabet.isKorean) Board.ENGLISH else koreanBoard
                alphabet
            }
            KeyAction.RETURN_TO_LETTERS -> alphabet
            KeyAction.NUMBER -> Board.NUMBERS
            KeyAction.SYMBOL -> when (board) {
                Board.ENGLISH, Board.KOREAN_QWERTY -> Board.QWERTY_SYMBOLS
                else -> Board.SYMBOLS
            }
            else -> return
        }
        symbolPage = 0
    }
}
