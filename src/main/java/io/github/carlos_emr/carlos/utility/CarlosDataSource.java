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
import java.lang.ref.WeakReference;
import java.lang.reflect.Proxy;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.Driver;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLClientInfoException;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.Statement;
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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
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
    private static final int DEFAULT_REPORT_MAX_ACTIVE = 4;
    private static final int DEFAULT_REPORT_MAX_WAITING = 20;

    private final AtomicReference<io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionState> cdsAdmissionState = new AtomicReference<>();
    private volatile boolean cdsMetadataGuardReady;
    private volatile boolean boundedCdsConnections;
    private final AtomicReference<HikariDataSource> hikariDataSource = new AtomicReference<>();
    private final Object poolInitLock = new Object();
    private volatile CarlosHikariPoolBridge.PoolSettings frozenSettings;
    private volatile boolean closed;

    // The same monitor gates pool publication, handoff and shutdown. Request
    // detachment and optional diagnostic traces never change this inventory.
    private final Set<TrackingJdbcConnection> outstanding = new HashSet<>();
    private int returningCheckouts;
    private final AtomicLong checkoutTimeouts = new AtomicLong();
    private final AtomicLong discardFailures = new AtomicLong();
    private final CompletableFuture<Void> shutdown = new CompletableFuture<>();
    private static final long SHUTDOWN_WAIT_SECONDS = 5;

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
    private boolean captureAcquisitionTraces = true;

    private final CarlosConnectionCheckout checkout = new CarlosConnectionCheckout();
    private final CarlosHikariPoolBridge.ReturnPolicy returnPolicy = new CarlosHikariPoolBridge.ReturnPolicy();
    private int validationSeconds = 5;
    private boolean testOnBorrow;

    // Standard DataSource metadata
    private final AtomicReference<PrintWriter> logWriter = new AtomicReference<>();

    private void requireUninitialized(String setting) {
        if (frozenSettings != null || reports != null || closed) {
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
     * Values in that form are literal, including spaces in credentials. The
     * spaced form {@code key = value} trims padding around the value.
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
            int eq = entry.indexOf('=');
            if (eq <= 0) continue;
            String key = entry.substring(0, eq).trim();
            if (key.isEmpty()) continue;
            String value = entry.substring(eq + 1);
            if (Character.isWhitespace(entry.charAt(eq - 1))) value = value.trim();
            this.connectionProperties.setProperty(key, value);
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

    private int reportMaxActive = DEFAULT_REPORT_MAX_ACTIVE;
    private int reportMaxWaiting = DEFAULT_REPORT_MAX_WAITING;
    private ReportConnectionGate reports;

    /**
     * Sets how many report sessions this node may open besides the clinical pool, before first use.
     *
     * @param limit String the setting's own text, a number from 1 to 64. Blank keeps the default of
     *        {@value #DEFAULT_REPORT_MAX_ACTIVE}, and so does any other text, with a warning
     * @throws IllegalStateException if the source is already initialized or closed
     */
    public synchronized void setReportMaxActive(String limit) {
        requireUninitialized("Report connection limit");
        reportMaxActive = reportLimit("db_report_max_active", limit, 1, 64, DEFAULT_REPORT_MAX_ACTIVE);
    }

    /**
     * Sets how many new reports may wait in line while every report session is in use, before first use.
     * Each one keeps a web request open, so the maximum stays well below Tomcat's 200 request threads.
     *
     * @param limit String the setting's own text, a number from 0 to 100; 0 refuses instead of waiting. Blank
     *        keeps the default of {@value #DEFAULT_REPORT_MAX_WAITING}, and so does any other text, with a warning
     * @throws IllegalStateException if the source is already initialized or closed
     */
    public synchronized void setReportMaxWaiting(String limit) {
        requireUninitialized("Report waiting limit");
        reportMaxWaiting = reportLimit("db_report_max_waiting", limit, 0, 100, DEFAULT_REPORT_MAX_WAITING);
    }

    // Not named as bean getters, because their setters take the setting's text.
    public synchronized int reportMaxActive() {
        return reportMaxActive;
    }

    public synchronized int reportMaxWaiting() {
        return reportMaxWaiting;
    }

    // A typing mistake in a report limit must not keep the clinic's whole server from starting.
    private static int reportLimit(String setting, String text, int minimum, int maximum, int fallback) {
        if (text == null || text.isBlank()) return fallback;
        int value;
        try {
            value = Integer.parseInt(text.strip());
        } catch (NumberFormatException _) {
            value = minimum - 1;
        }
        if (value >= minimum && value <= maximum) return value;
        logger.warn("Unsupported report limit. Set {} to a number from {} to {}. Using {}={}.",
                setting, minimum, maximum, setting, fallback);
        return fallback;
    }

    private synchronized ReportConnectionGate reports() throws SQLException {
        if (closed) throw new SQLException(CLOSED_DATA_SOURCE_ERROR);
        if (reports == null) {
            reports = new ReportConnectionGate(reportMaxActive, reportMaxWaiting,
                    this::newReportSession, this::initializeReportSession);
        }
        return reports;
    }

    /**
     * Returns this node's report admission and cleanup statistics, initially all zero.
     *
     * @return ReportConnectionGate.Metrics current queue and slot counts plus cumulative events
     */
    public synchronized ReportConnectionGate.Metrics getReportMetrics() {
        return reports == null ? new ReportConnectionGate.Metrics(0, 0, 0, 0, 0, 0) : reports.metrics();
    }

    /**
     * Opens an isolated, abortable session. A thread holding a clinical loan cannot join the queue.
     * Inside a {@link ReportRun}, this lends the session that the report keeps between its queries.
     *
     * @param deadlineNanos long absolute deadline on the {@link System#nanoTime()} clock
     * @return Connection caller-owned session that must be closed, even after abort
     * @throws ReportCapacityException if the slots and the waiting queue are full
     * @throws SQLException on clinical lease conflict, shutdown, timeout or setup failure
     */
    public Connection openReportConnection(long deadlineNanos) throws SQLException {
        return ReportRun.connect(this, deadlineNanos);
    }

    /**
     * Waits until the current {@link ReportRun} has a session for its next query. Does nothing outside a run.
     *
     * @throws ReportCapacityException if this is a new report, and the slots and the waiting queue are full
     * @throws SQLException on clinical lease conflict, shutdown or setup failure, or if no session comes free
     *         in time
     */
    public void awaitReportTurn() throws SQLException {
        ReportRun.awaitTurn(this);
    }

    /** The report queue, for a thread that holds no clinical loan: one that does must not wait in it. */
    ReportConnectionGate reportGate() throws SQLException {
        var owner = currentOwner();
        if (owner != null) {
            synchronized (owner.monitor) {
                if (!owner.ownedConnections.isEmpty()) throw new SQLException("Clinical lease held during report");
            }
        }
        return reports();
    }

    private Connection newReportSession() throws SQLException {
        var factory = createConnectionFactory();
        // A server that is slow to accept logins would otherwise lose its reports but keep its charts.
        int limitMillis = Math.clamp(getMaxWaitMillis(), 1, Integer.MAX_VALUE);
        return factory instanceof CarlosDriverConnectionFactory driverFactory
                ? driverFactory.createConnection(limitMillis) : factory.createConnection();
    }

    private Connection initializeReportSession(Connection raw, java.util.function.BooleanSupplier cancelled)
            throws SQLException {
        CarlosHikariPoolBridge.initializeSession(raw, getConnectionInitSqls(), cancelled);
        if (cancelled.getAsBoolean()) throw new java.sql.SQLTimeoutException("Report setup cancelled");
        if (!raw.getAutoCommit()) raw.setAutoCommit(true);
        int isolation = getDefaultTransactionIsolation();
        if (isolation >= 0 && raw.getTransactionIsolation() != isolation) raw.setTransactionIsolation(isolation);
        var state = cdsAdmissionState.get();
        return state != null || cdsMetadataGuardReady
                ? io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionGuard.wrap(raw, state)
                : raw;
    }

    public synchronized int getMaxTotal() {
        return maxTotal > 0 ? maxTotal : CarlosHikariPoolBridge.DEFAULT_MAX_POOL_SIZE;
    }

    public synchronized void setMaxTotal(int maxTotal) {
        requireUninitialized("Maximum pool size");
        this.maxTotal = maxTotal;
    }

    public synchronized int getMinIdle() {
        return Math.clamp(minIdle, 0, getMaxTotal());
    }

    public synchronized void setMinIdle(int minIdle) {
        requireUninitialized("Minimum idle connections");
        this.minIdle = minIdle;
    }

    public synchronized long getMaxWaitMillis() {
        return CarlosHikariPoolBridge.normalizeConnectionTimeout(maxWaitMillis);
    }

    public synchronized Duration getMaxWaitDuration() {
        return Duration.ofMillis(getMaxWaitMillis());
    }

    public synchronized void setMaxWaitMillis(long maxWaitMillis) {
        requireUninitialized("Checkout timeout");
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
        requireUninitialized("Connection lifetime");
        this.maxLifetimeMillis = CarlosHikariPoolBridge.normalizeLifetime(maxLifetimeMillis);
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
        return CarlosHikariPoolBridge.normalizeKeepalive(keepaliveTimeMillis, maxLifetimeMillis);
    }

    /**
     * Sets HikariCP's leak detection threshold in milliseconds (0 disables).
     *
     * @param leakDetectionThresholdMillis threshold in milliseconds before logging a leak warning
     */
    public synchronized void setLeakDetectionThresholdMillis(long leakDetectionThresholdMillis) {
        requireUninitialized("Leak detection threshold");
        this.leakDetectionThresholdMillis = leakDetectionThresholdMillis;
    }

    public synchronized long getLeakDetectionThresholdMillis() {
        return CarlosHikariPoolBridge.normalizeLeakDetection(leakDetectionThresholdMillis, maxLifetimeMillis);
    }

    /**
     * Controls whether {@link #getConnection()} captures {@link Thread#getStackTrace()} on every
     * checkout for {@link #logDebugMapToError()}. Disable in production (default in
     * {@code spring_jpa.xml}) to avoid a stack walk on every connection borrow while relying on
     * HikariCP's {@code leakDetectionThreshold}.
     *
     * @param captureAcquisitionTraces {@code true} to record stack traces on each checkout
     */
    public synchronized void setCaptureAcquisitionTraces(boolean captureAcquisitionTraces) {
        requireUninitialized("Acquisition traces");
        this.captureAcquisitionTraces = captureAcquisitionTraces;
    }

    public synchronized boolean isCaptureAcquisitionTraces() {
        return captureAcquisitionTraces;
    }

    public synchronized void setValidationQueryTimeout(Duration duration) {
        requireUninitialized("Validation timeout");
        Objects.requireNonNull(duration, "Validation timeout must not be null");
        if (duration.toSeconds() <= 0) {
            throw new IllegalArgumentException("Validation timeout must be positive");
        }
        this.validationSeconds = Math.toIntExact(duration.toSeconds());
    }

    public synchronized Duration getValidationQueryTimeoutDuration() {
        return Duration.ofSeconds(validationSeconds);
    }

    public synchronized void setTestOnBorrow(boolean enabled) {
        requireUninitialized("Checkout validation");
        testOnBorrow = enabled;
    }

    public synchronized boolean isTestOnBorrow() {
        return testOnBorrow;
    }

    // Freeze before dispatching the first checkout. All attempts, including retries
    // after a failed startup, use the same settings and the same caller budget.
    private CarlosHikariPoolBridge.PoolSettings settings() throws SQLException {
        var snapshot = frozenSettings;
        if (snapshot != null) return snapshot;
        synchronized (this) {
            if (closed) throw new SQLException(CLOSED_DATA_SOURCE_ERROR);
            if (frozenSettings == null) {
                Boolean autoCommit = getDefaultAutoCommit();
                frozenSettings = new CarlosHikariPoolBridge.PoolSettings(
                        getMaxTotal(), getMinIdle(), getMaxWaitMillis(), validationSeconds,
                        maxLifetimeMillis, getKeepaliveTimeMillis(), getLeakDetectionThresholdMillis(),
                        autoCommit == null || autoCommit, getDefaultTransactionIsolation(),
                        connectionInitSqls, testOnBorrow, captureAcquisitionTraces);
                if (maxTotal != frozenSettings.maxPoolSize() || maxWaitMillis != frozenSettings.connectionTimeoutMs()) {
                    logger.warn("Unsupported JDBC limits. Set db_max_active to at least 1 and db_max_wait to at least "
                            + "250 ms. Using db_max_active={} and db_max_wait={} ms.",
                            frozenSettings.maxPoolSize(), frozenSettings.connectionTimeoutMs());
                }
            }
            return frozenSettings;
        }
    }

    protected DataSource createDataSource() throws SQLException {
        HikariDataSource existing = existingOpenPool();
        if (existing != null) return existing;

        synchronized (poolInitLock) {
            existing = existingOpenPool();
            if (existing != null) return existing;
            var snapshot = settings();
            HikariDataSource created = CarlosHikariPoolBridge.createPool(
                    createConnectionFactory(), snapshot, returnPolicy);
            synchronized (this) {
                if (!closed) {
                    hikariDataSource.set(created);
                    return created;
                }
            }
            created.close();
            throw new SQLException(CLOSED_DATA_SOURCE_ERROR);
        }
    }

    private HikariDataSource existingOpenPool() throws SQLException {
        HikariDataSource existing = hikariDataSource.get();
        if (closed) throw new SQLException(CLOSED_DATA_SOURCE_ERROR);
        return existing;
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

    /** Pool wait and validation timeouts seen by callers since this bean was created. */
    public long getCheckoutTimeoutCount() {
        return checkoutTimeouts.get();
    }

    /** Failed discard operations, including attempts that a subsequent retry recovered. */
    public long getDiscardFailureCount() {
        return discardFailures.get();
    }

    public synchronized boolean isClosed() {
        HikariDataSource pool = hikariDataSource.get();
        return closed || (pool != null && pool.isClosed());
    }

    @Override
    public void close() throws SQLException {
        CompletableFuture<Void> completion;
        synchronized (this) {
            if (!closed) {
                closed = true;
                // A cold initializer still owns its unpublished pool. It will
                // see closed and dispose of the pool when the driver returns.
                if (hikariDataSource.get() == null && outstanding.isEmpty() && returningCheckouts == 0) {
                    shutdown.complete(null);
                } else {
                    Thread.startVirtualThread(this::drainPool);
                }
            }
            completion = reports == null ? shutdown : CompletableFuture.allOf(shutdown, reports.shutdown());
        }
        try {
            // A stuck driver must not hold up destruction of other Spring beans.
            // The drain retains ownership after the caller's deadline.
            completion.get(SHUTDOWN_WAIT_SECONDS, TimeUnit.SECONDS);
        } catch (TimeoutException timeout) {
            throw new java.sql.SQLTimeoutException("JDBC shutdown incomplete, cleanup still running", timeout);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new SQLException("Interrupted waiting for JDBC shutdown", interrupted);
        } catch (ExecutionException failed) {
            throw CarlosConnectionCheckout.unwrapExecutionFailure(failed.getCause(), "JDBC shutdown failed");
        }
    }

    private void drainPool() {
        Throwable failure = null;
        try {
            TrackingJdbcConnection lease;
            while ((lease = claimForShutdown()) != null) {
                try {
                    lease.terminatePhysicalSession();
                } catch (SQLException | RuntimeException | Error cleanup) {
                    failure = shutdownFailure(failure, cleanup);
                }
                try {
                    // Retire Hikari's entry and cancel its leak task even if
                    // driver cleanup failed. Do not mask the original failure.
                    CarlosHikariPoolBridge.tryEvict(hikariDataSource.get(), lease.pooledConnection);
                } catch (RuntimeException | Error cleanup) {
                    failure = shutdownFailure(failure, cleanup);
                } finally {
                    lease.untrackAfterClose();
                }
            }
            HikariDataSource pool = hikariDataSource.getAndSet(null);
            if (pool != null) pool.close();
        } catch (InterruptedException | RuntimeException | Error cleanup) {
            if (cleanup instanceof InterruptedException) Thread.currentThread().interrupt();
            failure = shutdownFailure(failure, cleanup);
        }
        if (failure == null) shutdown.complete(null);
        else shutdown.completeExceptionally(failure);
    }

    private Throwable shutdownFailure(Throwable primary, Throwable failure) {
        discardFailures.incrementAndGet();
        if (primary == null) return failure;
        if (primary != failure) primary.addSuppressed(failure);
        return primary;
    }

    private synchronized TrackingJdbcConnection claimForShutdown() throws InterruptedException {
        while (!outstanding.isEmpty() || returningCheckouts != 0) {
            for (TrackingJdbcConnection lease : outstanding) {
                if (lease.claimed.compareAndSet(false, true)) return lease;
            }
            // A return already owns the proxy. Detaching its Hikari entry in
            // the middle of rollback/reset would invalidate the driver's state.
            wait();
        }
        return null;
    }

    private synchronized void released(TrackingJdbcConnection lease) {
        outstanding.remove(lease);
        if (closed) notifyAll();
    }

    private synchronized void retryShutdown() {
        if (closed) notifyAll();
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

    protected CarlosConnectionFactory createConnectionFactory() throws SQLException {
        return connectionFactory(false);
    }

    private CarlosConnectionFactory controlledConnectionFactory() throws SQLException {
        return connectionFactory(true);
    }

    private CarlosConnectionFactory connectionFactory(boolean controlled) throws SQLException {
        Driver configured;
        String className;
        String jdbcUrl;
        boolean bounded;
        Properties props = new Properties();
        synchronized (this) {
            configured = driver;
            className = driverClassName;
            jdbcUrl = url;
            bounded = controlled || boundedCdsConnections;
            props.putAll(connectionProperties);
            if (username != null) props.setProperty("user", username);
            if (password != null) props.setProperty("password", password);
        }
        // Driver discovery, initialization and acceptsURL may block. Shutdown needs this monitor.
        var factory = new CarlosDriverConnectionFactory(resolveDriver(configured, className, jdbcUrl), jdbcUrl, props);
        return bounded ? CdsJdbcConnectionTimeouts.bounded(factory) : factory;
    }

    private static Driver resolveDriver(Driver driver, String driverClassName, String url) throws SQLException {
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
                return requireMatchingDriver(registered, url);
            }
        }
        // A named driver in WEB-INF/lib may have no service descriptor, or Tomcat
        // may already have discovered drivers before this webapp was deployed.
        try {
            return requireMatchingDriver(loadConfiguredDriver(driverClassName).getConstructor().newInstance(), url);
        } catch (ReflectiveOperationException | ClassCastException | LinkageError failure) {
            throw new SQLException("Cannot load the configured JDBC driver", "08001", failure);
        }
    }

    private static Class<? extends Driver> loadConfiguredDriver(String driverClassName) throws ClassNotFoundException {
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

    private static Driver requireMatchingDriver(Driver configured, String url) throws SQLException {
        if (!configured.acceptsURL(url)) {
            throw new SQLException("Configured JDBC driver does not accept the JDBC URL", "08001");
        }
        return configured;
    }

    /** New CDS metadata stays lossless before maintenance activation; ordinary SQL is unchanged. */
    public synchronized void enableCdsMetadataGuard() {
        if (closed) {
            throw new IllegalStateException("DataSource is closed");
        }
        if (getNumActive() != 0 || !outstanding.isEmpty() || getReportMetrics().active() != 0) {
            throw new IllegalStateException("CDS metadata guard initialization requires a drained connection pool");
        }
        cdsMetadataGuardReady = true;
    }

    /** Installed after the schema boot gate and before the EntityManagerFactory starts. */
    public synchronized void installCdsAdmissionState(io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionState state) {
        Objects.requireNonNull(state);
        if (closed) {
            throw new IllegalStateException("DataSource is closed");
        }
        if (cdsAdmissionState.get() != null) {
            throw new IllegalStateException("CDS admission is already initialized");
        }
        if (getNumActive() != 0 || !outstanding.isEmpty() || getReportMetrics().active() != 0) {
            throw new IllegalStateException("CDS admission initialization requires a drained connection pool");
        }
        cdsAdmissionState.set(state);
    }

    public io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionState getCdsAdmissionState() {
        return cdsAdmissionState.get();
    }

    /** Uses the configured driver/credentials directly, outside the connection pool. */
    public Connection openUnpooledCdsMaintenanceConnection() throws SQLException {
        if (isClosed()) {
            throw new SQLException("Data source closed", SQL_STATE_CONNECTION_CLOSED);
        }
        Connection connection = controlledConnectionFactory().createConnection();
        if (isClosed()) {
            try (connection) {
                throw new SQLException("Data source closed", SQL_STATE_CONNECTION_CLOSED);
            }
        }
        return connection;
    }

    /**
     * Ordinary guarded admission for a bounded filesystem operation. Its single physical connection
     * is independent of the pool. Neither SQL nor maintenance privileges escape to callers.
     */
    public io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionGuard.OrdinaryAdmissionLease acquireOrdinaryAdmissionLease() throws SQLException {
        return io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionGuard.ordinaryLease(
                openUnpooledCdsMaintenanceConnection(), cdsAdmissionState.get());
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
    // An async close cannot clear the borrowing worker's ThreadLocal. Avoid pinning
    // the webapp class loader to a container thread after its last lease retires.
    private static final ThreadLocal<WeakReference<OwnerState>> connections = new ThreadLocal<>();
    // Only owners with outstanding leases need shutdown cleanup. Workers can exit
    // after try-with-resources without ever passing through the request filter.
    private static final Set<OwnerState> trackedThreadConnectionSets = ConcurrentHashMap.newKeySet();

    private static OwnerState currentOwner() {
        WeakReference<OwnerState> owner = connections.get();
        return owner == null ? null : owner.get();
    }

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

    /**
     * Checks whether a pooled lease has been quarantined for discard after an eviction failure.
     *
     * @param connection the JDBC connection to check
     * @return whether the connection is a quarantined lease that must not commit or execute SQL
     */
    public static boolean isConnectionQuarantined(Connection connection) {
        return connection instanceof TrackingJdbcConnection tracked && tracked.discardOnly;
    }

    // trackConnection creates this exact type. Keep callers' hashCode/equals outside the lock.
    private static boolean isPoolWrapper(Connection connection) {
        return connection != null && connection.getClass() == TrackingJdbcConnection.class;
    }

    static Connection trackConnection(Connection c) {
        return trackConnection(c, null, true);
    }

    private static TrackingJdbcConnection trackConnection(
            Connection c, CarlosDataSource ownerPool, boolean captureTrace) {
        OwnerState threadConnections = currentOwner();
        if (threadConnections == null) {
            threadConnections = new OwnerState();
            connections.set(new WeakReference<>(threadConnections));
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
        OwnerState threadConnections = currentOwner();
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
            // The pool drain owns outstanding leases even after close() times out.
            // Re-entering a stalled return here would block webapp shutdown on closeLock.
            if (c instanceof TrackingJdbcConnection lease && lease.ownerPool != null && lease.ownerPool.closed) {
                continue;
            }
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
        var settings = settings();
        Connection pooled;
        try {
            pooled = checkout.borrow(
                    this, settings.connectionTimeoutMs(), settings.testOnBorrow(), settings.validationSeconds());
        } catch (CarlosConnectionCheckout.CheckoutTimeout timeout) {
            checkoutTimeouts.incrementAndGet();
            throw timeout.failure;
        } catch (java.sql.SQLTimeoutException timeout) {
            checkoutTimeouts.incrementAndGet();
            throw timeout;
        }
        boolean handedOff = false;
        try {
            synchronized (this) {
                // Checkout can outlive shutdown. Never publish an unowned loan
                // between the final snapshot of this pool and Hikari.close().
                if (closed) throw new SQLException(CLOSED_DATA_SOURCE_ERROR);
                var tracked = trackConnection(pooled, this, settings.captureAcquisitionTraces());
                outstanding.add(tracked);
                handedOff = true;
                return tracked;
            }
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

    private void recordCleanupFailure(SQLException primary, Exception failure) {
        discardFailures.incrementAndGet();
        if (primary == null) {
            logger.warn("Failed to discard unhanded JDBC connection ({})", failure.getClass().getSimpleName());
        } else if (primary != failure) {
            primary.addSuppressed(failure);
        }
    }

    /** Returns a late healthy checkout to the pool, evicting only if close fails. */
    void returnOrEvict(Connection candidate) {
        boolean returning;
        synchronized (this) {
            returning = !closed;
            if (returning) returningCheckouts++;
        }
        if (!returning) {
            evictOrClose(candidate, null);
            return;
        }
        try {
            returnPolicy.close(candidate);
        } catch (SQLException | RuntimeException | Error closeFailure) {
            // A physical session check may fail before Hikari sees the close.
            evictOrClose(candidate, null);
            if (closeFailure instanceof Error fatal) throw fatal;
            logger.warn("Failed to return late JDBC connection ({})", closeFailure.getClass().getSimpleName());
        } finally {
            synchronized (this) {
                returningCheckouts--;
                if (closed) notifyAll();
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
    public static class TrackingJdbcConnection extends ForwardingConnection {

        static final Connection RETIRED = (Connection) Proxy.newProxyInstance(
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
        // Checked lock-free on active-lease reads as well as during close/recovery.
        // A failed discard can leave advisory locks on the session, so callers may not
        // reuse the session and request cleanup must retry eviction.
        private volatile boolean discardOnly;
        private volatile Connection delegate;
        private final Connection pooledConnection;
        private final CarlosDataSource ownerPool;
        private final OwnerState ownerConnections;
        // Native CDS reads use Connector/J directly, outside Hikari's statement list.
        // Allocate only for leases using that capability. Guarded by closeLock.
        private Set<PreparedStatement> binaryReads;
        // Metadata cursors can have no backing statement for Hikari to close.
        private Set<ResultSet> metadataRows;
        // Connector/J can buffer an unread stream on statement close, rollback or ping.
        // Close the current cursor of each statement first. Guarded by closeLock.
        private Map<Statement, ResultSet> statementRows;

        public TrackingJdbcConnection(Connection connection) {
            this(connection, null, currentOwner());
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

        private boolean isRetired() {
            return claimed.get() || discardOnly;
        }

        private <T> T requireActive(T target) throws SQLException {
            if (isRetired()) {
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

        private PreparedStatement prepareBinaryRead(CdsBinaryReads.Capability capability, String sql)
                throws SQLException {
            synchronized (closeLock) {
                var target = requireActive(capability).prepareCdsBinaryRead(sql);
                if (binaryReads == null) binaryReads = Collections.newSetFromMap(new IdentityHashMap<>());
                binaryReads.add(target);
                return new OwnedPreparedStatement(target) {
                    @Override
                    public void close() throws SQLException {
                        synchronized (closeLock) {
                            if (isRetired() || !binaryReads.contains(target)) return;
                            super.close();
                            binaryReads.remove(target);
                        }
                    }
                };
            }
        }

        private CallableStatement ownedCallableStatement(CallableStatement target) {
            return shouldWrapOwned(target) ? new OwnedCallableStatement(target) : target;
        }

        private DatabaseMetaData ownedMetaData(DatabaseMetaData target) {
            return shouldWrapOwned(target) ? new OwnedMetaData(target) : target;
        }

        final ResultSet ownedRows(ResultSet rows, Statement owner) throws SQLException {
            if (rows == null) return null;
            synchronized (closeLock) {
                if (isRetired()) {
                    try (rows) {
                        throw new SQLException("JDBC connection is closed", SQL_STATE_CONNECTION_CLOSED);
                    }
                }
                if (owner == null) {
                    if (metadataRows == null) metadataRows = Collections.newSetFromMap(new IdentityHashMap<>());
                    metadataRows.add(rows);
                } else {
                    if (statementRows == null) statementRows = new IdentityHashMap<>();
                    statementRows.put(owner, rows);
                }
                return new OwnedRows(rows, owner);
            }
        }

        final void closeStatement(ForwardingStatement statement) throws SQLException {
            synchronized (closeLock) {
                if (isRetired()) return;
                ResultSet rows = statementRows == null ? null : statementRows.get(statement);
                if (rows != null) {
                    rows.close();
                    statementRows.remove(statement);
                }
                statement.rawStatement().close();
            }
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
                return isRetired();
            }

            @Override
            TrackingJdbcConnection ownerConnection() {
                return TrackingJdbcConnection.this;
            }
        }

        private class OwnedPreparedStatement extends ForwardingPreparedStatement {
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
                return isRetired();
            }

            @Override
            TrackingJdbcConnection ownerConnection() {
                return TrackingJdbcConnection.this;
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
                return isRetired();
            }

            @Override
            TrackingJdbcConnection ownerConnection() {
                return TrackingJdbcConnection.this;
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
            ResultSet wrapRows(ResultSet rows) throws SQLException {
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
                return isRetired() ? "RetiredDatabaseMetaData" : target.toString();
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
                synchronized (closeLock) {
                    if (isRetired()) return;
                    if (statement != null) {
                        cursor.close();
                        statementRows.remove(statement, cursor);
                    } else if (metadataRows.contains(cursor)) {
                        cursor.close();
                        metadataRows.remove(cursor);
                    }
                }
            }

            @Override
            public boolean isClosed() throws SQLException {
                return isRetired() || cursor.isClosed();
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
                return isRetired() ? "RetiredResultSet" : cursor.toString();
            }
        }

        // Abort before Hikari submits close(): MariaDB marks the session closed before sending
        // QuitPacket, so a later abort could leave advisory locks held. Even a driver Error must
        // allow eviction to free the pool slot before we propagate it.
        private Error abortBeforeEviction(HikariDataSource pool) {
            if (pool == null || pool.isClosed() || !CarlosHikariPoolBridge.isHikariProxy(pooledConnection)) {
                return null;
            }
            try {
                if (!pooledConnection.isClosed()) {
                    Connection physical = pooledConnection.unwrap(Connection.class);
                    if (!physical.isClosed()) physical.abort(Runnable::run);
                }
            } catch (SQLException | RuntimeException failure) {
                logger.debug("Synchronous abort before pool eviction failed ({})", failure.getClass().getSimpleName());
            } catch (Error fatal) {
                return fatal;
            }
            return null;
        }

        private void finishEviction(Error abortFailure) {
            untrackAfterClose();
            if (abortFailure != null) {
                ownerPool.discardFailures.incrementAndGet();
                throw abortFailure;
            }
        }

        private void evict() {
            if (!claimed.compareAndSet(false, true)) {
                throw new IllegalStateException("Lease is already closed");
            }
            Error abortFailure = null;
            try {
                HikariDataSource pool = ownerPool.hikariDataSource.get();
                CarlosHikariPoolBridge.validateEvictable(pool, pooledConnection);
                abortFailure = abortBeforeEviction(pool);
                CarlosHikariPoolBridge.evict(pool, pooledConnection);
            } catch (RuntimeException | Error failure) {
                // Preserve the caller's ability to abort when invalidation failed.
                if (abortFailure != null && abortFailure != failure) failure.addSuppressed(abortFailure);
                ownerPool.discardFailures.incrementAndGet();
                discardOnly = true;
                releaseForRecovery(failure);
                throw failure;
            }
            finishEviction(abortFailure);
        }

        // Shutdown already owns the claim. Discard without restoration SQL
        // or proxy.close(), even for quarantined or detached report sessions.
        private void terminatePhysicalSession() throws SQLException {
            if (!CarlosHikariPoolBridge.isHikariProxy(pooledConnection)) {
                pooledConnection.close();
            } else if (!pooledConnection.isClosed()) {
                // Abort can interrupt a streaming read. Explicit close also
                // covers drivers that accept abort without doing anything.
                try (Connection physical = pooledConnection.unwrap(Connection.class)) {
                    if (!physical.isClosed()) physical.abort(Runnable::run);
                }
            }
        }

        private void closeQuarantined(Connection target) throws SQLException {
            HikariDataSource pool = ownerPool.hikariDataSource.get();
            Error abortFailure = null;
            try {
                abortFailure = abortBeforeEviction(pool);
                boolean evicted = CarlosHikariPoolBridge.tryEvict(pool, pooledConnection);
                if (!evicted && !target.isClosed()) {
                    target.abort(Runnable::run);
                }
            } catch (SQLException | RuntimeException | Error failure) {
                if (abortFailure != null && abortFailure != failure) failure.addSuppressed(abortFailure);
                ownerPool.discardFailures.incrementAndGet();
                if (isDelegateClosedAfterFailure(target, failure)) {
                    untrackAfterClose();
                } else {
                    releaseForRecovery(failure);
                }
                throw failure;
            }
            finishEviction(abortFailure);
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
                    if (statementRows != null) {
                        for (ResultSet rows : statementRows.values()) rows.close();
                        statementRows.clear();
                    }
                    if (metadataRows != null) {
                        for (ResultSet rows : metadataRows) rows.close();
                        metadataRows.clear();
                    }
                    if (binaryReads != null) {
                        for (PreparedStatement statement : binaryReads) statement.close();
                        binaryReads.clear();
                    }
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
                Error abortFailure = abortBeforeEviction(pool);
                if (abortFailure != null && abortFailure != failure) failure.addSuppressed(abortFailure);
                if (CarlosHikariPoolBridge.tryEvict(pool, pooledConnection)) {
                    return true;
                }
            } catch (RuntimeException | Error evictionFailure) {
                ownerPool.discardFailures.incrementAndGet();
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
                    ownerPool.discardFailures.incrementAndGet();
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
                if (ownerPool != null) {
                    ownerPool.retryShutdown();
                }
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
            if (ownerPool != null) ownerPool.released(this);
        }

        @Override
        Connection connection() {
            return isRetired() ? RETIRED : delegate;
        }

        @Override
        public void rollback() throws SQLException {
            try {
                connection().rollback();
            } catch (SQLException failure) {
                throw rollbackFailure(failure);
            }
        }

        @Override
        public void rollback(java.sql.Savepoint savepoint) throws SQLException {
            try {
                connection().rollback(savepoint);
            } catch (SQLException failure) {
                throw rollbackFailure(failure);
            }
        }

        private SQLException rollbackFailure(SQLException failure) {
            // Spring can replace a query's disconnect with the rollback exception.
            // Hikari's already-evicted proxy reports that second error without a state.
            if (failure.getSQLState() == null && CarlosHikariPoolBridge.isHikariProxy(pooledConnection)
                    && isDelegateClosedAfterFailure(pooledConnection, failure)) {
                return new SQLException("JDBC connection is closed", SQL_STATE_CONNECTION_CLOSED, failure);
            }
            return failure;
        }

        @Override
        public Statement createStatement() throws SQLException {
            return ownedStatement(connection().createStatement());
        }

        @Override
        public Statement createStatement(int resultSetType, int resultSetConcurrency, int resultSetHoldability) throws SQLException {
            return ownedStatement(connection().createStatement(resultSetType, resultSetConcurrency, resultSetHoldability));
        }

        @Override
        public Statement createStatement(int resultSetType, int resultSetConcurrency) throws SQLException {
            return ownedStatement(connection().createStatement(resultSetType, resultSetConcurrency));
        }

        @Override
        public DatabaseMetaData getMetaData() throws SQLException {
            return ownedMetaData(connection().getMetaData());
        }

        @Override
        public boolean isClosed() throws SQLException {
            return claimed.get() || delegate.isClosed();
        }

        @Override
        public boolean isWrapperFor(Class<?> iface) throws SQLException {
            if (iface.isInstance(this)) {
                return true;
            }
            Connection active = connection();
            if (iface == CdsBinaryReads.Capability.class && ownerPool != null && active == pooledConnection) {
                return active.isWrapperFor(org.mariadb.jdbc.Connection.class);
            }
            return active.isWrapperFor(iface);
        }

        @Override
        public CallableStatement prepareCall(String sql, int resultSetType, int resultSetConcurrency, int resultSetHoldability) throws SQLException {
            return ownedCallableStatement(connection().prepareCall(sql, resultSetType, resultSetConcurrency, resultSetHoldability));
        }

        @Override
        public CallableStatement prepareCall(String sql, int resultSetType, int resultSetConcurrency) throws SQLException {
            return ownedCallableStatement(connection().prepareCall(sql, resultSetType, resultSetConcurrency));
        }

        @Override
        public CallableStatement prepareCall(String sql) throws SQLException {
            return ownedCallableStatement(connection().prepareCall(sql));
        }

        @Override
        public PreparedStatement prepareStatement(String sql, int resultSetType, int resultSetConcurrency, int resultSetHoldability) throws SQLException {
            return ownedPreparedStatement(connection().prepareStatement(sql, resultSetType, resultSetConcurrency, resultSetHoldability));
        }

        @Override
        public PreparedStatement prepareStatement(String sql, int resultSetType, int resultSetConcurrency) throws SQLException { // nosemgrep: hibernate-sqli -- JDBC connection wrapper delegates to underlying connection; not the source of SQL construction
            return ownedPreparedStatement(connection().prepareStatement(sql, resultSetType, resultSetConcurrency)); // codeql[java/sql-injection] — JDBC connection pool wrapper; delegates to underlying connection
        }

        @Override
        public PreparedStatement prepareStatement(String sql, int autoGeneratedKeys) throws SQLException {
            return ownedPreparedStatement(connection().prepareStatement(sql, autoGeneratedKeys));
        }

        @Override
        public PreparedStatement prepareStatement(String sql, int[] columnIndexes) throws SQLException {
            return ownedPreparedStatement(connection().prepareStatement(sql, columnIndexes));
        }

        @Override
        public PreparedStatement prepareStatement(String sql, String[] columnNames) throws SQLException {
            return ownedPreparedStatement(connection().prepareStatement(sql, columnNames));
        }

        @Override
        public PreparedStatement prepareStatement(String sql) throws SQLException { // nosemgrep: hibernate-sqli -- JDBC connection wrapper delegates to underlying connection; not the source of SQL construction
            return ownedPreparedStatement(connection().prepareStatement(sql)); // codeql[java/sql-injection] — JDBC connection pool wrapper; delegates to underlying connection
        }

        @Override
        public <T> T unwrap(Class<T> iface) throws SQLException {
            if (iface.isInstance(this)) {
                return iface.cast(this);
            }
            Connection active = connection();
            if (iface == CdsBinaryReads.Capability.class) {
                CdsBinaryReads.Capability capability = ownerPool != null && active == pooledConnection
                        && isWrapperFor(iface)
                        ? sql -> CdsBinaryReads.prepareDriver(pooledConnection, sql)
                        : active.unwrap(CdsBinaryReads.Capability.class);
                return iface.cast((CdsBinaryReads.Capability) sql -> prepareBinaryRead(capability, sql));
            }
            return active.unwrap(iface);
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
                if (ownerPool != null) ownerPool.discardFailures.incrementAndGet();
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
}
