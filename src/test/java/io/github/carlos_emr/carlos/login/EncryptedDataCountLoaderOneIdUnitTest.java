/**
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
package io.github.carlos_emr.carlos.login;

import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdCryptoContext;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeCipher;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdKeyring;
import io.github.carlos_emr.carlos.login.EncryptedDataCountLoader.Kind;
import io.github.carlos_emr.carlos.login.EncryptedDataCountLoader.Result;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests covering {@link EncryptedDataCountLoader}'s {@code ONEID_CREDENTIALS} startup key-loss
 * probes across all five {@code {ONEID1}}-encrypted tables.
 *
 * @since 2026-12-05
 */
@Tag("unit")
class EncryptedDataCountLoaderOneIdUnitTest {

    private static final SecureRandom RANDOM = new SecureRandom();

    @Test
    @DisplayName("should count distinct ONE ID encrypted records across all five oneid_* tables")
    void shouldCountOneIdEncryptedRecords_whenWellFormedEnvelopesPresent() throws Exception {
        String url = "jdbc:h2:mem:oneid_census_" + UUID.randomUUID().toString().replace("-", "")
                + ";MODE=MySQL;NON_KEYWORDS=VALUE;DB_CLOSE_DELAY=-1";
        OneIdEnvelopeCipher cipher = new OneIdEnvelopeCipher(OneIdKeyring.generate(1, RANDOM));

        String profileSecret = cipher.seal(
                new OneIdCryptoContext("dep1", "oneid_profile_config", "singleton", "encrypted_secrets_json", "secrets"),
                "{\"gatewayClientSecret\":\"synthetic\"}");
        String pkce = cipher.seal(
                new OneIdCryptoContext("dep1", "oneid_auth_attempt", "attempt:1", "encrypted_pkce_verifier", "pkce"),
                "synthetic-pkce");
        String nonce = cipher.seal(
                new OneIdCryptoContext("dep1", "oneid_auth_attempt", "attempt:1", "encrypted_nonce", "nonce"),
                "synthetic-nonce");
        String accessToken = cipher.seal(
                new OneIdCryptoContext("dep1", "oneid_browser_grant", "grant:1", "encrypted_access_token", "token"),
                "synthetic-access-token");
        String launchContext = cipher.seal(
                new OneIdCryptoContext("dep1", "oneid_browser_grant", "grant:1", "encrypted_launch_context", "launch"),
                "{\"toolbar\":{}}");
        String refreshToken = cipher.seal(
                new OneIdCryptoContext("dep1", "oneid_token_cleanup_queue", "queue:1", "encrypted_refresh_token", "token"),
                "synthetic-refresh-token");
        String recipient = cipher.seal(
                new OneIdCryptoContext("dep1", "oneid_notification_outbox", "outbox:1", "encrypted_recipient", "recipient"),
                "clinician@example.invalid");

        try (Connection keepAlive = DriverManager.getConnection(url, "sa", "");
             Statement stmt = keepAlive.createStatement()) {
            stmt.execute("CREATE TABLE oneid_profile_config (id BIGINT PRIMARY KEY, encrypted_secrets_json CLOB)");
            stmt.execute("CREATE TABLE oneid_auth_attempt (id BIGINT PRIMARY KEY, "
                    + "encrypted_pkce_verifier CLOB, encrypted_nonce CLOB, encrypted_staged_payload CLOB)");
            stmt.execute("CREATE TABLE oneid_browser_grant (id BIGINT PRIMARY KEY, "
                    + "encrypted_entitlements CLOB, encrypted_access_token CLOB, encrypted_launch_context CLOB)");
            stmt.execute("CREATE TABLE oneid_token_cleanup_queue (id BIGINT PRIMARY KEY, "
                    + "encrypted_access_token CLOB, encrypted_refresh_token CLOB, encrypted_id_token_hint CLOB)");
            stmt.execute("CREATE TABLE oneid_notification_outbox (id BIGINT PRIMARY KEY, "
                    + "encrypted_recipient CLOB, encrypted_payload CLOB)");

            insert(keepAlive, "INSERT INTO oneid_profile_config VALUES (1, ?)", profileSecret);
            // Row 1 has both PKCE and nonce encrypted -> must count once for oneid_auth_attempt:1.
            insert(keepAlive, "INSERT INTO oneid_auth_attempt VALUES (1, ?, ?, NULL)", pkce, nonce);
            // Row 2 has only plaintext / malformed values -> must NOT be counted.
            insert(keepAlive, "INSERT INTO oneid_auth_attempt VALUES (2, ?, ?, NULL)",
                    "{ONEID1}not-valid-base64!", "{ENC}QUJDRA==");
            // Row 1 holds a token and its launch context -> must count once for oneid_browser_grant:1.
            insert(keepAlive, "INSERT INTO oneid_browser_grant VALUES (1, NULL, ?, ?)", accessToken, launchContext);
            // Row 2 holds a launch context only -> counted, which shows that column has its own probe.
            insert(keepAlive, "INSERT INTO oneid_browser_grant VALUES (2, NULL, NULL, ?)", launchContext);
            insert(keepAlive, "INSERT INTO oneid_token_cleanup_queue VALUES (1, NULL, ?, NULL)", refreshToken);
            insert(keepAlive, "INSERT INTO oneid_notification_outbox VALUES (1, ?, ?)", recipient, "plaintext");

            EncryptedDataCountLoader loader = new EncryptedDataCountLoader(
                    () -> DriverManager.getConnection(url, "sa", ""));
            Result result = loader.load();

            assertThat(result.complete()).isTrue();
            assertThat(result.counts()).containsEntry(Kind.ONEID_CREDENTIALS, 6);
            assertThat(result.describeCounts()).contains("Ontario ONE ID encrypted records: 6");
            assertThat(result.describeRemedies()).contains("ONE ID keyring");
        }
    }

    @Test
    @DisplayName("should mark census incomplete when a oneid_* table probe fails with permission error")
    void shouldFailClosedInCensus_whenOneIdProbeThrowsPermissionError() throws Exception {
        Connection mockConnection = mock(Connection.class);
        when(mockConnection.prepareStatement(anyString())).thenAnswer(invocation -> {
            String sql = invocation.getArgument(0, String.class);
            if (sql.contains("oneid_profile_config")) {
                throw new SQLException("Access denied", "42000", 1142);
            }
            throw new SQLException("Table not found", "42S02", 1146);
        });

        EncryptedDataCountLoader loader = new EncryptedDataCountLoader(() -> mockConnection);
        Result result = loader.load();

        assertThat(result.complete()).isFalse();
        assertThat(result.failures()).anyMatch(f -> f.contains("oneid_profile_config.encrypted_secrets_json"));
    }

    private static void insert(Connection conn, String sql, String... params) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setString(i + 1, params[i]);
            }
            ps.executeUpdate();
        }
    }
}
