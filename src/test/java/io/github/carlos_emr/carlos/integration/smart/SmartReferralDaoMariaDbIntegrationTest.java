/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.smart;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.retry.EReferralRetryWorkerService;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.test.util.ReflectionTestUtils;

/** Physical MariaDB regressions for the Ontario upgrade and millisecond retry leases. */
@Tag("integration")
@Tag("dao")
@Tag("mariadb-native")
@EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_DAO", matches = "true")
@EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_SCHEMA", matches = "generated")
class SmartReferralDaoMariaDbIntegrationTest {
    private static final String LEGACY = "db/migration/on/V1.0.59.90__smart_ereferral_econsult_foundation.sql";
    private static final String COMMON = "db/migration/common/V1.0.59.114__smart_fhir_common_foundation.sql";

    /** Apply the Ontario changes that follow the shared SMART foundation before loading the current entities. */
    private static void upgradeReferrals(IsolatedJpaTestDatabase database) {
        new ResourceDatabasePopulator(
                new ClassPathResource("db/migration/on/V1.0.59.115__keep_ereferral_corrections_and_message_identity.sql"),
                new ClassPathResource("db/migration/on/V1.0.59.116__store_ereferral_appointments.sql"),
                new ClassPathResource("db/migration/on/V1.0.59.119__record_when_ereferral_content_was_applied.sql"),
                new ClassPathResource("db/migration/on/V1.0.59.121__track_late_ereferral_answers.sql"))
                .execute(database.dataSource());
    }

    private static JdbcTemplate baseSchema(IsolatedJpaTestDatabase database) {
        var jdbc = new JdbcTemplate(database.dataSource());
        jdbc.execute("CREATE TABLE demographic (demographic_no INT PRIMARY KEY, hin VARCHAR(20), hc_type VARCHAR(20))"
                + " CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci");
        jdbc.execute("CREATE TABLE secObjectName (objectName VARCHAR(100), description VARCHAR(100), orgapplicable INT)");
        jdbc.execute("CREATE TABLE secObjPrivilege (roleUserGroup VARCHAR(100), objectName VARCHAR(100), "
                + "privilege VARCHAR(16), priority INT, provider_no VARCHAR(16))");
        return jdbc;
    }

    private static JdbcTemplate legacySchema(IsolatedJpaTestDatabase database) {
        var jdbc = baseSchema(database);
        new ResourceDatabasePopulator(new ClassPathResource(LEGACY)).execute(database.dataSource());
        return jdbc;
    }

