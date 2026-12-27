/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariConfigMXBean;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import com.zaxxer.hikari.SQLExceptionOverride;
import com.zaxxer.hikari.pool.HikariPool;
import com.zaxxer.hikari.pool.ProxyConnection;
import java.io.PrintWriter;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.SQLTransientConnectionException;
import java.sql.Statement;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import javax.sql.DataSource;

/**
 * Bridges {@link CarlosDataSource}'s connection factory (including
 * {@link MariaDbJdbcCompatibility} normalization and optional
 * {@link CdsJdbcConnectionTimeouts} bounding) onto a {@link HikariDataSource}
 * connection pool.
 *
 * <p>Default pool lifetimes are aligned with CARLOS's MariaDB {@code wait_timeout = 600}
 * configuration: {@code maxLifetime = 540_000} ms (9 minutes) and
 * {@code keepaliveTime = 120_000} ms (2 minutes), preventing stale-connection errors
 * between borrows. Callers can also request JDBC validation at checkout.</p>
 *
 * @since 2026-12-24
 */
public final class CarlosHikariPoolBridge {

    /** Default pool size when no positive maximum is configured. */
    public static final int DEFAULT_MAX_POOL_SIZE = 32;

    /** Default checkout wait timeout in milliseconds (matches legacy {@code db_max_wait}). */
    public static final long DEFAULT_CONNECTION_TIMEOUT_MS = 20_000L;

    /** Default JDBC4 validation timeout in milliseconds (matches HikariCP default). */
    public static final long DEFAULT_VALIDATION_TIMEOUT_MS = 5_000L;

    /** Default connection max lifetime (9 min), safely below MariaDB's 600 s {@code wait_timeout}. */
    public static final long DEFAULT_MAX_LIFETIME_MS = 540_000L;

    /** Default background keepalive interval (2 min) for idle connections. */
    public static final long DEFAULT_KEEPALIVE_TIME_MS = 120_000L;

    /** Default idle timeout (5 min) when {@code minimumIdle < maximumPoolSize}. */
    public static final long DEFAULT_IDLE_TIMEOUT_MS = 300_000L;

    /** HikariCP's minimum supported connectionTimeout/validationTimeout in milliseconds. */
    private static final long MIN_HIKARI_CONNECTION_TIMEOUT_MS = 250L;

    /** HikariCP's minimum supported non-zero maxLifetime/keepaliveTime in milliseconds. */
    private static final long MIN_HIKARI_LIFETIME_MS = 30_000L;

    /** HikariCP's minimum supported non-zero leakDetectionThreshold in milliseconds. */
    private static final long MIN_HIKARI_LEAK_DETECTION_MS = 2_000L;

    private static final AtomicInteger POOL_SEQUENCE = new AtomicInteger();

    private CarlosHikariPoolBridge() {}

    /**
     * Hikari normally recycles the proxy in a finally block even when rollback or
     * session reset fails with a non-fatal SQL state. Decide before that happens.
     * Only the returning thread and its own pool see this override.
     */
    static final class ReturnPolicy implements SQLExceptionOverride {
        // Set when constructing the pool, before the first connection is published.
        private boolean defaultAutoCommit;
        private HikariDataSource pool;
        private final ScopedValue<Boolean> returning = ScopedValue.newInstance();
        private final ScopedValue<WarmCheckout> warmCheckout = ScopedValue.newInstance();

        @java.lang.Override
        public Override adjudicate(SQLException failure) {
            return returning.isBound() ? Override.MUST_EVICT : Override.CONTINUE_EVICT;
        }

