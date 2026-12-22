/*
 * The record's look, from ReChord (https://github.com/dabestakoh/ReChord, GPLv3),
 * PlayerEnums.kt: what colour the wax is and which of the sixteen finishes it has.
 */
package com.ghostmikz.ghostly.ui.skins

enum class VinylColorMode(val label: String) { BLACK("Black"), ALBUM("Cover colour"), CUSTOM("Custom") }

enum class VinylFinish(val label: String) {
    PLAIN("Plain"),
    TRANSLUCENT("Translucent"),
    SMOKED("Smoked"),
    MARBLED("Marbled"),
    SWIRL("Swirl"),
    GALAXY("Galaxy"),
    SPLATTER("Splatter"),
    SPLIT("Split"),
    COLOR_IN_COLOR("Colour in colour"),
    SHIMMER("Shimmer"),
    METALLIC("Metallic"),
    GLITTER("Glitter"),
    PICTURE_DISC("Picture disc"),
    PINWHEEL("Pinwheel"),
    TRI_COLOR("Tri-colour"),
    GOLD_RECORD("Gold record"),
}

data class VinylAppearance(
    val colorMode: VinylColorMode = VinylColorMode.BLACK,
    val finish: VinylFinish = VinylFinish.PLAIN,
    val customColor: Int = 0xFF275C79.toInt(),
    val secondaryColor: Int? = null,
)
