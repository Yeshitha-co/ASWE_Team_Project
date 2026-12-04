
package com.licensegraph.decision;

import com.licensegraph.asset.AssetLookup;
import com.licensegraph.common.AssetRef;
import com.licensegraph.common.exception.BadRequestException;
import com.licensegraph.common.exception.ErrorCode;
import com.licensegraph.common.exception.NotFoundException;
import com.licensegraph.security.ClientContext;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller for read-only asset compliance reports.
 *
 * <p>Reports are restricted to the authenticated client's assets.
 * The endpoint validates the asset version and includeHistory
 * parameter before invoking the report service.
 *
 * <p>AI-assisted: T4 Module D compliance report controller.
 */
@RestController
public class ComplianceReportController {

    private final ComplianceReportService complianceReportService;
    private final AssetLookup assetLookup;
    private final ClientContext clientContext;

    /**
     * Creates the compliance report controller.
     *
     * @param complianceReportService generates compliance reports
     * @param assetLookup retrieves assets within the client's scope
     * @param clientContext identifies the authenticated client
     */
    public ComplianceReportController(
            ComplianceReportService complianceReportService,
            AssetLookup assetLookup,
            ClientContext clientContext) {

        this.complianceReportService = complianceReportService;
        this.assetLookup = assetLookup;
        this.clientContext = clientContext;
    }

    /**
     * Returns a read-only compliance report for an asset version.
     *
     * @param assetId requested asset identifier
     * @param version requested asset version
     * @param includeHistory optional full-history setting
     * @return compliance report containing lineage and restrictions
     */
    @GetMapping(
            "/api/assets/{assetId}/versions/{version}/compliance-report")
    public ComplianceReport getComplianceReport(
            @PathVariable String assetId,
            @PathVariable String version,
            @RequestParam(required = false) String includeHistory) {

        if (assetId == null || assetId.isBlank()) {
            throw validationError(
                    "assetId is required", "assetId");
        }

        int parsedVersion;
        try {
            parsedVersion = Integer.parseInt(version);
        } catch (NumberFormatException ex) {
            BadRequestException invalid = validationError(
                    "version must be a positive integer", "version");
            invalid.initCause(ex);
            throw invalid;
        }

        if (parsedVersion < 1) {
            throw validationError(
                    "version must be a positive integer", "version");
        }

        boolean fullHistory = false;

        if (includeHistory != null) {
            if ("true".equals(includeHistory)) {
                fullHistory = true;
            } else if (!"false".equals(includeHistory)) {
                throw validationError(
                        "includeHistory must be true or false",
                        "includeHistory");
            }
        }

        String clientId = clientContext.currentClientId();
        AssetRef target = new AssetRef(assetId, parsedVersion);

        if (assetLookup.findAsset(clientId, target).isEmpty()) {
            throw NotFoundException.asset(target.toString());
        }

        return complianceReportService.report(
                clientId,
                target,
                fullHistory);
    }

    /**
     * Creates a standard input validation error.
     *
     * @param message explanation of invalid input
     * @param field field containing the invalid value
     * @return bad request exception with field details
     */
    private static BadRequestException validationError(
            String message, String field) {

        return new BadRequestException(
                ErrorCode.VALIDATION_ERROR,
                message,
                Map.of("field", field));
    }
}
