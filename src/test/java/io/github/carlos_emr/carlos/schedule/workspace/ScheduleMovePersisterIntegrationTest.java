/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.DriverManager;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Date;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDaoImpl;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.AppointmentArchive;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.AppointmentUpdateException;
import io.github.carlos_emr.carlos.managers.ScheduleManager;
import io.github.carlos_emr.carlos.managers.ScheduleManagerImpl;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.MariaDbTestUrl;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MariaDbCompatibilityDriver;
import jakarta.persistence.EntityManager;

/**
 * Stores Schedule Workspace moves through real transactions and row locks (#7452): the overlap
 * decision {@link ScheduleMovePersister} makes must still hold when the move commits, even when a
 * second user drops another appointment into the same free slot at the same moment.
 *
 * <p>Runs on H2, or on a database-free MariaDB server given by {@code CARLOS_TEST_MARIADB_URL}, as
 * {@code AppointmentUpdateDaoIntegrationTest} does. On MariaDB 11.6 and later the race also checks
 * that the waiting move reads nothing before its locks: with {@code innodb_snapshot_isolation} a
 * plain read taken before the wait makes the later locking read fail with "Record has changed since
 * last read" instead of asking about the overlap. The {@code provider} table holds only the key
 * the booking lock reads; every row is FAKE.</p>
 *
 * @since 2026-12-21
 */
@Tag("integration")
@Tag("dao")
@Tag("mariadb-native")
@DisplayName("Schedule Workspace move persistence under concurrent moves")
class ScheduleMovePersisterIntegrationTest {

    private static final String FROM = "FAKE01";
    private static final String TARGET = "FAKE02";
    private static final LocalDate DAY = LocalDate.of(2026, 12, 22);
    private static final ScheduleWallClock.Stored NINE =
            new ScheduleWallClock.Stored(DAY, LocalTime.of(9, 0), LocalTime.of(9, 14));

    private SessionFactory factory;
    private JpaTransactionManager transactions;
    private ScheduleMovePersister persister;
    private String database;
    private String server;
    private final Properties credentials = new Properties();
    private final LoggedInInfo clientA = mock(LoggedInInfo.class);
    private final LoggedInInfo clientB = mock(LoggedInInfo.class);
    /** Set by a test to hold the first edit, with its provider locks taken, until released. */
    private volatile CountDownLatch holding;
    private volatile CountDownLatch release;
    private final AtomicBoolean firstEdit = new AtomicBoolean(true);
    /** Set by a test to be told when a move asks for a provider's booking lock. */
    private volatile CountDownLatch lockAsked;

    @BeforeEach
    void setup() throws Exception {
        String configuredServer = System.getenv("CARLOS_TEST_MARIADB_URL");
        // Validate before setting server so failure cleanup cannot connect to a rejected URL.
        server = configuredServer == null ? null : MariaDbTestUrl.requireServerUrl(configuredServer);
        database = "carlos_test_move_" + UUID.randomUUID().toString().replace("-", "");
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
        var configuration = new Configuration().addAnnotatedClass(Appointment.class)
                .addAnnotatedClass(AppointmentArchive.class)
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

        EntityManager shared = SharedEntityManagerCreator.createSharedEntityManager(factory);
        var appointments = new OscarAppointmentDaoImpl();
        var archives = new AppointmentArchiveDaoImpl();
        var scheduleDates = new ScheduleDateDaoImpl() {
            @Override
            public boolean lockProviderForScheduleChange(String providerNo) {
                CountDownLatch asked = lockAsked;
                if (asked != null) {
                    asked.countDown();
                }
                return super.lockProviderForScheduleChange(providerNo);
            }
        };
        ReflectionTestUtils.setField(appointments, "entityManager", shared);
        ReflectionTestUtils.setField(archives, "entityManager", shared);
        ReflectionTestUtils.setField(scheduleDates, "entityManager", shared);

        var security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_appointment"), eq("w"), isNull())).thenReturn(true);
        when(clientA.getLoggedInProviderNo()).thenReturn("FAKE-A");
        when(clientB.getLoggedInProviderNo()).thenReturn("FAKE-B");
        var manager = new ScheduleManagerImpl();
        ReflectionTestUtils.setField(manager, "oscarAppointmentDao", appointments);
        ReflectionTestUtils.setField(manager, "appointmentArchiveDao", archives);
        ReflectionTestUtils.setField(manager, "securityInfoManager", security);
        ScheduleManager transactional = transactional(manager, ScheduleManager.class);
        // The slot's template rule is read again under the lock; these slots have none.
        var templates = mock(ScheduleTemplateComposer.class);
        when(templates.codesInForce(any(), any())).thenReturn(List.of());
        persister = transactional(new ScheduleMovePersister(scheduleDates, appointments, holdFirstEdit(transactional),
                templates), ScheduleMovePersister.class);

        tx(em -> {
            em.createNativeQuery("CREATE TABLE provider (provider_no VARCHAR(6) NOT NULL PRIMARY KEY)").executeUpdate();
            for (String providerNo : List.of(FROM, TARGET)) {
                em.createNativeQuery("INSERT INTO provider (provider_no) VALUES (?1)").setParameter(1, providerNo)
                        .executeUpdate();
            }
            if (server != null) {
                // Match the production column, rather than Hibernate's fractional TIMESTAMP default.
                em.createNativeQuery("ALTER TABLE appointment MODIFY updatedatetime DATETIME NULL").executeUpdate();
            }
            return null;
        });
    }

