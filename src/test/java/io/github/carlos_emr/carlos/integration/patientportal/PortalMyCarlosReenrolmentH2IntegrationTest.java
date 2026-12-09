/* SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.junit.jupiter.api.Assertions.*;

import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalTypes.Scope;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.FakeMail;
import jakarta.persistence.EntityManagerFactory;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * Re-enrolment (issue #6475 item 7.4) on the real myCarlos schema in an in-memory H2 database, so that every
 * default build runs the locking read ({@link PortalMyCarlosReenrolmentDao#currentKeyIdsForUpdate}, with its
 * {@code FOR UPDATE}), the 30-day count and the re-enrolment write path on real rows. The MariaDB suite it
 * extends runs only against an owned scratch schema, so without this class nothing outside mocks ran them.
 *
 * <p>It inherits the three MariaDB cases unchanged (re-enrol by code after the only device was removed, a
 * matched code left for staff by default, a second re-enrolment within 30 days left for staff) and adds two:
 * a device the patient removed in the portal (fenced by the delivery sync, still current in CARLOS) allows a
 * re-enrolment, and a patient who still has one device that can receive gets no challenge.
 *
 * <p>The schema is the Flyway migrations themselves (V1.0.21/22 for the coordination row, V1.0.84 to V1.0.86),
 * with only what H2 cannot read rewritten: character sets, collations and engines are dropped, {@code BOOLEAN}
 * becomes MariaDB's own {@code TINYINT}, {@code DATE_ADD(x, INTERVAL n SECOND)} becomes H2's {@code DATEADD},
 * the preflight procedures and security-object rows are skipped, and a check constraint whose name another table
 * already uses (MariaDB scopes the names per table, H2 per schema) gets the table's name added. {@code demographic}
 * and {@code property} are reduced to the columns the code reads. The connections remove MariaDB's
 * {@code BINARY} keyword from the SQL they prepare and spell its null-safe {@code <=>} as the standard
 * {@code IS NOT DISTINCT FROM}, and change nothing else: every {@code ?} keeps its position. H2
 * compares case-exactly anyway, so these tests do not show that the {@code BINARY} comparisons are needed; the
 * MariaDB suite does. The tests are single-threaded: they run the {@code FOR UPDATE} reads but do not show that
 * the locks keep two concurrent requests apart (H2's row locks are not MariaDB's). FAKE patients, keys and
 * addresses only.
 *
 * @since 2026-12-04
 */
@Tag("integration")
@Tag("mycarlos")
@Isolated
class PortalMyCarlosReenrolmentH2IntegrationTest extends PortalMyCarlosReenrolmentMariaIntegrationTest {
    private static final Path MIGRATIONS = Path.of("database/mysql/migration/common");
    private static final List<String> SCHEMA = List.of("V1.0.21__serialize_missing_lab_routing_creation.sql",
            "V1.0.22__add_lab_routing_lock_audit_columns.sql", "V1.0.84__mycarlos_accepted_device_approval.sql",
            "V1.0.85__mycarlos_sender_outbox.sql", "V1.0.86__mycarlos_device_approval_code.sql");
    private static final String FIFTH_REQUEST = "1e6c7b8a-9f0e-4dbd-8c2b-5a6f7e8d9c0b";

    /** Replaces the MariaDB suite's start: builds the H2 schema and the same Spring context over it. */
    @Override
    @BeforeAll
    void start() throws Exception {
        String url = "jdbc:h2:mem:reenrol_" + UUID.randomUUID().toString().replace("-", "")
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;NON_KEYWORDS=VALUE,KEY;DB_CLOSE_DELAY=-1";
        var h2 = new WithoutBinaryKeyword(url);
        try (var c = h2.getConnection(); var q = c.createStatement()) {
            q.execute("CREATE TABLE demographic (demographic_no INT PRIMARY KEY)");
            q.execute("INSERT INTO demographic (demographic_no) VALUES (1), (2)");
            q.execute("CREATE TABLE property (id INT NOT NULL AUTO_INCREMENT PRIMARY KEY, name VARCHAR(255) NOT NULL DEFAULT '',"
                    + " value VARCHAR(2000) DEFAULT NULL, provider_no VARCHAR(6) DEFAULT '')");
            for (String file : SCHEMA) load(q, Files.readString(MIGRATIONS.resolve(file)));
        }
        PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.source = h2;
        PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.context =
                new AnnotationConfigApplicationContext(PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.TestContext.class);
        var data = PortalMyCarlosDeviceApprovalStateTestSupport.fixture();
        PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.data = data;
        PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.scope = new Scope(data.path("clinic_id").asText(),
                data.path("recipient_id").asText(), data.path("public_portal_base_url").asText());
        PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.clinicKey = PortalMyCarlosDeviceApprovalStateTestSupport.privateKey(
                data.path("keys").path("clinic"), "FAKE_private_pkcs8_b64url", "EC");
    }

