/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.integration.oneid.config;

import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import jakarta.servlet.http.HttpServletResponse;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Unit tests for {@link OneIdFeatureAvailability} and {@link OneIdSchemaReadinessVerifier}.
 *
 * @since 2026-12-05
 */
@Tag("unit")
class OneIdFeatureAvailabilityAndSchemaUnitTest {

    private static OneIdProfileConfig activeConfig(boolean direct, boolean stepUp, boolean gateway) {
        OneIdProfileConfig config = new OneIdProfileConfig();
        config.setProfileStatus(OneIdProfileStatus.ACTIVE.name());
        config.setActiveProfileJson("{\"clientId\":\"test\"}");
        config.setDirectLoginEnabled(direct);
        config.setStepUpEnabled(stepUp);
        config.setGatewayEnabled(gateway);
        return config;
    }

    @Test
    @DisplayName("should disable all ONE ID capabilities and return 404 no-store outside Ontario")
    void shouldReturn404NoStoreAndDisableAll_whenBillingRegionIsNotOntario() {
        OneIdFeatureAvailability bc = new OneIdFeatureAvailability(() -> "BC");
        OneIdProfileConfig allOn = activeConfig(true, true, true);

        assertThat(bc.isOntarioBillingRegion()).isFalse();
        assertThat(bc.isAdminSurfaceAvailable()).isFalse();
        assertThat(bc.isProfileActive(allOn)).isFalse();
        assertThat(bc.isDirectLoginAvailable(allOn)).isFalse();
        assertThat(bc.isStepUpAvailable(allOn)).isFalse();
        assertThat(bc.isGatewayAvailable(allOn)).isFalse();

        MockHttpServletResponse response = new MockHttpServletResponse();
        bc.applyUnavailableHeadersAndStatus(response);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        assertThat(response.getHeader("Cache-Control")).contains("no-store");
    }

    @Test
    @DisplayName("should gate direct login, step-up, and gateway independently on Ontario")
    void shouldGateCapabilitiesIndependently_whenOntarioProfileActive() {
        OneIdFeatureAvailability on = new OneIdFeatureAvailability(() -> "ON");

        assertThat(on.isOntarioBillingRegion()).isTrue();
        assertThat(on.isAdminSurfaceAvailable()).isTrue();

        OneIdProfileConfig stepUpOnly = activeConfig(false, true, false);
        assertThat(on.isDirectLoginAvailable(stepUpOnly)).isFalse();
        assertThat(on.isStepUpAvailable(stepUpOnly)).isTrue();
        assertThat(on.isIdentityFlowAvailable(stepUpOnly)).isTrue();
        assertThat(on.isGatewayAvailable(stepUpOnly)).isFalse();

        OneIdProfileConfig draft = activeConfig(true, true, true);
        draft.setProfileStatus(OneIdProfileStatus.DRAFT.name());
        assertThat(on.isProfileActive(draft)).isFalse();
        assertThat(on.isDirectLoginAvailable(draft)).isFalse();
        assertThat(on.isGatewayAvailable(draft)).isFalse();

        MockHttpServletResponse response = new MockHttpServletResponse();
        on.applyUnavailableHeadersAndStatus(response);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        assertThat(response.getHeader("Cache-Control")).contains("no-store");
    }

