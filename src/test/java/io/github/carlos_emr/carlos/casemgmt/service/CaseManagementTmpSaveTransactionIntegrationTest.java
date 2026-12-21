/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.casemgmt.service;

import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.commn.dao.CaseManagementTmpSaveDao;
import io.github.carlos_emr.carlos.commn.dao.CaseManagementTmpSaveDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDaoImpl;
import io.github.carlos_emr.carlos.commn.model.CaseManagementTmpSave;
import io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.util.Date;
import java.util.List;
import java.util.function.Function;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.orm.jpa.EntityManagerFactoryUtils;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Exercises the real temporary-note DAO and service through Spring JPA transactions.
 * Uses isolated H2 by default and the physical MariaDB fixture when explicitly selected.
 * No test transaction surrounds a service call, so replacement must commit or roll back itself.
 *
 * @since 2026-10-24
 */
@Tag("integration")
@Tag("casemgmt")
class CaseManagementTmpSaveTransactionIntegrationTest {
    private static IsolatedJpaTestDatabase database;
    private static EntityManagerFactory factory;
    private static JpaTransactionManager transactions;
    private static CaseManagementManager manager;

    @BeforeAll
    static void openDatabase() throws Exception {
        database = new IsolatedJpaTestDatabase("note_draft_lease");
        var configuration = new Configuration().addAnnotatedClass(CaseManagementTmpSave.class)
                .addAnnotatedClass(CasemgmtNoteLock.class);
        configuration.getProperties().putAll(database.jpaProperties());
        configuration.getProperties().put("hibernate.connection.datasource", database.dataSource());
        factory = configuration.buildSessionFactory();
        transactions = new JpaTransactionManager(factory);

        CaseManagementTmpSaveDaoImpl dao = new CaseManagementTmpSaveDaoImpl();
        var entityManager = SharedEntityManagerCreator.createSharedEntityManager(factory);
        ReflectionTestUtils.setField(dao, "entityManager", entityManager);
        ReflectionTestUtils.setField(dao, "entityManagerFactory", factory);
        ProxyFactory daoProxy = new ProxyFactory(dao);
        daoProxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));

        CaseManagementManagerImpl service = new CaseManagementManagerImpl();
        service.setCaseManagementTmpSaveDao((CaseManagementTmpSaveDao) daoProxy.getProxy());
        var notes = mock(CaseManagementNoteDAO.class);
        when(notes.getNote(501L)).thenReturn(new CaseManagementNote());
        service.setCaseManagementNoteDAO(notes);
        var locks = new CasemgmtNoteLockDaoImpl();
        ReflectionTestUtils.setField(locks, "entityManager", entityManager);
        ReflectionTestUtils.setField(service, "casemgmtNoteLockDao", locks);
        ProxyFactory serviceProxy = new ProxyFactory(service);
        serviceProxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        manager = (CaseManagementManager) serviceProxy.getProxy();
    }

    @AfterAll
    static void closeDatabase() throws Exception {
        try {
            if (factory != null) factory.close();
        } finally {
            if (database != null) database.close();
        }
    }

    @BeforeEach
    void seedIndependentDrafts() {
        write(em -> {
            em.createNativeQuery("ALTER TABLE casemgmt_tmpsave DROP CONSTRAINT IF EXISTS temporary_note_failure")
                    .executeUpdate();
            em.createQuery("DELETE FROM CaseManagementTmpSave").executeUpdate();
            em.createQuery("DELETE FROM CasemgmtNoteLock").executeUpdate();
            seed(em, "999998", 101, 11, 501, "Original target draft");
            seed(em, "999998", 101, 11, 502, "Earlier target draft");
            seed(em, "999998", 101, 22, 503, "Same patient, another program");
            seed(em, "999998", 202, 11, 504, "Another patient, same program");
            seed(em, "999997", 101, 11, 505, "Another provider, same patient and program");
            return null;
        });
    }

    @Test
    void shouldCommitOnlyTheTargetReplacement_whenOtherDraftContextsExist() {
        List<Draft> unrelatedBefore = unrelated(rows());

        manager.replaceTmpSave("999998", "101", "11", "601", "Replacement <literal> & draft");

        List<Draft> after = rows();
        assertThat(after).hasSize(4);
        assertThat(unrelated(after)).containsExactlyElementsOf(unrelatedBefore);
        assertThat(after).filteredOn(row -> row.provider().equals("999998") && row.patient() == 101
                && row.program() == 11).singleElement().satisfies(row -> {
                    assertThat(row.noteId()).isEqualTo(601);
                    assertThat(row.note()).isEqualTo("Replacement <literal> & draft");
                    assertThat(row.updated()).isPositive();
                });
    }

    @ParameterizedTest
    @ValueSource(strings = {"FAKE-takeover-editor", "fake-original-editor"})
    void shouldPreserveTheNewerDraft_whenTakeoverCommitsAfterThePriorLeaseRead(String takeoverSession) {
        var observed = write(em -> {
            var lock = new CasemgmtNoteLock();
            lock.setDemographicNo(101);
            lock.setNoteId(501L);
            lock.setProviderNo("999998");
            lock.setSessionId("FAKE-original-editor");
            lock.setIpAddress("127.0.0.1");
            lock.setLockAcquired(new Date());
            em.persist(lock);
            return lock;
        });
        assertThat(manager.replaceTmpSaveWithOwnedLock(observed, "11", "501", "Original editor draft")).isPositive();
        var takeover = write(em -> {
            var lock = em.find(CasemgmtNoteLock.class, observed.getId());
            lock.setSessionId(takeoverSession);
            return lock;
        });
        assertThat(manager.replaceTmpSaveWithOwnedLock(takeover, "11", "501", "Newer editor draft")).isPositive();
        var committed = rows();

        assertThat(manager.replaceTmpSaveWithOwnedLock(observed, "11", "501", "Stale editor draft")).isNull();
        assertThat(rows()).containsExactlyElementsOf(committed);
        assertThat(committed).filteredOn(row -> row.provider().equals("999998")
                && row.patient() == 101 && row.program() == 11).singleElement()
                .satisfies(row -> assertThat(row.note()).isEqualTo("Newer editor draft"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"selected", "new", "another-note", "stale", "orphan", "existing", "invalid", "legacy"})
    void shouldReplaceOnlyTheOpenedDraft_whenSeveralDraftsShareTheClinic(String selection) {
        // A draft restored as a new note may point to a deleted original (502), or a live one (501).
        long reference = switch (selection) {
            case "orphan", "existing", "invalid", "legacy" -> 0;
            default -> 501;
        };
        var observed = write(em -> {
            var lock = new CasemgmtNoteLock();
            lock.setDemographicNo(101);
            lock.setNoteId(reference);
            lock.setProviderNo("999998");
            lock.setSessionId("FAKE-original-editor");
            lock.setIpAddress("127.0.0.1");
            lock.setLockAcquired(new Date());
            em.persist(lock);
            seed(em, "999998", 101, 0, 501, "Independent global draft");
            if ("invalid".equals(selection)) seed(em, "999998", 101, 11, -1, "Invalid note reference");
            return lock;
        });
        var opened = rows().stream().filter(d -> d.noteId() == 501 && d.program() == 11).findFirst().orElseThrow();
        if ("stale".equals(selection)) manager.discardTmpSave("999998", "101", "0", opened.id());
        var before = rows();
        Integer draftId = switch (selection) {
            case "new" -> 0;
            case "legacy" -> null;
            case "invalid" -> before.stream().filter(d -> d.noteId() == -1).findFirst().orElseThrow().id();
            case "another-note", "orphan" -> before.stream().filter(d -> d.noteId() == 502).findFirst().orElseThrow().id();
            default -> opened.id();
        };

        var replacement = manager.replaceTmpSaveWithOwnedLock(observed, "0", Long.toString(reference), "New autosave", draftId);

        assertThat(replacement).isPositive();
        boolean shouldConsume = "selected".equals(selection) || "orphan".equals(selection);
        assertThat(rows()).filteredOn(row -> row.id() != replacement).containsExactlyElementsOf(before.stream()
                .filter(row -> !shouldConsume || row.id() != draftId).toList());
        assertThat(rows()).filteredOn(row -> row.id() == replacement).singleElement()
                .satisfies(row -> assertThat(row.note()).isEqualTo("New autosave"));
    }

    @Test
    void shouldRestoreDeletedDrafts_whenReplacementParsingFails() {
        List<Draft> before = rows();

        assertThatThrownBy(() -> manager.replaceTmpSave("999998", "101", "11", "invalid-note-id", "Rejected draft"))
                .isInstanceOf(NumberFormatException.class);

        assertThat(rows()).containsExactlyElementsOf(before);
        manager.replaceTmpSave("999998", "101", "11", "602", "Successful retry");
        assertThat(unrelated(rows())).containsExactlyElementsOf(unrelated(before));
        assertThat(rows()).filteredOn(row -> row.provider().equals("999998") && row.patient() == 101
                && row.program() == 11).singleElement().satisfies(row -> {
                    assertThat(row.noteId()).isEqualTo(602);
                    assertThat(row.note()).isEqualTo("Successful retry");
                });
    }

    @Test
    void shouldRestoreDeletedDraftsAndPermitRetry_whenTheDatabaseRejectsTheReplacement() {
        write(em -> em.createNativeQuery("ALTER TABLE casemgmt_tmpsave ADD CONSTRAINT temporary_note_failure "
                + "CHECK (note <> 'Storage rejected draft')").executeUpdate());
        List<Draft> before = rows();

        assertThatThrownBy(() -> manager.replaceTmpSave("999998", "101", "11", "603", "Storage rejected draft"))
                .isInstanceOf(RuntimeException.class);

        assertThat(rows()).containsExactlyElementsOf(before);
        manager.replaceTmpSave("999998", "101", "11", "603", "Storage accepted retry");
        assertThat(unrelated(rows())).containsExactlyElementsOf(unrelated(before));
        assertThat(rows()).filteredOn(row -> row.provider().equals("999998") && row.patient() == 101
                && row.program() == 11).singleElement().satisfies(row -> {
                    assertThat(row.noteId()).isEqualTo(603);
                    assertThat(row.note()).isEqualTo("Storage accepted retry");
                });
    }

    private static void seed(EntityManager em, String provider, int patient, int program, int noteId, String text) {
        CaseManagementTmpSave draft = new CaseManagementTmpSave();
        draft.setProviderNo(provider);
        draft.setDemographicNo(patient);
        draft.setProgramId(program);
        draft.setNoteId(noteId);
        draft.setNote(text);
        draft.setUpdateDate(new Date(1_700_000_000_000L));
        em.persist(draft);
    }

    private static <T> T write(Function<EntityManager, T> body) {
        return new TransactionTemplate(transactions).execute(status ->
                body.apply(EntityManagerFactoryUtils.getTransactionalEntityManager(factory)));
    }

    private static List<Draft> rows() {
        return write(em -> em.createQuery("SELECT d FROM CaseManagementTmpSave d ORDER BY d.id", CaseManagementTmpSave.class)
                .getResultList().stream().map(draft -> new Draft(draft.getId(), draft.getProviderNo(),
                        draft.getDemographicNo(), draft.getProgramId(), draft.getNoteId(), draft.getNote(),
                        draft.getUpdateDate().getTime())).toList());
    }

    private static List<Draft> unrelated(List<Draft> drafts) {
        return drafts.stream().filter(row -> !row.provider().equals("999998") || row.patient() != 101
                || row.program() != 11).toList();
    }

    private record Draft(int id, String provider, int patient, int program, int noteId, String note, long updated) { }
}
