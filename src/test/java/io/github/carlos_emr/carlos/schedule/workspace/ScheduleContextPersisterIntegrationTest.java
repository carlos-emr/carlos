/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.DriverManager;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDaoImpl;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.test.base.MariaDbTestUrl;
import io.github.carlos_emr.carlos.utility.MariaDbCompatibilityDriver;
import jakarta.persistence.EntityManager;

/**
 * Saves Schedule Workspace group choices through real transactions (#7452): a provider with no
 * preference row whose two sessions save a first choice at the same moment must have both saves
 * succeed, although both find no row and both insert one, keyed on the provider number.
 *
 * <p>Runs on H2, or on a database-free MariaDB server given by {@code CARLOS_TEST_MARIADB_URL}, as
 * {@link ScheduleMovePersisterIntegrationTest} does. Every row is FAKE.</p>
 *
 * @since 2026-12-21
 */
@Tag("integration")
@Tag("dao")
@Tag("mariadb-native")
@DisplayName("Schedule Workspace group saves under concurrent first saves")
class ScheduleContextPersisterIntegrationTest {

    private static final String PROVIDER = "FAKE03";

    private SessionFactory factory;
    private JpaTransactionManager transactions;
    private ProviderPreferenceDao preferences;
    private String database;
    private String server;
    private final Properties credentials = new Properties();
    private ExecutorService otherSession;

    @BeforeEach
    void setup() throws Exception {
        String configuredServer = System.getenv("CARLOS_TEST_MARIADB_URL");
        // Validate before setting server so failure cleanup cannot connect to a rejected URL.
        server = configuredServer == null ? null : MariaDbTestUrl.requireServerUrl(configuredServer);
        database = "carlos_test_context_" + UUID.randomUUID().toString().replace("-", "");
        String url = "jdbc:h2:mem:" + database + ";MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=5000";
        credentials.setProperty("user", System.getenv().getOrDefault("CARLOS_TEST_MARIADB_USER", "root"));
        credentials.setProperty("password", System.getenv().getOrDefault("CARLOS_TEST_MARIADB_PASSWORD", ""));
        if (server != null) {
            try (var connection = DriverManager.getConnection(MariaDbTestUrl.toNativeUrl(server), credentials);
                 var statement = connection.createStatement()) {
                assertThat(connection.getMetaData().getDatabaseProductVersion()).contains("MariaDB");
                statement.executeUpdate("CREATE DATABASE " + database);
            }
            url = server + database;
        }
        var configuration = new Configuration().addAnnotatedClass(ProviderPreference.class)
                .setProperty("hibernate.connection.driver_class", server == null ? "org.h2.Driver"
                        : MariaDbCompatibilityDriver.class.getName())
                .setProperty("hibernate.connection.url", url)
                .setProperty("hibernate.dialect", server == null ? "org.hibernate.dialect.H2Dialect"
                        : "io.github.carlos_emr.carlos.util.persistence.OscarMySQL5Dialect")
                .setProperty("hibernate.connection.username", server == null ? "sa" : credentials.getProperty("user"))
                .setProperty("hibernate.connection.password", server == null ? "" : credentials.getProperty("password"))
                .setProperty("hibernate.connection.isolation", server == null ? "2" : "4") // MariaDB REPEATABLE READ
                .setProperty("hibernate.connection.pool_size", "4")
                .setProperty("hibernate.hbm2ddl.auto", "create-drop");
        var vendor = new HibernateJpaVendorAdapter();
        configuration.getProperties().putAll(vendor.getJpaPropertyMap());
        factory = configuration.buildSessionFactory();
        transactions = new JpaTransactionManager(factory);
        transactions.setJpaDialect(vendor.getJpaDialect());

        var dao = new ProviderPreferenceDaoImpl();
        ReflectionTestUtils.setField(dao, "entityManager", SharedEntityManagerCreator.createSharedEntityManager(factory));
        preferences = dao;
        otherSession = Executors.newSingleThreadExecutor();
    }