        /**
         * Keep ordinary borrows on the caller thread for Hikari's leak traces and per-thread
         * cache. Only an aged entry's validation and a saturated closer's inline discard
         * require separate workers.
         */
        Connection borrowWarm(
                CarlosDataSource owner, HikariDataSource pool, long timeoutMs, long deadline)
                throws SQLException {
            WarmCheckout checkout = new WarmCheckout(deadline);
            Connection connection = ScopedValue.where(warmCheckout, checkout)
                    .call(() -> {
                        Connection candidate = CarlosHikariPoolBridge.getConnection(pool, timeoutMs);
                        if (checkout.validationError != null) {
                            owner.evictOrClose(candidate, null);
                            throw checkout.validationError;
                        }
                        return candidate;
                    });
            PendingValidation pending = checkout.pending;
            if (pending != null) {
                pending.finishAsync(owner, connection);
                if (pending.cause instanceof InterruptedException) {
                    throw new SQLException(
                            "Interrupted during JDBC checkout",
                            CarlosConnectionCheckout.SQL_STATE_CONNECTION_FAILURE,
                            pending.cause);
                }
                throw new SQLTransientConnectionException(
                        CarlosConnectionCheckout.DEADLINE_EXCEEDED,
                        CarlosConnectionCheckout.SQL_STATE_CONNECTION_FAILURE,
                        pending.cause);
            }
            // A successful handoff from Hikari can race the end of the timed wait.
            if (System.nanoTime() - deadline >= 0L) {
                Thread.startVirtualThread(() -> owner.returnOrEvict(connection));
                throw new SQLTransientConnectionException(
                        CarlosConnectionCheckout.DEADLINE_EXCEEDED,
                        CarlosConnectionCheckout.SQL_STATE_CONNECTION_FAILURE);
            }
            return connection;
        }

        void close(Connection connection) throws SQLException {
            try {
                ScopedValue.where(returning, true).call(() -> {
                    if (connection instanceof ProxyConnection && !connection.isClosed()) {
                        // Hikari misses executeLarge* and unwrapped writes. A vendor
                        // handle can also change auto-commit behind Hikari's cache.
                        // Read the physical state, then reset through the proxy so
                        // rollback happens before any switch back to auto-commit.
                        Connection physical = connection.unwrap(Connection.class);
                        if (physical.isClosed() && tryEvict(pool, connection)) {
                            return null;
                        }
                        if (pool.isClosed()) {
                            closeAfterShutdown(connection, physical);
                            return null;
                        }
                        boolean actual = physical.getAutoCommit();
                        if (!actual) connection.rollback();
                        if (actual != defaultAutoCommit) connection.setAutoCommit(defaultAutoCommit);
                    }
                    connection.close();
                    return null;
                });
            } catch (ResetFailure failure) {
                // Hikari has discarded the session. Preserve the original driver failure.
                if (failure.getCause() instanceof Error error) {
                    throw error;
                }
                if (failure.getCause() instanceof RuntimeException runtime) {
                    throw runtime;
                }
                throw failure;
            }
        }

        private static void closeAfterShutdown(Connection proxy, Connection physical) throws SQLException {
            // Shutdown detaches the pool entry. Some drivers ignore abort, so also
            // close the physical handle. The proxy still owns statements and its leak task.
            try (physical) {
                proxy.close();
            } catch (RuntimeException failure) {
                // Hikari 7.0.2 can attempt to reset a dirty, already detached entry.
                // Its finally block retires the proxy. Only accept that specific failure
                // when both handles closed and no other cleanup failed.
                StackTraceElement[] trace = failure.getStackTrace();
                if (!(failure instanceof NullPointerException) || trace.length == 0
                        || !"com.zaxxer.hikari.pool.PoolBase".equals(trace[0].getClassName())
                        || !"resetConnectionState".equals(trace[0].getMethodName())
                        || failure.getSuppressed().length != 0 || !proxy.isClosed() || !physical.isClosed()) {
                    throw failure;
                }
            }
        }

