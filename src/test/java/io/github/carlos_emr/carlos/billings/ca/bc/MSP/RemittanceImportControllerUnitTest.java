/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.MultiReadHttpServletRequest;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.app.mvc.upload.PostedForm;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanC12Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanRemittanceLocks;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS00Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS23Dao;
import io.github.carlos_emr.carlos.billings.ca.bc.adjust.BillStatusViewModel;
import io.github.carlos_emr.carlos.billings.ca.bc.adjust.BillStatusViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.RemittanceViewModel.ReconcileReportListView;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.RemittanceViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanReportFileService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;
import jakarta.servlet.http.HttpServletRequest;

@DisplayName("RemittanceImportController")
@Tag("unit")
@Tag("billing")
class RemittanceImportControllerUnitTest {

    private static final String ADDRESS = "/billing/CA/BC/TeleplanReportUpload";
    private static final String NAME = "FAKE-teleplan.txt";

    @TempDir private Path documents;

    private ClinicSettings settings;
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final TeleplanRemittanceImportService remittances = mock(TeleplanRemittanceImportService.class);
    private final RemittanceViewModelAssembler remittanceViews = mock(RemittanceViewModelAssembler.class);
    private final BillStatusViewModelAssembler billStatusViews = mock(BillStatusViewModelAssembler.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, RemittanceImportController.class,
            () -> new RemittanceImportController(new TeleplanReportFileService(), remittances, remittanceViews, billStatusViews));

    @BeforeEach
    void administersBilling() {
        settings = new ClinicSettings().set("billregion", "BC").set("DOCUMENT_DIR", documents.toString());
        when(rights.hasPrivilege(any(), eq("_admin.billing"), eq("w"), isNull())).thenReturn(true);
        when(remittanceViews.reconcileReports()).thenReturn(new ReconcileReportListView(java.util.List.of()));
        when(billStatusViews.assemble(any(), any())).thenReturn(mock(BillStatusViewModel.class));
    }

    @AfterEach
    void tearDown() {
        pages.close();
        settings.close();
    }

    private HttpServletRequest form(byte[]... parts) throws Exception {
        MockHttpServletRequest posted = PostedForm.request(parts);
        MockHttpServletRequest signedIn = pages.signedIn("POST", ADDRESS);
        posted.setRequestURI(signedIn.getRequestURI());
        posted.setContextPath(signedIn.getContextPath());
        posted.setServletPath(signedIn.getServletPath());
        posted.setSession(signedIn.getSession());
        return new MultiReadHttpServletRequest(posted);
    }

    private static byte[] report(String name, String content) {
        return PostedForm.file("file1", name, "text/plain", content);
    }

    @ParameterizedTest
    @CsvSource({"false, viewReconcileReports", "true, billStatus"})
    void shouldStoreAndImportTheFile_andShowWhereToLook(boolean refusedClaims, String page) throws Exception {
        when(remittances.importFile(NAME)).thenReturn(refusedClaims);

        MockHttpServletResponse response = pages.send(form(report(NAME, "FAKE report")));

        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/BC/" + page + ".jsp");
        assertThat(documents.resolve(NAME)).hasContent("FAKE report");
    }

    /** The page that asks Teleplan leaves the file that it got; nobody else can name one. */
    @Test
    void shouldImportTheFetchedFile_onlyFromTheAttribute() throws Exception {
        MockHttpServletRequest fetched = pages.signedIn("POST", "/billing/CA/BC/ProcessRemittance");
        fetched.setAttribute("filename", NAME);
        assertThat(pages.send(fetched).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/BC/viewReconcileReports.jsp");
        verify(remittances).importFile(NAME);

        MockHttpServletRequest named = pages.signedIn("POST", "/billing/CA/BC/ProcessRemittance");
        named.addParameter("filename", NAME);
        assertThat(pages.send(named).getStatus()).isEqualTo(400);
        assertThat(pages.send(pages.signedIn("GET", "/billing/CA/BC/ProcessRemittance")).getStatus()).isEqualTo(405);
        verifyNoMoreInteractions(remittances);
    }

    static Stream<Arguments> refusals() {
        return Stream.of(
                arguments(new TeleplanRemittanceFields.IncompleteSplitException(), "teleplanSplit", "Review the split summaries"),
                arguments(new TeleplanS23Dao.DuplicateAdjustmentException(), "teleplanAdjustment", "An adjustment is already recorded"),
                arguments(new TeleplanS00Dao.DuplicateDetailException(), "teleplanPayment", "A payment detail is already recorded"),
                arguments(new TeleplanRemittanceLocks.BusyException(), "teleplanBusy", "Do not retry posted payments"),
                arguments(new TeleplanC12Dao.UnconfirmedRefusalException(), "teleplanReview", "Review the claim history"));
    }

    @ParameterizedTest
    @MethodSource("refusals")
    void shouldSayWhyNothingWasImported_andWhatToDo(RuntimeException refusal, String key, String advice) throws Exception {
        when(remittances.importFile(NAME)).thenThrow(refusal);
        HttpServletRequest request = form(report(NAME, "FAKE report"));

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getErrorMessage()).contains("No records", advice);
        assertThat(request.getAttribute("carlosRefusalKey")).isEqualTo("error.refusal." + key);
    }

