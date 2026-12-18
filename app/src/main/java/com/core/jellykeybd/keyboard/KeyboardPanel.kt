package com.core.jellykeybd.keyboard

internal enum class KeyboardPanel { EMOJI, CLIPBOARD }

internal val emojiCategories = listOf(
    "😀 😃 😄 😁 😆 😅 😂 🤣 😊 🙂 🙃 😉 😍 🥰 😘 😋 😎 🤔 😌 😴 🥹 😭 😤 😮 😱 😇 🤩 🥳 😏 😬",
    "👍 👎 👏 🙌 🤝 🙏 ✌️ 👋 💪 👌 🤞 🫶 👀 ❤️ 🧡 💛 💚 💙 💜 🤍 🖤 💕 💖 💔 ✨ ⭐ 🔥 💯 🎉 🎁",
    "🐶 🐱 🐭 🐰 🦊 🐻 🐼 🐨 🐯 🐸 🐵 🐔 🐧 🐥 🦆 🦉 🐝 🦋 🐢 🐬 🐳 🐙 🐟 🌱 🌿 🍀 🌷 🌻 🌙 ☀️",
    "🍎 🍌 🍇 🍓 🍉 🍑 🍒 🥑 🍞 🥐 🧀 🍔 🍟 🍕 🌭 🥪 🍙 🍚 🍜 🍣 🍦 🍰 🍫 🍪 🍩 🍿 ☕ 🥛 🧋 🧃",
    "🚗 🚕 🚌 🚲 🚆 ✈️ 🚀 🏠 🏔️ 🏖️ ⛺ 🌈 ☁️ ❄️ ⚡ 🎵 🎧 🎮 🎬 📷 📚 💡 💻 📱 ⚽ 🏀 🏆 ✅ ❌ 💬"
).map { it.split(' ') }

internal fun updatedRecents(previous: List<String>, value: String): List<String> =
    (listOf(value) + previous).distinct().take(24)

internal val emojiCategoryLabels = listOf("표정", "손·하트", "자연", "음식", "일상")

internal data class EmojiGridRow(val category: Int, val keys: List<Key>)

internal fun emojiGridRows(columns: Int): List<EmojiGridRow> =
    emojiCategories.flatMapIndexed { category, items ->
        items.chunked(columns).map { row -> EmojiGridRow(category, row.map { Key(it) }) }
    }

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
