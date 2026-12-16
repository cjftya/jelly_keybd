package com.core.jellykeybd.keyboard

internal enum class KeyboardPanel { EMOJI, CLIPBOARD }

private val emojiPages = listOf(
    "😀 😃 😄 😁 😆 😅 😂 🤣 😊 🙂 🙃 😉 😍 🥰 😘 😋 😎 🤔 😌 😴 🥹 😭 😤 😮 😱 😇 🤩 🥳 😏 😬",
    "👍 👎 👏 🙌 🤝 🙏 ✌️ 👋 💪 👌 🤞 🫶 👀 ❤️ 🧡 💛 💚 💙 💜 🤍 🖤 💕 💖 💔 ✨ ⭐ 🔥 💯 🎉 🎁",
    "🐶 🐱 🐭 🐰 🦊 🐻 🐼 🐨 🐯 🐸 🐵 🐔 🐧 🐥 🦆 🦉 🐝 🦋 🐢 🐬 🐳 🐙 🐟 🌱 🌿 🍀 🌷 🌻 🌙 ☀️",
    "🍎 🍌 🍇 🍓 🍉 🍑 🍒 🥑 🍞 🥐 🧀 🍔 🍟 🍕 🌭 🥪 🍙 🍚 🍜 🍣 🍦 🍰 🍫 🍪 🍩 🍿 ☕ 🥛 🧋 🧃",
    "🚗 🚕 🚌 🚲 🚆 ✈️ 🚀 🏠 🏔️ 🏖️ ⛺ 🌈 ☁️ ❄️ ⚡ 🎵 🎧 🎮 🎬 📷 📚 💡 💻 📱 ⚽ 🏀 🏆 ✅ ❌ 💬"
).map { it.split(' ') }

internal fun emojiRows(page: Int): List<KeyRow> {
    val items = emojiPages[page].chunked(6).map { row -> KeyRow(row.map { Key(it) }) }
    return items + KeyRow(listOf(Key("키보드", KeyAction.CLOSE_PANEL, weight = 1.5f)) +
        panelNavigation(page, emojiPages.size))
}

internal val emojiPageCount: Int get() = emojiPages.size

internal fun clipboardPageCount(clipCount: Int, pageSize: Int): Int =
    ((clipCount + pageSize - 1) / pageSize).coerceAtLeast(1)

internal fun panelNavigation(page: Int, pageCount: Int): List<Key> = listOf(
    Key("‹", KeyAction.PANEL_PAGE, "-1"),
    Key("${page + 1}/$pageCount", KeyAction.PANEL_STATUS),
    Key("›", KeyAction.PANEL_PAGE, "1")
)

/** A held card is consumed before the grid is rebuilt, so UP cannot paste it. */
internal class ClipboardPress<T : Any>(
    private val select: (T) -> Unit,
    private val tap: (T) -> Unit
) {
    private var pending: T? = null

    fun start(item: T) {
        pending = item
    }

    fun hold() {
        val item = pending ?: return
        pending = null
        select(item)
    }

    fun release(durationMs: Long) {
        val item = pending ?: return
        pending = null
        // A busy UI thread can deliver UP before the scheduled callback.
        if (durationMs >= HOLD_MS) select(item) else tap(item)
    }

    fun cancel() {
        pending = null
    }

    companion object {
        const val HOLD_MS = 400L
    }
}
