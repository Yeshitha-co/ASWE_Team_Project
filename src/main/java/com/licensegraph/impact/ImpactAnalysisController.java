package com.licensegraph.impact;

import com.licensegraph.common.exception.ErrorCode;
import com.licensegraph.common.exception.NotFoundException;
import com.licensegraph.security.ClientContext;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI-assisted: REST endpoints for Operation 5, impact analysis (C15). The caller's client id
 * always comes from {@link ClientContext}, never from the request body.
 */
@RestController
@RequestMapping("/api/impact-analyses")
public class ImpactAnalysisController {

    private final ImpactAnalysisService impacts;
    private final ClientContext clientContext;

    /** Wires the impact service with the caller's client context. */
    public ImpactAnalysisController(ImpactAnalysisService impacts, ClientContext clientContext) {
        this.impacts = impacts;
        this.clientContext = clientContext;
    }

    /** POST /api/impact-analyses: 201 with the stored analysis and its impactId. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ImpactResult analyze(@Valid @RequestBody ImpactRequest request) {
        return impacts.analyze(clientContext.currentClientId(), request);
    }

    /** GET /api/impact-analyses/{impactId}: 200, or 404 IMPACT_NOT_FOUND for unknown ids. */
    @GetMapping("/{impactId}")
    public ImpactResult get(@PathVariable String impactId) {
        return impacts.findById(clientContext.currentClientId(), impactId)
                .orElseThrow(() -> new NotFoundException(
                        ErrorCode.IMPACT_NOT_FOUND, "Impact analysis not found: " + impactId));
    }
}