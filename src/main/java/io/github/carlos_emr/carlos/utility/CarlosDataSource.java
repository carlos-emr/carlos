/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * Modifications made by CARLOS Contributors in 2026: enforce CDS maintenance and disclosure compatibility;
 * back connection pooling directly with HikariCP; decouple from Apache Commons DBCP2 and rename to CarlosDataSource.
 */
package io.github.carlos_emr.carlos.utility;

import com.zaxxer.hikari.HikariDataSource;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.io.PrintWriter;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.Array;
import java.sql.Blob;
import java.sql.CallableStatement;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.Driver;
import java.sql.DriverManager;
import java.sql.NClob;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLClientInfoException;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.SQLWarning;
import java.sql.SQLXML;
import java.sql.Savepoint;
import java.sql.Statement;
import java.sql.Struct;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.TimeZone;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import javax.sql.DataSource;
import org.apache.logging.log4j.Logger;

/**
 * CARLOS EMR JDBC {@link DataSource} backed directly by {@link HikariDataSource}.
 *
 * <p>Provides per-request connection lease tracking, MariaDB URL/driver compatibility
 * normalization, report-abort socket eviction, and CDS JDBC admission and bounded-timeout
 * controls without requiring Apache Commons DBCP2.</p>
 *
 * @since 2005-01-01
 */
public class CarlosDataSource implements DataSource, AutoCloseable {
    private static final StackTraceElement[] EMPTY_STACK_TRACE = new StackTraceElement[0];

    private final AtomicReference<io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionState> cdsAdmissionState = new AtomicReference<>();
    private volatile boolean cdsMetadataGuardReady;
    private volatile boolean boundedCdsConnections;
    private final AtomicReference<HikariDataSource> hikariDataSource = new AtomicReference<>();
    private volatile boolean closed;

    // Driver & connection configuration
    private Driver driver;
    private String driverClassName;
    private String configuredUrl;
    private String url;
    private Boolean defaultUseInformationSchema;
    private String username;
    private String password;
    // Retained under this exact field name for driver-property precedence inspection tests.
    private final Properties connectionProperties = new Properties();
    private List<String> connectionInitSqls = List.of();
    private Boolean defaultAutoCommit;
    private int defaultTransactionIsolation = -1;

    // Pool sizing & HikariCP lifecycle tuning
    private int maxTotal = CarlosHikariPoolBridge.DEFAULT_MAX_POOL_SIZE;
    private int minIdle;
    private long maxWaitMillis = CarlosHikariPoolBridge.DEFAULT_CONNECTION_TIMEOUT_MS;
    private long maxLifetimeMillis = CarlosHikariPoolBridge.DEFAULT_MAX_LIFETIME_MS;
    private long keepaliveTimeMillis = CarlosHikariPoolBridge.DEFAULT_KEEPALIVE_TIME_MS;
    private long leakDetectionThresholdMillis;
    private volatile boolean captureAcquisitionTraces = true;

    // CARLOS lease policy. Hikari leak detection alone only reports long checkouts.
    private volatile int validationSeconds = 5;
    private volatile boolean testOnBorrow;
    private volatile boolean removeAbandonedOnBorrow;
    private volatile boolean removeAbandonedOnMaintenance;
    private volatile Duration removeAbandonedTimeout = Duration.ofSeconds(300);
    private volatile boolean logAbandoned;
    private final Set<TrackingJdbcConnection> reclaimable = ConcurrentHashMap.newKeySet();
    private ScheduledExecutorService maintenance;

    // Standard DataSource metadata
    private final AtomicReference<PrintWriter> logWriter = new AtomicReference<>();
    private volatile int loginTimeout;

    /** Configure before the first pool borrow: opt-in CDS nodes also bound Flyway/JPA network I/O. */
    public synchronized void setBoundedCdsConnections(boolean enabled) {
        if (hikariDataSource.get() != null) {
            throw new IllegalStateException("CDS connection policy requires an uninitialized pool");
        }
        boundedCdsConnections = enabled;
    }

