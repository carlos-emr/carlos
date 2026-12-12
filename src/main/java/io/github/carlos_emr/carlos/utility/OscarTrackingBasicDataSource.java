/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications made by CARLOS Contributors in 2026: enforce CDS maintenance and disclosure compatibility.
 */
package io.github.carlos_emr.carlos.utility;

import java.sql.Array;
import java.sql.Blob;
import java.sql.CallableStatement;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.NClob;
import java.sql.PreparedStatement;
import java.sql.SQLClientInfoException;
import java.sql.SQLException;
import java.sql.SQLWarning;
import java.sql.SQLXML;
import java.sql.Savepoint;
import java.sql.Statement;
import java.sql.Struct;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TimeZone;
import java.util.WeakHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.apache.commons.dbcp2.BasicDataSource;
import org.apache.logging.log4j.Logger;

public class OscarTrackingBasicDataSource extends BasicDataSource {
    private final AtomicReference<io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionState> cdsAdmissionState=new AtomicReference<>();
    private volatile boolean cdsMetadataGuardReady;
    private volatile boolean boundedCdsConnections;

    /** Configure before the first pool borrow: opt-in CDS nodes also bound Flyway/JPA network I/O. */
    public synchronized void setBoundedCdsConnections(boolean enabled) {
        if (getConnectionPool()!=null) throw new IllegalStateException("CDS connection policy requires an uninitialized pool");
        boundedCdsConnections=enabled;
    }

    public synchronized boolean isBoundedCdsConnections() { return boundedCdsConnections; }

    @Override protected org.apache.commons.dbcp2.ConnectionFactory createConnectionFactory() throws SQLException {
        var configured=super.createConnectionFactory();
        return boundedCdsConnections
                ? io.github.carlos_emr.carlos.utility.CdsJdbcConnectionTimeouts.bounded(configured)
                : configured;
    }

    private org.apache.commons.dbcp2.ConnectionFactory controlledConnectionFactory() throws SQLException {
        return io.github.carlos_emr.carlos.utility.CdsJdbcConnectionTimeouts.bounded(super.createConnectionFactory());
    }

    /** New CDS metadata stays lossless before maintenance activation; ordinary SQL is unchanged. */
    public void enableCdsMetadataGuard() {
        if (getNumActive()!=0) throw new IllegalStateException("CDS metadata guard initialization requires a drained connection pool");
        cdsMetadataGuardReady=true;
    }

    /** Installed after the schema boot gate and before the EntityManagerFactory starts. */
    public void installCdsAdmissionState(io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionState state) {
        if (!cdsAdmissionState.compareAndSet(null, java.util.Objects.requireNonNull(state))) throw new IllegalStateException("CDS admission is already initialized");
        if (getNumActive() != 0) throw new IllegalStateException("CDS admission initialization requires a drained connection pool");
    }

    public io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionState getCdsAdmissionState() {
        return cdsAdmissionState.get();
    }

    /** Uses the configured driver/credentials directly, never an abandoned-reclaimable pool lease. */
    public Connection openUnpooledCdsMaintenanceConnection() throws SQLException {
        return verified(controlledConnectionFactory().createConnection());
    }

    /**
     * Ordinary guarded admission for a bounded filesystem operation. Its single physical connection
     * is outside DBCP abandoned reclamation; neither SQL nor maintenance privileges escape to callers.
     */
    public io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionGuard.OrdinaryAdmissionLease acquireOrdinaryAdmissionLease() throws SQLException {
        if (isClosed()) throw new SQLException("Data source closed", "08003");
        return io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionGuard.ordinaryLease(
                verified(controlledConnectionFactory().createConnection()), cdsAdmissionState.get());
    }

    /** Verify the physical session before admission can wrap it or any caller can use it. */
    private Connection cdsAdmission(Connection connection) throws SQLException {
        connection = verified(connection);
        var state = cdsAdmissionState.get();
        if (state!=null) return io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionGuard.wrap(connection, state);
        return cdsMetadataGuardReady
                ? io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionGuard.wrapMetadataOnly(connection)
                : connection;
    }

