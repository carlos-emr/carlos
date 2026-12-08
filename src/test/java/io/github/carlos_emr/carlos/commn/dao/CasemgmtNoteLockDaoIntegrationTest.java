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

    private void seed(String provider, int patient, long note, String session) {
        try (var em = factory.createEntityManager()) {
            em.getTransaction().begin();
            var lock = new CasemgmtNoteLock();
            lock.setProviderNo(provider);
            lock.setDemographicNo(patient);
            lock.setNoteId(note);
            lock.setSessionId(session);
            em.persist(lock);
            em.getTransaction().commit();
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

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = " ")
    void shouldPreserveLocks_whenSessionIdentityIsMissing(String session) {
        seed("1001", 1, 0, session);
        try (var em = factory.createEntityManager()) {
            em.getTransaction().begin();
            assertThat(dao(em).removeForSession("1001", 1, 0L, session)).isZero();
            assertThat(dao(em).removeAllForSession(session)).isZero();
            em.getTransaction().commit();
            assertThat(dao(em).findByNoteDemo(1, 0L)).isNotNull();
        }
    }
}
