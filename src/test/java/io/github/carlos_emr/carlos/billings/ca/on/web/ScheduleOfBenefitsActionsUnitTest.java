/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleApplyResult;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleAppliedChange;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleChange;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleImportResult;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleValidationError;
import io.github.carlos_emr.carlos.billings.ca.on.service.FeeScheduleImportService;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Unit coverage for Schedule of Benefits action-layer request, validation, and result contracts. */
@DisplayName("Schedule of Benefits actions")
@Tag("unit")
@Tag("billing")
class ScheduleOfBenefitsActionsUnitTest {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager securityInfoManager;
    private FeeScheduleImportService feeScheduleImportService;
    private LoggedInInfo loggedInInfo;
    private Path uploadFile;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        securityInfoManager = mock(SecurityInfoManager.class);
        feeScheduleImportService = mock(FeeScheduleImportService.class);
        loggedInInfo = mock(LoggedInInfo.class);

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);

        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(true);

        // Update is POST-only; default mocks need to satisfy the gate so the
        // existing fee-application happy-path test still drives applySelected.
        request.setMethod("POST");
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (servletActionContextMock != null) servletActionContextMock.close();
        if (uploadFile != null) Files.deleteIfExists(uploadFile);
    }

    @Test
    void shouldPreviewFeeScheduleWithInjectedService_whenUpload() throws Exception {
        uploadFile = Files.createTempFile("schedule-of-benefits", ".txt");
        Files.writeString(uploadFile,
                "A001" + "20260428" + "99999999"
                        + "00000337000" + "00000000000" + "00000000000"
                        + "00000000000" + "00000000000" + "\n");
        FeeScheduleChange change = new FeeScheduleChange("A001A", null, new BigDecimal("33.70"), null,
                "prices", "20260428", "99999999", "Minor assessment", 0, true);
        when(feeScheduleImportService.preview(any(), any()))
                .thenReturn(new FeeScheduleImportResult(List.of(change), Collections.emptyList(), false));

        ScheduleOfBenefitsUploadController action =
                new ScheduleOfBenefitsUploadController(securityInfoManager, feeScheduleImportService);
        attachUpload(action);

        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
        assertThat(request.getAttribute("outcome")).isEqualTo("success");
        assertThat((List) request.getAttribute("warnings")).singleElement()
                .satisfies(warning -> {
                    @SuppressWarnings("unchecked")
                    java.util.Map<String, Object> w = (java.util.Map<String, Object>) warning;
                    assertThat(w).containsEntry("feeCode", "A001A");
                    // Round-7 C3: pin the corrected map key 'terminationDate'
                    // (was the typo 'terminactionDate'). The JSP renders
                    // ${warning.terminationDate}; a regression of the
                    // record→map symmetry would silently render empty.
                    assertThat(w).containsKey("terminationDate");
                });
        verify(feeScheduleImportService).preview(any(), any());
    }

    @Test
    void shouldApplySelectedChangesWithInjectedService_whenUpdate() throws Exception {
        request.setParameter("change", "A001A|33.70|20260428|99999999|Minor assessment");
        when(feeScheduleImportService.applySelected(any()))
                .thenReturn(new FeeScheduleApplyResult(
                        List.of(new FeeScheduleAppliedChange("A001A", new BigDecimal("33.70"))),
                        Collections.emptyList()));

        ScheduleOfBenefitsUpdateController action =
                new ScheduleOfBenefitsUpdateController(securityInfoManager, feeScheduleImportService);

        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
        assertThat((List) request.getAttribute("changes")).singleElement()
                .satisfies(change -> assertThat((java.util.Map) change).containsEntry("code", "A001A"));
        verify(feeScheduleImportService).applySelected(any());
    }

    // -- Security tier --------------------------------------------------

    @Test
    void shouldThrowSecurityExceptionOnUpload_whenAdminBillingPrivilegeMissing() {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(false);

        ScheduleOfBenefitsUploadController action =
                new ScheduleOfBenefitsUploadController(securityInfoManager, feeScheduleImportService);

        org.assertj.core.api.Assertions.assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_admin.billing");
    }

    @Test
    void shouldThrowSecurityExceptionOnUpdate_whenAdminBillingPrivilegeMissing() {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(false);

        ScheduleOfBenefitsUpdateController action =
                new ScheduleOfBenefitsUpdateController(securityInfoManager, feeScheduleImportService);

        org.assertj.core.api.Assertions.assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_admin.billing");
    }

    @Test
    void shouldRecordValidationExceptionOutcome_whenImportServiceThrows() throws Exception {
        // The action's broad catch-all must surface as outcome=exception so
        // the JSP renders the error banner. Pin the contract because a
        // future refactor that changes the catch label or removes the
        // attribute would silently render a misleading "success" page.
        uploadFile = Files.createTempFile("schedule-of-benefits-bad", ".txt");
        Files.writeString(uploadFile, "garbage");
        when(feeScheduleImportService.preview(any(), any()))
                .thenThrow(new RuntimeException("boom"));

        ScheduleOfBenefitsUploadController action =
                new ScheduleOfBenefitsUploadController(securityInfoManager, feeScheduleImportService);
        attachUpload(action);

        assertThat(action.execute()).isEqualTo("exception");

        assertThat(request.getAttribute("outcome")).isEqualTo("exception");
    }

    @Test
    void shouldReturnExceptionAndClearForceUpdate_whenPreviewThrowsAfterForceUpdateRequested() throws Exception {
        uploadFile = Files.createTempFile("schedule-of-benefits-force-bad", ".txt");
        Files.writeString(uploadFile, "garbage");
        request.setParameter("forceUpdate", "on");
        when(feeScheduleImportService.preview(any(), any()))
                .thenThrow(new RuntimeException("boom"));

        ScheduleOfBenefitsUploadController action =
                new ScheduleOfBenefitsUploadController(securityInfoManager, feeScheduleImportService);
        attachUpload(action);

        assertThat(action.execute()).isEqualTo("exception");
        assertThat(request.getAttribute("outcome")).isEqualTo("exception");
        assertThat(request.getAttribute("forceUpdate")).isEqualTo(false);
    }

    @Test
    void shouldReturnException_whenPreviewFindsValidationErrors() throws Exception {
        uploadFile = Files.createTempFile("schedule-of-benefits-errors", ".txt");
        Files.writeString(uploadFile, "bad");
        when(feeScheduleImportService.preview(any(), any()))
                .thenReturn(new FeeScheduleImportResult(
                        Collections.emptyList(),
                        List.of(new FeeScheduleValidationError(
                                1, "bad", "serviceCode", "Invalid fee schedule line")),
                        false));

        ScheduleOfBenefitsUploadController action =
                new ScheduleOfBenefitsUploadController(securityInfoManager, feeScheduleImportService);
        attachUpload(action);

        assertThat(action.execute()).isEqualTo("exception");
        assertThat(request.getAttribute("outcome")).isEqualTo("exception");
    }

    @Test
    void shouldNameTheUnreadableLine_whenTheFileHasABadTerminationDate() throws Exception {
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        writeGoodAndBadLines();
        request.setParameter("showNewCodes", "on");

        ScheduleOfBenefitsUploadController action =
                new ScheduleOfBenefitsUploadController(securityInfoManager, new FeeScheduleImportService(billingServiceDao));
        attachUpload(action);

        assertThat(action.execute()).isEqualTo("exception");
        assertThat(request.getAttribute("outcome")).isEqualTo("exception");
        assertThat(request.getAttribute("previewLineErrors")).isEqualTo(List.of(
                Map.of("line", "2", "reason", "The termination date 20261301 is not a yyyyMMdd date")));
    }

    @Test
    void shouldApplyNothing_whenForceUpdateMeetsAnUnreadableLine() throws Exception {
        // Force update forwards straight to the apply step; a file with an unreadable line must
        // not be applied without it while the page says nothing.
        BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
        writeGoodAndBadLines();
        request.setParameter("forceUpdate", "on");

        ScheduleOfBenefitsUploadController action =
                new ScheduleOfBenefitsUploadController(securityInfoManager, new FeeScheduleImportService(billingServiceDao));
        attachUpload(action);

        assertThat(action.execute()).isEqualTo("exception");
        assertThat(request.getAttribute("forceUpdate")).isEqualTo(false);
        assertThat(request.getAttribute("outcome")).isEqualTo("exception");
        assertThat(request.getAttribute("previewLineErrors")).isEqualTo(List.of(
                Map.of("line", "2", "reason", "The termination date 20261301 is not a yyyyMMdd date")));
        verify(billingServiceDao, never()).persist(any());
        verify(billingServiceDao, never()).merge(any());
    }

    @Test
    void shouldForwardForceUpdate_whenTheFileHasNoUnreadableLine() throws Exception {
        uploadFile = Files.createTempFile("schedule-of-benefits-force", ".txt");
        Files.writeString(uploadFile, "ok");
        request.setParameter("forceUpdate", "on");
        when(feeScheduleImportService.preview(any(), any()))
                .thenReturn(new FeeScheduleImportResult(Collections.emptyList(), Collections.emptyList(), true));

        ScheduleOfBenefitsUploadController action =
                new ScheduleOfBenefitsUploadController(securityInfoManager, feeScheduleImportService);
        attachUpload(action);

        assertThat(action.execute()).isEqualTo("forceUpdate");
        assertThat(request.getAttribute("forceUpdate")).isEqualTo(true);
        assertThat(request.getAttribute("previewLineErrors")).isEqualTo(List.of());
    }

    @Test
    void shouldGiveLineNumbersAsText_whenThePreviewNamesLines() {
        List<Map<String, String>> views = ScheduleOfBenefitsUploadController.lineErrorViews(List.of(
                new FeeScheduleValidationError(0, "", "stream", "file could not be read"),
                new FeeScheduleValidationError(1186, "raw", "line", "bad fee"),
                new FeeScheduleValidationError(5, "raw", "line", null)));

        // The unreadable-file error has no line and stays with the generic banner; numbers are
        // text so fmt:param never shows "1,186".
        assertThat(views).containsExactly(
                Map.of("line", "1186", "reason", "bad fee"),
                Map.of("line", "5", "reason", ""));
    }

    @Test
    void shouldRouteUploadGetToView_whenLegacyUrlIsOpened() throws Exception {
        request.setMethod("GET");

        ScheduleOfBenefitsUploadController action =
                new ScheduleOfBenefitsUploadController(securityInfoManager, feeScheduleImportService);

        assertThat(action.execute()).isEqualTo("view");
        verify(feeScheduleImportService, org.mockito.Mockito.never()).preview(any(), any());
    }

    @Test
    void shouldReturn405WithAllowHeaderOnUpdate_whenGet() throws Exception {
        request.setMethod("GET");
        request.setParameter("change", "A001A|33.70|20260428|99999999|Minor assessment");

        ScheduleOfBenefitsUpdateController action =
                new ScheduleOfBenefitsUpdateController(securityInfoManager, feeScheduleImportService);

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(jakarta.servlet.http.HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verify(feeScheduleImportService, org.mockito.Mockito.never()).applySelected(any());
        verify(feeScheduleImportService, org.mockito.Mockito.never()).applyAll(any());
    }

    @Test
    void shouldApplyAllTypedFeeScheduleChanges_whenForceUpdateRequested() throws Exception {
        FeeScheduleChange change = new FeeScheduleChange("A001A", null, new BigDecimal("33.70"), null,
                "prices", "20260428", "99999999", "Minor assessment", 0, true);
        request.setParameter("forceUpdate", "true");
        request.setAttribute("feeScheduleChanges", List.of(change));
        when(feeScheduleImportService.applyAll(any()))
                .thenReturn(new FeeScheduleApplyResult(
                        List.of(new FeeScheduleAppliedChange("A001A", new BigDecimal("33.70"))),
                        Collections.emptyList()));

        ScheduleOfBenefitsUpdateController action =
                new ScheduleOfBenefitsUpdateController(securityInfoManager, feeScheduleImportService);

        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
        assertThat((List) request.getAttribute("changes")).singleElement()
                .satisfies(applied -> assertThat((java.util.Map) applied).containsEntry("code", "A001A"));
        verify(feeScheduleImportService).applyAll(List.of(change));
        verify(feeScheduleImportService, org.mockito.Mockito.never()).applySelected(any());
    }

    @Test
    void shouldRejectMalformedSelectedChange_withoutApplyingAnySelections() throws Exception {
        request.setParameter("change",
                "not-a-valid-submitted-value",
                "A001A|33.70|20260428|99999999|Minor assessment");

        ScheduleOfBenefitsUpdateController action =
                new ScheduleOfBenefitsUpdateController(securityInfoManager, feeScheduleImportService);

        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
        assertThat(request.getAttribute("changes")).isEqualTo(List.of());
        assertThat(request.getAttribute("validationErrors"))
                .isEqualTo(List.of("Invalid selected fee schedule change at row 1"));
        verify(feeScheduleImportService, org.mockito.Mockito.never()).applySelected(any());
    }

    @Test
    void shouldNotCallApplyService_whenNoChangesSubmitted() throws Exception {
        ScheduleOfBenefitsUpdateController action =
                new ScheduleOfBenefitsUpdateController(securityInfoManager, feeScheduleImportService);

        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
        verify(feeScheduleImportService, org.mockito.Mockito.never()).applySelected(any());
        verify(feeScheduleImportService, org.mockito.Mockito.never()).applyAll(any());
    }

    /** Line 1 is a readable new code; line 2 ends on a date with month 13. */
    private void writeGoodAndBadLines() throws java.io.IOException {
        uploadFile = Files.createTempFile("schedule-of-benefits-bad-date", ".txt");
        Files.writeString(uploadFile,
                "A001" + "20260428" + "99999999" + "00000337000" + "00000000000" + "00000000000"
                        + "00000000000" + "00000000000" + "\n"
                        + "A002" + "20260428" + "20261301" + "00000337000" + "00000000000" + "00000000000"
                        + "00000000000" + "00000000000" + "\n");
    }

    private void attachUpload(ScheduleOfBenefitsUploadController action) {
        UploadedFile file = mock(UploadedFile.class);
        when(file.isFile()).thenReturn(true);
        when(file.getContent()).thenReturn(uploadFile.toFile());
        when(file.getAbsolutePath()).thenReturn(uploadFile.toString());
        when(file.getOriginalName()).thenReturn(uploadFile.getFileName().toString());
        when(file.getInputName()).thenReturn("importFile");
        action.withUploadedFiles(List.of(file));
    }
}
