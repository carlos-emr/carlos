/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.dxresearch.service;

import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DxDao;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock;
import io.github.carlos_emr.carlos.commn.model.DxAssociation;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.Date;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Real chart and rebuild commits on H2 and MariaDB. Limit the rebuild to this fixture's patients. */
@Tag("integration")
@Tag("dao")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class DxAssociationRebuildDaoIntegrationTest extends CarlosTestBase {
    private static final int PATIENT = 7137000;
    private static final int COUNT = 12;
    @Autowired private PlatformTransactionManager transactions;
    @Autowired private DxresearchDAO registry;
    @Autowired private DxDao associations;
    @Autowired @Qualifier("CaseManagementIssueDAO") private CaseManagementIssueDAO issues;
    @Autowired @Qualifier("IssueDAO") private IssueDAO issueDao;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager em;

    private final LoggedInInfo user = new LoggedInInfo();
    @Autowired @Qualifier("caseManagementManager") private CaseManagementManager charts;
    private final CasemgmtNoteLock[] locks = new CasemgmtNoteLock[COUNT];
    private final CountDownLatch deleting = new CountDownLatch(1);
    private final CountDownLatch read = new CountDownLatch(1);
    private final CountDownLatch resume = new CountDownLatch(1);
    private TransactionTemplate chart;
    private DxAssociationRebuildService rebuild;
    private Long issueId;
    private Integer associationId;

    @BeforeEach
    void prepare() {
        chart = new TransactionTemplate(transactions);
        chart.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        user.setLoggedInProvider(new Provider("FAKE"));
        user.setIp("127.0.0.1");
        chart.executeWithoutResult(status -> {
            Issue issue = new Issue();
            issue.setCode("DX7137");
            issue.setType("icd9");
            issue.setDescription("Fake issue");
            issue.setRole("doctor");
            issue.setUpdate_date(new Date());
            issue.setSortOrderId(1);
            // The rebuild reads through the cached catalogue. A recreated test schema can
            // reuse an ID still cached from a previous fixture in this JVM.
            issueDao.saveIssue(issue);
            issueId = issue.getId();
            DxAssociation mapping = new DxAssociation();
            mapping.setCodeType(issue.getType());
            mapping.setCode(issue.getCode());
            mapping.setDxCodeType("icd10");
            mapping.setDxCode("E11");
            mapping.setUpdateDate(new Date());
            em.persist(mapping);
            associationId = mapping.getId();
            patients().forEach(patient -> {
                save(patient, true);
                CasemgmtNoteLock lock = new CasemgmtNoteLock();
                lock.setDemographicNo(patient);
                lock.setProviderNo("FAKE");
                lock.setNoteId((long) patient);
                lock.setSessionId("FAKE-7137-" + patient);
                lock.setLockAcquired(new Date());
                em.persist(lock);
                locks[patient - PATIENT] = lock;
            });
        });

        DxresearchDAO scoped = mock(DxresearchDAO.class);
        when(scoped.findAssociationEntries()).thenAnswer(call -> registry.findAssociationEntries().stream()
                .filter(row -> row.demographicNo() >= PATIENT && row.demographicNo() < PATIENT + COUNT).toList());
        doAnswer(call -> {
            deleting.countDown();
            registry.removeAssociationEntries(call.getArgument(0));
            return null;
        }).when(scoped).removeAssociationEntries(anyCollection());
        CaseManagementIssueDAO scopedIssues = mock(CaseManagementIssueDAO.class);
        when(scopedIssues.getAllCertainIssues()).thenAnswer(call -> issues.getAllCertainIssues().stream()
                .filter(issue -> issueId.equals(issue.getIssue_id())).toList());
        when(scopedIssues.getIssuesByDemographic(anyString())).thenAnswer(call -> {
            String patient = call.getArgument(0);
            List<CaseManagementIssue> result = issues.getIssuesByDemographic(patient);
            if (patient.equals(String.valueOf(PATIENT + COUNT - 1))) {
                read.countDown();
                await(resume);
            }
            return result;
        });
        rebuild = new DxAssociationRebuildService(scopedIssues, issueDao, associations, scoped, charts, transactions);
    }

    @AfterEach
    void discardFixture() {
        chart.executeWithoutResult(status -> {
            for (CasemgmtNoteLock lock : locks) {
                if (lock != null) {
                    em.createQuery("delete from CasemgmtNoteLock l where l.id = ?1").setParameter(1, lock.getId()).executeUpdate();
                }
            }
            em.createQuery("delete from Dxresearch d where d.demographicNo >= ?1 and d.demographicNo < ?2")
                    .setParameter(1, PATIENT).setParameter(2, PATIENT + COUNT).executeUpdate();
            em.createQuery("delete from CaseManagementIssue i where i.issue_id = ?1").setParameter(1, issueId).executeUpdate();
            if (issueId != null) issueDao.delete(issueId);
            em.createQuery("delete from DxAssociation a where a.id = ?1").setParameter(1, associationId).executeUpdate();
        });
    }

    @Test
    void shouldKeepCommittedDiagnoses_whenChartsSaveAfterClosingRead() throws Exception {
        try (var pool = Executors.newFixedThreadPool(5)) {
            var rebuilding = pool.submit(() -> rebuild.rebuildAssociatedDiagnoses(user));
            try {
                await(read);
                var saves = patients().mapToObj(patient -> pool.submit(() ->
                        charts.saveWithOwnedNoteLock(locks[patient - PATIENT], () -> {
                            sign(patient);
                            return (long) patient + COUNT;
                        }, id -> id))).toList();
                for (var save : saves) {
                    save.get(10, TimeUnit.SECONDS);
                }
            } finally {
                resume.countDown();
            }
            rebuilding.get(10, TimeUnit.SECONDS);
        }
        patients().forEach(this::assertGenerated);
    }

    @Test
    void shouldRestoreDiagnosis_whenChartReusesEntryBeforeDelete() throws Exception {
        resume.countDown();
        try (var pool = Executors.newSingleThreadExecutor()) {
            var rebuilding = charts.saveWithOwnedNoteLock(locks[0], () -> {
                sign(PATIENT);
                var result = pool.submit(() -> rebuild.rebuildAssociatedDiagnoses(user));
                await(deleting);
                assertThatThrownBy(() -> result.get(250, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
                return result;
            }, ignored -> (long) PATIENT + COUNT);
            rebuilding.get(10, TimeUnit.SECONDS);
        }
        assertGenerated(PATIENT);
    }

    @Test
    void shouldKeepManualAdd_whenRebuildDropsGeneratedEntries() {
        resume.countDown();
        save(PATIENT, false);
        charts.saveToDx(user, String.valueOf(PATIENT + 1), "E11");
        rebuild.rebuildAssociatedDiagnoses(user);
        assertThat(registry.getByDemographicNo(PATIENT)).singleElement()
                .extracting(Dxresearch::getAssociation).isEqualTo((byte) 0);
        assertThat(registry.getByDemographicNo(PATIENT + 1)).singleElement().satisfies(entry -> {
            assertThat(entry.getAssociation()).isZero();
            assertThat(entry.getCodingSystem()).isEqualTo("icd10");
        });
        assertThat(registry.getByDemographicNo(PATIENT + 2)).isEmpty();
    }

    private static IntStream patients() {
        return IntStream.range(PATIENT, PATIENT + COUNT);
    }

    private void assertGenerated(int patient) {
        assertThat(registry.getByDemographicNo(patient)).singleElement().satisfies(entry -> {
            assertThat(entry.getDxresearchCode()).isEqualTo("E11");
            assertThat(entry.getAssociation()).isEqualTo((byte) 1);
        });
    }

    private void sign(int patient) {
        CaseManagementIssue certain = new CaseManagementIssue();
        certain.setDemographic_no(patient);
        certain.setIssue_id(issueId);
        certain.setCertain(true);
        certain.setType("");
        certain.setUpdate_date(new Date());
        em.persist(certain);
        save(patient, true);
    }

    private void save(int patient, boolean generated) {
        charts.saveToDx(user, String.valueOf(patient), "E11", "icd10", generated);
    }

    private static void await(CountDownLatch signal) {
        try {
            assertThat(signal.await(20, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
    }
}