    private Properties temporalSettings;

    /** The standalone CDS context uses its own incoming properties. */
    public void setTemporalSettings(Properties settings) {
        temporalSettings = settings;
    }

    private Connection verified(Connection connection) throws SQLException {
        if (!io.github.carlos_emr.carlos.temporal.TemporalRehearsal.enabled()) return connection;
        try {
            Properties settings = temporalSettings == null
                    ? io.github.carlos_emr.CarlosProperties.getInstance() : temporalSettings;
            var rehearsal = io.github.carlos_emr.carlos.temporal.TemporalRehearsal.configured();
            rehearsal.verify(connection, settings, false);
            rehearsal.requireVerifiedRun(connection);
            return connection;
        } catch (SQLException | RuntimeException | Error failure) {
            try {
                connection.close();
            } catch (SQLException closeFailure) {
                failure.addSuppressed(closeFailure);
            }
            throw failure;
        }
    }

    private String configuredUrl;
    private Boolean defaultUseInformationSchema;

    public static final int MAX_CONNECTION_WARN_SIZE = 2;
    public static final Logger logger = MiscUtils.getLogger();
    private static final Object DIAGNOSTICS_LOCK = new Object();
    private static final Map<Connection, StackTraceElement[]> acquisitionTraces = new WeakHashMap<>();
    private static final Set<Connection> failedCloseRecoveryLeases =
            Collections.newSetFromMap(new IdentityHashMap<Connection, Boolean>());
    private static final ThreadLocal<OwnerState> connections = new ThreadLocal<>();
    private static final Set<OwnerState> trackedThreadConnectionSets = Collections.synchronizedSet(
            Collections.newSetFromMap(new IdentityHashMap<OwnerState, Boolean>()));

    /** Owns one thread's tracking collection without exposing its synchronization monitor. */
    private static final class OwnerState {
        private final Object monitor = new Object();
        private final HashSet<Connection> ownedConnections = new HashSet<>();

        private int add(Connection connection) {
            synchronized (monitor) {
                ownedConnections.add(connection);
                return ownedConnections.size();
            }
        }

        private void remove(Connection connection) {
            synchronized (monitor) {
                ownedConnections.remove(connection);
            }
        }

        private Set<Connection> drain() {
            synchronized (monitor) {
                Set<Connection> snapshot = new HashSet<>(ownedConnections);
                ownedConnections.clear();
                return snapshot;
            }
        }
    }

    /**
     * Counts tracked JDBC leases across all instances of this data source.
     *
     * @return the current count, including leases detached from request cleanup
     */
    public static int trackedConnectionCount() {
        synchronized (DIAGNOSTICS_LOCK) {
            return acquisitionTraces.size();
        }
    }

    /**
     * Checks diagnostic membership at the time of the call.
     *
     * @param connection the JDBC connection to check
     * @return whether the lease is currently tracked for diagnostics
     */
    public static boolean isConnectionTracked(Connection connection) {
        if (!isPoolWrapper(connection)) {
            return false;
        }
        synchronized (DIAGNOSTICS_LOCK) {
            return acquisitionTraces.containsKey(connection);
        }
    }

    // trackConnection creates this exact type. Keep callers' hashCode/equals outside the lock.
    private static boolean isPoolWrapper(Connection connection) {
        return connection != null && connection.getClass() == TrackingJdbcConnection.class;
    }

