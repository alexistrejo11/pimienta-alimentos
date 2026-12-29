package io.github.alexistrejo.pimienta.pos.desktop.ui.sale

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Sizes of the sale workspace. Defaults are the laptop layout; bigger monitors get roomier tiers.
internal data class SaleLayout(
    val textScale: Float = 1f,
    val barPaddingH: Dp = 10.dp,
    val barPaddingV: Dp = 6.dp,
    val barGap: Dp = 6.dp,
    val logoSize: Dp = 24.dp,
    val catalogPadding: Dp = 10.dp,
    val catalogGap: Dp = 6.dp,
    val tileMinWidth: Dp = 152.dp,
    val tileMinHeight: Dp = 88.dp,
    val tileGap: Dp = 8.dp,
    val tilePaddingH: Dp = 12.dp,
    val tilePaddingV: Dp = 10.dp,
    val cartPadding: Dp = 12.dp,
    val cartGap: Dp = 6.dp,
    val cartRowPadding: Dp = 9.dp,
    val cartRowGap: Dp = 12.dp,
    val cartLineGap: Dp = 2.dp,
    val cartTextScale: Float = 1f,
    val quantityButton: Dp = 36.dp,
    val checkoutButton: Dp = 42.dp,
    val checkoutPadding: Dp = 8.dp,
    val checkoutGap: Dp = 6.dp,
    val keyHeight: Dp = 36.dp,
    val keySpacing: Dp = 4.dp,
    val roomy: Boolean = false,
)

internal val LaptopSaleLayout = SaleLayout()

// Full HD monitors at 100% scaling.
internal val LargeSaleLayout = SaleLayout(
    textScale = 1.12f,
    barPaddingH = 20.dp,
    barPaddingV = 10.dp,
    barGap = 10.dp,
    logoSize = 30.dp,
    catalogPadding = 20.dp,
    catalogGap = 10.dp,
    tileMinWidth = 196.dp,
    tileMinHeight = 108.dp,
    tileGap = 12.dp,
    tilePaddingH = 16.dp,
    tilePaddingV = 14.dp,
    cartPadding = 20.dp,
    cartGap = 10.dp,
    cartRowPadding = 14.dp,
    cartRowGap = 16.dp,
    cartLineGap = 4.dp,
    cartTextScale = 1.1f,
    quantityButton = 44.dp,
    checkoutButton = 56.dp,
    checkoutPadding = 16.dp,
    checkoutGap = 12.dp,
    keyHeight = 60.dp,
    keySpacing = 8.dp,
    roomy = true,
)

// QHD and larger monitors.
internal val ExtraLargeSaleLayout = LargeSaleLayout.copy(
    textScale = 1.3f,
    barPaddingH = 28.dp,
    barPaddingV = 14.dp,
    barGap = 12.dp,
    logoSize = 36.dp,
    catalogPadding = 28.dp,
    catalogGap = 14.dp,
    tileMinWidth = 240.dp,
    tileMinHeight = 132.dp,
    tileGap = 16.dp,
    tilePaddingH = 20.dp,
    tilePaddingV = 18.dp,
    cartPadding = 28.dp,
    cartGap = 14.dp,
    cartRowPadding = 18.dp,
    cartRowGap = 20.dp,
    cartLineGap = 6.dp,
    quantityButton = 52.dp,
    checkoutButton = 68.dp,
    checkoutPadding = 24.dp,
    checkoutGap = 16.dp,
    keyHeight = 76.dp,
    keySpacing = 10.dp,
)

// Picks a tier from the window size in dp, so OS display scaling is already accounted for.
internal fun saleLayoutFor(width: Dp, height: Dp): SaleLayout {
    val long = maxOf(width, height)
    val short = minOf(width, height)
    return when {
        long >= 2400.dp && short >= 1250.dp -> ExtraLargeSaleLayout
        long >= 1800.dp && short >= 900.dp -> LargeSaleLayout
        else -> LaptopSaleLayout
    }
}

internal val LocalSaleLayout = staticCompositionLocalOf { LaptopSaleLayout }

internal fun TextStyle.scaled(factor: Float): TextStyle =
    if (factor == 1f) this else copy(fontSize = fontSize * factor, lineHeight = lineHeight * factor)

private fun Typography.scaled(f: Float) = Typography(
    displayLarge = displayLarge.scaled(f),
    displayMedium = displayMedium.scaled(f),
    displaySmall = displaySmall.scaled(f),
    headlineLarge = headlineLarge.scaled(f),
    headlineMedium = headlineMedium.scaled(f),
    headlineSmall = headlineSmall.scaled(f),
    titleLarge = titleLarge.scaled(f),
    titleMedium = titleMedium.scaled(f),
    titleSmall = titleSmall.scaled(f),
    bodyLarge = bodyLarge.scaled(f),
    bodyMedium = bodyMedium.scaled(f),
    bodySmall = bodySmall.scaled(f),
    labelLarge = labelLarge.scaled(f),
    labelMedium = labelMedium.scaled(f),
    labelSmall = labelSmall.scaled(f),
)

// Applies a layout tier to the sale workspace. Always wraps, so resizing keeps the workspace state.
@Composable
internal fun SaleLayoutScope(layout: SaleLayout, content: @Composable () -> Unit) {
    val base = MaterialTheme.typography
    val typography = remember(base, layout.textScale) {
        if (layout.textScale == 1f) base else base.scaled(layout.textScale)
    }
    CompositionLocalProvider(LocalSaleLayout provides layout) {
        MaterialTheme(
            colorScheme = MaterialTheme.colorScheme,
            typography = typography,
            shapes = MaterialTheme.shapes,
            content = content,
        )
    }
}
