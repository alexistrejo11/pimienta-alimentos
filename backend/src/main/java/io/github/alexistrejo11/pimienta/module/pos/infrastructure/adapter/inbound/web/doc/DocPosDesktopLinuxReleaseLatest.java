package io.github.alexistrejo11.pimienta.module.pos.infrastructure.adapter.inbound.web.doc;

import io.github.alexistrejo11.pimienta.module.pos.infrastructure.adapter.inbound.web.dto.PosDesktopLinuxReleaseResponse;
import io.github.alexistrejo11.pimienta.shared.exception.api.ApiErrorResponse;
import io.github.alexistrejo11.pimienta.shared.web.openapi.doc.DocPublicEndpoint;
import io.swagger.v3.oas.annotations.Operation;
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
@DocPublicEndpoint
@Operation(
    summary = "Latest Desktop Linux POS package",
    description =
        "Returns version metadata and a pre-signed download URL for the CI-published .deb. "
            + "The manifest current.json points at the versioned S3 object (and CI also "
            + "maintains a latest.deb alias). Public; no JWT required.")
@ApiResponse(
    responseCode = "200",
    description = "Release metadata and download URL.",
    content =
        @Content(
            mediaType = "application/json",
            schema = @Schema(implementation = PosDesktopLinuxReleaseResponse.class)))
@ApiResponse(
    responseCode = "404",
    description = "No Desktop Linux release has been published yet (manifest missing).",
    content =
        @Content(
            mediaType = "application/json",
            schema = @Schema(implementation = ApiErrorResponse.class)))
public @interface DocPosDesktopLinuxReleaseLatest {}
