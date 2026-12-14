/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock;
import jakarta.persistence.EntityManager;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Date;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("integration")
class CasemgmtNoteLockDaoIntegrationTest {
    private SessionFactory factory;

    @BeforeEach
    void setUp() {
        factory = new Configuration().addAnnotatedClass(CasemgmtNoteLock.class)
                .setProperty("hibernate.connection.url", "jdbc:h2:mem:note-lock-" + UUID.randomUUID())
                .setProperty("hibernate.connection.driver_class", "org.h2.Driver")
                .setProperty("hibernate.hbm2ddl.auto", "create-drop")
                .setProperty("hibernate.show_sql", "false")
                .buildSessionFactory();
    }

    @AfterEach
    void tearDown() {
        if (factory != null) {
            factory.close();
        }
    }

    private CasemgmtNoteLockDaoImpl dao(EntityManager em) {
        CasemgmtNoteLockDaoImpl dao = new CasemgmtNoteLockDaoImpl();
        dao.entityManager = em;
        return dao;
    }

    private Long seed(String provider, int patient, long note, String session) {
        return seed(provider, patient, note, session, null);
    }

    /** Stores a lock last renewed at the given time (null for a row with no time) and returns its id. */
    private Long seed(String provider, int patient, long note, String session, Date renewed) {
        try (var em = factory.createEntityManager()) {
            em.getTransaction().begin();
            var lock = new CasemgmtNoteLock();
            lock.setProviderNo(provider);
            lock.setDemographicNo(patient);
            lock.setNoteId(note);
            lock.setSessionId(session);
            lock.setLockAcquired(renewed);
            em.persist(lock);
            em.getTransaction().commit();
            return lock.getId();
        }
    }

    @Test
    void shouldRemoveOnlyTheNamedRow_whenItsOwnersStillHoldIt() {
        // The row a classic Edit attempt created, which a Save has since moved to the note's next revision,
        // and a later row of this session for the attempt's original note.
        Long moved = seed("1001", 1, 43, "owner");
        Long later = seed("1001", 1, 42, "owner");
        Long otherProvider = seed("1002", 1, 44, "owner");
        try (var em = factory.createEntityManager()) {
            em.getTransaction().begin();
            var dao = dao(em);
            assertThat(dao.removeByIdForSession(null, "1001", 1, "owner")).isZero();
            assertThat(dao.removeByIdForSession(moved, "1001", 1, "another-session")).isZero();
            assertThat(dao.removeByIdForSession(moved, "1002", 1, "owner")).isZero();
            assertThat(dao.removeByIdForSession(moved, "1001", 2, "owner")).isZero();
            assertThat(dao.removeByIdForSession(moved, "1001", 1, "owner")).isEqualTo(1);
            assertThat(dao.removeByIdForSession(moved, "1001", 1, "owner")).isZero();
            em.getTransaction().commit();
            em.clear();
            assertThat(dao.find(moved)).isNull();
            assertThat(dao.find(later)).isNotNull();
            assertThat(dao.find(otherProvider)).isNotNull();
        }
    }

    private CasemgmtNoteLock stored(Long id) {
        try (var em = factory.createEntityManager()) {
            return em.find(CasemgmtNoteLock.class, id);
        }
    }

    /**
     * The DAO as the application gets it: a Spring transaction proxy over the container-shared
     * EntityManager, both driven by one {@link JpaTransactionManager}.
     */
    private CasemgmtNoteLockDao transactionalDao(JpaTransactionManager transactions) {
        CasemgmtNoteLockDaoImpl target = new CasemgmtNoteLockDaoImpl();
        target.entityManager = SharedEntityManagerCreator.createSharedEntityManager(factory);
        ProxyFactory proxyFactory = new ProxyFactory(target);
        proxyFactory.setProxyTargetClass(true);
        proxyFactory.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (CasemgmtNoteLockDao) proxyFactory.getProxy();
    }

    private void assertOnlyLiveSessionLockRemains() {
        try (var em = factory.createEntityManager()) {
            assertThat(dao(em).findBySession("destroyed-session")).isEmpty();
            assertThat(dao(em).findBySession("live-session")).hasSize(1);
        }
    }