    private static Connection trackConnection(Connection c) {
        OwnerState threadConnections = connections.get();
        if (threadConnections == null) {
            threadConnections = new OwnerState();
            connections.set(threadConnections);
            trackedThreadConnectionSets.add(threadConnections);
        }

        c = new TrackingJdbcConnection(c, threadConnections);
        StackTraceElement[] acquisitionTrace = Thread.currentThread().getStackTrace();
        synchronized (DIAGNOSTICS_LOCK) {
            acquisitionTraces.put(c, acquisitionTrace);
        }
        int count = threadConnections.add(c);

        if (count > MAX_CONNECTION_WARN_SIZE) {
            String msg = "Thread is currently using " + count + " separate jdbc connections, it souldn't need more than " + MAX_CONNECTION_WARN_SIZE;
            logger.warn(msg);
            logger.debug(msg, new Exception(msg));
        }

        return (c);
    }

    /**
     * Transfers a tracked lease from request-end cleanup to an asynchronous resource owner.
     * Call before dispatching that work, which must eventually close the connection. The
     * captured original owner is used even when a deadline fires on another thread, and
     * diagnostic/shutdown tracking remains until the connection is actually closed.
     *
     * @param connection lease whose asynchronous owner will perform the final close;
     *                   connections from other data sources are left unchanged
     */
    public static void detachFromRequestCleanup(Connection connection) {
        if (connection instanceof TrackingJdbcConnection tracked && tracked.ownerConnections != null) {
            tracked.ownerConnections.remove(tracked);
        }
    }

    public static void releaseThreadConnections() {
        OwnerState threadConnections = connections.get();
        if (threadConnections != null) {
            closeTrackedConnections(threadConnections, "Error closing jdbc connection.");
            trackedThreadConnectionSets.remove(threadConnections);
        }

        connections.remove();
    }

    private static void closeTrackedConnections(OwnerState threadConnections, String errorMessage) {
        Set<Connection> connectionsToClose = threadConnections.drain();
        // Closing a connection may acquire driver locks or remove it from its owner set.
        // Never hold the owner's private monitor while calling the driver.
        for (Connection c : connectionsToClose) {
            try {
                if (!c.isClosed()) {
                    c.close();
                }
            } catch (SQLException e) {
                logger.error(errorMessage, e);
            }
        }
    }

    /**
     * Releases current-thread JDBC tracking and clears diagnostic references during
     * webapp shutdown to avoid retaining connections or class-loader-owned state.
     */
    static void clearTrackingState() {
        releaseThreadConnections();
        OwnerState[] trackedThreadSets;
        synchronized (trackedThreadConnectionSets) {
            trackedThreadSets = trackedThreadConnectionSets.toArray(new OwnerState[0]);
        }
        for (OwnerState threadConnections : trackedThreadSets) {
            closeTrackedConnections(threadConnections, "Error closing tracked thread jdbc connection during shutdown.");
            trackedThreadConnectionSets.remove(threadConnections);
        }

        Connection[] trackedConnections;
        synchronized (DIAGNOSTICS_LOCK) {
            trackedConnections = acquisitionTraces.keySet().toArray(Connection[]::new);
            acquisitionTraces.clear();
            failedCloseRecoveryLeases.clear();
        }
        for (Connection c : trackedConnections) {
            try {
                if (!c.isClosed()) {
                    c.close();
                }
            } catch (SQLException e) {
                logger.error("Error closing tracked jdbc connection during shutdown.", e);
            }
        }
    }

    public static void logDebugMapToError() {
        String divider = "------------------------------";

        Map<Connection, StackTraceElement[]> connectionMap;
        synchronized (DIAGNOSTICS_LOCK) {
            connectionMap = new HashMap<>(acquisitionTraces);
        }
        for (Map.Entry<Connection, StackTraceElement[]> entry : connectionMap.entrySet()) {
            String key = entry.getKey().hashCode() + ":" + entry.getKey().toString();
            String value = (Arrays.toString(entry.getValue())).replace(",", "\n");
            logger.error(divider + '\n' + key + '\n' + value + '\n' + divider);
        }
    }

    public Connection getConnection() throws SQLException {
        try {
            return trackConnection(cdsAdmission(super.getConnection()));
        } catch (RuntimeException e) {
            logger.error("Error:", e);
            logDebugMapToError();
            throw (e);
        }
    }

