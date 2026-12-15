/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.webserv.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.OutboundEmailArchiveDao;
import io.github.carlos_emr.carlos.commn.model.ConsultDocs;
import io.github.carlos_emr.carlos.commn.model.ConsultResponseDoc;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.ConsultationResponse;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.DocumentManager;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.webserv.rest.conversion.ConsultationRequestConverter;
import io.github.carlos_emr.carlos.webserv.rest.to.model.ConsultationAttachmentTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.ConsultationRequestTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.ConsultationResponseTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DocumentTo1;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Regression tests for consultation REST attachment error handling.
 *
 * @since 2026-05-26
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ConsultationWebService regression tests")
@Tag("unit")
@Tag("rest")
@Tag("regression")
class ConsultationWebServiceRegressionTest extends io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase {

    private static final Integer DEMOGRAPHIC_NO = 123;
    private static final String PROVIDER_NO = "999998";
    private static final byte[] FILE_CONTENTS = "document body".getBytes(StandardCharsets.UTF_8);

    @Mock
    private DocumentManager documentManager;

    @Mock
    private ConsultationManager consultationManager;

    @Mock
    private LoggedInInfo loggedInInfo;

    @Mock
    private OutboundEmailArchiveDao outboundEmailArchiveDao;

    @Mock
    private ConsultationRequestConverter requestConverter;

    @Mock
    private AttachmentOwnershipService attachmentOwnershipService;

    @Mock
    private DemographicManager demographicManager;

    @Mock
    private SecurityInfoManager securityInfoManager;

    @Mock
    private io.github.carlos_emr.carlos.commn.dao.DemographicDao demographicDao;

    @Mock
    private io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao routing;

    @Mock
    private io.github.carlos_emr.carlos.managers.SecurityInfoManager attachmentSecurity;
    @Mock
    private io.github.carlos_emr.carlos.commn.dao.DocumentDao attachmentDocuments;
    @Mock
    private io.github.carlos_emr.carlos.commn.dao.EFormDataDao attachmentEforms;
    @Mock
    private io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao attachmentHrms;
    @Mock
    private io.github.carlos_emr.carlos.managers.FormsManager attachmentForms;
    @Mock
    private io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao requestDao;
    @Mock
    private io.github.carlos_emr.carlos.commn.dao.ConsultResponseDao responseDao;

    private ConsultationWebService service;

    @BeforeEach
    void setUp() {
        service = new ConsultationWebService() {
            @Override
            protected LoggedInInfo getLoggedInInfo() {
                return loggedInInfo;
            }
        };
        ReflectionTestUtils.setField(service, "attachmentSelectionAccess",
                new io.github.carlos_emr.carlos.documentManager.AttachmentSelectionAccess(
                        attachmentSecurity, attachmentDocuments, attachmentEforms, attachmentHrms, attachmentForms));
        ReflectionTestUtils.setField(service, "consultationRequestDao", requestDao);
        ReflectionTestUtils.setField(service, "consultationResponseDao", responseDao);
        org.mockito.Mockito.lenient().when(attachmentSecurity.hasPrivilege(eq(loggedInInfo), any(), eq("r"), eq("123"))).thenReturn(true);
        org.mockito.Mockito.lenient().when(requestDao.lockForAttachmentSync(456)).thenReturn(storedRequest());
        org.mockito.Mockito.lenient().when(responseDao.lockForAttachmentSync(456)).thenReturn(storedResponse());
        ReflectionTestUtils.setField(service, "patientLabRoutingDao", routing);
        ReflectionTestUtils.setField(service, "documentManager", documentManager);
        ReflectionTestUtils.setField(service, "consultationManager", consultationManager);
        ReflectionTestUtils.setField(service, "attachmentOwnershipService", attachmentOwnershipService);
        ReflectionTestUtils.setField(service, "demographicManager", demographicManager);
        ReflectionTestUtils.setField(service, "demographicDao", demographicDao);
        ReflectionTestUtils.setField(service, "securityInfoManager", securityInfoManager);
        ReflectionTestUtils.setField(service, "outboundEmailArchiveDao", outboundEmailArchiveDao);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.OscarLogDao.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao.class, routing);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        var transactions = org.mockito.Mockito.mock(org.springframework.transaction.PlatformTransactionManager.class);
        lenient().when(transactions.getTransaction(any())).thenReturn(new org.springframework.transaction.support.SimpleTransactionStatus());
        ReflectionTestUtils.setField(service, "transactionManager", transactions);
        // Patient-scoped read is allowed unless a test says otherwise. The Integer patient number
        // binds to the int overload of hasPrivilege.
        lenient().when(securityInfoManager.hasPrivilege(any(), eq("_con"), org.mockito.ArgumentMatchers.anyString(), anyInt())).thenReturn(true);
        lenient().when(securityInfoManager.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        // The role-level _con check (no patient) runs before any patient-scoped one; it binds to the
        // String overload with a null patient.
        lenient().when(securityInfoManager.hasPrivilege(any(), eq("_con"), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.<String>isNull())).thenReturn(true);
        // REST saves verify the owning patient exists before any conversion or write.
        lenient().when(demographicDao.findForUpdate(DEMOGRAPHIC_NO))
                .thenReturn(new io.github.carlos_emr.carlos.commn.model.Demographic());
    }

