package com.ghostmikz.ghostly.lyrics

/** The `ttm:agent` types. */
private const val PERSON = "person"
private const val GROUP = "group"
private const val OTHER = "other"

/** Apple's two reserved voices: everyone at once, and the other singer. */
private const val GROUP_AGENT = "v1000"
private const val OTHER_AGENT = "v2000"

/**
 * Past this share of lines on the right, the whole song is flipped; see [lineAlignments]. Below
 * 100%, since a group chorus lands on the left.
 */
private const val MOSTLY_RIGHT = 0.85f

/**
 * Which side each line is sung from, given its singer. The sides alternate every time the voice
 * changes; a [GROUP] line stays on the left without changing whose turn it is. Flipped at the end
 * if nearly every line came out on the right. [types] maps a voice to `person`, `group` or `other`,
 * defaulting to a person.
 */
internal fun lineAlignments(singers: List<String?>, types: Map<String, String>): List<LyricAlignment> {
    var left = true
    var lastVoice: String? = null
    var rightward = 0
    var placed = 0

    val sides = singers.map { singer ->
        if (singer.isNullOrEmpty()) return@map LyricAlignment.Start
        // Apple's two reserved ids carry no declaration of their own.
        val type = types[singer] ?: when (singer) {
            GROUP_AGENT -> GROUP
            OTHER_AGENT -> OTHER
            else -> PERSON
        }
        placed += 1
        if (type == GROUP) return@map LyricAlignment.Start

        when {
            lastVoice == null -> left = type != OTHER
            singer != lastVoice -> left = !left
        }
        lastVoice = singer

        if (!left) rightward += 1
        if (left) LyricAlignment.Start else LyricAlignment.End
    }

    if (placed == 0 || rightward.toFloat() / placed < MOSTLY_RIGHT) return sides
    return sides.map {
        if (it == LyricAlignment.Start) LyricAlignment.End else LyricAlignment.Start
    }
}
