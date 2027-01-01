/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mds.pageUtil;

import java.lang.reflect.Field;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.TableModificationDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmProviderRoutingService;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.service.CommonLabResultWriteService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Whose chart an acknowledgement is logged under when a second user moves the document to another patient at the same time.
 *
 * <p>The move waits for the lock of the document and is stored between the commit of the review and its audit entry. The
 * provider has read the document in the chart of the first patient.</p>
 *
 * @since 2026-12-31
 */
@Tag("integration")
@Tag("document")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Isolated("Binds the static DAOs of CommonLabResultData to the real test context")
@DisplayName("The patient of an acknowledgement while the document moves to another chart")
class ReportAcknowledgementPatientIntegrationTest extends CarlosTestBase {

    private static final String REVIEWER = "999998";

    @Autowired PlatformTransactionManager transactions;
    @Autowired DocumentDao documents;
    @Autowired CtlDocumentDao links;
    @Autowired PatientLabRoutingDao patients;
    @Autowired ProviderLabRoutingDao providers;
    @Autowired QueueDocumentLinkDao queues;
    @PersistenceContext(unitName = "entityManagerFactory") EntityManager em;

    private final Map<Field, Object> staticDaos = new LinkedHashMap<>();
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final AtomicBoolean moving = new AtomicBoolean();
    private TransactionTemplate tx;
    private LoggedInInfo reviewer;
    private int document;
    private int readIn;
    private int movedTo;