    public synchronized boolean isBoundedCdsConnections() {
        return boundedCdsConnections;
    }

    /**
     * Returns whether the backing HikariCP pool has been lazily initialized.
     *
     * @return {@code true} if the underlying pool has been created
     */
    public boolean isPoolInitialized() {
        return hikariDataSource.get() != null;
    }

    public synchronized Driver getDriver() {
        return driver;
    }

    public synchronized void setDriver(Driver driver) {
        this.driver = driver;
    }

    public synchronized String getDriverClassName() {
        return driverClassName;
    }

    /**
     * Maps installed MySQL and native MariaDB driver names to the compatibility adapter.
     * Other driver names retain the datasource's normal behavior.
     *
     * @param driverClassName configured JDBC driver class name
     */
    public synchronized void setDriverClassName(String driverClassName) {
        this.driverClassName = MariaDbJdbcCompatibility.normalizeDriverClassName(driverClassName);
    }

    public synchronized String getUrl() {
        return url;
    }

    public synchronized void setUrl(String url) {
        configuredUrl = url;
        applyConfiguredUrl();
    }

    public synchronized String getUsername() {
        return username;
    }

    public synchronized void setUsername(String username) {
        this.username = username;
    }

    public synchronized String getPassword() {
        return password;
    }

    public synchronized void setPassword(String password) {
        this.password = password;
    }

    public synchronized void addConnectionProperty(String name, String value) {
        if (name == null) {
            return;
        }
        if (value == null) {
            connectionProperties.remove(name);
        } else {
            connectionProperties.setProperty(name, value);
        }
    }

    /**
     * Sets semicolon-delimited {@code key=value} JDBC driver connection properties.
     *
     * @param connectionProperties semicolon-delimited property string
     */
    public synchronized void setConnectionProperties(String connectionProperties) {
        this.connectionProperties.clear();
        if (connectionProperties == null || connectionProperties.isBlank()) {
            return;
        }
        for (String entry : connectionProperties.split(";")) {
            String trimmed = entry.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            int eq = trimmed.indexOf('=');
            if (eq > 0) {
                String key = trimmed.substring(0, eq).trim();
                String val = trimmed.substring(eq + 1).trim();
                this.connectionProperties.setProperty(key, val);
            }
        }
    }

    public synchronized List<String> getConnectionInitSqls() {
        return connectionInitSqls;
    }

    public synchronized void setConnectionInitSqls(Collection<String> sqls) {
        connectionInitSqls = sqls == null ? List.of() : sqls.stream()
                .filter(Objects::nonNull).map(String::trim).filter(sql -> !sql.isEmpty()).toList();
    }

    public synchronized Boolean getDefaultAutoCommit() {
        return defaultAutoCommit;
    }

    public synchronized void setDefaultAutoCommit(Boolean defaultAutoCommit) {
        this.defaultAutoCommit = defaultAutoCommit;
    }

    public synchronized int getDefaultTransactionIsolation() {
        return defaultTransactionIsolation;
    }

    public synchronized void setDefaultTransactionIsolation(int defaultTransactionIsolation) {
        this.defaultTransactionIsolation = defaultTransactionIsolation;
    }

    public synchronized int getMaxTotal() {
        return maxTotal;
    }

    public synchronized void setMaxTotal(int maxTotal) {
        if (maxTotal < 1) throw new IllegalArgumentException("Maximum pool size must be positive");
        HikariDataSource pool = hikariDataSource.get();
        if (pool != null) pool.getHikariConfigMXBean().setMaximumPoolSize(maxTotal);
        this.maxTotal = maxTotal;
    }

    public synchronized int getMinIdle() {
        return minIdle;
    }

    public synchronized void setMinIdle(int minIdle) {
        this.minIdle = minIdle;
    }

    public synchronized long getMaxWaitMillis() {
        return maxWaitMillis;
    }

