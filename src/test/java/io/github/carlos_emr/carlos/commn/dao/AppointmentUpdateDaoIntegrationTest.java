/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.AppointmentArchive;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.AppointmentUpdateException;
import io.github.carlos_emr.carlos.managers.ScheduleManager;
import io.github.carlos_emr.carlos.managers.ScheduleManager.AppointmentUpdateAction;
import io.github.carlos_emr.carlos.managers.ScheduleManagerImpl;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.MariaDbTestUrl;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MariaDbCompatibilityDriver;
import jakarta.persistence.EntityManager;
import java.sql.DriverManager;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.Properties;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.function.Function;
import org.h2.util.DateTimeUtils;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Uses a database-free MariaDB or legacy MySQL server URL from
 * {@code CARLOS_TEST_MARIADB_URL}, or H2 when the variable is absent.
 */
@Tag("integration")
@Tag("dao")
@Tag("mariadb-native")
@Isolated("Temporarily sets the JVM timezone for JDBC timestamp conversion")
class AppointmentUpdateDaoIntegrationTest {
    private static final ZoneId TORONTO = ZoneId.of("America/Toronto");
    private static TimeZone previousTimeZone;

    private SessionFactory factory;
    private JpaTransactionManager transactions;
    private ScheduleManager manager;
    private OscarAppointmentDaoImpl appointments;
    private AppointmentArchiveDaoImpl archives;
    private String database;
    private String server;
    private final Properties credentials = new Properties();
    private final LoggedInInfo clientA = mock(LoggedInInfo.class);
    private final LoggedInInfo clientB = mock(LoggedInInfo.class);
    private int id;
    private SecurityInfoManager security;

