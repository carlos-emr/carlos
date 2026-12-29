/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * <p>This software is published under the GNU Affero General Public License. This program is free
 * software; you can redistribute it and/or modify it under the terms of the GNU Affero General Public
 * License as published by the Free Software Foundation; either version 3 of the License, or (at
 * your option) any later version.
 *
 * <p>This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * <p>You should have received a copy of the GNU Affero General Public License along with this program; if
 * not, write to the Free Software Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA
 * 02111-1307, USA.
 *
 * <p>CARLOS EMR Project https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsimport.support;

import com.google.common.base.Ascii;
import io.github.carlos_emr.carlos.demographic.cds.jdbc.CdsBinaryReads;
import com.google.common.base.CharMatcher;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionState.Lease;
import io.github.carlos_emr.carlos.report.data.QueryByExampleSqlValidator;
import io.github.carlos_emr.carlos.utility.CarlosDataSource;
import io.github.carlos_emr.carlos.utility.MariaDbSqlParser;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.expression.Function;
import net.sf.jsqlparser.statement.delete.Delete;
import net.sf.jsqlparser.statement.insert.Insert;
import net.sf.jsqlparser.statement.select.Select;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.update.Update;
import net.sf.jsqlparser.util.TablesNamesFinder;

/**
 * Physical JDBC execution barrier shared by JDBC, ORM and background jobs using the application
 * pool. Shared admission locks live in the same transaction as clinical SQL until its actual
 * commit. Autocommit work is wrapped in a statement transaction; query leases last until results
 * close. Vendor unwrap, callable/DDL and implicit-commit SQL are refused while this barrier is
 * installed.
 */
public final class CdsJdbcAdmissionGuard implements InvocationHandler {
    private static final Set<String> AUTH_READ =
            Set.of(
                    "provider",
                    "security",
                    "securityarchive",
                    "secuserrole",
                    "secrole",
                    "secobjectname",
                    "secobjprivilege",
                    "secprivilege",
                    "securitytoken",
                    "facility",
                    "program",
                    "program_provider",
                    "provider_default_program",
                    "role",
                    "provider_facility",
                    "providersite",
                    "site",
                    "property",
                    "mygroup",
                    "clinic",
                    "resourcestorage",
                    "providerpreference",
                    "providerpreferenceappointmentscreenform",
                    "providerpreferenceappointmentscreeneform",
                    "providerpreferenceappointmentscreenquicklink");
    // Grant lifecycle, proof reservations and revocation delivery are operational during
    // maintenance. Every other table in a statement must still pass the same classification.
    private static final Set<String> MOBILE_AUTH =
            Set.of("mobile_client", "mobile_device", "mobile_authorization", "mobile_proof", "mobile_revocation");
    private static final Set<String> SMART_AUTH =
            Set.of(
                    "fhir_smart_launch_context",
                    "fhir_smart_authorization");
    private static final Set<String> ONEID_AUTH =
            Set.of(
                    "oneid_profile_config",
                    "oneid_security_epoch",
                    "oneid_account_link",
                    "oneid_account_link_history",
                    "oneid_auth_attempt",
                    "oneid_browser_grant",
                    "oneid_consumed_token_jti",
                    "oneid_token_cleanup_queue",
                    "oneid_uao_authority",
                    "oneid_security_audit",
                    "oneid_notification_outbox",
                    "oneid_gateway_transaction_log");
    private static final Set<String> AUTH_WRITE =
            Set.of("security", "securityarchive", "securitytoken", "log",
                    "fhir_smart_audit_log", "serviceaccesstoken", "servicerequesttoken");
    private static final Set<String> SCHEMA_METADATA =
            Set.of(
                    "tables",
                    "columns",
                    "statistics",
                    "schemata",
                    "key_column_usage",
                    "referential_constraints",
                    "table_constraints",
                    "engines",
                    "collations",
                    "character_sets",
                    "collation_character_set_applicability",
                    "system_variables",
                    "session_variables",
                    "session_status");
    private static final Set<String> LEDGER =
            Set.of(
                    "cds_export_run",
                    "cds_export_event",
                    "cds_export_attempt",
                    "cds_import_run",
                    "cds_import_patient",
                    "cds_import_unit",
                    "cds_import_lineage",
                    "cds_import_checkpoint",
                    "cds_import_field",
                    "cds_import_event",
                    "cds_import_diagnostic",
                    "cds_import_admission",
                    "cds_import_dependency",
                    "cds_import_file",
                    "cds_import_file_reference",
                    "cds_import_upload",
                    "cds_import_review",
                    "cds_import_preparation",
                    "cds_import_identity");
    private final Connection raw;
    private final CdsJdbcAdmissionState state;
    private final BooleanSupplier importUnit;
    private Connection proxy;
    private Connection lease;
    private boolean gateHeld;
    private boolean readLeaseOnly;
    private boolean implicit;
    private String originalSqlMode;
    private boolean sqlModeChanged;
    private int openResults;
    private final Map<ResultSet, Object> resultProxies = new IdentityHashMap<>();

    private CdsJdbcAdmissionGuard(
            Connection raw, CdsJdbcAdmissionState state, BooleanSupplier importUnit) {
        this.raw = raw;
        this.state = state;
        this.importUnit = importUnit;
    }