    public synchronized Duration getMaxWaitDuration() {
        return Duration.ofMillis(maxWaitMillis);
    }

    public synchronized void setMaxWaitMillis(long maxWaitMillis) {
        HikariDataSource pool = hikariDataSource.get();
        if (pool != null) pool.getHikariConfigMXBean().setConnectionTimeout(
                maxWaitMillis > 0 ? Math.max(250L, maxWaitMillis) : CarlosHikariPoolBridge.DEFAULT_CONNECTION_TIMEOUT_MS);
        this.maxWaitMillis = maxWaitMillis;
    }

    public synchronized void setMaxWait(Duration maxWaitDuration) {
        setMaxWaitMillis(maxWaitDuration == null ? -1L : maxWaitDuration.toMillis());
    }

    /**
     * Sets HikariCP's maximum connection lifetime in milliseconds (default 540,000 ms, safely
     * below CARLOS's MariaDB {@code wait_timeout = 600} seconds).
     *
     * @param maxLifetimeMillis lifetime in milliseconds, or 0 to disable
     */
    public synchronized void setMaxLifetimeMillis(long maxLifetimeMillis) {
        this.maxLifetimeMillis = maxLifetimeMillis;
    }

    public synchronized long getMaxLifetimeMillis() {
        return maxLifetimeMillis;
    }

    /**
     * Sets HikariCP's background keepalive interval in milliseconds (default 120,000 ms).
     *
     * @param keepaliveTimeMillis keepalive interval in milliseconds, or 0 to disable
     */
    public synchronized void setKeepaliveTimeMillis(long keepaliveTimeMillis) {
        this.keepaliveTimeMillis = keepaliveTimeMillis;
    }

    public synchronized long getKeepaliveTimeMillis() {
        return keepaliveTimeMillis;
    }

    /**
     * Sets HikariCP's leak detection threshold in milliseconds (0 disables).
     *
     * @param leakDetectionThresholdMillis threshold in milliseconds before logging a leak warning
     */
    public synchronized void setLeakDetectionThresholdMillis(long leakDetectionThresholdMillis) {
        this.leakDetectionThresholdMillis = leakDetectionThresholdMillis;
    }

    public synchronized long getLeakDetectionThresholdMillis() {
        return leakDetectionThresholdMillis;
    }

    /**
     * Controls whether {@link #getConnection()} captures {@link Thread#getStackTrace()} on every
     * checkout for {@link #logDebugMapToError()}. Disable in production (default in
     * {@code spring_jpa.xml}) to avoid a stack walk on every connection borrow while relying on
     * HikariCP's {@code leakDetectionThreshold}.
     *
     * @param captureAcquisitionTraces {@code true} to record stack traces on each checkout
     */
    public void setCaptureAcquisitionTraces(boolean captureAcquisitionTraces) {
        this.captureAcquisitionTraces = captureAcquisitionTraces;
    }

    public boolean isCaptureAcquisitionTraces() {
        return captureAcquisitionTraces;
    }

    public void setValidationQueryTimeout(Duration duration) {
        if (duration.toSeconds() <= 0) throw new IllegalArgumentException("Validation timeout must be positive");
        validationSeconds = Math.toIntExact(duration.toSeconds());
    }

    public void setTestOnBorrow(boolean enabled) {
        testOnBorrow = enabled;
    }

    public synchronized boolean getRemoveAbandonedOnBorrow() {
        return removeAbandonedOnBorrow;
    }

    public synchronized void setRemoveAbandonedOnBorrow(boolean removeAbandonedOnBorrow) {
        this.removeAbandonedOnBorrow = removeAbandonedOnBorrow;
    }

    public synchronized boolean getRemoveAbandonedOnMaintenance() {
        return removeAbandonedOnMaintenance;
    }

    public synchronized void setRemoveAbandonedOnMaintenance(boolean removeAbandonedOnMaintenance) {
        this.removeAbandonedOnMaintenance = removeAbandonedOnMaintenance;
    }

