
package com.licensegraph.decision;

import com.licensegraph.asset.AssetLookup;
import com.licensegraph.common.AssetRef;
import com.licensegraph.common.IntendedUse;
import com.licensegraph.common.exception.BadRequestException;
import com.licensegraph.common.exception.ErrorCode;
import com.licensegraph.common.exception.NotFoundException;
import com.licensegraph.security.ClientContext;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller exposing Module D's use decision and audit history APIs.
 *
 * <p>Provides endpoints for evaluating and recording an intended use,
 * retrieving a previously saved decision, and listing decision history
 * for a specific asset version.
 *
 * <p>All operations are scoped to the authenticated client. The client
 * identifier is obtained from {@link ClientContext}, which is populated
 * by Module E's authentication mechanism. Client identifiers supplied
 * by HTTP callers are not trusted.
 *
 * <p>AI-assisted: AI assistance was used to refine intended-use
 * validation, integrate shared exception handling, implement
 * client-scoped decision-history checks, and resolve Checkstyle warnings.
 */
@RestController
@RequestMapping("/api/use-decisions")
public class UseDecisionController {

    private final UseDecisionService useDecisionService;
    private final DecisionAuditStore decisionAuditStore;
    private final AssetLookup assetLookup;
    private final ClientContext clientContext;

    /**
     * Creates the controller with its service and security dependencies.
     *
     * @param useDecisionService evaluates and records requested uses
     * @param decisionAuditStore retrieves previously recorded decisions
     * @param assetLookup provides client-scoped asset lookups
     * @param clientContext provides the authenticated client identifier
     */
    public UseDecisionController(
            UseDecisionService useDecisionService,
            DecisionAuditStore decisionAuditStore,
            AssetLookup assetLookup,
            ClientContext clientContext) {

        this.useDecisionService = useDecisionService;
        this.decisionAuditStore = decisionAuditStore;
        this.assetLookup = assetLookup;
        this.clientContext = clientContext;
    }

    /**
     * Evaluates an intended asset use and saves the resulting decision.
     *
     * <p>Endpoint: POST /api/use-decisions
     *
     * <p>The request body identifies the asset version and intended use.
     * The authenticated client identifier is resolved from ClientContext.
     *
     * <p>This operation creates a new audit record containing the
     * evaluation result, generated decision ID, and timestamp.
     *
     * @param request validated asset version and intended use
     * @return newly recorded use decision
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UseDecisionResponse createDecision(
            @Valid @RequestBody CreateUseDecisionRequest request) {

        String clientId = clientContext.currentClientId();

        AssetRef target = new AssetRef(
                request.assetId(),
                request.version());

        UseDecisionRecord record = useDecisionService.decideAndRecord(
                clientId,
                target,
                parseIntendedUse(request.intendedUse()));

        return UseDecisionResponse.from(record);
    }

    /**
     * Retrieves a previously saved decision by its identifier.
     *
     * <p>Endpoint: GET /api/use-decisions/{decisionId}
     *
     * <p>The lookup is restricted to the authenticated client.
     * A missing decision, including one belonging to another client,
     * results in a not-found exception.
     *
     * <p>This operation reads the existing audit record without
     * re-evaluating the policies or modifying stored data.
     *
     * @param decisionId unique identifier of the recorded decision
     * @return matching decision audit record
     * @throws NotFoundException if no matching client-scoped decision exists
     */
    @GetMapping("/{decisionId}")
    public UseDecisionResponse getDecision(
            @PathVariable String decisionId) {

        String clientId = clientContext.currentClientId();

        UseDecisionRecord record = decisionAuditStore.findById(clientId, decisionId)
                .orElseThrow(() -> NotFoundException.decision(decisionId));

        return UseDecisionResponse.from(record);
    }

    /**
     * Retrieves saved decision history for an asset version.
     *
     * <p>Endpoint: GET /api/use-decisions?assetId=...&version=...
     *
     * <p>Only returns decision history for assets accessible to the
     * authenticated client. Requests for another client's asset
     * return 404 DECISION_NOT_FOUND.
     *
     * <p>An accessible asset without recorded decisions returns
     * an empty list.
     *
     * @param assetId identifier of the evaluated asset
     * @param version version of the evaluated asset
     * @return saved decisions matching the requested asset version
     */
    @GetMapping
    public List<UseDecisionResponse> getDecisionHistory(
            @RequestParam(required = false) String assetId,
            @RequestParam(required = false) Integer version) {

        // Validate request parameters before performing any database lookups.
        if (assetId == null || assetId.isBlank()) {
            throw validationError("assetId is required", "assetId");
        }

        if (version == null || version < 1) {
            throw validationError("version must be a positive integer", "version");
        }

        String clientId = clientContext.currentClientId();
        AssetRef target = new AssetRef(assetId, version);

        // AI-assisted: Enforce client isolation for decision-history access.
        // A missing or inaccessible target must not return 200 with an empty list.
        if (assetLookup.findAsset(clientId, target).isEmpty()) {
            throw new NotFoundException(
                    ErrorCode.DECISION_NOT_FOUND,
                    "Decision history not found for asset: " + target);
        }

        return decisionAuditStore.findByTarget(clientId, target)
                .stream()
                .map(UseDecisionResponse::from)
                .toList();
    }

    /**
     * AI-assisted: Converts the request's intended use to {@link IntendedUse}.
     *
     * @param value the JSON value, for example {@code ai-training}
     * @return the matching intended use
     * @throws BadRequestException {@code INVALID_INTENDED_USE} if the value is unknown
     */
    private static IntendedUse parseIntendedUse(String value) {
        try {
            return IntendedUse.fromJson(value);
        } catch (IllegalArgumentException ex) {
            BadRequestException invalid = new BadRequestException(
                    ErrorCode.INVALID_INTENDED_USE,
                    "Unknown intended use: " + value
                            + " (expected commercial, redistribution, derivative, ai-training"
                            + " or internal)",
                    Map.of("field", "intendedUse"));
            invalid.initCause(ex);
            throw invalid;
        }
    }

    /**
     * Creates a shared validation error for an invalid request parameter.
     *
     * @param message explanation of the validation failure
     * @param field name of the invalid request field
     * @return validation exception with field details
     */
    private static BadRequestException validationError(
            String message, String field) {

        return new BadRequestException(
                ErrorCode.VALIDATION_ERROR,
                message,
                Map.of("field", field));
    }
}