    @Test
    void shouldPreserveRemovedAdminGrant_whenUpgradingOntario() throws Exception {
        try (var database = new IsolatedJpaTestDatabase("smart_grant_keep")) {
            var jdbc = legacySchema(database);
            assertThat(jdbc.update("DELETE FROM secObjPrivilege WHERE roleUserGroup='admin' AND objectName='_admin.smart'"))
                    .isOne();
            new ResourceDatabasePopulator(new ClassPathResource(COMMON)).execute(database.dataSource());
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM secObjPrivilege WHERE objectName='_admin.smart'",
                    Integer.class)).isZero();
        }
    }

    @Test
    void shouldPreserveVisitDecisions_whenUpgradingOntarioAndReapplying() throws Exception {
        try (var database = new IsolatedJpaTestDatabase("smart_visit")) {
            var jdbc = legacySchema(database);
            jdbc.update("INSERT INTO ereferral_request (fhir_service_request_id, demographic_no, provider_no, "
                    + "workflow_kind, status, task_status, created_at, lastUpdateDate) "
                    + "VALUES ('fake-sr', 1001, '999998', 'EREFERRAL', 'completed', 'completed', NOW(3), NOW(3))");
            var migration = new ResourceDatabasePopulator(new ClassPathResource(COMMON));
            migration.execute(database.dataSource());
            assertThat(jdbc.queryForMap("SELECT status, status_after_correction, reconciliation_hcn FROM ereferral_request"))
                    .containsEntry("status", "completed").containsEntry("status_after_correction", null)
                    .containsEntry("reconciliation_hcn", null);
            assertThat(jdbc.queryForObject("SELECT needs_in_person_visit FROM ereferral_request", Boolean.class))
                    .isFalse();

            jdbc.update("UPDATE ereferral_request SET needs_in_person_visit=1, status='data-correction-pending', "
                    + "status_after_correction='on-hold', reconciliation_hcn='0123456789', payload_json='FAKE-current' "
                    + "WHERE fhir_service_request_id='fake-sr'");
            migration.execute(database.dataSource());
            assertThat(jdbc.queryForObject("SELECT needs_in_person_visit FROM ereferral_request", Boolean.class))
                    .isTrue();
            assertThat(jdbc.queryForMap("SELECT status, task_status, status_after_correction, reconciliation_hcn "
                    + "FROM ereferral_request"))
                    .containsEntry("status", "data-correction-pending")
                    .containsEntry("reconciliation_hcn", "0123456789")
                    .containsEntry("status_after_correction", "on-hold")
                    .containsEntry("task_status", "completed");

            jdbc.update("INSERT INTO ereferral_request (fhir_service_request_id, demographic_no, provider_no, "
                    + "workflow_kind, status, task_status, payload_json, created_at, lastUpdateDate) "
                    + "VALUES ('fake-earlier', 1001, '999998', 'EREFERRAL', 'data-correction-pending', "
                    + "'on-hold', 'FAKE-earlier', NOW(3), NOW(3))");
            upgradeReferrals(database);
            upgradeReferrals(database);
            assertThat(jdbc.queryForMap("SELECT status, status_after_correction, reconciliation_hcn, "
                    + "needs_in_person_visit, payload_json, pending_correction_json FROM ereferral_request "
                    + "WHERE fhir_service_request_id='fake-sr'"))
                    .containsEntry("status", "data-correction-pending")
                    .containsEntry("status_after_correction", "on-hold")
                    .containsEntry("reconciliation_hcn", "0123456789")
                    .containsEntry("needs_in_person_visit", true)
                    .containsEntry("payload_json", "FAKE-current")
                    .containsEntry("pending_correction_json", null);
            assertThat(jdbc.queryForMap("SELECT status, payload_json, pending_correction_json FROM ereferral_request "
                    + "WHERE fhir_service_request_id='fake-earlier'"))
                    .containsEntry("status", "on-hold")
                    .containsEntry("payload_json", "FAKE-earlier")
                    .containsEntry("pending_correction_json", "FAKE-earlier");
            var cfg = new Configuration().addAnnotatedClass(EReferralRequest.class);
            cfg.getProperties().put("hibernate.connection.datasource", database.dataSource());
            try (var factory = cfg.buildSessionFactory()) {
                factory.inTransaction(session -> {
                    var requests = new EReferralRequestDao();
                    ReflectionTestUtils.setField(requests, "entityManager", session);
                    assertThat(requests.findByFhirServiceRequestId("Fake-SR")).isEmpty();
                    assertThat(requests.findByFhirServiceRequestId("fake-sr"))
                            .map(EReferralRequest::getFhirServiceRequestId).contains("fake-sr");
                    assertThat(requests.findByFhirServiceRequestIdForUpdate("Fake-SR")).isEmpty();
                    assertThat(requests.findByFhirServiceRequestIdForUpdate("fake-sr"))
                            .map(EReferralRequest::getFhirServiceRequestId).contains("fake-sr");
                    // The Ontario upgrade makes FHIR ids case-sensitive at the unique index.
                    assertThat(requests.findServiceRequestIdCollisionForAdd("Fake-SR")).isEmpty();
                    assertThat(requests.findServiceRequestIdCollisionForAdd("fake-sr"))
                            .map(EReferralRequest::getFhirServiceRequestId).contains("fake-sr");
                });
            }
        }
    }

    @Test
    void shouldOnlyLoadTheExactPage_whenPlacerValuesCollideAcrossCharts() throws Exception {
        try (var database = new IsolatedJpaTestDatabase("smart_placer")) {
            var jdbc = legacySchema(database);
            new ResourceDatabasePopulator(new ClassPathResource(COMMON)).execute(database.dataSource());
            String[] values = {"Réf-1", "Réf-1", "Ref-1", "réf-1", "Réf-1 "};
            for (int i = 0; i < values.length; i++) {
                jdbc.update("INSERT INTO ereferral_request (fhir_service_request_id, demographic_no, provider_no, "
                                + "placer_identifier, payload_json, created_at, lastUpdateDate) "
                                + "VALUES (?, ?, '999998', ?, '{}', NOW(3), NOW(3))",
                        "fake-sr-" + i, 1001 + i, values[i]);
            }
            upgradeReferrals(database);
            var cfg = new Configuration().addAnnotatedClass(EReferralRequest.class);
            cfg.getProperties().put("hibernate.connection.datasource", database.dataSource());
            try (var factory = cfg.buildSessionFactory()) {
                factory.inTransaction(session -> {
                    var requests = new EReferralRequestDao();
                    ReflectionTestUtils.setField(requests, "entityManager", session);
                    assertThat(requests.searchActive(
                            new io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestCriteria(null, null, null, null, null, java.util.Set.of("Réf-1")),
                            1, 1))
                            .extracting(EReferralRequest::getDemographicNo).containsExactly(1001);
                    assertThat(session.getStatistics().getEntityCount()).as("only the requested page").isOne();
                    session.clear();
                    assertThat(requests.countActive(
                            new io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestCriteria(null, null, null, null, null, java.util.Set.of("Réf-1")))).isEqualTo(2);
                    assertThat(requests.countActive(
                            new io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestCriteria(1001, null, null, null, null, java.util.Set.of("fake-sr-0")))).isOne();
                    assertThat(requests.countActive(
                            new io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestCriteria(1001, null, null, null, null, java.util.Set.of("FAKE-SR-0")))).isZero();
                    assertThat(session.getStatistics().getEntityCount()).as("no payloads for counts").isZero();
                });
            }
        }
    }

    @Test
    void shouldRetireOnlySupersededReconciliations_whenUpgradingAnOntarioQueue() throws Exception {
        try (var database = new IsolatedJpaTestDatabase("smart_reconcile")) {
            var jdbc = legacySchema(database);
            String update = "notify-update-service-request";
            String correction = "notify-data-correction";
            String insert = "INSERT INTO ereferral_message_log (message_header_id, event_code, direction, "
                    + "service_request_ref, correlation_id, outcome, dead_lettered, created_at, next_retry_at, lastUpdateDate) "
                    + "VALUES (?, ?, ?, ?, UUID(), ?, ?, NOW(3), NOW(3), NOW(3))";
            jdbc.update(insert, "mh-rec-pending", update, "OUTBOUND", "fake-a", "RETRY_PENDING", 0);
            jdbc.update(insert, "mh-rec-claimed", update, "OUTBOUND", "fake-a", "IN_FLIGHT", 0);
            jdbc.update(insert, "mh-rec-sent", update, "OUTBOUND", "fake-a", "SENT", 0);
            jdbc.update(insert, "other", update, "OUTBOUND", "fake-a", "RETRY_PENDING", 0);
            jdbc.update(insert, "mh-rec-unrelated", update, "OUTBOUND", "fake-b", "DEAD_LETTER", 1);
            jdbc.update(insert, "new-correction", correction, "INBOUND", "fake-a", "PROCESSED", 0);
            jdbc.update(insert, "mh-rec-dead", update, "OUTBOUND", "fake-c", "DEAD_LETTER", 1);
            jdbc.update(insert, "mh-rec-current", update, "OUTBOUND", "fake-c", "RETRY_PENDING", 0);
            jdbc.update(insert, "rejected", correction, "INBOUND", "fake-c", "REJECTED", 0);

            var migration = new ResourceDatabasePopulator(new ClassPathResource(COMMON));
            migration.execute(database.dataSource());
            migration.execute(database.dataSource());
            assertThat(jdbc.queryForList("SELECT outcome FROM ereferral_message_log ORDER BY id", String.class))
                    .containsExactly("CANCELLED", "CANCELLED", "SENT", "RETRY_PENDING", "DEAD_LETTER",
                            "PROCESSED", "CANCELLED", "RETRY_PENDING", "REJECTED");
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ereferral_message_log WHERE outcome='CANCELLED' "
                    + "AND dead_lettered=0 AND next_retry_at IS NULL AND error_category='RECONCILIATION_SUPERSEDED'",
                    Integer.class)).isEqualTo(3);
        }
    }

    @Test
    void shouldSeedAdminGrantOnce_whenInstallingSharedSmart() throws Exception {
        try (var database = new IsolatedJpaTestDatabase("smart_seed_grant")) {
            var jdbc = baseSchema(database);
            var migration = new ResourceDatabasePopulator(new ClassPathResource(COMMON));
            migration.execute(database.dataSource());
            migration.execute(database.dataSource());
            assertThat(jdbc.queryForObject("SELECT privilege FROM secObjPrivilege "
                    + "WHERE roleUserGroup='admin' AND objectName='_admin.smart'", String.class)).isEqualTo("x");
        }
    }

    @ParameterizedTest
    @SmartIssuerCases
    void shouldBackfillOnlyCanonicalIssuer_underCaseInsensitiveCollation(
            String issuer, boolean canonical) throws Exception {
        try (var database = new IsolatedJpaTestDatabase("smart_upgrade")) {
            var jdbc = legacySchema(database);
            jdbc.update("UPDATE ereferral_config SET enabled=1, smart_enabled=1, fhir_base_url=? WHERE id=1", issuer);
            new ResourceDatabasePopulator(new ClassPathResource(COMMON)).execute(database.dataSource());
            assertThat(jdbc.queryForObject("SELECT smart_enabled FROM fhir_smart_config", Boolean.class))
                    .isEqualTo(canonical);
            assertThat(jdbc.queryForObject("SELECT fhir_base_url FROM fhir_smart_config", String.class))
                    .isEqualTo(canonical ? issuer.replaceFirst("/$", "") : null);
            assertThat(jdbc.queryForObject("SELECT fhir_base_url FROM ereferral_config", String.class)).isEqualTo(issuer);
        }
    }

    @Test
    void shouldUseTheHealthCardIndex_forExactAndOntarioPrefixSearches() throws Exception {
        try (var database = new IsolatedJpaTestDatabase("smart_health_card")) {
            var jdbc = legacySchema(database);
            jdbc.update("INSERT INTO demographic SELECT seq, LPAD(seq, 10, '0'), 'ON' FROM seq_1_to_1024");
            jdbc.update("INSERT INTO demographic VALUES (1025, '0123-456 789 AB', ' ca-on ')");
            jdbc.update("INSERT INTO demographic VALUES (1026, 'aB-cD 1234 5678', 'QC')");
            jdbc.update("INSERT INTO demographic VALUES (1027, '0123456789', ' Ontario ')");
            jdbc.update("INSERT INTO demographic VALUES (1028, '0123456789', 'BC')");
            new ResourceDatabasePopulator(new ClassPathResource(COMMON)).execute(database.dataSource());

            assertThat(jdbc.queryForMap("EXPLAIN SELECT * FROM demographic WHERE fhir_hin=?"
                            + " ORDER BY demographic_no", "0123456789AB"))
                    .containsEntry("key", "idx_demographic_fhir_hin")
                    .containsEntry("type", "ref");
            String candidates = "SELECT * FROM demographic WHERE fhir_hin LIKE ? ESCAPE '!'"
                    + " AND UPPER(TRIM(hc_type)) IN ('ON', 'CA-ON', 'ONTARIO') ORDER BY demographic_no";
            assertThat(jdbc.queryForMap("EXPLAIN " + candidates, "0123456789%"))
                    .containsEntry("key", "idx_demographic_fhir_hin")
                    .containsEntry("type", "range");
            assertThat(jdbc.query(candidates, (row, index) -> row.getInt("demographic_no"), "0123456789%"))
                    .containsExactly(1025, 1027);
            assertThat(jdbc.queryForObject("SELECT hin FROM demographic WHERE fhir_hin=?", String.class, "0123456789AB"))
                    .isEqualTo("0123-456 789 AB");
            assertThat(jdbc.queryForObject("SELECT hin FROM demographic WHERE fhir_hin=?", String.class, "ABCD12345678"))
                    .isEqualTo("aB-cD 1234 5678");
            jdbc.update("UPDATE demographic SET hin = 'AB/123.45' WHERE demographic_no=1025");
            assertThat(jdbc.queryForObject("SELECT demographic_no FROM demographic WHERE fhir_hin=?",
                    Integer.class, "AB12345")).isEqualTo(1025);
        }
    }

    @Test
    void shouldCompleteDeliveryOnce_whenClockHasSubMillisecondPrecision() throws Exception {
        try (var database = new IsolatedJpaTestDatabase("referral_retry")) {
            var jdbc = legacySchema(database);
            new ResourceDatabasePopulator(new ClassPathResource(COMMON)).execute(database.dataSource());
            upgradeReferrals(database);
            jdbc.update("UPDATE ereferral_config SET enabled=1, direct_messaging_enabled=1 WHERE id=1");
            Instant instant = Instant.parse("2026-08-01T12:00:00.123456Z");
            LocalDateTime now = LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
            jdbc.update("INSERT INTO ereferral_message_log "
                    + "(message_header_id,event_code,direction,correlation_id,outcome,next_retry_at,created_at,lastUpdateDate) "
                    + "VALUES ('FAKE-message','add-service-request','OUTBOUND','FAKE-corr','RETRY_PENDING',?,?,?)",
                    now.minusMinutes(1), now, now);
            Configuration cfg = new Configuration()
                    .addAnnotatedClass(EReferralMessageLog.class).addAnnotatedClass(EReferralConfig.class);
            cfg.getProperties().put("hibernate.connection.datasource", database.dataSource());
            try (var factory = cfg.buildSessionFactory()) {
                var em = SharedEntityManagerCreator.createSharedEntityManager(factory);
                var logs = new EReferralMessageLogDao();
                var config = new EReferralConfigDao();
                ReflectionTestUtils.setField(logs, "entityManager", em);
                ReflectionTestUtils.setField(config, "entityManager", em);
                var worker = new EReferralRetryWorkerService(new SmartFeatureAvailability(() -> "ON"),
                        config, logs, null, Clock.fixed(instant, ZoneOffset.UTC));
                worker.setTransactionManager(new JpaTransactionManager(factory));
                worker.setRetryDeliveryHandler(entry -> {
                    assertThat(jdbc.queryForObject("SELECT outcome FROM ereferral_message_log", String.class))
                            .isEqualTo("IN_FLIGHT");
                    return new EReferralRetryWorkerService.RetryAttemptOutcome(true, 200, null);
                });
                assertThat(worker.processDueRetries().delivered()).isOne();
                assertThat(jdbc.queryForObject("SELECT outcome FROM ereferral_message_log", String.class))
                        .isEqualTo("SENT");
                assertThat(logs.findDueRetries(now.plusMinutes(6), 10)).isEmpty();
            }
        }
    }
}
