package com.foodya.backend.interfaces.rest;

import com.foodya.backend.application.dto.AiCatalogRebuildJob;
import com.foodya.backend.application.ports.in.AiCatalogRebuildUseCase;
import com.foodya.backend.interfaces.rest.dto.ApiSuccessResponse;
import com.foodya.backend.interfaces.rest.dto.CatalogRebuildAcceptedResponse;
import com.foodya.backend.interfaces.rest.support.RequestTrace;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Administrative catalog-index maintenance. The trigger is always asynchronous: it answers 202
 * with a job identifier and lets the catalog worker perform the rebuild off the request path.
 */
@RestController
@RequestMapping("/api/v1/admin/ai")
@Tag(name = "Admin AI Catalog", description = "Administrative catalog index maintenance")
public class AdminAiCatalogController {

    private final AiCatalogRebuildUseCase aiCatalogRebuildUseCase;

    public AdminAiCatalogController(AiCatalogRebuildUseCase aiCatalogRebuildUseCase) {
        this.aiCatalogRebuildUseCase = aiCatalogRebuildUseCase;
    }

    @PostMapping("/rebuild-catalog-embeddings")
    @Operation(
            summary = "Trigger a catalog embedding rebuild",
            description = "Accepts the rebuild and returns immediately with a job identifier; never blocks on indexing"
    )
    @ApiResponses({
            @ApiResponse(responseCode = "202", description = "Rebuild accepted"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden")
    })
    public ResponseEntity<ApiSuccessResponse<CatalogRebuildAcceptedResponse>> rebuild(
            HttpServletRequest httpServletRequest) {
        AiCatalogRebuildJob job = aiCatalogRebuildUseCase.requestRebuild();
        CatalogRebuildAcceptedResponse data = new CatalogRebuildAcceptedResponse(
                job.jobId(),
                job.alreadyRunning() ? "ALREADY_RUNNING" : "ACCEPTED"
        );
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(ApiSuccessResponse.of(data, RequestTrace.from(httpServletRequest)));
    }
}