    public Connection getConnection(String username, String password) throws SQLException {
        try {
            return trackConnection(cdsAdmission(super.getConnection(username, password)));
        } catch (RuntimeException e) {
            logger.error("Error:", e);
            logDebugMapToError();
            throw (e);
        }
    }

    /**
     * Maps installed MySQL and native MariaDB driver names to the compatibility adapter.
     * Other driver names retain the datasource's normal behavior.
     *
     * @param driverClassName configured JDBC driver class name
     */
    @Override
    public synchronized void setDriverClassName(String driverClassName) {
        super.setDriverClassName(MariaDbJdbcCompatibility.normalizeDriverClassName(driverClassName));
    }

    @Override
    public synchronized void setUrl(String url) {
        configuredUrl = url;
        applyConfiguredUrl();
    }

    /**
     * Optional distribution default. An explicit JDBC URL option or driver
     * connection property retains its normal precedence. Null leaves the
     * driver's own default unchanged, including when a previous default is cleared.
     *
     * @param value nullable default for Connector/J's metadata implementation
     */
    public synchronized void setDefaultUseInformationSchema(Boolean value) {
        defaultUseInformationSchema = value;
        if (configuredUrl != null) {
            applyConfiguredUrl();
        }
    }

    private void applyConfiguredUrl() {
        String url = configuredUrl;
        if (url == null) {
            super.setUrl(null);
            return;
        }
        if (defaultUseInformationSchema != null && !hasExplicitMetadataOption(url)) {
            url += (url.contains("?") ? "&" : "?")
                    + "useInformationSchema=" + defaultUseInformationSchema;
        }
        // Preserve a configured timezone; otherwise keep the historical JVM-local default.
        if (MariaDbJdbcCompatibility.isMariaDbUrl(url) && !hasExplicitTimezone(url)) {
            String safeTimezoneId = TimeZone.getDefault().getID().replaceAll("[^a-zA-Z0-9/_.+-]", "");
            url += (url.contains("?") ? "&" : "?") + "connectionTimeZone="
                    + java.net.URLEncoder.encode(safeTimezoneId, StandardCharsets.UTF_8);
        }
        url = MariaDbJdbcCompatibility.normalizeUrl(url);
        super.setUrl(url);
    }

    private static boolean hasExplicitTimezone(String url) {
        try {
            Properties configured = MariaDbJdbcCompatibility.settings(url, new Properties()).properties();
            return configured.containsKey("connectionTimeZone") || configured.containsKey("timezone");
        } catch (SQLException invalid) {
            // The compatibility boundary emits only fixed reason codes/option
            // names. Preserve those diagnostics instead of discarding the cause.
            throw new IllegalArgumentException(invalid.getMessage());
        }
    }

    // FindSecBugs IMPROPER_UNICODE: ASCII JDBC option-name matching, not an authorization decision.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "Case-insensitive comparison with the fixed ASCII JDBC metadata option name preserves explicit operator settings")
    private static boolean hasExplicitMetadataOption(String url) {
        int query = url.indexOf('?');
        if (query < 0) {
            return false;
        }
        for (String parameter : url.substring(query + 1).split("&")) {
            String name = parameter.split("=", 2)[0];
            if ("useInformationSchema".equalsIgnoreCase(URLDecoder.decode(name, StandardCharsets.UTF_8))) {
                return true;
            }
        }
        return false;
    }

    public static class TrackingJdbcConnection implements Connection {

        private final Connection connection;
        private final OwnerState ownerConnections;

        public TrackingJdbcConnection(Connection connection) {
            this(connection, connections.get());
        }

        private TrackingJdbcConnection(Connection connection, OwnerState ownerConnections) {
            this.connection = connection;
            this.ownerConnections = ownerConnections;
        }

        public void clearWarnings() throws SQLException {
            connection.clearWarnings();
        }