        /**
         * Hikari catches only SQLException before recycling in finally. Translate
         * unchecked driver failures below Hikari, while the return policy can
         * still evict. Statement execution and row access need no extra wrapper.
         */
        Connection guard(Connection physical) {
            return new ForwardingConnection() {
                @java.lang.Override
                Connection connection() {
                    return physical;
                }

                @java.lang.Override
                SQLException translateUnchecked(Throwable failure) {
                    return returning.isBound() ? new ResetFailure(failure) : null;
                }

                @java.lang.Override
                public boolean isValid(int timeout) throws SQLException {
                    if (!warmCheckout.isBound()) {
                        return super.isValid(timeout);
                    }
                    return warmCheckout.get().validate(physical, timeout);
                }

                @java.lang.Override
                public void setNetworkTimeout(Executor executor, int milliseconds) throws SQLException {
                    if (!warmCheckout.isBound()) {
                        super.setNetworkTimeout(executor, milliseconds);
                        return;
                    }
                    warmCheckout.get().setNetworkTimeout(physical, new NetworkTimeout(executor, milliseconds));
                }

                @java.lang.Override
                public boolean isClosed() throws SQLException {
                    // When Hikari's closer is saturated, it probes isClosed(), sets a
                    // network timeout and closes inline. Defer all three driver calls.
                    return !warmCheckout.isBound() && super.isClosed();
                }

                @java.lang.Override
                public void close() throws SQLException {
                    if (warmCheckout.isBound()) {
                        warmCheckout.get().discardAsync(physical);
                    } else {
                        super.close();
                    }
                }

                @java.lang.Override
                public String toString() {
                    return physical.toString();
                }
            };
        }

        /**
         * Scopes the return-policy override strictly to {@code pooled.close()} when an outer
         * wrapper (such as {@code CdsJdbcAdmissionGuard}) performs its own retryable session
         * restoration before returning the connection to HikariCP.
         */
        Connection guardClose(Connection pooled) {
            return new ForwardingConnection() {
                @java.lang.Override
                Connection connection() {
                    return pooled;
                }

                @java.lang.Override
                public void close() throws SQLException {
                    ReturnPolicy.this.close(pooled);
                }

                @java.lang.Override
                public String toString() {
                    return pooled.toString();
                }
            };
        }

