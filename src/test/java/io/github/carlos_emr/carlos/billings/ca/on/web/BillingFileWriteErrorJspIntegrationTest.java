/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.nio.file.Path;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import io.github.carlos_emr.carlos.billings.ca.on.assembler.GstReportViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingDataLoadException;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFileWriteException;
import io.github.carlos_emr.carlos.billings.ca.service.GstSettingsService;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

/**
 * What {@code billingFileWriteError.jsp} says when the GST report fails and the reason stands inside another
 * exception. Someone who only read a report must not be told that a claim file failed, and somebody whose claim
 * file failed must be. FAKE data only.
 *
 * @since 2026-12-29
 */
@Tag("integration")
@Tag("billing")
@DisplayName("Page of a failed billing report or claim file")
class BillingFileWriteErrorJspIntegrationTest {

    private static final GstReportViewModelAssembler REPORT = mock(GstReportViewModelAssembler.class);
    private static final String CLAIM_FILE = "OHIP claim file generation failed";
    private static final String DATA = "Billing data could not be loaded";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void start() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), nullable(String.class))).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .controller(GstController.class, () -> new GstController(REPORT, mock(GstSettingsService.class)))
                .controller(OntarioBillingFailures.class, OntarioBillingFailures::new)
                .jsp("/WEB-INF/jsp/billing/CA/ON/billingFileWriteError.jsp")
                .grantRole("doctor", "x", security)
                .start();
    }

    @AfterAll
    static void stop() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @ParameterizedTest
    @EnumSource(BillingDataLoadException.Phase.class)
    @DisplayName("should tell data for a report from data for a claim file, and name the step that failed")
    void shouldSayWhatFailed_forEachStep(BillingDataLoadException.Phase phase) throws Exception {
        var failure = new BillingDataLoadException("FAKE-Patient", phase, null);

        Document page = reportThatFails(failure);

        assertThat(page.select(".alert-heading").eachText())
                .containsExactly(failure.duringClaimFileGeneration() ? CLAIM_FILE : DATA);
        assertThat(page.select(".alert").text()).contains("Phase: " + phase.name()).doesNotContain("FAKE-Patient");
        assertThat(page.text().contains("The claim batch was not submitted"))
                .isEqualTo(failure.duringClaimFileGeneration());
    }

    @Test
    @DisplayName("should give the reason why a claim file could not be written")
    void shouldGiveTheReason_whenAClaimFileCouldNotBeWritten() throws Exception {
        var reason = BillingFileWriteException.Reason.OUTPUT_FOLDER_UNAVAILABLE;

        Document page = reportThatFails(BillingFileWriteException.forReason(reason, null));

        assertThat(page.select(".alert-heading").eachText()).containsExactly(CLAIM_FILE);
        assertThat(page.select(".alert").text()).contains(reason.publicMessage()).doesNotContain("Phase:");
    }

    private static Document reportThatFails(RuntimeException reason) throws Exception {
        reset(REPORT);
        when(REPORT.assemble(any(), any())).thenThrow(new RuntimeException("FAKE-Patient", reason));
        return server.open("/admin/GstReport").header("Accept-Language", "en-CA").render(request -> {
            LoggedInInfo login = new LoggedInInfo();
            login.setLoggedInProvider(new Provider("999998"));
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
        }).assertOk().document();
    }
}