    /**
     * Forces the shipped driver's binary result protocol; ordinary FLOAT text loses bits. There is
     * no client-prepared fallback and no vendor connection escapes to the caller.
     */
    public static PreparedStatement prepareBinaryRead(Connection connection, String sql)
            throws SQLException {
        if (!classify(sql).readOnly())
            throw refused("Binary result capture requires a reviewed read statement");
        return CdsBinaryReads.prepare(connection, sql);
    }

    /** Keep driver back-references and failed session cleanup on the owning pool lease. */
    public static Connection wrapPooled(Connection raw, CdsJdbcAdmissionState state, Connection lease) {
        return wrap(raw, state, CdsImportUnitContext::isActiveForMaintenance, lease);
    }

    private Connection owner() {
        return lease == null ? proxy : lease;
    }

    public static Connection wrap(Connection raw, CdsJdbcAdmissionState state) {
        return wrap(raw, state, CdsImportUnitContext::isActiveForMaintenance);
    }

    /** Only new CDS metadata mutations are scoped when clinical maintenance admission is off. */
    public static Connection wrapMetadataOnly(Connection raw) {
        return wrap(raw, null, CdsImportUnitContext::isActiveForMaintenance);
    }

    /**
     * Explicit capability supplier is used by real-database race tests, never by request binding.
     */
    public static Connection wrap(
            Connection raw, CdsJdbcAdmissionState state, BooleanSupplier importUnit) {
        return wrap(raw, state, importUnit, null);
    }

    private static Connection wrap(
            Connection raw, CdsJdbcAdmissionState state, BooleanSupplier importUnit, Connection lease) {
        CdsJdbcAdmissionGuard guard = new CdsJdbcAdmissionGuard(raw, state, importUnit);
        guard.lease = lease;
        guard.proxy =
                (Connection)
                        Proxy.newProxyInstance(
                                CdsJdbcAdmissionGuard.class.getClassLoader(),
                                new Class<?>[] {Connection.class, CdsBinaryReads.Capability.class},
                                guard);
        return guard.proxy;
    }

    /**
     * One infrastructure-owned physical connection holds ordinary admission across non-JDBC work.
     * The caller receives no connection/SQL capability; import and owner-read privileges are never
     * used.
     */
    public static OrdinaryAdmissionLease ordinaryLease(
            Connection connection, CdsJdbcAdmissionState state) throws SQLException {
        var lease =
                new OrdinaryAdmissionLease(
                        new CdsJdbcAdmissionGuard(connection, state, () -> false));
        try {
            connection.setAutoCommit(false);
            lease.connectionId = lease.currentConnectionId();
            lease.verify();
            return lease;
        } catch (SQLException | RuntimeException | Error primary) {
            try {
                lease.close();
            } catch (SQLException | RuntimeException | Error cleanup) {
                if (cleanup != primary) primary.addSuppressed(cleanup);
            }
            throw primary;
        }
    }

    /**
     * No raw connection escapes; closing rolls back its read-only-in-effect admission transaction.
     */
    public static final class OrdinaryAdmissionLease implements AutoCloseable {
        private final CdsJdbcAdmissionGuard ordinary;
        private boolean closed;
        private long connectionId;

        private OrdinaryAdmissionLease(CdsJdbcAdmissionGuard ordinary) {
            this.ordinary = ordinary;
        }

        public void verify() throws SQLException {
            if (closed || ordinary.raw.isClosed())
                throw new SQLException("Ordinary admission lease closed", "08003");
            if (ordinary.state != null) ordinary.admit(false);
            if (currentConnectionId() != connectionId)
                throw new SQLException("Ordinary admission session changed", "08007");
        }

        private long currentConnectionId() throws SQLException {
            try (PreparedStatement query =
                    ordinary.raw.prepareStatement("SELECT CONNECTION_ID(),@@autocommit")) {
                query.setQueryTimeout(3);
                try (ResultSet rows = query.executeQuery()) {
                    if (!rows.next() || rows.getLong(1) < 1 || rows.getBoolean(2))
                        throw new SQLException(
                                "Ordinary admission transaction unavailable", "08007");
                    return rows.getLong(1);
                }
            }
        }

        @Override
        public void close() throws SQLException {
            if (closed) return;
            closed = true;
            try (Connection connection = ordinary.raw) {
                connection.rollback();
            }
        }
    }