    @Test
    @DisplayName("should not query DataSource on construction and should report missing tables lazily")
    void shouldVerifySchemaLazily_whenInvokedOnEmptyAndMigratedDatabase() throws Exception {
        DataSource untouched = mock(DataSource.class);
        new OneIdSchemaReadinessVerifier(untouched);
        verifyNoInteractions(untouched);

        JdbcDataSource h2 = new JdbcDataSource();
        h2.setURL("jdbc:h2:mem:oneid_schema_" + UUID.randomUUID().toString().replace("-", "")
                + ";MODE=MariaDB;DB_CLOSE_DELAY=-1");
        h2.setUser("sa");
        h2.setPassword("");

        OneIdSchemaReadinessVerifier verifier = new OneIdSchemaReadinessVerifier(h2);
        OneIdSchemaReadinessVerifier.ReadinessReport emptyReport = verifier.verify();
        assertThat(emptyReport.ready()).isFalse();
        assertThat(emptyReport.missingArtifacts()).hasSize(12);

        try (Connection conn = h2.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE TABLE security (security_no INT PRIMARY KEY)");
            stmt.execute("CREATE TABLE oneid_profile_config ("
                    + "id BIGINT AUTO_INCREMENT PRIMARY KEY, deployment_id VARBINARY(64) NOT NULL, "
                    + "active_profile_json CLOB, draft_profile_json CLOB, encrypted_secrets_json CLOB, "
                    + "config_version BIGINT NOT NULL, profile_generation BIGINT NOT NULL, "
                    + "profile_status VARCHAR(32) NOT NULL, direct_login_enabled BOOLEAN NOT NULL, "
                    + "step_up_enabled BOOLEAN NOT NULL, gateway_enabled BOOLEAN NOT NULL, "
                    + "direct_mode_generation BIGINT NOT NULL, step_up_mode_generation BIGINT NOT NULL, "
                    + "gateway_mode_generation BIGINT NOT NULL)");
            stmt.execute("CREATE UNIQUE INDEX uq_oneid_profile_deployment ON oneid_profile_config(deployment_id)");

            stmt.execute("CREATE TABLE oneid_security_epoch ("
                    + "security_no INT PRIMARY KEY, account_generation BIGINT NOT NULL, "
                    + "direct_mode_generation BIGINT NOT NULL, step_up_mode_generation BIGINT NOT NULL)");

            stmt.execute("CREATE TABLE oneid_account_link ("
                    + "id BIGINT AUTO_INCREMENT PRIMARY KEY, deployment_id VARBINARY(64) NOT NULL, "
                    + "issuer_exact VARBINARY(512) NOT NULL, subject_exact VARBINARY(512) NOT NULL, "
                    + "security_no INT NOT NULL, expected_provider_no VARCHAR(6) NOT NULL, "
                    + "link_generation BIGINT NOT NULL, subject_fingerprint VARCHAR(64) NOT NULL)");
            stmt.execute("CREATE UNIQUE INDEX uq_oneid_link_subject ON oneid_account_link(deployment_id, issuer_exact, subject_exact)");
            stmt.execute("CREATE UNIQUE INDEX uq_oneid_link_security ON oneid_account_link(deployment_id, security_no)");

            stmt.execute("CREATE TABLE oneid_account_link_history ("
                    + "id BIGINT AUTO_INCREMENT PRIMARY KEY, deployment_id VARBINARY(64) NOT NULL, "
                    + "issuer_exact VARBINARY(512) NOT NULL, subject_exact VARBINARY(512) NOT NULL, "
                    + "security_no INT NOT NULL, link_generation BIGINT NOT NULL, "
                    + "event_type VARCHAR(32) NOT NULL, support_ref VARCHAR(64) NOT NULL)");

            stmt.execute("CREATE TABLE oneid_auth_attempt ("
                    + "id BIGINT AUTO_INCREMENT PRIMARY KEY, deployment_id VARBINARY(64) NOT NULL, "
                    + "attempt_hex8 VARCHAR(8) NOT NULL, flow_type VARCHAR(32) NOT NULL, "
                    + "status VARCHAR(32) NOT NULL, correlation_cookie_sha256 VARCHAR(64) NOT NULL, "
                    + "state_sha256 VARCHAR(64) NOT NULL, continuation_token_sha256 VARCHAR(64), "
                    + "encrypted_pkce_verifier CLOB NOT NULL, encrypted_nonce CLOB NOT NULL, "
                    + "encrypted_staged_payload CLOB)");
            stmt.execute("CREATE UNIQUE INDEX uq_oneid_attempt_state ON oneid_auth_attempt(state_sha256)");
            stmt.execute("CREATE UNIQUE INDEX uq_oneid_attempt_continuation ON oneid_auth_attempt(continuation_token_sha256)");

            stmt.execute("CREATE TABLE oneid_browser_grant ("
                    + "id BIGINT AUTO_INCREMENT PRIMARY KEY, deployment_id VARBINARY(64) NOT NULL, "
                    + "grant_handle_sha256 VARCHAR(64) NOT NULL, assurance_cookie_sha256 VARCHAR(64), "
                    + "flow_mode VARCHAR(32) NOT NULL, status VARCHAR(32) NOT NULL, "
                    + "security_no INT NOT NULL, expected_provider_no VARCHAR(6) NOT NULL, "
                    + "link_generation BIGINT NOT NULL, account_generation BIGINT NOT NULL, "
                    + "profile_generation BIGINT NOT NULL, mode_generation BIGINT NOT NULL, "
                    + "gateway_generation BIGINT, encrypted_entitlements CLOB, encrypted_access_token CLOB, "
                    + "encrypted_launch_context CLOB, token_uao_upi VARCHAR(128))");
            stmt.execute("CREATE UNIQUE INDEX uq_oneid_grant_handle ON oneid_browser_grant(grant_handle_sha256)");

            stmt.execute("CREATE TABLE oneid_consumed_token_jti ("
                    + "id BIGINT AUTO_INCREMENT PRIMARY KEY, issuer_exact VARBINARY(512) NOT NULL, "
                    + "token_use VARCHAR(16) NOT NULL, jti_exact VARBINARY(255) NOT NULL, "
                    + "consumed_at TIMESTAMP NOT NULL, expires_at TIMESTAMP NOT NULL)");
            stmt.execute("CREATE UNIQUE INDEX uq_oneid_jti ON oneid_consumed_token_jti(issuer_exact, token_use, jti_exact)");

            stmt.execute("CREATE TABLE oneid_token_cleanup_queue ("
                    + "id BIGINT AUTO_INCREMENT PRIMARY KEY, deployment_id VARBINARY(64) NOT NULL, "
                    + "grant_id BIGINT, access_token_status VARCHAR(32) NOT NULL, "
                    + "encrypted_access_token CLOB, refresh_token_status VARCHAR(32) NOT NULL, "
                    + "encrypted_refresh_token CLOB, encrypted_id_token_hint CLOB)");

            stmt.execute("CREATE TABLE oneid_uao_authority ("
                    + "id BIGINT AUTO_INCREMENT PRIMARY KEY, provider_no VARCHAR(6) NOT NULL, "
                    + "uao_upi_exact VARBINARY(128) NOT NULL, friendly_name VARCHAR(255) NOT NULL, "
                    + "active BOOLEAN NOT NULL)");
            stmt.execute("CREATE UNIQUE INDEX uq_oneid_uao_provider_upi ON oneid_uao_authority(provider_no, uao_upi_exact)");

            stmt.execute("CREATE TABLE oneid_security_audit ("
                    + "id BIGINT AUTO_INCREMENT PRIMARY KEY, event_time TIMESTAMP NOT NULL, "
                    + "deployment_id VARBINARY(64) NOT NULL, event_type VARCHAR(64) NOT NULL, "
                    + "outcome VARCHAR(32) NOT NULL, support_ref VARCHAR(64) NOT NULL)");

            stmt.execute("CREATE TABLE oneid_notification_outbox ("
                    + "id BIGINT AUTO_INCREMENT PRIMARY KEY, deployment_id VARBINARY(64) NOT NULL, "
                    + "idempotency_key VARCHAR(128) NOT NULL, security_no INT NOT NULL, "
                    + "status VARCHAR(32) NOT NULL, encrypted_recipient CLOB NOT NULL, "
                    + "encrypted_payload CLOB NOT NULL)");
            stmt.execute("CREATE UNIQUE INDEX uq_oneid_outbox_idempotency ON oneid_notification_outbox(idempotency_key)");

            stmt.execute("CREATE TABLE oneid_gateway_transaction_log ("
                    + "id BIGINT AUTO_INCREMENT PRIMARY KEY, started_at TIMESTAMP NOT NULL, "
                    + "deployment_id VARBINARY(64) NOT NULL, security_no INT NOT NULL, "
                    + "initiating_provider_no VARCHAR(6) NOT NULL, grant_id BIGINT NOT NULL, "
                    + "service_code VARCHAR(32) NOT NULL, endpoint_path VARCHAR(512) NOT NULL, "
                    + "outcome_category VARCHAR(32) NOT NULL, x_request_id VARCHAR(64) NOT NULL, "
                    + "support_ref VARCHAR(64) NOT NULL)");
        }

        OneIdSchemaReadinessVerifier.ReadinessReport readyReport = verifier.verify();
        assertThat(readyReport.missingArtifacts()).isEmpty();
        assertThat(readyReport.ready()).isTrue();

        // A schema that stops at V1.0.83 has neither column V1.0.84 adds to the grant. The
        // application maps both, so such a schema must be reported, column by column.
        try (Connection conn = h2.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("ALTER TABLE oneid_browser_grant DROP COLUMN encrypted_launch_context");
            stmt.execute("ALTER TABLE oneid_browser_grant DROP COLUMN token_uao_upi");
        }
        OneIdSchemaReadinessVerifier.ReadinessReport previousSchemaReport = verifier.verify();
        assertThat(previousSchemaReport.ready()).isFalse();
        assertThat(previousSchemaReport.missingArtifacts()).containsExactlyInAnyOrder(
                "column:oneid_browser_grant.encrypted_launch_context",
                "column:oneid_browser_grant.token_uao_upi");
    }
}
