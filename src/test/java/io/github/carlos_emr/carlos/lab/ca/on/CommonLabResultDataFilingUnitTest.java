/* SPDX-License-Identifier: AGPL-3.0-or-later */
/* Copyright (c) 2026 CARLOS Contributors */
package io.github.carlos_emr.carlos.lab.ca.on;

import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.QueueDocumentLink;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmProviderRoutingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.*;
import org.mockito.MockedStatic;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Real JDBC commit/rollback boundaries around production batch and DOC filing logic. */
@Tag("unit")
@Tag("lab")
class CommonLabResultDataFilingUnitTest extends CarlosUnitTestBase {
    final SecurityInfoManager security = mock(SecurityInfoManager.class);
    final QueueDocumentLinkDao queues = mock(QueueDocumentLinkDao.class);
    final DocumentDao documents = mock(DocumentDao.class);
    final PatientLabRoutingDao patientRoutingDao = mock(PatientLabRoutingDao.class);
    final ProviderLabRoutingDao routingDao = mock(ProviderLabRoutingDao.class);
    final LoggedInInfo info = mock(LoggedInInfo.class);
    final Map<String, Object> originals = new LinkedHashMap<>();
    JdbcTemplate jdbc;
    JdbcDataSource source;
    MockedStatic<CommonLabResultData> common;
    MockedStatic<IncomingDocumentCapacityResponse> access;
    Runnable afterProviderWrite = () -> { };

