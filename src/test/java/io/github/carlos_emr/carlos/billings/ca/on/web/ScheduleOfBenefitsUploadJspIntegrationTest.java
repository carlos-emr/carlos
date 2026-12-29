/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleImportRequest;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleImportResult;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleValidationError;
import io.github.carlos_emr.carlos.billings.ca.on.service.FeeScheduleImportService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;

import java.io.InputStream;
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
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The upload of the OHIP fee schedule from the posted file to the drawn page. */
@Tag("integration")
@Tag("billing")
class ScheduleOfBenefitsUploadJspIntegrationTest {
    private static final String UPLOAD = "/billing/CA/ON/benefitScheduleUpload";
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
                        () -> new ScheduleOfBenefitsUploadController(security, IMPORT))
                .controller(ViewBenefitScheduleUploadController.class, () -> new ViewBenefitScheduleUploadController(security))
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
