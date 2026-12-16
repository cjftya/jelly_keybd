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