        private static boolean withinDeadline(
                Connection physical, WarmCheckout checkout, Callable<Boolean> action) throws SQLException {
            var result = new CompletableFuture<Boolean>();
            Thread worker = Thread.startVirtualThread(() -> {
                try {
                    result.complete(action.call());
                } catch (Throwable failure) {
                    result.completeExceptionally(failure);
                }
            });
            try {
                boolean valid = result.get(checkout.deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
                // Completion can win the race with a timed wait after the deadline.
                if (System.nanoTime() - checkout.deadline >= 0L) {
                    throw new TimeoutException();
                }
                return valid;
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                worker.interrupt();
                checkout.pending = new PendingValidation(physical, result, interrupted);
                // Let Hikari finish checkout without closing or racing with the in-flight
                // driver call. borrowWarm hands the proxy off asynchronously.
                return true;
            } catch (TimeoutException timeoutExceeded) {
                worker.interrupt();
                checkout.pending = new PendingValidation(physical, result, timeoutExceeded);
                return true;
            } catch (ExecutionException failure) {
                if (failure.getCause() instanceof Error error) {
                    // Hikari only catches Exception. Let it yield the proxy to
                    // borrowWarm for eviction before propagating the driver Error.
                    checkout.validationError = error;
                    return true;
                }
                throw CarlosConnectionCheckout.unwrapExecutionFailure(
                        failure.getCause(), "JDBC validation failed");
            }
        }

        private record NetworkTimeout(Executor executor, int milliseconds) {
            void applyForValidation(Connection physical, long remainingNanos) throws SQLException {
                // Hikari's cached validation timeout may predate a live wait reduction.
                // Preserve JDBC's zero setting and round a sub-millisecond budget up to one.
                long budget = Math.max(1L, TimeUnit.NANOSECONDS.toMillis(remainingNanos));
                physical.setNetworkTimeout(executor, (int) Math.min(milliseconds, budget));
            }

            void apply(Connection physical) throws SQLException {
                physical.setNetworkTimeout(executor, milliseconds);
            }
        }

        private static final class WarmCheckout {
            private final long deadline;
            private PendingValidation pending;
            private Error validationError;
            private NetworkTimeout validationTimeout;
            private boolean valid;

            private WarmCheckout(long deadline) {
                this.deadline = deadline;
            }

            // Hikari brackets its JDBC4 ping with a validation timeout and a restore
            // when the driver supports network timeouts. Both setters can block.
            void setNetworkTimeout(Connection physical, NetworkTimeout change) throws SQLException {
                if (validationTimeout == null) {
                    // Apply the first change on the same worker as the ping.
                    validationTimeout = change;
                    return;
                }
                validationTimeout = null;
                if (pending != null) {
                    pending.restore = change;
                } else if (valid && validationError == null) {
                    withinDeadline(physical, this, () -> {
                        change.apply(physical);
                        return true;
                    });
                }
                // Hikari discards a failed ping immediately. Never leave a worker
                // changing socket options on a connection it is about to close.
            }

            void discardAsync(Connection physical) {
                // The next entry Hikari tries must start with a fresh timeout pair.
                NetworkTimeout closeTimeout = validationTimeout;
                validationTimeout = null;
                Thread.startVirtualThread(() -> {
                    try (physical) {
                        if (closeTimeout != null && !physical.isClosed()) closeTimeout.apply(physical);
                    } catch (SQLException | RuntimeException failure) {
                        CarlosDataSource.logger.warn("Failed to discard JDBC connection ({})",
                                failure.getClass().getSimpleName());
                    }
                });
            }

            boolean validate(Connection physical, int timeout) throws SQLException {
                NetworkTimeout setup = validationTimeout;
                valid = false;
                // Hikari must discard an unvalidated entry. Returning it as healthy
                // would allow the next borrower to skip validation.
                if (System.nanoTime() - deadline >= 0L) return false;
                valid = withinDeadline(physical, this, () -> {
                    if (setup != null) setup.applyForValidation(physical, deadline - System.nanoTime());
                    long remaining = deadline - System.nanoTime();
                    if (remaining <= 0L) return false;
                    int seconds = (int) Math.min(Math.max(1, timeout),
                            Math.ceilDiv(remaining, TimeUnit.SECONDS.toNanos(1)));
                    return physical.isValid(seconds);
                });
                return valid;
            }
        }

        private static final class PendingValidation {
            private final Connection physical;
            private final CompletableFuture<Boolean> validation;
            private final Exception cause;
            private NetworkTimeout restore;

            private PendingValidation(
                    Connection physical, CompletableFuture<Boolean> validation, Exception cause) {
                this.physical = physical;
                this.validation = validation;
                this.cause = cause;
            }

            private void finishAsync(CarlosDataSource owner, Connection proxy) {
                validation.whenCompleteAsync((valid, failure) -> {
                    boolean handedOff = false;
                    try {
                        if (failure != null || !Boolean.TRUE.equals(valid) || owner.isClosed()) return;
                        if (restore != null) restore.apply(physical);
                        owner.returnOrEvict(proxy);
                        handedOff = true;
                    } catch (SQLException | RuntimeException cleanupFailure) {
                        CarlosDataSource.logger.warn(
                                "Failed to return JDBC connection after late validation ({})",
                                cleanupFailure.getClass().getSimpleName());
                    } finally {
                        if (!handedOff) owner.evictOrClose(proxy, null);
                    }
                }, Thread::startVirtualThread);
            }
        }

        private static final class ResetFailure extends SQLException {
            private static final long serialVersionUID = 1L;

            ResetFailure(Throwable cause) {
                super("JDBC session reset failed", "08006", cause);
            }
        }
    }

    /**
     * Pool tuning parameters translated from {@link CarlosDataSource}
     * properties into a {@link HikariConfig}.
     *
     * @param maxPoolSize maximum number of physical connections
     * @param minIdle target number of idle connections
     * @param connectionTimeoutMs maximum milliseconds a caller waits for a connection
     * @param validationTimeoutMs maximum milliseconds HikariCP waits on JDBC4 validation
     * @param maxLifetimeMs maximum connection lifetime in milliseconds (0 disables)
     * @param keepaliveTimeMs background keepalive interval in milliseconds (0 disables)
     * @param leakDetectionThresholdMs leak warning threshold in milliseconds (0 disables)
     * @param autoCommit default auto-commit mode for borrowed connections
     * @param defaultTransactionIsolation JDBC transaction isolation constant, or negative for driver default
     * @param connectionInitSqls optional SQL statements executed on each newly opened physical connection
     */
    public record PoolSettings(
            int maxPoolSize,
            int minIdle,
            long connectionTimeoutMs,
            long validationTimeoutMs,
            long maxLifetimeMs,
            long keepaliveTimeMs,
            long leakDetectionThresholdMs,
            boolean autoCommit,
            int defaultTransactionIsolation,
            List<String> connectionInitSqls) {

        public PoolSettings {
            connectionInitSqls = connectionInitSqls == null ? List.of() : List.copyOf(connectionInitSqls);
        }
    }

