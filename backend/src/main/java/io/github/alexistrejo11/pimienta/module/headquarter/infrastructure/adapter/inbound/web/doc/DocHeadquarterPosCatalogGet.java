package io.github.alexistrejo11.pimienta.module.headquarter.infrastructure.adapter.inbound.web.doc;

import io.github.alexistrejo11.pimienta.module.headquarter.infrastructure.adapter.inbound.web.dto.HeadquarterPosCatalogItemResponse;
import io.github.alexistrejo11.pimienta.shared.exception.api.ApiErrorResponse;
import io.github.alexistrejo11.pimienta.shared.web.openapi.doc.DocJwtSecured;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@DocJwtSecured
@Parameter(
    name = "id",
    in = ParameterIn.PATH,
    required = true,
    description = "Headquarter id.",
    example = "1",
    schema = @Schema(type = "integer", format = "int64"))
@Parameter(
    name = "productId",
    in = ParameterIn.PATH,
    required = true,
    description = "Global product id.",
    example = "10",
    schema = @Schema(type = "integer", format = "int64"))
@Parameter(
    name = "includeRetired",
    in = ParameterIn.QUERY,
    required = false,
    description =
        "When true, returns the live offer if present, otherwise the latest retired row. Default false keeps 404 when there is no live offer.",
    schema = @Schema(type = "boolean", defaultValue = "false"))
@Operation(
    summary = "Get POS catalog item",
    description =
        "Live POS row for one product at the headquarter. Pass includeRetired=true to also return the latest retired row, with deletedAt set.")
@ApiResponse(
    responseCode = "200",
    description = "Catalog item.",
    content =
        @Content(
            mediaType = "application/json",
            schema = @Schema(implementation = HeadquarterPosCatalogItemResponse.class)))
@ApiResponse(
    responseCode = "404",
    description = "Not found.",
    content =
        @Content(
            mediaType = "application/json",
            schema = @Schema(implementation = ApiErrorResponse.class)))
public @interface DocHeadquarterPosCatalogGet {}