    public synchronized Duration getRemoveAbandonedTimeoutDuration() {
        return removeAbandonedTimeout;
    }

    public synchronized void setRemoveAbandonedTimeout(int removeAbandonedTimeoutSeconds) {
        setRemoveAbandonedTimeout(Duration.ofSeconds(removeAbandonedTimeoutSeconds));
    }

    public synchronized void setRemoveAbandonedTimeout(Duration removeAbandonedTimeout) {
        if (removeAbandonedTimeout.isZero() || removeAbandonedTimeout.isNegative()) {
            throw new IllegalArgumentException("Abandoned connection timeout must be positive");
        }
        this.removeAbandonedTimeout = removeAbandonedTimeout;
    }

    public synchronized boolean getLogAbandoned() {
        return logAbandoned;
    }

    public synchronized void setLogAbandoned(boolean logAbandoned) {
        this.logAbandoned = logAbandoned;
    }

    protected DataSource createDataSource() throws SQLException {
        if (closed) {
            throw new SQLException("Data source is closed");
        }
        HikariDataSource existing = hikariDataSource.get();
        if (existing != null) {
            return existing;
        }
        synchronized (this) {
            if (closed) {
                throw new SQLException("Data source is closed");
            }
            existing = hikariDataSource.get();
            if (existing != null) {
                return existing;
            }
            CarlosConnectionFactory connectionFactory = createConnectionFactory();
            Boolean autoCommit = getDefaultAutoCommit();
            CarlosHikariPoolBridge.PoolSettings settings = new CarlosHikariPoolBridge.PoolSettings(
                    getMaxTotal(),
                    minIdle,
                    maxWaitMillis,
                    maxLifetimeMillis,
                    keepaliveTimeMillis,
                    leakDetectionThresholdMillis,
                    autoCommit == null || autoCommit,
                    getDefaultTransactionIsolation(),
                    connectionInitSqls);
            HikariDataSource created = CarlosHikariPoolBridge.createPool(connectionFactory, settings);
            if (removeAbandonedOnMaintenance) {
                maintenance = Executors.newSingleThreadScheduledExecutor(
                        Thread.ofPlatform().daemon().name(created.getPoolName() + "-lease-check").factory());
                long interval = Math.clamp(removeAbandonedTimeout.toMillis(), 1000L, 30_000L);
                maintenance.scheduleWithFixedDelay(this::reclaimIdleLeases, interval, interval, TimeUnit.MILLISECONDS);
            }
            hikariDataSource.set(created);
            return created;
        }
    }

    public int getNumActive() {
        return CarlosHikariPoolBridge.activeConnections(hikariDataSource.get());
    }

    public int getNumIdle() {
        return CarlosHikariPoolBridge.idleConnections(hikariDataSource.get());
    }

    /**
     * Returns the number of threads currently awaiting a connection from the pool.
     *
     * @return waiter count, or 0 if the pool is uninitialized or closed
     */
    public int getNumWaiters() {
        return CarlosHikariPoolBridge.threadsAwaitingConnection(hikariDataSource.get());
    }

    public synchronized boolean isClosed() {
        HikariDataSource pool = hikariDataSource.get();
        return closed || (pool != null && pool.isClosed());
    }

    @Override
    public synchronized void close() throws SQLException {
        closed = true;
        if (maintenance != null) maintenance.shutdownNow();
        reclaimable.clear();
        HikariDataSource pool = hikariDataSource.getAndSet(null);
        if (pool != null && !pool.isClosed()) {
            pool.close();
        }
    }

    /**
     * Evicts a checked-out connection from the underlying HikariCP pool so it will never be
     * returned to subsequent callers (for example after advisory-lock or rollback failures).
     *
     * @param connection the checked-out connection to evict
     * @throws IllegalStateException if the connection pool is not currently open, or if the
     *                               connection does not belong to this HikariCP pool
     */
    public void invalidateConnection(Connection connection) throws IllegalStateException {
        if (!(connection instanceof TrackingJdbcConnection tracked) || tracked.ownerPool != this) {
            throw new IllegalStateException("Connection does not belong to this pool");
        }
        tracked.evict();
    }

