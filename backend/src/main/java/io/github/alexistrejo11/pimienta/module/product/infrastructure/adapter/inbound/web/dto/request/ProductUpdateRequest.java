package io.github.alexistrejo11.pimienta.module.product.infrastructure.adapter.inbound.web.dto.request;

import io.github.alexistrejo11.pimienta.module.product.core.domain.Product.Status;
import io.github.alexistrejo11.pimienta.module.product.core.domain.Product.Unit;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ProductUpdateRequest(
    @NotBlank @Size(max = 300) String name,
    @Size(max = 4000) String description,
    @NotNull Unit unit,
    @Size(max = 64) String barcode,
    @NotNull Status status,
    boolean trackStock,
    @Size(max = 64) @Pattern(regexp = "(?s).*\\S.*", message = "must not be blank") String sku) {}
