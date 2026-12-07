/* SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import jakarta.persistence.EntityManagerFactory;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Calendar;
import java.util.Map;
import java.util.TimeZone;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.persistenceunit.DefaultPersistenceUnitManager;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;

/**
 * The two wrong-code sums of {@link PortalMyCarlosCodeGuessLimit} executed on real rows (mycarlos#141).
 *
 * <p>The unit tests mock these queries and the MariaDB suite runs only against an owned scratch schema, so
 * without this test no default run executes them, and the parameter renumbering that came with the
 * index-usable {@code clinic_id} compare was checked only by reading. Here both queries run through the real
 * methods, inside the real approval-owned transaction, on an isolated H2 database whose rows sit on both
 * sides of the 24-hour window and of each limit: a parameter bound to the wrong index changes a sum.
 *
 * <p>H2 has no MariaDB {@code BINARY} operator, so the test's DataSource drops that keyword from the SQL it
 * is handed and nothing else: every {@code ?} keeps its position, and H2's default comparison is already
 * case-exact, which the differently-cased clinic row checks. The coordination lock (MariaDB {@code GET_LOCK}
 * in production) is a mock; it is not under test. FAKE clinics and patient numbers only.
 */
@Tag("integration")
@Tag("mycarlos")
class PortalMyCarlosCodeGuessLimitH2IntegrationTest {
    private static final String CLINIC = "clinic-a";
    private static final int PATIENT = 3100;
    private static final int OTHER_PATIENT = 3200;
    private static final Instant NOW = Instant.parse("2026-12-04T12:00:00Z");
    private static final Instant SINCE = PortalMyCarlosCodeGuessLimit.windowStart(NOW);
    private static final Instant IN_WINDOW = NOW.minusSeconds(3_600);

    private DriverManagerDataSource h2;
    private LocalContainerEntityManagerFactoryBean factoryBean;
    private PortalMyCarlosInventoryTransactions transactions;
    private PortalMyCarlosCodeGuessLimit limit;

    @BeforeEach
    void startDatabase() throws SQLException {
        h2 = new DriverManagerDataSource("jdbc:h2:mem:guess_limit_" + UUID.randomUUID().toString().replace("-", "")
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1");
        try (var c = h2.getConnection(); var q = c.createStatement()) {
            // The columns the two sums read, typed as in V1.0.84 / V1.0.86 (attempts are 0 to 5 per request there).
            q.execute("CREATE TABLE mycarlos_device_approval_challenge (challenge_id BINARY(32) PRIMARY KEY,"
                    + " clinic_id VARCHAR(64) NOT NULL, demographic_no INT NOT NULL)");
            q.execute("CREATE TABLE mycarlos_device_approval_code (challenge_id BINARY(32) PRIMARY KEY,"
                    + " clinic_id VARCHAR(64) NOT NULL, wrong_attempts INT NOT NULL CHECK (wrong_attempts BETWEEN 0 AND 5),"
                    + " issued_at DATETIME(6) NOT NULL)");
        }
        factoryBean = entityManagerFactory(withoutMariaDbBinaryKeyword(h2));
        EntityManagerFactory factory = factoryBean.getObject();
        transactions = new PortalMyCarlosInventoryTransactions(new JpaTransactionManager(factory), factory,
                mock(ProviderLabRoutingDao.class));
        limit = new PortalMyCarlosCodeGuessLimit(factory);
    }

    @AfterEach
    void closeDatabase() throws SQLException {
        if (factoryBean != null) factoryBean.destroy();
        try (var c = h2.getConnection(); var q = c.createStatement()) {
            q.execute("DROP ALL OBJECTS");
        }
    }

    @Test
    @DisplayName("should sum only this clinic's and this patient's codes inside the window, and close at exactly the limit")
    void shouldSumOnlyThisPatientsCodesInsideTheWindow_atExactlyThePatientLimit() throws SQLException {
        seedBothSidesOfEveryFilter();

        long patientSum = transactions.executeApprovalOnly(() -> limit.wrongCodesSince(CLINIC, PATIENT, SINCE));

        // 5 + 5 inside the window; not the row before it (4), at its first instant (3), the other patient's
        // (5 + 5), another clinic's (5) or the differently cased clinic id's (5).
        assertThat(patientSum).isEqualTo(PortalMyCarlosCodeGuessLimit.MAX_WRONG_CODES);
        assertThat(PortalMyCarlosCodeGuessLimit.reached(patientSum)).isTrue();

        execute("UPDATE mycarlos_device_approval_code SET wrong_attempts=4 WHERE challenge_id=?", id(1));
        long belowTheLimit = transactions.executeApprovalOnly(() -> limit.wrongCodesSince(CLINIC, PATIENT, SINCE));
        assertThat(belowTheLimit).isEqualTo(PortalMyCarlosCodeGuessLimit.MAX_WRONG_CODES - 1);
        assertThat(PortalMyCarlosCodeGuessLimit.reached(belowTheLimit)).isFalse();
    }

    @Test
    @DisplayName("should sum every patient of this clinic inside the window, and close at exactly the lowest clinic cap")
    void shouldSumEveryPatientOfThisClinicInsideTheWindow_atExactlyTheLowestClinicCap() throws SQLException {
        seedBothSidesOfEveryFilter();
        int cap = PortalMyCarlosCodeGuessLimit.MIN_CLINIC_CAP;

        long clinicSum = transactions.executeApprovalOnly(() -> limit.wrongCodesInClinicSince(CLINIC, SINCE));

        // Both patients' 5 + 5 inside the window; not the rows outside it, another clinic's or the cased one's.
        assertThat(clinicSum).isEqualTo(cap);
        assertThat(PortalMyCarlosCodeGuessLimit.clinicReached(clinicSum, cap)).isTrue();

        execute("UPDATE mycarlos_device_approval_code SET wrong_attempts=4 WHERE challenge_id=?", id(5));
        long belowTheCap = transactions.executeApprovalOnly(() -> limit.wrongCodesInClinicSince(CLINIC, SINCE));
        assertThat(belowTheCap).isEqualTo(cap - 1);
        assertThat(PortalMyCarlosCodeGuessLimit.clinicReached(belowTheCap, cap)).isFalse();
    }

    @Test
    @DisplayName("should count nothing for a clinic or patient with no rows in the window")
    void shouldCountNothing_forAClinicOrPatientWithNoRowsInTheWindow() throws SQLException {
        seedBothSidesOfEveryFilter();

        assertThat(transactions.executeApprovalOnly(() -> limit.wrongCodesSince(CLINIC, 9999, SINCE))).isZero();
        assertThat(transactions.executeApprovalOnly(() -> limit.wrongCodesInClinicSince("clinic-z", SINCE))).isZero();
        // From one instant after the newest row, nothing is left in the window.
        Instant afterEverything = IN_WINDOW.plusSeconds(1);
        assertThat(transactions.executeApprovalOnly(() -> limit.wrongCodesSince(CLINIC, PATIENT, afterEverything))).isZero();
    }

    /** Rows on both sides of the window start, the clinic, the patient and the clinic id's exact spelling. */
    private void seedBothSidesOfEveryFilter() throws SQLException {
        code(1, CLINIC, PATIENT, IN_WINDOW, 5);
        code(2, CLINIC, PATIENT, IN_WINDOW, 5);
        code(3, CLINIC, PATIENT, SINCE.minusSeconds(1), 4);   // just before the window
        code(4, CLINIC, PATIENT, SINCE, 3);                   // its first instant: the sums use issued_at > since
        code(5, CLINIC, OTHER_PATIENT, IN_WINDOW, 5);
        code(6, CLINIC, OTHER_PATIENT, IN_WINDOW, 5);
        code(7, "clinic-b", PATIENT, IN_WINDOW, 5);           // another clinic, the same patient number
        code(8, "CLINIC-A", PATIENT, IN_WINDOW, 5);           // the clinic id in another case
    }

    private void code(int n, String clinic, int patient, Instant issued, int wrong) throws SQLException {
        execute("INSERT INTO mycarlos_device_approval_challenge (challenge_id, clinic_id, demographic_no) VALUES (?,?,?)",
                id(n), clinic, patient);
        try (var c = h2.getConnection(); var q = c.prepareStatement(
                "INSERT INTO mycarlos_device_approval_code (challenge_id, clinic_id, wrong_attempts, issued_at) VALUES (?,?,?,?)")) {
            q.setBytes(1, id(n));
            q.setString(2, clinic);
            q.setInt(3, wrong);
            q.setTimestamp(4, Timestamp.from(issued), Calendar.getInstance(TimeZone.getTimeZone("UTC")));
            q.executeUpdate();
        }
    }

    private void execute(String sql, Object... values) throws SQLException {
        try (var c = h2.getConnection(); var q = c.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) q.setObject(i + 1, values[i]);
            q.executeUpdate();
        }
    }

