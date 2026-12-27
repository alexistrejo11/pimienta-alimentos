package io.github.alexistrejo.pimienta.pos.desktop.ui.theme

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font

// Same bundled variable fonts as Mobile (Manrope + Work Sans); Gradle copies them from Mobile's res/font.
private fun bundledFont(file: String, weight: FontWeight) = Font(
    identity = "$file-${weight.weight}",
    data = requireNotNull(object {}.javaClass.getResourceAsStream("/fonts/$file")) { "Missing font $file" }.use { it.readBytes() },
    weight = weight,
    style = FontStyle.Normal,
)

val Manrope = FontFamily(
    bundledFont("manrope.ttf", FontWeight.Normal),
    bundledFont("manrope.ttf", FontWeight.SemiBold),
    bundledFont("manrope.ttf", FontWeight.Bold),
    bundledFont("manrope.ttf", FontWeight.ExtraBold),
)

val WorkSans = FontFamily(
    bundledFont("work_sans.ttf", FontWeight.Light),
    bundledFont("work_sans.ttf", FontWeight.Normal),
    bundledFont("work_sans.ttf", FontWeight.Medium),
    bundledFont("work_sans.ttf", FontWeight.SemiBold),
)