    @AfterEach
    void cleanup() throws Exception {
        try {
            // Setup may have failed before either was made; a worker that will not stop must still
            // leave the factory closed.
            try {
                if (otherSession != null) {
                    otherSession.shutdownNow();
                    assertThat(otherSession.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
                }
            } finally {
                if (factory != null) {
                    factory.close();
                }
            }
        } finally {
            if (server != null && database != null) {
                try (var connection = DriverManager.getConnection(MariaDbTestUrl.toNativeUrl(server), credentials);
                     var statement = connection.createStatement()) {
                    statement.executeUpdate("DROP DATABASE IF EXISTS " + database);
                }
            } else if (database != null) {
                // DB_CLOSE_DELAY=-1 keeps it for the life of the JVM otherwise.
                try (var connection = DriverManager.getConnection("jdbc:h2:mem:" + database, "sa", "");
                     var statement = connection.createStatement()) {
                    statement.execute("SHUTDOWN");
                }
            }
        }
    }

    @Test
    @DisplayName("should save both first choices when another session creates the row between this save's read and its insert")
    void shouldSaveBothChoices_whenTwoSessionsSaveFirstChoiceAtOnce() {
        AtomicReference<ProviderPreference> otherSaved = new AtomicReference<>();
        // This session has read "no row" inside its transaction; the other session now saves its
        // own first choice and commits before this one inserts.
        var persister = new ScheduleContextPersister(afterFirstRead(() -> otherSaved.set(
                otherSession.submit(() -> new ScheduleContextPersister(preferences, transactions)
                        .saveGroup(PROVIDER, "FAKE-OTHER")).get(10, TimeUnit.SECONDS))), transactions);

        ProviderPreference saved = persister.saveGroup(PROVIDER, "FAKE-GROUP");

        assertThat(otherSaved.get().getMyGroupNo()).isEqualTo("FAKE-OTHER");
        assertThat(saved.getProviderNo()).isEqualTo(PROVIDER);
        assertThat(saved.getMyGroupNo()).isEqualTo("FAKE-GROUP");
        assertThat(saved.getAppointmentScreenForms()).isNotNull();
        assertThat(storedGroup()).isEqualTo("FAKE-GROUP");
        assertThat(rows()).isEqualTo(1L);
    }

    @Test
    @DisplayName("should create the row for a first choice and change only the group on a later one")
    void shouldCreateThenUpdate_whenProviderSavesTwice() {
        var persister = new ScheduleContextPersister(preferences, transactions);

        persister.saveGroup(PROVIDER, "FAKE-GROUP");
        tx(em -> em.createNativeQuery("UPDATE ProviderPreference SET startHour = 7 WHERE providerNo = ?1")
                .setParameter(1, PROVIDER).executeUpdate());
        ProviderPreference saved = persister.saveGroup(PROVIDER, ".default");

        assertThat(saved.getMyGroupNo()).isEqualTo(".default");
        assertThat(saved.getStartHour()).isEqualTo(7);
        assertThat(storedGroup()).isEqualTo(".default");
        assertThat(rows()).isEqualTo(1L);
    }

    @Test
    @DisplayName("should hand back the stored form, eForm and quick link choices, readable after the transaction")
    void shouldReturnStoredCollections_whenReadAfterTransaction() {
        tx(em -> {
            ProviderPreference stored = new ProviderPreference();
            stored.setProviderNo(PROVIDER);
            stored.getAppointmentScreenForms().add("FAKE Form");
            stored.getAppointmentScreenEForms().add(new ProviderPreference.EformLink(7, "FAKE eForm"));
            stored.getAppointmentScreenQuickLinks().add(
                    new ProviderPreference.QuickLink("FAKE Link", "https://help.fake.example/"));
            em.persist(stored);
            return null;
        });

        ProviderPreference saved = new ScheduleContextPersister(preferences, transactions)
                .saveGroup(PROVIDER, "FAKE-GROUP");

        // The session keeps this copy, and the legacy pages read it with no transaction open.
        assertThat(saved.getMyGroupNo()).isEqualTo("FAKE-GROUP");
        assertThat(saved.getAppointmentScreenForms()).containsExactly("FAKE Form");
        assertThat(saved.getAppointmentScreenEForms()).singleElement()
                .satisfies(eForm -> assertThat(eForm.getAppointmentScreenEForm()).isEqualTo(7));
        assertThat(saved.getAppointmentScreenQuickLinks()).singleElement()
                .satisfies(link -> assertThat(link.getUrl()).isEqualTo("https://help.fake.example/"));
        assertThat(this.<Long>tx(em -> ((Number) em.createNativeQuery(
                "SELECT COUNT(*) FROM ProviderPreferenceAppointmentScreenQuickLink WHERE providerNo = ?1")
                .setParameter(1, PROVIDER).getSingleResult()).longValue())).isEqualTo(1L);
    }

    @Test
    @DisplayName("should keep a preference another session is saving at the same moment")
    void shouldKeepOtherColumns_whenPreferencePageSavesAtOnce() throws Exception {
        var persister = new ScheduleContextPersister(preferences, transactions);
        persister.saveGroup(PROVIDER, ".default");
        AtomicReference<Future<ProviderPreference>> switching = new AtomicReference<>();
        CountDownLatch reading = new CountDownLatch(1);
        var switchingPersister = new ScheduleContextPersister(beforeRead(reading::countDown), transactions);
        // The preference page has changed the start hour and not committed yet when the group is
        // switched. The switch waits for it instead of saving the hour it would have read before.
        tx(em -> {
            em.createNativeQuery("UPDATE ProviderPreference SET startHour = 7 WHERE providerNo = ?1")
                    .setParameter(1, PROVIDER).executeUpdate();
            switching.set(otherSession.submit(() -> switchingPersister.saveGroup(PROVIDER, "FAKE-GROUP")));
            // The switch has reached its read, so what holds it up now is the row, not its thread.
            awaitQuietly(reading);
            assertThatThrownBy(() -> switching.get().get(500, TimeUnit.MILLISECONDS))
                    .isInstanceOf(TimeoutException.class);
            return null;
        });

        ProviderPreference saved = switching.get().get(10, TimeUnit.SECONDS);

        assertThat(saved.getStartHour()).isEqualTo(7);
        assertThat(saved.getMyGroupNo()).isEqualTo("FAKE-GROUP");
        assertThat(this.<Object>tx(em -> em.createNativeQuery(
                "SELECT startHour FROM ProviderPreference WHERE providerNo = ?1")
                .setParameter(1, PROVIDER).getSingleResult())).isEqualTo(7);
        assertThat(storedGroup()).isEqualTo("FAKE-GROUP");
    }

    @Test
    @DisplayName("should read a locked row again when the transaction has read it before")
    void shouldReturnCommittedRow_whenAlreadyReadInTransaction() {
        new ScheduleContextPersister(preferences, transactions).saveGroup(PROVIDER, ".default");
        var readCommitted = new TransactionTemplate(transactions);
        // MariaDB refuses a lock on a row changed since a repeatable read's snapshot (error 1020).
        readCommitted.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);

        Integer startHour = readCommitted.execute(status -> {
            assertThat(preferences.find(PROVIDER).getStartHour()).isNotEqualTo(7);
            try {
                otherSession.submit(() -> tx(em -> em.createNativeQuery(
                        "UPDATE ProviderPreference SET startHour = 7 WHERE providerNo = ?1")
                        .setParameter(1, PROVIDER).executeUpdate())).get(10, TimeUnit.SECONDS);
            } catch (Exception failure) {
                throw new AssertionError(failure);
            }
            return preferences.findForUpdate(PROVIDER).getStartHour();
        });

        assertThat(startHour).isEqualTo(7);
    }