    @Test
    void shouldAnswerAnError_whenTheFileCannotBeRead() throws Exception {
        when(remittances.importFile(NAME)).thenThrow(new IOException("FAKE failure"));

        assertThat(pages.send(form(report(NAME, "FAKE report"))).getStatus()).isEqualTo(500);
    }

    @Test
    void shouldKeepTheEarlierFile_whenTheNameIsTaken() throws Exception {
        Files.writeString(documents.resolve(NAME), "earlier report");
        HttpServletRequest request = form(report(NAME, "FAKE report"));

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(request.getAttribute("carlosRefusalKey")).isEqualTo("error.refusal.teleplanDuplicate");
        assertThat(documents.resolve(NAME)).hasContent("earlier report");
        verifyNoInteractions(remittances);
    }

    @Test
    void shouldStoreNothing_whenNotExactlyOneFileWasChosen() throws Exception {
        for (HttpServletRequest request : new HttpServletRequest[]{form(report("", "")),
            form(PostedForm.text("Submit", "Create Report")), form(report(NAME, "FAKE one"), report("other.txt", "FAKE two"))}) {
            assertThat(pages.send(request).getStatus()).isEqualTo(400);
            assertThat(request.getAttribute("carlosRefusalKey")).isEqualTo("error.refusal.teleplanSelection");
        }
        assertThat(documents).isEmptyDirectory();
    }

    @Test
    void shouldStoreNothing_whenTheFileCannotBeTaken() throws Exception {
        HttpServletRequest hidden = form(report(".hidden", "FAKE report"));
        assertThat(pages.send(hidden).getStatus()).isEqualTo(400);
        assertThat(hidden.getAttribute("carlosRefusalKey")).isEqualTo("error.refusal.teleplanFileName");

        assertThat(pages.send(form(report(NAME, ""))).getStatus()).as("empty").isEqualTo(400);
        assertThat(documents).isEmptyDirectory();
    }

    @Test
    void shouldLeaveNothingOfAFile_thatBreaksOff() {
        InputStream brokenOff = new InputStream() {
            private boolean begun;

            @Override
            public int read() throws IOException {
                throw new IOException("FAKE failure");
            }

            @Override
            public int read(byte[] target, int offset, int length) throws IOException {
                if (begun) return read();
                begun = true;
                target[offset] = 'x';
                return 1;
            }
        };

        var reports = new TeleplanReportFileService();
        assertThatThrownBy(() -> reports.store(NAME, brokenOff))
                .isInstanceOf(IOException.class).hasMessage("FAKE failure");
        assertThat(documents).isEmptyDirectory();
    }

    /** The general right to administer is not enough, as for the import itself. */
    @ParameterizedTest
    @CsvSource({"_admin, w", "_admin.billing, r"})
    void shouldStoreNothing_withoutTheRightToAdministerBilling(String object, String level) throws Exception {
        when(rights.hasPrivilege(any(), eq("_admin.billing"), eq("w"), isNull())).thenReturn(false);
        when(rights.hasPrivilege(any(), eq(object), eq(level), isNull())).thenReturn(true);

        MockHttpServletRequest fetched = pages.signedIn("POST", "/billing/CA/BC/ProcessRemittance");
        fetched.setAttribute("filename", NAME);

        assertThat(pages.send(form(report(NAME, "FAKE report"))).getStatus()).isEqualTo(403);
        assertThat(pages.send(fetched).getStatus()).isEqualTo(403);
        assertThat(documents).isEmptyDirectory();
        verifyNoInteractions(remittances);
    }

    @Test
    void shouldStoreNothing_forALinkOrInAnotherProvince() throws Exception {
        assertThat(pages.send(pages.signedIn("GET", ADDRESS)).getStatus()).isEqualTo(405);

        settings.set("billregion", "ON");
        assertThat(pages.send(form(report(NAME, "FAKE report"))).getStatus()).isEqualTo(404);
        assertThat(documents).isEmptyDirectory();
    }

    @Test
    void shouldSayThatItIsNotConfigured_withoutADirectory() throws Exception {
        settings.set("DOCUMENT_DIR", " ");

        assertThat(pages.send(form(report(NAME, "FAKE report"))).getStatus()).isEqualTo(503);
    }
}