    /** Replaces the MariaDB suite's close: closes the context, drops the database and clears the shared fields. */
    @Override
    @AfterAll
    void close() {
        var context = PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.context;
        var source = PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.source;
        PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.context = null;
        PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.source = null;
        if (context != null) context.close();
        if (source != null) {
            try (var c = source.getConnection(); var q = c.createStatement()) {
                q.execute("DROP ALL OBJECTS");
            } catch (SQLException e) {
                throw new IllegalStateException("could not drop the in-memory H2 database", e);
            }
        }
    }

    @Test
    void shouldReenrolByCode_whenTheOnlyDeviceWasRemovedInThePortalAndFenced() throws Exception {
        var portal = portal();
        var mail = new FakeMail();
        var job = service(portal);
        job.syncCodes(portalService(), PortalMyCarlosApprovalPolicy.CODE, mail);
        acceptByCode(job, portal, mail, firstRequest(), "first");
        long binding = Long.parseLong(sql("SELECT id FROM mycarlos_patient_binding"));

        // The patient removed the device in the portal: the delivery sync fences it, and CARLOS still holds it as current.
        String clinic = PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.scope.clinicId();
        var factory = PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.context.getBean(EntityManagerFactory.class);
        PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.context.getBean(PortalMyCarlosDeviceApprovalTransactions.class)
                .withApprovalState(() -> {
                    new PortalMyCarlosDeliveryOutboxDao(factory).fenceDevice(clinic, keyId("first"));
                    return null;
                });
        assertEquals(List.of(keyId("first")), inApprovalTransaction(dao -> dao.currentKeyIdsForUpdate(binding)));

        later(60);
        portal.laterIntents.add(newDeviceIntent("candidate", FIFTH_REQUEST));
        assertEquals(1, job.syncCodes(portalService(), PortalMyCarlosApprovalPolicy.CODE, mail).challenged());
        assertEquals(Long.toString(binding),
                sql("SELECT binding_id FROM mycarlos_device_approval_challenge WHERE consumed_at IS NULL AND cancelled_at IS NULL"));
        acceptByCode(job, portal, mail, UUID.fromString(FIFTH_REQUEST), "candidate");

        // Accepted on the same binding, whose root key is still the first device; the fenced device stays as it was.
        assertEquals("1", sql("SELECT COUNT(*) FROM mycarlos_patient_binding"));
        assertEquals(keyId("first"), sql("SELECT root_device_key_id FROM mycarlos_patient_binding"));
        assertEquals(List.of(keyId("first"), keyId("candidate")),
                inApprovalTransaction(dao -> dao.currentKeyIdsForUpdate(binding)));
        java.time.Instant since = java.time.Instant.ofEpochSecond(now()).minus(PortalMyCarlosReenrolmentLimit.WINDOW);
        long codeReplacements = inApprovalTransaction(dao -> dao.codeReenrolmentsSince(clinic, 1, since));
        assertEquals(1L, codeReplacements);

        // The same replacement, had FAKE staff approved it in person instead, is not a code re-enrolment and does
        // not count toward the 30-day code limit.
        try (var c = PortalMyCarlosDeviceCodeSyncMariaIntegrationTest.source.getConnection();
                var q = c.prepareStatement("UPDATE mycarlos_accepted_device SET approval_kind='staff_first', approved_by_provider_no='999998',"
                        + " approved_by_security_no=1, staff_verification_method='in_person_device_comparison' WHERE device_key_id=?")) {
            q.setString(1, keyId("candidate"));
            assertEquals(1, q.executeUpdate());
        }
        long afterStaffApproval = inApprovalTransaction(dao -> dao.codeReenrolmentsSince(clinic, 1, since));
        assertEquals(0L, afterStaffApproval);
    }