    @BeforeAll
    static void setTorontoTimeZone() {
        previousTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone(TORONTO));
        // H2 caches the JVM zone across databases in the same test fork.
        DateTimeUtils.resetCalendar();
    }

    @AfterAll
    static void restoreTimeZone() {
        TimeZone.setDefault(previousTimeZone);
        DateTimeUtils.resetCalendar();
    }

    @BeforeEach
    void setup() throws Exception {
        String configuredServer = System.getenv("CARLOS_TEST_MARIADB_URL");
        // Validate before setting server so failure cleanup cannot connect to a rejected URL.
        server = configuredServer == null ? null : MariaDbTestUrl.requireServerUrl(configuredServer);
        database = "carlos_test_5300_" + UUID.randomUUID().toString().replace("-", "");
        String url = "jdbc:h2:mem:" + database + ";MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=5000";
        credentials.setProperty("user", System.getenv().getOrDefault("CARLOS_TEST_MARIADB_USER", "root"));
        credentials.setProperty("password", System.getenv().getOrDefault("CARLOS_TEST_MARIADB_PASSWORD", ""));
        if (server != null) {
            try (var connection = DriverManager.getConnection(MariaDbTestUrl.toNativeUrl(server), credentials);
                 var statement = connection.createStatement()) {
                assertThat(connection.getMetaData().getDatabaseProductVersion()).contains("MariaDB");
                statement.executeUpdate("CREATE DATABASE " + database);
            }
            url = server + database + "?connectionTimeZone=" + TORONTO.getId();
        }
        var configuration = new Configuration().addAnnotatedClass(Appointment.class).addAnnotatedClass(AppointmentArchive.class)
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
        var vendor = new org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter();
        configuration.getProperties().putAll(vendor.getJpaPropertyMap());
        factory = configuration.buildSessionFactory();
        if (server != null) {
            // Match the production column, rather than Hibernate's fractional TIMESTAMP default.
            try (var connection = DriverManager.getConnection(MariaDbTestUrl.toNativeUrl(server + database), credentials);
                 var statement = connection.createStatement()) {
                statement.executeUpdate("ALTER TABLE appointment MODIFY updatedatetime DATETIME NULL");
            }
        }
        transactions = new JpaTransactionManager(factory);
        transactions.setJpaDialect(vendor.getJpaDialect());
        appointments = spy(new OscarAppointmentDaoImpl());
        archives = spy(new AppointmentArchiveDaoImpl());
        var em = SharedEntityManagerCreator.createSharedEntityManager(factory);
        ReflectionTestUtils.setField(appointments, "entityManager", em);
        ReflectionTestUtils.setField(archives, "entityManager", em);
        var target = new ScheduleManagerImpl();
        ReflectionTestUtils.setField(target, "oscarAppointmentDao", appointments);
        ReflectionTestUtils.setField(target, "appointmentArchiveDao", archives);
        security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_appointment"), eq("w"), isNull())).thenReturn(true);
        ReflectionTestUtils.setField(target, "securityInfoManager", security);
        when(clientA.getLoggedInProviderNo()).thenReturn("FAKE-A");
        when(clientB.getLoggedInProviderNo()).thenReturn("FAKE-B");
        var proxy = new ProxyFactory(target);
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        manager = (ScheduleManager) proxy.getProxy();
        id = tx(entityManager -> {
            Appointment row = new Appointment();
            row.setReason("FAKE-original");
            row.setCreator("FAKE-creator");
            row.setCreatorSecurityId(7);
            row.setBookingSource(Appointment.BookingSource.OSCAR);
            row.setCreateDateTime(new Date(1_000_000_000_000L));
            entityManager.persist(row);
            return row.getId();
        });
    }

    @AfterEach
    void cleanup() throws Exception {
        try {
            if (factory != null) factory.close();
        } finally {
            if (server != null && database != null) {
                try (var connection = DriverManager.getConnection(MariaDbTestUrl.toNativeUrl(server), credentials);
                     var statement = connection.createStatement()) {
                    statement.executeUpdate("DROP DATABASE IF EXISTS " + database);
                }
            }
        }
    }

    private <T> T tx(Function<EntityManager, T> action) {
        return new TransactionTemplate(transactions).execute(status -> {
            var em = SharedEntityManagerCreator.createSharedEntityManager(factory);
            return action.apply(em);
        });
    }

    private Appointment read() {
        return tx(em -> em.find(Appointment.class, id));
    }

    private Appointment save(LoggedInInfo client, String version, Consumer<Appointment> edit) {
        // Audit logging is separate from the appointment persistence exercised here.
        try (var audit = mockStatic(LogAction.class)) {
            return manager.updateAppointment(client, id, version, edit);
        }
    }

    private void assertState(String reason, long archiveCount) {
        tx(em -> {
            Appointment row = em.find(Appointment.class, id);
            assertThat(row.getReason()).isEqualTo(reason);
            assertThat(row.getCreator()).isEqualTo("FAKE-creator");
            assertThat(row.getCreatorSecurityId()).isEqualTo(7);
            assertThat(row.getBookingSource()).isEqualTo(Appointment.BookingSource.OSCAR);
            assertThat(row.getCreateDateTime().getTime()).isEqualTo(1_000_000_000_000L);
            assertThat(em.createQuery("select count(a) from AppointmentArchive a", Long.class).getSingleResult())
                    .isEqualTo(archiveCount);
            return null;
        });
    }

    @Test
    void shouldRefuseStoredPatient_beforeArchivalOrMutation() {
        tx(em -> { em.find(Appointment.class,id).setDemographicNo(42); return null; });
        assertThatThrownBy(() -> save(clientA,null,row -> row.setReason("FAKE-denied")))
                .isInstanceOf(io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException.class);
        assertState("FAKE-original",0);
        assertThat(read().getDemographicNo()).isEqualTo(42);
    }

    @Test
    void shouldRollbackArchiveAndEdit_whenReplacementPatientIsDenied() {
        tx(em -> { em.find(Appointment.class,id).setDemographicNo(42); return null; });
        when(security.hasPrivilege(clientA,"_appointment","w","42")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(clientA,42)).thenReturn(true);
        assertThatThrownBy(() -> save(clientA,null,row -> {
            row.setReason("FAKE-denied"); row.setDemographicNo(43);
        })).isInstanceOf(io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException.class);
        assertState("FAKE-original",0);
        assertThat(read().getDemographicNo()).isEqualTo(42);
    }

    @Test
    void shouldAllowAssignedPatientWrite_withoutReadPermission() {
        tx(em -> { em.find(Appointment.class,id).setDemographicNo(42); return null; });
        when(security.hasPrivilege(clientA,"_appointment","w","42")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(clientA,42)).thenReturn(true);
        save(clientA,null,row -> row.setReason("FAKE-write-only"));
        assertState("FAKE-write-only",1);
        verify(security,never()).hasPrivilege(any(),eq("_appointment"),eq("r"),any());
    }

    @Test
    void shouldRollbackFieldEditAndArchive_whenAuditFails() {
        Appointment original = read();
        String appointmentId = Integer.toString(id);
        try (var audit = mockStatic(LogAction.class)) {
            audit.when(() -> LogAction.addLogStrict(clientA, AppointmentUpdateAction.STATUS.auditName(),
                    LogConst.CON_APPT, appointmentId, null, "id=" + appointmentId))
                    .thenThrow(new IllegalStateException("Synthetic audit failure"));

            assertThatThrownBy(() -> manager.updateAppointment(clientA, id, original.getEditVersion(),
                    AppointmentUpdateAction.STATUS, row -> row.setStatus("C")))
                    .isInstanceOf(IllegalStateException.class).hasMessage("Synthetic audit failure");
        }
        assertState("FAKE-original", 0);
        Appointment persisted = read();
        assertThat(persisted.getStatus()).isEqualTo(original.getStatus());
        assertThat(persisted.getEditVersion()).isEqualTo(original.getEditVersion());
        assertThat(persisted.getLastUpdateUser()).isEqualTo(original.getLastUpdateUser());
    }

    @Test
    void shouldRejectSecondClient_andKeepOriginalArchive() {
        String a = read().getEditVersion();
        String b = read().getEditVersion();
        Appointment saved = save(clientA, a, row -> row.setReason("FAKE-first"));
        assertThat(saved.getEditVersion()).isNotEqualTo(a).isEqualTo(read().getEditVersion());
        assertThat(read().getLastUpdateUser()).isEqualTo("FAKE-A");
        assertThatThrownBy(() -> save(clientB, b, row -> row.setReason("FAKE-stale")))
                .isInstanceOfSatisfying(AppointmentUpdateException.class,
                        e -> assertThat(e.getReason()).isEqualTo(AppointmentUpdateException.Reason.STALE_VERSION));
        assertState("FAKE-first", 1);
        tx(em -> {
            assertThat(em.createQuery("from AppointmentArchive", AppointmentArchive.class).getSingleResult().getReason())
                    .isEqualTo("FAKE-original");
            return null;
        });
        save(clientB, saved.getEditVersion(), row -> row.setReason("FAKE-fresh"));
        assertState("FAKE-fresh", 2);
    }

    /** Verifies that a legacy write archives newer data and invalidates the previous read token. */
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @org.junit.jupiter.params.provider.ValueSource(strings = {" ", "\t\n"})
    void shouldPreserveLegacyLastWriterWins_whenVersionIsAbsentOrBlank(String version) {
        String originalVersion = read().getEditVersion();
        Appointment first = save(clientA, originalVersion, row -> row.setReason("FAKE-first"));
        Appointment legacy = save(clientB, version, row -> row.setReason("FAKE-legacy"));
        assertState("FAKE-legacy", 2);
        assertThat(legacy.getEditVersion()).isNotEqualTo(first.getEditVersion())
                .isEqualTo(read().getEditVersion());
        assertThat(read().getLastUpdateUser()).isEqualTo("FAKE-B");
        tx(em -> {
            assertThat(em.createQuery("from AppointmentArchive order by id", AppointmentArchive.class)
                    .getResultList()).extracting(AppointmentArchive::getReason)
                    .containsExactly("FAKE-original", "FAKE-first");
            return null;
        });
        assertThatThrownBy(() -> save(clientA, first.getEditVersion(), row -> row.setReason("FAKE-stale")))
                .isInstanceOfSatisfying(AppointmentUpdateException.class,
                        e -> assertThat(e.getReason()).isEqualTo(AppointmentUpdateException.Reason.STALE_VERSION));
        assertState("FAKE-legacy", 2);
    }

    @Test
    void shouldSerializeConcurrentEdits_andRejectTheWaitingStaleWriter() throws Exception {
        String version = read().getEditVersion();
        var locked = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var attempted = new CountDownLatch(1);
        var workers = Executors.newFixedThreadPool(2);
        try {
            var first = workers.submit(() -> save(clientA, version, row -> {
                locked.countDown();
                try {
                    assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
                row.setReason("FAKE-winner");
            }));
            assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();
            var second = workers.submit(() -> {
                attempted.countDown();
                return catchThrowable(() -> save(clientB, version, row -> row.setReason("FAKE-loser")));
            });
            assertThat(attempted.await(10, TimeUnit.SECONDS)).isTrue();
            assertThatThrownBy(() -> second.get(200, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
            release.countDown();
            first.get(10, TimeUnit.SECONDS);
            assertThat(second.get(10, TimeUnit.SECONDS)).isInstanceOf(AppointmentUpdateException.class);
            assertState("FAKE-winner", 1);
        } finally {
            release.countDown();
            workers.shutdownNow();
            assertThat(workers.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void shouldAdvanceStoredVersion_whenWritesShareAClockSecond() {
        // Midnight UTC is an unambiguous evening time in Toronto, including on clock-change days.
        Date future = Date.from(Instant.now().truncatedTo(ChronoUnit.DAYS).plus(Duration.ofDays(2)));
        setStoredUpdateTime(future);
        String version = read().getEditVersion();
        Appointment first = save(clientA, version, row -> {
            row.setReason("FAKE-first");
            row.setUpdateDateTime(new Date(0));
        });
        assertThat(Long.parseLong(first.getEditVersion())).isEqualTo(future.getTime() + 1000);
        Appointment second = save(clientB, first.getEditVersion(), row -> row.setReason("FAKE-second"));
        assertThat(Long.parseLong(second.getEditVersion())).isEqualTo(future.getTime() + 2000);
        assertThat(read().getEditVersion()).isEqualTo(second.getEditVersion());
        assertState("FAKE-second", 2);
    }

    @Test
    void shouldReuseReturnedVersion_whenEditEntersTheRepeatedHour() {
        var rules = TORONTO.getRules();
        var transition = rules.nextTransition(Instant.now().plus(Duration.ofDays(1)));
        if (!transition.isOverlap()) {
            transition = rules.nextTransition(transition.getInstant());
        }
        // Seed one second before the first occurrence of the repeated hour. The update
        // advances the version by a second, reaching a DATETIME with two possible instants.
        var firstOccurrence = transition.getDateTimeAfter().toInstant(transition.getOffsetBefore());
        setStoredUpdateTime(Date.from(firstOccurrence.minusSeconds(1)));
        String original = read().getEditVersion();
        assertThat(original).isEqualTo(Long.toString(firstOccurrence.minusSeconds(1).toEpochMilli()));

        Appointment first = save(clientA, original, row -> row.setReason("FAKE-first"));
        assertThat(first.getEditVersion()).isNotEqualTo(original).isEqualTo(read().getEditVersion());

        Appointment second = save(clientB, first.getEditVersion(), row -> row.setReason("FAKE-second"));
        assertThat(second.getEditVersion()).isNotEqualTo(first.getEditVersion()).isEqualTo(read().getEditVersion());
        assertThatThrownBy(() -> save(clientA, original, row -> row.setReason("FAKE-stale")))
                .isInstanceOfSatisfying(AppointmentUpdateException.class,
                        error -> assertThat(error.getReason()).isEqualTo(AppointmentUpdateException.Reason.STALE_VERSION));
        assertState("FAKE-second", 2);
    }

    private void setStoredUpdateTime(Date value) {
        tx(em -> {
            em.createNativeQuery("update appointment set updatedatetime=:version where appointment_no=:id")
                    .setParameter("version", value).setParameter("id", id).executeUpdate();
            return null;
        });
    }

    @Test
    void shouldInvalidateReadVersion_whenBulkStatusUpdateSkipsEntityCallbacks() {
        String version = read().getEditVersion();
        tx(em -> {
            assertThat(appointments.updateApptStatus(id + ",2147483648,999999999999999999999,1) OR 1=1 --", "B")).isEqualTo(1);
            return null;
        });
        assertThat(read().getEditVersion()).isNotEqualTo(version);
        assertThat(read().getStatus()).isEqualTo("B");
        assertThatThrownBy(() -> save(clientA, version, row -> row.setReason("FAKE-stale")))
                .isInstanceOfSatisfying(AppointmentUpdateException.class,
                        e -> assertThat(e.getReason()).isEqualTo(AppointmentUpdateException.Reason.STALE_VERSION));
        assertState("FAKE-original", 0);
    }

    @Test
    void shouldInvalidateReadVersion_whenLegacyJdbcStatusUpdateSkipsEntityCallbacks() {
        String version = read().getEditVersion();
        String[][] registry = (String[][]) ReflectionTestUtils.getField(
                new io.github.carlos_emr.carlos.dao.ProviderDao(), "dbQueries");
        String sql = java.util.Arrays.stream(registry).filter(entry -> "updateapptstatus".equals(entry[0]))
                .findFirst().orElseThrow()[1];
        tx(em -> {
            em.unwrap(org.hibernate.Session.class).doWork(connection -> {
                try (var update = connection.prepareStatement(sql)) {
                    update.setString(1, "B");
                    update.setString(2, "FAKE-B");
                    update.setInt(3, id);
                    assertThat(update.executeUpdate()).isEqualTo(1);
                }
            });
            return null;
        });
        assertThat(read().getEditVersion()).isNotEqualTo(version);
        assertThatThrownBy(() -> save(clientA, version, row -> row.setReason("FAKE-stale")))
                .isInstanceOfSatisfying(AppointmentUpdateException.class,
                        e -> assertThat(e.getReason()).isEqualTo(AppointmentUpdateException.Reason.STALE_VERSION));
        assertState("FAKE-original", 0);
    }

    @Test
    void shouldRollbackArchiveAndMutation_whenFlushFails() {
        String version = read().getEditVersion();
        doThrow(new IllegalStateException("synthetic flush failure")).when(appointments).flush();
        assertThatThrownBy(() -> save(clientA, version, row -> row.setReason("FAKE-rejected")))
                .isInstanceOf(IllegalStateException.class);
        assertState("FAKE-original", 0);
        assertThat(read().getEditVersion()).isEqualTo(version);
    }

    /** Exercises optional tokens on imported rows that have no update timestamp. */
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @org.junit.jupiter.params.provider.ValueSource(strings = {"unversioned", " "})
    void shouldSupportLegacyNullTimestamps_withOptionalVersion(String version) {
        tx(em -> {
            em.createNativeQuery("update appointment set updatedatetime=null where appointment_no=:id")
                    .setParameter("id", id).executeUpdate();
            return null;
        });
        assertThat(read().getEditVersion()).isEqualTo("unversioned");
        save(clientA, version, row -> row.setReason("FAKE-upgraded"));
        assertState("FAKE-upgraded", 1);
        assertThatThrownBy(() -> save(clientB, "unversioned", row -> row.setReason("FAKE-stale")))
                .isInstanceOf(AppointmentUpdateException.class);
    }
}
