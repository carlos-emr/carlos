/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingPercLimitDao;
import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingPercLimit;
import io.github.carlos_emr.carlos.billings.ca.on.service.ServiceCodePersister;
import io.github.carlos_emr.carlos.billings.ca.on.web.PrivateServiceCodeForm;
import io.github.carlos_emr.carlos.billings.ca.on.web.ServiceCodeForm;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.SecObjectName;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.orm.jpa.EntityManagerFactoryUtils;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.vendor.HibernateJpaDialect;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Real DAO writes and overlapping Spring JPA transactions in an owned, isolated database. */
@Tag("integration")
@Tag("billing")
class PrivateBillingCodeCreationIntegrationTest {
    private static EntityManagerFactory factory;
    private static JpaTransactionManager transactions;

    @BeforeAll
    static void openDatabase() {
        factory = new Configuration().addAnnotatedClass(BillingService.class)
                .addAnnotatedClass(BillingPercLimit.class).addAnnotatedClass(SecObjectName.class)
                .setProperty("hibernate.connection.driver_class", "org.h2.Driver")
                .setProperty("hibernate.connection.url", "jdbc:h2:mem:private_codes_" + UUID.randomUUID()
                        + ";MODE=MySQL;LOCK_TIMEOUT=10000")
                .setProperty("hibernate.connection.username", "sa")
                .setProperty("hibernate.connection.password", "")
                .setProperty("hibernate.connection.pool_size", "4")
                .setProperty("hibernate.connection.handling_mode", "DELAYED_ACQUISITION_AND_HOLD")
                .setProperty("hibernate.hbm2ddl.auto", "create-drop")
                .setProperty("hibernate.show_sql", "false")
                .buildSessionFactory();
        transactions = new JpaTransactionManager(factory);
        transactions.setJpaDialect(new HibernateJpaDialect());
    }

    @AfterAll
    static void closeDatabase() {
        if (factory != null) factory.close();
    }

    @BeforeEach
    void resetOwnedDatabase() {
        write(em -> {
            em.createQuery("DELETE FROM BillingPercLimit").executeUpdate();
            em.createQuery("DELETE FROM BillingService").executeUpdate();
            em.createQuery("DELETE FROM SecObjectName").executeUpdate();
            SecObjectName anchor = new SecObjectName();
            anchor.setId("_admin.billing");
            em.persist(anchor);
            return null;
        });
    }

    private static <T> T write(Function<EntityManager, T> body) {
        return new TransactionTemplate(transactions).execute(tx ->
                body.apply(EntityManagerFactoryUtils.getTransactionalEntityManager(factory)));
    }

    private static ServiceCodePersister service(EntityManager em) {
        var limits = new BillingPercLimitDao();
        ReflectionTestUtils.setField(limits, "entityManager", em);
        var proxy = new ProxyFactory(new ServiceCodePersister(dao(em), limits));
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (ServiceCodePersister) proxy.getProxy();
    }

    private static BillingServiceDao dao(EntityManager em) {
        BillingServiceDaoImpl dao = new BillingServiceDaoImpl();
        ReflectionTestUtils.setField(dao, "entityManager", em);
        var proxy = new ProxyFactory(dao);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (BillingServiceDao) proxy.getProxy();
    }

    private static ServiceCodePersister.PrivateCodeResult add(EntityManager em, String description) {
        return service(em).addPrivateCode(new PrivateServiceCodeForm("FAKE", "FAKE", description, "31.50", "2026-05-01", "0"));
    }

    private static List<BillingService> rows() {
        return write(em -> em.createQuery("SELECT b FROM BillingService b ORDER BY b.id", BillingService.class)
                .getResultList());
    }

    @Test
    void shouldKeepOneOriginalRow_whenTheAddSubmissionIsRetried() {
        assertThat(write(em -> add(em, "First save")).message()).contains("is added.");
        var retry = write(em -> add(em, "Retry must not replace this"));
        assertThat(retry.alert()).isEqualTo("danger");
        assertThat(rows()).singleElement().satisfies(row -> {
            assertThat(row.getServiceCode()).isEqualTo("_FAKE");
            assertThat(row.getDescription()).isEqualTo("First save");
            assertThat(row.getValue()).isEqualTo("31.50");
        });
    }

