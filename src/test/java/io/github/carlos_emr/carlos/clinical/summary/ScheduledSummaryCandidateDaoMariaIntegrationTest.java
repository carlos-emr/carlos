/*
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
package io.github.carlos_emr.carlos.clinical.summary;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.clinical.summary.ScheduledSummaryCandidateDao.Booking;
import jakarta.persistence.EntityManagerFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.persistenceunit.DefaultPersistenceUnitManager;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.support.PersistenceAnnotationBeanPostProcessor;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/**
 * The background planner's queries against a real MariaDB schema: which appointments count as booked (cancelled,
 * no-show and deleted do not; a rescheduled one counts on its new day only), the earliest appointment per patient, the
 * last kept visit, and documents by received date (the first set of {@code receivedDate}, {@code contentdatetime} and
 * {@code updatedatetime}), newest first, live and linked only.
 *
 * <p>Skipped unless {@code -Dclinical.summary.test.credentials} names the owned scratch schema of
 * {@link SavedDocumentSummaryMariaIntegrationTest}. Every row is FAKE and removed again: appointments and merges of the
 * FAKE patients 990101 to 990104 and documents with this class's file prefix only.
 *
 * @since 2026-12-03
 */
@Tag("integration")
class ScheduledSummaryCandidateDaoMariaIntegrationTest {
    private static final String SCHEMA = "claude_scratch_s2_summary_it_20261203";
    private static final String FILE_PREFIX = "s3-it-fake-";
    private static final int[] PATIENTS = {990101, 990102, 990103, 990104};
    private static final LocalDate DAY = LocalDate.parse("2026-12-03");
    private static final String INSERT_APPOINTMENT = """
            INSERT INTO appointment (provider_no, appointment_date, start_time, end_time, name, demographic_no, notes, reason, status)
            VALUES ('999998', ?, ?, ?, 'FAKE', ?, '', 'FAKE', ?)""";
    private static final String INSERT_DOCUMENT = """
            INSERT INTO document (doctype, docdesc, docfilename, contenttype, status, restrictToProgram, receivedDate,
                contentdatetime, updatedatetime)
            VALUES ('lab', 'FAKE', ?, 'application/pdf', ?, 0, ?, ?, ?)""";
    private static final String INSERT_LINK = """
            INSERT INTO ctl_document (module, module_id, document_no, status) VALUES ('demographic', ?, ?, 'A')""";
    private static final String INSERT_MERGE = """
            INSERT INTO demographic_merged (demographic_no, merged_to, deleted, lastUpdateUser) VALUES (?, ?, ?, '999998')""";
    private static final String DELETE_APPOINTMENTS = "DELETE FROM appointment WHERE demographic_no = ?";
    private static final String DELETE_MERGES = "DELETE FROM demographic_merged WHERE demographic_no = ? OR merged_to = ?";
    private static final String DELETE_LINKS = """
            DELETE FROM ctl_document WHERE document_no IN (SELECT document_no FROM document WHERE docfilename LIKE ?)""";
    private static final String DELETE_DOCUMENTS = "DELETE FROM document WHERE docfilename LIKE ?";
    private static DriverManagerDataSource source;
    private static AnnotationConfigApplicationContext context;
    private ScheduledSummaryCandidateDao dao;

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class TestContext {
        @Bean static PersistenceAnnotationBeanPostProcessor injection() { return new PersistenceAnnotationBeanPostProcessor(); }

        @Bean DataSource dataSource() { return source; }

        @Bean LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource ds) {
            var unit = new DefaultPersistenceUnitManager();
            unit.setPersistenceXmlLocations(new String[0]);
            unit.setMappingResources(new String[0]);
            unit.setDefaultPersistenceUnitName("entityManagerFactory");
            unit.setManagedTypes(PersistenceManagedTypes.of());
            unit.setDefaultDataSource(ds);
            unit.setPersistenceUnitPostProcessors(info -> {
                info.setTransactionType(jakarta.persistence.PersistenceUnitTransactionType.RESOURCE_LOCAL);
                info.setExcludeUnlistedClasses(true);
            });
            unit.afterPropertiesSet();
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setPersistenceUnitManager(unit);
            factory.setPersistenceUnitName("entityManagerFactory");
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(Map.of("hibernate.dialect", "org.hibernate.dialect.MariaDBDialect",
                    "hibernate.boot.allow_jdbc_metadata_access", "true", "hibernate.hbm2ddl.auto", "none",
                    "jakarta.persistence.schema-generation.database.action", "none"));
            return factory;
        }

        @Bean JpaTransactionManager transactionManager(EntityManagerFactory f) { return new JpaTransactionManager(f); }