    @Test
    void shouldOfferNoCode_whileOneOfThePatientsDevicesCanStillReceive() throws Exception {
        var portal = portal();
        var mail = new FakeMail();
        var job = service(portal);
        job.syncCodes(portalService(), PortalMyCarlosApprovalPolicy.CODE, mail);
        acceptByCode(job, portal, mail, firstRequest(), "first");
        removeCurrentDevices();
        later(60);
        portal.laterIntents.add(newDeviceIntent("candidate", FIFTH_REQUEST));
        job.syncCodes(portalService(), PortalMyCarlosApprovalPolicy.CODE, mail);
        acceptByCode(job, portal, mail, UUID.fromString(FIFTH_REQUEST), "candidate");
        long binding = Long.parseLong(sql("SELECT id FROM mycarlos_patient_binding"));
        assertEquals(List.of(keyId("candidate")), inApprovalTransaction(dao -> dao.currentKeyIdsForUpdate(binding)));

        // The re-enrolled device can still receive, so another phone with no predecessor is not offered a code
        // and gets no challenge, even past the 30-day limit (that limit is not what stops it).
        later(PortalMyCarlosReenrolmentLimit.WINDOW.getSeconds() + 1);
        int emailed = mail.sent.size();
        portal.laterIntents.add(newDeviceIntent("rogue", "2f7d8c9b-0a1f-4ece-9d3c-6b7a8f9e0d1c"));
        assertEquals(0, job.syncCodes(portalService(), PortalMyCarlosApprovalPolicy.CODE, mail).challenged());
        assertEquals(0, challengesFor("rogue"));
        assertEquals(emailed, mail.sent.size());
        assertEquals("2", sql("SELECT COUNT(*) FROM mycarlos_accepted_device"));
    }

    /** Runs one migration's statements, with only what H2 cannot read rewritten (see the class comment). */
    private static void load(java.sql.Statement q, String migration) throws SQLException {
        String text = migration.replaceAll("(?s)DELIMITER //.*?DELIMITER ;", "").replaceAll("(?m)^--.*$", "");
        for (String statement : text.split(";\\s*\\n")) {
            String sql = statement.strip();
            if (sql.isEmpty() || sql.matches("(?is)INSERT INTO secObj.*")) continue;
            sql = sql.replaceAll("(?i)\\s+CHARACTER SET\\s+[a-z0-9_]+", "")
                    .replaceAll("(?i)DATE_ADD\\(\\s*([a-z_]+)\\s*,\\s*INTERVAL\\s+(\\d+)\\s+SECOND\\s*\\)", "DATEADD(SECOND, $2, $1)")
                    .replaceAll("(?i)\\bBOOLEAN\\b", "TINYINT")
                    .replaceAll("(?i)\\s+COLLATE[= ]\\s*[a-z0-9_]+", "")
                    .replaceAll("(?i)\\s+(DEFAULT\\s+)?CHARSET[= ]\\s*[a-z0-9_]+", "")
                    .replaceAll("(?i)\\s+ENGINE\\s*=\\s*[a-z]+", "");
            try {
                q.execute(sql);
            } catch (SQLException taken) {
                var name = Pattern.compile("Constraint \"([a-z0-9_]+)\" already exists").matcher(String.valueOf(taken.getMessage()));
                var table = Pattern.compile("(?i)^CREATE TABLE\\s+(?:IF NOT EXISTS\\s+)?([a-z0-9_]+)").matcher(sql);
                if (!name.find() || !table.find()) throw taken;
                q.execute(sql.replaceAll("\\b" + name.group(1) + "\\b", table.group(1) + "_" + name.group(1)));
            }
        }
    }

    /**
     * H2 connections that make two spellings in the SQL they prepare H2's, and change nothing else: MariaDB's
     * {@code BINARY} keyword is removed, and its null-safe {@code <=>} becomes the standard
     * {@code IS NOT DISTINCT FROM}, which means the same.
     */
    static final class WithoutBinaryKeyword extends DriverManagerDataSource {
        WithoutBinaryKeyword(String url) {
            super(url);
        }

        @Override
        protected Connection getConnectionFromDriver(Properties properties) throws SQLException {
            Connection target = super.getConnectionFromDriver(properties);
            return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(), new Class<?>[] {Connection.class},
                    (proxy, method, args) -> {
                        if (method.getName().equals("prepareStatement") && args != null && args[0] instanceof String sql) {
                            args = args.clone();
                            args[0] = sql.replaceAll("\\bBINARY\\s+(?!\\()", "").replace("<=>", " IS NOT DISTINCT FROM ");
                        }
                        try {
                            return method.invoke(target, args);
                        } catch (InvocationTargetException e) {
                            throw e.getCause();
                        }
                    });
        }
    }
}
