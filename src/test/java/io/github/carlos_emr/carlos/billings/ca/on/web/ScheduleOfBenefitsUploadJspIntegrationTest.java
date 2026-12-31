/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleAppliedChange;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleApplyResult;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleChange;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleImportRequest;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleImportResult;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleSelectedChange;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleValidationError;
import io.github.carlos_emr.carlos.billings.ca.on.service.FeeScheduleImportService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;

import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The upload of the OHIP fee schedule from the posted file to the drawn page. */
@Tag("integration")
@Tag("billing")
class ScheduleOfBenefitsUploadJspIntegrationTest {
    private static final String UPLOAD = "/billing/CA/ON/benefitScheduleUpload";
    private static final String CHANGE = "/billing/CA/ON/benefitScheduleChange";
    private static final FeeScheduleApplyResult APPLIED = new FeeScheduleApplyResult(
            List.of(new FeeScheduleAppliedChange("A001A", new BigDecimal("33.70"))), List.of());
    private static final FeeScheduleImportService IMPORT = mock(FeeScheduleImportService.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .controller(ScheduleOfBenefitsUploadController.class,
                        () -> new ScheduleOfBenefitsUploadController(IMPORT))
                .grantRole("admin", "x", security)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void forgetEarlierImports() {
        reset(IMPORT);
    }

    private static void signIn(HttpServletRequest request) {
        LoggedInInfo login = new LoggedInInfo();
        login.setLoggedInProvider(new Provider("999998"));
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        request.getSession().setAttribute("userrole", "admin");
        request.getSession().setAttribute("user", "999998");
    }

    @Test
    void shouldShowTheFormAlone_onTheFirstVisit() throws Exception {
        Document page = server.open("/billing/CA/ON/ViewBenefitScheduleUpload")
                .render(ScheduleOfBenefitsUploadJspIntegrationTest::signIn).assertOk().document();

        assertThat(page.select("form input[type=file][name=importFile]")).hasSize(1);
        assertThat(page.select(".alert")).isEmpty();
    }

    /** The controller never runs for such a file, so only the page can tell the user. */
    @Test
    void shouldNameTheRefusedFile_aboveTheForm() throws Exception {
        Document page = server.open(UPLOAD).file("importFile", "FAKE <b>fees</b>.txt", "text/plain", "")
                .render(ScheduleOfBenefitsUploadJspIntegrationTest::signIn).assertOk().document();

        assertThat(page.select(".alert-danger ul.errorMessage li").eachText())
                .containsExactly("The file \"FAKE <b>fees</b>.txt\" is empty.");
        assertThat(page.select(".alert")).hasSize(1);
        assertThat(page.select("form input[type=file][name=importFile]")).hasSize(1);
        verifyNoInteractions(IMPORT);
    }

    @Test
    void shouldNameTheUnreadableLines_whenTheFileReachedTheImport() throws Exception {
        AtomicReference<String> content = new AtomicReference<>();
        AtomicReference<FeeScheduleImportRequest> choices = new AtomicReference<>();
        when(IMPORT.preview(any(), any())).thenAnswer(call -> {
            content.set(new String(call.<InputStream>getArgument(0).readAllBytes(), StandardCharsets.UTF_8));
            choices.set(call.getArgument(1));
            return new FeeScheduleImportResult(List.of(),
                    List.of(new FeeScheduleValidationError(1186, "FAKE line", "fee", "FAKE reason <1>")), true);
        });

        Document page = server.open(UPLOAD)
                .parameter("showChangedCodes", "on").parameter("forceUpdate", "on")
                .file("importFile", "FAKE.txt", "text/plain", "FAKE fees")
                .render(ScheduleOfBenefitsUploadJspIntegrationTest::signIn).assertOk().document();

        assertThat(content.get()).isEqualTo("FAKE fees");
        assertThat(choices.get().addChangedCodes()).isTrue();
        assertThat(choices.get().addNewCodes()).isFalse();
        assertThat(page.select(".alert-danger li").eachText())
                .containsExactly("Line 1186 of the file could not be read: FAKE reason <1>");
        assertThat(page.select(".alert-danger").text())
                .startsWith("There was a problem uploading this SOB file")
                .endsWith("No fees were changed. Correct these lines in the file and upload it again.");
        assertThat(page.select("ul.errorMessage")).isEmpty();
    }

    @Test
    void shouldLeadABookmarkToTheForm_whenItNamesTheAddressOfTheUpload() throws Exception {
        var answer = server.open(UPLOAD).render(ScheduleOfBenefitsUploadJspIntegrationTest::signIn);

        assertThat(answer.status()).isEqualTo(302);
        assertThat(answer.header("Location").orElseThrow()).endsWith("/billing/CA/ON/ViewBenefitScheduleUpload");
    }

    @Test
    void shouldOfferEachChangeForReview_andTakeTheTickedOnes() throws Exception {
        when(IMPORT.preview(any(), any())).thenReturn(new FeeScheduleImportResult(List.of(new FeeScheduleChange("A001A",
                new BigDecimal("30.00"), new BigDecimal("33.70"), new BigDecimal("3.70"), "FAKE prices", "20260428",
                "99999999", "FAKE, minor <b>assessment</b>", 1, false)), List.of(), false));

        Document review = server.open(UPLOAD).parameter("showChangedCodes", "on")
                .file("importFile", "FAKE.txt", "text/plain", "FAKE fees")
                .render(ScheduleOfBenefitsUploadJspIntegrationTest::signIn).assertOk().document();

        assertThat(review.select(".alert-success")).hasSize(1);
        assertThat(review.select("form input[type=file]")).isEmpty();
        assertThat(review.select("#sbForm").attr("action")).endsWith("/billing/CA/ON/benefitScheduleChange");
        String ticked = review.select("#sbForm input[name=change]").attr("value");
        assertThat(ticked).isEqualTo("A001A|33.70|20260428|99999999|FAKE, minor <b>assessment</b>");

        when(IMPORT.applySelected(any())).thenReturn(APPLIED);
        Document result = server.open(CHANGE).post().parameter("change", ticked)
                .render(ScheduleOfBenefitsUploadJspIntegrationTest::signIn).assertOk().document();

        verify(IMPORT).applySelected(List.of(new FeeScheduleSelectedChange("A001A", new BigDecimal("33.70"), "20260428",
                "99999999", "FAKE, minor <b>assessment</b>")));
        assertThat(result.select("ul > li").text()).startsWith("A001A").contains("33.70");
        assertThat(result.select("form input[type=file][name=importFile]")).hasSize(1);
    }

    @Test
    void shouldShowTheChangedFees_ofAForcedUpdate() throws Exception {
        when(IMPORT.preview(any(), any())).thenReturn(new FeeScheduleImportResult(List.of(), List.of(), true));
        when(IMPORT.applyAll(any())).thenReturn(APPLIED);

        Document page = server.open(UPLOAD).parameter("forceUpdate", "on")
                .file("importFile", "FAKE.txt", "text/plain", "FAKE fees")
                .render(ScheduleOfBenefitsUploadJspIntegrationTest::signIn).assertOk().document();

        assertThat(page.select(".alert-success")).hasSize(1);
        assertThat(page.select("ul > li").text()).startsWith("A001A").contains("33.70");
        assertThat(page.select("#sbForm")).isEmpty();
        assertThat(page.select("form input[type=file][name=importFile]")).hasSize(1);
    }

    @Test
    void shouldNameARefusedChange_byItsFeeCode() throws Exception {
        Document page = server.open(CHANGE).post().parameter("change", "A765A|16.55|20250601|20261301|FAKE")
                .render(ScheduleOfBenefitsUploadJspIntegrationTest::signIn).assertOk().document();

        assertThat(page.select(".alert-danger li").text()).contains("A765A");
        verify(IMPORT, never()).applySelected(any());
    }

    /** The page asks for "12.34" in every language, also where a decimal comma is usual. */
    @ParameterizedTest
    @ValueSource(strings = {"en", "es-ES", "fr", "pl", "pt-BR"})
    void shouldTakeTheFeesAsThePageAsksForThem_inEachLanguage(String language) throws Exception {
        when(IMPORT.preview(any(), any())).thenReturn(new FeeScheduleImportResult(List.of(), List.of(), false));

        server.open(UPLOAD).header("Accept-Language", language)
                .parameter("updateAssistantFees", "on").parameter("updateAssistantFeesValue", "12.34")
                .parameter("updateAnaesthetistFees", "on").parameter("updateAnaesthetistFeesValue", "1234.5")
                .file("importFile", "FAKE.txt", "text/plain", "FAKE fees")
                .render(ScheduleOfBenefitsUploadJspIntegrationTest::signIn).assertOk();

        ArgumentCaptor<FeeScheduleImportRequest> choices = ArgumentCaptor.forClass(FeeScheduleImportRequest.class);
        verify(IMPORT).preview(any(), choices.capture());
        assertThat(choices.getValue().updateAssistantFeesValue()).isEqualByComparingTo("12.34");
        assertThat(choices.getValue().updateAnaesthetistFeesValue()).isEqualByComparingTo("1234.5");
    }
}