    @Override
    public Object invoke(Object target, Method method, Object[] args) throws Throwable {
        String name = method.getName();
        if (name.equals("prepareCdsBinaryRead")
                && method.getDeclaringClass() == CdsBinaryReads.Capability.class) {
            String sql = (String) args[0];
            if (!classify(sql).readOnly())
                throw refused("Binary result capture requires a reviewed read statement");
            try {
                if (importUnit.getAsBoolean()) ensureStrictSession(true);
                return statement(CdsBinaryReads.prepareDriver(raw, sql), sql);
            } catch (Throwable failure) {
                abortImplicit(failure);
                throw failure;
            }
        }
        if (name.equals("unwrap")) {
            Class<?> requested = (Class<?>) args[0];
            return state == null && !requested.isInstance(proxy)
                    ? raw.unwrap(requested)
                    : safeUnwrap(proxy, requested);
        }
        if (name.equals("isWrapperFor"))
            return ((Class<?>) args[0]).isInstance(proxy)
                    || state == null && raw.isWrapperFor((Class<?>) args[0]);
        if (name.equals("getAutoCommit") && implicit) return true;
        if (name.equals("setSavepoint") && implicit)
            throw refused("Savepoints require an explicit caller transaction");
        if (name.equals("setAutoCommit") && Boolean.FALSE.equals(args[0]) && implicit) {
            if (openResults != 0)
                throw refused("Close autocommit query results before beginning a transaction");
            finishImplicit();
        }
        if (name.equals("commit")
                || name.equals("rollback")
                || name.equals("setAutoCommit")
                || name.equals("close")
                || name.equals("abort")) {
            boolean fullBoundary =
                    name.equals("commit")
                            || name.equals("rollback") && (args == null || args.length == 0)
                            || name.equals("setAutoCommit") && Boolean.TRUE.equals(args[0]);
            boolean closing = name.equals("close") || name.equals("abort");
            try {
                if (name.equals("close")) {
                    if (implicit || originalSqlMode != null) raw.rollback();
                    restoreImportSession(false, true); // Before the pool can return this physical connection.
                } else if (name.equals("abort")) {
                    // Even a failed abort leaves the session unsafe for further SQL.
                    originalSqlMode = null;
                    sqlModeChanged = false;
                }
                Object result = call(raw, method, args);
                if (fullBoundary)
                    restoreImportSession(name.equals("commit") || name.equals("setAutoCommit"), false);
                if (name.equals("commit")
                        || name.equals("rollback")
                        || closing
                        || name.equals("setAutoCommit") && Boolean.TRUE.equals(args[0])) {
                    boolean restore = implicit && !closing && !name.equals("setAutoCommit");
                    reset();
                    if (restore) restoreAutoCommit();
                }
                return result;
            } catch (Throwable failure) {
                if ((fullBoundary && !implicit) || name.equals("close")) {
                    try {
                        restoreImportSession(fullBoundary && !name.equals("rollback"), closing);
                    } catch (SQLException | RuntimeException | Error cleanup) {
                        if (failure != cleanup) failure.addSuppressed(cleanup);
                    }
                }
                if (closing) {
                    reset();
                } else if (fullBoundary) {
                    if (implicit) {
                        discardSession(failure, false);
                    } else {
                        gateHeld = false;
                        readLeaseOnly = false;
                    }
                }
                throw failure;
            }
        }
        if (name.equals("prepareCall") && state != null)
            throw refused("Callable SQL requires an explicitly reviewed maintenance adapter");
        if (name.equals("prepareStatement")
                && args != null
                && args.length > 0
                && args[0] instanceof String sql) {
            try {
                SqlShape prepared = shape(sql);
                boolean nativeUnit = importUnit.getAsBoolean();
                if (nativeUnit || prepared.importMutation()) ensureStrictSession(nativeUnit);
                return statement((Statement) call(raw, method, args), sql);
            } catch (Throwable failure) {
                abortImplicit(failure);
                throw failure;
            }
        }
        Object result = call(raw, method, args);
        if (result instanceof Statement statement) {
            String sql =
                    args != null && args.length > 0 && args[0] instanceof String text ? text : null;
            return statement(statement, sql);
        }
        if (result instanceof DatabaseMetaData metadata) {
            return Proxy.newProxyInstance(
                    DatabaseMetaData.class.getClassLoader(),
                    new Class<?>[] {DatabaseMetaData.class},
                    (ignored, operation, values) ->
                            operation.getName().equals("getConnection")
                                    ? owner()
                                    : operation.getName().equals("unwrap")
                                            ? guardedUnwrap(ignored, metadata, (Class<?>) values[0])
                                            : operation.getName().equals("isWrapperFor")
                                                    ? ((Class<?>) values[0]).isInstance(ignored)
                                                            || state == null
                                                                    && metadata.isWrapperFor(
                                                                            (Class<?>) values[0])
                                                    : metadataResult(metadata, operation, values));
        }
        return result;
    }