    /**
     * Builds a {@link HikariDataSource} backed by the given {@link CarlosConnectionFactory}.
     *
     * @param connectionFactory physical JDBC connection factory (already normalized/bounded)
     * @param settings pool tuning settings
     * @param returnPolicy the owning datasource’s session reset policy
     * @return configured HikariCP data source
     * @throws SQLException if initial connection verification fails
     */
    static HikariDataSource createPool(CarlosConnectionFactory connectionFactory, PoolSettings settings, ReturnPolicy returnPolicy)
            throws SQLException {
        Objects.requireNonNull(connectionFactory, "connectionFactory must not be null");
        Objects.requireNonNull(settings, "settings must not be null");

        int effectiveMax = settings.maxPoolSize() > 0 ? settings.maxPoolSize() : DEFAULT_MAX_POOL_SIZE;
        int effectiveMinIdle = Math.clamp(settings.minIdle(), 0, effectiveMax);
        long effectiveTimeout = normalizeConnectionTimeout(settings.connectionTimeoutMs());
        long effectiveValidationTimeout = normalizeValidationTimeout(settings.validationTimeoutMs(), effectiveTimeout);
        long effectiveMaxLifetime = normalizeLifetime(settings.maxLifetimeMs());
        long effectiveKeepalive = normalizeKeepalive(settings.keepaliveTimeMs(), effectiveMaxLifetime);
        long effectiveIdleTimeout = normalizeIdleTimeout(effectiveMaxLifetime);
        long effectiveLeakDetection = normalizeLeakDetection(settings.leakDetectionThresholdMs(), effectiveMaxLifetime);

        HikariConfig config = new HikariConfig();
        config.setPoolName("carlos-hikari-" + POOL_SEQUENCE.incrementAndGet());
        config.setDataSource(new ConnectionFactoryDataSource(
                () -> returnPolicy.guard(connectionFactory.createConnection()), settings.connectionInitSqls()));
        config.setMaximumPoolSize(effectiveMax);
        config.setMinimumIdle(effectiveMinIdle);
        config.setConnectionTimeout(effectiveTimeout);
        config.setValidationTimeout(effectiveValidationTimeout);
        config.setMaxLifetime(effectiveMaxLifetime);
        config.setKeepaliveTime(effectiveKeepalive);
        if (effectiveMinIdle < effectiveMax) {
            config.setIdleTimeout(effectiveIdleTimeout);
        }
        if (effectiveLeakDetection > 0L) {
            config.setLeakDetectionThreshold(effectiveLeakDetection);
        }
        config.setAutoCommit(settings.autoCommit());
        returnPolicy.defaultAutoCommit = settings.autoCommit();

        String isolationName = toTransactionIsolationName(settings.defaultTransactionIsolation());
        if (isolationName != null) {
            config.setTransactionIsolation(isolationName);
        }

        // Fail fast on the first physical connection attempt (propagating driver/CDS socket
        // timeouts immediately instead of retrying until connectionTimeout expires). Because
        // CarlosDataSource calls createDataSource() lazily on first borrow, bean
        // wiring still opens zero connections at Spring context startup.
        config.setInitializationFailTimeout(1L);
        config.setRegisterMbeans(false);
        config.setExceptionOverride(returnPolicy);

        try {
            returnPolicy.pool = new HikariDataSource(config);
            return returnPolicy.pool;
        } catch (HikariPool.PoolInitializationException initFailure) {
            Throwable cause = initFailure.getCause();
            if (cause instanceof SQLException sqlException) {
                throw sqlException;
            }
            throw new SQLException("Failed to initialize HikariCP pool", initFailure);
        }
    }