    @ParameterizedTest
    @MethodSource("overlappingAdds")
    void shouldSerializeOverlappingAdds_untilTheFirstTransactionCompletes(boolean rollBackFirst, boolean snapshot)
            throws Exception {
        CountDownLatch firstLocked = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        CountDownLatch secondStarted = new CountDownLatch(1);
        var workers = Executors.newFixedThreadPool(2);
        try {
            var first = workers.submit(() -> new TransactionTemplate(transactions).execute(tx -> {
                EntityManager em = EntityManagerFactoryUtils.getTransactionalEntityManager(factory);
                // Hold only the anchor while the table is empty: the waiter cannot be blocked by a code row.
                em.find(SecObjectName.class, "_admin.billing", jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
                firstLocked.countDown();
                await(releaseFirst);
                var result = add(em, "First save");
                if (rollBackFirst) tx.setRollbackOnly();
                return result;
            }));
            assertThat(firstLocked.await(10, TimeUnit.SECONDS)).isTrue();
            var second = workers.submit(() -> write(em -> {
                // Establish an ordinary read before waiting for the creation lock.
                if (snapshot) em.createQuery("SELECT COUNT(b) FROM BillingService b").getSingleResult();
                secondStarted.countDown();
                return add(em, "Second save");
            }));
            assertThat(secondStarted.await(10, TimeUnit.SECONDS)).isTrue();
            assertThatThrownBy(() -> second.get(150, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
            releaseFirst.countDown();
            assertThat(first.get(10, TimeUnit.SECONDS).message()).contains("is added.");
            try {
                // Leave headroom above H2's 10-second lock wait, especially after rollback.
                var secondResult = second.get(20, TimeUnit.SECONDS);
                assertThat(secondResult.alert()).isEqualTo(rollBackFirst ? "info" : "danger");
            } catch (java.util.concurrent.ExecutionException conflict) {
                if (rollBackFirst || !snapshot) throw conflict;
                // MariaDB snapshot isolation can refuse the stale transaction instead of returning rows.
                // The web action maps this typed, rolled-back refusal to HTTP 409, never another insert.
                assertThat(conflict.getCause()).isInstanceOfAny(jakarta.persistence.OptimisticLockException.class,
                        org.springframework.dao.ConcurrencyFailureException.class);
            }
            assertThat(rows()).singleElement().extracting(BillingService::getDescription)
                    .isEqualTo(rollBackFirst ? "Second save" : "First save");
        } finally {
            releaseFirst.countDown();
            workers.shutdown();
            if (!workers.awaitTermination(15, TimeUnit.SECONDS)) workers.shutdownNow();
        }
    }

    static java.util.stream.Stream<Arguments> overlappingAdds() {
        return java.util.stream.Stream.of(Arguments.of(false, false), Arguments.of(false, true),
                Arguments.of(true, false), Arguments.of(true, true));
    }

    @Test
    void shouldRequireAnExistingTransaction_forTheAtomicDaoOperation() {
        try (EntityManager em = factory.createEntityManager()) {
            BillingService code = new BillingService();
            code.setServiceCode("_FAKE");
            BillingServiceDao billingServices = dao(em);
            assertThatThrownBy(() -> billingServices.persistPrivateCodeIfAbsent(code))
                    .isInstanceOf(IllegalTransactionStateException.class);
        }
        assertThat(rows()).isEmpty();
    }

    @Test
    void shouldRefuseCreationWithoutTheCoordinationRow_withoutWritingAnything() {
        write(em -> {
            em.remove(em.find(SecObjectName.class, "_admin.billing"));
            return null;
        });
        assertThatThrownBy(() -> write(em -> add(em, "Not saved")))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("coordination row is missing");
        assertThat(rows()).isEmpty();
    }

    @Test
    void shouldLeaveNormalDatedHistoryAndPrivateUpdatesWorking() {
        write(em -> {
            service(em).addEntry(plainFee("First fee", "2026-01-01"));
            service(em).addEntry(plainFee("Later fee", "2026-05-01"));
            add(em, "Private fee");
            return null;
        });
        write(em -> service(em).savePrivateCode(
                new PrivateServiceCodeForm("FAKE", "FAKE", "Updated private fee", "41.50", "2026-06-01", "0")));
        var historical = write(em -> service(em).addEntry(new ServiceCodeForm("_FAKE", "_FAKE", null,
                "Historical private fee", "11.00", "0.00", "2026-01-01", "9999-12-31", false, "-1", null, null)));
        assertThat(historical.alert()).isEqualTo("success");
        assertThat(rows()).hasSize(4);
        assertThat(rows().stream().filter(row -> "FAKE".equals(row.getServiceCode())).toList())
                .extracting(BillingService::getDescription).containsExactly("First fee", "Later fee");
        assertThat(rows().stream().filter(row -> "_FAKE".equals(row.getServiceCode())).toList())
                .extracting(BillingService::getDescription)
                .containsExactly("Updated private fee", "Historical private fee");
    }

    private static ServiceCodeForm plainFee(String description, String issueDate) {
        return new ServiceCodeForm("FAKE", "FAKE", null, description, "10.00", "", issueDate, "9999-12-31", false, "-1",
                null, null);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRefuseTheSecondDatedFeeWrite_afterTheFirstCommits(boolean moveOlderRow) throws Exception {
        String oldDate = "2026-01-15";
        String targetDate = "2026-02-15";
        String selected = null;
        if (moveOlderRow) {
            String seedResult = write(em -> datedFee(em, false, null, oldDate, "2", "7"));
            assertThat(seedResult).isEqualTo("success");
            selected = rows().getFirst().getId().toString();
        }
        String feeId = selected;
        var firstSaved = new CountDownLatch(1);
        var secondStarted = new CountDownLatch(1);
        var commitFirst = new CountDownLatch(1);
        var workers = Executors.newFixedThreadPool(2);
        try {
            var first = workers.submit(() -> write(em -> {
                String alert = datedFee(em, false, null, targetDate, "5", "9");
                firstSaved.countDown();
                await(commitFirst);
                return alert;
            }));
            await(firstSaved);
            var second = workers.submit(() -> write(em -> {
                // These ordinary reads happen before the second command reaches the lock.
                assertThat(feesAt(em, targetDate)).isZero();
                assertThat(limitsAt(em, targetDate)).isEmpty();
                secondStarted.countDown();
                return datedFee(em, moveOlderRow, feeId, targetDate, "6", "8");
            }));
            await(secondStarted);
            assertThatThrownBy(() -> second.get(350, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
            commitFirst.countDown();
            assertThat(first.get(10, TimeUnit.SECONDS)).isEqualTo("success");
            assertThat(second.get(10, TimeUnit.SECONDS)).isEqualTo("danger");
            write(em -> {
                assertThat(feesAt(em, targetDate)).isEqualTo(1);
                assertThat(limitsAt(em, targetDate)).singleElement().satisfies(limit -> {
                    assertThat(limit.getMin()).isEqualTo("5");
                    assertThat(limit.getMax()).isEqualTo("9");
                });
                assertThat(feesAt(em, oldDate)).isEqualTo(moveOlderRow ? 1 : 0);
                return null;
            });
        } finally {
            commitFirst.countDown();
            workers.shutdown();
            if (!workers.awaitTermination(15, TimeUnit.SECONDS)) workers.shutdownNow();
        }
    }

    @Test
    void shouldRefuseTheDatedFeeWrite_whenTheCallerAlreadyHasARepeatableReadTransaction() {
        String date = "2026-02-15";
        var incompatible = new TransactionTemplate(transactions);
        incompatible.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        assertThatThrownBy(() -> incompatible.execute(status -> {
            EntityManager em = EntityManagerFactoryUtils.getTransactionalEntityManager(factory);
            assertThat(feesAt(em, date)).isZero();
            assertThat(limitsAt(em, date)).isEmpty();
            return datedFee(em, false, null, date, "5", "9");
        })).isInstanceOf(BillingValidationException.class).hasMessageContaining("Nothing was saved.");
        assertThat(rows()).isEmpty();
        List<BillingPercLimit> limits = write(em -> limitsAt(em, date));
        assertThat(limits).isEmpty();
    }

    private static Stream<Arguments> invalidIssueDates() {
        return List.of("2026-02-31", "not-a-date", "", "0001-01-01", "1582-10-10").stream()
                .flatMap(date -> Stream.of(Arguments.of(false, date), Arguments.of(true, date)));
    }

    @ParameterizedTest
    @MethodSource("invalidIssueDates")
    void shouldPreserveTheSelectedFeeAndPostedDate_whenTheIssuedDateIsInvalid(boolean edit, String invalidDate) {
        var initial = write(em -> submitDatedFee(em, false, null, "2026-01-01", "2", "7"));
        assertThat(initial.alert()).isEqualTo("success");
        String id = rows().getFirst().getId().toString();
        var refusal = write(em -> submitDatedFee(em, edit, id, invalidDate, "6", "8"));
        assertThat(refusal.alert()).isEqualTo("danger");
        assertThat(refusal.message()).contains("issued date");
        assertThat(refusal.searchedCode()).isEqualTo("W911A");
        assertThat(refusal.prop().getProperty("billingservice_date")).isEqualTo(invalidDate);
        assertThat(refusal.prop().getProperty("min")).isEqualTo("6");
        if (edit) {
            assertThat(refusal.codes()).containsEntry(id, "2026-01-01");
            assertThat(refusal.prop().getProperty("billingservice_no")).isEqualTo(id);
        }
        assertThat(rows()).singleElement().satisfies(row ->
                assertThat(row.getBillingserviceDate().toString()).isEqualTo("2026-01-01"));
        List<BillingPercLimit> limits = write(em ->
                em.createQuery("from BillingPercLimit", BillingPercLimit.class).getResultList());
        assertThat(limits).singleElement().satisfies(limit -> {
            assertThat(limit.getEffective_date().toString()).isEqualTo("2026-01-01");
            assertThat(limit.getMin()).isEqualTo("2");
            assertThat(limit.getMax()).isEqualTo("7");
        });
        var retry = write(em -> submitDatedFee(em, true, id, "2028-02-29", "6", "8"));
        assertThat(retry.alert()).isEqualTo("success");
        assertThat(rows()).singleElement().satisfies(row -> {
            assertThat(row.getId().toString()).isEqualTo(id);
            assertThat(row.getBillingserviceDate().toString()).isEqualTo("2028-02-29");
        });
    }

    @Test
    void shouldKeepTheLegacyFeeUndated_whenItsIssuedDateIsBlankAndNoLimitsAreEntered() {
        assertThat(write(em -> submitDatedFee(em, false, null, "2026-01-01", "", "")).alert())
                .isEqualTo("success");
        int id = rows().getFirst().getId();
        write(em -> {
            em.find(BillingService.class, id).setBillingserviceDate(null);
            return null;
        });
        var invalid = write(em -> submitDatedFee(em, true, Integer.toString(id), "null", "", ""));
        assertThat(invalid.alert()).isEqualTo("danger");
        assertThat(invalid.codes()).containsEntry(Integer.toString(id), "");
        assertThat(invalid.prop().getProperty("billingservice_no")).isEqualTo(Integer.toString(id));
        var boundsWithoutDate = write(em -> submitDatedFee(em, true, Integer.toString(id), "", "4", "9"));
        assertThat(boundsWithoutDate.alert()).isEqualTo("danger");
        var saved = write(em -> submitDatedFee(em, true, Integer.toString(id), "", "", ""));
        assertThat(saved.alert()).isEqualTo("success");
        assertThat(rows()).singleElement().satisfies(row -> {
            assertThat(row.getId()).isEqualTo(id);
            assertThat(row.getBillingserviceDate()).isNull();
        });
    }

    private static String datedFee(EntityManager em, boolean move, String id, String date, String min, String max) {
        return submitDatedFee(em, move, id, date, min, max).alert();
    }

    private static ServiceCodePersister.AddEditServiceCodeResult submitDatedFee(EntityManager em, boolean move,
            String id, String date, String min, String max) {
        ServiceCodeForm form = new ServiceCodeForm("W911A", "W911A", id == null ? null : Integer.valueOf(id),
                "FAKE dated fee", "", "1", date, "9999-12-31", false, "-1", min, max);
        return move ? service(em).saveEntry(form) : service(em).addEntry(form);
    }

    private static long feesAt(EntityManager em, String date) {
        return em.createQuery("select count(b) from BillingService b where b.billingserviceDate=:date", Long.class)
                .setParameter("date", java.sql.Date.valueOf(date)).getSingleResult();
    }

    private static List<BillingPercLimit> limitsAt(EntityManager em, String date) {
        return em.createQuery("select b from BillingPercLimit b where b.effective_date=:date", BillingPercLimit.class)
                .setParameter("date", java.sql.Date.valueOf(date)).getResultList();
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Test transaction timed out");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }
}