    private Object statement(Statement rawStatement, String preparedSql) {
        Class<?> type =
                rawStatement instanceof CallableStatement
                        ? CallableStatement.class
                        : rawStatement instanceof PreparedStatement
                                ? PreparedStatement.class
                                : Statement.class;
        List<String> batch = new ArrayList<>();
        Object[] wrapper = new Object[1];
        wrapper[0] =
                Proxy.newProxyInstance(
                        Statement.class.getClassLoader(),
                        new Class<?>[] {type},
                        (ignored, operation, values) -> {
                            String name = operation.getName();
                            if (name.equals("getConnection")) return owner();
                            if (name.equals("unwrap")) {
                                Class<?> requested = (Class<?>) values[0];
                                return state == null && !requested.isInstance(wrapper[0])
                                        ? rawStatement.unwrap(requested)
                                        : safeUnwrap(wrapper[0], requested);
                            }
                            if (name.equals("isWrapperFor"))
                                return ((Class<?>) values[0]).isInstance(wrapper[0])
                                        || state == null
                                                && rawStatement.isWrapperFor((Class<?>) values[0]);
                            if (name.equals("addBatch") && preparedSql == null)
                                batch.add((String) values[0]);
                            if (name.equals("clearBatch")) batch.clear();
                            if (name.startsWith("execute")) {
                                String sql =
                                        preparedSql != null
                                                ? preparedSql
                                                : values != null
                                                                && values.length > 0
                                                                && values[0] instanceof String text
                                                        ? text
                                                        : null;
                                SqlShape shape =
                                        sql == null
                                                ? new SqlShape(false, false, false)
                                                : shape(sql);
                                boolean clinical = shape.clinical();
                                boolean readOnly = shape.readOnly();
                                boolean importMutation = shape.importMutation();
                                if (name.equals("executeBatch")
                                        || name.equals("executeLargeBatch")) {
                                    for (String member : batch) {
                                        SqlShape item = shape(member);
                                        clinical |= item.clinical();
                                        importMutation |= item.importMutation();
                                    }
                                    readOnly = false;
                                }
                                try {
                                    boolean nativeUnit = importUnit.getAsBoolean();
                                    if (nativeUnit || importMutation)
                                        ensureStrictSession(nativeUnit);
                                    if (clinical && state != null) admit(readOnly);
                                    Object result = call(rawStatement, operation, values);
                                    if (result instanceof ResultSet rows)
                                        return resultSet(rows, wrapper[0]);
                                    if (result instanceof Boolean hasResult && hasResult) {
                                        resultSet(rawStatement.getResultSet(), wrapper[0]);
                                    } else finishImplicit();
                                    return result;
                                } catch (Throwable failure) {
                                    abortImplicit(failure);
                                    throw failure;
                                } finally {
                                    if (name.equals("executeBatch")
                                            || name.equals("executeLargeBatch")) batch.clear();
                                }
                            }
                            Object result = call(rawStatement, operation, values);
                            if (result instanceof ResultSet rows)
                                return resultSet(rows, wrapper[0]);
                            if (name.equals("close")) {
                                // Parent cleanup closes abandoned native statements
                                // before it rolls back. Never commit that work here.
                                if (implicit && lease != null && lease.isClosed()) return result;
                                // Driver closes its results, but does not call our result wrappers.
                                List<ResultSet> closed = new ArrayList<>();
                                for (ResultSet rows : resultProxies.keySet())
                                    if (rows.isClosed()) closed.add(rows);
                                for (ResultSet rows : closed) releaseResult(rows);
                                finishImplicit();
                            }
                            return result;
                        });
        return wrapper[0];
    }

    private Object resultSet(ResultSet rawRows, Object statement) throws SQLException {
        if (rawRows == null) return null;
        Object existing = resultProxies.get(rawRows);
        if (existing != null) return existing;
        boolean counted = implicit;
        if (counted) openResults++;
        Object wrapper =
                Proxy.newProxyInstance(
                        ResultSet.class.getClassLoader(),
                        new Class<?>[] {ResultSet.class},
                        (ignored, operation, values) -> {
                            String name = operation.getName();
                            if (name.equals("getStatement")) return statement;
                            if (name.equals("unwrap"))
                                return guardedUnwrap(ignored, rawRows, (Class<?>) values[0]);
                            if (name.equals("isWrapperFor"))
                                return ((Class<?>) values[0]).isInstance(ignored)
                                        || state == null
                                                && rawRows.isWrapperFor((Class<?>) values[0]);
                            try {
                                Object result = call(rawRows, operation, values);
                                if (counted
                                        && (name.equals("close")
                                                || name.equals("next")
                                                        && Boolean.FALSE.equals(result))) {
                                    releaseResult(rawRows);
                                    // Closing an abandoned cursor during lease return or on a
                                    // quarantined lease must leave the implicit transaction for rollback.
                                    if (lease == null
                                            || (!lease.isClosed()
                                                    && !CarlosDataSource.isConnectionQuarantined(lease))) {
                                        finishImplicit();
                                    }
                                }
                                return result;
                            } catch (Throwable failure) {
                                abortImplicit(failure);
                                throw failure;
                            }
                        });
        resultProxies.put(rawRows, wrapper);
        return wrapper;
    }

    private void releaseResult(ResultSet rows) {
        if (resultProxies.remove(rows) != null && implicit && openResults > 0) openResults--;
    }

    private void admit(boolean readOnly) throws SQLException {
        if (gateHeld) {
            if (readLeaseOnly) {
                if (importUnit.getAsBoolean()) readLeaseOnly = false;
                else if (!readOnly || !state.hasReadScope(state.owner())) {
                    throw refused(
                            "A maintenance read capability cannot write or escape its bounded"
                                + " scope");
                }
            }
            return;
        }
        boolean activeImport = importUnit.getAsBoolean();
        Lease local = state.owner();
        boolean ownerRead = readOnly && state.hasReadScope(local);
        // Refuse new ordinary work during the drain instead of waiting behind the exclusive waiter.
        try (PreparedStatement check = raw.prepareStatement("SELECT IS_USED_LOCK(?)")) {
            check.setQueryTimeout(3);
            check.setString(1, state.lockName());
            try (ResultSet rows = check.executeQuery()) {
                rows.next();
                long owner = rows.getLong(1);
                boolean free = rows.wasNull();
                if (!free
                        && (!(activeImport || ownerRead)
                                || local == null
                                || local.connectionId() != owner)) {
                    throw refused(
                            "CDS maintenance is entering or active; clinical work requires retry"
                                + " after reopening");
                }
            }
        }
        boolean auto = raw.getAutoCommit();
        if (auto) {
            raw.setAutoCommit(false);
            implicit = true;
        }
        try (PreparedStatement gate =
                raw.prepareStatement(
                        """
                        SELECT maintenance_active, maintenance_owner_token, maintenance_generation, maintenance_connection_id,
                            IS_USED_LOCK(?), EXISTS (SELECT 1 FROM cds_import_patient WHERE held=TRUE)
                        FROM cds_import_admission WHERE id=? LOCK IN SHARE MODE
                        """)) {
            gate.setQueryTimeout(3);
            gate.setString(1, state.lockName());
            gate.setString(2, CdsJdbcAdmissionState.ROW);
            try (ResultSet rows = gate.executeQuery()) {
                if (!rows.next()) throw refused("CDS maintenance admission row is missing");
                boolean held = rows.getBoolean(1) || rows.getBoolean(6);
                if (activeImport || ownerRead) {
                    if (!rows.getBoolean(1)
                            || local == null
                            || !local.token().equals(rows.getString(2))
                            || local.generation() != rows.getLong(3)
                            || local.connectionId() != rows.getLong(4)
                            || local.connectionId() != rows.getLong(5)
                            || rows.wasNull()) {
                        throw refused("CDS maintenance owner is absent or fenced");
                    }
                } else if (held)
                    throw refused(
                            "CDS maintenance or an incomplete chart hold blocks clinical access");
                gateHeld = true;
                readLeaseOnly = ownerRead && !activeImport;
            }
        } catch (SQLException | RuntimeException | Error failure) {
            abortImplicit(failure);
            throw failure;
        }
    }

