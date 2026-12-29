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

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Lazy JDBC metadata verifier confirming that all 12 Ontario {@code oneid_*} tables, required
 * key columns, and unique constraints from {@code V1.0.83}, and the grant's launch-context
 * and token-organisation columns from {@code V1.0.84}, are present before ONE ID profile
 * validation or activation proceeds.
 *
 * <p>This verifier is intentionally never invoked during application startup so BC deployments
 * and pre-Flyway / {@code carlos.flyway.onBoot=off} Ontario installations boot normally without
 * touching {@code oneid_*} tables.</p>
 *
 * @since 2026-12-05
 */
public class OneIdSchemaReadinessVerifier {

    /** Required {@code oneid_*} tables and their critical columns. */
    public static final Map<String, Set<String>> REQUIRED_TABLE_COLUMNS;

    /** Required unique constraints/indexes per {@code oneid_*} table (compared case-insensitively). */
    public static final Map<String, Set<String>> REQUIRED_UNIQUE_INDEXES;

    static {
        Map<String, Set<String>> tables = new LinkedHashMap<>();
        tables.put("oneid_profile_config", Set.of(
                "id", "deployment_id", "active_profile_json", "draft_profile_json",
                "encrypted_secrets_json", "config_version", "profile_generation", "profile_status",
                "direct_login_enabled", "step_up_enabled", "gateway_enabled",
                "direct_mode_generation", "step_up_mode_generation", "gateway_mode_generation"));
        tables.put("oneid_security_epoch", Set.of(
                "security_no", "account_generation", "direct_mode_generation", "step_up_mode_generation"));
        tables.put("oneid_account_link", Set.of(
                "id", "deployment_id", "issuer_exact", "subject_exact", "security_no",
                "expected_provider_no", "link_generation", "subject_fingerprint"));
        tables.put("oneid_account_link_history", Set.of(
                "id", "deployment_id", "issuer_exact", "subject_exact", "security_no",
                "link_generation", "event_type", "support_ref"));
        tables.put("oneid_auth_attempt", Set.of(
                "id", "deployment_id", "attempt_hex8", "flow_type", "status",
                "correlation_cookie_sha256", "state_sha256", "continuation_token_sha256",
                "encrypted_pkce_verifier", "encrypted_nonce", "encrypted_staged_payload"));
        tables.put("oneid_browser_grant", Set.of(
                "id", "deployment_id", "grant_handle_sha256", "assurance_cookie_sha256",
                "flow_mode", "status", "security_no", "expected_provider_no",
                "link_generation", "account_generation", "profile_generation", "mode_generation",
                "gateway_generation", "encrypted_entitlements", "encrypted_access_token",
                "encrypted_launch_context", "token_uao_upi"));
        tables.put("oneid_consumed_token_jti", Set.of(
                "id", "issuer_exact", "token_use", "jti_exact", "consumed_at", "expires_at"));
        tables.put("oneid_token_cleanup_queue", Set.of(
                "id", "deployment_id", "grant_id", "access_token_status", "encrypted_access_token",
                "refresh_token_status", "encrypted_refresh_token", "encrypted_id_token_hint"));
        tables.put("oneid_uao_authority", Set.of(
                "id", "provider_no", "uao_upi_exact", "friendly_name", "active"));
        tables.put("oneid_security_audit", Set.of(
                "id", "event_time", "deployment_id", "event_type", "outcome", "support_ref"));
        tables.put("oneid_notification_outbox", Set.of(
                "id", "deployment_id", "idempotency_key", "security_no", "status",
                "encrypted_recipient", "encrypted_payload"));
        tables.put("oneid_gateway_transaction_log", Set.of(
                "id", "started_at", "deployment_id", "security_no", "initiating_provider_no",
                "grant_id", "service_code", "endpoint_path", "outcome_category",
                "x_request_id", "support_ref"));
        REQUIRED_TABLE_COLUMNS = Collections.unmodifiableMap(tables);

        Map<String, Set<String>> uniques = new LinkedHashMap<>();
        uniques.put("oneid_profile_config", Set.of("uq_oneid_profile_deployment"));
        uniques.put("oneid_account_link", Set.of("uq_oneid_link_subject", "uq_oneid_link_security"));
        uniques.put("oneid_auth_attempt", Set.of("uq_oneid_attempt_state", "uq_oneid_attempt_continuation"));
        uniques.put("oneid_browser_grant", Set.of("uq_oneid_grant_handle"));
        uniques.put("oneid_consumed_token_jti", Set.of("uq_oneid_jti"));
        uniques.put("oneid_uao_authority", Set.of("uq_oneid_uao_provider_upi"));
        uniques.put("oneid_notification_outbox", Set.of("uq_oneid_outbox_idempotency"));
        REQUIRED_UNIQUE_INDEXES = Collections.unmodifiableMap(uniques);
    }

