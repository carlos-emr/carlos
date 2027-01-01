/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oceanEReferal.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDao;
import io.github.carlos_emr.carlos.commn.model.ConsultDocs;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService;
import io.github.carlos_emr.carlos.documentManager.AttachmentSelectionAccess;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManagerImpl;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.managers.FormsManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Changing the attachments of an Ocean referral with the real writers and committed transactions, so
 * that a half saved selection would stay in the tables.
 *
 * @since 2026-12-25
 */
@DisplayName("Ocean referral: change of the attachments")
@Tag("integration")
@Tag("update")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class OceanEReferralAttachmentEditIntegrationTest extends CarlosTestBase {

    private static final int HL7_LAB = 97_120_001;
    private static final int SHARED_NUMBER = 97_120_002;
    private static final int MDS_LAB = 97_120_003;
    private static final int LAB_OF_ANOTHER_PATIENT = 97_120_004;

    @Autowired private ConsultationRequestDao requests;
    @Autowired private EReferAttachmentDao batches;
    @Autowired private PlatformTransactionManager transactions;
    @PersistenceContext private EntityManager entities;

    private final LoggedInInfo clinician = mock(LoggedInInfo.class);
    private final DocumentAttachmentManagerImpl manager = spy(new DocumentAttachmentManagerImpl());
    private SecurityInfoManager security;
    private TransactionTemplate tx;
    private int patient;
    private int document;
    private int referral;

    @BeforeEach
    void commitAReferralWithRecordsToAttach() {
        tx = new TransactionTemplate(transactions);
        security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(eq(clinician), anyString(), anyString(), anyInt())).thenReturn(true);
        when(security.hasPrivilege(eq(clinician), anyString(), anyString(), (String) any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(eq(clinician), anyInt())).thenReturn(true);
        when(clinician.getLoggedInProviderNo()).thenReturn("999998");
        ReflectionTestUtils.setField(manager, "securityInfoManager", security);
        tx.executeWithoutResult(status -> {
            Demographic person = new Demographic();
            person.setFirstName("FAKE-Ocean");
            person.setLastName("FAKE-Referral");
            person.setSex("F");
            person.setYearOfBirth("1970");
            person.setMonthOfBirth("01");
            person.setDateOfBirth("01");
            person.setPatientStatus("AC");
            person.setProviderNo("999998");
            entities.persist(person);
            patient = person.getDemographicNo();

            Document stored = new Document();
            stored.setDocdesc("FAKE letter");
            stored.setDocfilename("FAKE-letter.pdf");
            stored.setDoccreator("999998");
            stored.setResponsible("999998");
            stored.setStatus('A');
            stored.setContenttype("application/pdf");
            stored.setUpdatedatetime(new Date());
            stored.setObservationdate(new Date());
            entities.persist(stored);
            document = stored.getDocumentNo();
            CtlDocument link = new CtlDocument();
            link.setId(new CtlDocumentPK("demographic", patient, document));
            link.setStatus("A");
            entities.persist(link);

            entities.persist(new PatientLabRouting(HL7_LAB, "HL7", patient));
            entities.persist(new PatientLabRouting(SHARED_NUMBER, "HL7", patient));
            entities.persist(new PatientLabRouting(SHARED_NUMBER, "MDS", patient));
            entities.persist(new PatientLabRouting(MDS_LAB, "MDS", patient));
            entities.persist(new PatientLabRouting(LAB_OF_ANOTHER_PATIENT, "HL7", patient + 1));

            ConsultationRequest request = new ConsultationRequest();
            request.setDemographicId(patient);
            requests.persist(request);
            referral = request.getId();
        });
    }

    @AfterEach
    void removeTheCommittedRecords() {
        tx.executeWithoutResult(status -> {
            entities.createQuery("DELETE FROM EReferAttachmentData d WHERE d.eReferAttachment.id IN "
                    + "(SELECT a.id FROM EReferAttachment a WHERE a.demographicNo = :patient)")
                    .setParameter("patient", patient).executeUpdate();
            entities.createQuery("DELETE FROM EReferAttachment a WHERE a.demographicNo = :patient")
                    .setParameter("patient", patient).executeUpdate();
            entities.createQuery("DELETE FROM ConsultDocs c WHERE c.requestId = :referral")
                    .setParameter("referral", referral).executeUpdate();
            entities.createQuery("DELETE FROM PatientLabRouting r WHERE r.labNo BETWEEN :first AND :last")
                    .setParameter("first", HL7_LAB).setParameter("last", LAB_OF_ANOTHER_PATIENT).executeUpdate();
            entities.createQuery("DELETE FROM CtlDocument c WHERE c.id.documentNo = :document")
                    .setParameter("document", document).executeUpdate();
            entities.remove(entities.find(Document.class, document));
            entities.remove(entities.find(ConsultationRequest.class, referral));
            entities.remove(entities.find(Demographic.class, patient));
        });
    }

    @Test
    void shouldSaveAndQueueTheLab_whenItsNumberAlsoExistsInAnotherLabSystem() throws Exception {
        MockHttpServletResponse response = change("D" + document + "|LHL7:" + SHARED_NUMBER + "|");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(attached()).containsExactly("D" + document, "LHL7:" + SHARED_NUMBER);
        assertThat(waitingForOcean()).containsExactly("D" + document, "L" + SHARED_NUMBER);
    }

    @Test
    void shouldReplaceTheAttachments_whenOneIsTakenOffAndAnotherAdded() throws Exception {
        change("D" + document + "|LHL7:" + HL7_LAB + "|");

        MockHttpServletResponse response = change("LHL7:" + HL7_LAB + "|LHL7:" + SHARED_NUMBER + "|");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(attached()).containsExactly("LHL7:" + HL7_LAB, "LHL7:" + SHARED_NUMBER);
        assertThat(waitingForOcean()).containsExactly("L" + HL7_LAB, "L" + SHARED_NUMBER);
    }

    @ParameterizedTest
    @ValueSource(strings = {"L" + MDS_LAB, "LMDS:" + MDS_LAB, "LMDS:" + SHARED_NUMBER})
    void shouldRefuseWithTheReasonAndSaveNothing_whenALabIsNotFromHl7(String lab) throws Exception {
        MockHttpServletResponse response = change("D" + document + "|" + lab + "|");

        assertRefused(response, "labs that are not marked HL7");
    }

    @ParameterizedTest
    @ValueSource(strings = {"L" + SHARED_NUMBER, "LHL7:" + LAB_OF_ANOTHER_PATIENT, "D99999991"})
    void shouldRefuseWithTheReasonAndSaveNothing_whenARecordCannotBeUsed(String record) throws Exception {
        MockHttpServletResponse response = change("D" + document + "|" + record + "|");

        assertRefused(response, "does not belong to this patient");
    }

    @Test
    void shouldSaveNothing_whenTheLastKindOfAttachmentIsRefusedWhileSaving() throws Exception {
        // The selection can change between the check and the save, so the save checks again.
        doThrow(new IllegalArgumentException("Attachment does not belong to this patient")).when(manager)
                .attachToConsult(any(), eq(DocumentType.HRM), any(), any(), any(), any(), any());

        MockHttpServletResponse response = change("D" + document + "|LHL7:" + HL7_LAB + "|");

        assertRefused(response, "does not belong to this patient");
    }

    private void assertRefused(MockHttpServletResponse response, String reason) throws Exception {
        assertThat(attached()).isEmpty();
        assertThat(waitingForOcean()).isEmpty();
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentType()).isEqualTo("text/plain; charset=UTF-8");
        assertThat(response.getContentAsString()).contains(reason);
    }

    private MockHttpServletResponse change(String documents) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/encounter/eReferEdit");
        request.setParameter("demographicNo", String.valueOf(patient));
        request.setParameter("requestId", String.valueOf(referral));
        request.setParameter("documents", documents);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), clinician);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AttachmentOwnershipService ownership = mock(AttachmentOwnershipService.class);
        when(ownership.consultationRequestBelongsToDemographic(referral, patient)).thenReturn(true);
        var access = new AttachmentSelectionAccess(security, applicationContext.getBean(DocumentDao.class),
                applicationContext.getBean(EFormDataDao.class),
                applicationContext.getBean(HRMDocumentToDemographicDao.class), mock(FormsManager.class));
        ReflectionTestUtils.setField(manager, "consultDocsDao",
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao.class));
        ReflectionTestUtils.setField(manager, "eFormDocsDao",
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.EFormDocsDao.class));
        ReflectionTestUtils.setField(manager, "attachmentSelectionAccess", access);
        ReflectionTestUtils.setField(manager, "demographicDao",
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class));
        ReflectionTestUtils.setField(manager, "transactionManager", transactions);
        ReflectionTestUtils.setField(manager, "consultationRequestDao", requests);
        ReflectionTestUtils.setField(manager, "consultationManager",
                mock(io.github.carlos_emr.carlos.managers.ConsultationManager.class));
        ReflectionTestUtils.setField(manager, "eFormDataDao",
                applicationContext.getBean(EFormDataDao.class));
        ReflectionTestUtils.setField(manager, "patientLabRoutingDao",
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao.class));
        ReflectionTestUtils.setField(manager, "eReferAttachmentDao", batches);
        ReflectionTestUtils.setField(manager, "eReferAttachmentDataDao",
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDataDao.class));
        try (var beans = mockStatic(SpringUtils.class, CALLS_REAL_METHODS)) {
            beans.when(() -> SpringUtils.getBean(AttachmentSelectionAccess.class)).thenReturn(access);
            PageRequests.call(new OceanEReferralAttachmentController(security, ownership,
                    new OceanEReferralAttachmentService(manager, batches, transactions)), "edit", request, response);
        }
        return response;
    }

    private List<String> attached() {
        return tx.execute(status -> entities.createQuery(
                        "SELECT c FROM ConsultDocs c WHERE c.requestId = :referral AND c.deleted IS NULL", ConsultDocs.class)
                .setParameter("referral", referral).getResultStream()
                .map(row -> row.getDocType() + (row.getLabType() == null ? "" : row.getLabType() + ":") + row.getDocumentNo())
                .sorted().toList());
    }

    private List<String> waitingForOcean() {
        return tx.execute(status -> entities.createQuery(
                        "SELECT CONCAT(d.labType, d.labId) FROM EReferAttachmentData d "
                                + "WHERE d.eReferAttachment.demographicNo = :patient AND d.eReferAttachment.archived = false",
                        String.class)
                .setParameter("patient", patient).getResultStream().sorted().toList());
    }
}