    /**
     * Import-only session scope survives removal of the thread marker until physical completion.
     */
    // FindSecBugs IMPROPER_UNICODE: Compares the session character sets and sql_mode tokens MariaDB itself reports with the ASCII keywords utf8mb4 and STRICT_ALL_TABLES; server variables, not user input or an identity.
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "compares the session character sets and sql_mode tokens MariaDB itself reports with the ASCII keywords utf8mb4 and STRICT_ALL_TABLES; server variables, not user input or an identity")
    private void ensureStrictSession(boolean nativeUnit) throws SQLException {
        if (nativeUnit) {
            if (state == null || !state.hasVerifiedCatalogue(state.owner())) {
                throw refused(
                        "CDS native target catalogue must be verified under the current maintenance"
                            + " owner before unit writes");
            }
            admit(false); // Native scope still requires current physical ownership and admission.
        } else if (raw.getAutoCommit()) {
            raw.setAutoCommit(false);
            implicit = true; // Metadata-only autocommit mutation owns its statement transaction.
        }
        if (originalSqlMode != null) return;
        // MariaDB Connector/J always encodes string parameters as UTF-8. Require the
        // shipped implementation rather than trusting server variables alone: another
        // driver's latin1 encoder can otherwise be hidden behind SET NAMES utf8mb4.
        if (!raw.isWrapperFor(org.mariadb.jdbc.Connection.class)) {
            throw refused(
                    "CDS import requires the verified UTF-8 JDBC encoder and utf8mb4 session"
                        + " charsets");
        }
        try (Statement query = raw.createStatement();
                ResultSet rows =
                        query.executeQuery(
                                "SELECT"
                                    + " @@SESSION.sql_mode,@@SESSION.character_set_client,@@SESSION.character_set_connection,@@SESSION.character_set_results")) {
            if (!rows.next()
                    || !"utf8mb4".equalsIgnoreCase(rows.getString(2))
                    || !"utf8mb4".equalsIgnoreCase(rows.getString(3))
                    || rows.getString(4) != null
                            && !"utf8mb4".equalsIgnoreCase(rows.getString(4))) {
                throw refused(
                        "CDS import requires utf8mb4 session charsets before storing import"
                            + " values");
            }
            originalSqlMode = rows.getString(1);
            if (originalSqlMode == null) throw refused("CDS import SQL mode is unavailable");
        }
        // A loop, not a stream lambda: SpotBugs does not apply this method's annotation to a
        // lambda body.
        boolean strict = false;
        for (String mode : originalSqlMode.split(","))
            if (mode.trim().equalsIgnoreCase("STRICT_ALL_TABLES")) strict = true;
        if (!strict) {
            sqlModeChanged =
                    true; // A lost SET acknowledgement must also restore or discard the connection.
            setSqlMode(
                    originalSqlMode.isBlank()
                            ? "STRICT_ALL_TABLES"
                            : originalSqlMode + ",STRICT_ALL_TABLES");
        }
    }

    private void abortImplicit(Throwable failure) {
        if (!implicit) {
            if (isServerTransactionRollback(failure)) {
                gateHeld = false;
                readLeaseOnly = false;
            }
            return;
        }
        try {
            raw.rollback();
            restoreImportSession(false);
            raw.setAutoCommit(true);
        } catch (SQLException | RuntimeException | Error cleanup) {
            if (failure != cleanup) failure.addSuppressed(cleanup);
            // In particular, never enable auto-commit after a failed rollback.
            if (implicit) discardSession(failure, false);
        } finally {
            reset();
        }
    }

    private static boolean isServerTransactionRollback(Throwable failure) {
        if (failure == null) return false;
        var pending = new ArrayDeque<Throwable>();
        var seen = Collections.newSetFromMap(new IdentityHashMap<Throwable, Boolean>());
        pending.add(failure);
        while (!pending.isEmpty()) {
            Throwable current = pending.remove();
            if (!seen.add(current)) continue;
            if (current instanceof SQLException sql) {
                if (canRollBackTransaction(sql)) return true;
                if (sql.getNextException() != null) pending.add(sql.getNextException());
            }
            if (current.getCause() != null) pending.add(current.getCause());
            Collections.addAll(pending, current.getSuppressed());
        }
        return false;
    }

    private static boolean canRollBackTransaction(SQLException sql) {
        String state = sql.getSQLState();
        // A lock timeout rolls back the entire transaction with innodb_rollback_on_timeout.
        return sql instanceof java.sql.SQLTransactionRollbackException
                || sql.getErrorCode() == 1205
                || sql.getErrorCode() == 1213
                || (state != null && state.startsWith("40"));
    }

    private void discardSession(Throwable failure, boolean closing) {
        originalSqlMode = null;
        sqlModeChanged = false;
        reset();
        // During close the lease holds its retirement claim and will evict on failure.
        try {
            (lease == null || closing ? raw : lease).abort(Runnable::run);
        } catch (SQLException | RuntimeException | Error cleanup) {
            if (failure != cleanup) failure.addSuppressed(cleanup);
        }
    }

    /**
     * Sets or restores an import write's session SQL mode. It is part of the import run, so it
     * waits for the database (sent again with a longer deadline each time the server ends it at
     * one; the same value set twice is harmless) instead of failing the unit on a busy server.
     */
    private void setSqlMode(String value) throws SQLException {
        CdsImportStatementWaits.awaitOwned(
                raw,
                seconds -> {
                    try (PreparedStatement statement =
                            raw.prepareStatement("SET SESSION sql_mode=?")) {
                        statement.setQueryTimeout(seconds);
                        statement.setString(1, value);
                        statement.executeUpdate();
                    }
                    return null;
                });
    }

    private void restoreImportSession(boolean commitMayHaveCompleted) throws SQLException {
        restoreImportSession(commitMayHaveCompleted, false);
    }

    private void restoreImportSession(boolean commitMayHaveCompleted, boolean closing) throws SQLException {
        if (originalSqlMode == null) return;
        String previous = originalSqlMode;
        boolean changed = sqlModeChanged;
        originalSqlMode = null;
        sqlModeChanged = false;
        if (!changed) return;
        try {
            setSqlMode(previous);
        } catch (SQLException | RuntimeException | Error failure) {
            discardSession(failure, closing);
            if (failure instanceof Error error) throw error;
            if (failure instanceof RuntimeException runtime) throw runtime;
            throw new SQLException(
                    commitMayHaveCompleted
                            ? "Import session restoration failed; commit acknowledgement requires"
                                  + " reconciliation"
                            : "Import session restoration failed; physical connection discarded",
                    commitMayHaveCompleted ? "08007" : "08006",
                    failure);
        }
    }

    private void finishImplicit() throws SQLException {
        if (implicit && openResults == 0) {
            try {
                raw.commit();
            } catch (SQLException | RuntimeException | Error failure) {
                try {
                    raw.rollback();
                } catch (SQLException | RuntimeException | Error cleanup) {
                    if (failure != cleanup) failure.addSuppressed(cleanup);
                }
                originalSqlMode = null;
                sqlModeChanged = false;
                try {
                    if (lease == null) raw.close();
                    else lease.abort(Runnable::run);
                } catch (SQLException | RuntimeException | Error cleanup) {
                    if (failure != cleanup) failure.addSuppressed(cleanup);
                }
                reset();
                throw failure;
            }
            restoreImportSession(true);
            reset();
            restoreAutoCommit();
        }
    }

    private void restoreAutoCommit() throws SQLException {
        try {
            raw.setAutoCommit(true);
        } catch (SQLException | RuntimeException | Error failure) {
            discardSession(failure, false);
            throw failure;
        }
    }

    private void reset() {
        gateHeld = false;
        readLeaseOnly = false;
        implicit = false;
        openResults = 0;
        resultProxies.clear();
    }

    /**
     * Exact administrative metadata names also form part of the native target startup catalogue.
     */
    public static Set<String> administrativeTables() {
        return LEDGER;
    }

    /**
     * Conservative table classification; administrative SQL cannot smuggle a clinical-table join.
     */
    static boolean clinical(String sql) throws SQLException {
        return classify(sql).clinical();
    }

    private record SqlShape(boolean clinical, boolean readOnly, boolean importMutation) {}

    private SqlShape shape(String sql) throws SQLException {
        // A pre-maintenance metadata guard must not reinterpret or restrict ordinary legacy SQL.
        if (state == null
                && !Ascii.toLowerCase(sql).contains("cds_import_")
                && !Ascii.toLowerCase(sql).contains("cds_export_"))
            return new SqlShape(false, false, false);
        return classify(sql);
    }

    private static boolean importTable(net.sf.jsqlparser.schema.Table table) {
        if (table == null) return false;
        String name = Ascii.toLowerCase(table.getName().replace("`", "").replace("\"", ""));
        // Export control metadata shares the strict UTF-8 storage contract, without acquiring
        // importer clinical-write ownership. No clinical/export source join is exempted.
        return name.startsWith("cds_import_")
                || Set.of("cds_export_run", "cds_export_event", "cds_export_attempt")
                        .contains(name);
    }

    /**
     * Admitted shapes by exact SQL text. Classification is a pure function of the text and the
     * static rule sets above, and every guarded statement used to be parsed again on a new
     * parser thread; repeated statements (Hibernate and the CDS readers reuse a small set of
     * parameterized texts) now parse once. Only admitted shapes are kept, never a refusal, and
     * only for text with no quoted literal and at most {@link #MAXIMUM_CACHED_SQL} characters, so
     * no literal value (which could be clinical) is retained beyond the statement itself. The
     * cache is in memory only and never logged or exposed.
     */
    private static final com.github.benmanes.caffeine.cache.Cache<String, SqlShape> SHAPES =
            com.github.benmanes.caffeine.cache.Caffeine.newBuilder().maximumSize(4096).build();

    private static final int MAXIMUM_CACHED_SQL = 64 * 1024;

    private static SqlShape classify(String sql) throws SQLException {
        boolean cacheable =
                sql != null
                        && sql.length() <= MAXIMUM_CACHED_SQL
                        && sql.indexOf('\'') < 0
                        && sql.indexOf('"') < 0;
        if (cacheable) {
            SqlShape known = SHAPES.getIfPresent(sql);
            if (known != null) return known;
        }
        SqlShape shape = classifyUncached(sql);
        if (cacheable) SHAPES.put(sql, shape);
        return shape;
    }

    private static SqlShape classifyUncached(String sql) throws SQLException {
        String normalized = stripTerminalSemicolons(sql);
        // Hibernate's MariaDB PESSIMISTIC_READ spelling is not supported by JSQLParser.
        // Normalize only the terminal lock clause for classification; execute the original
        // SQL unchanged, including its real shared row lock and transaction lifetime.
        String parserSql = normalizeSharedLock(normalized);
        // parse() accepts a leading statement and can ignore a trailing COMMIT. Count the
        // complete stream before even administrative/metadata exemptions are considered.
        final net.sf.jsqlparser.statement.Statement parsed;
        // Own the daemon worker so the guard can interrupt it on every exit, including a timeout.
        java.util.concurrent.ExecutorService parserExecutor =
                java.util.concurrent.Executors.newSingleThreadExecutor(
                        task -> {
                            Thread worker = new Thread(task, "cds-admission-sql-parser");
                            worker.setDaemon(true);
                            return worker;
                        });
        try {
            var statements =
                    MariaDbSqlParser.parseStatements(parserSql, parserExecutor)
                            .getStatements();
            if (statements.size() != 1)
                throw refused("Only one SQL statement may use a CDS admission lease");
            parsed = statements.getFirst();
        } catch (JSQLParserException | RuntimeException unsupported) {
            throw refused("SQL cannot be admitted safely by the CDS maintenance guard");
        } finally {
            parserExecutor.shutdownNow();
        }
        String upper = Ascii.toUpperCase(normalized);
        // Export lease/control observations use only the database clock during maintenance.
        // This exact no-table expression cannot hide a clinical subquery or routine call.
        if (upper.matches("SELECT\\s+UNIX_TIMESTAMP\\(CURRENT_TIMESTAMP\\(6\\)\\)"))
            return new SqlShape(false, true, false);
        if (upper.matches(
                "SELECT\\s+(?:1|VERSION\\(\\)|DATABASE\\(\\)|CURRENT_USER\\(\\)|CONNECTION_ID\\(\\)|@@[A-Z0-9_.,@"
                    + " ]+)"))
            return new SqlShape(false, true, false);
        // Consume the prefix once; a failed multiline suffix must not backtrack through every
        // space.
        if (upper.matches("(?:DESCRIBE|DESC)\\s++.*")) return new SqlShape(false, true, false);
        if (upper.startsWith("SHOW ")) {
            boolean metadata =
                    upper.matches(
                            "SHOW\\s+(?:(?:GLOBAL|SESSION|FULL)\\s+)?(?:TABLES|COLUMNS|FIELDS|INDEX|INDEXES|KEYS|VARIABLES|STATUS|ENGINES|COLLATION|CHARACTER"
                                + " SET|CREATE TABLE)\\b.*");
            return new SqlShape(
                    !metadata, true,
                    false); // PROCESSLIST/binlog output can contain patient SQL/data.
        }
        if (upper.matches(
                "SET\\s+(?:SESSION\\s+)?TRANSACTION\\s+ISOLATION\\s+LEVEL\\s+(?:READ COMMITTED|READ"
                    + " UNCOMMITTED|REPEATABLE READ|SERIALIZABLE)"))
            return new SqlShape(false, false, false);
        // Reviewed export wait adapter: this one bound session variable changes only a
        // statement's deadline. MariaDB does not commit the transaction when setting it.
        // The complete stream was parsed above; expressions, other assignments, GLOBAL,
        // autocommit and appended statements do not match this exact prepared spelling.
        if (upper.equals("SET SESSION MAX_STATEMENT_TIME = ?"))
            return new SqlShape(false, false, false);
        try {
            boolean read = parsed instanceof Select;
            if (!read
                    && !(parsed instanceof Insert)
                    && !(parsed instanceof Update)
                    && !(parsed instanceof Delete)) {
                throw refused(
                        "Implicit-commit, routine or unsupported SQL requires a reviewed"
                            + " maintenance adapter");
            }
            boolean importMutation =
                    parsed instanceof Insert insert && importTable(insert.getTable())
                            || parsed instanceof Update update && importTable(update.getTable())
                            || parsed instanceof Delete delete && importTable(delete.getTable());
            class Functions extends TablesNamesFinder<Void> {
                private boolean unsupported;

                @Override
                public <S> Void visit(PlainSelect select, S context) {
                    if (select.getIntoTempTable() != null
                            || select.getIntoTables() != null
                                    && !select.getIntoTables().isEmpty()) {
                        unsupported = true;
                    }
                    return super.visit(select, context);
                }

                @Override
                public <S> Void visit(Function function, S context) {
                    String name = Ascii.toLowerCase(function.getName());
                    // The shared reporting helper folds Unicode; verify the name before calling it.
                    if (!CharMatcher.ascii().matchesAllOf(name)
                            || function.getMultipartName() == null
                            || function.getMultipartName().size() != 1
                            || !(QueryByExampleSqlValidator.isKnownReadOnlyBuiltin(name)
                                    || QueryByExampleSqlValidator.isSupportedGroupConcat(function)
                                    || Set.of(
                                                    "last_insert_id",
                                                    // The new row in ON DUPLICATE KEY UPDATE
                                                    "values",
                                                    "uuid",
                                                    "uuid_short",
                                                    "connection_id",
                                                    "database",
                                                    // MariaDB's documented synonym of DATABASE()
                                                    "schema",
                                                    // Phone searches and the prevention report
                                                    "char",
                                                    "regexp_replace",
                                                    "regexp_substr",
                                                    "version",
                                                    "current_user",
                                                    "get_lock",
                                                    "release_lock",
                                                    "is_used_lock",
                                                    "is_free_lock")
                                            .contains(name))) {
                        unsupported = true;
                    }
                    // TablesNamesFinder skips in-call ordering and keyword arguments. Check
                    // these too, including tables and routines in GROUP_CONCAT ordering.
                    if (function.getOrderByElements() != null) {
                        function.getOrderByElements().forEach(
                                order -> order.getExpression().accept(this, context));
                    }
                    if (function.getKeywordArguments() != null) {
                        function.getKeywordArguments().forEach(
                                argument -> argument.getExpression().accept(this, context));
                    }
                    return super.visit(function, context);
                }
            }
            Functions inspector = new Functions();
            Set<String> tables = inspector.getTables(parsed);
            if (inspector.unsupported)
                throw refused(
                        "Stored or unsupported SQL functions require a reviewed maintenance"
                            + " adapter");
            if (tables.isEmpty()) return new SqlShape(true, read, importMutation);
            for (String table : tables) {
                String full = Ascii.toLowerCase(table.replace("`", "").replace("\"", ""));
                if (read
                        && full.startsWith("information_schema.")
                        && SCHEMA_METADATA.contains(full.substring("information_schema.".length())))
                    continue;
                String name = full.substring(full.lastIndexOf('.') + 1);
                if (LEDGER.contains(name) || MOBILE_AUTH.contains(name)
                        || SMART_AUTH.contains(name) || ONEID_AUTH.contains(name)) continue;
                if (read && (AUTH_READ.contains(name) || name.equals("flyway_schema_history")))
                    continue;
                if (!read && AUTH_WRITE.contains(name)) continue;
                return new SqlShape(true, read, importMutation);
            }
            return new SqlShape(false, read, importMutation);
        } catch (RuntimeException unsupported) {
            throw refused("SQL cannot be admitted safely by the CDS maintenance guard");
        }
    }

    /** Preserve strip/terminal-semicolon semantics without retrying a regex at every semicolon. */
    static String stripTerminalSemicolons(String sql) {
        String stripped = sql.strip();
        int end = stripped.length();
        while (end > 0 && stripped.charAt(end - 1) == ';') end--;
        return end == stripped.length() ? stripped : stripped.substring(0, end);
    }

    /** Only the fixed terminal MariaDB clause is rewritten, in one backwards scan. */
    static String normalizeSharedLock(String sql) {
        int end = sql.length();
        while (end > 0 && sqlWhitespace(sql.charAt(end - 1))) end--;
        for (String word : new String[] {"MODE", "SHARE", "IN", "LOCK"}) {
            int start = end - word.length();
            if (start < 0) return sql;
            for (int i = 0; i < word.length(); i++) {
                char actual = sql.charAt(start + i);
                if (actual >= 'a' && actual <= 'z') actual -= 'a' - 'A';
                if (actual != word.charAt(i)) return sql;
            }
            end = start;
            while (end > 0 && sqlWhitespace(sql.charAt(end - 1))) end--;
            if (end == start) return sql; // Each word, including LOCK, needs preceding whitespace.
        }
        return sql.substring(0, end) + " FOR SHARE";
    }

    private static boolean sqlWhitespace(char value) {
        // Java Pattern's default \\s is ASCII; Unicode folding would broaden accepted syntax.
        return value == ' '
                || value == '\t'
                || value == '\n'
                || value == '\u000b'
                || value == '\f'
                || value == '\r';
    }

    private Object guardedUnwrap(Object guarded, java.sql.Wrapper delegate, Class<?> type)
            throws SQLException {
        return state == null && !type.isInstance(guarded)
                ? delegate.unwrap(type)
                : safeUnwrap(guarded, type);
    }

    private static Object safeUnwrap(Object proxy, Class<?> type) throws SQLException {
        if (type.isInstance(proxy)) return proxy;
        throw refused("Raw JDBC unwrap is unavailable while the CDS maintenance guard is enabled");
    }

    private Object metadataResult(DatabaseMetaData metadata, Method method, Object[] args)
            throws Throwable {
        Object result = call(metadata, method, args);
        return result instanceof ResultSet rows ? resultSet(rows, null) : result;
    }

    private static SQLException refused(String message) {
        return new SQLException(message, "45000");
    }

    private static Object call(Object target, Method method, Object[] args) throws Throwable {
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException failure) {
            throw failure.getCause();
        }
    }
}
