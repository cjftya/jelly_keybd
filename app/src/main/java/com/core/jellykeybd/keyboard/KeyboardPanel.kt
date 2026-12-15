package com.core.jellykeybd.keyboard

internal enum class KeyboardPanel { EMOJI, CLIPBOARD }

private val emojiPages = listOf(
    "😀 😃 😄 😁 😆 😅 😂 🤣 😊 🙂 🙃 😉 😍 🥰 😘 😋 😎 🤔 😌 😴 🥹 😭 😤 😮 😱 😇 🤩 🥳 😏 😬",
    "👍 👎 👏 🙌 🤝 🙏 ✌️ 👋 💪 👌 🤞 🫶 👀 ❤️ 🧡 💛 💚 💙 💜 🤍 🖤 💕 💖 💔 ✨ ⭐ 🔥 💯 🎉 🎁",
    "🐶 🐱 🐭 🐰 🦊 🐻 🐼 🐨 🐯 🐸 🐵 🐔 🐧 🐥 🦆 🦉 🐝 🦋 🐢 🐬 🐳 🐙 🐟 🌱 🌿 🍀 🌷 🌻 🌙 ☀️",
    "🍎 🍌 🍇 🍓 🍉 🍑 🍒 🥑 🍞 🥐 🧀 🍔 🍟 🍕 🌭 🥪 🍙 🍚 🍜 🍣 🍦 🍰 🍫 🍪 🍩 🍿 ☕ 🥛 🧋 🧃",
    "🚗 🚕 🚌 🚲 🚆 ✈️ 🚀 🏠 🏔️ 🏖️ ⛺ 🌈 ☁️ ❄️ ⚡ 🎵 🎧 🎮 🎬 📷 📚 💡 💻 📱 ⚽ 🏀 🏆 ✅ ❌ 💬"
).map { it.split(' ') }

private const val CLIPS_PER_PAGE = 4
private val previewWhitespace = Regex("\\s+")

internal fun panelRows(panel: KeyboardPanel, page: Int, clips: List<String>): List<KeyRow> {
    val items = when (panel) {
        KeyboardPanel.EMOJI -> emojiPages[page].chunked(6).map { row ->
            KeyRow(row.map { Key(it) })
        }
        KeyboardPanel.CLIPBOARD -> {
            val entries = clips.drop(page * CLIPS_PER_PAGE).take(CLIPS_PER_PAGE)
            if (entries.isEmpty()) {
                listOf(KeyRow(listOf(Key("복사한 텍스트가 없어요", KeyAction.PANEL_STATUS)), heightWeight = 4f))
            } else {
                entries.map { clip ->
                    val trimmed = clip.trimStart()
                    val preview = trimmed.take(80).replace(previewWhitespace, " ").trimEnd()
                    val label = preview + if (trimmed.length > 80) "…" else ""
                    KeyRow(listOf(Key(label, KeyAction.PASTE_CLIP, clip)))
                }
            }
        }
    }
    val pageCount = panelPageCount(panel, clips.size)
    val navigation = buildList {
        add(Key("키보드", KeyAction.CLOSE_PANEL, weight = 1.5f))
        if (pageCount > 1) {
            add(Key("‹", KeyAction.PANEL_PAGE, "-1"))
            add(Key("${page + 1}/$pageCount", KeyAction.PANEL_STATUS))
            add(Key("›", KeyAction.PANEL_PAGE, "1"))
        }
    }
    return items + KeyRow(navigation)
}

internal fun panelPageCount(panel: KeyboardPanel, clipCount: Int): Int = when (panel) {
    KeyboardPanel.EMOJI -> emojiPages.size
    KeyboardPanel.CLIPBOARD -> ((clipCount + CLIPS_PER_PAGE - 1) / CLIPS_PER_PAGE).coerceAtLeast(1)
}
