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
package io.github.carlos_emr.carlos.casemgmt.service;

import io.github.carlos_emr.carlos.commn.dao.CaseManagementTmpSaveDao;
import io.github.carlos_emr.carlos.commn.dao.CaseManagementTmpSaveDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDaoImpl;
import io.github.carlos_emr.carlos.commn.model.CaseManagementTmpSave;
import io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.io.IOException;
import java.util.Date;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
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

/**
 * Exercises {@link CaseManagementManager#saveWithOwnedNoteLock} with the real lock DAO and real
 * transactions: a full note save is stored only while its editor still holds the note lock, and
 * the lock row is held from that check to the commit.
 *
 * <p>The save under test here is a draft replacement, the cheapest real write the manager owns.
 * What is asserted is the fence around it: whether the write commits, whether the lock advances,
 * and whether another editor can be handed the lock while the write is still running.</p>
 *
 * @since 2026-12-08
 */
@Tag("integration")
@Tag("casemgmt")
class CaseManagementOwnedNoteLockSaveIntegrationTest {
    private static IsolatedJpaTestDatabase database;
    private static EntityManagerFactory factory;
    private static JpaTransactionManager transactions;
    private static CaseManagementManager manager;
    private static CasemgmtNoteLockDaoImpl locks;

    @BeforeAll
    static void openDatabase() throws Exception {
        database = new IsolatedJpaTestDatabase("note_save_fence");
        var configuration = new Configuration().addAnnotatedClass(CaseManagementTmpSave.class)
                .addAnnotatedClass(CasemgmtNoteLock.class);
        configuration.getProperties().putAll(database.jpaProperties());
        configuration.getProperties().put("hibernate.connection.datasource", database.dataSource());
        factory = configuration.buildSessionFactory();
        transactions = new JpaTransactionManager(factory);

        CaseManagementTmpSaveDaoImpl drafts = new CaseManagementTmpSaveDaoImpl();
        var entityManager = SharedEntityManagerCreator.createSharedEntityManager(factory);
        ReflectionTestUtils.setField(drafts, "entityManager", entityManager);
        ReflectionTestUtils.setField(drafts, "entityManagerFactory", factory);
        ProxyFactory draftProxy = new ProxyFactory(drafts);
        draftProxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));

        CaseManagementManagerImpl service = new CaseManagementManagerImpl();
        service.setCaseManagementTmpSaveDao((CaseManagementTmpSaveDao) draftProxy.getProxy());
        locks = new CasemgmtNoteLockDaoImpl();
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
    void clearRows() {
        write(em -> {
            em.createQuery("DELETE FROM CaseManagementTmpSave").executeUpdate();
            em.createQuery("DELETE FROM CasemgmtNoteLock").executeUpdate();
            return null;
        });
    }

    @Test
    void shouldCommitTheSaveAndPointTheLockAtIt_whenTheEditorStillHoldsTheLock() throws Exception {
        CasemgmtNoteLock observed = storeLock(501L, "999998", "FAKE-editor");

        Long saved = manager.saveWithOwnedNoteLock(observed, () -> {
            manager.replaceTmpSave("999998", "101", "11", "501", "Stored while the lock was held");
            return 601L;
        }, id -> id);

        assertThat(saved).isEqualTo(601L);
        assertThat(draftTexts()).containsExactly("Stored while the lock was held");
        CasemgmtNoteLock after = storedLock(observed.getId());
        assertThat(after.getNoteId()).isEqualTo(601L);
        assertThat(after.getProviderNo()).isEqualTo("999998");
        assertThat(after.getSessionId()).isEqualTo("FAKE-editor");
        assertThat(after.getLockAcquired()).hasSameTimeAs(observed.getLockAcquired());
    }

    @ParameterizedTest
    @ValueSource(strings = {"provider", "session", "note", "released"})
    void shouldStoreNothing_whenTheLockLeftTheEditorBeforeTheSave(String change) {
        CasemgmtNoteLock observed = storeLock(501L, "999998", "FAKE-editor");
        write(em -> {
            CasemgmtNoteLock row = em.find(CasemgmtNoteLock.class, observed.getId());
            switch (change) {
                case "provider" -> {
                    // What claimIdle writes when another provider is handed an idle lock.
                    row.setProviderNo("999997");
                    row.setSessionId("FAKE-other-provider");
                }
                case "session" -> row.setSessionId("FAKE-second-browser");
                case "note" -> row.setNoteId(502L);
                case "released" -> em.remove(row);
                default -> throw new IllegalArgumentException(change);
            }
            return null;
        });
        boolean[] ran = {false};

        assertThatThrownBy(() -> manager.saveWithOwnedNoteLock(observed, () -> {
            ran[0] = true;
            manager.replaceTmpSave("999998", "101", "11", "501", "Must not be stored");
            return 601L;
        }, id -> id)).isInstanceOf(NoteLockLostException.class);

        assertThat(ran[0]).as("the save must not start once the lock is gone").isFalse();
        assertThat(draftTexts()).isEmpty();
        CasemgmtNoteLock after = storedLock(observed.getId());
        switch (change) {
            case "provider" -> {
                assertThat(after.getProviderNo()).isEqualTo("999997");
                assertThat(after.getSessionId()).isEqualTo("FAKE-other-provider");
                assertThat(after.getNoteId()).isEqualTo(501L);
            }
            case "session" -> {
                assertThat(after.getSessionId()).isEqualTo("FAKE-second-browser");
                assertThat(after.getNoteId()).isEqualTo(501L);
            }
            case "note" -> assertThat(after.getNoteId()).isEqualTo(502L);
            default -> assertThat(after).isNull();
        }
    }

    @Test
    void shouldRollBackTheSaveAndLeaveTheLock_whenTheSaveFailsAfterWriting() {
        CasemgmtNoteLock observed = storeLock(501L, "999998", "FAKE-editor");

        assertThatThrownBy(() -> manager.saveWithOwnedNoteLock(observed, () -> {
            manager.replaceTmpSave("999998", "101", "11", "501", "Written before the failure");
            throw new IllegalStateException("FAKE storage failure");
        }, (Long id) -> id)).isInstanceOf(IllegalStateException.class).hasMessage("FAKE storage failure");

        assertThat(draftTexts()).isEmpty();
        assertThat(storedLock(observed.getId()).getNoteId()).isEqualTo(501L);
    }

    @Test
    void shouldRollBackTheSave_whenTheSaveFailsWithACheckedException() {
        CasemgmtNoteLock observed = storeLock(501L, "999998", "FAKE-editor");

        assertThatThrownBy(() -> manager.saveWithOwnedNoteLock(observed, () -> {
            manager.replaceTmpSave("999998", "101", "11", "501", "Written before the failure");
            throw new IOException("FAKE checked failure");
        }, (Long id) -> id)).isInstanceOf(IOException.class);

        assertThat(draftTexts()).isEmpty();
        assertThat(storedLock(observed.getId()).getNoteId()).isEqualTo(501L);
    }

    @Test
    void shouldMakeATakeoverWaitForTheCommit_whenTheLockGoesIdleWhileTheSaveIsRunning() throws Exception {
        // The lease is already idle when the save starts: without the row lock, another provider
        // opening the note at this moment would be handed the lock in the middle of the save.
        Date idleSince = new Date(1_800_000_000_000L);
        Date cutoff = new Date(idleSince.getTime() + 1_000L);
        Date now = new Date(cutoff.getTime() + 1_000L);
        CasemgmtNoteLock observed = storeLock(501L, "999998", "FAKE-editor", idleSince);
        CountDownLatch saveStarted = new CountDownLatch(1);
        CountDownLatch finishSave = new CountDownLatch(1);
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            Future<Long> save = threads.submit(() -> manager.saveWithOwnedNoteLock(observed, () -> {
                manager.replaceTmpSave("999998", "101", "11", "501", "Stored before the takeover");
                saveStarted.countDown();
                if (!finishSave.await(30, TimeUnit.SECONDS)) throw new IllegalStateException("save was never released");
                return 601L;
            }, id -> id));
            assertThat(saveStarted.await(30, TimeUnit.SECONDS)).isTrue();
            AtomicReference<Thread> taker = new AtomicReference<>();
            CountDownLatch takeoverAttempting = new CountDownLatch(1);
            Future<Integer> takeover = threads.submit(() -> write(em -> {
                taker.set(Thread.currentThread());
                takeoverAttempting.countDown();
                return locks.claimIdle(observed.getId(), cutoff, new Date(now.getTime() + 300_000L), "999997",
                        "192.0.2.8", "FAKE-other-provider", now);
            }));

            // Checkpoint: the takeover has started and reached its update of the lock row. Only
            // then does "not finished yet" say that the row is held, not that the thread is slow.
            assertThat(takeoverAttempting.await(30, TimeUnit.SECONDS)).as("the takeover started").isTrue();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
            while (!claimingIdleLock(taker.get())) {
                assertThat(takeover.isDone()).as("the lock changed hands while the save held its row").isFalse();
                assertThat(System.nanoTime()).as("the takeover never reached its update").isLessThan(deadline);
                Thread.sleep(5);
            }
            assertThatThrownBy(() -> takeover.get(500, TimeUnit.MILLISECONDS))
                    .as("the lock must not change hands while the save holds its row")
                    .isInstanceOf(TimeoutException.class);
            assertThat(claimingIdleLock(taker.get())).as("the takeover is still waiting in its update").isTrue();
            finishSave.countDown();

            assertThat(save.get(30, TimeUnit.SECONDS)).isEqualTo(601L);
            assertThat(takeover.get(30, TimeUnit.SECONDS)).isEqualTo(1);
        } finally {
            finishSave.countDown();
            threads.shutdownNow();
        }
        // The save committed whole, and only then did the other provider get the lock, on the
        // revision that save stored.
        assertThat(draftTexts()).containsExactly("Stored before the takeover");
        CasemgmtNoteLock after = storedLock(observed.getId());
        assertThat(after.getProviderNo()).isEqualTo("999997");
        assertThat(after.getSessionId()).isEqualTo("FAKE-other-provider");
        assertThat(after.getNoteId()).isEqualTo(601L);
    }

    /** Whether the thread is inside {@code claimIdle}: the update of the lock row, on either engine. */
    private static boolean claimingIdleLock(Thread thread) {
        for (StackTraceElement frame : thread.getStackTrace()) {
            if (frame.getClassName().equals(CasemgmtNoteLockDaoImpl.class.getName())
                    && frame.getMethodName().equals("claimIdle")) {
                return true;
            }
        }
        return false;
    }

    private static CasemgmtNoteLock storeLock(Long noteId, String provider, String session) {
        return storeLock(noteId, provider, session, new Date());
    }

    private static CasemgmtNoteLock storeLock(Long noteId, String provider, String session, Date renewed) {
        return write(em -> {
            var lock = new CasemgmtNoteLock();
            lock.setDemographicNo(101);
            lock.setNoteId(noteId);
            lock.setProviderNo(provider);
            lock.setSessionId(session);
            lock.setIpAddress("127.0.0.1");
            lock.setLockAcquired(renewed);
            em.persist(lock);
            return lock;
        });
    }

    private static CasemgmtNoteLock storedLock(Long id) {
        try (var em = factory.createEntityManager()) {
            return em.find(CasemgmtNoteLock.class, id);
        }
    }

    private static List<String> draftTexts() {
        return write(em -> em.createQuery("SELECT d.note FROM CaseManagementTmpSave d ORDER BY d.id", String.class)
                .getResultList());
    }

    private static <T> T write(Function<EntityManager, T> body) {
        return new TransactionTemplate(transactions).execute(status ->
                body.apply(EntityManagerFactoryUtils.getTransactionalEntityManager(factory)));
    }
}