    /**
     * Structured schema readiness check result.
     *
     * @param ready            boolean {@code true} when all 12 tables, columns, and unique constraints exist
     * @param missingArtifacts List&lt;String&gt; human-readable missing tables, columns, or constraints
     */
    public record ReadinessReport(boolean ready, List<String> missingArtifacts) {
        public ReadinessReport {
            missingArtifacts = missingArtifacts == null
                    ? List.of() : Collections.unmodifiableList(new ArrayList<>(missingArtifacts));
        }
    }

    private final DataSource dataSource;

    /**
     * Creates a lazy verifier over the application's JDBC {@link DataSource}.
     *
     * @param dataSource DataSource JDBC data source (never queried in the constructor)
     */
    public OneIdSchemaReadinessVerifier(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource");
    }

    /**
     * Inspects JDBC metadata for all 12 required {@code oneid_*} tables, columns, and unique indexes.
     *
     * @return ReadinessReport readiness state and any missing schema artifacts
     */
    public ReadinessReport verify() {
        List<String> missing = new ArrayList<>();
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData meta = connection.getMetaData();
            String catalog = connection.getCatalog();
            String schema = safeGetSchema(connection);

            Map<String, String> existingTables = findExistingTables(meta, catalog, schema);
            for (Map.Entry<String, Set<String>> entry : REQUIRED_TABLE_COLUMNS.entrySet()) {
                String expectedTable = entry.getKey();
                String actualTableName = existingTables.get(expectedTable.toLowerCase(Locale.ROOT));
                if (actualTableName == null) {
                    missing.add("table:" + expectedTable);
                    continue;
                }
                Set<String> cols = findTableColumns(meta, catalog, schema, actualTableName);
                for (String requiredCol : entry.getValue()) {
                    if (!cols.contains(requiredCol.toLowerCase(Locale.ROOT))) {
                        missing.add("column:" + expectedTable + "." + requiredCol);
                    }
                }
                Set<String> requiredUnique = REQUIRED_UNIQUE_INDEXES.getOrDefault(expectedTable, Set.of());
                if (!requiredUnique.isEmpty()) {
                    Set<String> actualUniqueIndexes = findUniqueIndexNames(meta, catalog, schema, actualTableName);
                    for (String idx : requiredUnique) {
                        if (!actualUniqueIndexes.contains(idx.toLowerCase(Locale.ROOT))) {
                            missing.add("unique_index:" + expectedTable + "." + idx);
                        }
                    }
                }
            }
        } catch (SQLException e) {
            missing.add("metadata_error:SQLState=" + (e.getSQLState() != null ? e.getSQLState() : "unknown"));
        }
        return new ReadinessReport(missing.isEmpty(), missing);
    }

    private static String safeGetSchema(Connection connection) {
        try {
            return connection.getSchema();
        } catch (SQLException | AbstractMethodError e) {
            return null;
        }
    }

    private static Map<String, String> findExistingTables(
            DatabaseMetaData meta, String catalog, String schema) throws SQLException {
        Map<String, String> tables = new HashMap<>();
        try (ResultSet rs = meta.getTables(catalog, schema, "%", new String[]{"TABLE"})) {
            while (rs.next()) {
                String name = rs.getString("TABLE_NAME");
                if (name != null) {
                    tables.put(name.toLowerCase(Locale.ROOT), name);
                }
            }
        }
        return tables;
    }

    private static Set<String> findTableColumns(
            DatabaseMetaData meta, String catalog, String schema, String tableName) throws SQLException {
        Set<String> cols = new HashSet<>();
        try (ResultSet rs = meta.getColumns(catalog, schema, tableName, "%")) {
            while (rs.next()) {
                String name = rs.getString("COLUMN_NAME");
                if (name != null) {
                    cols.add(name.toLowerCase(Locale.ROOT));
                }
            }
        }
        return cols;
    }

    private static Set<String> findUniqueIndexNames(
            DatabaseMetaData meta, String catalog, String schema, String tableName) throws SQLException {
        Set<String> indexes = new HashSet<>();
        try (ResultSet rs = meta.getIndexInfo(catalog, schema, tableName, true, false)) {
            while (rs.next()) {
                String idxName = rs.getString("INDEX_NAME");
                if (idxName != null) {
                    indexes.add(idxName.toLowerCase(Locale.ROOT));
                }
            }
        }
        return indexes;
    }
}