    private void reclaimIdleLeases() {
        long timeout = removeAbandonedTimeout.toNanos();
        for (TrackingJdbcConnection tracked : reclaimable) {
            try {
                if (tracked.retireIfIdle(timeout) && logAbandoned) {
                    logger.warn("Retired an abandoned JDBC connection after {} seconds of inactivity",
                            TimeUnit.NANOSECONDS.toSeconds(timeout));
                }
            } catch (RuntimeException failure) {
                if (!closed) logger.error("Failed to retire an abandoned JDBC connection", failure);
            }
        }
    }

    protected synchronized CarlosConnectionFactory createConnectionFactory() throws SQLException {
        CarlosConnectionFactory configured = baseConnectionFactory();
        return boundedCdsConnections
                ? CdsJdbcConnectionTimeouts.bounded(configured)
                : configured;
    }

    private synchronized CarlosConnectionFactory controlledConnectionFactory() throws SQLException {
        return CdsJdbcConnectionTimeouts.bounded(baseConnectionFactory());
    }

    private CarlosConnectionFactory baseConnectionFactory() throws SQLException {
        Driver resolvedDriver = resolveDriver();
        Properties props = new Properties();
        for (String name : connectionProperties.stringPropertyNames()) {
            props.setProperty(name, connectionProperties.getProperty(name));
        }
        if (username != null) {
            props.setProperty("user", username);
        }
        if (password != null) {
            props.setProperty("password", password);
        }
        return new CarlosDriverConnectionFactory(resolvedDriver, url, props);
    }

    private Driver resolveDriver() throws SQLException {
        if (driver != null) {
            return driver;
        }
        if (url == null || url.isBlank()) throw new SQLException("JDBC URL is not configured");
        boolean implicit = driverClassName == null || driverClassName.isBlank();
        if (MariaDbCompatibilityDriver.class.getName().equals(driverClassName)
                || (implicit && MariaDbJdbcCompatibility.isMariaDbUrl(url))) {
            return new MariaDbCompatibilityDriver();
        }
        // JDBC 4 drivers register via the service provider mechanism.
        if (implicit) return DriverManager.getDriver(url);
        for (Driver registered : DriverManager.drivers().toList()) {
            if (registered.getClass().getName().equals(driverClassName) && registered.acceptsURL(url)) {
                return registered;
            }
        }
        throw new SQLException("No registered JDBC driver matches the configured class and URL");
    }

    /** New CDS metadata stays lossless before maintenance activation; ordinary SQL is unchanged. */
    public void enableCdsMetadataGuard() {
        if (getNumActive() != 0) {
            throw new IllegalStateException("CDS metadata guard initialization requires a drained connection pool");
        }
        cdsMetadataGuardReady = true;
    }

    /** Installed after the schema boot gate and before the EntityManagerFactory starts. */
    public void installCdsAdmissionState(io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionState state) {
        if (!cdsAdmissionState.compareAndSet(null, Objects.requireNonNull(state))) {
            throw new IllegalStateException("CDS admission is already initialized");
        }
        if (getNumActive() != 0) {
            throw new IllegalStateException("CDS admission initialization requires a drained connection pool");
        }
    }

    public io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionState getCdsAdmissionState() {
        return cdsAdmissionState.get();
    }

    /** Uses the configured driver/credentials directly, never an abandoned-reclaimable pool lease. */
    public Connection openUnpooledCdsMaintenanceConnection() throws SQLException {
        return controlledConnectionFactory().createConnection();
    }

    /**
     * Ordinary guarded admission for a bounded filesystem operation. Its single physical connection
     * is outside pooled reclamation; neither SQL nor maintenance privileges escape to callers.
     */
    public io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionGuard.OrdinaryAdmissionLease acquireOrdinaryAdmissionLease() throws SQLException {
        if (isClosed()) {
            throw new SQLException("Data source closed", "08003");
        }
        return io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionGuard.ordinaryLease(
                controlledConnectionFactory().createConnection(), cdsAdmissionState.get());
    }