    /**
     * Borrows a connection from an active HikariCP pool using the supplied wait timeout
     * immediately, rather than waiting up to 30 seconds for HikariCP's housekeeper to
     * propagate live {@code connectionTimeout} updates.
     *
     * @param pool HikariCP data source
     * @param timeoutMs checkout wait budget in milliseconds
     * @return pooled JDBC connection
     * @throws SQLException if checkout times out, is interrupted, or the pool is closed
     */
    static Connection getConnection(HikariDataSource pool, long timeoutMs) throws SQLException {
        if (!pool.isClosed() && pool.getHikariPoolMXBean() instanceof HikariPool hikariPool) {
            return hikariPool.getConnection(timeoutMs);
        }
        return pool.getConnection();
    }

    /**
     * Verifies that {@code pool} is open and {@code pooledConnection} is an active HikariCP proxy
     * that can be evicted rather than silently ignored.
     *
     * @param pool HikariCP data source
     * @param pooledConnection candidate pooled connection
     * @throws IllegalStateException if the pool is closed/uninitialized or the connection is not a Hikari proxy
     */
    static void validateEvictable(HikariDataSource pool, Connection pooledConnection) {
        if (pool == null || pool.isClosed()) {
            throw new IllegalStateException("Connection pool is not open");
        }
        if (!(pooledConnection instanceof ProxyConnection)) {
            throw new IllegalStateException("Connection is not an active HikariCP pooled connection");
        }
    }

    /**
     * Evicts a proxy after the caller has checked lease ownership.
     *
     * @param pool HikariCP data source
     * @param pooledConnection pooled connection handle to evict
     * @throws IllegalStateException if the pool is not open or the handle is not a Hikari proxy
     */
    static void evict(HikariDataSource pool, Connection pooledConnection) {
        validateEvictable(pool, pooledConnection);
        pool.evictConnection(pooledConnection);
    }

    /** Only for a proxy borrowed directly from the supplied pool. */
    static boolean tryEvict(HikariDataSource pool, Connection connection) {
        if (pool == null || pool.isClosed() || !(connection instanceof ProxyConnection)) {
            return false;
        }
        pool.evictConnection(connection);
        return true;
    }

    static boolean isHikariProxy(Connection connection) {
        return connection instanceof ProxyConnection;
    }

    /** Updates maximum pool size on an active HikariCP pool if open. */
    public static void updateMaxPoolSize(HikariDataSource pool, int maxPoolSize) {
        HikariConfigMXBean mxBean = openConfigBean(pool);
        if (mxBean != null) {
            if (mxBean.getMinimumIdle() > maxPoolSize) {
                mxBean.setMinimumIdle(maxPoolSize);
            }
            mxBean.setMaximumPoolSize(maxPoolSize);
        }
    }

    /** Updates minimum idle count on an active HikariCP pool if open. */
    public static void updateMinIdle(HikariDataSource pool, int minIdle, int maxPoolSize) {
        HikariConfigMXBean mxBean = openConfigBean(pool);
        if (mxBean != null) {
            mxBean.setMinimumIdle(normalizeMinIdle(minIdle, maxPoolSize));
        }
    }

    /** Updates connection checkout timeout and reconciles validation timeout on an active HikariCP pool if open. */
    public static void updateConnectionTimeout(
            HikariDataSource pool, long maxWaitMillis, long validationTimeoutMs) {
        HikariConfigMXBean mxBean = openConfigBean(pool);
        if (mxBean != null) {
            long effectiveTimeout = normalizeConnectionTimeout(maxWaitMillis);
            mxBean.setConnectionTimeout(effectiveTimeout);
            mxBean.setValidationTimeout(normalizeValidationTimeout(validationTimeoutMs, effectiveTimeout));
        }
    }

    /** Updates validation timeout on an active HikariCP pool if open. */
    public static void updateValidationTimeout(HikariDataSource pool, long validationTimeoutMs, long maxWaitMillis) {
        HikariConfigMXBean mxBean = openConfigBean(pool);
        if (mxBean != null) {
            mxBean.setValidationTimeout(
                    normalizeValidationTimeout(validationTimeoutMs, normalizeConnectionTimeout(maxWaitMillis)));
        }
    }

