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
import io.github.carlos_emr.carlos.demographic.cds.jdbc.CdsBinaryReads;
import java.io.PrintWriter;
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
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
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
    private static final String SQL_STATE_CONNECTION_FAILURE = "08006";

    private final AtomicReference<io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionState> cdsAdmissionState = new AtomicReference<>();
    private volatile boolean cdsMetadataGuardReady;
    private volatile boolean boundedCdsConnections;
    private final AtomicReference<HikariDataSource> hikariDataSource = new AtomicReference<>();
    private volatile boolean closed;

    // Driver & connection configuration (immutable once the backing pool is initialized)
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

    private void requireUninitialized(String setting) {
        if (hikariDataSource.get() != null) {
            throw new IllegalStateException(setting + " requires an uninitialized pool");
        }
    }

    /** Configure before the first pool borrow: opt-in CDS nodes also bound Flyway/JPA network I/O. */
    public synchronized void setBoundedCdsConnections(boolean enabled) {
        requireUninitialized("CDS connection policy");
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
        requireUninitialized("Driver configuration");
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
        requireUninitialized("Driver class configuration");
        this.driverClassName = MariaDbJdbcCompatibility.normalizeDriverClassName(driverClassName);
    }

    public synchronized String getUrl() {
        return url;
    }

    public synchronized void setUrl(String url) {
        requireUninitialized("JDBC URL configuration");
        configuredUrl = url;
        applyConfiguredUrl();
    }

    public synchronized String getUsername() {
        return username;
    }

    public synchronized void setUsername(String username) {
        requireUninitialized("Database credentials");
        this.username = username;
    }

    public synchronized String getPassword() {
        return password;
    }

    public synchronized void setPassword(String password) {
        requireUninitialized("Database credentials");
        this.password = password;
    }

    public synchronized void addConnectionProperty(String name, String value) {
        requireUninitialized("Connection properties");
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
        requireUninitialized("Connection properties");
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
        requireUninitialized("Connection init SQLs");
        connectionInitSqls = sqls == null ? List.of() : sqls.stream()
                .filter(Objects::nonNull).map(String::trim).filter(sql -> !sql.isEmpty()).toList();
    }

    public synchronized Boolean getDefaultAutoCommit() {
        return defaultAutoCommit;
    }

    public synchronized void setDefaultAutoCommit(Boolean defaultAutoCommit) {
        requireUninitialized("Default auto-commit");
        this.defaultAutoCommit = defaultAutoCommit;
    }

    public synchronized int getDefaultTransactionIsolation() {
        return defaultTransactionIsolation;
    }

    public synchronized void setDefaultTransactionIsolation(int defaultTransactionIsolation) {
        requireUninitialized("Default transaction isolation");
        this.defaultTransactionIsolation = defaultTransactionIsolation;
    }

    public synchronized int getMaxTotal() {
        return maxTotal;
    }

    public synchronized void setMaxTotal(int maxTotal) {
        if (maxTotal < 1) {
            throw new IllegalArgumentException("Maximum pool size must be positive");
        }
        CarlosHikariPoolBridge.updateMaxPoolSize(hikariDataSource.get(), maxTotal);
        this.maxTotal = maxTotal;
    }

    public synchronized int getMinIdle() {
        return minIdle;
    }

    public synchronized void setMinIdle(int minIdle) {
        CarlosHikariPoolBridge.updateMinIdle(hikariDataSource.get(), minIdle, maxTotal);
        this.minIdle = minIdle;
    }

    public synchronized long getMaxWaitMillis() {
        return maxWaitMillis;
    }

    public synchronized Duration getMaxWaitDuration() {
        return Duration.ofMillis(maxWaitMillis);
    }

    public synchronized void setMaxWaitMillis(long maxWaitMillis) {
        CarlosHikariPoolBridge.updateConnectionTimeout(hikariDataSource.get(), maxWaitMillis);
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
        CarlosHikariPoolBridge.updateMaxLifetime(hikariDataSource.get(), maxLifetimeMillis);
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
        requireUninitialized("Keepalive interval");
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
        CarlosHikariPoolBridge.updateLeakDetectionThreshold(hikariDataSource.get(), leakDetectionThresholdMillis);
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

    public synchronized void setValidationQueryTimeout(Duration duration) {
        Objects.requireNonNull(duration, "Validation timeout must not be null");
        if (duration.toSeconds() <= 0) {
            throw new IllegalArgumentException("Validation timeout must be positive");
        }
        int seconds = Math.toIntExact(duration.toSeconds());
        CarlosHikariPoolBridge.updateValidationTimeout(
                hikariDataSource.get(), TimeUnit.SECONDS.toMillis(seconds), maxWaitMillis);
        this.validationSeconds = seconds;
    }

    public synchronized Duration getValidationQueryTimeoutDuration() {
        return Duration.ofSeconds(validationSeconds);
    }

    public void setTestOnBorrow(boolean enabled) {
        testOnBorrow = enabled;
    }

    public boolean isTestOnBorrow() {
        return testOnBorrow;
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
        requireUninitialized("Abandoned lease maintenance schedule");
        this.removeAbandonedOnMaintenance = removeAbandonedOnMaintenance;
    }

    public synchronized Duration getRemoveAbandonedTimeoutDuration() {
        return removeAbandonedTimeout;
    }

    public synchronized void setRemoveAbandonedTimeout(int removeAbandonedTimeoutSeconds) {
        setRemoveAbandonedTimeout(Duration.ofSeconds(removeAbandonedTimeoutSeconds));
    }

    public synchronized void setRemoveAbandonedTimeout(Duration removeAbandonedTimeout) {
        Objects.requireNonNull(removeAbandonedTimeout, "Abandoned connection timeout must not be null");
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
                    TimeUnit.SECONDS.toMillis(validationSeconds),
                    maxLifetimeMillis,
                    keepaliveTimeMillis,
                    leakDetectionThresholdMillis,
                    autoCommit == null || autoCommit,
                    getDefaultTransactionIsolation(),
                    connectionInitSqls);
            HikariDataSource created = CarlosHikariPoolBridge.createPool(connectionFactory, settings);
            boolean started = false;
            try {
                if (removeAbandonedOnMaintenance) {
                    maintenance = Executors.newSingleThreadScheduledExecutor(
                            Thread.ofPlatform().daemon().name(created.getPoolName() + "-lease-check").factory());
                    long interval = Math.clamp(removeAbandonedTimeout.toMillis(), 1000L, 30_000L);
                    maintenance.scheduleWithFixedDelay(this::reclaimIdleLeases, interval, interval, TimeUnit.MILLISECONDS);
                }
                hikariDataSource.set(created);
                started = true;
            } finally {
                if (!started) {
                    if (maintenance != null) {
                        maintenance.shutdownNow();
                        maintenance = null;
                    }
                    created.close();
                }
            }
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
        if (maintenance != null) {
            maintenance.shutdownNow();
            maintenance = null;
        }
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

    /**
     * Attempts to evict a checked-out connection from a supported pool ({@link CarlosDataSource}
     * or {@link HikariDataSource}). Returns {@code false} if eviction was not performed (for
     * example, an unpooled {@link DataSource} or a wrapped connection on a raw
     * {@link HikariDataSource}) so the caller falls back to {@link Connection#abort(Executor)}.
     *
     * @param source the originating data source, may be null
     * @param connection the checked-out connection to discard
     * @return {@code true} if the pool evicted the connection, {@code false} if the caller must abort it
     * @throws IllegalStateException if {@code source} is a {@link CarlosDataSource} that rejects invalidation
     */
    public static boolean tryEvictFromPool(DataSource source, Connection connection) {
        return switch (source) {
            case CarlosDataSource pool -> {
                pool.invalidateConnection(connection);
                yield true;
            }
            case HikariDataSource pool -> CarlosHikariPoolBridge.tryEvict(pool, connection);
            case null, default -> false;
        };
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
                if (!closed) {
                    logger.error("Failed to retire an abandoned JDBC connection", failure);
                }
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
        if (url == null || url.isBlank()) {
            throw new SQLException("JDBC URL is not configured");
        }
        boolean implicit = driverClassName == null || driverClassName.isBlank();
        if (MariaDbCompatibilityDriver.class.getName().equals(driverClassName)
                || (implicit && MariaDbJdbcCompatibility.isMariaDbUrl(url))) {
            return new MariaDbCompatibilityDriver();
        }
        // JDBC 4 drivers register via the service provider mechanism.
        if (implicit) {
            return DriverManager.getDriver(url);
        }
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
        private final Set<Connection> ownedConnections = new HashSet<>();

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

    static Connection trackConnection(Connection c) {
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
        StackTraceElement[] acquisitionTrace = captureTrace
                ? Thread.currentThread().getStackTrace()
                : EMPTY_STACK_TRACE;
        synchronized (DIAGNOSTICS_LOCK) {
            acquisitionTraces.put(tracked, acquisitionTrace);
        }
        int count = threadConnections.add(tracked);
        if (tracked.activity != null) {
            ownerPool.reclaimable.add(tracked);
        }

        if (count > MAX_CONNECTION_WARN_SIZE) {
            String msg = "Thread is currently using " + count + " separate jdbc connections, it souldn't need more than " + MAX_CONNECTION_WARN_SIZE;
            logger.warn(msg);
            logger.debug(msg, new Exception(msg));
        }

        return tracked;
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
            logger.error("{}\n{}\n{}\n{}", divider, key, value, divider);
        }
    }

    @Override
    public Connection getConnection() throws SQLException {
        DataSource source = createDataSource();
        HikariDataSource pool = hikariDataSource.get();
        if (removeAbandonedOnBorrow && pool != null) {
            int active = getNumActive();
            if (active > 0 && active > pool.getMaximumPoolSize() - 3) {
                reclaimIdleLeases();
            }
        }
        Connection pooled = checkout(source);
        boolean handedOff = false;
        try {
            Connection tracked = trackConnection(cdsAdmission(pooled), pooled, this, captureAcquisitionTraces);
            handedOff = true;
            return tracked;
        } finally {
            if (!handedOff) {
                evictOrClose(pooled, null);
            }
        }
    }

    private record CheckoutAttempt(Connection connection, SQLException failure) {}

    // Opt-in checkout validation: Hikari skips liveness checks within its 500 ms aliveBypassWindow.
    // Retry bounded by pool size and checkout deadline before exposing a lease to the caller.
    private Connection checkout(DataSource source) throws SQLException {
        if (!testOnBorrow) {
            return source.getConnection();
        }
        int maxAttempts = Math.max(2, getMaxTotal() + 1);
        long deadlineNanos = System.nanoTime()
                + TimeUnit.MILLISECONDS.toNanos(CarlosHikariPoolBridge.normalizeConnectionTimeout(getMaxWaitMillis()));
        SQLException lastFailure = null;
        for (int attempt = 0; attempt < maxAttempts; attempt++) {
            if (attempt > 0 && (System.nanoTime() - deadlineNanos) >= 0L) {
                break;
            }
            CheckoutAttempt result = borrowValidatedCandidate(source);
            if (result.connection() != null) {
                return result.connection();
            }
            lastFailure = result.failure();
            if (isPoolUnavailable()) {
                throw lastFailure;
            }
        }
        throw lastFailure != null
                ? lastFailure
                : new SQLException("JDBC connection failed checkout validation", SQL_STATE_CONNECTION_FAILURE);
    }

    private CheckoutAttempt borrowValidatedCandidate(DataSource source) throws SQLException {
        Connection candidate = source.getConnection();
        boolean valid = false;
        SQLException failure = null;
        try {
            if (candidate.isValid(validationSeconds)) {
                valid = true;
                return new CheckoutAttempt(candidate, null);
            }
            failure = new SQLException("JDBC connection failed checkout validation", SQL_STATE_CONNECTION_FAILURE);
            return new CheckoutAttempt(null, failure);
        } catch (SQLException invalid) {
            failure = invalid;
            return new CheckoutAttempt(null, failure);
        } catch (RuntimeException invalid) {
            failure = new SQLException("JDBC checkout validation failed", SQL_STATE_CONNECTION_FAILURE, invalid);
            return new CheckoutAttempt(null, failure);
        } finally {
            if (!valid) {
                evictOrClose(candidate, failure);
            }
        }
    }

    private boolean isPoolUnavailable() {
        HikariDataSource pool = hikariDataSource.get();
        return pool == null || pool.isClosed();
    }

    private void evictOrClose(Connection candidate, SQLException primaryFailure) {
        if (CarlosHikariPoolBridge.tryEvict(hikariDataSource.get(), candidate)) {
            return;
        }
        try {
            candidate.close();
        } catch (SQLException | RuntimeException closeFailure) {
            if (primaryFailure != null) {
                primaryFailure.addSuppressed(closeFailure);
            } else {
                logger.warn("Failed to close unhanded JDBC connection ({})", closeFailure.getClass().getSimpleName());
            }
        }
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
        requireUninitialized("Metadata default");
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

    @SuppressFBWarnings(
            value = {"SQL_INJECTION_JDBC", "EXTERNAL_CONFIG_CONTROL"},
            justification = "JDBC connection pool wrapper delegates caller-supplied SQL and catalog values verbatim to the underlying Connection.")
    public static class TrackingJdbcConnection implements Connection {

        private static final int STATE_OPEN = 0;
        private static final int STATE_CHECKING_IDLE = 1;
        private static final int STATE_CLOSING = 2;
        private static final int STATE_EVICTING = 3;
        private static final int STATE_CLOSED = 4;
        private static final int SPIN_BEFORE_PARK = 64;
        private static final long TRANSITION_PARK_NANOS = 100_000L;

        private static final Connection RETIRED = (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(), new Class<?>[]{Connection.class}, (proxy, method, args) -> {
                    if (method.getDeclaringClass() == Object.class) {
                        return switch (method.getName()) {
                            case "hashCode" -> System.identityHashCode(proxy);
                            case "equals" -> proxy == args[0];
                            default -> "RetiredConnection";
                        };
                    }
                    return switch (method.getName()) {
                        case "isClosed" -> true;
                        case "isValid", "isWrapperFor" -> false;
                        case "close", "abort" -> null;
                        case "setClientInfo" -> throw new SQLClientInfoException();
                        default -> throw new SQLException("JDBC connection is closed", "08003");
                    };
                });

        // Serializes concurrent close() calls only; never acquired by abort(), detach(), evict(), or idle scans.
        private final Object closeLock = new Object();
        // Lock-free lifecycle state so close() I/O never blocks abort(), detach(), or idle scans.
        private final AtomicInteger closeState = new AtomicInteger(STATE_OPEN);
        private final AtomicReference<Connection> delegateRef;
        private final CarlosLeaseActivity activity;
        private final AtomicBoolean detached = new AtomicBoolean();
        private final AtomicBoolean aborted = new AtomicBoolean();
        private final Connection pooledConnection;
        private final CarlosDataSource ownerPool;
        private final OwnerState ownerConnections;

        public TrackingJdbcConnection(Connection connection) {
            this(connection, connection, null, connections.get());
        }

        private TrackingJdbcConnection(
                Connection connection,
                Connection pooledConnection,
                CarlosDataSource ownerPool,
                OwnerState ownerConnections) {
            this.activity = ownerPool != null && (ownerPool.removeAbandonedOnBorrow || ownerPool.removeAbandonedOnMaintenance)
                    ? new CarlosLeaseActivity() : null;
            this.delegateRef = new AtomicReference<>(connection);
            this.pooledConnection = pooledConnection;
            this.ownerPool = ownerPool;
            this.ownerConnections = ownerConnections;
        }

        private <T> T runTracked(CarlosLeaseActivity.SqlSupplier<T> call) throws SQLException {
            return activity == null ? call.get() : activity.run(call);
        }

        private void runTrackedVoid(CarlosLeaseActivity.SqlRunnable call) throws SQLException {
            if (activity == null) {
                call.run();
            } else {
                activity.runVoid(call);
            }
        }

        private Statement wrapStatement(Statement statement) {
            return activity == null ? statement : CarlosTrackedJdbc.wrapStatement(statement, this, activity);
        }

        private PreparedStatement wrapPreparedStatement(PreparedStatement statement) {
            return activity == null ? statement : CarlosTrackedJdbc.wrapPreparedStatement(statement, this, activity);
        }

        private CallableStatement wrapCallableStatement(CallableStatement statement) {
            return activity == null ? statement : CarlosTrackedJdbc.wrapCallableStatement(statement, this, activity);
        }

        private void detach() {
            detached.set(true);
            if (activity != null) {
                activity.detach();
            }
            if (ownerPool != null) {
                ownerPool.reclaimable.remove(this);
            }
        }

        private boolean retireIfIdle(long timeoutNanos) {
            if (detached.get() || aborted.get() || closeState.get() != STATE_OPEN
                    || activity == null || !activity.isIdle(timeoutNanos)) {
                return false;
            }
            HikariDataSource pool = ownerPool.hikariDataSource.get();
            if (pool == null || pool.isClosed()) {
                return false;
            }
            if (!closeState.compareAndSet(STATE_OPEN, STATE_CHECKING_IDLE)) {
                return false;
            }
            if (detached.get() || aborted.get() || pool.isClosed() || !activity.claimIfIdle(timeoutNanos)) {
                closeState.set(STATE_OPEN);
                return false;
            }
            closeState.set(STATE_EVICTING);
            try {
                delegateRef.set(RETIRED);
                if (!CarlosHikariPoolBridge.tryEvict(pool, pooledConnection)) {
                    try {
                        pooledConnection.close();
                    } catch (SQLException | RuntimeException closeFailure) {
                        logger.debug("Ignoring close failure while retiring idle lease after pool shutdown ({})",
                                closeFailure.getClass().getSimpleName());
                    }
                    return false;
                }
                return true;
            } finally {
                untrackAfterClose();
                closeState.set(STATE_CLOSED);
            }
        }

        // Hikari clears the pool entry on eviction. Closing its proxy afterwards
        // can try to reset dirty session fields on a missing physical connection.
        private void evict() {
            int spins = 0;
            while (true) {
                int current = closeState.get();
                if (current == STATE_CHECKING_IDLE) {
                    spins = pauseTransitionWait(spins);
                    continue;
                }
                if (current != STATE_OPEN) {
                    throw new IllegalStateException("Lease is already closed");
                }
                HikariDataSource pool = ownerPool.hikariDataSource.get();
                CarlosHikariPoolBridge.validateEvictable(pool, pooledConnection);
                if (closeState.compareAndSet(STATE_OPEN, STATE_EVICTING)) {
                    boolean evicted = false;
                    try {
                        CarlosHikariPoolBridge.evict(pool, pooledConnection);
                        evicted = true;
                    } finally {
                        if (evicted) {
                            untrackAfterClose();
                            closeState.set(STATE_CLOSED);
                        } else {
                            closeState.set(STATE_OPEN);
                        }
                    }
                    return;
                }
            }
        }

        @Override
        public void close() throws SQLException {
            synchronized (closeLock) {
                if (!claimCloseTransition()) {
                    return;
                }
                if (aborted.get() && ownerPool != null) {
                    closeAbortedLease();
                    return;
                }
                Connection target = delegateRef.get();
                if (target == RETIRED) {
                    untrackAfterClose();
                    closeState.set(STATE_CLOSED);
                    return;
                }
                closeTarget(target);
            }
        }

        private boolean claimCloseTransition() {
            int spins = 0;
            int current = closeState.get();
            while (current != STATE_CLOSED) {
                if (current == STATE_OPEN && closeState.compareAndSet(STATE_OPEN, STATE_CLOSING)) {
                    return true;
                }
                spins = pauseTransitionWait(spins);
                current = closeState.get();
            }
            return false;
        }

        private static int pauseTransitionWait(int spins) {
            if (spins < SPIN_BEFORE_PARK) {
                Thread.onSpinWait();
                return spins + 1;
            }
            if (Thread.currentThread().isInterrupted()) {
                Thread.yield();
            } else {
                LockSupport.parkNanos(TRANSITION_PARK_NANOS);
            }
            return spins;
        }

        private void closeAbortedLease() {
            try {
                if (activity != null) {
                    activity.retire();
                }
                delegateRef.set(RETIRED);
                CarlosHikariPoolBridge.tryEvict(ownerPool.hikariDataSource.get(), pooledConnection);
            } finally {
                untrackAfterClose();
                closeState.set(STATE_CLOSED);
            }
        }

        private void closeTarget(Connection target) throws SQLException {
            boolean targetClosed = false;
            boolean completed = false;
            try {
                target.close();
                targetClosed = true;
                if (ownerPool != null) {
                    delegateRef.set(RETIRED);
                }
                completed = true;
                finishTargetClose();
            } catch (SQLException | RuntimeException failure) {
                if (!targetClosed) {
                    completed = true;
                    handleCloseFailure(target, failure);
                }
                throw failure;
            } finally {
                if (!completed) {
                    closeState.set(STATE_OPEN);
                    pinForCloseRecovery();
                }
            }
        }

        private void finishTargetClose() {
            try {
                if (aborted.get() && ownerPool != null) {
                    CarlosHikariPoolBridge.tryEvict(ownerPool.hikariDataSource.get(), pooledConnection);
                }
            } finally {
                untrackAfterClose();
                closeState.set(STATE_CLOSED);
            }
        }

        private void handleCloseFailure(Connection target, Throwable failure) {
            if (aborted.get() && ownerPool != null) {
                try {
                    CarlosHikariPoolBridge.tryEvict(ownerPool.hikariDataSource.get(), pooledConnection);
                } catch (RuntimeException evictFailure) {
                    failure.addSuppressed(evictFailure);
                } finally {
                    untrackAfterClose();
                    closeState.set(STATE_CLOSED);
                }
            } else if (isDelegateClosedAfterFailure(target, failure)) {
                untrackAfterClose();
                closeState.set(STATE_CLOSED);
            } else {
                closeState.set(STATE_OPEN);
                pinForCloseRecovery();
            }
        }

        private boolean isDelegateClosedAfterFailure(Connection target, Throwable failure) {
            try {
                return target.isClosed();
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
                if (activity != null) {
                    activity.retire();
                }
                delegateRef.set(RETIRED);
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

        @Override
        public void clearWarnings() throws SQLException {
            runTrackedVoid(() -> delegateRef.get().clearWarnings());
        }

        @Override
        public void commit() throws SQLException {
            runTrackedVoid(() -> delegateRef.get().commit());
        }

        @Override
        public Array createArrayOf(String typeName, Object[] elements) throws SQLException {
            return runTracked(() -> delegateRef.get().createArrayOf(typeName, elements));
        }

        @Override
        public Blob createBlob() throws SQLException {
            return runTracked(() -> delegateRef.get().createBlob());
        }

        @Override
        public Clob createClob() throws SQLException {
            return runTracked(() -> delegateRef.get().createClob());
        }

        @Override
        public NClob createNClob() throws SQLException {
            return runTracked(() -> delegateRef.get().createNClob());
        }

        @Override
        public SQLXML createSQLXML() throws SQLException {
            return runTracked(() -> delegateRef.get().createSQLXML());
        }

        @Override
        public Statement createStatement() throws SQLException {
            return wrapStatement(runTracked(() -> delegateRef.get().createStatement()));
        }

        @Override
        public Statement createStatement(int resultSetType, int resultSetConcurrency, int resultSetHoldability) throws SQLException {
            return wrapStatement(runTracked(() -> delegateRef.get().createStatement(resultSetType, resultSetConcurrency, resultSetHoldability)));
        }

        @Override
        public Statement createStatement(int resultSetType, int resultSetConcurrency) throws SQLException {
            return wrapStatement(runTracked(() -> delegateRef.get().createStatement(resultSetType, resultSetConcurrency)));
        }

        @Override
        public Struct createStruct(String typeName, Object[] attributes) throws SQLException {
            return runTracked(() -> delegateRef.get().createStruct(typeName, attributes));
        }

        @Override
        public boolean getAutoCommit() throws SQLException {
            return runTracked(() -> delegateRef.get().getAutoCommit());
        }

        @Override
        public String getCatalog() throws SQLException {
            return runTracked(() -> delegateRef.get().getCatalog());
        }

        @Override
        public Properties getClientInfo() throws SQLException {
            return runTracked(() -> delegateRef.get().getClientInfo());
        }

        @Override
        public String getClientInfo(String name) throws SQLException {
            return runTracked(() -> delegateRef.get().getClientInfo(name));
        }

        @Override
        public int getHoldability() throws SQLException {
            return runTracked(() -> delegateRef.get().getHoldability());
        }

        @Override
        public DatabaseMetaData getMetaData() throws SQLException {
            DatabaseMetaData metadata = runTracked(() -> delegateRef.get().getMetaData());
            return activity == null ? metadata : CarlosTrackedJdbc.wrapDatabaseMetaData(metadata, this, activity);
        }

        @Override
        public int getTransactionIsolation() throws SQLException {
            return runTracked(() -> delegateRef.get().getTransactionIsolation());
        }

        @Override
        public Map<String, Class<?>> getTypeMap() throws SQLException {
            return runTracked(() -> delegateRef.get().getTypeMap());
        }

        @Override
        public SQLWarning getWarnings() throws SQLException {
            return runTracked(() -> delegateRef.get().getWarnings());
        }

        @Override
        public boolean isClosed() throws SQLException {
            if (closeState.get() == STATE_CLOSED || (activity != null && activity.isRetired())) {
                return true;
            }
            return delegateRef.get().isClosed();
        }

        @Override
        public boolean isReadOnly() throws SQLException {
            return runTracked(() -> delegateRef.get().isReadOnly());
        }

        @Override
        public boolean isValid(int timeout) throws SQLException {
            return runTracked(() -> delegateRef.get().isValid(timeout));
        }

        @Override
        public boolean isWrapperFor(Class<?> iface) throws SQLException {
            if (iface.isInstance(this)) {
                return true;
            }
            return runTracked(() -> delegateRef.get().isWrapperFor(iface));
        }

        @Override
        public String nativeSQL(String sql) throws SQLException {
            return runTracked(() -> delegateRef.get().nativeSQL(sql));
        }

        @Override
        public CallableStatement prepareCall(String sql, int resultSetType, int resultSetConcurrency, int resultSetHoldability) throws SQLException {
            return wrapCallableStatement(runTracked(() -> delegateRef.get().prepareCall(sql, resultSetType, resultSetConcurrency, resultSetHoldability)));
        }

        @Override
        public CallableStatement prepareCall(String sql, int resultSetType, int resultSetConcurrency) throws SQLException {
            return wrapCallableStatement(runTracked(() -> delegateRef.get().prepareCall(sql, resultSetType, resultSetConcurrency)));
        }

        @Override
        public CallableStatement prepareCall(String sql) throws SQLException {
            return wrapCallableStatement(runTracked(() -> delegateRef.get().prepareCall(sql)));
        }

        @Override
        public PreparedStatement prepareStatement(String sql, int resultSetType, int resultSetConcurrency, int resultSetHoldability) throws SQLException {
            return wrapPreparedStatement(runTracked(() -> delegateRef.get().prepareStatement(sql, resultSetType, resultSetConcurrency, resultSetHoldability)));
        }

        @Override
        public PreparedStatement prepareStatement(String sql, int resultSetType, int resultSetConcurrency) throws SQLException { // nosemgrep: hibernate-sqli -- JDBC connection wrapper delegates to underlying connection; not the source of SQL construction
            return wrapPreparedStatement(runTracked(() -> delegateRef.get().prepareStatement(sql, resultSetType, resultSetConcurrency))); // codeql[java/sql-injection] — JDBC connection pool wrapper; delegates to underlying connection
        }

        @Override
        public PreparedStatement prepareStatement(String sql, int autoGeneratedKeys) throws SQLException {
            return wrapPreparedStatement(runTracked(() -> delegateRef.get().prepareStatement(sql, autoGeneratedKeys)));
        }

        @Override
        public PreparedStatement prepareStatement(String sql, int[] columnIndexes) throws SQLException {
            return wrapPreparedStatement(runTracked(() -> delegateRef.get().prepareStatement(sql, columnIndexes)));
        }

        @Override
        public PreparedStatement prepareStatement(String sql, String[] columnNames) throws SQLException {
            return wrapPreparedStatement(runTracked(() -> delegateRef.get().prepareStatement(sql, columnNames)));
        }

        @Override
        public PreparedStatement prepareStatement(String sql) throws SQLException { // nosemgrep: hibernate-sqli -- JDBC connection wrapper delegates to underlying connection; not the source of SQL construction
            return wrapPreparedStatement(runTracked(() -> delegateRef.get().prepareStatement(sql))); // codeql[java/sql-injection] — JDBC connection pool wrapper; delegates to underlying connection
        }

        @Override
        public void releaseSavepoint(Savepoint savepoint) throws SQLException {
            runTrackedVoid(() -> delegateRef.get().releaseSavepoint(savepoint));
        }

        @Override
        public void rollback() throws SQLException {
            runTrackedVoid(() -> delegateRef.get().rollback());
        }

        @Override
        public void rollback(Savepoint savepoint) throws SQLException {
            runTrackedVoid(() -> delegateRef.get().rollback(savepoint));
        }

        @Override
        public void setAutoCommit(boolean autoCommit) throws SQLException {
            runTrackedVoid(() -> delegateRef.get().setAutoCommit(autoCommit));
        }

        @Override
        public void setCatalog(String catalog) throws SQLException {
            runTrackedVoid(() -> delegateRef.get().setCatalog(catalog));
        }

        @Override
        public void setClientInfo(Properties properties) throws SQLClientInfoException {
            if (activity != null && !activity.enter()) {
                throw new SQLClientInfoException();
            }
            try {
                delegateRef.get().setClientInfo(properties);
            } finally {
                if (activity != null) {
                    activity.leave();
                }
            }
        }

        @Override
        public void setClientInfo(String name, String value) throws SQLClientInfoException {
            if (activity != null && !activity.enter()) {
                throw new SQLClientInfoException();
            }
            try {
                delegateRef.get().setClientInfo(name, value);
            } finally {
                if (activity != null) {
                    activity.leave();
                }
            }
        }

        @Override
        public void setHoldability(int holdability) throws SQLException {
            runTrackedVoid(() -> delegateRef.get().setHoldability(holdability));
        }

        @Override
        public void setReadOnly(boolean readOnly) throws SQLException {
            runTrackedVoid(() -> delegateRef.get().setReadOnly(readOnly));
        }

        @Override
        public Savepoint setSavepoint() throws SQLException {
            return runTracked(() -> delegateRef.get().setSavepoint());
        }

        @Override
        public Savepoint setSavepoint(String name) throws SQLException {
            return runTracked(() -> delegateRef.get().setSavepoint(name));
        }

        @Override
        public void setTransactionIsolation(int level) throws SQLException {
            runTrackedVoid(() -> delegateRef.get().setTransactionIsolation(level));
        }

        @Override
        public void setTypeMap(Map<String, Class<?>> map) throws SQLException {
            runTrackedVoid(() -> delegateRef.get().setTypeMap(map));
        }

        @Override
        public <T> T unwrap(Class<T> iface) throws SQLException {
            if (iface.isInstance(this)) {
                return iface.cast(this);
            }
            if (activity != null && iface == CdsBinaryReads.Capability.class) {
                return iface.cast(runTracked(() -> {
                    CdsBinaryReads.Capability inner = delegateRef.get().unwrap(CdsBinaryReads.Capability.class);
                    return (CdsBinaryReads.Capability) sql -> wrapPreparedStatement(
                            activity.run(() -> inner.prepareCdsBinaryRead(sql)));
                }));
            }
            return runTracked(() -> delegateRef.get().unwrap(iface));
        }

        @Override
        public int getNetworkTimeout() throws SQLException {
            return runTracked(() -> delegateRef.get().getNetworkTimeout());
        }

        @Override
        public void setNetworkTimeout(Executor executor, int milliseconds) throws SQLException {
            runTrackedVoid(() -> delegateRef.get().setNetworkTimeout(executor, milliseconds));
        }

        @Override
        public void abort(Executor executor) throws SQLException {
            if (closeState.get() == STATE_CLOSED) {
                return;
            }
            aborted.set(true);
            int stateAfterAbort = closeState.get();
            if (stateAfterAbort == STATE_CLOSED) {
                return;
            }
            RuntimeException evictFailure = evictIfClosing(stateAfterAbort);
            Connection target = delegateRef.get();
            if (target != RETIRED) {
                try {
                    target.abort(executor);
                } catch (SQLException | RuntimeException abortFailure) {
                    if (evictFailure != null) {
                        abortFailure.addSuppressed(evictFailure);
                    }
                    throw abortFailure;
                }
            }
            if (evictFailure != null) {
                throw evictFailure;
            }
        }

        private RuntimeException evictIfClosing(int stateAfterAbort) {
            if (stateAfterAbort != STATE_CLOSING || ownerPool == null) {
                return null;
            }
            try {
                CarlosHikariPoolBridge.tryEvict(ownerPool.hikariDataSource.get(), pooledConnection);
                return null;
            } catch (RuntimeException failure) {
                return failure;
            }
        }

        @Override
        public String getSchema() throws SQLException {
            return runTracked(() -> delegateRef.get().getSchema());
        }

        @Override
        public void setSchema(String schema) throws SQLException {
            runTrackedVoid(() -> delegateRef.get().setSchema(schema));
        }
    }
}
