package io.github.alexistrejo11.pimienta.module.headquarter.core.application.command;

import io.github.alexistrejo11.pimienta.module.headquarter.core.domain.HeadquarterItem.StockPolicy;
import java.math.BigDecimal;

/** Edits an existing offer. Availability is intentionally absent and stays as stored. */
public record UpdateHeadquarterItemCommand(
    String saleCategory, BigDecimal salePrice, StockPolicy stockPolicy) {}
