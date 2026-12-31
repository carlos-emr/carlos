/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.eform;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@DisplayName("EFormAttachDocsController Tests")
@Tag("integration")
@Tag("eform")
class EFormAttachDocsControllerIntegrationTest extends CarlosWebTestBase {

    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    @Mock
    private DocumentAttachmentManager mockDocumentAttachmentManager;

    @Mock
    private EFormDataDao mockEFormDataDao;

    private EFormAttachDocsController action;
    private final EFormAttachDocsForm form = new EFormAttachDocsForm();

    @BeforeEach
    void setUp() {
        replaceSpringUtilsBean(DocumentAttachmentManager.class, mockDocumentAttachmentManager);
        replaceSpringUtilsBean(EFormDataDao.class, mockEFormDataDao);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(jakarta.servlet.http.HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("u"), isNull()))
                .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_edoc"), eq("r"), isNull()))
                .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_lab"), eq("r"), isNull()))
                .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_lab", "r", 456)).thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_hrm"), eq("r"), isNull()))
                .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("r"), isNull()))
                .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("r"), isNull()))
                .thenReturn(true);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        mockRequest.setMethod("POST");
        action = newController(EFormAttachDocsController.class);
        form.setRequestId("123");
        form.setDemoNo("456");
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
    }

    @Test
    void shouldSyncEFormsFirst_whenSavingAllAttachmentFamilies() throws Exception {
        mockRequest.addParameter("docNo", "10");
        mockRequest.addParameter("eFormNo", "11");
        mockRequest.addParameter("shownLabNo", "UNRESOLVED:77");

        action.execute(mockRequest, mockResponse, form);

        assertThat(mockResponse.getContentAsString()).isEqualTo("ok");
        var order = org.mockito.Mockito.inOrder(mockDocumentAttachmentManager);
        for (var type : new DocumentType[]{DocumentType.EFORM, DocumentType.DOC, DocumentType.LAB,
                DocumentType.HRM, DocumentType.FORM}) {
            order.verify(mockDocumentAttachmentManager).attachToEForm(
                    eq(mockLoggedInInfo), eq(type), any(), eq("999998"), eq(123), eq(456));
        }
    }

    /** Opening the saved letter asks for its role; the provider who saved it may still attach to it. */
    @ParameterizedTest
    @CsvSource({"doctor,true,111,true", "doctor,false,999998,true", "null,false,111,true", "doctor,false,111,false"})
    void shouldAttach_onlyForTheRoleOfTheLetterOrItsAuthor(String role, boolean mayReadRole, String savedBy,
            boolean attached) throws Exception {
        EFormData saved = new EFormData();
        saved.setDemographicId(456);
        saved.setRoleType(role);
        saved.setProviderNo(savedBy);
        when(mockEFormDataDao.find(123)).thenReturn(saved);
        when(mockEFormDataDao.find((Object) 123)).thenReturn(saved);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_eform.doctor", "r", null)).thenReturn(mayReadRole);
        mockRequest.addParameter("docNo", "10");

        if (attached) {
            action.execute(mockRequest, mockResponse, form);
            assertThat(mockResponse.getContentAsString()).isEqualTo("ok");
        } else {
            assertThatThrownBy(() -> action.execute(mockRequest, mockResponse, form)).isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_eform.doctor)");
            verifyNoInteractions(mockDocumentAttachmentManager);
        }
    }

    @Test
    void shouldPreserveHiddenLabAttachments_whenUserLacksLabRead() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_lab"), eq("r"), isNull()))
                .thenReturn(false);

        assertThat(action.execute(mockRequest, mockResponse, form)).isEqualTo(PageSupport.NONE);

        verify(mockDocumentAttachmentManager, never()).attachToEForm(any(), eq(DocumentType.LAB), any(), any(), any(), any());
        assertThat(mockResponse.getContentAsString()).isEqualTo("ok");
    }

    @Test
    void shouldPreserveHiddenLabs_whenOnlyPatientLabReadIsDenied() throws Exception {
        mockRequest.addParameter("shownLabNo", "UNRESOLVED:77");
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_lab", "r", 456)).thenReturn(false);
        mockRequest.addParameter("docNo", "10");
        action.execute(mockRequest, mockResponse, form);
        verify(mockDocumentAttachmentManager, never()).attachToEForm(any(), eq(DocumentType.LAB), any(), any(), any(), any());
        verify(mockDocumentAttachmentManager).attachToEForm(eq(mockLoggedInInfo), eq(DocumentType.DOC),
                argThat(ids -> java.util.Arrays.equals(ids, new String[]{"10"})), eq("999998"), eq(123), eq(456));
        assertThat(mockResponse.getContentAsString()).isEqualTo("ok");
    }

    @Test
    void shouldPreserveOmittedLabs_whenReadAccessIsGrantedAfterThePickerOpened() throws Exception {
        // The picker did not display the links. Both lab checks now pass at submit time.
        mockRequest.addParameter("docNo", "10");
        action.execute(mockRequest, mockResponse, form);
        verify(mockDocumentAttachmentManager, never()).attachToEForm(any(), eq(DocumentType.LAB), any(), any(), any(), any());
        verify(mockDocumentAttachmentManager).attachToEForm(eq(mockLoggedInInfo), eq(DocumentType.DOC),
                argThat(ids -> java.util.Arrays.equals(ids, new String[]{"10"})), eq("999998"), eq(123), eq(456));
        assertThat(mockResponse.getContentAsString()).isEqualTo("ok");
    }

    @Test
    void shouldClearLabs_whenAllVisibleLinksWereUncheckedAndReadIsStillGranted() throws Exception {
        mockRequest.addParameter("shownLabNo", "UNRESOLVED:77");
        action.execute(mockRequest, mockResponse, form);
        verify(mockDocumentAttachmentManager).attachToEForm(eq(mockLoggedInInfo), eq(DocumentType.LAB),
                argThat(ids -> ids.length == 0), eq("999998"), eq(123), eq(456));
    }

    @Test
    void shouldRequireReview_whenOneCheckboxWouldDetachMultipleUnresolvedLabs() throws Exception {
        mockRequest.addParameter("shownLabNo", "UNRESOLVED:77");
        org.mockito.Mockito.doThrow(new DocumentAttachmentManager.AmbiguousLabLinksException())
                .when(mockDocumentAttachmentManager)
                .attachToEForm(eq(mockLoggedInInfo), eq(DocumentType.LAB), any(), eq("999998"), eq(123), eq(456));
        assertThat(action.execute(mockRequest, mockResponse, form)).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(409);
        assertThat(mockResponse.getContentType()).isEqualTo("text/plain;charset=UTF-8");
        assertThat(mockResponse.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(mockResponse.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(mockResponse.getContentAsString()).contains("not changed", "Review").doesNotContain("77", "456");
        verify(mockDocumentAttachmentManager, never()).attachToEForm(any(), eq(DocumentType.HRM), any(), any(), any(), any());
    }

    @Test
    void shouldRejectStaleRemoval_whenAnotherUserAlreadyConfirmedTheLab() throws Exception {
        mockRequest.addParameter("shownLabNo", "UNRESOLVED:77", "HL7:22");
        mockRequest.addParameter("docNo", "10");
        org.mockito.Mockito.doThrow(new org.springframework.dao.OptimisticLockingFailureException("Stale labs"))
                .when(mockDocumentAttachmentManager)
                .requireUnchangedEFormLabs(mockLoggedInInfo, 123, 456, java.util.Set.of("UNRESOLVED:77", "HL7:22"));
        action.execute(mockRequest, mockResponse, form);
        assertThat(mockResponse.getStatus()).isEqualTo(409);
        assertThat(mockResponse.getErrorMessage()).contains("Reload");
        verify(mockDocumentAttachmentManager, never()).attachToEForm(any(), eq(DocumentType.LAB), any(), any(), any(), any());
        verify(mockDocumentAttachmentManager, never()).attachToEForm(any(), eq(DocumentType.HRM), any(), any(), any(), any());
    }

    @Test
    void shouldAllowClearingVisibleFormAttachments_whenUserCanReadForms() throws Exception {
        String result = action.execute(mockRequest, mockResponse, form);

        assertThat(result).isEqualTo(PageSupport.NONE);
        verify(mockDocumentAttachmentManager, never()).getEFormAttachments(mockLoggedInInfo, 123, DocumentType.FORM, 456);
        verify(mockDocumentAttachmentManager).attachToEForm(
                eq(mockLoggedInInfo),
                eq(DocumentType.FORM),
                argThat(values -> values != null && values.length == 0),
                eq("999998"),
                eq(123),
                eq(456));
    }

    @Test
    void shouldPreserveHiddenFormAttachments_whenUserLacksFormRead() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("r"), isNull()))
                .thenReturn(false);

        assertThat(action.execute(mockRequest, mockResponse, form)).isEqualTo(PageSupport.NONE);

        verify(mockDocumentAttachmentManager, never()).attachToEForm(any(), eq(DocumentType.FORM), any(), any(), any(), any());
        assertThat(mockResponse.getContentAsString()).isEqualTo("ok");
    }

    @Test
    void shouldIgnoreRequestProviderNo_whenWritingAttachments() throws Exception {
        form.setProviderNo("attacker-provider");

        String result = action.execute(mockRequest, mockResponse, form);

        assertThat(result).isEqualTo(PageSupport.NONE);
        verify(mockDocumentAttachmentManager).attachToEForm(
                eq(mockLoggedInInfo),
                eq(DocumentType.DOC),
                argThat(values -> values != null && values.length == 0),
                eq("999998"),
                eq(123),
                eq(456));
    }

    @Test
    void shouldNormalizeAndFilterLegacyDocSelections_whenWritingAttachments() throws Exception {
        form.setAttachedDocs(new String[]{"D10", "11", "Dbad", "L22", ""});

        String result = action.execute(mockRequest, mockResponse, form);

        assertThat(result).isEqualTo(PageSupport.NONE);
        verify(mockDocumentAttachmentManager).attachToEForm(
                eq(mockLoggedInInfo),
                eq(DocumentType.DOC),
                argThat(values -> values != null && values.length == 2
                        && values[0].equals("10")
                        && values[1].equals("11")),
                eq("999998"),
                eq(123),
                eq(456));
    }
    @Test
    void shouldRejectMalformedLabBeforeSavingDocuments_whenSubmittedSelectionIsInvalid() throws Exception {
        mockRequest.addParameter("docNo", "10");
        mockRequest.addParameter("labNo", "HL7:0");
        action.execute(mockRequest, mockResponse, form);
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        org.mockito.Mockito.verifyNoInteractions(mockDocumentAttachmentManager);
    }

    @Test
    void shouldKeepBothSources_whenLabNumbersOverlap() throws Exception {
        mockRequest.addParameter("labNo", "HL7:22", "MDS:22");
        action.execute(mockRequest, mockResponse, form);
        verify(mockDocumentAttachmentManager).requireUnchangedEFormLabs(mockLoggedInInfo, 123, 456, java.util.Set.of());
        verify(mockDocumentAttachmentManager).attachToEForm(eq(mockLoggedInInfo), eq(DocumentType.LAB),
                argThat(ids -> java.util.Arrays.equals(ids, new String[]{"HL7:22", "MDS:22"})),
                eq("999998"), eq(123), eq(456));
        assertThat(mockResponse.getContentAsString()).isEqualTo("ok");
    }

    @Test
    void shouldRejectGetBeforeWrites_whenRouteIsInvokedWithoutPost() throws Exception {
        mockRequest.setMethod("GET");
        DeclaredMethods.refuse(action, "execute", mockRequest, mockResponse);
        assertThat(mockResponse.getStatus()).isEqualTo(405);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
        org.mockito.Mockito.verifyNoInteractions(mockDocumentAttachmentManager);
    }
}
