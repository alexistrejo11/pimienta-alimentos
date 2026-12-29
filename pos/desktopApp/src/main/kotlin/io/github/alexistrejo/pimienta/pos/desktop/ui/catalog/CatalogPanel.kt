package io.github.alexistrejo.pimienta.pos.desktop.ui.catalog
import io.github.alexistrejo.pimienta.pos.desktop.ui.common.*

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.alexistrejo.pimienta.pos.domain.*
import io.github.alexistrejo.pimienta.pos.desktop.presentation.PortraitPanel
import io.github.alexistrejo.pimienta.pos.desktop.ui.sale.LocalSaleLayout

// Lets portrait users switch between catalog and cart while preserving one draft sale.
@Composable
internal fun PortraitTabs(selected: PortraitPanel, itemCount: Int, onSelect: (PortraitPanel) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PosButton("Catálogo", { onSelect(PortraitPanel.CATALOG) }, selected == PortraitPanel.CATALOG, modifier = Modifier.weight(1f))
        PosButton("Carrito · $itemCount", { onSelect(PortraitPanel.CART) }, selected == PortraitPanel.CART, modifier = Modifier.weight(1f))
    }
}


// Shows searchable catalog products as flat touch targets rather than elevated Material cards.
@Composable
internal fun CatalogPanel(
    modifier: Modifier,
    categories: List<String>,
    selectedCategory: String,
    onCategory: (String) -> Unit,
    search: String,
    onSearch: (String) -> Unit,
    products: List<Product>,
    onProduct: (Product) -> Unit,
    openAmountEnabled: Boolean = false,
    onOpenAmount: () -> Unit = {},
    openAmountCategories: List<String> = emptyList(),
    onOpenAmountCategory: (String) -> Unit = {},
    onOpenSections: () -> Unit = {},
    hideBarcoded: Boolean = false,
    onToggleHideBarcoded: (() -> Unit)? = null,
    uppercaseNames: Boolean = false,
    showSku: Boolean = true,
) {
    val layout = LocalSaleLayout.current
    val chipPaddingV = if (layout.roomy) 8.dp else 4.dp
    val categoryListState = rememberLazyListState()
    val selectedIndex = remember(categories, selectedCategory) {
        categories.indexOf(selectedCategory)
    }

    LaunchedEffect(selectedIndex) {
        if (selectedIndex >= 0) {
            categoryListState.animateScrollToItem(maxOf(0, selectedIndex - 1))
        }
    }

    Surface(modifier = modifier, color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().padding(layout.catalogPadding)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Catálogo",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    // Hint / last scan mirror — not an editable field (avoids soft keyboard affordance).
                    Text(
                        text = search.ifBlank { "Escanea o toca un producto" },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (onToggleHideBarcoded != null) {
                    Spacer(Modifier.width(layout.catalogGap))
                    PosButton(
                        label = if (hideBarcoded) "Sin código de barras" else "Todos",
                        click = onToggleHideBarcoded,
                        selected = hideBarcoded,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = chipPaddingV),
                    )
                }
            }
            Spacer(Modifier.height(layout.catalogGap))
            Row(verticalAlignment = Alignment.CenterVertically) {
                PosButton(
                    label = "☰",
                    click = onOpenSections,
                    modifier = Modifier.padding(end = layout.catalogGap),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = chipPaddingV),
                )
                LazyRow(
                    state = categoryListState,
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(layout.catalogGap),
                ) {
                    items(categories, key = { it }) { item ->
                        PosButton(
                            label = item,
                            click = { onCategory(item) },
                            selected = selectedCategory == item,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = chipPaddingV),
                        )
                    }
                }
            }
            Spacer(Modifier.height(layout.catalogGap))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            Spacer(Modifier.height(layout.catalogGap))

            val openCategoriesFiltered = remember(openAmountCategories, selectedCategory, search) {
                openAmountCategories.filter { cat ->
                    val matchesCategory = selectedCategory == "Todos" || selectedCategory == "Monto Abierto" || cat.contains(selectedCategory, ignoreCase = true) || selectedCategory.contains(cat, ignoreCase = true)
                    val matchesSearch = search.isBlank() || cat.contains(search, ignoreCase = true)
                    matchesCategory && matchesSearch
                }
            }

            if ((products.isEmpty() && selectedCategory != "Monto Abierto") || (selectedCategory == "Monto Abierto" && openCategoriesFiltered.isEmpty())) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("No hay productos para esta búsqueda.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (openAmountEnabled && search.isNotBlank()) {
                            PosButton("¿Agregar como Producto Abierto?", onOpenAmount, primary = true)
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = layout.tileMinWidth),
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(layout.tileGap),
                    verticalArrangement = Arrangement.spacedBy(layout.tileGap),
                ) {
                    if (selectedCategory == "Monto Abierto") {
                        items(openCategoriesFiltered) { cat ->
                            OpenProductTile(cat, uppercaseNames) { onOpenAmountCategory(cat) }
                        }
                    } else {
                        items(products, key = { it.id }) { ProductTile(it, uppercaseNames, showSku) { onProduct(it) } }
                    }
                }
            }
        }
    }
}


// Display-only casing for catalog tiles; the stored catalog name is never modified.
internal fun tileName(name: String, uppercase: Boolean): String =
    if (uppercase) name.uppercase(java.util.Locale.ROOT) else name

// Shows a virtual product tile for open amount categories.
@Composable
internal fun OpenProductTile(category: String, uppercaseNames: Boolean = false, onClick: () -> Unit) {
    val layout = LocalSaleLayout.current
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = layout.tileMinHeight),
        shape = MaterialTheme.shapes.small,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        contentPadding = PaddingValues(horizontal = layout.tilePaddingH, vertical = layout.tilePaddingV),
    ) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = tileName("$category (Abierto)", uppercaseNames),
                style = MaterialTheme.typography.titleMedium,
                // Lighter than the bold price, for the same contrast Mobile shows.
                fontWeight = FontWeight.Normal,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "Capturar precio",
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

// Shows product price in a compact catalog tile that adapts its height and spacing when SKU is omitted.
@Composable
internal fun ProductTile(
    product: Product,
    uppercaseNames: Boolean = false,
    showSku: Boolean = true,
    onClick: () -> Unit,
) {
    val unavailable = !product.available
    val skuText = if (showSku) {
        product.sku.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
    } else null
    val hasSku = skuText != null
    val layout = LocalSaleLayout.current
    val minHeight = if (hasSku || unavailable) layout.tileMinHeight + 12.dp else layout.tileMinHeight

    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = minHeight),
        enabled = !unavailable,
        shape = MaterialTheme.shapes.small,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        contentPadding = PaddingValues(horizontal = layout.tilePaddingH, vertical = layout.tilePaddingV),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = tileName(product.name, uppercaseNames),
                style = MaterialTheme.typography.titleMedium,
                // Lighter than the bold price, for the same contrast Mobile shows.
                fontWeight = FontWeight.Normal,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = Money.format(Money.fromCatalog(product.price)),
                    fontWeight = FontWeight.Bold,
                )
                if (unavailable) {
                    Text(
                        text = "No disponible",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (skuText != null) {
                    Text(
                        text = skuText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