    @AfterEach
    void cleanup() throws Exception {
        try {
            if (factory != null) {
                factory.close();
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
    @DisplayName("should ask the waiting move to confirm the overlap when another move took the slot first")
    void shouldAskForOverlap_whenAnotherMoveTakesTheSlotWhileItWaits() throws Exception {
        int first = appointment(FROM, DAY, LocalTime.of(8, 0), LocalTime.of(8, 14), "t");
        int second = appointment(FROM, DAY, LocalTime.of(10, 0), LocalTime.of(10, 14), "t");
        // Both moves were validated against an empty 09:00 slot, so neither user was asked anything.
        var moveFirst = move(first, Set.of());
        var moveSecond = move(second, Set.of());
        holding = new CountDownLatch(1);
        release = new CountDownLatch(1);
        var workers = Executors.newFixedThreadPool(2);
        try {
            var winner = workers.submit(() -> store(clientA, moveFirst));
            assertThat(holding.await(10, TimeUnit.SECONDS)).isTrue();
            // From here on only the second move asks for a lock: told at the lock itself, the wait
            // below cannot pass because that move's thread had not started yet.
            lockAsked = new CountDownLatch(1);
            var waiting = workers.submit(() -> store(clientB, moveSecond));
            assertThat(lockAsked.await(10, TimeUnit.SECONDS)).isTrue();
            // The second move waits on the provider lock the first one holds.
            assertThatThrownBy(() -> waiting.get(300, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
            release.countDown();

            assertThat(winner.get(10, TimeUnit.SECONDS).moved()).isNotNull();
            ScheduleMovePersister.Outcome asked = waiting.get(10, TimeUnit.SECONDS);
            assertThat(asked.moved()).isNull();
            assertThat(asked.forbidden()).isFalse();
            assertThat(asked.confirm()).containsExactly(ScheduleMoveValidator.OVERLAP);
        } finally {
            release.countDown();
            workers.shutdownNow();
            assertThat(workers.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
        assertAt(first, TARGET, LocalTime.of(9, 0));
        assertAt(second, FROM, LocalTime.of(10, 0));
        assertThat(archived()).isEqualTo(1L);
    }

    @Test
    @DisplayName("should store a move into a taken slot when the user confirmed the overlap")
    void shouldStoreTheMove_whenTheUserConfirmedTheOverlap() {
        int taken = appointment(TARGET, DAY, LocalTime.of(9, 0), LocalTime.of(9, 14), "t");
        int moving = appointment(FROM, DAY, LocalTime.of(10, 0), LocalTime.of(10, 14), "t");

        assertThat(store(clientA, move(moving, Set.of())).confirm()).containsExactly(ScheduleMoveValidator.OVERLAP);
        assertAt(moving, FROM, LocalTime.of(10, 0));

        assertThat(store(clientA, move(moving, Set.of(ScheduleMoveValidator.OVERLAP))).moved()).isNotNull();
        assertAt(moving, TARGET, LocalTime.of(9, 0));
        assertAt(taken, TARGET, LocalTime.of(9, 0));
        assertThat(archived()).isEqualTo(1L);
    }

    @Test
    @DisplayName("should ask for the overlap when the previous day's overnight visit reaches the slot")
    void shouldAskForOverlap_whenAnOvernightVisitFromTheDayBeforeReachesTheSlot() {
        appointment(TARGET, DAY.minusDays(1), LocalTime.of(23, 0), LocalTime.of(9, 29), "t");
        int moving = appointment(FROM, DAY, LocalTime.of(10, 0), LocalTime.of(10, 14), "t");

        assertThat(store(clientA, move(moving, Set.of())).confirm()).containsExactly(ScheduleMoveValidator.OVERLAP);
        assertAt(moving, FROM, LocalTime.of(10, 0));
        assertThat(archived()).isZero();
    }

    @Test
    @DisplayName("should store the move when the only appointment in the slot is cancelled")
    void shouldStoreTheMove_whenTheSlotHoldsOnlyACancelledAppointment() {
        appointment(TARGET, DAY, LocalTime.of(9, 0), LocalTime.of(9, 14), "C");
        int moving = appointment(FROM, DAY, LocalTime.of(10, 0), LocalTime.of(10, 14), "t");

        assertThat(store(clientA, move(moving, Set.of())).moved()).isNotNull();
        assertAt(moving, TARGET, LocalTime.of(9, 0));
    }

    @Test
    @DisplayName("should refuse a move whose appointment changed after the page drew it, nothing stored")
    void shouldRefuseTheMove_whenTheAppointmentChangedSinceTheCheck() {
        int moving = appointment(FROM, DAY, LocalTime.of(10, 0), LocalTime.of(10, 14), "t");
        var outdated = new ScheduleMoveValidator.Move(moving, "1000", FROM, null, TARGET, NINE, Set.of(),
                Set.of());

        assertThatThrownBy(() -> store(clientA, outdated)).isInstanceOf(AppointmentUpdateException.class)
                .extracting(failure -> ((AppointmentUpdateException) failure).getReason())
                .isEqualTo(AppointmentUpdateException.Reason.STALE_VERSION);
        assertAt(moving, FROM, LocalTime.of(10, 0));
        assertThat(archived()).isZero();
    }

    @Test
    @DisplayName("should refuse a move to a column whose provider is no longer on file")
    void shouldRefuseTheMove_whenTheTargetProviderIsNotOnFile() {
        int moving = appointment(FROM, DAY, LocalTime.of(10, 0), LocalTime.of(10, 14), "t");
        var gone = new ScheduleMoveValidator.Move(moving, version(moving), FROM, null, "FAKE09", NINE, Set.of(),
                Set.of());

        ScheduleMovePersister.Outcome outcome = store(clientA, gone);

        assertThat(outcome.forbidden()).isTrue();
        assertThat(outcome.moved()).isNull();
        assertAt(moving, FROM, LocalTime.of(10, 0));
        assertThat(archived()).isZero();
    }

    private ScheduleMovePersister.Outcome store(LoggedInInfo client, ScheduleMoveValidator.Move move) {
        // Audit logging is qualified separately; LogAction's static mock is per thread.
        try (var audit = mockStatic(LogAction.class)) {
            return persister.store(client, move);
        }
    }

    private ScheduleMoveValidator.Move move(int appointmentNo, Set<String> acknowledged) {
        return new ScheduleMoveValidator.Move(appointmentNo, version(appointmentNo), FROM, null, TARGET, NINE,
                acknowledged, Set.of());
    }

    private int appointment(String providerNo, LocalDate date, LocalTime start, LocalTime end, String status) {
        return tx(em -> {
            Appointment row = new Appointment();
            row.setProviderNo(providerNo);
            row.setAppointmentDate(ScheduleWallClock.date(date));
            row.setStartTime(ScheduleWallClock.time(start));
            row.setEndTime(ScheduleWallClock.time(end));
            row.setStatus(status);
            row.setDemographicNo(0);
            row.setName("FAKE-slot");
            row.setReason("FAKE-move");
            row.setCreator("FAKE-creator");
            row.setCreateDateTime(new Date(1_000_000_000_000L));
            row.setBookingSource(Appointment.BookingSource.OSCAR);
            em.persist(row);
            return row.getId();
        });
    }

    private String version(int appointmentNo) {
        return tx(em -> em.find(Appointment.class, appointmentNo).getEditVersion());
    }

    private void assertAt(int appointmentNo, String providerNo, LocalTime start) {
        tx(em -> {
            Appointment row = em.find(Appointment.class, appointmentNo);
            assertThat(row.getProviderNo()).isEqualTo(providerNo);
            assertThat(ScheduleWallClock.localTime(row.getStartTime())).isEqualTo(start);
            assertThat(ScheduleWallClock.localDate(row.getAppointmentDate())).isEqualTo(DAY);
            return null;
        });
    }

    private long archived() {
        return tx(em -> em.createQuery("select count(a) from AppointmentArchive a", Long.class).getSingleResult());
    }

    private <T> T tx(Function<EntityManager, T> action) {
        return new TransactionTemplate(transactions).execute(status ->
                action.apply(SharedEntityManagerCreator.createSharedEntityManager(factory)));
    }

    private <T> T transactional(T target, Class<T> type) {
        var proxy = new ProxyFactory(target);
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return type.cast(proxy.getProxy());
    }

    /**
     * Lets the first appointment edit wait, inside the move's transaction and so after its provider
     * locks, until the test releases it; every other call goes straight through.
     */
    private ScheduleManager holdFirstEdit(ScheduleManager delegate) {
        return (ScheduleManager) Proxy.newProxyInstance(ScheduleManager.class.getClassLoader(),
                new Class<?>[] {ScheduleManager.class}, (self, method, args) -> {
                    if ("updateAppointment".equals(method.getName()) && holding != null
                            && firstEdit.compareAndSet(true, false)) {
                        holding.countDown();
                        if (!release.await(10, TimeUnit.SECONDS)) {
                            throw new IllegalStateException("the held edit was never released");
                        }
                    }
                    try {
                        return method.invoke(delegate, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
    }
}
