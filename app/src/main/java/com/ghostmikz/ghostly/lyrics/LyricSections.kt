package com.ghostmikz.ghostly.lyrics

/** Whether a line is one of Genius's section markers, such as `[Chorus]` or `[Verse 2: Artist]`. */
fun isGeniusSectionHeader(text: String): Boolean {
    val trimmed = text.trim()
    return trimmed.startsWith("[") && trimmed.endsWith("]") && trimmed.length in 3..60
}