    @BeforeEach void fixture() {
        registerMock(SecurityInfoManager.class, security);
        registerMock(PatientLabRoutingDao.class, patientRoutingDao);
        registerMock(ProviderLabRoutingDao.class, routingDao);
        registerMock(QueueDocumentLinkDao.class, queues);
        registerMock(DocumentDao.class, documents);
        for (String field : new String[]{"securityInfoManager", "queueDocumentLinkDao", "patientLabRoutingDao", "providerLabRoutingDao"}) {
            originals.put(field, ReflectionTestUtils.getField(CommonLabResultData.class, field));
        }
        ReflectionTestUtils.setField(CommonLabResultData.class, "patientLabRoutingDao", patientRoutingDao);
        ReflectionTestUtils.setField(CommonLabResultData.class, "providerLabRoutingDao", routingDao);
        ReflectionTestUtils.setField(CommonLabResultData.class, "securityInfoManager", security);
        ReflectionTestUtils.setField(CommonLabResultData.class, "queueDocumentLinkDao", queues);
        when(info.getLoggedInProviderNo()).thenReturn("991001");
        when(security.hasPrivilege(eq(info), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:doc-filing-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
        jdbc = new JdbcTemplate(source);
        registerMock(PlatformTransactionManager.class, new DataSourceTransactionManager(source));
        jdbc.execute("CREATE TABLE owned_document(id INT PRIMARY KEY)");
        jdbc.execute("CREATE TABLE owned_routing(id INT, kind VARCHAR(20), status CHAR(1), PRIMARY KEY(id,kind))");
        jdbc.execute("CREATE TABLE owned_queue(id INT PRIMARY KEY, doc INT, queue_no INT, status CHAR(1))");
        jdbc.execute("INSERT INTO owned_document VALUES(42),(43)");
        jdbc.execute("INSERT INTO owned_routing VALUES(42,'DOC','N'),(42,'HL7','N'),(42,'HRM','N'),(43,'DOC','N'),(42,'Spire','N'),(42,'ALPHA','N'),(42,'TRUENORTH','N')");
        jdbc.execute("INSERT INTO owned_queue VALUES(1,42,1,'A'),(2,42,2,'A'),(3,42,9,'I'),(4,43,1,'A')");
        when(documents.findForPageMutation(anyInt())).thenAnswer(call -> {
            int id = call.getArgument(0);
            jdbc.queryForObject("SELECT id FROM owned_document WHERE id=? FOR UPDATE", Integer.class, id);
            return new Document(id);
        });
        when(queues.getQueueFromDocument(anyInt())).thenAnswer(call -> jdbc.query(
                "SELECT * FROM owned_queue WHERE doc=? ORDER BY id", (row, index) -> {
                    QueueDocumentLink link = new QueueDocumentLink(); link.setId(row.getInt("id"));
                    link.setDocId(row.getInt("doc")); link.setQueueId(row.getInt("queue_no"));
                    link.setStatus(row.getString("status")); return link;
                }, (Integer) call.getArgument(0)));
        doAnswer(call -> { QueueDocumentLink link = call.getArgument(0);
            jdbc.update("UPDATE owned_queue SET status=? WHERE id=?", link.getStatus(), link.getId()); return null;
        }).when(queues).merge(any(QueueDocumentLink.class));
        access = mockStatic(IncomingDocumentCapacityResponse.class);
        access.when(() -> IncomingDocumentCapacityResponse.positiveId(anyString())).thenCallRealMethod();
        access.when(() -> IncomingDocumentCapacityResponse.requireQueueAccess(any(), any(), anyString())).thenCallRealMethod();
        access.when(() -> IncomingDocumentCapacityResponse.mayUseQueue(any(), any(), anyString())).thenCallRealMethod();
        common = mockStatic(CommonLabResultData.class, CALLS_REAL_METHODS);
        common.when(() -> CommonLabResultData.updateReportStatus(anyInt(), anyString(), eq('F'), eq(""), anyString()))
                .thenAnswer(call -> {
                    boolean changed = jdbc.update("UPDATE owned_routing SET status='F' WHERE id=? AND kind=?",
                            (Integer) call.getArgument(0), (String) call.getArgument(4)) == 1;
                    afterProviderWrite.run();
                    return changed;
                });
        // Stubbing a CALLS_REAL_METHODS static runs the real method once, which writes a
        // routing row through the mock. Tests count only their own writes.
        clearInvocations(routingDao);
    }

    @AfterEach void release() {
        if (common != null) common.close();
        if (access != null) access.close();
        originals.forEach((field, value) -> ReflectionTestUtils.setField(CommonLabResultData.class, field, value));
        if (jdbc != null) jdbc.execute("SHUTDOWN");
    }

    private ArrayList<String[]> selections(String... ids) {
        ArrayList<String[]> result = new ArrayList<>();
        for (String id : ids) result.add(new String[]{id, "DOC"});
        return result;
    }
    private String routing(int id, String kind) {
        return jdbc.queryForObject("SELECT status FROM owned_routing WHERE id=? AND kind=?", String.class, id, kind);
    }
    private String queue(int id) { return jdbc.queryForObject("SELECT status FROM owned_queue WHERE id=?", String.class, id); }

    @Test void docFilingCommitsProviderAndAllAccessibleQueuesWhileKeepingHistory() {
        assertThat(CommonLabResultData.fileLabs(selections("42"), info)).isTrue();
        assertThat(routing(42, "DOC")).isEqualTo("F");
        assertThat(routing(42, "HL7")).isEqualTo("N");
        assertThat(queue(1)).isEqualTo("I"); assertThat(queue(2)).isEqualTo("I"); assertThat(queue(3)).isEqualTo("I");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM owned_queue", Integer.class)).isEqualTo(4);
        verify(queues, never()).remove(anyInt());
    }

    @Test void laterQueueFailureRollsBackRealProviderWriteAndEarlierQueueWrite() {
        doAnswer(call -> { QueueDocumentLink link = call.getArgument(0);
            if (link.getId() == 2) throw new IllegalStateException("Injected later queue failure");
            jdbc.update("UPDATE owned_queue SET status=? WHERE id=?", link.getStatus(), link.getId()); return null;
        }).when(queues).merge(any(QueueDocumentLink.class));
        assertThatThrownBy(() -> CommonLabResultData.fileLabs(selections("42"), info))
                .isInstanceOfSatisfying(CommonLabResultData.FilingFailure.class, failure -> assertThat(failure.accepted()).isFalse());
        assertThat(routing(42, "DOC")).isEqualTo("N");
        assertThat(queue(1)).isEqualTo("A"); assertThat(queue(2)).isEqualTo("A");
    }

    @org.junit.jupiter.params.ParameterizedTest
    // A hospital report is not filed through lab routing at all (issue #6990): its shared-number
    // case is below, and its other cases are in CommonLabResultDataHospitalReportUnitTest.
    @org.junit.jupiter.params.provider.ValueSource(strings = {"HL7", "Spire", "ALPHA", "TRUENORTH"})
    void labWithSameNumericIdCannotDeactivateOrDeleteDocumentQueueLinks(String type) {
        ArrayList<String[]> selected = new ArrayList<>(); selected.add(new String[]{"42", type});
        try (var construction = mockConstruction(CommonLabResultData.class,
                (bean, context) -> when(bean.getMatchingLabs("42", type)).thenReturn("42"))) {
            assertThat(CommonLabResultData.fileLabs(selected, "991001")).isTrue();
        }
        assertThat(routing(42, type)).isEqualTo("F"); assertThat(routing(42, "DOC")).isEqualTo("N");
        assertThat(queue(1)).isEqualTo("A"); assertThat(queue(2)).isEqualTo("A");
        verifyNoInteractions(queues, documents);
    }

    /**
     * A hospital report numbered like a document with active queues: filing signs the report off
     * through HRM routing (issue #6990) and leaves that document, its queues and every lab status
     * row as they were.
     */
    @Test void shouldSignOffHospitalReportOnly_whenADocumentWithActiveQueuesSharesItsNumber() {
        HRMDocumentDao reports = mock(HRMDocumentDao.class);
        HrmProviderRoutingService hrmRouting = mock(HrmProviderRoutingService.class);
        registerMock(HRMDocumentDao.class, reports);
        registerMock(HRMDocumentToDemographicDao.class, mock(HRMDocumentToDemographicDao.class));
        registerMock(HRMDocumentToProviderDao.class, mock(HRMDocumentToProviderDao.class));
        registerMock(HrmProviderRoutingService.class, hrmRouting);
        when(reports.findForUpdate(42)).thenReturn(new HRMDocument());
        ArrayList<String[]> selected = new ArrayList<>(); selected.add(new String[]{"42", "HRM"});

        assertThat(CommonLabResultData.fileLabs(selected, info)).isTrue();

        verify(hrmRouting).setSignedOff(eq(42), eq("991001"), eq(1), any(Date.class));
        assertThat(queue(1)).isEqualTo("A"); assertThat(queue(2)).isEqualTo("A"); assertThat(queue(3)).isEqualTo("I");
        assertThat(routing(42, "DOC")).isEqualTo("N"); assertThat(routing(42, "HRM")).isEqualTo("N");
        verifyNoInteractions(queues, documents);
    }

    @Test void providerOnlyDocBatchRefusesBeforeAnyStatusWrite() {
        assertThatThrownBy(() -> CommonLabResultData.fileLabs(selections("42"), "991001")).isInstanceOf(SecurityException.class);
        assertThat(routing(42, "DOC")).isEqualTo("N"); verifyNoInteractions(queues, documents);
    }

    @Test void inaccessibleSecondQueueRejectsBeforeAnyProviderOrQueueMutation() {
        when(security.hasPrivilege(info, "_queue.2", "r", (String) null)).thenReturn(false);
        assertThatThrownBy(() -> CommonLabResultData.fileLabs(selections("42"), info)).isInstanceOf(SecurityException.class);
        assertThat(routing(42, "DOC")).isEqualTo("N"); assertThat(queue(1)).isEqualTo("A");
        verify(documents, never()).findForPageMutation(anyInt());
    }

    @Test void changedPatientAccessAfterWaitingRollsBackBeforeFiling() {
        AtomicInteger checks = new AtomicInteger();
        access.when(() -> IncomingDocumentCapacityResponse.requireStoredDocumentWriteAccess(security, info, "42"))
                .thenAnswer(call -> { if (checks.incrementAndGet() > 1) throw new SecurityException("Access changed while waiting"); return null; });
        assertThatThrownBy(() -> CommonLabResultData.fileLabs(selections("42"), info))
                .isInstanceOfSatisfying(CommonLabResultData.FilingFailure.class, failure -> assertThat(failure.accepted()).isFalse());
        assertThat(checks).hasValue(2); assertThat(routing(42, "DOC")).isEqualTo("N"); assertThat(queue(1)).isEqualTo("A");
    }

    @Test void laterBatchRollbackReportsEarlierCommittedDocumentAsAccepted() {
        doAnswer(call -> { QueueDocumentLink link = call.getArgument(0);
            if (link.getDocId() == 43) throw new IllegalStateException("Second document failed");
            jdbc.update("UPDATE owned_queue SET status=? WHERE id=?", link.getStatus(), link.getId()); return null;
        }).when(queues).merge(any(QueueDocumentLink.class));
        assertThatThrownBy(() -> CommonLabResultData.fileLabs(selections("42", "43"), info))
                .isInstanceOfSatisfying(CommonLabResultData.FilingFailure.class, failure -> assertThat(failure.accepted()).isTrue());
        assertThat(routing(42, "DOC")).isEqualTo("F"); assertThat(queue(1)).isEqualTo("I");
        assertThat(routing(43, "DOC")).isEqualTo("N"); assertThat(queue(4)).isEqualTo("A");
    }

    @Test void malformedLaterSelectionDoesNotCommitEarlierDocument() {
        ArrayList<String[]> selected = selections("42"); selected.add(new String[]{"43", "doc "});
        assertThatThrownBy(() -> CommonLabResultData.fileLabs(selected, info)).isInstanceOf(IllegalArgumentException.class);
        assertThat(routing(42, "DOC")).isEqualTo("N"); verify(documents, never()).findForPageMutation(anyInt());
    }

    @Test void aQueueAddedAfterAdmissionIsRecheckedBeforeItsStatusCanChange() {
        when(security.hasPrivilege(info, "_queue.9", "r", (String) null)).thenReturn(false);
        // Re-stubbing a CALLS_REAL_METHODS static mock invokes its existing Answer during
        // setup. Inject this hook instead, so the new queue appears inside the transaction.
        afterProviderWrite = () -> jdbc.update("UPDATE owned_queue SET status='A' WHERE id=3");
        assertThatThrownBy(() -> CommonLabResultData.fileLabs(selections("42"), info))
                .isInstanceOfSatisfying(CommonLabResultData.FilingFailure.class, failure -> assertThat(failure.accepted()).isFalse());
        assertThat(routing(42, "DOC")).isEqualTo("N"); assertThat(queue(1)).isEqualTo("A"); assertThat(queue(3)).isEqualTo("I");
        verify(queues, never()).merge(any(QueueDocumentLink.class));
    }

    @Test void uncertainCommitRetainsAcceptedOutcomeEvenIfWritesWereCommitted() {
        registerMock(PlatformTransactionManager.class, new DataSourceTransactionManager(source) {
            @Override protected void doCommit(org.springframework.transaction.support.DefaultTransactionStatus status) {
                super.doCommit(status);
                throw new org.springframework.transaction.TransactionSystemException("Commit acknowledgement lost");
            }
        });
        assertThatThrownBy(() -> CommonLabResultData.fileLabs(selections("42"), info))
                .isInstanceOfSatisfying(CommonLabResultData.FilingFailure.class, failure -> assertThat(failure.accepted()).isTrue());
        assertThat(routing(42, "DOC")).isEqualTo("F"); assertThat(queue(1)).isEqualTo("I");
    }
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldCommitOrRollbackAllCmlVersions_whenFilingFailsOnLaterVersion(boolean fail) {
        jdbc.execute("INSERT INTO owned_routing VALUES(41,'CML','N'),(42,'CML','N')");
        AtomicInteger writes = new AtomicInteger();
        afterProviderWrite = () -> { if (writes.incrementAndGet() == 2 && fail) throw new IllegalStateException("injected failure"); };
        ArrayList<String[]> selected = new ArrayList<>(); selected.add(new String[]{"42", "CML"});
        try (var construction = mockConstruction(CommonLabResultData.class,
                (bean, context) -> when(bean.getMatchingLabsForMutation("42", "CML")).thenReturn("41,42"))) {
            if (fail) assertThatThrownBy(() -> CommonLabResultData.fileLabs(selected, "991001"))
                    .isInstanceOf(CommonLabResultData.FilingFailure.class);
            else assertThat(CommonLabResultData.fileLabs(selected, "991001")).isTrue();
        }
        assertThat(routing(41, "CML")).isEqualTo(fail ? "N" : "F");
        assertThat(routing(42, "CML")).isEqualTo(fail ? "N" : "F");
    }

    @Test void shouldRefuseWholeBatchBeforeWriting_whenCmlChainIsAmbiguous() {
        ArrayList<String[]> selected = selections("42"); selected.add(new String[]{"99", "CML"});
        try (var construction = mockConstruction(CommonLabResultData.class,
                (bean, context) -> when(bean.getMatchingLabsForMutation("99", "CML"))
                        .thenThrow(new IllegalStateException("ambiguous chain")))) {
            assertThatThrownBy(() -> CommonLabResultData.fileLabs(selected, info)).isInstanceOf(IllegalStateException.class);
        }
        assertThat(routing(42, "DOC")).isEqualTo("N");
        assertThat(queue(1)).isEqualTo("A");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldCommitOrRollbackWholeForward_whenLaterVersionFails(boolean fail) {
        when(patientRoutingDao.findByLabNoAndLabTypeForUpdate(anyInt(), eq("CML"))).thenAnswer(inv ->
                java.util.List.of(new io.github.carlos_emr.carlos.commn.model.PatientLabRouting(inv.getArgument(0), "CML", 101)));
        when(security.hasPrivilege(info, "_lab", "w", "101")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(info, 101)).thenReturn(true);
        jdbc.execute("CREATE TABLE forwarded(id INT PRIMARY KEY)");
        var attemptedVersions = new ArrayList<Integer>();
        ArrayList<String[]> selected = new ArrayList<>(); selected.add(new String[]{"42", "CML"});
        try (var lookup = mockConstruction(CommonLabResultData.class,
                (bean, context) -> when(bean.getMatchingLabsForMutation("42", "CML")).thenReturn("41,42"));
             var routing = mockConstruction(io.github.carlos_emr.carlos.lab.ca.all.upload.ProviderLabRouting.class,
                (bean, context) -> doAnswer(call -> {
                    int id = call.getArgument(0);
                    jdbc.update("INSERT INTO forwarded VALUES(?)", id);
                    attemptedVersions.add(id);
                    if (fail && id == 42) throw new IllegalStateException("injected failure");
                    return null;
                }).when(bean).routeMagic(anyInt(), anyString(), eq("CML")))) {
            assertThat(CommonLabResultData.updateLabRouting(selected, new String[]{"991002"}, info)).isEqualTo(!fail);
        }
        assertThat(attemptedVersions).containsExactly(41, 42);
        assertThat(jdbc.queryForList("SELECT id FROM forwarded ORDER BY id", Integer.class))
                .containsExactlyElementsOf(fail ? java.util.List.of() : java.util.List.of(41, 42));
    }

    @Test void shouldRefuseForwardBeforeWriting_whenLaterSelectedChainIsAmbiguous() {
        ArrayList<String[]> selected = new ArrayList<>();
        selected.add(new String[]{"42", "DOC"}); selected.add(new String[]{"99", "CML"});
        try (var lookup = mockConstruction(CommonLabResultData.class, (bean, context) -> {
                when(bean.getMatchingLabs("42", "DOC")).thenReturn("42");
                when(bean.getMatchingLabsForMutation("99", "CML")).thenThrow(new IllegalStateException("ambiguous chain"));
             });
             var routing = mockConstruction(io.github.carlos_emr.carlos.lab.ca.all.upload.ProviderLabRouting.class)) {
            assertThat(CommonLabResultData.updateLabRouting(selected, new String[]{"991002"}, info)).isFalse();
            assertThat(routing.constructed()).isEmpty();
        }
    }


    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"CML", "MDS", "BCP", "Spire", "HL7", "ALPHA", "TRUENORTH"})
    void shouldRefuseAComment_whenAnyLockedPatientIsRestricted(String type) {
        var route = new io.github.carlos_emr.carlos.commn.model.PatientLabRouting(42, type, 101);
        when(patientRoutingDao.findByLabNoAndLabTypeForUpdate(42, type)).thenReturn(java.util.List.of(route));
        when(security.hasPrivilege(info, "_lab", "w", "101")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(info, 101)).thenReturn(false);
        assertThatThrownBy(() -> CommonLabResultData.commentOnReviewedReport(42, info, 'A', "synthetic", type))
                .isInstanceOf(SecurityException.class);
        verify(routingDao).lockRoutingReport(42);
        verify(patientRoutingDao).findByLabNoAndLabTypeForUpdate(42, type);
    }

    private void reviewDocument(boolean comment) {
        if (comment) CommonLabResultData.commentOnReviewedReport(42, info, 'A', "synthetic", "DOC");
        else CommonLabResultData.updateReviewedReportStatus(42, info, 'A', "synthetic", "DOC", false, null);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldRefuseReviewOfADocument_whenAccessIsLostWhileWaiting(boolean comment) {
        access.when(() -> IncomingDocumentCapacityResponse.requireStoredDocumentWriteAccess(security, info, "42"))
                .thenAnswer(call -> {
                    verify(documents).findForPageMutation(42);
                    throw new SecurityException("Access changed while waiting");
                });
        assertThatThrownBy(() -> reviewDocument(comment)).isInstanceOf(SecurityException.class);
        verify(routingDao, never()).persist(any());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldRefuseReviewOfADocument_fromAnActiveQueueTheUserMayNotOpen(boolean comment) {
        when(security.hasPrivilege(info, "_queue.2", "r", (String) null)).thenReturn(false);
        assertThatThrownBy(() -> reviewDocument(comment)).isInstanceOf(SecurityException.class);
        verify(routingDao, never()).persist(any());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldReviewADocument_whoseOtherQueueIsInactive(boolean comment) {
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao.class);
        when(security.hasPrivilege(info, "_queue.9", "r", (String) null)).thenReturn(false);
        reviewDocument(comment);
        verify(routingDao).persist(argThat((io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel routing) ->
                "991001".equals(routing.getProviderNo()) && "synthetic".equals(routing.getComment())));
    }

    /**
     * An unmatched lab (never matched, or unlinked to the UNMATCHED sentinel) has no chart to
     * check. labDisplay offers acknowledge and comment on it, and the inbox offers File, under
     * role-level _lab write; none of them may ask for a patient-specific privilege.
     */
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldAcknowledgeAndCommentOnUnmatchedLab_withRoleLevelLabWrite(boolean unlinked) {
        when(patientRoutingDao.findByLabNoAndLabTypeForUpdate(42, "MDS")).thenReturn(unlinked
                ? java.util.List.of(new io.github.carlos_emr.carlos.commn.model.PatientLabRouting(
                        42, "MDS", PatientLabRoutingDao.UNMATCHED))
                : java.util.List.of());
        try (var lookup = mockConstruction(CommonLabResultData.class)) {
            CommonLabResultData.updateReviewedReportStatus(42, info, 'A', "", "MDS", false, null);
        }
        assertThat(CommonLabResultData.commentOnReviewedReport(42, info, 'A', "synthetic", "MDS")).isTrue();

        verify(routingDao, times(2)).persist(any(io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel.class));
        verify(security, atLeastOnce()).hasPrivilege(info, "_lab", "w", (String) null);
        verify(security, never()).hasPrivilege(eq(info), eq("_lab"), anyString(), argThat((String chart) -> chart != null));
        verify(security, never()).isAllowedAccessToPatientRecord(any(), anyInt());
    }

    @Test
    void shouldFileUnmatchedLab_withRoleLevelLabWrite() {
        ArrayList<String[]> selected = new ArrayList<>();
        selected.add(new String[]{"42", "HL7"});
        try (var lookup = mockConstruction(CommonLabResultData.class)) {
            assertThat(CommonLabResultData.fileLabs(selected, info)).isTrue();
        }
        assertThat(routing(42, "HL7")).isEqualTo("F");
    }

    @Test
    void shouldRefuseUnmatchedLabReview_withoutRoleLevelLabWrite() {
        when(security.hasPrivilege(info, "_lab", "w", (String) null)).thenReturn(false);
        assertThatThrownBy(() -> CommonLabResultData.commentOnReviewedReport(42, info, 'A', "synthetic", "MDS"))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_lab)");
        verify(routingDao, never()).persist(any());
    }

    @Test
    void shouldRefuseComment_whenUnmatchedRowSitsBesideStoredPatient() {
        when(patientRoutingDao.findByLabNoAndLabTypeForUpdate(42, "MDS")).thenReturn(java.util.List.of(
                new io.github.carlos_emr.carlos.commn.model.PatientLabRouting(42, "MDS", PatientLabRoutingDao.UNMATCHED),
                new io.github.carlos_emr.carlos.commn.model.PatientLabRouting(42, "MDS", 101)));
        assertThatThrownBy(() -> CommonLabResultData.commentOnReviewedReport(42, info, 'A', "synthetic", "MDS"))
                .isInstanceOf(SecurityException.class);
        verify(routingDao, never()).persist(any());
    }

    @Test
    void shouldReportNotAccepted_whenOwnershipChangesAfterPreflight() {
        var route = new io.github.carlos_emr.carlos.commn.model.PatientLabRouting(42, "HL7", 101);
        // Reassigned to a chart the filer cannot open while the batch waited for its locks.
        when(patientRoutingDao.findByLabNoAndLabTypeForUpdate(42, "HL7")).thenReturn(java.util.List.of(route))
                .thenReturn(java.util.List.of(new io.github.carlos_emr.carlos.commn.model.PatientLabRouting(42, "HL7", 202)));
        when(security.hasPrivilege(info, "_lab", "w", "101")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(info, 101)).thenReturn(true);
        ArrayList<String[]> selected = new ArrayList<>();
        selected.add(new String[]{"42", "HL7"});
        try (var lookup = mockConstruction(CommonLabResultData.class,
                (bean, context) -> when(bean.getMatchingLabs("42", "HL7")).thenReturn("42"))) {
            assertThatThrownBy(() -> CommonLabResultData.fileLabs(selected, info))
                    .isInstanceOfSatisfying(CommonLabResultData.FilingFailure.class,
                            failure -> assertThat(failure.accepted()).isFalse());
        }
        assertThat(routing(42, "HL7")).isEqualTo("N");
    }

    @Test
    void shouldRefuseForwardBeforeWriting_whenAReportMovedChartsWhileWaitingForTheLock() {
        var selected = new ArrayList<String[]>();
        selected.add(new String[]{"42", "HL7"});
        when(patientRoutingDao.findDemographicNosByLabTypeAndLabNos("HL7", java.util.List.of(41, 42)))
                .thenReturn(java.util.Map.of(41, java.util.Set.of(101), 42, java.util.Set.of(202)));
        try (var lookup = mockConstruction(CommonLabResultData.class,
                (bean, context) -> when(bean.getMatchingLabs("42", "HL7")).thenReturn("41,42"));
             var routing = mockConstruction(io.github.carlos_emr.carlos.lab.ca.all.upload.ProviderLabRouting.class)) {
            assertThatThrownBy(() -> CommonLabResultData.updateLabRouting(selected, new String[]{"991002"}, info))
                    .isInstanceOf(io.github.carlos_emr.carlos.lab.service.LabAssignmentReviewService.Changed.class);
            assertThat(routing.constructed()).isEmpty();
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {0, 101})
    void shouldForwardBothVersions_whenAnEligibleCorrectionIsStillOnTheSameChartOrUnmatched(int correctionChart) {
        var selected = new ArrayList<String[]>();
        selected.add(new String[]{"42", "HL7"});
        when(patientRoutingDao.findDemographicNosByLabTypeAndLabNos("HL7", java.util.List.of(41, 42)))
                .thenReturn(java.util.Map.of(41, java.util.Set.of(101), 42, java.util.Set.of(correctionChart)));
        when(patientRoutingDao.findByLabNoAndLabTypeForUpdate(anyInt(), eq("HL7"))).thenAnswer(inv -> {
            int id = inv.getArgument(0);
            return java.util.List.of(new io.github.carlos_emr.carlos.commn.model.PatientLabRouting(
                    id, "HL7", id == 41 ? 101 : correctionChart));
        });
        when(security.isAllowedAccessToPatientRecord(info, 101)).thenReturn(true);
        try (var lookup = mockConstruction(CommonLabResultData.class,
                (bean, context) -> when(bean.getMatchingLabs("42", "HL7")).thenReturn("41,42"));
             var routing = mockConstruction(io.github.carlos_emr.carlos.lab.ca.all.upload.ProviderLabRouting.class)) {
            assertThat(CommonLabResultData.updateLabRouting(selected, new String[]{"991002"}, info)).isTrue();
            verify(routing.constructed().getFirst()).routeMagic(41, "991002", "HL7");
            verify(routing.constructed().getFirst()).routeMagic(42, "991002", "HL7");
        }
    }
}