    /** Updates maximum connection lifetime on an active HikariCP pool if open. */
    public static void updateMaxLifetime(HikariDataSource pool, long maxLifetimeMs) {
        HikariConfigMXBean mxBean = openConfigBean(pool);
        if (mxBean != null) {
            long effectiveLifetime = normalizeLifetime(maxLifetimeMs);
            if (effectiveLifetime > 0L) {
                long currentIdle = mxBean.getIdleTimeout();
                if (currentIdle > 0L && currentIdle >= effectiveLifetime) {
                    mxBean.setIdleTimeout(normalizeIdleTimeout(effectiveLifetime));
                }
                if (mxBean.getLeakDetectionThreshold() > effectiveLifetime) {
                    mxBean.setLeakDetectionThreshold(effectiveLifetime);
                }
            }
            mxBean.setMaxLifetime(effectiveLifetime);
        }
    }

    /** Updates leak detection threshold on an active HikariCP pool if open. */
    public static void updateLeakDetectionThreshold(
            HikariDataSource pool, long leakDetectionMs, long maxLifetimeMs) {
        HikariConfigMXBean mxBean = openConfigBean(pool);
        if (mxBean != null) {
            mxBean.setLeakDetectionThreshold(normalizeLeakDetection(leakDetectionMs, maxLifetimeMs));
        }
    }

    private static HikariConfigMXBean openConfigBean(HikariDataSource pool) {
        return (pool == null || pool.isClosed()) ? null : pool.getHikariConfigMXBean();
    }

    /**
     * Returns the number of active (checked-out) connections in the HikariCP pool, or 0 if closed/uninitialized.
     *
     * @param pool HikariCP data source, may be null
     * @return active connection count
     */
    public static int activeConnections(HikariDataSource pool) {
        if (pool == null || pool.isClosed()) {
            return 0;
        }
        HikariPoolMXBean mxBean = pool.getHikariPoolMXBean();
        return mxBean == null ? 0 : mxBean.getActiveConnections();
    }

    /**
     * Returns the number of idle connections in the HikariCP pool, or 0 if closed/uninitialized.
     *
     * @param pool HikariCP data source, may be null
     * @return idle connection count
     */
    public static int idleConnections(HikariDataSource pool) {
        if (pool == null || pool.isClosed()) {
            return 0;
        }
        HikariPoolMXBean mxBean = pool.getHikariPoolMXBean();
        return mxBean == null ? 0 : mxBean.getIdleConnections();
    }

    /**
     * Returns the number of threads currently awaiting a connection from the HikariCP pool.
     *
     * @param pool HikariCP data source, may be null
     * @return waiting thread count
     */
    public static int threadsAwaitingConnection(HikariDataSource pool) {
        if (pool == null || pool.isClosed()) {
            return 0;
        }
        HikariPoolMXBean mxBean = pool.getHikariPoolMXBean();
        return mxBean == null ? 0 : mxBean.getThreadsAwaitingConnection();
    }

    static int normalizeMinIdle(int minIdle, int maxPoolSize) {
        return Math.clamp(minIdle, 0, Math.max(1, maxPoolSize));
    }

    static long normalizeConnectionTimeout(long configuredMs) {
        return configuredMs > 0L
                ? Math.max(MIN_HIKARI_CONNECTION_TIMEOUT_MS, configuredMs)
                : DEFAULT_CONNECTION_TIMEOUT_MS;
    }

    private static long normalizeValidationTimeout(long configuredMs, long effectiveConnectionTimeoutMs) {
        long requested = configuredMs > 0L
                ? Math.max(MIN_HIKARI_CONNECTION_TIMEOUT_MS, configuredMs)
                : DEFAULT_VALIDATION_TIMEOUT_MS;
        return Math.min(requested, effectiveConnectionTimeoutMs);
    }

    static long normalizeLifetime(long configuredMs) {
        if (configuredMs <= 0L) {
            return 0L;
        }
        return Math.max(MIN_HIKARI_LIFETIME_MS, configuredMs);
    }