        @Bean ScheduledSummaryCandidateDao candidates() { return new ScheduledSummaryCandidateDao(); }
    }

    @BeforeAll
    static void start() throws Exception {
        String path = System.getProperty("clinical.summary.test.credentials");
        Assumptions.assumeTrue(path != null, "owned scratch MariaDB schema credentials required");
        JsonNode credentials = new ObjectMapper().readTree(Files.readAllBytes(Path.of(path)));
        assertThat(credentials.get("schema").textValue()).isEqualTo(SCHEMA);
        source = new DriverManagerDataSource(credentials.get("url").textValue(), credentials.get("username").textValue(),
                credentials.get("password").textValue());
        try (var c = source.getConnection(); var q = c.createStatement(); var r = q.executeQuery("SELECT DATABASE()")) {
            assertThat(r.next()).isTrue();
            assertThat(r.getString(1)).isEqualTo(SCHEMA);
        }
        context = new AnnotationConfigApplicationContext(TestContext.class);
    }

    @AfterAll
    static void close() {
        if (context != null) context.close();
    }

    @BeforeEach
    void setUp() throws SQLException {
        cleanUp();
        dao = context.getBean(ScheduledSummaryCandidateDao.class);
    }

    @AfterEach
    void tearDown() throws SQLException {
        cleanUp();
    }

    /** Removes only what this class made: its FAKE patients' appointments and its FAKE documents. */
    private static void cleanUp() throws SQLException {
        try (var c = source.getConnection()) {
            for (int patient : PATIENTS) {
                try (var q = c.prepareStatement(DELETE_APPOINTMENTS)) {
                    q.setInt(1, patient);
                    q.executeUpdate();
                }
                try (var q = c.prepareStatement(DELETE_MERGES)) {
                    q.setInt(1, patient);
                    q.setInt(2, patient);
                    q.executeUpdate();
                }
            }
            try (var q = c.prepareStatement(DELETE_LINKS)) {
                q.setString(1, FILE_PREFIX + "%");
                q.executeUpdate();
            }
            try (var q = c.prepareStatement(DELETE_DOCUMENTS)) {
                q.setString(1, FILE_PREFIX + "%");
                q.executeUpdate();
            }
        }
    }

    private static void appointment(int patient, LocalDate day, String start, String status) throws SQLException {
        try (var c = source.getConnection(); var q = c.prepareStatement(INSERT_APPOINTMENT)) {
            q.setDate(1, java.sql.Date.valueOf(day));
            q.setTime(2, java.sql.Time.valueOf(LocalTime.parse(start)));
            q.setTime(3, java.sql.Time.valueOf(LocalTime.parse(start).plusMinutes(15)));
            q.setInt(4, patient);
            q.setString(5, status);
            q.executeUpdate();
        }
    }

    /** A FAKE document, linked to {@code patient} when positive; dates may be null. @return its number */
    private static int document(int patient, String status, LocalDate received, String contentDateTime, String updated)
            throws SQLException {
        try (var c = source.getConnection()) {
            int id;
            try (var q = c.prepareStatement(INSERT_DOCUMENT, java.sql.Statement.RETURN_GENERATED_KEYS)) {
                q.setString(1, FILE_PREFIX + System.nanoTime() + ".pdf");
                q.setString(2, status);
                q.setDate(3, received == null ? null : java.sql.Date.valueOf(received));
                q.setTimestamp(4, contentDateTime == null ? null : java.sql.Timestamp.valueOf(java.time.LocalDateTime.parse(contentDateTime)));
                q.setTimestamp(5, updated == null ? null : java.sql.Timestamp.valueOf(java.time.LocalDateTime.parse(updated)));
                q.executeUpdate();
                try (var keys = q.getGeneratedKeys()) {
                    keys.next();
                    id = keys.getInt(1);
                }
            }
            if (patient > 0) {
                try (var q = c.prepareStatement(INSERT_LINK)) {
                    q.setInt(1, patient);
                    q.setInt(2, id);
                    q.executeUpdate();
                }
            }
            return id;
        }
    }

    private java.util.List<Booking> fakeBookings(LocalDate day) {
        return dao.bookingsOn(day).stream().filter(b -> b.demographicNo() >= 990101 && b.demographicNo() <= 990103).toList();
    }

    @Test
    void shouldCountOnlyBookedAppointments_earliestFirst() throws Exception {
        appointment(990101, DAY, "10:00", "t");
        appointment(990101, DAY, "08:45", "H"); // here: kept, and the patient's earliest
        appointment(990102, DAY, "09:00", "C"); // cancelled
        appointment(990102, DAY, "11:00", "N"); // no-show
        appointment(990103, DAY, "09:30", null);
        appointment(990103, DAY, "07:00", "D"); // deleted
        assertThat(fakeBookings(DAY)).containsExactly(new Booking(990101, LocalTime.parse("08:45")),
                new Booking(990103, LocalTime.parse("09:30")));
    }

    @Test
    void shouldReadTheStatusCaseSensitively() throws Exception {
        // Lower-case letters are other statuses, never "cancelled".
        appointment(990101, DAY, "09:00", "c");
        assertThat(fakeBookings(DAY)).containsExactly(new Booking(990101, LocalTime.parse("09:00")));
    }

    @Test
    void shouldCountARescheduledAppointment_onItsNewDayOnly() throws Exception {
        // The old slot cancelled, a new one booked the next day.
        appointment(990101, DAY, "09:00", "C");
        appointment(990101, DAY.plusDays(1), "14:00", "t");
        assertThat(fakeBookings(DAY)).isEmpty();
        assertThat(fakeBookings(DAY.plusDays(1))).containsExactly(new Booking(990101, LocalTime.parse("14:00")));
    }

    @Test
    void shouldFindTheLastKeptVisit_beforeTheDay() throws Exception {
        appointment(990101, DAY.minusDays(40), "09:00", "B");
        appointment(990101, DAY.minusDays(10), "09:00", "C"); // cancelled: not a visit
        appointment(990101, DAY, "09:00", "t");               // today: not before the day
        assertThat(dao.lastVisitBefore(990101, DAY)).contains(DAY.minusDays(40));
        assertThat(dao.lastVisitBefore(990102, DAY)).isEmpty();
    }

    @Test
    void shouldNotCountAPastAppointmentLeftAtToDo_asTheLastVisit() throws Exception {
        appointment(990101, DAY.minusDays(40), "09:00", "B");
        appointment(990101, DAY.minusDays(5), "09:00", "t");  // never marked seen: not a kept visit
        appointment(990101, DAY.minusDays(3), "09:00", "T");  // daysheet printed: still counts, as before
        assertThat(dao.lastVisitBefore(990101, DAY)).contains(DAY.minusDays(3));
        appointment(990102, DAY.minusDays(20), "09:00", "H");
        appointment(990102, DAY.minusDays(2), "09:00", "t");
        assertThat(dao.lastVisitBefore(990102, DAY)).contains(DAY.minusDays(20));
    }

    @Test
    void shouldListLiveDocumentsByReceivedDate_newestFirst() throws Exception {
        LocalDate since = DAY.minusDays(30);
        int received = document(990101, "A", DAY.minusDays(2), "2025-01-01T00:00", "2026-12-01T10:00");
        int byContent = document(990101, "A", null, "2026-11-20T08:00", "2026-12-02T10:00");
        int byUpdate = document(990101, "A", null, null, "2026-11-25T08:00");
        int old = document(990101, "A", DAY.minusDays(60), null, "2026-12-02T10:00"); // received too long ago
        int deleted = document(990101, "D", DAY.minusDays(1), null, null);
        int otherPatient = document(990102, "A", DAY.minusDays(1), null, null);
        int unlinked = document(0, "A", DAY.minusDays(1), null, null);
        int onTheDay = document(990101, "A", since, null, null); // received on the first day of the window
        var found = dao.documentsSince(990101, since, 50);
        assertThat(found).containsExactly(received, byUpdate, byContent, onTheDay);
        assertThat(found).doesNotContain(old, deleted, otherPatient, unlinked);
        assertThat(dao.documentsSince(990101, since, 2)).containsExactly(received, byUpdate);
    }

    @Test
    void shouldReadTheSource_ofALiveLinkedDocumentOnly() throws Exception {
        int live = document(990101, "A", DAY, null, null);
        int deleted = document(990101, "D", DAY, null, null);
        int unlinked = document(0, "A", DAY, null, null);
        var found = dao.source(live).orElseThrow();
        assertThat(found.demographicNo()).isEqualTo(990101);
        assertThat(found.filename()).startsWith(FILE_PREFIX);
        assertThat(found.contentType()).isEqualTo("application/pdf");
        assertThat(dao.source(deleted)).isEmpty();
        assertThat(dao.source(unlinked)).isEmpty();
    }

    @Test
    void shouldFindBothSidesOfACurrentMerge_andNotAnUndoneOne() throws Exception {
        try (var c = source.getConnection(); var q = c.prepareStatement(INSERT_MERGE)) {
            q.setInt(1, 990101); // merged into 990102, current
            q.setInt(2, 990102);
            q.setInt(3, 0);
            q.executeUpdate();
            q.setInt(1, 990103); // merged into 990104, then undone
            q.setInt(2, 990104);
            q.setInt(3, 1);
            q.executeUpdate();
        }
        assertThat(dao.inMerge(990101)).isTrue();
        assertThat(dao.inMerge(990102)).isTrue();
        assertThat(dao.inMerge(990103)).isFalse();
        assertThat(dao.inMerge(990104)).isFalse();
    }
}