        public void close() throws SQLException {
            try {
                connection.close();
            } catch (SQLException | RuntimeException failure) {
                if (isDelegateClosedAfterFailure(failure)) {
                    untrackAfterClose();
                } else {
                    pinForCloseRecovery();
                }
                throw failure;
            }
            untrackAfterClose();
        }

        private boolean isDelegateClosedAfterFailure(Throwable failure) {
            try {
                return connection.isClosed();
            } catch (SQLException | RuntimeException statusFailure) {
                failure.addSuppressed(statusFailure);
                return false;
            }
        }

        private void pinForCloseRecovery() {
            if (isPoolWrapper(this)) {
                synchronized (DIAGNOSTICS_LOCK) {
                    if (acquisitionTraces.containsKey(this)) {
                        failedCloseRecoveryLeases.add(this);
                    }
                }
            }
        }

        private void untrackAfterClose() {
            if (isPoolWrapper(this)) {
                synchronized (DIAGNOSTICS_LOCK) {
                    acquisitionTraces.remove(this);
                    failedCloseRecoveryLeases.remove(this);
                }
            }

            if (ownerConnections != null) {
                ownerConnections.remove(this);
            }
        }

        public void commit() throws SQLException {
            connection.commit();
        }

        public Array createArrayOf(String typeName, Object[] elements) throws SQLException {
            return connection.createArrayOf(typeName, elements);
        }

        public Blob createBlob() throws SQLException {
            return connection.createBlob();
        }

        public Clob createClob() throws SQLException {
            return connection.createClob();
        }

        public NClob createNClob() throws SQLException {
            return connection.createNClob();
        }

        public SQLXML createSQLXML() throws SQLException {
            return connection.createSQLXML();
        }

        public Statement createStatement() throws SQLException {
            return connection.createStatement();
        }

        public Statement createStatement(int resultSetType, int resultSetConcurrency, int resultSetHoldability) throws SQLException {
            return connection.createStatement(resultSetType, resultSetConcurrency, resultSetHoldability);
        }

        public Statement createStatement(int resultSetType, int resultSetConcurrency) throws SQLException {
            return connection.createStatement(resultSetType, resultSetConcurrency);
        }

        public Struct createStruct(String typeName, Object[] attributes) throws SQLException {
            return connection.createStruct(typeName, attributes);
        }

        public boolean getAutoCommit() throws SQLException {
            return connection.getAutoCommit();
        }

        public String getCatalog() throws SQLException {
            return connection.getCatalog();
        }

        public Properties getClientInfo() throws SQLException {
            return connection.getClientInfo();
        }

        public String getClientInfo(String name) throws SQLException {
            return connection.getClientInfo(name);
        }

        public int getHoldability() throws SQLException {
            return connection.getHoldability();
        }

        public DatabaseMetaData getMetaData() throws SQLException {
            return connection.getMetaData();
        }

        public int getTransactionIsolation() throws SQLException {
            return connection.getTransactionIsolation();
        }

        public Map<String, Class<?>> getTypeMap() throws SQLException {
            return connection.getTypeMap();
        }

        public SQLWarning getWarnings() throws SQLException {
            return connection.getWarnings();
        }

        public boolean isClosed() throws SQLException {
            return connection.isClosed();
        }

        public boolean isReadOnly() throws SQLException {
            return connection.isReadOnly();
        }

        public boolean isValid(int timeout) throws SQLException {
            return connection.isValid(timeout);
        }

        public boolean isWrapperFor(Class<?> iface) throws SQLException {
            return connection.isWrapperFor(iface);
        }

        public String nativeSQL(String sql) throws SQLException {
            return connection.nativeSQL(sql);
        }

        public CallableStatement prepareCall(String sql, int resultSetType, int resultSetConcurrency, int resultSetHoldability) throws SQLException {
            return connection.prepareCall(sql, resultSetType, resultSetConcurrency, resultSetHoldability);
        }