    private static byte[] id(int n) {
        byte[] id = new byte[32];
        id[31] = (byte) n;
        return id;
    }

    /** Connections that hand H2 the same SQL with MariaDB's {@code BINARY} keyword removed, nothing else. */
    private static DataSource withoutMariaDbBinaryKeyword(DataSource target) {
        return (DataSource) Proxy.newProxyInstance(DataSource.class.getClassLoader(), new Class<?>[] {DataSource.class},
                (proxy, method, args) -> {
                    Object result = invoke(target, method, args);
                    return result instanceof Connection connection ? rewriting(connection) : result;
                });
    }

    private static Connection rewriting(Connection target) {
        return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(), new Class<?>[] {Connection.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("prepareStatement") && args != null && args[0] instanceof String sql) {
                        args = args.clone();
                        args[0] = sql.replaceAll("\\bBINARY\\s+", "");
                    }
                    return invoke(target, method, args);
                });
    }

    private static Object invoke(Object target, java.lang.reflect.Method method, Object[] args) throws Throwable {
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }

    private static LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource source) {
        var unit = new DefaultPersistenceUnitManager();
        unit.setPersistenceXmlLocations(new String[0]);
        unit.setMappingResources(new String[0]);
        unit.setDefaultPersistenceUnitName("guessLimit");
        unit.setManagedTypes(PersistenceManagedTypes.of(Property.class.getName()));
        unit.setDefaultDataSource(source);
        unit.setPersistenceUnitPostProcessors(info -> {
            info.setTransactionType(jakarta.persistence.PersistenceUnitTransactionType.RESOURCE_LOCAL);
            info.setExcludeUnlistedClasses(true);
        });
        unit.afterPropertiesSet();
        var factory = new LocalContainerEntityManagerFactoryBean();
        factory.setPersistenceUnitManager(unit);
        factory.setPersistenceUnitName("guessLimit");
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setJpaPropertyMap(Map.of("hibernate.dialect", "org.hibernate.dialect.H2Dialect",
                "hibernate.hbm2ddl.auto", "none", "jakarta.persistence.schema-generation.database.action", "none",
                "hibernate.cache.use_second_level_cache", "false"));
        factory.afterPropertiesSet();
        return factory;
    }
}
