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

internal fun clipboardMaxScroll(count: Int, columns: Int, rowHeight: Float, viewport: Float): Float =
    (((count + columns - 1) / columns) * rowHeight - viewport).coerceAtLeast(0f)

internal fun visibleClipboardIndices(count: Int, columns: Int, rowHeight: Float,
                                    viewport: Float, scroll: Float): IntRange {
    if (count == 0 || viewport <= 0f || rowHeight <= 0f) return IntRange.EMPTY
    val first = (scroll / rowHeight).toInt() * columns
    val end = kotlin.math.ceil((scroll + viewport) / rowHeight).toInt() * columns
    return first.coerceIn(0, count) until end.coerceIn(0, count)
}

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