        public CallableStatement prepareCall(String sql, int resultSetType, int resultSetConcurrency) throws SQLException {
            return connection.prepareCall(sql, resultSetType, resultSetConcurrency);
        }

        public CallableStatement prepareCall(String sql) throws SQLException {
            return connection.prepareCall(sql);
        }

        public PreparedStatement prepareStatement(String sql, int resultSetType, int resultSetConcurrency, int resultSetHoldability) throws SQLException {
            return connection.prepareStatement(sql, resultSetType, resultSetConcurrency, resultSetHoldability);
        }

        @Override
        public PreparedStatement prepareStatement(String sql, int resultSetType, int resultSetConcurrency) throws SQLException { // nosemgrep: hibernate-sqli -- JDBC connection wrapper delegates to underlying connection; not the source of SQL construction
            return connection.prepareStatement(sql, resultSetType, resultSetConcurrency); // codeql[java/sql-injection] — JDBC connection pool wrapper; delegates to underlying connection
        }

        public PreparedStatement prepareStatement(String sql, int autoGeneratedKeys) throws SQLException {
            return connection.prepareStatement(sql, autoGeneratedKeys);
        }

        public PreparedStatement prepareStatement(String sql, int[] columnIndexes) throws SQLException {
            return connection.prepareStatement(sql, columnIndexes);
        }

        public PreparedStatement prepareStatement(String sql, String[] columnNames) throws SQLException {
            return connection.prepareStatement(sql, columnNames);
        }

        @Override
        public PreparedStatement prepareStatement(String sql) throws SQLException { // nosemgrep: hibernate-sqli -- JDBC connection wrapper delegates to underlying connection; not the source of SQL construction
            return connection.prepareStatement(sql); // codeql[java/sql-injection] — JDBC connection pool wrapper; delegates to underlying connection
        }

        public void releaseSavepoint(Savepoint savepoint) throws SQLException {
            connection.releaseSavepoint(savepoint);
        }

        public void rollback() throws SQLException {
            connection.rollback();
        }

        public void rollback(Savepoint savepoint) throws SQLException {
            connection.rollback(savepoint);
        }

        public void setAutoCommit(boolean autoCommit) throws SQLException {
            connection.setAutoCommit(autoCommit);
        }

        public void setCatalog(String catalog) throws SQLException {
            connection.setCatalog(catalog);
        }

        public void setClientInfo(Properties properties) throws SQLClientInfoException {
            connection.setClientInfo(properties);
        }

        public void setClientInfo(String name, String value) throws SQLClientInfoException {
            connection.setClientInfo(name, value);
        }

        public void setHoldability(int holdability) throws SQLException {
            connection.setHoldability(holdability);
        }

        public void setReadOnly(boolean readOnly) throws SQLException {
            connection.setReadOnly(readOnly);
        }

        public Savepoint setSavepoint() throws SQLException {
            return connection.setSavepoint();
        }

        public Savepoint setSavepoint(String name) throws SQLException {
            return connection.setSavepoint(name);
        }

        public void setTransactionIsolation(int level) throws SQLException {
            connection.setTransactionIsolation(level);
        }

        public void setTypeMap(Map<String, Class<?>> map) throws SQLException {
            connection.setTypeMap(map);
        }

        public <T> T unwrap(Class<T> iface) throws SQLException {
            return connection.unwrap(iface);
        }

        public int getNetworkTimeout() throws SQLException {
            return connection.getNetworkTimeout();
        }

        public void setNetworkTimeout(Executor executor, int milliseconds) throws SQLException {
            connection.setNetworkTimeout(executor, milliseconds);
        }

        public void abort(Executor executor) throws SQLException {
            connection.abort(executor);
        }

        public String getSchema() throws SQLException {
            return connection.getSchema();
        }

        public void setSchema(String schema) throws SQLException {
            connection.setSchema(schema);
        }
    }
}
