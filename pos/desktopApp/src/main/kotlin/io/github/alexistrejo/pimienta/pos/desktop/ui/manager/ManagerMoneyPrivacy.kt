package io.github.alexistrejo.pimienta.pos.desktop.ui.manager

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.alexistrejo.pimienta.pos.domain.Money

// When true, Manager resumen tiles mask money (Admin toggle / always-on for Gerente).
internal val LocalManagerMoneyHidden = staticCompositionLocalOf { false }

private const val MASKED_MONEY = "$••••"

// Single display helper so resumen screens do not branch on privacy themselves.
@Composable
internal fun privacyMoney(centavos: Long): String =
    if (LocalManagerMoneyHidden.current) MASKED_MONEY else Money.format(centavos)
