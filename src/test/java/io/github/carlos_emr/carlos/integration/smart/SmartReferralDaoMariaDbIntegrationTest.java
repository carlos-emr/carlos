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
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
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
import org.junit.jupiter.params.provider.CsvSource;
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

    private static JdbcTemplate legacySchema(IsolatedJpaTestDatabase database) {
        var jdbc = new JdbcTemplate(database.dataSource());
        jdbc.execute("CREATE TABLE secObjectName (objectName VARCHAR(100), description VARCHAR(100), orgapplicable INT)");
        jdbc.execute("CREATE TABLE secObjPrivilege (roleUserGroup VARCHAR(100), objectName VARCHAR(100), "
                + "privilege VARCHAR(16), priority INT, provider_no VARCHAR(16))");
        new ResourceDatabasePopulator(new ClassPathResource(LEGACY)).execute(database.dataSource());
        return jdbc;
    }

    @ParameterizedTest
    @CsvSource({
            "https://clinic.example/FHIR/R4, false",
            "https://clinic.example/fhir/r4, true",
            "HTTPS://Clinic.example/Carlos/fhir/r4, true",
            "HtTpS://Clinic.example/Carlos/fhir/R4, false",
            "http://clinic.example/fhir/r4, false"
    })
    void shouldBackfillOnlyCanonicalIssuer_underCaseInsensitiveCollation(
            String issuer, boolean canonical) throws Exception {
        try (var database = new IsolatedJpaTestDatabase("smart_upgrade")) {
            var jdbc = legacySchema(database);
            jdbc.update("UPDATE ereferral_config SET enabled=1, smart_enabled=1, fhir_base_url=? WHERE id=1", issuer);
            new ResourceDatabasePopulator(new ClassPathResource(COMMON)).execute(database.dataSource());
            assertThat(jdbc.queryForObject("SELECT smart_enabled FROM fhir_smart_config", Boolean.class))
                    .isEqualTo(canonical);
            assertThat(jdbc.queryForObject("SELECT fhir_base_url FROM fhir_smart_config", String.class))
                    .isEqualTo(canonical ? issuer : null);
            assertThat(jdbc.queryForObject("SELECT fhir_base_url FROM ereferral_config", String.class)).isEqualTo(issuer);
        }
    }

    @Test
    void shouldCompleteDeliveryOnce_whenClockHasSubMillisecondPrecision() throws Exception {
        try (var database = new IsolatedJpaTestDatabase("referral_retry")) {
            var jdbc = legacySchema(database);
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