    /**
     * Copilot review on #3903: the attachment listings and getters return one patient's data, so
     * they need patient-scoped consultation read and chart access, not only the role-level check.
     */
    @Test
    @DisplayName("should refuse the request attachment listing when the caller cannot access the stored patient")
    void shouldRefuseRequestAttachments_whenPatientRecordAccessDenied() {
        ConsultationRequest stored = new ConsultationRequest();
        stored.setDemographicId(DEMOGRAPHIC_NO);
        when(consultationManager.getRequest(loggedInInfo, 77)).thenReturn(stored);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, DEMOGRAPHIC_NO)).thenReturn(false);

        assertThatThrownBy(() -> service.getRequestAttachments(77, 999, true))
                .isInstanceOf(WebApplicationException.class)
                .satisfies(e -> assertThat(((WebApplicationException) e).getResponse().getStatus()).isEqualTo(403));
        verify(attachmentOwnershipService, never()).retainAttachable(any(), any(), any(), any());
    }

    @Test
    @DisplayName("should refuse the response attachment listing without patient-scoped consultation read")
    void shouldRefuseResponseAttachments_whenPatientConsultReadDenied() {
        ConsultationResponse stored = new ConsultationResponse();
        stored.setDemographicNo(DEMOGRAPHIC_NO);
        when(consultationManager.getResponse(loggedInInfo, 88)).thenReturn(stored);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", "r", DEMOGRAPHIC_NO.intValue())).thenReturn(false);

        assertThatThrownBy(() -> service.getResponseAttachments(88, 999, true))
                .isInstanceOf(WebApplicationException.class)
                .satisfies(e -> assertThat(((WebApplicationException) e).getResponse().getStatus()).isEqualTo(403));
        verify(attachmentOwnershipService, never()).retainAttachable(any(), any(), any(), any());
    }

    @Test
    @DisplayName("should refuse getRequest for a stored consultation whose patient the caller cannot access")
    void shouldRefuseGetRequest_whenPatientRecordAccessDenied() {
        ConsultationRequest stored = new ConsultationRequest();
        stored.setDemographicId(DEMOGRAPHIC_NO);
        when(consultationManager.getRequest(loggedInInfo, 77)).thenReturn(stored);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, DEMOGRAPHIC_NO)).thenReturn(false);

        assertThatThrownBy(() -> service.getRequest(77, 999, false))
                .isInstanceOf(WebApplicationException.class)
                .satisfies(e -> assertThat(((WebApplicationException) e).getResponse().getStatus()).isEqualTo(403));
    }

    /**
     * Issue #3867: an update that changed demographicId moved the consultation to another patient
     * while its already-verified attachments stayed linked without being re-checked.
     */
    @Test
    @DisplayName("should refuse to move an existing consultation to another patient")
    void shouldRejectUpdate_whenDemographicIdChanges() {
        ConsultationRequest existing = new ConsultationRequest();
        existing.setDemographicId(555);
        ReflectionTestUtils.setField(existing, "id", 456);
        when(consultationManager.getRequest(loggedInInfo, 456)).thenReturn(existing);
        when(demographicDao.findForUpdate(DEMOGRAPHIC_NO)).thenReturn(new Demographic());
        ConsultationRequestTo1 data = new ConsultationRequestTo1();
        data.setId(456);
        data.setDemographicId(DEMOGRAPHIC_NO);
        data.setReferralDate(new Date());
        data.setServiceId(1);
        data.setUrgency("1");
        data.setStatus("1");

        Response response = service.updateConsultation(data);

        assertThat(response.getStatus()).isEqualTo(Response.Status.BAD_REQUEST.getStatusCode());
        assertThat(existing.getDemographicId()).isEqualTo(555);
        verify(consultationManager, never()).saveConsultationRequest(any(), any());
        verify(consultationManager, never()).saveConsultRequestDoc(any(), any());
    }

    /**
     * Issue #3867: saving an existing consultation response with another patient moved the response
     * while its already-verified attachments stayed linked, as updateConsultation did before.
     */
    @Test
    @DisplayName("should refuse to move an existing consultation response to another patient")
    void shouldRejectResponseSave_whenDemographicChanges() {
        ConsultationResponse existing = new ConsultationResponse();
        existing.setDemographicNo(555);
        when(consultationManager.getResponse(loggedInInfo, 789)).thenReturn(existing);
        // The stored patient exists and is accessible, so only the patient change is refused.
        when(demographicDao.findForUpdate(555)).thenReturn(new Demographic());
        ConsultationResponseTo1 data = new ConsultationResponseTo1();
        data.setId(789);
        DemographicTo1 demographic = new DemographicTo1();
        demographic.setDemographicNo(DEMOGRAPHIC_NO);
        data.setDemographic(demographic);
        data.setAttachments(new ArrayList<>(List.of(existingAttachment(ConsultationAttachmentTo1.TYPE_DOC, 10))));

        assertThatThrownBy(() -> service.saveResponse(data))
                .isInstanceOfSatisfying(WebApplicationException.class,
                        e -> assertThat(e.getResponse().getStatus()).isEqualTo(Response.Status.BAD_REQUEST.getStatusCode()));

        assertThat(existing.getDemographicNo()).isEqualTo(555);
        verify(consultationManager, never()).saveConsultationResponse(any(), any());
        verify(consultationManager, never()).getConsultResponseDocs(any(), any());
        verify(consultationManager, never()).saveConsultResponseDoc(any(), any());
    }

    @Test
    @DisplayName("should reject without saving when the consultation response does not exist")
    void shouldRejectSave_whenResponseUnknown() {
        ConsultationResponseTo1 data = new ConsultationResponseTo1();
        data.setId(790);

        assertThatThrownBy(() -> service.saveResponse(data))
                .isInstanceOfSatisfying(WebApplicationException.class,
                        e -> assertThat(e.getResponse().getStatus()).isEqualTo(Response.Status.BAD_REQUEST.getStatusCode()));

        verify(consultationManager, never()).saveConsultationResponse(any(), any());
        verify(consultationManager, never()).saveConsultResponseDoc(any(), any());
    }

    @Test
    @DisplayName("should answer 404 without saving when updating an unknown consultation")
    void shouldRejectSave_whenUpdatingUnknownConsultation() {
        when(demographicDao.findForUpdate(DEMOGRAPHIC_NO)).thenReturn(new Demographic());
        ConsultationRequestTo1 data = new ConsultationRequestTo1();
        data.setId(457);
        data.setDemographicId(DEMOGRAPHIC_NO);
        data.setReferralDate(new Date());
        data.setServiceId(1);
        data.setUrgency("1");
        data.setStatus("1");

        Response response = service.updateConsultation(data);

        assertThat(response.getStatus()).isEqualTo(Response.Status.NOT_FOUND.getStatusCode());
        verify(consultationManager, never()).saveConsultationRequest(any(), any());
        verify(consultationManager, never()).saveConsultRequestDoc(any(), any());
    }

    /**
     * Issue #3867: attached consult_docs rows are looked up by consultation id alone, so a legacy row
     * pointing at another patient's document was returned to the client. The stored consultation's
     * patient is used, not the demographicId parameter, and only that patient's rows are listed.
     */
    @Test
    @DisplayName("should list only the stored patient's attached documents for a consultation request")
    void shouldOmitForeignAttachedDocument_whenListingRequestAttachments() {
        ConsultationRequest stored = new ConsultationRequest();
        stored.setDemographicId(DEMOGRAPHIC_NO);
        when(consultationManager.getRequest(loggedInInfo, 456)).thenReturn(stored);
        EDoc own = edoc("10");
        EDoc foreign = edoc("11");

        try (MockedStatic<EDocUtil> eDocUtil = mockStatic(EDocUtil.class);
             MockedStatic<EFormUtil> eFormUtil = mockStatic(EFormUtil.class);
             MockedConstruction<CommonLabResultData> labs = mockConstruction(CommonLabResultData.class)) {
            eDocUtil.when(() -> EDocUtil.listDocs(loggedInInfo, "123", "456", true)).thenReturn(new ArrayList<>(List.of(own, foreign)));
            eFormUtil.when(() -> EFormUtil.listPatientEFormsShowLatestOnly("123")).thenReturn(new ArrayList<>());
            when(attachmentOwnershipService.retainAttachable(eq(DocumentType.DOC), eq(DEMOGRAPHIC_NO), eq(List.of(own, foreign)), any()))
                    .thenReturn(List.of(own));
            when(attachmentOwnershipService.retainAttachable(eq(DocumentType.LAB), eq(DEMOGRAPHIC_NO), any(), any()))
                    .thenReturn(List.of());

            List<ConsultationAttachmentTo1> attachments = service.getRequestAttachments(456, 999, true);

            assertThat(attachments).extracting(ConsultationAttachmentTo1::getDocumentNo).containsExactly(10);
            eDocUtil.verify(() -> EDocUtil.listDocs(any(), eq("999"), any(), anyBoolean()), never());
        }
    }

    @Test
    @DisplayName("should list only the stored patient's attached labs for a consultation request")
    void shouldOmitForeignAttachedLab_whenListingRequestAttachments() {
        ConsultationRequest stored = new ConsultationRequest();
        stored.setDemographicId(DEMOGRAPHIC_NO);
        when(consultationManager.getRequest(loggedInInfo, 456)).thenReturn(stored);
        {
            // LabResultData resolves beans in its static initializer; build the labs under the mock.
            LabResultData ownLab = listedLab("30");
            LabResultData foreignLab = listedLab("31");
            assertOnlyOwnLabListed(ownLab, foreignLab);
        }
    }

    private void assertOnlyOwnLabListed(LabResultData ownLab, LabResultData foreignLab) {
        try (MockedStatic<EDocUtil> eDocUtil = mockStatic(EDocUtil.class);
             MockedStatic<EFormUtil> eFormUtil = mockStatic(EFormUtil.class);
             MockedConstruction<CommonLabResultData> labs = mockConstruction(CommonLabResultData.class,
                     (labData, context) -> when(labData.populateLabResultsData(loggedInInfo, "123", "456", true))
                             .thenReturn(new ArrayList<>(List.of(ownLab, foreignLab))))) {
            eDocUtil.when(() -> EDocUtil.listDocs(loggedInInfo, "123", "456", true)).thenReturn(new ArrayList<>());
            eFormUtil.when(() -> EFormUtil.listPatientEFormsShowLatestOnly("123")).thenReturn(new ArrayList<>());
            when(attachmentOwnershipService.retainAttachable(eq(DocumentType.DOC), eq(DEMOGRAPHIC_NO), any(), any()))
                    .thenReturn(List.of());
            when(attachmentOwnershipService.retainAttachable(eq(DocumentType.LAB), eq(DEMOGRAPHIC_NO), eq(List.of(ownLab, foreignLab)), any()))
                    .thenReturn(List.of(ownLab));

            List<ConsultationAttachmentTo1> attachments = service.getRequestAttachments(456, 999, true);

            assertThat(attachments).extracting(ConsultationAttachmentTo1::getDocumentNo).containsExactly(30);
            assertThat(attachments).extracting(ConsultationAttachmentTo1::getDocumentType).containsExactly(ConsultationAttachmentTo1.TYPE_LAB);
        }
    }

    /**
     * Lab identifier consistency: consult_docs stores the lab number (segmentID, i.e.
     * patient_lab_routing.lab_no), which is also what the ownership check and the listing filter
     * use. For a CML/MDS/BCP lab, labPatientId is the routing row id instead, so emitting it gave
     * the client an id that its next save verified as a lab number and refused.
     */
    @Test
    @DisplayName("should list a lab by its lab number, not its routing row id")
    void shouldEmitLabNumber_whenLabPatientIdIsRoutingRowId() {
        ConsultationRequest stored = new ConsultationRequest();
        stored.setDemographicId(DEMOGRAPHIC_NO);
        when(consultationManager.getRequest(loggedInInfo, 456)).thenReturn(stored);
        {
            // MDS: its discipline getter needs no lab DAO (CML's does).
            LabResultData legacyLab = new LabResultData(LabResultData.MDS);
            legacyLab.setSegmentID("30");
            legacyLab.setLabPatientId("9001");
            try (MockedStatic<EDocUtil> eDocUtil = mockStatic(EDocUtil.class);
                 MockedStatic<EFormUtil> eFormUtil = mockStatic(EFormUtil.class);
                 MockedConstruction<CommonLabResultData> labs = mockConstruction(CommonLabResultData.class,
                         (labData, context) -> when(labData.populateLabResultsData(loggedInInfo, "123", "456", true))
                                 .thenReturn(new ArrayList<>(List.of(legacyLab))))) {
                eDocUtil.when(() -> EDocUtil.listDocs(loggedInInfo, "123", "456", true)).thenReturn(new ArrayList<>());
                eFormUtil.when(() -> EFormUtil.listPatientEFormsShowLatestOnly("123")).thenReturn(new ArrayList<>());
                when(attachmentOwnershipService.retainAttachable(eq(DocumentType.DOC), eq(DEMOGRAPHIC_NO), any(), any()))
                        .thenReturn(List.of());
                when(attachmentOwnershipService.retainAttachable(eq(DocumentType.LAB), eq(DEMOGRAPHIC_NO), eq(List.of(legacyLab)), any()))
                        .thenReturn(List.of(legacyLab));

                List<ConsultationAttachmentTo1> attachments = service.getRequestAttachments(456, 999, true);

                assertThat(attachments).extracting(ConsultationAttachmentTo1::getDocumentNo).containsExactly(30);
            }
        }
    }

    private static LabResultData listedLab(String segmentId) {
        LabResultData lab = new LabResultData(LabResultData.HL7TEXT);
        lab.setSegmentID(segmentId);
        lab.setLabPatientId(segmentId);
        return lab;
    }

    @Test
    @DisplayName("should list only the stored patient's attached documents for a consultation response")
    void shouldOmitForeignAttachedDocument_whenListingResponseAttachments() {
        ConsultationResponse stored = new ConsultationResponse();
        stored.setDemographicNo(DEMOGRAPHIC_NO);
        when(consultationManager.getResponse(loggedInInfo, 789)).thenReturn(stored);
        EDoc own = edoc("10");
        EDoc foreign = edoc("11");

        try (MockedStatic<EDocUtil> eDocUtil = mockStatic(EDocUtil.class);
             MockedStatic<EFormUtil> eFormUtil = mockStatic(EFormUtil.class);
             MockedConstruction<CommonLabResultData> labs = mockConstruction(CommonLabResultData.class)) {
            eDocUtil.when(() -> EDocUtil.listResponseDocs(loggedInInfo, "123", "789", true)).thenReturn(new ArrayList<>(List.of(own, foreign)));
            eFormUtil.when(() -> EFormUtil.listPatientEFormsShowLatestOnly("123")).thenReturn(new ArrayList<>());
            when(attachmentOwnershipService.retainAttachable(eq(DocumentType.DOC), eq(DEMOGRAPHIC_NO), eq(List.of(own, foreign)), any()))
                    .thenReturn(List.of(own));
            when(attachmentOwnershipService.retainAttachable(eq(DocumentType.LAB), eq(DEMOGRAPHIC_NO), any(), any()))
                    .thenReturn(List.of());

            List<ConsultationAttachmentTo1> attachments = service.getResponseAttachments(789, 999, true);

            assertThat(attachments).extracting(ConsultationAttachmentTo1::getDocumentNo).containsExactly(10);
        }
    }

    @Test
    @DisplayName("should answer 404 when listing attachments of an unknown consultation")
    void shouldReturnNotFound_whenListingAttachmentsOfUnknownConsultation() {
        assertThatThrownBy(() -> service.getRequestAttachments(458, DEMOGRAPHIC_NO, true))
                .isInstanceOfSatisfying(WebApplicationException.class,
                        e -> assertThat(e.getResponse().getStatus()).isEqualTo(Response.Status.NOT_FOUND.getStatusCode()));
    }

    private static EDoc edoc(String docId) {
        EDoc doc = new EDoc();
        doc.setDocId(docId);
        doc.setDescription("doc " + docId);
        return doc;
    }

    /** The merged writer rejects the complete selection before any attachment mutation. */
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldPreserveAllRequestRows_whenForeignSelectionRejected(boolean alreadyAttached) {
        var request = requestSubmission();
        request.setAttachments(List.of(existingAttachment("D", 10), existingAttachment("E", 999)));
        var kept = new ConsultDocs(456, 10, "D", PROVIDER_NO);
        var omitted = new ConsultDocs(456, 20, "D", PROVIDER_NO);
        var foreign = new ConsultDocs(456, 999, "E", PROVIDER_NO);
        when(consultationManager.getConsultRequestDocs(loggedInInfo, 456))
                .thenReturn(alreadyAttached ? List.of(kept, omitted, foreign) : List.of(kept, omitted));
        ownDocument(10);

        assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(service, "saveRequestAttachments", request))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(kept.getDeleted()).isNull();
        assertThat(omitted.getDeleted()).isNull();
        assertThat(foreign.getDeleted()).isNull();
        verify(consultationManager, never()).saveConsultRequestDoc(any(), any());
        org.mockito.Mockito.verifyNoInteractions(documentManager);
    }

    @Test
    void shouldPreserveAllResponseRows_whenExistingForeignAttachmentIsResubmitted() {
        var response = responseSubmission(null);
        response.setAttachments(List.of(existingAttachment("D", 10), existingAttachment("E", 999)));
        var kept = new ConsultResponseDoc(456, 10, "D", PROVIDER_NO);
        var foreign = new ConsultResponseDoc(456, 999, "E", PROVIDER_NO);
        when(consultationManager.getConsultResponseDocs(loggedInInfo, 456)).thenReturn(List.of(kept, foreign));
        ownDocument(10);

        assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(service, "saveResponseAttachments", response))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(kept.getDeleted()).isNull();
        assertThat(foreign.getDeleted()).isNull();
        verify(consultationManager, never()).saveConsultResponseDoc(any(), any());
    }

    private void ownDocument(int id) {
        var link = new io.github.carlos_emr.carlos.commn.model.CtlDocument();
        link.setId(new io.github.carlos_emr.carlos.commn.model.CtlDocumentPK("demographic", DEMOGRAPHIC_NO, id));
        lenient().when(attachmentDocuments.findCtlDocsAndDocsByDocNo(id))
                .thenReturn(java.util.Collections.singletonList(new Object[]{new Document(), link}));
    }

    private static ConsultationAttachmentTo1 existingAttachment(String type, int documentNo) {
        ConsultationAttachmentTo1 attachment = new ConsultationAttachmentTo1();
        attachment.setDocumentType(type);
        attachment.setDocumentNo(documentNo);
        attachment.setAttached(true);
        return attachment;
    }

    @Test
    @DisplayName("should return invalid filename attachment with validation error without propagating exception")
    void shouldReturnInvalidFilenameAttachment_withValidationErrorWithoutPropagatingException() throws Exception {
        ConsultationRequestTo1 request = new ConsultationRequestTo1();
        request.setId(456);
        request.setDemographicId(DEMOGRAPHIC_NO);
        request.setAttachments(List.of(newDocumentAttachment()));
        when(documentManager.createDocument(eq(loggedInInfo), any(Document.class), eq(DEMOGRAPHIC_NO),
                eq(PROVIDER_NO), eq(FILE_CONTENTS)))
                .thenThrow(new IOException("Document filename failed path validation",
                        new FileValidationException("unsafe filename ../secret.pdf")));
        when(consultationManager.getConsultRequestDocs(loggedInInfo, request.getId())).thenReturn(List.of());

        ReflectionTestUtils.invokeMethod(service, "saveRequestAttachments", request);

        assertThat(request.getAttachments()).hasSize(1);
        assertThat(request.getAttachments().get(0).getValidationError()).isEqualTo("Invalid attachment filename");
        assertThat(request.getAttachments().get(0).getDocumentNo()).isZero();
    }

    @Test
    void shouldKeepBothSources_whenRestLabNumbersOverlap() {
        ConsultationRequestTo1 request = new ConsultationRequestTo1();
        request.setId(456);
        request.setDemographicId(DEMOGRAPHIC_NO);
        request.setAttachments(List.of(lab("HL7"), lab("MDS"), lab("HL7")));
        when(consultationManager.getConsultRequestDocs(loggedInInfo, 456)).thenReturn(List.of());
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn(PROVIDER_NO);
        route("HL7");
        route("MDS");

        ReflectionTestUtils.invokeMethod(service, "saveRequestAttachments", request);

        var saved = org.mockito.ArgumentCaptor.forClass(io.github.carlos_emr.carlos.commn.model.ConsultDocs.class);
        org.mockito.Mockito.verify(consultationManager, org.mockito.Mockito.times(2)).saveConsultRequestDoc(eq(loggedInInfo), saved.capture());
        assertThat(saved.getAllValues()).extracting(io.github.carlos_emr.carlos.commn.model.ConsultDocs::getLabType)
                .containsExactly("HL7", "MDS");
    }

    @Test
    void shouldPreserveExistingLab_whenRestSelectionRemainsAttached() {
        ConsultationRequestTo1 request = new ConsultationRequestTo1();
        request.setId(456);
        request.setDemographicId(DEMOGRAPHIC_NO);
        request.setAttachments(List.of(lab("MDS")));
        var existing = new io.github.carlos_emr.carlos.commn.model.ConsultDocs(456, 77, "L", PROVIDER_NO);
        existing.setId(900);
        existing.setLabType("MDS");
        when(consultationManager.getConsultRequestDocs(loggedInInfo, 456)).thenReturn(List.of(existing));
        route("MDS");

        ReflectionTestUtils.invokeMethod(service, "saveRequestAttachments", request);

        assertThat(existing.getDeleted()).isNull();
        org.mockito.Mockito.verify(consultationManager, org.mockito.Mockito.never()).saveConsultRequestDoc(any(), any());
    }

    @Test
    void shouldRejectAmbiguousRestSelectionBeforeDetach_whenLegacyClientOmitsSource() {
        ConsultationRequestTo1 request = new ConsultationRequestTo1();
        request.setId(456);
        request.setDemographicId(DEMOGRAPHIC_NO);
        request.setAttachments(List.of(lab(null)));
        var existing = new io.github.carlos_emr.carlos.commn.model.ConsultDocs(456, 77, "L", PROVIDER_NO);
        existing.setId(900);
        existing.setLabType("MDS");
        when(consultationManager.getConsultRequestDocs(loggedInInfo, 456)).thenReturn(List.of(existing));
        when(routing.findLabSourcesForPatient(77, DEMOGRAPHIC_NO)).thenReturn(List.of("HL7", "MDS"));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(service, "saveRequestAttachments", request))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(existing.getDeleted()).isNull();
        org.mockito.Mockito.verify(consultationManager, org.mockito.Mockito.never()).saveConsultRequestDoc(any(), any());
    }

    @Test
    void shouldExposeNoViewerUrl_whenLegacyLabSourceIsUnresolved() {
        var lab = new io.github.carlos_emr.carlos.lab.ca.on.LabResultData();
        lab.labType = "UNRESOLVED";
        lab.setSegmentID("77");
        lab.setLabel("Source confirmation required");
        lab.setAttachmentUnavailable(true);
        var output = new java.util.ArrayList<ConsultationAttachmentTo1>();
        ReflectionTestUtils.invokeMethod(service, "getLabs", List.of(lab), "123", true, output);
        assertThat(output).hasSize(1);
        assertThat(output.getFirst().getLabType()).isEqualTo("UNRESOLVED");
        assertThat(output.getFirst().getUrl()).isNull();
        assertThat(output.getFirst().getDisplayName()).isEqualTo("Source confirmation required");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldUseStoredPatient_whenResponseMetadataOmitsOrMatchesPatient(boolean omitted) {
        var stored = storedResponse();
        var submitted = responseSubmission(omitted ? null : DEMOGRAPHIC_NO);
        when(consultationManager.getResponse(loggedInInfo, 456)).thenReturn(stored);
        when(consultationManager.getConsultResponseDocs(loggedInInfo, 456)).thenReturn(List.of());
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn(PROVIDER_NO);
        route("MDS");
        var transaction = responseTransaction();

        assertThat(service.saveResponse(submitted)).isSameAs(submitted);

        assertThat(stored.getDemographicNo()).isEqualTo(DEMOGRAPHIC_NO);
        assertThat(stored.getPlan()).isEqualTo("updated plan");
        var order = org.mockito.Mockito.inOrder(transaction, demographicDao, consultationManager, responseDao);
        order.verify(transaction).getTransaction(any());
        order.verify(demographicDao).findForUpdate(DEMOGRAPHIC_NO);
        order.verify(consultationManager).saveConsultationResponse(loggedInInfo, stored);
        order.verify(responseDao).lockForAttachmentSync(456);
        var saved = org.mockito.ArgumentCaptor.forClass(io.github.carlos_emr.carlos.commn.model.ConsultResponseDoc.class);
        org.mockito.Mockito.verify(consultationManager).saveConsultResponseDoc(eq(loggedInInfo), saved.capture());
        assertThat(saved.getValue().getLabType()).isEqualTo("MDS");
        org.mockito.Mockito.verify(transaction).commit(any());
        org.mockito.Mockito.verify(transaction, org.mockito.Mockito.never()).rollback(any());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {124, 0, -1})
    void shouldRejectResponsePatientChange_beforeMutatingStoredClinicalData(int patient) {
        var stored = storedResponse();
        when(consultationManager.getResponse(loggedInInfo, 456)).thenReturn(stored);
        var transaction = responseTransaction();

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.saveResponse(responseSubmission(patient)))
                .isInstanceOf(jakarta.ws.rs.BadRequestException.class);

        assertThat(stored.getDemographicNo()).isEqualTo(DEMOGRAPHIC_NO);
        assertThat(stored.getPlan()).isEqualTo("original plan");
        org.mockito.Mockito.verify(consultationManager, org.mockito.Mockito.never()).saveConsultationResponse(any(), any());
        org.mockito.Mockito.verify(consultationManager, org.mockito.Mockito.never()).saveConsultResponseDoc(any(), any());
        org.mockito.Mockito.verifyNoInteractions(routing);
        org.mockito.Mockito.verify(transaction).rollback(any());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"missingResponse", "missingStoredPatient", "missingReferringDoctor", "newMissingPatient", "missingPayload"})
    void shouldRejectInvalidResponseMetadata_withoutFalseSuccessOrPartialMutation(String condition) {
        var stored = storedResponse();
        var submitted = responseSubmission(DEMOGRAPHIC_NO);
        if ("missingStoredPatient".equals(condition)) stored.setDemographicNo(null);
        if ("missingReferringDoctor".equals(condition)) submitted.setReferringDoctor(null);
        if ("newMissingPatient".equals(condition)) {
            submitted.setId(null);
            submitted.setDemographic(null);
        } else if (!"missingPayload".equals(condition)) {
            when(consultationManager.getResponse(loggedInInfo, 456))
                    .thenReturn("missingResponse".equals(condition) ? null : stored);
        }
        var transaction = responseTransaction();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.saveResponse("missingPayload".equals(condition) ? null : submitted))
                .isInstanceOf(jakarta.ws.rs.BadRequestException.class);
        assertThat(stored.getPlan()).isEqualTo("original plan");
        org.mockito.Mockito.verify(consultationManager, org.mockito.Mockito.never()).saveConsultationResponse(any(), any());
        org.mockito.Mockito.verify(consultationManager, org.mockito.Mockito.never()).saveConsultResponseDoc(any(), any());
        org.mockito.Mockito.verifyNoInteractions(routing);
        org.mockito.Mockito.verify(transaction).rollback(any());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldSaveEachSourceOnce_whenResponseSelectionContainsDuplicateLabs(boolean alreadyAttached) {
        var stored = storedResponse();
        var submitted = responseSubmission(DEMOGRAPHIC_NO);
        submitted.setAttachments(List.of(lab("MDS"), lab("HL7"), lab("MDS")));
        when(consultationManager.getResponse(loggedInInfo, 456)).thenReturn(stored);
        var existing = new io.github.carlos_emr.carlos.commn.model.ConsultResponseDoc(456, 77, "L", PROVIDER_NO);
        ReflectionTestUtils.setField(existing, "id", 900);
        existing.setLabType("MDS");
        when(consultationManager.getConsultResponseDocs(loggedInInfo, 456)).thenReturn(alreadyAttached ? List.of(existing) : List.of());
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn(PROVIDER_NO);
        route("MDS");
        route("HL7");
        responseTransaction();

        service.saveResponse(submitted);

        var saved = org.mockito.ArgumentCaptor.forClass(io.github.carlos_emr.carlos.commn.model.ConsultResponseDoc.class);
        org.mockito.Mockito.verify(consultationManager, org.mockito.Mockito.times(alreadyAttached ? 1 : 2)).saveConsultResponseDoc(eq(loggedInInfo), saved.capture());
        assertThat(saved.getAllValues()).extracting(io.github.carlos_emr.carlos.commn.model.ConsultResponseDoc::getLabType)
                .containsExactlyElementsOf(alreadyAttached ? List.of("HL7") : List.of("MDS", "HL7"));
        assertThat(existing.getDeleted()).isNull();
    }

    private io.github.carlos_emr.carlos.commn.model.ConsultationResponse storedResponse() {
        var response = new io.github.carlos_emr.carlos.commn.model.ConsultationResponse();
        ReflectionTestUtils.setField(response, "id", 456);
        response.setDemographicNo(DEMOGRAPHIC_NO);
        response.setPlan("original plan");
        return response;
    }

    private io.github.carlos_emr.carlos.webserv.rest.to.model.ConsultationResponseTo1 responseSubmission(Integer patient) {
        var response = new io.github.carlos_emr.carlos.webserv.rest.to.model.ConsultationResponseTo1();
        response.setId(456);
        if (patient != null) {
            var demographic = new io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicTo1();
            demographic.setDemographicNo(patient);
            response.setDemographic(demographic);
        }
        var referring = new io.github.carlos_emr.carlos.webserv.rest.to.model.ProfessionalSpecialistTo1();
        referring.setId(7);
        response.setReferringDoctor(referring);
        response.setPlan("updated plan");
        response.setAttachments(List.of(lab("MDS")));
        return response;
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldRejectRequestBeforeMutation_whenPatientChangesOrRequestIsMissing(boolean missing) {
        var submitted = requestSubmission();
        var stored = storedRequest();
        if (!missing) submitted.setDemographicId(999);
        lenient().when(demographicDao.findForUpdate(submitted.getDemographicId()))
                .thenReturn(new io.github.carlos_emr.carlos.commn.model.Demographic());
        when(consultationManager.getRequest(loggedInInfo, 456)).thenReturn(missing ? null : stored);
        var transaction = responseTransaction();

        // An unknown consultation is 404 and a patient change is 400; both roll back before any write.
        assertThat(service.updateConsultation(submitted).getStatus()).isEqualTo(missing ? 404 : 400);

        assertThat(stored.getDemographicId()).isEqualTo(DEMOGRAPHIC_NO);
        assertThat(stored.getReasonForReferral()).isEqualTo("original reason");
        org.mockito.Mockito.verify(consultationManager, org.mockito.Mockito.never()).saveConsultationRequest(any(), any());
        org.mockito.Mockito.verifyNoInteractions(routing, documentManager);
        org.mockito.Mockito.verify(transaction).rollback(any());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"omitted", "null", "empty"})
    void shouldRespectAttachmentPresence_whenUpdatingRequest(String selection) throws Exception {
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        com.fasterxml.jackson.databind.node.ObjectNode json = mapper.valueToTree(requestSubmission());
        json.remove("attachments");
        if ("null".equals(selection)) json.putNull("attachments");
        if ("empty".equals(selection)) json.putArray("attachments");
        var submitted = mapper.treeToValue(json, ConsultationRequestTo1.class);
        boolean omitted = !"empty".equals(selection);
        assertThat(submitted.hasAttachmentSelection()).isEqualTo(!"omitted".equals(selection));
        assertThat(mapper.valueToTree(submitted).has("attachmentSelectionProvided")).isFalse();
        assertThat(mapper.valueToTree(submitted).has("attachmentSelection")).isFalse();
        var stored = storedRequest();
        when(consultationManager.getRequest(loggedInInfo, 456)).thenReturn(stored);
        var existing = new io.github.carlos_emr.carlos.commn.model.ConsultDocs(456, 77, "L", PROVIDER_NO);
        existing.setId(900);
        existing.setLabType("MDS");
        if (!omitted) when(consultationManager.getConsultRequestDocs(loggedInInfo, 456)).thenReturn(List.of(existing));
        var transaction = responseTransaction();

        assertThat(service.updateConsultation(submitted).getStatus()).isEqualTo(200);

        var order = org.mockito.Mockito.inOrder(transaction, demographicDao, consultationManager, requestDao);
        order.verify(transaction).getTransaction(any());
        order.verify(demographicDao).findForUpdate(DEMOGRAPHIC_NO);
        order.verify(consultationManager).saveConsultationRequest(loggedInInfo, stored);
        if (!omitted) order.verify(requestDao).lockForAttachmentSync(456);
        assertThat(stored.getReasonForReferral()).isEqualTo("updated reason");
        assertThat(existing.getDeleted()).isEqualTo(omitted ? null : "Y");
        org.mockito.Mockito.verify(consultationManager, org.mockito.Mockito.times(omitted ? 0 : 1)).saveConsultRequestDoc(any(), any());
        org.mockito.Mockito.verify(transaction).commit(any());
    }

    private ConsultationRequestTo1 requestSubmission() {
        var request = new ConsultationRequestTo1();
        request.setId(456);
        request.setDemographicId(DEMOGRAPHIC_NO);
        request.setReferralDate(new java.util.Date());
        request.setServiceId(1);
        request.setUrgency("2");
        request.setStatus("1");
        request.setReasonForReferral("updated reason");
        request.setAttachments(List.of(lab("MDS")));
        return request;
    }

    private io.github.carlos_emr.carlos.commn.model.ConsultationRequest storedRequest() {
        var request = new io.github.carlos_emr.carlos.commn.model.ConsultationRequest();
        ReflectionTestUtils.setField(request, "id", 456);
        request.setDemographicId(DEMOGRAPHIC_NO);
        request.setReasonForReferral("original reason");
        return request;
    }

    private org.springframework.transaction.PlatformTransactionManager responseTransaction() {
        var transaction = org.mockito.Mockito.mock(org.springframework.transaction.PlatformTransactionManager.class);
        when(transaction.getTransaction(any())).thenReturn(new org.springframework.transaction.support.SimpleTransactionStatus());
        ReflectionTestUtils.setField(service, "transactionManager", transaction);
        return transaction;
    }

    private void route(String source) {
        var row = new io.github.carlos_emr.carlos.commn.model.PatientLabRouting(77, source, DEMOGRAPHIC_NO);
        when(routing.findByLabNoAndLabType(77, source)).thenReturn(List.of(row));
    }

    private ConsultationAttachmentTo1 lab(String source) {
        var attachment = new ConsultationAttachmentTo1(77, "L", true, "Lab", null);
        attachment.setLabType(source);
        return attachment;
    }

    /**
     * An omitted (null) selection leaves attachments alone; an explicit empty one detaches the
     * ordinary attachments but never an outbound email archive eDoc, which the picker hides.
     */
    @ParameterizedTest
    @NullAndEmptySource
    void shouldReconcileAttachments_whenRequestUpdateHasNullOrEmptyList(
            List<ConsultationAttachmentTo1> attachments) {
        ConsultationRequestTo1 data = new ConsultationRequestTo1();
        data.setId(456);
        data.setDemographicId(DEMOGRAPHIC_NO);
        data.setReferralDate(new Date());
        data.setServiceId(1);
        data.setUrgency("1");
        data.setStatus("1");
        data.setAttachments(attachments);
        ConsultationRequest request = new ConsultationRequest();
        ConsultDocs ordinary = new ConsultDocs(456, 701, ConsultDocs.DOCTYPE_DOC, PROVIDER_NO);
        ConsultDocs archived = new ConsultDocs(456, 702, ConsultDocs.DOCTYPE_DOC, PROVIDER_NO);
        ReflectionTestUtils.setField(ordinary, "id", 321);
        ReflectionTestUtils.setField(archived, "id", 322);
        ReflectionTestUtils.setField(service, "requestConverter", requestConverter);
        when(consultationManager.getRequest(loggedInInfo, 456)).thenReturn(request);
        when(requestConverter.getAsDomainObject(loggedInInfo, data, request)).thenReturn(request);
        if (attachments != null) {
            when(consultationManager.getConsultRequestDocs(loggedInInfo, 456))
                    .thenReturn(new ArrayList<>(List.of(ordinary, archived)));
            when(outboundEmailArchiveDao.findExistingDocumentNos(List.of(701, 702)))
                    .thenReturn(Set.of(702));
        }

        try (Response response = service.updateConsultation(data)) {
            assertThat(response.getStatus()).isEqualTo(200);
        }

        assertThat(archived.getDeleted()).isNull();
        verify(consultationManager, never()).saveConsultRequestDoc(loggedInInfo, archived);
        if (attachments == null) {
            assertThat(ordinary.getDeleted()).isNull();
            verify(consultationManager, never()).saveConsultRequestDoc(any(), any());
        } else {
            assertThat(ordinary.getDeleted()).isEqualTo(ConsultDocs.DELETED);
            verify(consultationManager).saveConsultRequestDoc(loggedInInfo, ordinary);
        }
    }

    @Test
    void shouldKeepOrdinaryAttachmentActive_whenResubmittedWithRequest() {
        ConsultationRequestTo1 request = new ConsultationRequestTo1();
        request.setId(456);
        request.setDemographicId(DEMOGRAPHIC_NO);
        request.setAttachments(List.of(new ConsultationAttachmentTo1(
                701, ConsultationAttachmentTo1.TYPE_DOC, true, "Document", null)));
        ConsultDocs existing = new ConsultDocs(456, 701, ConsultDocs.DOCTYPE_DOC, PROVIDER_NO);
        ReflectionTestUtils.setField(existing, "id", 321);
        when(consultationManager.getConsultRequestDocs(loggedInInfo, 456))
                .thenReturn(new ArrayList<>(List.of(existing)));
        ownDocument(701);

        ReflectionTestUtils.invokeMethod(service, "saveRequestAttachments", request);

        assertThat(existing.getDeleted()).isNull();
        verify(consultationManager, never()).saveConsultRequestDoc(any(), any());
    }

    @Test
    void shouldKeepOrdinaryAttachmentActive_whenResubmittedWithResponse() {
        ConsultationResponseTo1 response = new ConsultationResponseTo1();
        response.setId(456);
        response.setAttachments(List.of(new ConsultationAttachmentTo1(
                701, ConsultationAttachmentTo1.TYPE_DOC, true, "Document", null)));
        ConsultResponseDoc existing = new ConsultResponseDoc(456, 701, ConsultResponseDoc.DOCTYPE_DOC, PROVIDER_NO);
        ReflectionTestUtils.setField(existing, "id", 322);
        when(consultationManager.getConsultResponseDocs(loggedInInfo, 456))
                .thenReturn(new ArrayList<>(List.of(existing)));
        ownDocument(701);

        ReflectionTestUtils.invokeMethod(service, "saveResponseAttachments", response);

        assertThat(existing.getDeleted()).isNull();
        verify(consultationManager, never()).saveConsultResponseDoc(any(), any());
    }

    @Test
    @DisplayName("should preserve an archive eDoc omitted from a consultation request attachment update")
    void shouldPreserveArchiveEdoc_omittedFromRequestAttachmentUpdate() {
        ConsultationRequestTo1 request = new ConsultationRequestTo1();
        request.setId(456);
        request.setDemographicId(DEMOGRAPHIC_NO);
        request.setAttachments(List.of(
                new ConsultationAttachmentTo1(900, ConsultationAttachmentTo1.TYPE_EFORM, true, "Form", null)));
        EFormData ownForm = new EFormData();
        ownForm.setDemographicId(DEMOGRAPHIC_NO);
        ownForm.setCurrent(true);
        when(attachmentEforms.lockForAttachmentSync(900)).thenReturn(ownForm);

        ConsultDocs archiveDocument = new ConsultDocs(
                request.getId(), 700, ConsultDocs.DOCTYPE_DOC, PROVIDER_NO);
        ConsultDocs ordinaryDocument = new ConsultDocs(
                request.getId(), 701, ConsultDocs.DOCTYPE_DOC, PROVIDER_NO);
        when(consultationManager.getConsultRequestDocs(loggedInInfo, request.getId()))
                .thenReturn(new ArrayList<>(List.of(archiveDocument, ordinaryDocument)));
        when(outboundEmailArchiveDao.findExistingDocumentNos(List.of(700, 701)))
                .thenReturn(Set.of(700));

        ReflectionTestUtils.invokeMethod(service, "saveRequestAttachments", request);

        assertThat(archiveDocument.getDeleted()).isNull();
        assertThat(ordinaryDocument.getDeleted()).isEqualTo(ConsultDocs.DELETED);
        verify(consultationManager, never()).saveConsultRequestDoc(eq(loggedInInfo), same(archiveDocument));
        verify(consultationManager).saveConsultRequestDoc(eq(loggedInInfo), same(ordinaryDocument));
    }

    @Test
    @DisplayName("should preserve an archive eDoc omitted from a consultation response attachment update")
    void shouldPreserveArchiveEdoc_omittedFromResponseAttachmentUpdate() {
        ConsultationResponseTo1 response = new ConsultationResponseTo1();
        response.setId(456);
        response.setAttachments(List.of());

        ConsultResponseDoc archiveDocument = new ConsultResponseDoc(
                response.getId(), 700, ConsultResponseDoc.DOCTYPE_DOC, PROVIDER_NO);
        ConsultResponseDoc ordinaryDocument = new ConsultResponseDoc(
                response.getId(), 701, ConsultResponseDoc.DOCTYPE_DOC, PROVIDER_NO);
        when(consultationManager.getConsultResponseDocs(loggedInInfo, response.getId()))
                .thenReturn(new ArrayList<>(List.of(archiveDocument, ordinaryDocument)));
        when(outboundEmailArchiveDao.findExistingDocumentNos(List.of(700, 701)))
                .thenReturn(Set.of(700));

        ReflectionTestUtils.invokeMethod(service, "saveResponseAttachments", response);

        assertThat(archiveDocument.getDeleted()).isNull();
        assertThat(ordinaryDocument.getDeleted()).isEqualTo(ConsultResponseDoc.DELETED);
        verify(consultationManager, never()).saveConsultResponseDoc(eq(loggedInInfo), same(archiveDocument));
        verify(consultationManager).saveConsultResponseDoc(eq(loggedInInfo), same(ordinaryDocument));
    }

    @Test
    @DisplayName("should refuse an archive eDoc explicitly submitted as a consultation attachment")
    void shouldRefuseArchiveEdoc_explicitlySubmittedAsConsultationAttachment() {
        List<ConsultationAttachmentTo1> attachments = List.of(
                new ConsultationAttachmentTo1(700, ConsultationAttachmentTo1.TYPE_DOC, true, "Archive", null));
        when(outboundEmailArchiveDao.findExistingDocumentNos(List.of(700))).thenReturn(Set.of(700));

        assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(
                service, "assertNoOutboundEmailArchiveAttachments", attachments))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("controlled archive workflow");
    }

    @Test
    @DisplayName("should resolve archive preservation before creating an uploaded attachment eDoc")
    void shouldResolveArchivePreservation_beforeCreatingUploadedAttachmentEdoc() throws Exception {
        ConsultationRequestTo1 request = new ConsultationRequestTo1();
        request.setId(456);
        request.setDemographicId(DEMOGRAPHIC_NO);
        request.setAttachments(List.of(newDocumentAttachment()));

        ConsultDocs currentDocument = new ConsultDocs(
                request.getId(), 700, ConsultDocs.DOCTYPE_DOC, PROVIDER_NO);
        when(consultationManager.getConsultRequestDocs(loggedInInfo, request.getId()))
                .thenReturn(new ArrayList<>(List.of(currentDocument)));
        when(outboundEmailArchiveDao.findExistingDocumentNos(List.of(700)))
                .thenThrow(new IllegalStateException("archive lookup unavailable"));

        assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(
                service, "saveRequestAttachments", request))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("archive lookup unavailable");

        verify(documentManager, never()).createDocument(
                eq(loggedInInfo), any(Document.class), eq(DEMOGRAPHIC_NO), eq(PROVIDER_NO), eq(FILE_CONTENTS));
    }

    @Test
    @DisplayName("should authorize a consultation response update before looking up archive attachments")
    void shouldAuthorizeConsultationResponseUpdate_beforeLookingUpArchiveAttachments() {
        ConsultationResponseTo1 response = new ConsultationResponseTo1();
        response.setId(456);
        response.setAttachments(List.of(
                new ConsultationAttachmentTo1(700, ConsultationAttachmentTo1.TYPE_DOC, true, "Archive", null)));
        when(securityInfoManager.hasPrivilege(
                loggedInInfo, "_con", SecurityInfoManager.UPDATE, null)).thenReturn(false);

        // The role-level refusal is a SecurityException inside the save transaction, reported as 403.
        assertThatThrownBy(() -> service.saveResponse(response))
                .isInstanceOf(jakarta.ws.rs.ForbiddenException.class);

        verifyNoInteractions(outboundEmailArchiveDao);
        verify(consultationManager, never()).getResponse(any(), any());
    }

    private static ConsultationAttachmentTo1 newDocumentAttachment() {
        ConsultationAttachmentTo1 attachment = new ConsultationAttachmentTo1();
        attachment.setDocumentType(ConsultationAttachmentTo1.TYPE_DOC);
        attachment.setAttached(true);
        attachment.setDocument(validDocument());
        return attachment;
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"D,_edoc", "E,_eform", "H,_hrm", "F,_form", "L,_lab"})
    void shouldRejectNewAttachments_whenTypeReadAccessIsMissing(String type, String privilege) {
        when(attachmentSecurity.hasPrivilege(loggedInInfo, privilege, "r", "123")).thenReturn(false);
        assertRejectedSelection(type, SecurityException.class);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"D", "E", "H", "F"})
    void shouldRejectForeignAttachments_beforeAnyRequestOrResponseAttachmentWrite(String type) {
        // The real shared policy sees no patient ownership in any of its DAO results.
        assertRejectedSelection(type, IllegalArgumentException.class);
    }

    private void assertRejectedSelection(String type, Class<? extends Throwable> failure) {
        var selected = new ConsultationAttachmentTo1(78, type, true, "Selected", null);
        if ("L".equals(type)) selected.setLabType("MDS");
        var request = requestSubmission();
        request.setAttachments(List.of(selected));
        var oldRequestDoc = new io.github.carlos_emr.carlos.commn.model.ConsultDocs(456, 77, "D", PROVIDER_NO);
        when(consultationManager.getConsultRequestDocs(loggedInInfo, 456)).thenReturn(List.of(oldRequestDoc));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(service, "saveRequestAttachments", request))
                .isInstanceOf(failure);
        var response = responseSubmission(null);
        response.setAttachments(List.of(selected));
        var oldResponseDoc = new io.github.carlos_emr.carlos.commn.model.ConsultResponseDoc(456, 77, "D", PROVIDER_NO);
        when(consultationManager.getConsultResponseDocs(loggedInInfo, 456)).thenReturn(List.of(oldResponseDoc));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(service, "saveResponseAttachments", response))
                .isInstanceOf(failure);
        assertThat(oldRequestDoc.getDeleted()).isNull();
        assertThat(oldResponseDoc.getDeleted()).isNull();
        org.mockito.Mockito.verify(consultationManager, org.mockito.Mockito.never()).saveConsultRequestDoc(any(), any());
        org.mockito.Mockito.verify(consultationManager, org.mockito.Mockito.never()).saveConsultResponseDoc(any(), any());
        org.mockito.Mockito.verifyNoInteractions(documentManager);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"D,_edoc", "E,_eform", "H,_hrm", "F,_form", "L,_lab"})
    void shouldPreserveUnchangedRestrictedAttachments_withoutOwnershipReadsOrWrites(String type, String privilege) {
        when(attachmentSecurity.hasPrivilege(loggedInInfo, privilege, "r", "123")).thenReturn(false);
        var selected = new ConsultationAttachmentTo1(77, type, true, "Restricted", null);
        if ("L".equals(type)) selected.setLabType("UNRESOLVED");
        var request = requestSubmission();
        request.setAttachments(List.of(selected));
        var oldRequestDoc = new io.github.carlos_emr.carlos.commn.model.ConsultDocs(456, 77, type, PROVIDER_NO);
        when(consultationManager.getConsultRequestDocs(loggedInInfo, 456)).thenReturn(List.of(oldRequestDoc));
        ReflectionTestUtils.invokeMethod(service, "saveRequestAttachments", request);
        var response = responseSubmission(null);
        response.setAttachments(List.of(selected));
        var oldResponseDoc = new io.github.carlos_emr.carlos.commn.model.ConsultResponseDoc(456, 77, type, PROVIDER_NO);
        when(consultationManager.getConsultResponseDocs(loggedInInfo, 456)).thenReturn(List.of(oldResponseDoc));
        ReflectionTestUtils.invokeMethod(service, "saveResponseAttachments", response);
        assertThat(oldRequestDoc.getDeleted()).isNull();
        assertThat(oldResponseDoc.getDeleted()).isNull();
        org.mockito.Mockito.verify(consultationManager, org.mockito.Mockito.never()).saveConsultRequestDoc(any(), any());
        org.mockito.Mockito.verify(consultationManager, org.mockito.Mockito.never()).saveConsultResponseDoc(any(), any());
        org.mockito.Mockito.verifyNoInteractions(attachmentDocuments, attachmentEforms, attachmentHrms, attachmentForms, routing);
    }

    @Test
    void shouldValidateAllSelections_beforeCreatingUploadedDocument() {
        var request = requestSubmission();
        request.setAttachments(List.of(newDocumentAttachment(), new ConsultationAttachmentTo1(78, "E", true, "Foreign", null)));
        when(consultationManager.getConsultRequestDocs(loggedInInfo, 456)).thenReturn(List.of());
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(service, "saveRequestAttachments", request))
                .isInstanceOf(IllegalArgumentException.class);
        org.mockito.Mockito.verifyNoInteractions(documentManager);
    }

    @Test
    void shouldRejectUploadedDocument_whenReadPermissionIsMissing() {
        when(attachmentSecurity.hasPrivilege(loggedInInfo, "_edoc", "r", "123")).thenReturn(false);
        var request = requestSubmission();
        request.setAttachments(List.of(newDocumentAttachment()));
        when(consultationManager.getConsultRequestDocs(loggedInInfo, 456)).thenReturn(List.of());
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(service, "saveRequestAttachments", request))
                .isInstanceOf(SecurityException.class);
        org.mockito.Mockito.verifyNoInteractions(documentManager);
    }

    @Test
    void shouldDeduplicateOwnedDocumentsIgnoringLabMetadata_forBothParents() {
        var link = new io.github.carlos_emr.carlos.commn.model.CtlDocument();
        link.setId(new io.github.carlos_emr.carlos.commn.model.CtlDocumentPK("demographic", 123, 77));
        when(attachmentDocuments.findCtlDocsAndDocsByDocNo(77))
                .thenReturn(java.util.Collections.singletonList(new Object[] {new Document(), link}));
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn(PROVIDER_NO);
        var first = new ConsultationAttachmentTo1(77, "D", true, "Document", null);
        var duplicate = new ConsultationAttachmentTo1(77, "D", true, "Document", null);
        duplicate.setLabType("MDS");
        var request = requestSubmission();
        request.setAttachments(List.of(first, duplicate));
        when(consultationManager.getConsultRequestDocs(loggedInInfo, 456)).thenReturn(List.of());
        ReflectionTestUtils.invokeMethod(service, "saveRequestAttachments", request);
        var response = responseSubmission(null);
        response.setAttachments(List.of(first, duplicate));
        when(consultationManager.getConsultResponseDocs(loggedInInfo, 456)).thenReturn(List.of());
        ReflectionTestUtils.invokeMethod(service, "saveResponseAttachments", response);
        org.mockito.Mockito.verify(consultationManager).saveConsultRequestDoc(any(), any());
        org.mockito.Mockito.verify(consultationManager).saveConsultResponseDoc(any(), any());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldRollbackAndReportForbidden_whenRestSelectionRemovesRestrictedAttachment(boolean responsePath) {
        when(attachmentSecurity.hasPrivilege(loggedInInfo, "_edoc", "r", "123")).thenReturn(false);
        var transaction = responseTransaction();
        if (responsePath) {
            var response = responseSubmission(null);
            response.setAttachments(List.of());
            when(consultationManager.getResponse(loggedInInfo, 456)).thenReturn(storedResponse());
            when(consultationManager.getConsultResponseDocs(loggedInInfo, 456)).thenReturn(List.of(
                    new io.github.carlos_emr.carlos.commn.model.ConsultResponseDoc(456, 77, "D", PROVIDER_NO)));
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.saveResponse(response))
                    .isInstanceOf(jakarta.ws.rs.ForbiddenException.class);
        } else {
            var request = requestSubmission();
            request.setAttachments(List.of());
            when(consultationManager.getRequest(loggedInInfo, 456)).thenReturn(storedRequest());
            when(consultationManager.getConsultRequestDocs(loggedInInfo, 456)).thenReturn(List.of(
                    new io.github.carlos_emr.carlos.commn.model.ConsultDocs(456, 77, "D", PROVIDER_NO)));
            assertThat(service.updateConsultation(request).getStatus()).isEqualTo(403);
        }
        org.mockito.Mockito.verify(transaction).rollback(any());
        org.mockito.Mockito.verify(transaction, org.mockito.Mockito.never()).commit(any());
        org.mockito.Mockito.verify(consultationManager, org.mockito.Mockito.never()).saveConsultRequestDoc(any(), any());
        org.mockito.Mockito.verify(consultationManager, org.mockito.Mockito.never()).saveConsultResponseDoc(any(), any());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @org.junit.jupiter.params.provider.ValueSource(strings = {"X", "doc"})
    void shouldRejectUnknownTypes_withoutAttachmentWrites(String type) {
        assertRejectedSelection(type, IllegalArgumentException.class);
    }

    /**
     * Issue #4045: a REST response save never verified that its patient existed or that the
     * caller could open that patient's chart, so a new response could be filed under an unknown
     * patient and an update could write to a chart the caller cannot read.
     */
    @Test
    @DisplayName("should reject a new consultation response for an unknown patient without saving")
    void shouldRejectNewResponse_whenPatientDoesNotExist() {
        var submitted = responseSubmission(4046);
        submitted.setId(null);
        var transaction = responseTransaction();

        assertThatThrownBy(() -> service.saveResponse(submitted))
                .isInstanceOf(jakarta.ws.rs.BadRequestException.class);

        verify(demographicDao).findForUpdate(4046);
        verify(consultationManager, never()).saveConsultationResponse(any(), any());
        verify(consultationManager, never()).saveConsultResponseDoc(any(), any());
        org.mockito.Mockito.verifyNoInteractions(routing);
        verify(transaction).rollback(any());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"true,w,privilege", "true,w,chart", "false,u,privilege", "false,u,chart"})
    @DisplayName("should refuse a consultation response save without patient-scoped write and chart access")
    void shouldRejectResponseSave_whenPatientWriteAccessDenied(boolean newResponse, String mode, String denial) {
        var stored = storedResponse();
        var submitted = responseSubmission(DEMOGRAPHIC_NO);
        if (newResponse) {
            submitted.setId(null);
        } else {
            when(consultationManager.getResponse(loggedInInfo, 456)).thenReturn(stored);
        }
        if ("privilege".equals(denial)) {
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", mode, DEMOGRAPHIC_NO.intValue())).thenReturn(false);
        } else {
            when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, DEMOGRAPHIC_NO)).thenReturn(false);
        }
        var transaction = responseTransaction();

        assertThatThrownBy(() -> service.saveResponse(submitted))
                .isInstanceOf(jakarta.ws.rs.ForbiddenException.class);

        assertThat(stored.getPlan()).isEqualTo("original plan");
        verify(demographicDao, never()).findForUpdate(any());
        verify(consultationManager, never()).saveConsultationResponse(any(), any());
        verify(consultationManager, never()).saveConsultResponseDoc(any(), any());
        verify(transaction).rollback(any());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    @DisplayName("should refuse a REST consultation request save without patient-scoped write access")
    void shouldRejectRequestSave_whenPatientWriteAccessDenied(boolean create) {
        var submitted = requestSubmission();
        if (create) submitted.setId(null);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", create ? "w" : "u", DEMOGRAPHIC_NO.intValue())).thenReturn(false);
        var transaction = responseTransaction();

        Response response = create ? service.createConsultation(submitted) : service.updateConsultation(submitted);

        assertThat(response.getStatus()).isEqualTo(403);
        verify(demographicDao, never()).findForUpdate(any());
        verify(consultationManager, never()).getRequest(any(), any());
        verify(consultationManager, never()).saveConsultationRequest(any(), any());
        verify(consultationManager, never()).saveConsultRequestDoc(any(), any());
        verify(transaction).rollback(any());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    @DisplayName("should reject a REST request save for an unknown patient without a demographic read gate")
    void shouldRejectRequestSave_whenPatientDoesNotExist(boolean create) {
        var submitted = requestSubmission();
        submitted.setDemographicId(4046);
        if (create) submitted.setId(null);
        responseTransaction();

        Response response = create ? service.createConsultation(submitted) : service.updateConsultation(submitted);

        assertThat(response.getStatus()).isEqualTo(400);
        verify(demographicDao).findForUpdate(4046);
        // DemographicManager.getDemographic would add a _demographic read check that fails as HTTP 500.
        org.mockito.Mockito.verifyNoInteractions(demographicManager);
        verify(consultationManager, never()).saveConsultationRequest(any(), any());
        verify(consultationManager, never()).saveConsultRequestDoc(any(), any());
    }

    @Test
    @DisplayName("should save a new consultation response for an existing accessible patient")
    void shouldCreateResponse_whenPatientExistsAndIsWritable() {
        var submitted = responseSubmission(DEMOGRAPHIC_NO);
        submitted.setId(null);
        submitted.setAttachments(null);
        org.mockito.Mockito.doAnswer(invocation -> {
            ReflectionTestUtils.setField(invocation.<ConsultationResponse>getArgument(1), "id", 5001);
            return null;
        }).when(consultationManager).saveConsultationResponse(eq(loggedInInfo), any());
        var transaction = responseTransaction();

        assertThat(service.saveResponse(submitted).getId()).isEqualTo(5001);

        var saved = org.mockito.ArgumentCaptor.forClass(ConsultationResponse.class);
        verify(consultationManager).saveConsultationResponse(eq(loggedInInfo), saved.capture());
        assertThat(saved.getValue().getDemographicNo()).isEqualTo(DEMOGRAPHIC_NO);
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_con", "w", DEMOGRAPHIC_NO.intValue());
        // Existence is checked without DemographicManager's extra _demographic read gate.
        verify(demographicManager, never()).getDemographic(any(), org.mockito.ArgumentMatchers.<Integer>any());
        verify(consultationManager, never()).saveConsultResponseDoc(any(), any());
        verify(transaction).commit(any());
    }

    @Test
    @DisplayName("should return 400 rather than 500 when a consultation read omits its identifier")
    void shouldReturnBadRequest_whenReadIdentifierIsMissing() {
        for (org.junit.jupiter.api.function.Executable read : List.<org.junit.jupiter.api.function.Executable>of(
                () -> service.getRequest(null, DEMOGRAPHIC_NO, false),
                () -> service.getResponse(null, DEMOGRAPHIC_NO),
                () -> service.getRequestAttachments(null, DEMOGRAPHIC_NO, true),
                () -> service.getResponseAttachments(null, DEMOGRAPHIC_NO, true))) {
            assertThatThrownBy(read::execute)
                    .isInstanceOfSatisfying(WebApplicationException.class,
                            e -> assertThat(e.getResponse().getStatus()).isEqualTo(400));
        }
        org.mockito.Mockito.verifyNoInteractions(consultationManager, attachmentOwnershipService);
    }

    @Test
    void shouldRejectRequestPatientMismatch_underParentLock() {
        var stored = storedRequest();
        stored.setDemographicId(999);
        when(requestDao.lockForAttachmentSync(456)).thenReturn(stored);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(service, "saveRequestAttachments", requestSubmission()))
                .isInstanceOf(IllegalArgumentException.class);
        org.mockito.Mockito.verify(consultationManager, org.mockito.Mockito.never()).getConsultRequestDocs(any(), any());
        org.mockito.Mockito.verifyNoInteractions(attachmentSecurity, documentManager);
    }

    private static DocumentTo1 validDocument() {
        DocumentTo1 document = new DocumentTo1();
        document.setFileName("safe.pdf");
        document.setFileContents(FILE_CONTENTS);
        document.setDemographicNo(DEMOGRAPHIC_NO);
        document.setProviderNo(PROVIDER_NO);
        document.setContentType("application/pdf");
        return document;
    }

    @Test
    void shouldConsumeTheBatch_whenOceanToolbarFetchesWithGet() throws Exception {
        var fetched = service.getEReferAttachments(123, null, null);
        assertThat(fetched.getStatus()).isEqualTo(200);
        assertThat(fetched.getHeaderString("Cache-Control")).isEqualTo("private, no-store");
        verify(consultationManager).consumeEReferAttachments(loggedInInfo, 123);
        verify(consultationManager, never()).getEReferAttachments(any(), any(), any(), any());
    }

    @Test
    void shouldReturnGenericFailure_whenConsumingTheBatchFails() throws Exception {
        when(consultationManager.consumeEReferAttachments(loggedInInfo, 123))
                .thenThrow(new IllegalStateException("Synthetic internal detail"));
        var failure = service.consumeEReferAttachments(123);
        assertThat(failure.getStatus()).isEqualTo(500);
        assertThat(failure.getEntity()).isEqualTo("Unable to generate referral attachments");
        assertThat(service.getEReferAttachments(123, null, null).getStatus()).isEqualTo(500);
    }

    @Test
    void shouldRefuseWithoutConsuming_whenPatientNumberIsMissingOrDenied() throws Exception {
        assertThat(service.getEReferAttachments(null, null, null).getStatus()).isEqualTo(400);
        assertThat(service.consumeEReferAttachments(0).getStatus()).isEqualTo(400);
        verify(consultationManager, never()).consumeEReferAttachments(any(), any());
        when(consultationManager.consumeEReferAttachments(loggedInInfo, 123))
                .thenThrow(new SecurityException("missing required sec object (_con)"));
        assertThat(service.getEReferAttachments(123, null, null).getStatus()).isEqualTo(403);
    }
}
