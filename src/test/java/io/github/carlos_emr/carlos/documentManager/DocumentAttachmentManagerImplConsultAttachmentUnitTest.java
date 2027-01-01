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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.documentManager;

import io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDocsDao;
import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDao;
import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDataDaoImpl;
import io.github.carlos_emr.carlos.commn.model.ConsultDocs;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.encounter.oceanEReferal.pageUtil.OceanEReferralAttachmentUtil;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("DocumentAttachmentManagerImpl Unit Tests")
@Tag("unit")
@Tag("documentManager")
class DocumentAttachmentManagerImplConsultAttachmentUnitTest extends CarlosUnitTestBase {

    @Mock
    private SecurityInfoManager securityInfoManager;

    @Mock
    private ConsultDocsDao consultDocsDao;

    @Mock
    private EFormDocsDao eFormDocsDao;

    @Mock
    private LoggedInInfo loggedInInfo;

    @Mock
    private AttachmentOwnershipService attachmentOwnershipService;

    @Mock
    private ConsultationManager consultationManager;

    private DocumentAttachmentManagerImpl manager;
    private io.github.carlos_emr.carlos.commn.dao.DocumentDao documents;
    private io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao routing;


    @BeforeEach
    void setUp() {
        manager = new DocumentAttachmentManagerImpl();
        injectDependency(manager, "securityInfoManager", securityInfoManager);
        injectDependency(manager, "consultDocsDao", consultDocsDao);
        injectDependency(manager, "attachmentOwnershipService", attachmentOwnershipService);
        injectDependency(manager, "consultationManager", consultationManager);
        // Lenient: only the attach/verify/render paths consult it; the denial tests below override it.
        lenient().when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 123)).thenReturn(true);
        registerMock(ConsultDocsDao.class, consultDocsDao);
        registerMock(EFormDocsDao.class, eFormDocsDao);
        var transactions = createAndRegisterMock(org.springframework.transaction.PlatformTransactionManager.class);
        lenient().when(transactions.getTransaction(any()))
                .thenReturn(new org.springframework.transaction.support.SimpleTransactionStatus());
        var parents = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao.class);
        var parent = new io.github.carlos_emr.carlos.commn.model.ConsultationRequest();
        parent.setDemographicId(123);
        lenient().when(parents.lockForAttachmentSync(456)).thenReturn(parent);
        lenient().when(parents.find((Object) 456)).thenReturn(parent);
        documents = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.DocumentDao.class);
        routing = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao.class);
        var access = new AttachmentSelectionAccess(securityInfoManager, documents,
                createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.EFormDataDao.class),
                createAndRegisterMock(io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao.class),
                createAndRegisterMock(io.github.carlos_emr.carlos.managers.FormsManager.class));
        registerMock(AttachmentSelectionAccess.class, access);
        injectDependency(manager, "attachmentSelectionAccess", access);
        injectDependency(manager, "transactionManager", transactions);
        injectDependency(manager, "consultationRequestDao", parents);
        injectDependency(manager, "patientLabRoutingDao", routing);
        injectDependency(manager, "eReferAttachmentDao", org.mockito.Mockito.mock(EReferAttachmentDao.class));
        injectDependency(manager, "eReferAttachmentDataDao", org.mockito.Mockito.mock(EReferAttachmentDataDaoImpl.class));
        lenient().when(securityInfoManager.hasPrivilege(eq(loggedInInfo), any(), eq("r"), eq("123"))).thenReturn(true);
    }

    @Test
    @DisplayName("should allow reading consult attachments with consult read privilege")
    void shouldAllowGetConsultAttachments_withConsultReadPrivilege() {
        int demographicNo = 123;
        int requestId = 456;
        ConsultDocs attachedDoc = new ConsultDocs(requestId, 789, DocumentType.DOC.getType(), "999");

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.READ, demographicNo))
                .thenReturn(true);
        when(consultDocsDao.findByRequestIdDocType(requestId, DocumentType.DOC.getType()))
                .thenReturn(List.of(attachedDoc));

        List<String> attachmentIds = manager.getConsultAttachments(loggedInInfo, requestId, DocumentType.DOC, demographicNo);

        assertThat(attachmentIds).containsExactly("789");
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.READ, demographicNo);
    }

    @Test
    @DisplayName("should attach documents to consult with consult write privilege")
    void shouldAttachToConsult_withConsultWritePrivilege() {
        int demographicNo = 123;
        int requestId = 456;

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.WRITE, demographicNo))
                .thenReturn(true);
        when(consultDocsDao.findByRequestIdDocTypeForUpdate(requestId, DocumentType.DOC.getType()))
                .thenReturn(List.of());
        ownDocument(789);

        manager.attachToConsult(
                loggedInInfo,
                DocumentType.DOC,
                new String[] {"789"},
                "999",
                requestId,
                demographicNo);

        ArgumentCaptor<ConsultDocs> consultDocCaptor = ArgumentCaptor.forClass(ConsultDocs.class);
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.WRITE, demographicNo);
        verify(consultDocsDao).findByRequestIdDocTypeForUpdate(requestId, DocumentType.DOC.getType());
        verify(consultDocsDao).persist(consultDocCaptor.capture());
        ConsultDocs persisted = consultDocCaptor.getValue();
        assertThat(persisted.getRequestId()).isEqualTo(requestId);
        assertThat(persisted.getDocumentNo()).isEqualTo(789);
        assertThat(persisted.getDocType()).isEqualTo(DocumentType.DOC.getType());
        assertThat(persisted.getProviderNo()).isEqualTo("999");
    }

    @Test
    @DisplayName("should require consult read privilege before reading consult attachments")
    void shouldRequireConsultReadPrivilege_beforeGetConsultAttachments() {
        int demographicNo = 123;
        int requestId = 456;

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.READ, demographicNo))
                .thenReturn(false);

        assertThatThrownBy(() -> manager.getConsultAttachments(loggedInInfo, requestId, DocumentType.DOC, demographicNo))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_con)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.READ, demographicNo);
        verifyNoInteractions(consultDocsDao);
    }

    @Test
    @DisplayName("should require consult write privilege before attaching to consult")
    void shouldRequireConsultWritePrivilege_beforeAttachToConsult() {
        int demographicNo = 123;
        int requestId = 456;

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.WRITE, demographicNo))
                .thenReturn(false);

        assertThatThrownBy(() -> manager.attachToConsult(
                loggedInInfo,
                DocumentType.DOC,
                new String[] {"789"},
                "999",
                requestId,
                demographicNo))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_con)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.WRITE, demographicNo);
        verifyNoInteractions(consultDocsDao);
    }

    @Test
    @DisplayName("should reject a newly attached document that belongs to another patient before any write")
    void shouldRejectAttachToConsult_whenNewDocumentBelongsToAnotherPatient() {
        int demographicNo = 123;
        int requestId = 456;

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.WRITE, demographicNo))
                .thenReturn(true);
        when(consultDocsDao.findByRequestIdDocTypeForUpdate(requestId, DocumentType.DOC.getType()))
                .thenReturn(List.of());

        assertThatThrownBy(() -> manager.attachToConsult(
                loggedInInfo, DocumentType.DOC, new String[] {"999"}, "999", requestId, demographicNo, Boolean.TRUE))
                .isInstanceOf(IllegalArgumentException.class);

        verify(consultDocsDao, never()).persist(any());
        verify(consultDocsDao, never()).merge(any());
    }

    @Test
    @DisplayName("should reject a non-numeric attachment id before any write")
    void shouldRejectAttachToConsult_whenAttachmentIdNotNumeric() {
        int demographicNo = 123;
        int requestId = 456;

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.WRITE, demographicNo))
                .thenReturn(true);
        when(consultDocsDao.findByRequestIdDocTypeForUpdate(requestId, DocumentType.LAB.getType()))
                .thenReturn(List.of());

        assertThatThrownBy(() -> manager.attachToConsult(
                loggedInInfo, DocumentType.LAB, new String[] {"12x"}, "999", requestId, demographicNo))
                .isInstanceOf(IllegalArgumentException.class);

        verify(consultDocsDao, never()).persist(any());
        verifyNoInteractions(attachmentOwnershipService);
    }

    @Test
    @DisplayName("should keep an already attached id that still belongs to the patient")
    void shouldKeepExistingAttachment_whenStillOwnedByPatient() {
        int demographicNo = 123;
        int requestId = 456;
        ConsultDocs existing = new ConsultDocs(requestId, 789, DocumentType.DOC.getType(), "999");

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.WRITE, demographicNo))
                .thenReturn(true);
        when(consultDocsDao.findByRequestIdDocTypeForUpdate(requestId, DocumentType.DOC.getType()))
                .thenReturn(List.of(existing));
        ownDocument(789);

        manager.attachToConsult(loggedInInfo, DocumentType.DOC, new String[] {"789"}, "999", requestId, demographicNo);

        verify(consultDocsDao, never()).persist(any());
        verify(consultDocsDao, never()).merge(any());
    }

    /**
     * Issue #3867 review: detaching a legacy foreign row on an Ocean edit must only touch this
     * patient's Ocean queue, never another patient's queue row for the same document id.
     */
    @Test
    @DisplayName("should scope the Ocean queue removal to the consultation patient when detaching on an Ocean edit")
    void shouldScopeOceanDetachToPatient_whenDetachingOnOceanEdit() {
        var legacy = new ConsultDocs(456, 555, "D", "999");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", "w", 123)).thenReturn(true);
        when(consultDocsDao.findByRequestIdDocTypeForUpdate(456, "D")).thenReturn(List.of(legacy));
        when(consultDocsDao.findByRequestIdDocNoDocType(456, 555, "D")).thenReturn(List.of(legacy));
        registerMock(EReferAttachmentDataDaoImpl.class, org.mockito.Mockito.mock(EReferAttachmentDataDaoImpl.class));
        registerMock(EReferAttachmentDao.class, org.mockito.Mockito.mock(EReferAttachmentDao.class));
        try (MockedStatic<OceanEReferralAttachmentUtil> ocean = mockStatic(OceanEReferralAttachmentUtil.class)) {
            manager.attachToConsult(loggedInInfo, DocumentType.DOC, new String[0], "999", 456, 123, true);
            ocean.verify(() -> OceanEReferralAttachmentUtil.detachOceanEReferralConsult(
                    org.mockito.ArgumentMatchers.eq("555"), org.mockito.ArgumentMatchers.eq(123),
                    org.mockito.ArgumentMatchers.eq("D"), any()));
            ocean.verifyNoMoreInteractions();
        }
        assertThat(legacy.getDeleted()).isEqualTo("Y");
    }

    /**
     * The transactional writer rejects a resubmitted foreign row without partially changing
     * attachments. Read and render filters keep that legacy row out of the patient packet.
     */
    @Test
    @DisplayName("should reject an existing foreign attachment without partial mutation")
    void shouldRejectExistingForeignAttachment_withoutPartialMutation() {
        var foreign = new ConsultDocs(456, 555, "D", "999");
        linkDocument(555, 124);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", "w", 123)).thenReturn(true);
        when(consultDocsDao.findByRequestIdDocTypeForUpdate(456, "D")).thenReturn(List.of(foreign));
        assertThatThrownBy(() -> manager.attachToConsult(loggedInInfo, DocumentType.DOC,
                new String[]{"555"}, "999", 456, 123)).isInstanceOf(IllegalArgumentException.class);
        assertThat(foreign.getDeleted()).isNull();
        verify(consultDocsDao, never()).merge(any());
        verify(consultDocsDao, never()).persist(any());
    }

    @Test
    @DisplayName("should reject a newly attached foreign id during verification without writing anything")
    void shouldRejectVerifyConsultAttachments_whenNewIdBelongsToAnotherPatient() {
        int demographicNo = 123;
        int requestId = 456;

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.WRITE, demographicNo))
                .thenReturn(true);
        lenient().when(consultDocsDao.findByRequestIdDocType(requestId, DocumentType.DOC.getType()))
                .thenReturn(List.of());
        when(consultDocsDao.findByRequestIdDocType(requestId, DocumentType.LAB.getType()))
                .thenReturn(List.of());
        ownDocument(789);

        Map<DocumentType, String[]> submitted = new EnumMap<>(DocumentType.class);
        submitted.put(DocumentType.DOC, new String[] {"789"});
        submitted.put(DocumentType.LAB, new String[] {"999"});

        assertThatThrownBy(() -> manager.verifyConsultAttachments(loggedInInfo, requestId, demographicNo, submitted))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Lab source");

        verify(consultDocsDao, never()).persist(any());
        verify(consultDocsDao, never()).merge(any());
    }

    @Test
    @DisplayName("should treat every id as new when verifying a consultation that is not saved yet")
    void shouldVerifyAllIdsAsNew_whenRequestIdIsNull() {
        int demographicNo = 123;

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.WRITE, demographicNo))
                .thenReturn(true);

        Map<DocumentType, String[]> submitted = new EnumMap<>(DocumentType.class);
        submitted.put(DocumentType.EFORM, new String[] {"7"});

        assertThatThrownBy(() -> manager.verifyConsultAttachments(loggedInInfo, null, demographicNo, submitted))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(consultDocsDao);
    }

    @Test
    @DisplayName("should deny verification before any lookup when consult write is missing for the patient")
    void shouldDenyVerifyConsultAttachments_withoutConsultWritePrivilege() {
        int demographicNo = 123;

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.WRITE, demographicNo))
                .thenReturn(false);

        assertThatThrownBy(() -> manager.verifyConsultAttachments(loggedInInfo, 456, demographicNo,
                Map.of(DocumentType.DOC, new String[] {"789"})))
                .isInstanceOf(SecurityException.class);

        verifyNoInteractions(consultDocsDao, attachmentOwnershipService);
    }

    /**
     * Consultation print and fax resolve attached documents and eForms by consultation id alone, so
     * a legacy consult_docs row pointing at another patient's record must be left out of the PDF.
     */
    @Test
    @DisplayName("should omit attachments not owned by the consultation patient when rendering")
    void shouldOmitForeignAttachments_whenRenderingConsultation() {
        List<String> attachments = List.of("1", "2", "not-a-number");
        when(attachmentOwnershipService.retainOwned(eq(DocumentType.DOC), eq(123), eq(attachments), any()))
                .thenReturn(List.of("1"));

        List<String> retained = manager.retainOwnedAttachments(DocumentType.DOC, 123, attachments, id -> id);

        assertThat(retained).containsExactly("1");
    }

    @Test
    @DisplayName("should omit every attachment when the consultation patient is unknown")
    void shouldOmitAllAttachments_whenDemographicUnknown() {
        when(attachmentOwnershipService.retainOwned(eq(DocumentType.EFORM), eq((Integer) null), eq(List.of("5")), any()))
                .thenReturn(List.of());

        assertThat(manager.retainOwnedAttachments(DocumentType.EFORM, null, List.of("5"), id -> id)).isEmpty();
    }
    /**
     * A patient-scoped {@code _con} write grant is not the circle-of-care check. Attaching a record
     * to a consultation queues it for print, fax and Ocean, so it also requires access to the
     * patient's record, before any ownership lookup or write.
     */
    @Test
    @DisplayName("should deny attaching before any lookup when patient record access is denied")
    void shouldDenyAttachToConsult_whenPatientRecordAccessDenied() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.WRITE, 123)).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 123)).thenReturn(false);

        assertThatThrownBy(() -> manager.attachToConsult(
                loggedInInfo, DocumentType.DOC, new String[] {"789"}, "999", 456, 123, Boolean.TRUE))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_con)");

        verifyNoInteractions(consultDocsDao, attachmentOwnershipService);
    }

    @Test
    @DisplayName("should still allow a detach-only call when patient record access is denied")
    void shouldAllowDetachOnlyAttachToConsult_whenPatientRecordAccessDenied() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.WRITE, 123)).thenReturn(true);
        when(consultDocsDao.findByRequestIdDocTypeForUpdate(456, DocumentType.DOC.getType())).thenReturn(List.of());

        manager.attachToConsult(loggedInInfo, DocumentType.DOC, new String[0], "999", 456, 123);

        verify(securityInfoManager, never()).isAllowedAccessToPatientRecord(any(), any());
        verifyNoInteractions(attachmentOwnershipService);
    }

    @Test
    @DisplayName("should deny verification before any lookup when patient record access is denied")
    void shouldDenyVerifyConsultAttachments_whenPatientRecordAccessDenied() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.WRITE, 123)).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 123)).thenReturn(false);

        assertThatThrownBy(() -> manager.verifyConsultAttachments(loggedInInfo, 456, 123,
                Map.of(DocumentType.LAB, new String[] {"20"})))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_con)");

        verifyNoInteractions(consultDocsDao, attachmentOwnershipService);
    }

    @Test
    @DisplayName("should refuse to render the consultation packet when patient record access is denied")
    void shouldDenyRenderConsultationForm_whenPatientRecordAccessDenied() {
        org.springframework.mock.web.MockHttpServletRequest request = new org.springframework.mock.web.MockHttpServletRequest();
        org.springframework.mock.web.MockHttpSession session = new org.springframework.mock.web.MockHttpSession();
        LoggedInInfo.setLoggedInInfoIntoSession(session, loggedInInfo);
        request.setSession(session);
        request.setAttribute("reqId", "456");
        request.setAttribute("demographicId", "123");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.READ, 123)).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 123)).thenReturn(false);

        assertThatThrownBy(() -> manager.renderConsultationFormWithAttachments(request,
                new org.springframework.mock.web.MockHttpServletResponse()))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_con)");

        verifyNoInteractions(consultationManager, attachmentOwnershipService);
    }
    /**
     * Lab identifier consistency: stored ids are listed as {@code Integer.toString}, so a
     * resubmitted {@code "0789"} used to look new, detaching 789 and attaching it again.
     */
    @Test
    @DisplayName("should reject a non-canonical lab ID without changing existing attachments")
    void shouldRejectNonCanonicalLabId_withoutChangingExistingAttachment() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", "w", 123)).thenReturn(true);
        var existing = new ConsultDocs(456, 789, "L", "999");
        existing.setLabType("HL7");
        when(consultDocsDao.findByRequestIdDocTypeForUpdate(456, "L")).thenReturn(List.of(existing));
        assertThatThrownBy(() -> manager.attachToConsult(loggedInInfo, DocumentType.LAB,
                new String[]{"0789"}, "999", 456, 123)).isInstanceOf(IllegalArgumentException.class);
        verify(consultDocsDao, never()).persist(any());
        verify(consultDocsDao, never()).merge(any());
    }

    /**
     * Ocean's queue has no lab-source column. Only an explicitly resolved HL7 selection can
     * enter it; the source-qualified identity is retained on the local consultation row.
     */
    @Test
    @DisplayName("should queue a source-qualified HL7 lab on an Ocean edit")
    void shouldQueueOnlyHl7Labs_whenAttachingOnOceanEdit() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", "w", 123)).thenReturn(true);
        when(consultDocsDao.findByRequestIdDocTypeForUpdate(456, "L")).thenReturn(List.of());
        when(routing.findByLabNoAndLabType(30, "HL7")).thenReturn(List.of(
                new io.github.carlos_emr.carlos.commn.model.PatientLabRouting(30, "HL7", 123)));
        registerMock(EReferAttachmentDataDaoImpl.class, org.mockito.Mockito.mock(EReferAttachmentDataDaoImpl.class));
        registerMock(EReferAttachmentDao.class, org.mockito.Mockito.mock(EReferAttachmentDao.class));
        try (MockedStatic<OceanEReferralAttachmentUtil> ocean = mockStatic(OceanEReferralAttachmentUtil.class)) {
            manager.attachToConsult(loggedInInfo, DocumentType.LAB, new String[]{"HL7:30"}, "999", 456, 123, true);
            ocean.verify(() -> OceanEReferralAttachmentUtil.attachOceanEReferralConsult(
                    org.mockito.ArgumentMatchers.eq("30"), org.mockito.ArgumentMatchers.eq(123),
                    org.mockito.ArgumentMatchers.eq("L"), any()));
            ocean.verifyNoMoreInteractions();
        }
        ArgumentCaptor<ConsultDocs> persisted = ArgumentCaptor.forClass(ConsultDocs.class);
        verify(consultDocsDao).persist(persisted.capture());
        assertThat(persisted.getValue().getLabType()).isEqualTo("HL7");
    }

    /**
     * A legacy lab must never be exported as an unrelated HL7 lab with the same number.
     * Release rejects non-HL7 Ocean selections before any attachment or queue writes.
     */
    @Test
    @DisplayName("should not queue a legacy lab whose number collides with an HL7 lab on an Ocean edit")
    void shouldNotQueueLegacyLab_whenNumberCollidesWithHl7Lab() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", "w", 123)).thenReturn(true);
        when(consultDocsDao.findByRequestIdDocTypeForUpdate(456, "L")).thenReturn(List.of());
        when(routing.findByLabNoAndLabType(30, "MDS")).thenReturn(List.of(
                new io.github.carlos_emr.carlos.commn.model.PatientLabRouting(30, "MDS", 123)));
        registerMock(EReferAttachmentDataDaoImpl.class, org.mockito.Mockito.mock(EReferAttachmentDataDaoImpl.class));
        registerMock(EReferAttachmentDao.class, org.mockito.Mockito.mock(EReferAttachmentDao.class));
        try (MockedStatic<OceanEReferralAttachmentUtil> ocean = mockStatic(OceanEReferralAttachmentUtil.class)) {
            assertThatThrownBy(() -> manager.attachToConsult(loggedInInfo, DocumentType.LAB,
                    new String[]{"MDS:30"}, "999", 456, 123, true)).isInstanceOf(IllegalArgumentException.class);
            ocean.verifyNoInteractions();
        }
        verify(consultDocsDao, never()).persist(any());
    }

    /** The rule has to hold in the check before the first write, or the kinds saved earlier would stay. */
    @Test
    @DisplayName("should refuse a lab of another source in the first check when the attachments go to Ocean")
    void shouldRefuseLabOfAnotherSourceBeforeWriting_whenAttachmentsGoToOcean() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", "w", 123)).thenReturn(true);
        when(routing.findByLabNoAndLabType(30, "MDS")).thenReturn(List.of(
                new io.github.carlos_emr.carlos.commn.model.PatientLabRouting(30, "MDS", 123)));
        Map<DocumentType, String[]> selection = Map.of(DocumentType.LAB, new String[]{"MDS:30"});

        manager.verifyConsultAttachments(loggedInInfo, 456, 123, selection);
        manager.verifyConsultAttachments(loggedInInfo, 456, 123, selection, false);
        assertThatThrownBy(() -> manager.verifyConsultAttachments(loggedInInfo, 456, 123, selection, true))
                .isInstanceOf(DocumentAttachmentManager.OceanLabSourceException.class);
    }

    private void ownDocument(int id) {
        linkDocument(id, 123);
    }

    private void linkDocument(int id, int patient) {
        var link = new io.github.carlos_emr.carlos.commn.model.CtlDocument();
        link.setId(new io.github.carlos_emr.carlos.commn.model.CtlDocumentPK("demographic", patient, id));
        lenient().when(documents.findCtlDocsAndDocsByDocNo(id)).thenReturn(java.util.Collections.singletonList(
                new Object[]{new io.github.carlos_emr.carlos.commn.model.Document(), link}));
    }

    private org.springframework.mock.web.MockHttpServletRequest renderRequest(String reqId) {
        org.springframework.mock.web.MockHttpServletRequest request = new org.springframework.mock.web.MockHttpServletRequest();
        org.springframework.mock.web.MockHttpSession session = new org.springframework.mock.web.MockHttpSession();
        LoggedInInfo.setLoggedInInfoIntoSession(session, loggedInInfo);
        request.setSession(session);
        request.setAttribute("reqId", reqId);
        request.setAttribute("demographicId", "123");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.READ, 123)).thenReturn(true);
        return request;
    }

    /**
     * CodeRabbit on #3903: the render guard authorized the demographicId patient, but
     * ConsultationPDFCreator renders by reqId, so a mismatched pair rendered another patient's
     * consultation under this patient's authorization.
     */
    @Test
    @DisplayName("should refuse to render a consultation that belongs to another patient")
    void shouldDenyRenderConsultationForm_whenConsultationBelongsToAnotherPatient() throws Exception {
        org.springframework.mock.web.MockHttpServletRequest request = renderRequest("456");
        io.github.carlos_emr.carlos.commn.model.ConsultationRequest foreign = new io.github.carlos_emr.carlos.commn.model.ConsultationRequest();
        foreign.setDemographicId(999);
        when(consultationManager.getRequest(loggedInInfo, 456)).thenReturn(foreign);

        assertThatThrownBy(() -> manager.renderConsultationFormWithAttachments(request,
                new org.springframework.mock.web.MockHttpServletResponse()))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_con)");

        verify(consultationManager, never()).renderConsultationForm(any());
        verifyNoInteractions(attachmentOwnershipService);
    }

    @Test
    @DisplayName("should refuse to render when the consultation is unknown")
    void shouldDenyRenderConsultationForm_whenConsultationUnknown() throws Exception {
        org.springframework.mock.web.MockHttpServletRequest request = renderRequest("456");
        when(consultationManager.getRequest(loggedInInfo, 456)).thenReturn(null);

        assertThatThrownBy(() -> manager.renderConsultationFormWithAttachments(request,
                new org.springframework.mock.web.MockHttpServletResponse()))
                .isInstanceOf(SecurityException.class);

        verify(consultationManager, never()).renderConsultationForm(any());
    }

    @Test
    @DisplayName("should refuse to render when a reqId parameter names a different consultation than the verified one")
    void shouldDenyRenderConsultationForm_whenReqIdParameterConflicts() throws Exception {
        org.springframework.mock.web.MockHttpServletRequest request = renderRequest("456");
        request.setParameter("reqId", "457");

        assertThatThrownBy(() -> manager.renderConsultationFormWithAttachments(request,
                new org.springframework.mock.web.MockHttpServletResponse()))
                .isInstanceOf(SecurityException.class);

        verifyNoInteractions(consultationManager, attachmentOwnershipService);
    }
}
