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
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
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
    private static final String CLOSED_DATA_SOURCE_ERROR = "Data source is closed";
    private static final String SQL_STATE_CONNECTION_CLOSED = "08003";

    private final AtomicReference<io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionState> cdsAdmissionState = new AtomicReference<>();
    private volatile boolean cdsMetadataGuardReady;
    private volatile boolean boundedCdsConnections;
    private final AtomicReference<HikariDataSource> hikariDataSource = new AtomicReference<>();
    private final Object poolInitLock = new Object();
    private volatile boolean initializing;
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
    private volatile long maxWaitMillis = CarlosHikariPoolBridge.DEFAULT_CONNECTION_TIMEOUT_MS;
    private long maxLifetimeMillis = CarlosHikariPoolBridge.DEFAULT_MAX_LIFETIME_MS;
    private long keepaliveTimeMillis = CarlosHikariPoolBridge.DEFAULT_KEEPALIVE_TIME_MS;
    private long leakDetectionThresholdMillis;
    private volatile boolean captureAcquisitionTraces = true;

    private final CarlosConnectionCheckout checkout = new CarlosConnectionCheckout();
    private final CarlosHikariPoolBridge.ReturnPolicy returnPolicy = new CarlosHikariPoolBridge.ReturnPolicy();
    private volatile int validationSeconds = 5;
    private volatile boolean testOnBorrow;

    // Standard DataSource metadata
    private final AtomicReference<PrintWriter> logWriter = new AtomicReference<>();

    private void requireUninitialized(String setting) {
        if (hikariDataSource.get() != null || initializing) {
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
        HikariDataSource pool = hikariDataSource.get();
        if (maxTotal < 1) {
            // DBCP accepted a negative limit for an unlimited pool. Use the packaged
            // finite default for older property files outside Debian's upgrade path.
            if (pool != null || initializing || closed) {
                throw new IllegalArgumentException("Maximum pool size must be positive");
            }
            maxTotal = CarlosHikariPoolBridge.DEFAULT_MAX_POOL_SIZE;
            logger.warn("Nonpositive db_max_active is unsupported. Using {} connections.", maxTotal);
        }
        CarlosHikariPoolBridge.updateMaxPoolSize(pool, maxTotal);
        this.maxTotal = maxTotal;
        if (pool != null && this.minIdle > maxTotal) {
            this.minIdle = maxTotal;
        }
    }

    public synchronized int getMinIdle() {
        return minIdle;
    }

    public synchronized void setMinIdle(int minIdle) {
        HikariDataSource pool = hikariDataSource.get();
        int effective = pool == null
                ? Math.max(0, minIdle)
                : CarlosHikariPoolBridge.normalizeMinIdle(minIdle, maxTotal);
        CarlosHikariPoolBridge.updateMinIdle(pool, effective, maxTotal);
        this.minIdle = effective;
    }

    public synchronized long getMaxWaitMillis() {
        return maxWaitMillis;
    }

    public synchronized Duration getMaxWaitDuration() {
        return Duration.ofMillis(maxWaitMillis);
    }

    public synchronized void setMaxWaitMillis(long maxWaitMillis) {
        long effective = CarlosHikariPoolBridge.normalizeConnectionTimeout(maxWaitMillis);
        if (effective != maxWaitMillis) {
            logger.warn("db_max_wait must be at least 250 ms. Using {} ms.", effective);
        }
        CarlosHikariPoolBridge.updateConnectionTimeout(
                hikariDataSource.get(), effective, TimeUnit.SECONDS.toMillis(validationSeconds));
        this.maxWaitMillis = effective;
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
        long effective = CarlosHikariPoolBridge.normalizeLifetime(maxLifetimeMillis);
        HikariDataSource pool = hikariDataSource.get();
        CarlosHikariPoolBridge.updateMaxLifetime(pool, effective);
        this.maxLifetimeMillis = effective;
        if (pool != null) {
            this.leakDetectionThresholdMillis = CarlosHikariPoolBridge.normalizeLeakDetection(
                    this.leakDetectionThresholdMillis, effective);
        }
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
        HikariDataSource pool = hikariDataSource.get();
        long effective = pool == null
                ? CarlosHikariPoolBridge.normalizeLeakDetection(leakDetectionThresholdMillis, 0L)
                : CarlosHikariPoolBridge.normalizeLeakDetection(leakDetectionThresholdMillis, maxLifetimeMillis);
        CarlosHikariPoolBridge.updateLeakDetectionThreshold(pool, effective, maxLifetimeMillis);
        this.leakDetectionThresholdMillis = effective;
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

    private record PoolInitPlan(
            HikariDataSource existing,
            CarlosConnectionFactory factory,
            CarlosHikariPoolBridge.PoolSettings settings) {}

    protected DataSource createDataSource() throws SQLException {
        HikariDataSource existing = existingOpenPool();
        if (existing != null) {
            return existing;
        }
        synchronized (poolInitLock) {
            PoolInitPlan plan = snapshotPoolInit();
            if (plan.existing() != null) {
                return plan.existing();
            }
            HikariDataSource created;
            try {
                created = CarlosHikariPoolBridge.createPool(plan.factory(), plan.settings(), returnPolicy);
            } catch (SQLException | RuntimeException | Error failure) {
                synchronized (this) {
                    initializing = false;
                }
                throw failure;
            }
            boolean published = false;
            try {
                published = publishInitializedPool(created, plan.settings());
                if (!published) {
                    throw new SQLException(CLOSED_DATA_SOURCE_ERROR);
                }
                return created;
            } finally {
                if (!published) {
                    created.close();
                }
            }
        }
    }

    private HikariDataSource existingOpenPool() throws SQLException {
        HikariDataSource existing = hikariDataSource.get();
        if (closed) {
            throw new SQLException(CLOSED_DATA_SOURCE_ERROR);
        }
        return existing;
    }

    private synchronized PoolInitPlan snapshotPoolInit() throws SQLException {
        if (closed) {
            throw new SQLException(CLOSED_DATA_SOURCE_ERROR);
        }
        HikariDataSource existing = hikariDataSource.get();
        if (existing != null) {
            return new PoolInitPlan(existing, null, null);
        }
        initializing = true;
        try {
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
            return new PoolInitPlan(null, connectionFactory, settings);
        } catch (SQLException | RuntimeException | Error failure) {
            initializing = false;
            throw failure;
        }
    }

    private synchronized boolean publishInitializedPool(
            HikariDataSource created, CarlosHikariPoolBridge.PoolSettings initial) {
        initializing = false;
        if (closed) {
            return false;
        }
        syncLiveSettings(created, initial);
        hikariDataSource.set(created);
        return true;
    }

    private void syncLiveSettings(HikariDataSource created, CarlosHikariPoolBridge.PoolSettings initial) {
        if (maxTotal != initial.maxPoolSize()) {
            CarlosHikariPoolBridge.updateMaxPoolSize(created, maxTotal);
        }
        int clampedMinIdle = CarlosHikariPoolBridge.normalizeMinIdle(minIdle, maxTotal);
        if (clampedMinIdle != CarlosHikariPoolBridge.normalizeMinIdle(initial.minIdle(), initial.maxPoolSize())) {
            CarlosHikariPoolBridge.updateMinIdle(created, clampedMinIdle, maxTotal);
        }
        minIdle = clampedMinIdle;
        long currentValidationMs = TimeUnit.SECONDS.toMillis(validationSeconds);
        if (maxWaitMillis != initial.connectionTimeoutMs()
                || currentValidationMs != initial.validationTimeoutMs()) {
            CarlosHikariPoolBridge.updateConnectionTimeout(created, maxWaitMillis, currentValidationMs);
        }
        if (maxLifetimeMillis != initial.maxLifetimeMs()) {
            CarlosHikariPoolBridge.updateMaxLifetime(created, maxLifetimeMillis);
        }
        long effectiveLeak = CarlosHikariPoolBridge.normalizeLeakDetection(
                leakDetectionThresholdMillis, maxLifetimeMillis);
        if (effectiveLeak != CarlosHikariPoolBridge.normalizeLeakDetection(
                initial.leakDetectionThresholdMs(), initial.maxLifetimeMs())) {
            CarlosHikariPoolBridge.updateLeakDetectionThreshold(created, effectiveLeak, maxLifetimeMillis);
        }
        leakDetectionThresholdMillis = effectiveLeak;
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
    public void close() throws SQLException {
        HikariDataSource pool;
        synchronized (this) {
            closed = true;
            pool = hikariDataSource.getAndSet(null);
        }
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
     * Only an owning CARLOS lease can prove pool membership. A Hikari proxy's class alone
     * does not identify its pool. Callers must abort the session if we cannot evict it.
     */
    public static boolean tryEvictFromPool(DataSource source, Connection connection) {
        if (source instanceof CarlosDataSource pool) {
            pool.invalidateConnection(connection);
            return true;
        }
        return false;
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
            if (registered.getClass().getName().equals(driverClassName)) {
                return requireMatchingDriver(registered);
            }
        }
        // A named driver in WEB-INF/lib may have no service descriptor, or Tomcat
        // may already have discovered drivers before this webapp was deployed.
        try {
            return requireMatchingDriver(loadConfiguredDriver().getConstructor().newInstance());
        } catch (ReflectiveOperationException | ClassCastException | LinkageError failure) {
            throw new SQLException("Cannot load the configured JDBC driver", "08001", failure);
        }
    }

    private Class<? extends Driver> loadConfiguredDriver() throws ClassNotFoundException {
        // Only operator configuration names a driver. Load without initialization and
        // check the JDBC type before invoking any configured class's constructor.
        ClassLoader context = Thread.currentThread().getContextClassLoader();
        ClassLoader webapp = CarlosDataSource.class.getClassLoader();
        if (context != null && context != webapp) {
            try {
                return context.loadClass(driverClassName).asSubclass(Driver.class);
            } catch (ClassNotFoundException missing) {
                // A parent context loader cannot see drivers packaged in WEB-INF/lib.
            }
        }
        return webapp.loadClass(driverClassName).asSubclass(Driver.class);
    }

    private Driver requireMatchingDriver(Driver configured) throws SQLException {
        if (!configured.acceptsURL(url)) {
            throw new SQLException("Configured JDBC driver does not accept the JDBC URL", "08001");
        }
        return configured;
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

    /** Uses the configured driver/credentials directly, outside the connection pool. */
    public Connection openUnpooledCdsMaintenanceConnection() throws SQLException {
        return controlledConnectionFactory().createConnection();
    }

    /**
     * Ordinary guarded admission for a bounded filesystem operation. Its single physical connection
     * is independent of the pool. Neither SQL nor maintenance privileges escape to callers.
     */
    public io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionGuard.OrdinaryAdmissionLease acquireOrdinaryAdmissionLease() throws SQLException {
        if (isClosed()) {
            throw new SQLException("Data source closed", SQL_STATE_CONNECTION_CLOSED);
        }
        return io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionGuard.ordinaryLease(
                controlledConnectionFactory().createConnection(), cdsAdmissionState.get());
    }

    private Connection cdsAdmission(Connection connection, Connection owner) {
        var state = cdsAdmissionState.get();
        return state != null || cdsMetadataGuardReady
                ? io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionGuard.wrapPooled(
                        returnPolicy.guardClose(connection), state, owner)
                : connection;
    }

    public static final int MAX_CONNECTION_WARN_SIZE = 2;
    public static final Logger logger = MiscUtils.getLogger();
    private static final Object DIAGNOSTICS_LOCK = new Object();
    private static final Map<Connection, StackTraceElement[]> acquisitionTraces = new WeakHashMap<>();
    private static final Set<Connection> failedCloseRecoveryLeases =
            Collections.newSetFromMap(new IdentityHashMap<Connection, Boolean>());
    private static final ThreadLocal<OwnerState> connections = new ThreadLocal<>();
    // Only owners with outstanding leases need shutdown cleanup. Workers can exit
    // after try-with-resources without ever passing through the request filter.
    private static final Set<OwnerState> trackedThreadConnectionSets = ConcurrentHashMap.newKeySet();

    /** Owns one thread's tracking collection without exposing its synchronization monitor. */
    private static final class OwnerState {
        private final Object monitor = new Object();
        private final Set<Connection> ownedConnections = new HashSet<>();

        private int add(Connection connection) {
            synchronized (monitor) {
                if (ownedConnections.isEmpty()) {
                    trackedThreadConnectionSets.add(this);
                }
                ownedConnections.add(connection);
                return ownedConnections.size();
            }
        }

        private void remove(Connection connection) {
            synchronized (monitor) {
                if (ownedConnections.remove(connection) && ownedConnections.isEmpty()) {
                    trackedThreadConnectionSets.remove(this);
                }
            }
        }

        private Set<Connection> drain() {
            synchronized (monitor) {
                Set<Connection> snapshot = new HashSet<>(ownedConnections);
                ownedConnections.clear();
                trackedThreadConnectionSets.remove(this);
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
        return trackConnection(c, null, true);
    }

    private static Connection trackConnection(
            Connection c, CarlosDataSource ownerPool, boolean captureTrace) {
        OwnerState threadConnections = connections.get();
        if (threadConnections == null) {
            threadConnections = new OwnerState();
            connections.set(threadConnections);
        }

        TrackingJdbcConnection tracked = new TrackingJdbcConnection(c, ownerPool, threadConnections);
        StackTraceElement[] acquisitionTrace = captureTrace
                ? Thread.currentThread().getStackTrace()
                : EMPTY_STACK_TRACE;
        synchronized (DIAGNOSTICS_LOCK) {
            acquisitionTraces.put(tracked, acquisitionTrace);
        }
        int count = threadConnections.add(tracked);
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
            tracked.ownerConnections.remove(tracked);
        }
    }

    public static void releaseThreadConnections() {
        OwnerState threadConnections = connections.get();
        try {
            if (threadConnections != null) {
                closeTrackedConnections(threadConnections, "Error closing jdbc connection.");
            }
        } finally {
            connections.remove();
        }
    }

    private static void closeTrackedConnections(OwnerState threadConnections, String errorMessage) {
        // Drain before calling the driver. A close may itself remove the lease from its owner.
        closeConnections(threadConnections.drain(), errorMessage);
    }

    private static void closeConnections(Iterable<Connection> leases, String errorMessage) {
        for (Connection c : leases) {
            // JDBC close is idempotent. An isClosed() probe can fail and prevent cleanup.
            try {
                c.close();
            } catch (SQLException | RuntimeException e) {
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
        for (OwnerState owner : trackedThreadConnectionSets.toArray(OwnerState[]::new)) {
            closeTrackedConnections(owner, "Error closing tracked thread jdbc connection during shutdown.");
        }

        Connection[] trackedConnections;
        synchronized (DIAGNOSTICS_LOCK) {
            trackedConnections = acquisitionTraces.keySet().toArray(Connection[]::new);
            acquisitionTraces.clear();
            failedCloseRecoveryLeases.clear();
        }
        closeConnections(Arrays.asList(trackedConnections), "Error closing tracked jdbc connection during shutdown.");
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
        if (closed) {
            throw new SQLException(CLOSED_DATA_SOURCE_ERROR);
        }
        Connection pooled = checkout.borrow(this, maxWaitMillis, testOnBorrow, validationSeconds);
        boolean handedOff = false;
        try {
            Connection tracked = trackConnection(pooled, this, captureAcquisitionTraces);
            handedOff = true;
            return tracked;
        } finally {
            if (!handedOff) {
                evictOrClose(pooled, null);
            }
        }
    }

    void evictOrClose(Connection candidate, SQLException primaryFailure) {
        HikariDataSource pool = hikariDataSource.get();
        try {
            if (CarlosHikariPoolBridge.tryEvict(pool, candidate)) {
                return;
            }
        } catch (RuntimeException evictionFailure) {
            // No borrower owns this checkout. Abort the rejected session and
            // retry removing its slot without returning it to a live pool.
            recordCleanupFailure(primaryFailure, evictionFailure);
            try {
                candidate.abort(Runnable::run);
            } catch (SQLException | RuntimeException abortFailure) {
                recordCleanupFailure(primaryFailure, abortFailure);
            }
            try {
                if (CarlosHikariPoolBridge.tryEvict(pool, candidate)) {
                    return;
                }
            } catch (RuntimeException retryFailure) {
                recordCleanupFailure(primaryFailure, retryFailure);
                return;
            }
        }
        try {
            if (CarlosHikariPoolBridge.isHikariProxy(candidate)) {
                // There is no live pool to reset or recycle into after shutdown.
                if (!candidate.isClosed()) candidate.unwrap(Connection.class).close();
            } else {
                candidate.close();
            }
        } catch (SQLException | RuntimeException closeFailure) {
            recordCleanupFailure(primaryFailure, closeFailure);
        }
    }

    private static void recordCleanupFailure(SQLException primary, Exception failure) {
        if (primary == null) {
            logger.warn("Failed to discard unhanded JDBC connection ({})", failure.getClass().getSimpleName());
        } else if (primary != failure) {
            primary.addSuppressed(failure);
        }
    }

    /** Returns a late healthy checkout to the pool, evicting only if close fails. */
    void returnOrEvict(Connection candidate) {
        try {
            returnPolicy.close(candidate);
        } catch (SQLException | RuntimeException | Error closeFailure) {
            // A physical session check may fail before Hikari sees the close.
            evictOrClose(candidate, null);
            if (closeFailure instanceof Error fatal) throw fatal;
            logger.warn("Failed to return late JDBC connection ({})", closeFailure.getClass().getSimpleName());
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
    public void setLoginTimeout(int seconds) throws SQLException {
        if (seconds != 0) {
            throw new SQLFeatureNotSupportedException(
                    "Login timeout is not supported; configure maxWaitMillis and driver connectTimeout instead");
        }
    }

    @Override
    public int getLoginTimeout() {
        return 0;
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
        throw new SQLException("Not a wrapper for " + iface.getName());
    }

    @Override
    public boolean isWrapperFor(Class<?> iface) {
        return iface.isInstance(this);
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
                        default -> throw new SQLException("JDBC connection is closed", SQL_STATE_CONNECTION_CLOSED);
                    };
                });

        // A single winner owns the physical session until return or discard completes.
        // Concurrent closes wait for a retryable failure. Abort never waits for a reset
        // and cannot evict a connection while Hikari is returning it to the pool.
        private final Object closeLock = new Object();
        // A close racing abort/eviction must not block on the driver. On failure
        // the claim holder retries that close before reporting the original error.
        private boolean closeRequested;
        private final AtomicBoolean claimed = new AtomicBoolean();
        // Access only while holding the claim. A failed discard can leave advisory
        // locks on the session, so even request cleanup must retry eviction.
        private boolean discardOnly;
        private volatile Connection delegate;
        private final Connection pooledConnection;
        private final CarlosDataSource ownerPool;
        private final OwnerState ownerConnections;

        public TrackingJdbcConnection(Connection connection) {
            this(connection, null, connections.get());
        }

        private TrackingJdbcConnection(Connection connection, CarlosDataSource ownerPool, OwnerState ownerConnections) {
            this.ownerPool = ownerPool;
            this.pooledConnection = connection;
            this.ownerConnections = ownerConnections;
            this.delegate = ownerPool == null ? connection : ownerPool.cdsAdmission(connection, this);
        }

        // CDS controls SQL admission and unwrap. Keep lease lifetime checks outside
        // that guard so its metadata, statements and cursors retire with the owner.
        private boolean shouldWrapOwned(Object target) {
            return ownerPool != null && target != null;
        }

        private <T> T requireActive(T target) throws SQLException {
            if (claimed.get()) {
                throw new SQLException("JDBC connection is closed", SQL_STATE_CONNECTION_CLOSED);
            }
            return target;
        }

        private Statement ownedStatement(Statement target) {
            return shouldWrapOwned(target) ? new OwnedStatement(target) : target;
        }

        private PreparedStatement ownedPreparedStatement(PreparedStatement target) {
            return shouldWrapOwned(target) ? new OwnedPreparedStatement(target) : target;
        }

        private CallableStatement ownedCallableStatement(CallableStatement target) {
            return shouldWrapOwned(target) ? new OwnedCallableStatement(target) : target;
        }

        private DatabaseMetaData ownedMetaData(DatabaseMetaData target) {
            return shouldWrapOwned(target) ? new OwnedMetaData(target) : target;
        }

        private ResultSet ownedRows(ResultSet rows, Statement owner) {
            return rows == null ? null : new OwnedRows(rows, owner);
        }

        private final class OwnedStatement extends ForwardingStatement {
            private final Statement target;

            private OwnedStatement(Statement target) {
                this.target = target;
            }

            @Override
            Statement rawStatement() {
                return target;
            }

            @Override
            Statement statement() throws SQLException {
                return requireActive(target);
            }

            @Override
            boolean isConnectionRetired() {
                return claimed.get();
            }

            @Override
            Connection ownerConnection() {
                return TrackingJdbcConnection.this;
            }

            @Override
            ResultSet wrapRows(ResultSet rows) {
                return ownedRows(rows, this);
            }
        }

        private final class OwnedPreparedStatement extends ForwardingPreparedStatement {
            private final PreparedStatement target;

            private OwnedPreparedStatement(PreparedStatement target) {
                this.target = target;
            }

            @Override
            Statement rawStatement() {
                return target;
            }

            @Override
            PreparedStatement preparedStatement() throws SQLException {
                return requireActive(target);
            }

            @Override
            boolean isConnectionRetired() {
                return claimed.get();
            }

            @Override
            Connection ownerConnection() {
                return TrackingJdbcConnection.this;
            }

            @Override
            ResultSet wrapRows(ResultSet rows) {
                return ownedRows(rows, this);
            }
        }

        private final class OwnedCallableStatement extends ForwardingCallableStatement {
            private final CallableStatement target;

            private OwnedCallableStatement(CallableStatement target) {
                this.target = target;
            }

            @Override
            Statement rawStatement() {
                return target;
            }

            @Override
            CallableStatement callableStatement() throws SQLException {
                return requireActive(target);
            }

            @Override
            boolean isConnectionRetired() {
                return claimed.get();
            }

            @Override
            Connection ownerConnection() {
                return TrackingJdbcConnection.this;
            }

            @Override
            ResultSet wrapRows(ResultSet rows) {
                return ownedRows(rows, this);
            }
        }

        private final class OwnedMetaData extends ForwardingDatabaseMetaData {
            private final DatabaseMetaData target;

            private OwnedMetaData(DatabaseMetaData target) {
                this.target = target;
            }

            @Override
            DatabaseMetaData metaData() throws SQLException {
                return requireActive(target);
            }

            @Override
            ResultSet wrapRows(ResultSet rows) {
                return ownedRows(rows, null);
            }

            @Override
            @SuppressFBWarnings(
                    value = "EI_EXPOSE_REP",
                    justification = "JDBC DatabaseMetaData.getConnection() must return its owning Connection lease.")
            public Connection getConnection() {
                return TrackingJdbcConnection.this;
            }

            @Override
            public int getDriverMajorVersion() {
                return target.getDriverMajorVersion();
            }

            @Override
            public int getDriverMinorVersion() {
                return target.getDriverMinorVersion();
            }

            @Override
            public <T> T unwrap(Class<T> type) throws SQLException {
                return type.isInstance(this) ? type.cast(this) : metaData().unwrap(type);
            }

            @Override
            public boolean isWrapperFor(Class<?> type) throws SQLException {
                return type.isInstance(this) || metaData().isWrapperFor(type);
            }

            @Override
            public String toString() {
                return claimed.get() ? "RetiredDatabaseMetaData" : target.toString();
            }
        }

        private final class OwnedRows extends ForwardingResultSet {
            private final ResultSet cursor;
            private final Statement statement;

            private OwnedRows(ResultSet cursor, Statement statement) {
                this.cursor = cursor;
                this.statement = statement;
            }

            @Override
            ResultSet rows() throws SQLException {
                return requireActive(cursor);
            }

            @Override
            public void close() throws SQLException {
                if (!claimed.get()) {
                    cursor.close();
                }
            }

            @Override
            public boolean isClosed() throws SQLException {
                return claimed.get() || cursor.isClosed();
            }

            @Override
            @SuppressFBWarnings(
                    value = "EI_EXPOSE_REP",
                    justification = "JDBC ResultSet.getStatement() must return its owning Statement handle.")
            public Statement getStatement() throws SQLException {
                if (statement != null) {
                    rows();
                    return statement;
                }
                return ownedStatement(rows().getStatement());
            }

            @Override
            public <T> T unwrap(Class<T> type) throws SQLException {
                return type.isInstance(this) ? type.cast(this) : rows().unwrap(type);
            }

            @Override
            public boolean isWrapperFor(Class<?> type) throws SQLException {
                return type.isInstance(this) || rows().isWrapperFor(type);
            }

            @Override
            public String toString() {
                return claimed.get() ? "RetiredResultSet" : cursor.toString();
            }
        }

        private void evict() {
            if (!claimed.compareAndSet(false, true)) {
                throw new IllegalStateException("Lease is already closed");
            }
            try {
                CarlosHikariPoolBridge.evict(ownerPool.hikariDataSource.get(), pooledConnection);
            } catch (RuntimeException | Error failure) {
                // Preserve the caller's ability to abort when invalidation failed.
                discardOnly = true;
                releaseForRecovery(failure);
                throw failure;
            }
            untrackAfterClose();
        }

        private void closeQuarantined(Connection target) throws SQLException {
            HikariDataSource pool = ownerPool.hikariDataSource.get();
            try {
                if (!CarlosHikariPoolBridge.tryEvict(pool, pooledConnection) && !target.isClosed()) {
                    target.abort(Runnable::run);
                }
            } catch (SQLException | RuntimeException | Error failure) {
                if (isDelegateClosedAfterFailure(target, failure)) {
                    untrackAfterClose();
                } else {
                    releaseForRecovery(failure);
                }
                throw failure;
            }
            untrackAfterClose();
        }

        @Override
        public void close() throws SQLException {
            synchronized (closeLock) {
                if (!claimed.compareAndSet(false, true)) {
                    closeRequested = true;
                    return;
                }
                if (discardOnly) {
                    closeQuarantined(delegate);
                    return;
                }
                Connection target = delegate;
                try {
                    if (ownerPool == null || target != pooledConnection) {
                        target.close();
                    } else {
                        ownerPool.returnPolicy.close(target);
                    }
                } catch (SQLException | RuntimeException | Error failure) {
                    if (isDelegateClosedAfterFailure(target, failure) || discardAfterFailure(failure)) {
                        untrackAfterClose();
                    } else {
                        releaseForRecovery(failure);
                    }
                    throw failure;
                }
                untrackAfterClose();
            }
        }

        // A guard may fail before invoking Hikari.close(). The session is still
        // checked out in that case. Never return it with uncertain driver state.
        private boolean discardAfterFailure(Throwable failure) {
            if (ownerPool == null) {
                return false;
            }
            HikariDataSource pool = ownerPool.hikariDataSource.get();
            try {
                if (CarlosHikariPoolBridge.tryEvict(pool, pooledConnection)) {
                    return true;
                }
            } catch (RuntimeException | Error evictionFailure) {
                discardOnly = true;
                if (failure != evictionFailure) {
                    failure.addSuppressed(evictionFailure);
                }
                return false;
            }
            if ((pool == null || pool.isClosed())
                    && CarlosHikariPoolBridge.isHikariProxy(pooledConnection)) {
                try {
                    pooledConnection.abort(Runnable::run);
                    return true;
                } catch (SQLException | RuntimeException | Error abortFailure) {
                    discardOnly = true;
                    if (failure != abortFailure) {
                        failure.addSuppressed(abortFailure);
                    }
                }
            }
            return false;
        }

        private boolean isDelegateClosedAfterFailure(Connection target, Throwable failure) {
            try {
                return target.isClosed();
            } catch (SQLException | RuntimeException | Error statusFailure) {
                if (failure != statusFailure) failure.addSuppressed(statusFailure);
                return false;
            }
        }

        private void releaseForRecovery(Throwable failure) {
            if (isPoolWrapper(this)) {
                synchronized (DIAGNOSTICS_LOCK) {
                    if (acquisitionTraces.containsKey(this)) {
                        failedCloseRecoveryLeases.add(this);
                    }
                }
            }
            synchronized (closeLock) {
                claimed.set(false);
                if (closeRequested) {
                    closeRequested = false;
                    try {
                        close();
                    } catch (SQLException | RuntimeException | Error retryFailure) {
                        if (failure != retryFailure) failure.addSuppressed(retryFailure);
                    }
                }
            }
        }

        private void untrackAfterClose() {
            delegate = RETIRED;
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
            delegate.clearWarnings();
        }

        @Override
        public void commit() throws SQLException {
            delegate.commit();
        }

        @Override
        public Array createArrayOf(String typeName, Object[] elements) throws SQLException {
            return delegate.createArrayOf(typeName, elements);
        }

        @Override
        public Blob createBlob() throws SQLException {
            return delegate.createBlob();
        }

        @Override
        public Clob createClob() throws SQLException {
            return delegate.createClob();
        }

        @Override
        public NClob createNClob() throws SQLException {
            return delegate.createNClob();
        }

        @Override
        public SQLXML createSQLXML() throws SQLException {
            return delegate.createSQLXML();
        }

        @Override
        public Statement createStatement() throws SQLException {
            return ownedStatement(delegate.createStatement());
        }

        @Override
        public Statement createStatement(int resultSetType, int resultSetConcurrency, int resultSetHoldability) throws SQLException {
            return ownedStatement(delegate.createStatement(resultSetType, resultSetConcurrency, resultSetHoldability));
        }

        @Override
        public Statement createStatement(int resultSetType, int resultSetConcurrency) throws SQLException {
            return ownedStatement(delegate.createStatement(resultSetType, resultSetConcurrency));
        }

        @Override
        public Struct createStruct(String typeName, Object[] attributes) throws SQLException {
            return delegate.createStruct(typeName, attributes);
        }

        @Override
        public boolean getAutoCommit() throws SQLException {
            return delegate.getAutoCommit();
        }

        @Override
        public String getCatalog() throws SQLException {
            return delegate.getCatalog();
        }

        @Override
        public Properties getClientInfo() throws SQLException {
            return delegate.getClientInfo();
        }

        @Override
        public String getClientInfo(String name) throws SQLException {
            return delegate.getClientInfo(name);
        }

        @Override
        public int getHoldability() throws SQLException {
            return delegate.getHoldability();
        }

        @Override
        public DatabaseMetaData getMetaData() throws SQLException {
            return ownedMetaData(delegate.getMetaData());
        }

        @Override
        public int getTransactionIsolation() throws SQLException {
            return delegate.getTransactionIsolation();
        }

        @Override
        public Map<String, Class<?>> getTypeMap() throws SQLException {
            return delegate.getTypeMap();
        }

        @Override
        public SQLWarning getWarnings() throws SQLException {
            return delegate.getWarnings();
        }

        @Override
        public boolean isClosed() throws SQLException {
            return delegate.isClosed();
        }

        @Override
        public boolean isReadOnly() throws SQLException {
            return delegate.isReadOnly();
        }

        @Override
        public boolean isValid(int timeout) throws SQLException {
            return delegate.isValid(timeout);
        }

        @Override
        public boolean isWrapperFor(Class<?> iface) throws SQLException {
            if (iface.isInstance(this)) {
                return true;
            }
            return delegate.isWrapperFor(iface);
        }

        @Override
        public String nativeSQL(String sql) throws SQLException {
            return delegate.nativeSQL(sql);
        }

        @Override
        public CallableStatement prepareCall(String sql, int resultSetType, int resultSetConcurrency, int resultSetHoldability) throws SQLException {
            return ownedCallableStatement(delegate.prepareCall(sql, resultSetType, resultSetConcurrency, resultSetHoldability));
        }

        @Override
        public CallableStatement prepareCall(String sql, int resultSetType, int resultSetConcurrency) throws SQLException {
            return ownedCallableStatement(delegate.prepareCall(sql, resultSetType, resultSetConcurrency));
        }

        @Override
        public CallableStatement prepareCall(String sql) throws SQLException {
            return ownedCallableStatement(delegate.prepareCall(sql));
        }

        @Override
        public PreparedStatement prepareStatement(String sql, int resultSetType, int resultSetConcurrency, int resultSetHoldability) throws SQLException {
            return ownedPreparedStatement(delegate.prepareStatement(sql, resultSetType, resultSetConcurrency, resultSetHoldability));
        }

        @Override
        public PreparedStatement prepareStatement(String sql, int resultSetType, int resultSetConcurrency) throws SQLException { // nosemgrep: hibernate-sqli -- JDBC connection wrapper delegates to underlying connection; not the source of SQL construction
            return ownedPreparedStatement(delegate.prepareStatement(sql, resultSetType, resultSetConcurrency)); // codeql[java/sql-injection] — JDBC connection pool wrapper; delegates to underlying connection
        }

        @Override
        public PreparedStatement prepareStatement(String sql, int autoGeneratedKeys) throws SQLException {
            return ownedPreparedStatement(delegate.prepareStatement(sql, autoGeneratedKeys));
        }

        @Override
        public PreparedStatement prepareStatement(String sql, int[] columnIndexes) throws SQLException {
            return ownedPreparedStatement(delegate.prepareStatement(sql, columnIndexes));
        }

        @Override
        public PreparedStatement prepareStatement(String sql, String[] columnNames) throws SQLException {
            return ownedPreparedStatement(delegate.prepareStatement(sql, columnNames));
        }

        @Override
        public PreparedStatement prepareStatement(String sql) throws SQLException { // nosemgrep: hibernate-sqli -- JDBC connection wrapper delegates to underlying connection; not the source of SQL construction
            return ownedPreparedStatement(delegate.prepareStatement(sql)); // codeql[java/sql-injection] — JDBC connection pool wrapper; delegates to underlying connection
        }

        @Override
        public void releaseSavepoint(Savepoint savepoint) throws SQLException {
            delegate.releaseSavepoint(savepoint);
        }

        @Override
        public void rollback() throws SQLException {
            delegate.rollback();
        }

        @Override
        public void rollback(Savepoint savepoint) throws SQLException {
            delegate.rollback(savepoint);
        }

        @Override
        public void setAutoCommit(boolean autoCommit) throws SQLException {
            delegate.setAutoCommit(autoCommit);
        }

        @Override
        public void setCatalog(String catalog) throws SQLException {
            delegate.setCatalog(catalog);
        }

        @Override
        public void setClientInfo(Properties properties) throws SQLClientInfoException {
            delegate.setClientInfo(properties);
        }

        @Override
        public void setClientInfo(String name, String value) throws SQLClientInfoException {
            delegate.setClientInfo(name, value);
        }

        @Override
        public void setHoldability(int holdability) throws SQLException {
            delegate.setHoldability(holdability);
        }

        @Override
        public void setReadOnly(boolean readOnly) throws SQLException {
            delegate.setReadOnly(readOnly);
        }

        @Override
        public Savepoint setSavepoint() throws SQLException {
            return delegate.setSavepoint();
        }

        @Override
        public Savepoint setSavepoint(String name) throws SQLException {
            return delegate.setSavepoint(name);
        }

        @Override
        public void setTransactionIsolation(int level) throws SQLException {
            delegate.setTransactionIsolation(level);
        }

        @Override
        public void setTypeMap(Map<String, Class<?>> map) throws SQLException {
            delegate.setTypeMap(map);
        }

        @Override
        public <T> T unwrap(Class<T> iface) throws SQLException {
            if (iface.isInstance(this)) {
                return iface.cast(this);
            }
            if (iface == CdsBinaryReads.Capability.class) {
                var capability = delegate.unwrap(CdsBinaryReads.Capability.class);
                return iface.cast((CdsBinaryReads.Capability) sql ->
                        ownedPreparedStatement(requireActive(capability).prepareCdsBinaryRead(sql)));
            }
            return delegate.unwrap(iface);
        }

        @Override
        public int getNetworkTimeout() throws SQLException {
            return delegate.getNetworkTimeout();
        }

        @Override
        public void setNetworkTimeout(Executor executor, int milliseconds) throws SQLException {
            delegate.setNetworkTimeout(executor, milliseconds);
        }

        @Override
        public void abort(Executor executor) throws SQLException {
            if (!claimed.compareAndSet(false, true)) {
                return;
            }
            Connection target = delegate;
            try {
                target.abort(executor);
                if (ownerPool != null) {
                    CarlosHikariPoolBridge.tryEvict(ownerPool.hikariDataSource.get(), pooledConnection);
                }
            } catch (SQLException | RuntimeException | Error failure) {
                if (isDelegateClosedAfterFailure(target, failure) || discardAfterFailure(failure)) {
                    untrackAfterClose();
                } else {
                    releaseForRecovery(failure);
                }
                throw failure;
            }
            untrackAfterClose();
        }

        @Override
        public String getSchema() throws SQLException {
            return delegate.getSchema();
        }

        @Override
        public void setSchema(String schema) throws SQLException {
            delegate.setSchema(schema);
        }

        @Override
        public void beginRequest() throws SQLException {
            delegate.beginRequest();
        }

        @Override
        public void endRequest() throws SQLException {
            delegate.endRequest();
        }

        @Override
        public void setShardingKey(java.sql.ShardingKey key) throws SQLException {
            delegate.setShardingKey(key);
        }

        @Override
        public void setShardingKey(java.sql.ShardingKey key, java.sql.ShardingKey superKey) throws SQLException {
            delegate.setShardingKey(key, superKey);
        }

        @Override
        public boolean setShardingKeyIfValid(java.sql.ShardingKey key, int timeout) throws SQLException {
            return delegate.setShardingKeyIfValid(key, timeout);
        }

        @Override
        public boolean setShardingKeyIfValid(java.sql.ShardingKey key, java.sql.ShardingKey superKey, int timeout)
                throws SQLException {
            return delegate.setShardingKeyIfValid(key, superKey, timeout);
        }
    }
}