    private String storedGroup() {
        return tx(em -> (String) em.createNativeQuery("SELECT myGroupNo FROM ProviderPreference WHERE providerNo = ?1")
                .setParameter(1, PROVIDER).getSingleResult());
    }

    private long rows() {
        return tx(em -> ((Number) em.createNativeQuery("SELECT COUNT(*) FROM ProviderPreference")
                .getSingleResult()).longValue());
    }

    private <T> T tx(Function<EntityManager, T> action) {
        return new TransactionTemplate(transactions).execute(status ->
                action.apply(SharedEntityManagerCreator.createSharedEntityManager(factory)));
    }

    /** Work the other session does, once, while this one waits between its read and its insert. */
    @FunctionalInterface
    private interface Interleaved {
        void run() throws Exception;
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError(interrupted);
        }
    }

    /** The preference rows, running {@code before} just before each locking read. */
    private ProviderPreferenceDao beforeRead(Runnable before) {
        return (ProviderPreferenceDao) Proxy.newProxyInstance(ProviderPreferenceDao.class.getClassLoader(),
                new Class<?>[] {ProviderPreferenceDao.class}, (self, method, args) -> {
                    if ("findForUpdate".equals(method.getName())) {
                        before.run();
                    }
                    try {
                        return method.invoke(preferences, args);
                    } catch (InvocationTargetException failure) {
                        throw failure.getCause();
                    }
                });
    }

    /** The preference rows, running {@code between} once just after the first read finds no row. */
    private ProviderPreferenceDao afterFirstRead(Interleaved between) {
        AtomicBoolean first = new AtomicBoolean(true);
        return (ProviderPreferenceDao) Proxy.newProxyInstance(ProviderPreferenceDao.class.getClassLoader(),
                new Class<?>[] {ProviderPreferenceDao.class}, (self, method, args) -> {
                    Object result;
                    try {
                        result = method.invoke(preferences, args);
                    } catch (InvocationTargetException failure) {
                        throw failure.getCause();
                    }
                    if ("findForUpdate".equals(method.getName()) && result == null && first.compareAndSet(true, false)) {
                        between.run();
                    }
                    return result;
                });
    }
}
