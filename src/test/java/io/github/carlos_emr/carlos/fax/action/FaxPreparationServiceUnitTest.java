/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.fax.action;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApprovalService;
import io.github.carlos_emr.carlos.eform.util.EFormRenderCompletenessReport;
import io.github.carlos_emr.carlos.managers.EformDataManager.EformPdfRender;
import io.github.carlos_emr.carlos.managers.FaxManager.TransactionType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for patient-access checks and staged-file cleanup in {@link FaxPreparationService}.
 *
 * @since 2026-12-31
 */
@Tag("unit")
@Tag("fax")
class FaxPreparationServiceUnitTest {

    private static final int EFORM_ID = 42;
    private static final int PATIENT_ID = 123;

    private SecurityInfoManager rights;
    private FaxSourceService sources;
    private EFormDataDao eforms;
    private DocumentAttachmentManager attachments;
    private EFormRenderApprovalService approvals;
    private LoggedInInfo user;
    private HttpServletRequest request;
    private HttpServletResponse response;
    private FaxPreparationService service;

    @BeforeEach
    void setUp() {
        rights = mock(SecurityInfoManager.class);
        sources = mock(FaxSourceService.class);
        eforms = mock(EFormDataDao.class);
        attachments = mock(DocumentAttachmentManager.class);
        approvals = mock(EFormRenderApprovalService.class);
        user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        request = mock(HttpServletRequest.class);
        response = new MockHttpServletResponse();
        service = new FaxPreparationService(rights, sources, eforms, attachments, approvals);

        EFormData eform = new EFormData();
        eform.setDemographicId(PATIENT_ID);
        when(eforms.find(EFORM_ID)).thenReturn(eform);
        when(rights.hasPrivilege(user, "_eform", SecurityInfoManager.READ, String.valueOf(PATIENT_ID)))
                .thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(user, PATIENT_ID)).thenReturn(true);
    }

    @Test
    void shouldRefuseAndCancelPreview_whenPatientRecordAccessIsDenied() {
        when(rights.isAllowedAccessToPatientRecord(user, PATIENT_ID)).thenReturn(false);
        FaxPreparationForm form = new FaxPreparationForm(
                TransactionType.EFORM, EFORM_ID, PATIENT_ID, null, null, null, "approval-token");

        assertThatThrownBy(() -> service.prepare(user, form, request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessage("Unauthorized access to patient record");

        verify(approvals).cancelStagedFaxPreview(request, user, EFORM_ID, String.valueOf(PATIENT_ID), "approval-token");
        verifyNoInteractions(attachments);
    }

    @Test
    void shouldDiscardStagedDocument_whenSessionClaimIssuanceFails() throws Exception {
        Path tempRoot = Path.of(System.getProperty("java.io.tmpdir"), "carlos-temp");
        Files.createDirectories(tempRoot);
        Path staged = Files.createTempFile(tempRoot, "fax-doc-ready-fail-", ".pdf");
        try {
            when(sources.stageDocument(user, 77, PATIENT_ID))
                    .thenReturn(new FaxSourceService.StagedDocument(staged, PATIENT_ID));
            when(request.getSession()).thenThrow(new IllegalStateException("session invalidated"));
            FaxPreparationForm form = new FaxPreparationForm(
                    TransactionType.DOCUMENT, 77, PATIENT_ID, null, null, null, null);

            assertThatThrownBy(() -> service.prepare(user, form, request, response))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("session invalidated");
            assertThat(Files.exists(staged)).isFalse();
        } finally {
            Files.deleteIfExists(staged);
        }
    }

    @Test
    void shouldDiscardRenderedEForm_whenSessionClaimIssuanceFails() throws Exception {
        Path tempRoot = Path.of(System.getProperty("java.io.tmpdir"), "carlos-temp");
        Files.createDirectories(tempRoot);
        Path staged = Files.createTempFile(tempRoot, "fax-eform-ready-fail-", ".pdf");
        try {
            EFormRenderCompletenessReport complete =
                    new EFormRenderCompletenessReport(0, 0, 0, 0, false, false, false, false);
            when(attachments.stageEFormPacketForFaxPreview(eq(request), eq(response), any()))
                    .thenReturn(new EformPdfRender(staged, complete, Map.of()));
            when(request.getSession()).thenThrow(new IllegalStateException("session invalidated"));
            FaxPreparationForm form = new FaxPreparationForm(
                    TransactionType.EFORM, EFORM_ID, PATIENT_ID, null, null, null, null);

            assertThatThrownBy(() -> service.prepare(user, form, request, response))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("session invalidated");
            assertThat(Files.exists(staged)).isFalse();
        } finally {
            Files.deleteIfExists(staged);
        }
    }
}