    private static long normalizeKeepalive(long configuredMs, long maxLifetimeMs) {
        if (configuredMs <= 0L) {
            return 0L;
        }
        long keepalive = Math.max(MIN_HIKARI_LIFETIME_MS, configuredMs);
        if (maxLifetimeMs > 0L && keepalive >= maxLifetimeMs) {
            // HikariCP rejects keepaliveTime >= maxLifetime; disable if window is too small.
            long reduced = maxLifetimeMs / 2L;
            return reduced >= MIN_HIKARI_LIFETIME_MS ? reduced : 0L;
        }
        return keepalive;
    }

    private static long normalizeIdleTimeout(long maxLifetimeMs) {
        if (maxLifetimeMs > 0L && DEFAULT_IDLE_TIMEOUT_MS >= maxLifetimeMs) {
            return Math.max(10_000L, maxLifetimeMs - 10_000L);
        }
        return DEFAULT_IDLE_TIMEOUT_MS;
    }

    static long normalizeLeakDetection(long configuredMs, long maxLifetimeMs) {
        if (configuredMs <= 0L) {
            return 0L;
        }
        long effective = Math.max(MIN_HIKARI_LEAK_DETECTION_MS, configuredMs);
        long effectiveLifetime = normalizeLifetime(maxLifetimeMs);
        return effectiveLifetime > 0L ? Math.min(effective, effectiveLifetime) : effective;
    }

    private static String toTransactionIsolationName(int isolation) {
        return switch (isolation) {
            case Connection.TRANSACTION_NONE -> "TRANSACTION_NONE";
            case Connection.TRANSACTION_READ_UNCOMMITTED -> "TRANSACTION_READ_UNCOMMITTED";
            case Connection.TRANSACTION_READ_COMMITTED -> "TRANSACTION_READ_COMMITTED";
            case Connection.TRANSACTION_REPEATABLE_READ -> "TRANSACTION_REPEATABLE_READ";
            case Connection.TRANSACTION_SERIALIZABLE -> "TRANSACTION_SERIALIZABLE";
            default -> null;
        };
    }

    /**
     * Minimal {@link DataSource} adapter over a {@link CarlosConnectionFactory} that executes
     * any configured {@code connectionInitSqls} on newly opened physical connections
     * (supporting multi-statement init lists without requiring {@code allowMultiQueries=true}).
     */
    private static final class ConnectionFactoryDataSource implements DataSource {

        private final CarlosConnectionFactory factory;
        private final List<String> initSqls;
        private final AtomicReference<PrintWriter> logWriter = new AtomicReference<>();
        private volatile int loginTimeout;

        private ConnectionFactoryDataSource(CarlosConnectionFactory factory, List<String> initSqls) {
            this.factory = factory;
            this.initSqls = initSqls;
        }

        @Override
        @SuppressWarnings("java:S6912") // JDBC executeBatch() rejects result-producing init SQLs (e.g. SELECT 1); physical connection init runs at most once per maxLifetime.
        @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(
                value = {"SQL_NONCONSTANT_STRING_PASSED_TO_EXECUTE", "SQL_INJECTION_JDBC"},
                justification = "Only the fixed session setup list captured at pool startup is executed here.")
        public Connection getConnection() throws SQLException {
            Connection connection = factory.createConnection();
            if (!initSqls.isEmpty()) {
                try (Statement statement = connection.createStatement()) {
                    for (String sql : initSqls) {
                        statement.execute(sql); // nosemgrep: hibernate-sqli -- static operator/CLI connectionInitSqls configured at pool creation
                    }
                } catch (SQLException | RuntimeException | Error failure) {
                    try {
                        connection.close();
                    } catch (SQLException | RuntimeException closeFailure) {
                        if (failure != closeFailure) {
                            failure.addSuppressed(closeFailure);
                        }
                    }
                    throw failure;
                }
            }
            return connection;
        }

        @Override
        public Connection getConnection(String username, String password) throws SQLException {
            throw new SQLFeatureNotSupportedException("Per-call credentials are not supported by pooled connections");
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
        public Logger getParentLogger() throws SQLFeatureNotSupportedException {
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
    }
}
