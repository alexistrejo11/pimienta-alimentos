package io.github.alexistrejo.pimienta.pos.desktop.ui.theme

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font

// Same bundled variable fonts as Mobile (Manrope + Work Sans); Gradle copies them from Mobile's res/font.
// Desktop needs the weight axis set explicitly, or every weight renders at the file default
// (ExtraLight for Manrope).
private fun bundledFamily(file: String, vararg weights: FontWeight): FontFamily {
    val data = requireNotNull(object {}.javaClass.getResourceAsStream("/fonts/$file")) { "Missing font $file" }.use { it.readBytes() }
    return FontFamily(
        weights.map { weight ->
            Font(
                identity = "$file-${weight.weight}",
                data = data,
                weight = weight,
                style = FontStyle.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
            )
        },
    )
}

val Manrope = bundledFamily("manrope.ttf", FontWeight.Normal, FontWeight.SemiBold, FontWeight.Bold, FontWeight.ExtraBold)

val WorkSans = bundledFamily(
    "work_sans.ttf",
    FontWeight.Light,
    FontWeight.Normal,
    FontWeight.Medium,
    FontWeight.SemiBold,
    FontWeight.Bold,
)