    @Test
    void shouldRemoveDestroyedSessionLocks_whenNoTransactionIsActive() {
        seed("1001", 1, 0, "destroyed-session");
        seed("1001", 2, 7, "destroyed-session");
        seed("1001", 3, 0, "live-session");
        CasemgmtNoteLockDao proxied = transactionalDao(new JpaTransactionManager(factory));
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();

        assertThat(proxied.removeAllForSession("destroyed-session")).isEqualTo(2);

        assertOnlyLiveSessionLockRemains();
    }

    /**
     * AccountAccessRevocationService expires a revoked login's sessions after its transaction
     * commits, so OscarSessionListener releases their note locks from an afterCommit callback,
     * where the committed transaction's EntityManager is still bound to the thread. The bulk
     * delete must run in a transaction of its own there, not fail with
     * TransactionRequiredException and leave the locks held.
     */
    @Test
    void shouldRemoveDestroyedSessionLocks_whenCalledAfterAnotherTransactionCommits() {
        seed("1001", 1, 0, "destroyed-session");
        seed("1001", 2, 7, "destroyed-session");
        seed("1001", 3, 0, "live-session");
        JpaTransactionManager transactions = new JpaTransactionManager(factory);
        CasemgmtNoteLockDao proxied = transactionalDao(transactions);
        AtomicInteger removed = new AtomicInteger(-1);

        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            assertThat(proxied.findBySession("live-session")).hasSize(1);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    removed.set(proxied.removeAllForSession("destroyed-session"));
                }
            });
        });

        assertThat(removed).hasValue(2);
        assertOnlyLiveSessionLockRemains();
    }

    @Test
    void shouldTransferPersistedLocks_whenTheOwningSessionIdRotates() {
        seed("1001", 1, 28, "old-session");
        seed("1001", 2, 29, "old-session");
        seed("1001", 3, 31, "other-session");

        try (var em = factory.createEntityManager()) {
            em.getTransaction().begin();
            Long lockId = dao(em).findByNoteDemo(1, 28L).getId();
            assertThat(dao(em).lockOwnedNote(lockId, "1001", 1, 28L, "old-session")).isTrue();
            assertThat(dao(em).lockOwnedNote(lockId, "1001", 1, 28L, "other-session")).isFalse();
            assertThat(dao(em).transferSessionOwnership("old-session", "new-session")).hasSize(2);
            em.getTransaction().commit();
            em.clear();

            assertThat(dao(em).findBySession("old-session")).isEmpty();
            assertThat(dao(em).findBySession("new-session")).hasSize(2);
            assertThat(dao(em).findBySession("other-session")).hasSize(1);
        }
    }

    @Test
    void shouldPreserveTransferredLock_whenOriginalSessionReleasesFromStalePersistenceContext() {
        seed("1001", 1, 0, "first-session");
        try (var first = factory.createEntityManager(); var second = factory.createEntityManager()) {
            var stale = dao(first).findByNoteDemo(1, 0L);
            second.getTransaction().begin();
            dao(second).findByNoteDemo(1, 0L).setSessionId("second-session");
            second.getTransaction().commit();
            assertThat(stale.getSessionId()).isEqualTo("first-session");

            first.getTransaction().begin();
            assertThat(dao(first).removeForSession("1001", 1, 0L, stale.getSessionId())).isZero();
            first.getTransaction().commit();
            first.clear();
            assertThat(dao(first).findByNoteDemo(1, 0L).getSessionId()).isEqualTo("second-session");
        }
    }

    @Test
    void shouldPreserveTransferredLock_whenOriginalSessionIsDestroyedAfterOwnershipRead() {
        seed("1001", 1, 0, "first-session");
        seed("1001", 2, 42, "first-session");
        seed("1001", 3, 0, "first-session");
        try (var first = factory.createEntityManager(); var second = factory.createEntityManager()) {
            var stale = dao(first).findBySession("first-session");
            assertThat(stale).hasSize(3);
            second.getTransaction().begin();
            dao(second).findByNoteDemo(3, 0L).setSessionId("second-session");
            second.getTransaction().commit();
            assertThat(stale).allMatch(lock -> "first-session".equals(lock.getSessionId()));

            first.getTransaction().begin();
            assertThat(dao(first).removeAllForSession("first-session")).isEqualTo(2);
            first.getTransaction().commit();
            first.clear();
            assertThat(dao(first).findBySession("first-session")).isEmpty();
            assertThat(dao(first).findByNoteDemo(3, 0L).getSessionId()).isEqualTo("second-session");
        }
    }

    @Test
    void shouldOnlyRemoveMatchingLock_whenCurrentSessionReleasesTwice() {
        seed("1001", 1, 0, "owner");
        seed("1001", 2, 0, "owner");
        seed("1001", 1, 42, "owner");
        seed("1002", 3, 0, "owner");
        try (var em = factory.createEntityManager()) {
            em.getTransaction().begin();
            var dao = dao(em);
            assertThat(dao.removeForSession("1002", 1, 0L, "owner")).isZero();
            assertThat(dao.removeForSession("1001", 1, 0L, "owner")).isEqualTo(1);
            assertThat(dao.removeForSession("1001", 1, 0L, "owner")).isZero();
            em.getTransaction().commit();
            assertThat(dao.findByNoteDemo(1, 0L)).isNull();
            assertThat(dao.findByNoteDemo(2, 0L)).isNotNull();
            assertThat(dao.findByNoteDemo(1, 42L)).isNotNull();
            assertThat(dao.findByNoteDemo(3, 0L)).isNotNull();
        }
    }

    @Test
    void shouldFindOnlyThisProvidersNewNoteLocks_forOnePatientOldestFirst() {
        Long first = seed("1001", 1, 0, "first-session", null);
        seed("1002", 1, 0, "other-provider", null);
        seed("1001", 2, 0, "other-patient", null);
        seed("1001", 1, 42, "saved-note", null);
        Long second = seed("1001", 1, 0, "second-session", null);
        try (var em = factory.createEntityManager()) {
            assertThat(dao(em).findNewNoteLocks(1, "1001")).extracting(CasemgmtNoteLock::getId)
                    .containsExactly(first, second);
            assertThat(dao(em).findNewNoteLocks(3, "1001")).isEmpty();
        }
    }

    @Test
    void shouldHandOverTheLock_whenNobodyRenewedItSinceTheCutoff() {
        Date cutoff = new Date(1_800_000_000_000L);
        Date now = new Date(cutoff.getTime() + 300_000L);
        Date ahead = new Date(now.getTime() + 300_000L);
        Long stale = seed("1001", 1, 42, "gone-session", new Date(cutoff.getTime() - 1_000L));
        Long atCutoff = seed("1001", 2, 42, "gone-session", cutoff);
        Long undated = seed("1001", 3, 42, "imported", null);
        // Dated further ahead than a lease: a clock set back or another server's time zone.
        Long misdated = seed("1001", 4, 42, "other-clock", new Date(ahead.getTime() + 1_000L));
        try (var em = factory.createEntityManager()) {
            em.getTransaction().begin();
            for (Long id : new Long[] {stale, atCutoff, undated, misdated}) {
                assertThat(dao(em).claimIdle(id, 42L, cutoff, ahead, "2002", "192.0.2.7", "next-session", now)).isEqualTo(1);
            }
            em.getTransaction().commit();
        }
        for (Long id : new Long[] {stale, atCutoff, undated, misdated}) {
            CasemgmtNoteLock lock = stored(id);
            assertThat(lock.getProviderNo()).isEqualTo("2002");
            assertThat(lock.getSessionId()).isEqualTo("next-session");
            assertThat(lock.getIpAddress()).isEqualTo("192.0.2.7");
            assertThat(lock.getLockAcquired()).hasSameTimeAs(now);
            assertThat(lock.getNoteId()).isEqualTo(42L);
        }
    }

    @Test
    void shouldLeaveTheLockWithItsHolder_whenItWasRenewedAfterTheCutoff() {
        Date cutoff = new Date(1_800_000_000_000L);
        Date now = new Date(cutoff.getTime() + 300_000L);
        Date ahead = new Date(now.getTime() + 300_000L);
        Date renewed = new Date(cutoff.getTime() + 1_000L);
        Long live = seed("1001", 1, 42, "live-session", renewed);
        // Another server's clock may run a little ahead; up to a lease ahead is still a renewal.
        Long liveAhead = seed("1001", 2, 42, "live-session", ahead);
        try (var em = factory.createEntityManager()) {
            em.getTransaction().begin();
            assertThat(dao(em).claimIdle(live, 42L, cutoff, ahead, "2002", "192.0.2.7", "next-session", now)).isZero();
            assertThat(dao(em).claimIdle(liveAhead, 42L, cutoff, ahead, "2002", "192.0.2.7", "next-session", now)).isZero();
            assertThat(dao(em).claimIdle(liveAhead + 1_000L, 42L, cutoff, ahead, "2002", "192.0.2.7", "next-session", now))
                    .isZero();
            em.getTransaction().commit();
        }
        CasemgmtNoteLock lock = stored(live);
        assertThat(lock.getProviderNo()).isEqualTo("1001");
        assertThat(lock.getSessionId()).isEqualTo("live-session");
        assertThat(lock.getLockAcquired()).hasSameTimeAs(renewed);
        assertThat(stored(liveAhead).getSessionId()).isEqualTo("live-session");
        assertThat(stored(liveAhead).getLockAcquired()).hasSameTimeAs(ahead);
    }

    /**
     * A save that outlasted the lease commits while a takeover waits on the row, and points the
     * lock at the revision it stored. The takeover asked for the earlier note, so it must not be
     * handed a lock on another one.
     */
    @Test
    void shouldLeaveTheLockWithItsHolder_whenItNowNamesAnotherNote() {
        Date cutoff = new Date(1_800_000_000_000L);
        Date now = new Date(cutoff.getTime() + 300_000L);
        Date ahead = new Date(now.getTime() + 300_000L);
        Date idle = new Date(cutoff.getTime() - 1_000L);
        Long id = seed("1001", 1, 43, "saving-window", idle);
        try (var em = factory.createEntityManager()) {
            em.getTransaction().begin();
            assertThat(dao(em).claimIdle(id, 42L, cutoff, ahead, "2002", "192.0.2.7", "next-session", now)).isZero();
            em.getTransaction().commit();
        }
        CasemgmtNoteLock kept = stored(id);
        assertThat(kept.getProviderNo()).isEqualTo("1001");
        assertThat(kept.getSessionId()).isEqualTo("saving-window");
        assertThat(kept.getNoteId()).isEqualTo(43L);
        assertThat(kept.getLockAcquired()).hasSameTimeAs(idle);
    }

    @Test
    void shouldRenewTheLock_onlyForTheProviderAndSessionThatHoldIt() {
        Date acquired = new Date(1_800_000_000_000L);
        Date now = new Date(acquired.getTime() + 60_000L);
        Long id = seed("1001", 1, 42, "owner", acquired);
        try (var em = factory.createEntityManager()) {
            em.getTransaction().begin();
            var dao = dao(em);
            assertThat(dao.renewForSession(id, "1001", "other-session", now)).isZero();
            assertThat(dao.renewForSession(id, "2002", "owner", now)).isZero();
            assertThat(dao.renewForSession(null, "1001", "owner", now)).isZero();
            assertThat(dao.renewForSession(id, "1001", null, now)).isZero();
            assertThat(dao.renewForSession(id, "1001", " ", now)).isZero();
            em.getTransaction().commit();
        }
        assertThat(stored(id).getLockAcquired()).hasSameTimeAs(acquired);

        try (var em = factory.createEntityManager()) {
            em.getTransaction().begin();
            assertThat(dao(em).renewForSession(id, "1001", "owner", now)).isEqualTo(1);
            em.getTransaction().commit();
        }
        assertThat(stored(id).getLockAcquired()).hasSameTimeAs(now);
    }

    @Test
    void shouldMoveTheLock_onlyWhileItNamesTheProviderAndSessionItWasReadWith() {
        Date acquired = new Date(1_800_000_000_000L);
        Date now = new Date(acquired.getTime() + 60_000L);
        Long id = seed("1001", 1, 42, "first-window", acquired);
        try (var em = factory.createEntityManager()) {
            em.getTransaction().begin();
            var dao = dao(em);
            // Read as another session's, as another provider's, or with nowhere to move it to.
            assertThat(dao.moveToSession(id, "1001", "some-other-window", "192.0.2.7", "second-window", now)).isZero();
            assertThat(dao.moveToSession(id, "1001", null, "192.0.2.7", "second-window", now)).isZero();
            assertThat(dao.moveToSession(id, "2002", "first-window", "192.0.2.7", "second-window", now)).isZero();
            assertThat(dao.moveToSession(null, "1001", "first-window", "192.0.2.7", "second-window", now)).isZero();
            assertThat(dao.moveToSession(id, null, "first-window", "192.0.2.7", "second-window", now)).isZero();
            assertThat(dao.moveToSession(id, "1001", "first-window", "192.0.2.7", null, now)).isZero();
            assertThat(dao.moveToSession(id, "1001", "first-window", "192.0.2.7", " ", now)).isZero();
            em.getTransaction().commit();
        }
        assertThat(stored(id).getSessionId()).isEqualTo("first-window");
        assertThat(stored(id).getLockAcquired()).hasSameTimeAs(acquired);

        try (var em = factory.createEntityManager()) {
            em.getTransaction().begin();
            assertThat(dao(em).moveToSession(id, "1001", "first-window", "192.0.2.7", "second-window", now)).isEqualTo(1);
            em.getTransaction().commit();
        }
        CasemgmtNoteLock moved = stored(id);
        assertThat(moved.getProviderNo()).isEqualTo("1001");
        assertThat(moved.getSessionId()).isEqualTo("second-window");
        assertThat(moved.getIpAddress()).isEqualTo("192.0.2.7");
        assertThat(moved.getLockAcquired()).hasSameTimeAs(now);
        assertThat(moved.getNoteId()).isEqualTo(42L);
    }

    /** The race the conditional move exists for: the idle row is handed over between read and write. */
    @Test
    void shouldLeaveTheLockWithItsNewHolder_whenItWasHandedOverAfterItWasRead() {
        Date cutoff = new Date(1_800_000_000_000L);
        Date now = new Date(cutoff.getTime() + 300_000L);
        Long id = seed("1001", 1, 42, "first-window", new Date(cutoff.getTime() - 1_000L));
        CasemgmtNoteLock read = stored(id);
        try (var em = factory.createEntityManager()) {
            em.getTransaction().begin();
            assertThat(dao(em).claimIdle(id, 42L, cutoff, new Date(now.getTime() + 300_000L), "2002", "192.0.2.8",
                    "their-window", now)).isEqualTo(1);
            em.getTransaction().commit();
        }
        try (var em = factory.createEntityManager()) {
            em.getTransaction().begin();
            assertThat(dao(em).moveToSession(read.getId(), read.getProviderNo(), read.getSessionId(), "192.0.2.7",
                    "second-window", new Date(now.getTime() + 1_000L))).isZero();
            em.getTransaction().commit();
        }
        CasemgmtNoteLock kept = stored(id);
        assertThat(kept.getProviderNo()).isEqualTo("2002");
        assertThat(kept.getSessionId()).isEqualTo("their-window");
        assertThat(kept.getIpAddress()).isEqualTo("192.0.2.8");
        assertThat(kept.getLockAcquired()).hasSameTimeAs(now);
    }

    @Test
    void shouldPointTheLockAtTheSavedRevision_onlyForTheProviderAndSessionThatHoldIt() {
        Date renewed = new Date(1_800_000_000_000L);
        Long id = seed("1001", 1, 42, "this-window", renewed);
        try (var em = factory.createEntityManager()) {
            em.getTransaction().begin();
            assertThat(dao(em).pointAtRevision(id, "2002", "this-window", 43L)).isZero();
            assertThat(dao(em).pointAtRevision(id, "1001", "another-window", 43L)).isZero();
            assertThat(dao(em).pointAtRevision(id + 1, "1001", "this-window", 43L)).isZero();
            assertThat(dao(em).pointAtRevision(null, "1001", "this-window", 43L)).isZero();
            assertThat(dao(em).pointAtRevision(id, "1001", " ", 43L)).isZero();
            assertThat(dao(em).pointAtRevision(id, "1001", null, 43L)).isZero();
            assertThat(dao(em).pointAtRevision(id, "1001", "this-window", null)).isZero();
            em.getTransaction().commit();
        }
        assertThat(stored(id).getNoteId()).isEqualTo(42L);

        try (var em = factory.createEntityManager()) {
            em.getTransaction().begin();
            assertThat(dao(em).pointAtRevision(id, "1001", "this-window", 43L)).isEqualTo(1);
            em.getTransaction().commit();
        }
        CasemgmtNoteLock advanced = stored(id);
        assertThat(advanced.getNoteId()).isEqualTo(43L);
        // Only the note changes: the lease, the holder and the address are the renewals' to write.
        assertThat(advanced.getProviderNo()).isEqualTo("1001");
        assertThat(advanced.getSessionId()).isEqualTo("this-window");
        assertThat(advanced.getDemographicNo()).isEqualTo(1);
        assertThat(advanced.getLockAcquired()).hasSameTimeAs(renewed);
    }

    @Test
    void shouldLeaveTheNewHoldersNoteAlone_whenTheLockWasHandedOverBeforeTheSaveFinished() {
        Date cutoff = new Date(1_800_000_000_000L);
        Date now = new Date(cutoff.getTime() + 300_000L);
        Long id = seed("1001", 1, 42, "first-window", new Date(cutoff.getTime() - 1_000L));
        try (var em = factory.createEntityManager()) {
            em.getTransaction().begin();
            assertThat(dao(em).claimIdle(id, 42L, cutoff, new Date(now.getTime() + 300_000L), "2002", "192.0.2.8",
                    "their-window", now)).isEqualTo(1);
            em.getTransaction().commit();
        }
        try (var em = factory.createEntityManager()) {
            em.getTransaction().begin();
            assertThat(dao(em).pointAtRevision(id, "1001", "first-window", 43L)).isZero();
            em.getTransaction().commit();
        }
        CasemgmtNoteLock kept = stored(id);
        assertThat(kept.getNoteId()).isEqualTo(42L);
        assertThat(kept.getProviderNo()).isEqualTo("2002");
        assertThat(kept.getSessionId()).isEqualTo("their-window");
    }

    @Test
    void shouldMoveALockThatNamesNoSession_whenItWasReadThatWay() {
        Date now = new Date(1_800_000_000_000L);
        Long id = seed("1001", 1, 42, null, new Date(now.getTime() - 1_000L));
        try (var em = factory.createEntityManager()) {
            em.getTransaction().begin();
            assertThat(dao(em).moveToSession(id, "1001", "first-window", "192.0.2.7", "second-window", now)).isZero();
            assertThat(dao(em).moveToSession(id, "1001", null, "192.0.2.7", "second-window", now)).isEqualTo(1);
            em.getTransaction().commit();
        }
        assertThat(stored(id).getSessionId()).isEqualTo("second-window");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = " ")
    void shouldPreserveLocks_whenSessionIdentityIsMissing(String session) {
        Long id = seed("1001", 1, 0, session);
        try (var em = factory.createEntityManager()) {
            em.getTransaction().begin();
            assertThat(dao(em).removeForSession("1001", 1, 0L, session)).isZero();
            assertThat(dao(em).removeByIdForSession(id, "1001", 1, session)).isZero();
            assertThat(dao(em).removeAllForSession(session)).isZero();
            em.getTransaction().commit();
            assertThat(dao(em).findByNoteDemo(1, 0L)).isNotNull();
        }
    }
}