    private Connection cdsAdmission(Connection connection) {
        var state = cdsAdmissionState.get();
        if (state != null) {
            return io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionGuard.wrap(connection, state);
        }
        return cdsMetadataGuardReady
                ? io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionGuard.wrapMetadataOnly(connection)
                : connection;
    }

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
        return trackConnection(c, c, null, true);
    }

    private static Connection trackConnection(
            Connection c, Connection pooledConnection, CarlosDataSource ownerPool, boolean captureTrace) {
        OwnerState threadConnections = connections.get();
        if (threadConnections == null) {
            threadConnections = new OwnerState();
            connections.set(threadConnections);
            trackedThreadConnectionSets.add(threadConnections);
        }

        TrackingJdbcConnection tracked = new TrackingJdbcConnection(c, pooledConnection, ownerPool, threadConnections);
        c = tracked;
        StackTraceElement[] acquisitionTrace = captureTrace
                ? Thread.currentThread().getStackTrace()
                : EMPTY_STACK_TRACE;
        synchronized (DIAGNOSTICS_LOCK) {
            acquisitionTraces.put(c, acquisitionTrace);
        }
        int count = threadConnections.add(c);
        if (tracked.activity != null) ownerPool.reclaimable.add(tracked);

        if (count > MAX_CONNECTION_WARN_SIZE) {
            String msg = "Thread is currently using " + count + " separate jdbc connections, it souldn't need more than " + MAX_CONNECTION_WARN_SIZE;
            logger.warn(msg);
            logger.debug(msg, new Exception(msg));
        }

        return c;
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
            tracked.detach();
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

    @Override
    public Connection getConnection() throws SQLException {
        DataSource source = createDataSource();
        HikariDataSource pool = hikariDataSource.get();
        if (removeAbandonedOnBorrow && pool != null && getNumActive() > pool.getMaximumPoolSize() - 3) {
            reclaimIdleLeases();
        }
        Connection pooled = checkout(source);
        try {
            return trackConnection(cdsAdmission(pooled), pooled, this, captureAcquisitionTraces);
        } catch (RuntimeException | Error failure) {
            try {
                pooled.close();
            } catch (SQLException | RuntimeException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    // Hikari skips the liveness check on recently returned connections. Retry only before
    // exposing a lease to the caller, never after a statement or transaction has begun.
    private Connection checkout(DataSource source) throws SQLException {
        if (!testOnBorrow) return source.getConnection();
        SQLException failure = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            Connection candidate = source.getConnection();
            try {
                if (candidate.isValid(validationSeconds)) return candidate;
                failure = new SQLException("JDBC connection failed checkout validation", "08006");
            } catch (SQLException invalid) {
                failure = invalid;
            } catch (RuntimeException invalid) {
                failure = new SQLException("JDBC checkout validation failed", "08006", invalid);
            }
            HikariDataSource pool = hikariDataSource.get();
            if (pool == null || pool.isClosed()) throw failure;
            pool.evictConnection(candidate);
        }
        throw failure;
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        throw new SQLFeatureNotSupportedException("Per-call credentials are not supported by CarlosDataSource");
    }

    @Override
    public PrintWriter getLogWriter() {
        return logWriter.get();
    }

    @Override
    public void setLogWriter(PrintWriter out) {
        this.logWriter.set(out);
    }

    @Override
    public void setLoginTimeout(int seconds) {
        this.loginTimeout = seconds;
    }

    @Override
    public int getLoginTimeout() {
        return loginTimeout;
    }

    @Override
    public java.util.logging.Logger getParentLogger() throws SQLFeatureNotSupportedException {
        throw new SQLFeatureNotSupportedException("java.util.logging is not used");
    }

    @Override
    public <T> T unwrap(Class<T> iface) throws SQLException {
        if (iface.isInstance(this)) {
            return iface.cast(this);
        }
        HikariDataSource pool = hikariDataSource.get();
        if (pool != null && iface.isInstance(pool)) {
            return iface.cast(pool);
        }
        throw new SQLException("Not a wrapper for " + iface.getName());
    }

    @Override
    public boolean isWrapperFor(Class<?> iface) {
        if (iface.isInstance(this)) {
            return true;
        }
        HikariDataSource pool = hikariDataSource.get();
        return pool != null && iface.isInstance(pool);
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
        String resolvedUrl = configuredUrl;
        if (resolvedUrl == null) {
            this.url = null;
            return;
        }
        if (defaultUseInformationSchema != null && !hasExplicitMetadataOption(resolvedUrl)) {
            resolvedUrl += (resolvedUrl.contains("?") ? "&" : "?")
                    + "useInformationSchema=" + defaultUseInformationSchema;
        }
        // Preserve a configured timezone; otherwise keep the historical JVM-local default.
        if (MariaDbJdbcCompatibility.isMariaDbUrl(resolvedUrl) && !hasExplicitTimezone(resolvedUrl)) {
            String safeTimezoneId = TimeZone.getDefault().getID().replaceAll("[^a-zA-Z0-9/_.+-]", "");
            resolvedUrl += (resolvedUrl.contains("?") ? "&" : "?") + "connectionTimeZone="
                    + URLEncoder.encode(safeTimezoneId, StandardCharsets.UTF_8);
        }
        this.url = MariaDbJdbcCompatibility.normalizeUrl(resolvedUrl);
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

    /**
     * Only pools with abandoned-lease recovery need this monitor. A query or streaming
     * fetch may take longer than the idle limit. Count calls across the driver boundary
     * without holding a lock during I/O, and measure idle time from completion.
     */
    private static final class LeaseActivity {
        private long lastUsed = System.nanoTime();
        private int inFlight;
        private boolean retired;

        synchronized boolean claimIfIdle(long timeout) {
            if (retired || inFlight != 0 || System.nanoTime() - lastUsed < timeout) return false;
            retired = true;
            return true;
        }

        synchronized void retire() {
            retired = true;
        }

        private synchronized boolean enter() {
            if (retired) return false;
            inFlight++;
            return true;
        }

        private synchronized void leave() {
            lastUsed = System.nanoTime();
            inFlight--;
        }

        private <T> T watch(T target, Class<T> type, Object parent) {
            return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                    (proxy, method, args) -> invoke(target, proxy, parent, method, args)));
        }

        private Object invoke(Object target, Object proxy, Object parent, Method method, Object[] args) throws Throwable {
            String name = method.getName();
            if (method.getDeclaringClass() == Object.class) {
                return switch (name) {
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> "Tracked " + target.getClass().getSimpleName();
                };
            }
            if (!enter()) {
                if (name.equals("close")) return null;
                if (name.equals("isClosed")) return true;
                throw new SQLException("JDBC lease retired", "08003");
            }
            try {
                // Keep JDBC back-references on the same lease, including statement.getConnection().
                if (name.equals("getConnection") && parent instanceof Connection) return parent;
                if (name.equals("getStatement") && parent instanceof Statement) return parent;
                if (name.equals("unwrap")) {
                    Class<?> requested = (Class<?>) args[0];
                    if (target instanceof Connection && requested.isInstance(parent)) return parent;
                    if (requested.isInstance(proxy)) return proxy;
                }
                Object result = method.invoke(target, args);
                if (name.equals("unwrap")) return result;
                if (result instanceof CallableStatement call) return watch(call, CallableStatement.class, parent);
                if (result instanceof PreparedStatement prepared) return watch(prepared, PreparedStatement.class, parent);
                if (result instanceof Statement statement) return watch(statement, Statement.class, parent);
                if (result instanceof DatabaseMetaData metadata) return watch(metadata, DatabaseMetaData.class, parent);
                if (result instanceof ResultSet rows) return watch(rows, ResultSet.class, proxy);
                return result;
            } catch (InvocationTargetException wrapped) {
                throw wrapped.getCause();
            } finally {
                leave();
            }
        }
    }

    public static class TrackingJdbcConnection implements Connection {

        private static final Connection RETIRED = (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(), new Class<?>[]{Connection.class}, (proxy, method, args) -> {
                    return switch (method.getName()) {
                        case "isClosed" -> true;
                        case "isValid", "isWrapperFor" -> false;
                        case "close", "abort" -> null;
                        case "setClientInfo" -> throw new SQLClientInfoException();
                        default -> throw new SQLException("JDBC connection is closed", "08003");
                    };
                });

        // Lifecycle transitions remain exclusive, but a scan must never queue behind driver I/O.
        private final ReentrantLock lifecycle = new ReentrantLock();
        private volatile Connection connection;
        private final LeaseActivity activity;
        private boolean detached;
        private final Connection pooledConnection;
        private final CarlosDataSource ownerPool;
        private final OwnerState ownerConnections;
        private volatile boolean aborted;

        public TrackingJdbcConnection(Connection connection) {
            this(connection, connection, null, connections.get());
        }

        private TrackingJdbcConnection(
                Connection connection,
                Connection pooledConnection,
                CarlosDataSource ownerPool,
                OwnerState ownerConnections) {
            activity = ownerPool != null && (ownerPool.removeAbandonedOnBorrow || ownerPool.removeAbandonedOnMaintenance)
                    ? new LeaseActivity() : null;
            this.connection = activity == null ? connection : activity.watch(connection, Connection.class, this);
            this.pooledConnection = pooledConnection;
            this.ownerPool = ownerPool;
            this.ownerConnections = ownerConnections;
        }

        public void clearWarnings() throws SQLException {
            connection.clearWarnings();
        }

        private void detach() {
            lifecycle.lock();
            try {
                detached = true;
                if (ownerPool != null) ownerPool.reclaimable.remove(this);
            } finally {
                lifecycle.unlock();
            }
        }

        private boolean retireIfIdle(long timeout) {
            if (!lifecycle.tryLock()) return false;
            try {
                if (detached || aborted || connection == RETIRED || !activity.claimIfIdle(timeout)) return false;
                evict();
                return true;
            } finally {
                lifecycle.unlock();
            }
        }

        // Hikari clears the pool entry on eviction. Closing its proxy afterwards
        // can try to reset dirty session fields on a missing physical connection.
        private void evict() {
            lifecycle.lock();
            try {
                if (connection == RETIRED) throw new IllegalStateException("Lease is already closed");
                HikariDataSource pool = ownerPool.hikariDataSource.get();
                if (pool == null || pool.isClosed()) throw new IllegalStateException("Connection pool is not open");
                if (!(pooledConnection instanceof com.zaxxer.hikari.pool.ProxyConnection)) {
                    throw new IllegalStateException("Connection is not an active HikariCP pooled connection");
                }
                pool.evictConnection(pooledConnection);
                untrackAfterClose();
            } finally {
                lifecycle.unlock();
            }
        }

        public void close() throws SQLException {
            lifecycle.lock();
            try {
                if (connection == RETIRED) return;
                if (aborted && ownerPool != null && !ownerPool.closed) {
                    evict();
                    return;
                }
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
            } finally {
                lifecycle.unlock();
            }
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
            if (ownerPool != null) {
                if (activity != null) activity.retire();
                connection = RETIRED;
                ownerPool.reclaimable.remove(this);
            }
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
            lifecycle.lock();
            try {
                if (connection == RETIRED) return;
                aborted = true;
                connection.abort(executor);
            } finally {
                lifecycle.unlock();
            }
        }

        public String getSchema() throws SQLException {
            return connection.getSchema();
        }

        public void setSchema(String schema) throws SQLException {
            connection.setSchema(schema);
        }
    }
}
