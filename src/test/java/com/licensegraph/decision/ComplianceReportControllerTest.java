package com.licensegraph.decision;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.licensegraph.asset.AssetLookup;
import com.licensegraph.asset.AssetView;
import com.licensegraph.common.AssetRef;
import com.licensegraph.security.ClientContext;
import com.licensegraph.security.GlobalExceptionHandler;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Tests the Module D compliance report REST controller.
 *
 * <p>AI-assisted: T4 D11 API request validation and client isolation tests.
 */
class ComplianceReportControllerTest {

    private static final String REPORT_URL =
            "/api/assets/Model-C/versions/1/compliance-report";
    private static final String CLIENT_ID = "client-1";
    private static final AssetRef TARGET = new AssetRef("Model-C", 1);

    private MockMvc mockMvc;
    private ComplianceReportService reportService;
    private AssetLookup assetLookup;
    private ClientContext clientContext;

    @BeforeEach
    void setUp() {
        reportService = mock(ComplianceReportService.class);
        assetLookup = mock(AssetLookup.class);
        clientContext = mock(ClientContext.class);

        ComplianceReportController controller = new ComplianceReportController(
                reportService, assetLookup, clientContext);

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        when(clientContext.currentClientId()).thenReturn(CLIENT_ID);
    }

    /**
     * Mocks an accessible target and its minimal compliance report.
     */
    private void mockExistingAssetAndReport(boolean includeHistory) {
        when(assetLookup.findAsset(CLIENT_ID, TARGET))
                .thenReturn(Optional.of(mock(AssetView.class)));
        when(reportService.report(CLIENT_ID, TARGET, includeHistory))
                .thenReturn(new ComplianceReport(
                        TARGET, List.of(), List.of(), Map.of(),
                        List.of(), List.of(), List.of()));
    }


    @Test
    void shouldReturnReportAndDefaultHistoryToFalse() throws Exception {
        mockExistingAssetAndReport(false);

        mockMvc.perform(get(REPORT_URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.target.assetId")
                        .value("Model-C"))
                .andExpect(jsonPath("$.target.version")
                        .value(1))
                .andExpect(jsonPath("$.assets").isArray())
                .andExpect(jsonPath("$.attributions").isArray())
                .andExpect(jsonPath("$.decisionHistory").isArray());

        verify(assetLookup).findAsset(CLIENT_ID, TARGET);
        verify(reportService).report(CLIENT_ID, TARGET, false);
    }


    @Test
    void shouldPassTrueWhenHistoryIsRequested() throws Exception {
        mockExistingAssetAndReport(true);

        mockMvc.perform(get(REPORT_URL).param("includeHistory", "true"))
                .andExpect(status().isOk());

        verify(reportService).report(CLIENT_ID, TARGET, true);
    }

    @Test
    void shouldAcceptExplicitFalseHistory() throws Exception {
        mockExistingAssetAndReport(false);

        mockMvc.perform(get(REPORT_URL).param("includeHistory", "false"))
                .andExpect(status().isOk());

        verify(reportService).report(CLIENT_ID, TARGET, false);
    }

    @Test
    void shouldRejectInvalidHistoryParameter() throws Exception {
        mockMvc.perform(get(REPORT_URL).param("includeHistory", "sometimes"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details.field").value("includeHistory"));

        verifyNoInteractions(assetLookup, reportService);
    }

    @Test
    void shouldRejectNonnumericVersion() throws Exception {
        mockMvc.perform(get("/api/assets/Model-C/versions/abc/compliance-report"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details.field").value("version"));

        verifyNoInteractions(assetLookup, reportService);
    }

    @Test
    void shouldRejectZeroVersion() throws Exception {
        mockMvc.perform(get("/api/assets/Model-C/versions/0/compliance-report"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        verifyNoInteractions(assetLookup, reportService);
    }

    @Test
    void shouldRejectNegativeVersion() throws Exception {
        mockMvc.perform(get("/api/assets/Model-C/versions/-1/compliance-report"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        verifyNoInteractions(assetLookup, reportService);
    }

    @Test
    void shouldReturnNotFoundForMissingAsset() throws Exception {
        when(assetLookup.findAsset(CLIENT_ID, TARGET))
                .thenReturn(Optional.empty());

        mockMvc.perform(get(REPORT_URL))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ASSET_NOT_FOUND"));

        verify(assetLookup).findAsset(CLIENT_ID, TARGET);
        verifyNoInteractions(reportService);
    }

    @Test
    void shouldNotExposeAnotherClientsAsset() throws Exception {
        when(clientContext.currentClientId()).thenReturn("client-2");
        when(assetLookup.findAsset("client-2", TARGET))
                .thenReturn(Optional.empty());

        mockMvc.perform(get(REPORT_URL))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ASSET_NOT_FOUND"));

        verify(assetLookup).findAsset("client-2", TARGET);
        verify(assetLookup, never()).findAsset(CLIENT_ID, TARGET);
        verifyNoInteractions(reportService);
    }
}
