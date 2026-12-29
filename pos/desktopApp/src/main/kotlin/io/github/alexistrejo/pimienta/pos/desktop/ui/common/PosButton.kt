package io.github.alexistrejo.pimienta.pos.desktop.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

// Standardizes compact, square-cornered actions across the operational workspace.
@Composable
internal fun PosButton(
    label: String,
    click: () -> Unit,
    selected: Boolean = false,
    enabled: Boolean = true,
    primary: Boolean = false,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues? = null,
    compact: Boolean = false,
    // Regular buttons wrap a long label and grow taller instead of cutting it; compact ones keep their fixed height.
    maxLines: Int = if (compact) 1 else 2,
    textAlign: TextAlign = TextAlign.Start,
    textStyle: androidx.compose.ui.text.TextStyle? = null,
) {
    val emphasized = primary || selected
    val container = when {
        !enabled -> MaterialTheme.colorScheme.surfaceContainerHigh
        emphasized -> MaterialTheme.colorScheme.primary
        else -> Color.Transparent
    }
    val content = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
        emphasized -> MaterialTheme.colorScheme.onPrimary
        else -> MaterialTheme.colorScheme.onSurface
    }
    val labelStyle = textStyle ?: if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge
    val labelModifier = if (textAlign != TextAlign.Start) Modifier.fillMaxWidth() else Modifier

    // Compact actions draw at 28.dp so secondary labels stay visually smaller than Cobrar.
    if (compact) {
        val shape = MaterialTheme.shapes.extraSmall
        Box(
            modifier = modifier
                .height(28.dp)
                .clip(shape)
                .background(container)
                .then(
                    if (!emphasized) {
                        Modifier.border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), shape)
                    } else {
                        Modifier
                    },
                )
                .clickable(enabled = enabled, onClick = click)
                .focusProperties { canFocus = false }
                .padding(contentPadding ?: PaddingValues(horizontal = 8.dp, vertical = 2.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                modifier = labelModifier,
                style = labelStyle,
                color = content,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
                textAlign = textAlign,
            )
        }
        return
    }

    Button(
        onClick = click,
        modifier = modifier
            .heightIn(min = if (contentPadding != null) 36.dp else 42.dp)
            .focusProperties { canFocus = false },
        enabled = enabled,
        shape = MaterialTheme.shapes.extraSmall,
        contentPadding = contentPadding ?: ButtonDefaults.ContentPadding,
        border = if (!emphasized) BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)) else null,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (emphasized) MaterialTheme.colorScheme.primary else Color.Transparent,
            contentColor = if (emphasized) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
    ) {
        Text(
            text = label,
            modifier = labelModifier,
            style = labelStyle,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            textAlign = textAlign,
        )
    }
}