    @BeforeEach
    void storeDocument() throws Exception {
        bind("patientLabRoutingDao", patients);
        bind("providerLabRoutingDao", providers);
        bind("queueDocumentLinkDao", queues);
        bind("securityInfoManager", security);
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        // The rights are checked under the lock of the document, so the other user has to wait from here on.
        when(security.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenAnswer(call -> {
            if (moving.compareAndSet(false, true)) moveInAnotherTransaction();
            return true;
        });
        Provider provider = new Provider();
        provider.setProviderNo(REVIEWER);
        reviewer = new LoggedInInfo();
        reviewer.setLoggedInProvider(provider);

        tx = new TransactionTemplate(transactions);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        tx.executeWithoutResult(status -> {
            em.createNativeQuery("CREATE TABLE IF NOT EXISTS providerLabRoutingLock (lab_no INT PRIMARY KEY)").executeUpdate();
            readIn = storePatient("First");
            movedTo = storePatient("Second");
            Document stored = new Document();
            stored.setDocfilename("FAKE.pdf");
            stored.setDocdesc("FAKE document");
            stored.setDoctype("Lab");
            stored.setStatus('A');
            stored.setDoccreator(REVIEWER);
            stored.setResponsible(REVIEWER);
            stored.setContenttype("application/pdf");
            stored.setPublic1(0);
            stored.setNumberofpages(1);
            stored.setRestrictToProgram(false);
            documents.persist(stored);
            em.flush();
            document = stored.getId();
            file(readIn);
            ProviderLabRoutingModel inbox = new ProviderLabRoutingModel();
            inbox.setLabNo(document);
            inbox.setLabType("DOC");
            inbox.setProviderNo(REVIEWER);
            inbox.setStatus("N");
            inbox.setTimestamp(new Date());
            providers.persist(inbox);
        });
    }

    @AfterEach
    void removeDocument() throws Exception {
        try {
            tx.executeWithoutResult(status -> {
                unfile();
                em.createQuery("delete from ProviderLabRoutingModel p where p.labType='DOC' and p.labNo=?1").setParameter(1, document)
                        .executeUpdate();
                em.createNativeQuery("delete from providerLabRoutingLock where lab_no=?1").setParameter(1, document).executeUpdate();
                documents.remove(document);
                for (int patient : new int[] {readIn, movedTo}) em.remove(em.find(Demographic.class, patient));
            });
        } finally {
            for (var entry : staticDaos.entrySet()) entry.getKey().set(null, entry.getValue());
        }
    }

    @Test
    @DisplayName("should log the button Acknowledge under the patient whose chart had the document")
    void shouldLogTheChartThatWasRead_whenTheButtonAcknowledges() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/oscarMDS/UpdateStatus");
        try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
            newController(ReportStatusUpdateController.class, reportWrites()).updateStatus(
                    new ReportReviewForm(document, "DOC", "A", "", null, "yes"), reviewer, request, new MockHttpServletResponse());

            assertAcknowledgedAndMoved();
            log.verify(() -> LogAction.addLog(REVIEWER, LogConst.ACK, LogConst.CON_HL7_LAB, String.valueOf(document), "127.0.0.1",
                    String.valueOf(readIn)));
        }
    }

    @Test
    @DisplayName("should log a macro that acknowledges under the patient whose chart had the document")
    void shouldLogTheChartThatWasRead_whenAMacroAcknowledges() throws Exception {
        UserProperty macros = new UserProperty();
        macros.setValue("[{\"name\": \"FAKE macro\", \"acknowledge\": {\"comment\": \"\"}}]");
        UserPropertyDAO preferences = mock(UserPropertyDAO.class);
        when(preferences.getProp(REVIEWER, UserProperty.LAB_MACRO_JSON)).thenReturn(macros);
        LabMacroForm macro = new LabMacroForm("FAKE macro", String.valueOf(document), "DOC", null, null);
        try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
            newController(ReportStatusUpdateController.class, preferences, reportWrites())
                    .runMacro(macro, reviewer, new MockHttpServletResponse());

            assertAcknowledgedAndMoved();
            log.verify(() -> LogAction.addLogSynchronous(reviewer, LogConst.ACK, LogConst.CON_DOCUMENT, String.valueOf(document),
                    String.valueOf(readIn), "labType=DOC"));
        }
    }

    @Test
    @DisplayName("should log no patient for a document that is in no chart")
    void shouldLogNoPatient_whenTheDocumentIsInNoChart() throws Exception {
        moving.set(true);
        tx.executeWithoutResult(status -> {
            unfile();
            links.persist(link(-1));
        });
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/oscarMDS/UpdateStatus");
        try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
            newController(ReportStatusUpdateController.class, reportWrites()).updateStatus(
                    new ReportReviewForm(document, "DOC", "A", "", null, "yes"), reviewer, request, new MockHttpServletResponse());

            log.verify(() -> LogAction.addLog(REVIEWER, LogConst.ACK, LogConst.CON_HL7_LAB, String.valueOf(document), "127.0.0.1",
                    (String) null));
        }
    }

    private CommonLabResultWriteService reportWrites() {
        return new CommonLabResultWriteService(
                patients, providers, queues, documents, links,
                applicationContext.getBean(HRMDocumentDao.class),
                applicationContext.getBean(HRMDocumentToDemographicDao.class),
                applicationContext.getBean(HRMDocumentToProviderDao.class),
                applicationContext.getBean(HrmProviderRoutingService.class),
                security,
                applicationContext.getBean(TableModificationDao.class),
                transactions);
    }

    private void moveInAnotherTransaction() {
        CompletableFuture<Void> move = CompletableFuture.runAsync(() -> tx.executeWithoutResult(status -> {
            documents.findForPageMutation(document);
            unfile();
            file(movedTo);
        }));
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void beforeCommit(boolean readOnly) {
                assertThat(move).isNotDone();
            }

            @Override
            public void afterCommit() {
                move.orTimeout(10, TimeUnit.SECONDS).join();
            }
        });
    }

    private void assertAcknowledgedAndMoved() {
        tx.executeWithoutResult(status -> {
            assertThat(providers.findByLabNoAndLabTypeAndProviderNo(document, "DOC", REVIEWER)).singleElement()
                    .satisfies(row -> assertThat(row.getStatus()).isEqualTo("A"));
            assertThat(links.getCtrlDocument(document).getId().getModuleId()).isEqualTo(movedTo);
        });
    }

    private void file(int patient) {
        links.persist(link(patient));
        patients.persist(new PatientLabRouting(document, "DOC", patient));
    }

    private CtlDocument link(int patient) {
        CtlDocument link = new CtlDocument();
        link.setId(new CtlDocumentPK("demographic", patient, document));
        link.setStatus("A");
        return link;
    }

    private void unfile() {
        em.createQuery("delete from PatientLabRouting p where p.labType='DOC' and p.labNo=?1").setParameter(1, document).executeUpdate();
        em.createQuery("delete from CtlDocument c where c.id.documentNo=?1").setParameter(1, document).executeUpdate();
    }

    private int storePatient(String firstName) {
        Demographic patient = Demographic.create("FAKE-Moved", firstName, "U", "01", "01", "1980", "", "");
        patient.setPrefName("");
        em.persist(patient);
        return patient.getDemographicNo();
    }

    private void bind(String field, Object bean) throws ReflectiveOperationException {
        Field dao = CommonLabResultData.class.getDeclaredField(field);
        dao.setAccessible(true);
        staticDaos.put(dao, dao.get(null));
        dao.set(null, bean);
    }
}
