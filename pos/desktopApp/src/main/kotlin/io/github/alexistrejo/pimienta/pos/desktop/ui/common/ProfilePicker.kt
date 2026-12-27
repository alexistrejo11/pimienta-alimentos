package io.github.alexistrejo.pimienta.pos.desktop.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.alexistrejo.pimienta.pos.domain.LocalUser

// Profile buttons that wrap onto new lines, so every profile stays visible and tappable
// without horizontal scrolling (a mouse wheel or trackpad cannot scroll sideways).
@Composable
internal fun ProfilePicker(
    profiles: List<LocalUser>,
    selectedId: String?,
    training: Boolean,
    onSelect: (LocalUser) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        profiles.forEach { profile ->
            PosButton(
                label = profile.displayTitle(training),
                click = { onSelect(profile) },
                selected = selectedId == profile.id,
            )
        }
    }
}
