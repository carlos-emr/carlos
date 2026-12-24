/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.LockSupport;

import static org.assertj.core.api.Assertions.*;

@Tag("integration")
@Tag("dao")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class TicklerAssigneePreferenceIntegrationTest extends CarlosTestBase {
    @Autowired private UserPropertyDAO properties;
    @Autowired private PlatformTransactionManager transactionManager;
    @PersistenceContext private EntityManager entityManager;

    private TransactionTemplate transaction() { return new TransactionTemplate(transactionManager); }

    private String owner() {
        String owner = "T" + UUID.randomUUID().toString().substring(0, 5);
        transaction().executeWithoutResult(status -> {
            Provider provider = new Provider();
            provider.setProviderNo(owner);
            provider.setFirstName("Preference");
            provider.setLastName("Fixture");
            provider.setProviderType("doctor");
            provider.setSex("U");
            provider.setSpecialty("");
            provider.setStatus("1");
            entityManager.persist(provider);
        });
        return owner;
    }

    private void add(String owner, String name, String value) {
        UserProperty property = new UserProperty();
        property.setProviderNo(owner);
        property.setName(name);
        property.setValue(value);
        entityManager.persist(property);
    }

    private List<String> values(String owner, String name) {
        return entityManager.createQuery("select p.value from UserProperty p where p.providerNo=:owner and p.name=:name", String.class)
                .setParameter("owner", owner).setParameter("name", name).getResultList();
    }

    private void cleanup(String owner) {
        transaction().executeWithoutResult(status -> {
            entityManager.createQuery("delete from UserProperty where providerNo=:owner").setParameter("owner", owner).executeUpdate();
            entityManager.createQuery("delete from Provider where providerNo=:owner").setParameter("owner", owner).executeUpdate();
        });
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"mrp", "999998"})
    void shouldReplaceEveryOldCopy_withoutTouchingOtherPreferences(String value) {
        String owner = owner();
        try {
            transaction().executeWithoutResult(status -> {
                add(owner, UserProperty.TICKLER_TASK_ASSIGNEE, "old-one");
                add(owner, UserProperty.TICKLER_TASK_ASSIGNEE, "old-two");
                add(owner, "unrelated", "keep");
            });
            properties.replaceTicklerTaskAssignee(owner, value);
            transaction().executeWithoutResult(status -> {
                assertThat(values(owner, UserProperty.TICKLER_TASK_ASSIGNEE)).containsExactlyElementsOf(value == null ? List.of() : List.of(value));
                assertThat(values(owner, "unrelated")).containsExactly("keep");
            });
        } finally { cleanup(owner); }
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"999998"})
    void shouldSerializeFirstCreationAndAnotherSave_whenTransactionsOverlap(String secondValue) throws Exception {
        String owner = owner();
        try (var worker = Executors.newSingleThreadExecutor()) {
            var second = transaction().execute(status -> {
                properties.replaceTicklerTaskAssignee(owner, "mrp");
                boolean h2 = entityManager.unwrap(org.hibernate.Session.class).doReturningWork(
                        connection -> "H2".equals(connection.getMetaData().getDatabaseProductName()));
                var writer = new AtomicLong();
                var pending = worker.submit(() -> transaction().executeWithoutResult(other -> {
                    writer.set(((Number) entityManager.createNativeQuery(
                            h2 ? "SELECT SESSION_ID()" : "SELECT CONNECTION_ID()").getSingleResult()).longValue());
                    properties.replaceTicklerTaskAssignee(owner, secondValue);
                }));

                // Commit as soon as the second transaction actually waits for this one. A timed
                // Future.get could mistake slow scheduling for contention or outlast H2's lock timeout.
                String probe = h2
                        ? "SELECT COUNT(*) FROM INFORMATION_SCHEMA.SESSIONS WHERE SESSION_ID = :writer AND BLOCKER_ID = SESSION_ID()"
                        : "SELECT COUNT(*) FROM information_schema.INNODB_LOCK_WAITS w "
                          + "JOIN information_schema.INNODB_TRX r ON r.trx_id = w.requesting_trx_id "
                          + "JOIN information_schema.INNODB_TRX b ON b.trx_id = w.blocking_trx_id "
                          + "WHERE r.trx_mysql_thread_id = :writer AND b.trx_mysql_thread_id = CONNECTION_ID()";
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
                while (!pending.isDone() && System.nanoTime() < deadline) {
                    if (writer.get() != 0 && ((Number) entityManager.createNativeQuery(probe)
                            .setParameter("writer", writer.get()).getSingleResult()).intValue() == 1) return pending;
                    LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(h2 ? 10 : 200));
                }
                if (pending.state() == java.util.concurrent.Future.State.FAILED) {
                    throw new AssertionError("The second preference write failed", pending.exceptionNow());
                }
                throw new AssertionError("The second preference write did not wait for the first transaction");
            });
            second.get(10, TimeUnit.SECONDS);
            transaction().executeWithoutResult(status -> assertThat(values(owner, UserProperty.TICKLER_TASK_ASSIGNEE))
                    .containsExactlyElementsOf(secondValue == null ? List.of() : List.of(secondValue)));
        } finally { cleanup(owner); }
    }

    @Test
    void shouldRollBackReplacement_whenTheTransactionFails() {
        String owner = owner();
        try {
            properties.replaceTicklerTaskAssignee(owner, "original");
            assertThatThrownBy(() -> transaction().executeWithoutResult(status -> {
                properties.replaceTicklerTaskAssignee(owner, "changed");
                throw new IllegalStateException("injected failure");
            })).isInstanceOf(IllegalStateException.class);
            transaction().executeWithoutResult(status -> assertThat(values(owner, UserProperty.TICKLER_TASK_ASSIGNEE)).containsExactly("original"));
        } finally { cleanup(owner); }
    }

    @Test
    void shouldRefuseAnUnknownOwner_withoutCreatingAnOrphan() {
        String absent = "T" + UUID.randomUUID().toString().substring(0, 5);
        assertThatThrownBy(() -> properties.replaceTicklerTaskAssignee(absent, "mrp"))
                .isInstanceOf(RuntimeException.class).hasMessageContaining("Unknown tickler preference owner");
        transaction().executeWithoutResult(status -> assertThat(values(absent, UserProperty.TICKLER_TASK_ASSIGNEE)).isEmpty());
    }
}
