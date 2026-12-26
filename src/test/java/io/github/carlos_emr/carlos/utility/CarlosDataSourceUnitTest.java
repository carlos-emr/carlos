/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.utility;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.sql.DataSource;

import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
@Isolated
class CarlosDataSourceUnitTest extends CarlosUnitTestBase {

    @AfterEach
    void tearDown() throws Exception {
        CarlosDataSource.clearTrackingState();
        trackedThreadConnectionSets().clear();
    }

    @Test
    @Tag("update")
    void shouldClearDebugMap_whenReleasingTrackingState() throws Exception {
        Connection delegate = mock(Connection.class);
        when(delegate.isClosed()).thenReturn(false);
        Connection trackedConnection = track(delegate);

        assertThat(CarlosDataSource.isConnectionTracked(trackedConnection)).isTrue();

        CarlosDataSource.clearTrackingState();

        assertThat(CarlosDataSource.trackedConnectionCount()).isZero();
        verify(delegate).close();
    }

    @Test
    @Tag("delete")
    void shouldClearRetainedThreadConnectionSets_whenReleasingTrackingState() throws Exception {
        Connection connection = mock(Connection.class);
        when(connection.isClosed()).thenReturn(false);
        Object owner = newOwner();
        Method add = owner.getClass().getDeclaredMethod("add", Connection.class);
        add.setAccessible(true);
        add.invoke(owner, connection);
        trackedThreadConnectionSets().add(owner);

        CarlosDataSource.clearTrackingState();

        assertThat(ownedConnections(owner)).isEmpty();
        assertThat(trackedThreadConnectionSets()).isEmpty();
        verify(connection).close();
    }

    @Test
    void shouldLogTheAcquisitionTrace_withoutDrainingTheLease() {
        Connection tracked = track(mock(Connection.class));
        try (LogCapture capture = LogCapture.forLogger(CarlosDataSource.logger.getName())) {
            CarlosDataSource.logDebugMapToError();
            assertThat(capture.messages()).anySatisfy(message ->
                    assertThat(message).contains(tracked.toString(), ".trackConnection("));
        }
        assertThat(CarlosDataSource.isConnectionTracked(tracked)).isTrue();
    }

    @Test
    void shouldLeaveExtensionHashCodeOutsideDiagnostics_whenCheckingOrClosingAnExternalWrapper() throws Exception {
        Connection delegate = mock(Connection.class);
        Connection external = new CarlosDataSource.TrackingJdbcConnection(delegate) {
            @Override
            public int hashCode() {
                throw new AssertionError("Diagnostics called an extension's hashCode");
            }
        };
        assertThat(CarlosDataSource.isConnectionTracked(external)).isFalse();
        external.close();
        verify(delegate).close();
    }

    @Test
    void shouldCloseTheDrainedSnapshotOutsideTheOwnerMonitor_whenClosingTrackedConnections() throws Exception {
        Connection delegate = mock(Connection.class);
        Connection laterDelegate = mock(Connection.class);
        try (var ownerThread = Executors.newSingleThreadExecutor()) {
            Connection tracked = ownerThread.submit(() -> track(delegate)).get(5, TimeUnit.SECONDS);
            Object owner = ownerThread.submit(this::currentOwner).get(5, TimeUnit.SECONDS);
            AtomicReference<Connection> later = new AtomicReference<>();
            doAnswer(call -> {
                // A driver callback may need the same owner from a different thread.
                // Holding the owner's monitor across close would deadlock this operation.
                later.set(ownerThread.submit(() -> track(laterDelegate)).get(5, TimeUnit.SECONDS));
                return null;
            }).when(delegate).close();

            Method close = CarlosDataSource.class.getDeclaredMethod(
                    "closeTrackedConnections", owner.getClass(), String.class);
            close.setAccessible(true);
            close.invoke(null, owner, "FAKE close failed");

            assertThat(ownedConnections(owner)).containsExactly(later.get()).doesNotContain(tracked);
            assertThat(CarlosDataSource.isConnectionTracked(tracked)).isFalse();
            assertThat(CarlosDataSource.isConnectionTracked(later.get())).isTrue();
            verify(delegate).close();
            verify(laterDelegate, never()).close();
        }
    }

    @Test
    void shouldRemoveClosedConnectionFromItsOwner_whenClosedOnAnotherThread() throws Exception {
        AtomicReference<Object> ownerConnections = new AtomicReference<>();
        Connection delegate = mock(Connection.class);
        try (var owner = Executors.newSingleThreadExecutor()) {
            Connection connection = owner.submit(() -> {
                Connection tracked = track(delegate);
                ownerConnections.set(currentOwner());
                return tracked;
            }).get(5, TimeUnit.SECONDS);

            connection.close();

            assertThat(ownedConnections(ownerConnections.get())).isEmpty();
            assertThat(CarlosDataSource.isConnectionTracked(connection)).isFalse();
            verify(delegate).close();
        }
    }

    @Test
    void shouldPreserveAnotherOwnersConnections_whenOneThreadReleasesItsConnections() throws Exception {
        Connection firstDelegate = mock(Connection.class);
        Connection secondDelegate = mock(Connection.class);
        try (var firstThread = Executors.newSingleThreadExecutor();
             var secondThread = Executors.newSingleThreadExecutor()) {
            firstThread.submit(() -> track(firstDelegate)).get(5, TimeUnit.SECONDS);
            Connection second = secondThread.submit(() -> track(secondDelegate)).get(5, TimeUnit.SECONDS);
            Object secondOwner = secondThread.submit(this::currentOwner).get(5, TimeUnit.SECONDS);

            firstThread.submit(CarlosDataSource::releaseThreadConnections).get(5, TimeUnit.SECONDS);

            assertThat(ownedConnections(secondOwner)).containsExactly(second);
            assertThat(trackedThreadConnectionSets()).containsExactly(secondOwner);
            verify(firstDelegate).close();
            verify(secondDelegate, never()).close();
        }
    }

    @Test
    void shouldTransferOnlyTheOriginalOwnersLease_whileRetainingDiagnosticsUntilClose() throws Exception {
        Connection delegate = mock(Connection.class);
        Connection unrelatedDelegate = mock(Connection.class);
        try (var ownerThread = Executors.newSingleThreadExecutor()) {
            Connection transferred = ownerThread.submit(() -> track(delegate)).get(5, TimeUnit.SECONDS);
            Object owner = ownerThread.submit(this::currentOwner).get(5, TimeUnit.SECONDS);
            Connection unrelated = track(unrelatedDelegate);

            CarlosDataSource.detachFromRequestCleanup(transferred);
            CarlosDataSource.detachFromRequestCleanup(transferred);

            assertThat(ownedConnections(owner)).isEmpty();
            assertThat(ownedConnections(currentOwner())).containsExactly(unrelated);
            assertThat(CarlosDataSource.isConnectionTracked(transferred)).isTrue();
            ownerThread.submit(CarlosDataSource::releaseThreadConnections).get(5, TimeUnit.SECONDS);
            CarlosDataSource.releaseThreadConnections();
            verify(delegate, never()).close();
            verify(unrelatedDelegate).close();
            assertThat(CarlosDataSource.trackedConnectionCount()).isOne();
            assertThat(CarlosDataSource.isConnectionTracked(transferred)).isTrue();

            transferred.close();
            verify(delegate).close();
            assertThat(CarlosDataSource.trackedConnectionCount()).isZero();
        }
    }

    @Test
    void shouldDrainDetachedLeaseOutsideDiagnosticsLock_atShutdown() throws Exception {
        Connection delegate = mock(Connection.class);
        Connection transferred = track(delegate);
        CarlosDataSource.detachFromRequestCleanup(transferred);
        CarlosDataSource.releaseThreadConnections();
        verify(delegate, never()).close();

        try (var observer = Executors.newSingleThreadExecutor()) {
            doAnswer(call -> {
                assertThat(observer.submit(CarlosDataSource::trackedConnectionCount)
                        .get(5, TimeUnit.SECONDS)).isZero();
                return null;
            }).when(delegate).close();
            CarlosDataSource.clearTrackingState();
        }

        verify(delegate).close();
        assertThat(CarlosDataSource.trackedConnectionCount()).isZero();
    }

    @Test
    void shouldKeepLeaseDiscoverableOutsideDiagnosticsLock_whileDelegateCloseRuns() throws Exception {
        Connection delegate = mock(Connection.class);
        Connection tracked = track(delegate);

        try (var observer = Executors.newSingleThreadExecutor()) {
            doAnswer(call -> {
                assertThat(observer.submit(() -> CarlosDataSource.isConnectionTracked(tracked))
                        .get(5, TimeUnit.SECONDS)).isTrue();
                assertThat(observer.submit(CarlosDataSource::trackedConnectionCount)
                        .get(5, TimeUnit.SECONDS)).isOne();
                return null;
            }).when(delegate).close();
            tracked.close();
        }

        verify(delegate).close();
        assertThat(CarlosDataSource.isConnectionTracked(tracked)).isFalse();
        assertThat(CarlosDataSource.trackedConnectionCount()).isZero();
    }

    @Test
    void shouldRetainDetachedLeaseAcrossGcAndRetryAtShutdown_whenCallerDropsWrapperAfterFailedClose() throws Exception {
        AtomicInteger closeAttempts = new AtomicInteger();
        try (var pool = createFirstCloseFailingH2Pool(closeAttempts)) {
            WeakReference<Connection> releasedWrapper = acquireDetachedAndFailFirstClose(pool);
            System.gc();

            assertThat(closeAttempts.get()).isOne();
            assertThat(releasedWrapper.get()).isNotNull();
            assertThat(pool.getNumActive()).isOne();
            assertThat(CarlosDataSource.trackedConnectionCount()).isOne();

            CarlosDataSource.clearTrackingState();

            assertThat(closeAttempts.get()).isEqualTo(2);
            assertThat(pool.getNumActive()).isZero();
            assertThat(CarlosDataSource.trackedConnectionCount()).isZero();
            awaitGarbageCollection(releasedWrapper);
            assertThat(releasedWrapper.get()).isNull();
        }
    }

    @Test
    void shouldReleaseRecoveryReference_whenSubsequentCloseSucceedsBeforeShutdown() throws Exception {
        AtomicInteger closeAttempts = new AtomicInteger();
        try (var pool = createFirstCloseFailingH2Pool(closeAttempts)) {
            WeakReference<Connection> releasedWrapper = acquireDetachedFailAndRetryClose(pool);
            awaitGarbageCollection(releasedWrapper);

            assertThat(closeAttempts.get()).isEqualTo(2);
            assertThat(pool.getNumActive()).isZero();
            assertThat(CarlosDataSource.trackedConnectionCount()).isZero();
            assertThat(failedCloseRecoveryLeases()).isEmpty();
            assertThat(releasedWrapper.get()).isNull();
        }
    }

    @Test
    void shouldNotPinUntrackedOrExtendedWrappers_whenCloseFailsWithOpenDelegate() throws Exception {
        Connection delegate = mock(Connection.class);
        doThrow(new SQLException("close failed")).when(delegate).close();
        when(delegate.isClosed()).thenReturn(false);

        Connection untracked = new CarlosDataSource.TrackingJdbcConnection(delegate);
        Connection extended = new CarlosDataSource.TrackingJdbcConnection(delegate) { };

        assertThatThrownBy(untracked::close).isInstanceOf(SQLException.class);
        assertThatThrownBy(extended::close).isInstanceOf(SQLException.class);
        assertThat(failedCloseRecoveryLeases()).isEmpty();
        assertThat(CarlosDataSource.trackedConnectionCount()).isZero();
    }

    private static CarlosDataSource createFirstCloseFailingH2Pool(AtomicInteger closeAttempts) {
        var pool = new CarlosDataSource() {
            @Override
            protected synchronized DataSource createDataSource() throws SQLException {
                DataSource underlying = super.createDataSource();
                return (DataSource) Proxy.newProxyInstance(
                        DataSource.class.getClassLoader(),
                        new Class<?>[] {DataSource.class},
                        (proxy, method, args) -> {
                            Object result = method.invoke(underlying, args);
                            if ("getConnection".equals(method.getName()) && result instanceof Connection pooled) {
                                return Proxy.newProxyInstance(
                                        Connection.class.getClassLoader(),
                                        new Class<?>[] {Connection.class},
                                        (connProxy, connMethod, connArgs) -> {
                                            if ("close".equals(connMethod.getName())
                                                    && closeAttempts.incrementAndGet() == 1) {
                                                throw new SQLException("simulated rollback failure on close");
                                            }
                                            return connMethod.invoke(pooled, connArgs);
                                        });
                            }
                            return result;
                        });
            }
        };
        pool.setDriverClassName("org.h2.Driver");
        pool.setUrl("jdbc:h2:mem:tracking_close_" + UUID.randomUUID().toString().replace("-", "") + ";DB_CLOSE_DELAY=-1");
        pool.setUsername("sa");
        pool.setPassword("");
        pool.setMaxTotal(2);
        return pool;
    }

    private static WeakReference<Connection> acquireDetachedAndFailFirstClose(
            CarlosDataSource pool) throws SQLException {
        Connection lease = pool.getConnection();
        CarlosDataSource.detachFromRequestCleanup(lease);
        CarlosDataSource.releaseThreadConnections();
        assertThatThrownBy(lease::close)
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("rollback failure");
        assertThat(lease.isClosed()).isFalse();
        assertThat(CarlosDataSource.isConnectionTracked(lease)).isTrue();
        return new WeakReference<>(lease);
    }

    private static WeakReference<Connection> acquireDetachedFailAndRetryClose(
            CarlosDataSource pool) throws SQLException {
        Connection lease = pool.getConnection();
        CarlosDataSource.detachFromRequestCleanup(lease);
        CarlosDataSource.releaseThreadConnections();
        assertThatThrownBy(lease::close).isInstanceOf(SQLException.class);
        lease.close();
        assertThat(lease.isClosed()).isTrue();
        assertThat(CarlosDataSource.isConnectionTracked(lease)).isFalse();
        return new WeakReference<>(lease);
    }

    private static void awaitGarbageCollection(WeakReference<Connection> wrapper) {
        for (int attempt = 0; attempt < 50 && !wrapper.refersTo(null); attempt++) {
            System.gc();
            java.util.concurrent.locks.LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
        }
    }

    @Test
    void shouldUntrackLease_whenCloseFailsAfterDelegateCloses() throws Exception {
        Connection delegate = mock(Connection.class);
        doThrow(new SQLException("cleanup warning")).when(delegate).close();
        when(delegate.isClosed()).thenReturn(true);
        Connection tracked = track(delegate);

        assertThatThrownBy(tracked::close)
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("cleanup warning");
        assertThat(CarlosDataSource.isConnectionTracked(tracked)).isFalse();
        assertThat(CarlosDataSource.trackedConnectionCount()).isZero();
    }

    @Test
    void shouldRetainLeaseAndSuppressStatusError_whenCloseAndIsClosedBothFail() throws Exception {
        Connection delegate = mock(Connection.class);
        SQLException closeError = new SQLException("close failed");
        SQLException statusError = new SQLException("isClosed failed");
        doThrow(closeError).doNothing().when(delegate).close();
        when(delegate.isClosed()).thenThrow(statusError).thenReturn(false);
        Connection tracked = track(delegate);
        CarlosDataSource.detachFromRequestCleanup(tracked);
        CarlosDataSource.releaseThreadConnections();

        assertThatThrownBy(tracked::close)
                .isSameAs(closeError)
                .hasSuppressedException(statusError);
        assertThat(CarlosDataSource.isConnectionTracked(tracked)).isTrue();
        assertThat(CarlosDataSource.trackedConnectionCount()).isOne();

        CarlosDataSource.clearTrackingState();

        verify(delegate, times(2)).close();
        assertThat(CarlosDataSource.trackedConnectionCount()).isZero();
    }

    @Test
    void shouldLeaveOtherDataSourcesAndOwnerlessWrappersUnchanged_whenTransferringCleanup() throws Exception {
        Connection ordinary = mock(Connection.class);
        Connection delegate = mock(Connection.class);
        // No lease has been tracked on this thread, so this public wrapper has no owner.
        Connection ownerless = new CarlosDataSource.TrackingJdbcConnection(delegate);

        assertThat(CarlosDataSource.isConnectionTracked(ordinary)).isFalse();
        assertThat(CarlosDataSource.isConnectionTracked(ownerless)).isFalse();
        assertThat(CarlosDataSource.isConnectionTracked(null)).isFalse();
        CarlosDataSource.detachFromRequestCleanup(ordinary);
        CarlosDataSource.detachFromRequestCleanup(ownerless);
        CarlosDataSource.detachFromRequestCleanup(null);

        org.mockito.Mockito.verifyNoInteractions(ordinary, delegate);
        ownerless.close();
        verify(delegate).close();
    }

    @Test
    void shouldResolveMariaDbCompatibilityDriver_whenDriverClassNameIsOmittedForMariaDbUrl() throws Exception {
        try (CarlosDataSource pool = new CarlosDataSource()) {
            pool.setUrl("jdbc:mariadb://127.0.0.1:3306/carlos_fake?connectionTimeZone=Etc%2FUTC");
            Method resolveDriver = CarlosDataSource.class.getDeclaredMethod("resolveDriver");
            resolveDriver.setAccessible(true);
            Object resolved = resolveDriver.invoke(pool);
            assertThat(resolved).isInstanceOf(MariaDbCompatibilityDriver.class);
        }
    }

    @Test
    void shouldRejectForeignAndUnpooledConnections_whenInvalidatingConnection() throws Exception {
        try (CarlosDataSource poolA = new CarlosDataSource();
             CarlosDataSource poolB = new CarlosDataSource()) {
            String suffix = UUID.randomUUID().toString().replace("-", "");
            poolA.setDriverClassName("org.h2.Driver");
            poolA.setUrl("jdbc:h2:mem:inv_a_" + suffix + ";DB_CLOSE_DELAY=-1");
            poolA.setUsername("sa");
            poolA.setPassword("");
            poolA.setMaxTotal(2);

            poolB.setDriverClassName("org.h2.Driver");
            poolB.setUrl("jdbc:h2:mem:inv_b_" + suffix + ";DB_CLOSE_DELAY=-1");
            poolB.setUsername("sa");
            poolB.setPassword("");
            poolB.setMaxTotal(2);

            Connection connA = poolA.getConnection();
            Connection connB = poolB.getConnection();
            Connection unpooled = mock(Connection.class);
            try {
                assertThatThrownBy(() -> poolA.invalidateConnection(connB))
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("does not belong to this pool");
                assertThat(CarlosDataSource.isConnectionTracked(connB)).isTrue();
                assertThat(poolB.getNumActive()).isOne();

                assertThatThrownBy(() -> poolA.invalidateConnection(unpooled))
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("does not belong to this pool");
                try (var raw = poolB.createDataSource().getConnection()) {
                    assertThatThrownBy(() -> poolA.invalidateConnection(raw))
                            .isInstanceOf(IllegalStateException.class);
                    assertThatThrownBy(() -> poolB.invalidateConnection(raw))
                            .isInstanceOf(IllegalStateException.class);
                    var ownerless = new CarlosDataSource.TrackingJdbcConnection(raw);
                    assertThatThrownBy(() -> poolA.invalidateConnection(ownerless))
                            .isInstanceOf(IllegalStateException.class);
                    assertThat(raw.isValid(1)).isTrue();
                }
            } finally {
                poolA.invalidateConnection(connA);
                poolB.invalidateConnection(connB);
            }
            assertThat(poolA.getNumActive()).isZero();
            assertThat(poolB.getNumActive()).isZero();
        }
    }

    @Test
    void shouldBorrowSpareConnection_whenAnotherLeaseIsBlockedInClose() throws Exception {
        var resetting = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        try (var pool = new CarlosDataSource() {
            @Override
            protected CarlosConnectionFactory createConnectionFactory() throws SQLException {
                var factory = super.createConnectionFactory();
                return () -> {
                    var physical = factory.createConnection();
                    var connection = mock(Connection.class, delegatesTo(physical));
                    doAnswer(call -> {
                        resetting.countDown();
                        if (!resume.await(15, TimeUnit.SECONDS)) throw new SQLException("Reset timed out");
                        physical.setAutoCommit(true);
                        return null;
                    }).when(connection).setAutoCommit(true);
                    return connection;
                };
            }
        }; var executor = Executors.newFixedThreadPool(2)) {
            pool.setUrl("jdbc:h2:mem:reset_" + UUID.randomUUID());
            pool.setMaxTotal(2);
            pool.setRemoveAbandonedOnBorrow(true);
            var first = pool.getConnection();
            first.setAutoCommit(false); // Hikari restores auto-commit during close.
            var closing = executor.submit(() -> {
                first.close();
                return null;
            });
            try {
                assertThat(resetting.await(5, TimeUnit.SECONDS)).isTrue();
                var borrowing = executor.submit(() -> {
                    try (var spare = pool.getConnection()) {
                        return spare.isValid(1);
                    }
                });
                assertThat(borrowing.get(3, TimeUnit.SECONDS)).isTrue();
            } finally {
                resume.countDown();
                closing.get(5, TimeUnit.SECONDS);
            }
        }
    }

    @Test
    void shouldReleaseTheOnlySlot_whenCheckoutValidationFailsTwice() throws Exception {
        var armed = new java.util.concurrent.atomic.AtomicBoolean();
        var validations = new AtomicInteger();
        try (var pool = new CarlosDataSource() {
            @Override
            protected CarlosConnectionFactory createConnectionFactory() throws SQLException {
                var factory = super.createConnectionFactory();
                return () -> {
                    var physical = factory.createConnection();
                    var connection = mock(Connection.class, delegatesTo(physical));
                    // Target CARLOS checkout validation only, leaving Hikari's startup probe intact.
                    doAnswer(call -> {
                        if (!armed.get()) {
                            return physical.isValid(17);
                        }
                        return switch (validations.incrementAndGet()) {
                            case 1 -> false;
                            case 2 -> throw new SQLException("Second validation failed");
                            default -> physical.isValid(17);
                        };
                    }).when(connection).isValid(17);
                    return connection;
                };
            }
        }) {
            pool.setUrl("jdbc:h2:mem:retry_" + UUID.randomUUID());
            pool.setMaxTotal(1);
            pool.setTestOnBorrow(true);
            pool.setValidationQueryTimeout(java.time.Duration.ofSeconds(17));
            pool.setRemoveAbandonedOnBorrow(true);
            pool.createDataSource();
            armed.set(true);
            assertThatThrownBy(pool::getConnection).isInstanceOf(SQLException.class)
                    .hasMessageContaining("Second validation failed");
            assertThat(validations.get()).isEqualTo(2);
            assertThat(pool.getNumActive()).isZero();
            assertThat(CarlosDataSource.trackedConnectionCount()).isZero();
            try (var recovered = pool.getConnection()) {
                assertThat(recovered.isValid(1)).isTrue();
                assertThat(pool.getNumActive()).isOne();
            }
            assertThat(pool.getNumActive()).isZero();
        }
    }

    @Test
    void shouldDrainMoreThanTwoStaleIdleConnections_whenCheckoutValidationRetries() throws Exception {
        var armed = new java.util.concurrent.atomic.AtomicBoolean();
        var validations = new AtomicInteger();
        try (var pool = new CarlosDataSource() {
            @Override
            protected CarlosConnectionFactory createConnectionFactory() throws SQLException {
                var factory = super.createConnectionFactory();
                return () -> {
                    var physical = factory.createConnection();
                    var connection = mock(Connection.class, delegatesTo(physical));
                    doAnswer(call -> {
                        if (!armed.get()) {
                            return physical.isValid(5);
                        }
                        return validations.incrementAndGet() <= 3 ? false : physical.isValid(5);
                    }).when(connection).isValid(5);
                    return connection;
                };
            }
        }) {
            pool.setUrl("jdbc:h2:mem:retry_many_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
            pool.setMaxTotal(4);
            pool.setMinIdle(3);
            pool.setTestOnBorrow(true);
            pool.createDataSource();
            armed.set(true);

            try (var recovered = pool.getConnection()) {
                assertThat(recovered.isValid(1)).isTrue();
                assertThat(validations.get()).isEqualTo(4);
                assertThat(pool.getNumActive()).isOne();
            }
            assertThat(pool.getNumActive()).isZero();
        }
    }

    @Test
    void shouldCloseCandidateWithoutLeaking_whenPoolClosesMidValidationOrValidationThrowsError() throws Exception {
        var armed = new java.util.concurrent.atomic.AtomicBoolean();
        var closedCandidates = new AtomicInteger();
        var poolRef = new AtomicReference<CarlosDataSource>();
        try (var pool = new CarlosDataSource() {
            @Override
            protected CarlosConnectionFactory createConnectionFactory() throws SQLException {
                var factory = super.createConnectionFactory();
                return () -> {
                    var physical = factory.createConnection();
                    var connection = mock(Connection.class, delegatesTo(physical));
                    doAnswer(call -> {
                        if (!armed.get()) {
                            return physical.isValid(5);
                        }
                        poolRef.get().close();
                        return false;
                    }).when(connection).isValid(5);
                    doAnswer(call -> {
                        closedCandidates.incrementAndGet();
                        physical.close();
                        return null;
                    }).when(connection).close();
                    return connection;
                };
            }
        }) {
            poolRef.set(pool);
            pool.setUrl("jdbc:h2:mem:close_mid_val_" + UUID.randomUUID());
            pool.setMaxTotal(1);
            pool.setTestOnBorrow(true);
            pool.createDataSource();
            armed.set(true);

            assertThatThrownBy(pool::getConnection)
                    .isInstanceOf(SQLException.class)
                    .hasMessageContaining("failed checkout validation");
            assertThat(closedCandidates.get()).isGreaterThanOrEqualTo(1);
            assertThat(CarlosDataSource.trackedConnectionCount()).isZero();
        }

        // Verify an Error thrown during checkout validation evicts/closes the candidate without leaking.
        var errorArmed = new java.util.concurrent.atomic.AtomicBoolean();
        var errorOnce = new AtomicInteger();
        try (var pool = new CarlosDataSource() {
            @Override
            protected CarlosConnectionFactory createConnectionFactory() throws SQLException {
                var factory = super.createConnectionFactory();
                return () -> {
                    var physical = factory.createConnection();
                    var connection = mock(Connection.class, delegatesTo(physical));
                    doAnswer(call -> {
                        if (errorArmed.get() && errorOnce.incrementAndGet() == 1) {
                            throw new AssertionError("synthetic validation error");
                        }
                        return physical.isValid(5);
                    }).when(connection).isValid(5);
                    return connection;
                };
            }
        }) {
            pool.setUrl("jdbc:h2:mem:error_val_" + UUID.randomUUID());
            pool.setMaxTotal(1);
            pool.setTestOnBorrow(true);
            pool.createDataSource();
            errorArmed.set(true);

            assertThatThrownBy(pool::getConnection)
                    .isInstanceOf(AssertionError.class)
                    .hasMessage("synthetic validation error");
            assertThat(pool.getNumActive()).isZero();
            assertThat(CarlosDataSource.trackedConnectionCount()).isZero();

            try (var next = pool.getConnection()) {
                assertThat(next.isValid(1)).isTrue();
            }
        }
    }

    @Test
    void shouldNotBlockDetachOrAbort_whenAnotherThreadIsBlockedInClose() throws Exception {
        var resetting = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        var abortInvoked = new CountDownLatch(1);
        try (var pool = new CarlosDataSource() {
            @Override
            protected CarlosConnectionFactory createConnectionFactory() throws SQLException {
                var factory = super.createConnectionFactory();
                return () -> {
                    var physical = factory.createConnection();
                    var connection = mock(Connection.class, delegatesTo(physical));
                    doAnswer(call -> {
                        resetting.countDown();
                        if (!resume.await(15, TimeUnit.SECONDS)) {
                            throw new SQLException("Reset timed out");
                        }
                        physical.setAutoCommit(true);
                        return null;
                    }).when(connection).setAutoCommit(true);
                    doAnswer(call -> {
                        abortInvoked.countDown();
                        return null;
                    }).when(connection).abort(org.mockito.ArgumentMatchers.any());
                    return connection;
                };
            }
        }; var executor = Executors.newFixedThreadPool(2)) {
            pool.setUrl("jdbc:h2:mem:nonblock_close_" + UUID.randomUUID());
            pool.setMaxTotal(2);
            pool.setRemoveAbandonedOnBorrow(true);
            var lease = pool.getConnection();
            lease.setAutoCommit(false);

            var closing = executor.submit(() -> {
                lease.close();
                return null;
            });
            try {
                assertThat(resetting.await(5, TimeUnit.SECONDS)).isTrue();
                var detachAndAbort = executor.submit(() -> {
                    CarlosDataSource.detachFromRequestCleanup(lease);
                    lease.abort(Runnable::run);
                    return true;
                });
                assertThat(detachAndAbort.get(2, TimeUnit.SECONDS)).isTrue();
                assertThat(abortInvoked.await(2, TimeUnit.SECONDS)).isTrue();
            } finally {
                resume.countDown();
                closing.get(5, TimeUnit.SECONDS);
            }
            assertThat(lease.isClosed()).isTrue();
            assertThat(CarlosDataSource.isConnectionTracked(lease)).isFalse();
        }
    }

    @Test
    void shouldNotBrickLeaseOrThrow_whenRetiringIdleOrClosingAbortedAfterPoolShutdown() throws Exception {
        var pool = new CarlosDataSource();
        pool.setUrl("jdbc:h2:mem:shutdown_race_" + UUID.randomUUID());
        pool.setMaxTotal(2);
        pool.setRemoveAbandonedOnBorrow(true);
        pool.setRemoveAbandonedTimeout(java.time.Duration.ofMillis(1));
        var idleLease = pool.getConnection();
        var abortedLease = pool.getConnection();
        abortedLease.abort(Runnable::run);

        pool.close();

        // Invoking retireIfIdle after pool shutdown must return false without throwing.
        Method retireIfIdle = CarlosDataSource.TrackingJdbcConnection.class
                .getDeclaredMethod("retireIfIdle", long.class);
        retireIfIdle.setAccessible(true);
        assertThat((boolean) retireIfIdle.invoke(idleLease, 1L)).isFalse();

        // Closing an aborted lease after pool shutdown must succeed and untrack cleanly.
        abortedLease.close();
        assertThat(abortedLease.isClosed()).isTrue();
        assertThat(CarlosDataSource.isConnectionTracked(abortedLease)).isFalse();

        idleLease.close();
        assertThat(CarlosDataSource.trackedConnectionCount()).isZero();
    }

    @Test
    void shouldKeepLeaseActive_whenCdsBinaryReadsStreamsThroughUnwrappedCapability() throws Exception {
        var inQuery = new CountDownLatch(1);
        var releaseQuery = new CountDownLatch(1);
        try (var pool = new CarlosDataSource() {
            @Override
            protected CarlosConnectionFactory createConnectionFactory() throws SQLException {
                var factory = super.createConnectionFactory();
                return () -> {
                    var physical = factory.createConnection();
                    return (Connection) Proxy.newProxyInstance(
                            CarlosDataSourceUnitTest.class.getClassLoader(),
                            new Class<?>[]{Connection.class,
                                    io.github.carlos_emr.carlos.demographic.cds.jdbc.CdsBinaryReads.Capability.class},
                            (proxy, method, args) -> {
                                if ("prepareCdsBinaryRead".equals(method.getName())) {
                                    var prepared = physical.prepareStatement((String) args[0]);
                                    return Proxy.newProxyInstance(
                                            CarlosDataSourceUnitTest.class.getClassLoader(),
                                            new Class<?>[]{java.sql.PreparedStatement.class},
                                            (stmtProxy, stmtMethod, stmtArgs) -> {
                                                if ("executeQuery".equals(stmtMethod.getName())) {
                                                    inQuery.countDown();
                                                    if (!releaseQuery.await(10, TimeUnit.SECONDS)) {
                                                        throw new SQLException("Timed out waiting to finish binary read");
                                                    }
                                                }
                                                try {
                                                    return stmtMethod.invoke(prepared, stmtArgs);
                                                } catch (java.lang.reflect.InvocationTargetException e) {
                                                    throw e.getCause();
                                                }
                                            });
                                }
                                if ("isWrapperFor".equals(method.getName())) {
                                    Class<?> iface = (Class<?>) args[0];
                                    return iface.isInstance(proxy) || physical.isWrapperFor(iface);
                                }
                                if ("unwrap".equals(method.getName())) {
                                    Class<?> iface = (Class<?>) args[0];
                                    return iface.isInstance(proxy) ? proxy : physical.unwrap(iface);
                                }
                                try {
                                    return method.invoke(physical, args);
                                } catch (java.lang.reflect.InvocationTargetException e) {
                                    throw e.getCause();
                                }
                            });
                };
            }
        }; var executor = Executors.newScheduledThreadPool(2)) {
            pool.setUrl("jdbc:h2:mem:cds_binary_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
            pool.setMaxTotal(2);
            pool.setRemoveAbandonedOnBorrow(true);
            pool.setRemoveAbandonedOnMaintenance(false);
            pool.setRemoveAbandonedTimeout(java.time.Duration.ofMillis(60));

            try (var lease = pool.getConnection()) {
                var queryFuture = executor.submit(() -> {
                    try (var stmt = io.github.carlos_emr.carlos.demographic.cds.jdbc.CdsBinaryReads
                            .prepare(lease, "SELECT 1");
                         var rows = stmt.executeQuery()) {
                        assertThat(rows.getStatement()).isSameAs(stmt);
                        assertThat(rows.next()).isTrue();
                        return rows.getInt(1);
                    }
                });
                assertThat(inQuery.await(5, TimeUnit.SECONDS)).isTrue();
                // Borrow after idle timeout elapses while binary read is still executing;
                // getNumActive() > maxTotal - 3 triggers reclaimIdleLeases().
                var pressure = executor.schedule(() -> {
                    try (var second = pool.getConnection()) {
                        assertThat(second.isValid(1)).isTrue();
                        return pool.getNumActive();
                    }
                }, 120, TimeUnit.MILLISECONDS);
                assertThat(pressure.get(5, TimeUnit.SECONDS)).isEqualTo(2);
                assertThat(lease.isClosed()).isFalse();

                releaseQuery.countDown();
                assertThat(queryFuture.get(5, TimeUnit.SECONDS)).isEqualTo(1);
            }
        }
    }

    @Test
    void shouldRejectImmutableSettersAfterInit_andSafelyApplyLiveSetters() throws Exception {
        try (var pool = new CarlosDataSource()) {
            pool.setDriverClassName("org.h2.Driver");
            pool.setUrl("jdbc:h2:mem:setters_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
            pool.setUsername("sa");
            pool.setPassword("");
            pool.setMaxTotal(2);

            assertThatThrownBy(() -> pool.setMaxTotal(0)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> pool.setValidationQueryTimeout(null)).isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> pool.setValidationQueryTimeout(java.time.Duration.ZERO))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> pool.setRemoveAbandonedTimeout(null)).isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> pool.setRemoveAbandonedTimeout(java.time.Duration.ZERO))
                    .isInstanceOf(IllegalArgumentException.class);

            pool.createDataSource();

            assertThatThrownBy(() -> pool.setUrl("jdbc:h2:mem:other")).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> pool.setUsername("other")).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> pool.setPassword("other")).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> pool.setDriver(null)).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> pool.setDriverClassName("org.h2.Driver")).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> pool.setConnectionProperties("a=1")).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> pool.addConnectionProperty("a", "1")).isInstanceOf(IllegalStateException.class);
            var initSqls = java.util.List.of("SELECT 1");
            assertThatThrownBy(() -> pool.setConnectionInitSqls(initSqls))
                    .isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> pool.setDefaultAutoCommit(false)).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> pool.setDefaultTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED))
                    .isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> pool.setKeepaliveTimeMillis(60_000L)).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> pool.setDefaultUseInformationSchema(true)).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> pool.setBoundedCdsConnections(true)).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> pool.setRemoveAbandonedOnMaintenance(true)).isInstanceOf(IllegalStateException.class);

            // Live setters succeed against an open pool and stay safe after close().
            pool.setMaxTotal(3);
            pool.setMinIdle(1);
            pool.setMaxWaitMillis(5_000L);
            pool.setValidationQueryTimeout(java.time.Duration.ofSeconds(3));
            pool.setMaxLifetimeMillis(60_000L);
            pool.setLeakDetectionThresholdMillis(5_000L);
            assertThat(pool.getMaxTotal()).isEqualTo(3);
            assertThat(pool.getMinIdle()).isEqualTo(1);

            pool.close();
            pool.setMaxTotal(4);
            pool.setMinIdle(2);
            pool.setMaxWaitMillis(6_000L);
            pool.setValidationQueryTimeout(java.time.Duration.ofSeconds(4));
            pool.setMaxLifetimeMillis(90_000L);
            pool.setLeakDetectionThresholdMillis(0L);
        }
    }

    @Test
    void shouldRejectReturnedLease_withoutEvictingTheNextBorrower() throws Exception {
        try (var pool = new CarlosDataSource()) {
            pool.setUrl("jdbc:h2:mem:returned_" + UUID.randomUUID());
            pool.setMaxTotal(1);
            var returned = pool.getConnection();
            returned.close();
            try (var current = pool.getConnection()) {
                assertThatThrownBy(() -> pool.invalidateConnection(returned))
                        .isInstanceOf(IllegalStateException.class);
                assertThat(current.isValid(1)).isTrue();
                assertThat(pool.getNumActive()).isOne();
            }
        }
    }

    @Test
    void shouldEvictAbortedConnection_whenAbortRacesWithInFlightClose() throws Exception {
        var armed = new AtomicBoolean();
        var resetting = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        var abortInvoked = new CountDownLatch(1);
        var physicalCount = new AtomicInteger();
        try (var pool = new CarlosDataSource() {
            @Override
            protected CarlosConnectionFactory createConnectionFactory() throws SQLException {
                var factory = super.createConnectionFactory();
                return () -> {
                    physicalCount.incrementAndGet();
                    var physical = factory.createConnection();
                    var connection = mock(Connection.class, delegatesTo(physical));
                    doAnswer(call -> {
                        if (armed.compareAndSet(true, false)) {
                            resetting.countDown();
                            if (!resume.await(15, TimeUnit.SECONDS)) {
                                throw new SQLException("Reset timed out");
                            }
                        }
                        if (!physical.isClosed()) {
                            physical.setAutoCommit(true);
                        }
                        return null;
                    }).when(connection).setAutoCommit(true);
                    doAnswer(call -> {
                        physical.close();
                        abortInvoked.countDown();
                        return null;
                    }).when(connection).abort(any());
                    return connection;
                };
            }
        }; var executor = Executors.newFixedThreadPool(2)) {
            pool.setUrl("jdbc:h2:mem:abort_close_race_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
            pool.setMaxTotal(1);
            pool.setTestOnBorrow(false);
            var lease = pool.getConnection();
            int countAtBorrow = physicalCount.get();
            lease.setAutoCommit(false);
            armed.set(true);

            var closing = executor.submit(() -> {
                try {
                    lease.close();
                } catch (SQLException ignored) {
                    // Driver may fail reset because abort() closed the underlying physical connection.
                }
                return null;
            });
            try {
                assertThat(resetting.await(5, TimeUnit.SECONDS)).isTrue();
                var aborting = executor.submit(() -> {
                    lease.abort(Runnable::run);
                    return true;
                });
                assertThat(aborting.get(2, TimeUnit.SECONDS)).isTrue();
                assertThat(abortInvoked.await(2, TimeUnit.SECONDS)).isTrue();
            } finally {
                resume.countDown();
                closing.get(5, TimeUnit.SECONDS);
            }
            assertThat(lease.isClosed()).isTrue();
            assertThat(CarlosDataSource.isConnectionTracked(lease)).isFalse();
            assertThat(pool.getNumActive()).isZero();

            // Next borrow within Hikari's aliveBypassWindow with testOnBorrow=false must get a new healthy connection.
            try (var replacement = pool.getConnection()) {
                assertThat(replacement.isValid(1)).isTrue();
                assertThat(physicalCount.get()).isGreaterThan(countAtBorrow);
            }
        }
    }

    @Test
    void shouldSerializeConcurrentClose_whenFirstCloseFailsAndRetries() throws Exception {
        var inFirstClose = new CountDownLatch(1);
        var releaseFirstClose = new CountDownLatch(1);
        var closeAttempts = new AtomicInteger();
        var delegateClosed = new AtomicBoolean();
        Connection delegate = mock(Connection.class);
        when(delegate.isClosed()).thenAnswer(call -> delegateClosed.get());
        doAnswer(call -> {
            if (closeAttempts.incrementAndGet() == 1) {
                inFirstClose.countDown();
                assertThat(releaseFirstClose.await(5, TimeUnit.SECONDS)).isTrue();
                throw new SQLException("synthetic first close failure");
            }
            delegateClosed.set(true);
            return null;
        }).when(delegate).close();

        Connection tracked = track(delegate);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var firstClose = executor.submit(() -> {
                tracked.close();
                return null;
            });
            assertThat(inFirstClose.await(5, TimeUnit.SECONDS)).isTrue();

            var secondClose = executor.submit(() -> {
                tracked.close();
                return null;
            });
            // Second close must wait for the in-flight close rather than returning early while still open.
            assertThatThrownBy(() -> secondClose.get(80, TimeUnit.MILLISECONDS))
                    .isInstanceOf(TimeoutException.class);

            releaseFirstClose.countDown();
            assertThatThrownBy(() -> firstClose.get(5, TimeUnit.SECONDS))
                    .hasCauseInstanceOf(SQLException.class);
            secondClose.get(5, TimeUnit.SECONDS);

            assertThat(closeAttempts.get()).isEqualTo(2);
            assertThat(tracked.isClosed()).isTrue();
            assertThat(CarlosDataSource.isConnectionTracked(tracked)).isFalse();
        }
    }

    @Test
    void shouldPreserveDelegateForAbortFallback_whenEvictFailsDuringPoolClose() throws Exception {
        var abortInvoked = new AtomicBoolean();
        try (var pool = new CarlosDataSource() {
            @Override
            protected CarlosConnectionFactory createConnectionFactory() throws SQLException {
                var factory = super.createConnectionFactory();
                return () -> {
                    var physical = factory.createConnection();
                    var connection = mock(Connection.class, delegatesTo(physical));
                    doAnswer(call -> {
                        abortInvoked.set(true);
                        physical.close();
                        return null;
                    }).when(connection).abort(any());
                    return connection;
                };
            }
        }) {
            pool.setUrl("jdbc:h2:mem:evict_fallback_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
            pool.setMaxTotal(1);
            var lease = pool.getConnection();

            Field hikariField = CarlosDataSource.class.getDeclaredField("hikariDataSource");
            hikariField.setAccessible(true);
            @SuppressWarnings("unchecked")
            var ref = (AtomicReference<com.zaxxer.hikari.HikariDataSource>) hikariField.get(pool);
            var realHikari = ref.get();
            var failingHikari = spy(realHikari);
            doThrow(new IllegalStateException("synthetic eviction failure"))
                    .when(failingHikari).evictConnection(any());
            ref.set(failingHikari);
            try {
                assertThatThrownBy(() -> pool.invalidateConnection(lease))
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessage("synthetic eviction failure");
                // Fallback abort must still reach the physical connection instead of hitting RETIRED.
                lease.abort(Runnable::run);
                assertThat(abortInvoked.get()).isTrue();
            } finally {
                ref.set(realHikari);
                lease.close();
            }
            assertThat(lease.isClosed()).isTrue();
            assertThat(CarlosDataSource.isConnectionTracked(lease)).isFalse();
        }
    }

    @Test
    void shouldSkipBorrowPressureScan_whenSmallPoolHasZeroActiveConnections() throws Exception {
        try (var pool = new CarlosDataSource(); var executor = Executors.newSingleThreadScheduledExecutor()) {
            pool.setUrl("jdbc:h2:mem:small_pool_pressure_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
            pool.setMaxTotal(2);
            pool.setRemoveAbandonedOnBorrow(true);
            pool.setRemoveAbandonedOnMaintenance(false);
            pool.setRemoveAbandonedTimeout(Duration.ofMillis(40));

            // Borrowing when active == 0 succeeds without scanning; holding 1 active past timeout reclaims on next borrow.
            var first = pool.getConnection();
            assertThat(pool.getNumActive()).isOne();
            Callable<Connection> borrowSecond = pool::getConnection;
            try (var second = executor.schedule(borrowSecond, 100, TimeUnit.MILLISECONDS)
                    .get(5, TimeUnit.SECONDS)) {
                assertThat(second.isValid(1)).isTrue();
                assertThat(first.isClosed()).isTrue();
                assertThat(pool.getNumActive()).isOne();
            } finally {
                first.close();
            }
        }
    }

    @Test
    void shouldStillAbortPhysicalConnectionAndFinishClosing_whenEvictionFailsDuringInFlightClose() throws Exception {
        var armed = new AtomicBoolean();
        var resetting = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        var abortInvoked = new AtomicBoolean();
        var failPhysicalAbort = new AtomicBoolean();
        try (var pool = new CarlosDataSource() {
            @Override
            protected CarlosConnectionFactory createConnectionFactory() throws SQLException {
                var factory = super.createConnectionFactory();
                return () -> {
                    var physical = factory.createConnection();
                    var connection = mock(Connection.class, delegatesTo(physical));
                    doAnswer(call -> {
                        if (armed.compareAndSet(true, false)) {
                            resetting.countDown();
                            assertThat(resume.await(15, TimeUnit.SECONDS)).isTrue();
                        }
                        if (!physical.isClosed()) {
                            physical.setAutoCommit(true);
                        }
                        return null;
                    }).when(connection).setAutoCommit(true);
                    doAnswer(call -> {
                        if (!physical.isClosed()) {
                            physical.clearWarnings();
                        }
                        return null;
                    }).when(connection).clearWarnings();
                    doAnswer(call -> {
                        abortInvoked.set(true);
                        if (failPhysicalAbort.get()) {
                            throw new SQLException("synthetic abort failure");
                        }
                        physical.close();
                        return null;
                    }).when(connection).abort(any());
                    return connection;
                };
            }
        }; var executor = Executors.newFixedThreadPool(2)) {
            pool.setUrl("jdbc:h2:mem:evict_fail_closing_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
            pool.setMaxTotal(1);
            pool.setTestOnBorrow(false);
            var lease = pool.getConnection();
            lease.setAutoCommit(false);

            Field hikariField = CarlosDataSource.class.getDeclaredField("hikariDataSource");
            hikariField.setAccessible(true);
            @SuppressWarnings("unchecked")
            var ref = (AtomicReference<com.zaxxer.hikari.HikariDataSource>) hikariField.get(pool);
            var realHikari = ref.get();
            var failingHikari = spy(realHikari);
            doThrow(new IllegalStateException("synthetic eviction failure"))
                    .when(failingHikari).evictConnection(any());
            ref.set(failingHikari);

            armed.set(true);
            var closing = executor.submit(() -> {
                lease.close();
                return null;
            });
            try {
                try {
                    assertThat(resetting.await(5, TimeUnit.SECONDS)).isTrue();
                    // Eviction failure during STATE_CLOSING must not prevent physical abort().
                    failPhysicalAbort.set(true);
                    assertThatThrownBy(() -> lease.abort(Runnable::run))
                            .isInstanceOf(SQLException.class)
                            .hasMessage("synthetic abort failure")
                            .satisfies(failure -> assertThat(failure.getSuppressed())
                                    .satisfiesExactly(suppressed -> assertThat(suppressed)
                                            .isInstanceOf(IllegalStateException.class)
                                            .hasMessage("synthetic eviction failure")));
                    assertThat(abortInvoked.get()).isTrue();

                    // When physical abort succeeds, abort() still propagates the eviction failure.
                    failPhysicalAbort.set(false);
                    assertThatThrownBy(() -> lease.abort(Runnable::run))
                            .isInstanceOf(IllegalStateException.class)
                            .hasMessage("synthetic eviction failure");
                } finally {
                    resume.countDown();
                }
                // finishTargetClose() throws the eviction failure, yet still untracks and marks STATE_CLOSED.
                assertThatThrownBy(() -> closing.get(5, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(IllegalStateException.class);
            } finally {
                ref.set(realHikari);
            }
            assertThat(lease.isClosed()).isTrue();
            assertThat(CarlosDataSource.isConnectionTracked(lease)).isFalse();
            // Subsequent close must return immediately rather than hanging in STATE_CLOSING.
            executor.submit(() -> {
                lease.close();
                return null;
            }).get(2, TimeUnit.SECONDS);
        }
    }

    @Test
    void shouldFinishClosingAndPreserveFailure_whenAbortedCloseAndEvictionBothFail() throws Exception {
        var armed = new AtomicBoolean();
        var resetting = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        try (var pool = new CarlosDataSource() {
            @Override
            protected CarlosConnectionFactory createConnectionFactory() throws SQLException {
                var factory = super.createConnectionFactory();
                return () -> {
                    var physical = factory.createConnection();
                    var connection = mock(Connection.class, delegatesTo(physical));
                    doAnswer(call -> {
                        if (armed.compareAndSet(true, false)) {
                            resetting.countDown();
                            assertThat(resume.await(15, TimeUnit.SECONDS)).isTrue();
                            throw new SQLException("synthetic reset failure");
                        }
                        if (!physical.isClosed()) {
                            physical.setAutoCommit(true);
                        }
                        return null;
                    }).when(connection).setAutoCommit(true);
                    doAnswer(call -> {
                        physical.close();
                        return null;
                    }).when(connection).abort(any());
                    return connection;
                };
            }
        }; var executor = Executors.newFixedThreadPool(2)) {
            pool.setUrl("jdbc:h2:mem:aborted_close_evict_fail_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
            pool.setMaxTotal(1);
            pool.setTestOnBorrow(false);
            var lease = pool.getConnection();
            lease.setAutoCommit(false);

            Field hikariField = CarlosDataSource.class.getDeclaredField("hikariDataSource");
            hikariField.setAccessible(true);
            @SuppressWarnings("unchecked")
            var ref = (AtomicReference<com.zaxxer.hikari.HikariDataSource>) hikariField.get(pool);
            var realHikari = ref.get();
            var failingHikari = spy(realHikari);
            doThrow(new IllegalStateException("synthetic eviction failure"))
                    .when(failingHikari).evictConnection(any());
            ref.set(failingHikari);

            armed.set(true);
            var closing = executor.submit(() -> {
                lease.close();
                return null;
            });
            try {
                try {
                    assertThat(resetting.await(5, TimeUnit.SECONDS)).isTrue();
                    assertThatThrownBy(() -> lease.abort(Runnable::run))
                            .isInstanceOf(IllegalStateException.class)
                            .hasMessage("synthetic eviction failure");
                } finally {
                    resume.countDown();
                }
                assertThatThrownBy(() -> closing.get(5, TimeUnit.SECONDS))
                        .cause()
                        .isInstanceOf(SQLException.class)
                        .hasMessage("synthetic reset failure")
                        .satisfies(failure -> assertThat(failure.getSuppressed())
                                .anySatisfy(suppressed -> assertThat(suppressed)
                                        .isInstanceOf(IllegalStateException.class)
                                        .hasMessage("synthetic eviction failure")));
            } finally {
                ref.set(realHikari);
            }
            assertThat(lease.isClosed()).isTrue();
            assertThat(CarlosDataSource.isConnectionTracked(lease)).isFalse();
            // Subsequent close must return immediately rather than hanging in STATE_CLOSING.
            executor.submit(() -> {
                lease.close();
                return null;
            }).get(2, TimeUnit.SECONDS);
        }
    }

    @Test
    void shouldNeverRecycleAbortedConnection_whenAbortAndCloseRaceRepeatedly() throws Exception {
        try (var pool = new CarlosDataSource() {
            @Override
            protected CarlosConnectionFactory createConnectionFactory() throws SQLException {
                var factory = super.createConnectionFactory();
                return () -> {
                    var physical = factory.createConnection();
                    var connection = mock(Connection.class, delegatesTo(physical));
                    doAnswer(call -> {
                        physical.close();
                        return null;
                    }).when(connection).abort(any());
                    return connection;
                };
            }
        }; var executor = Executors.newFixedThreadPool(2)) {
            pool.setUrl("jdbc:h2:mem:abort_close_stress_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
            pool.setMaxTotal(1);
            pool.setTestOnBorrow(false);

            for (int iteration = 0; iteration < 25; iteration++) {
                var lease = pool.getConnection();
                var start = new CyclicBarrier(2);
                var abortFuture = executor.submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    lease.abort(Runnable::run);
                    return null;
                });
                var closeFuture = executor.submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    try {
                        lease.close();
                    } catch (SQLException ignored) {
                        // Driver may reject close after concurrent abort.
                    }
                    return null;
                });
                abortFuture.get(5, TimeUnit.SECONDS);
                closeFuture.get(5, TimeUnit.SECONDS);
                assertThat(lease.isClosed()).isTrue();
                assertThat(CarlosDataSource.isConnectionTracked(lease)).isFalse();

                // Immediate re-borrow within Hikari's 500 ms aliveBypassWindow must still be valid.
                try (var replacement = pool.getConnection()) {
                    assertThat(replacement.isValid(1)).isTrue();
                }
                assertThat(pool.getNumActive()).isZero();
            }
        }
    }

    @Test
    void shouldBackOffWithoutClearingInterrupt_whenCloseWaitsBehindEvictingLease() throws Exception {
        Field closeStateField = CarlosDataSource.TrackingJdbcConnection.class.getDeclaredField("closeState");
        closeStateField.setAccessible(true);
        try (var pool = new CarlosDataSource(); var executor = Executors.newScheduledThreadPool(2)) {
            pool.setUrl("jdbc:h2:mem:transition_backoff_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
            pool.setMaxTotal(2);

            for (boolean interruptedCaller : new boolean[]{false, true}) {
                var lease = pool.getConnection();
                var closeState = (AtomicInteger) closeStateField.get(lease);
                // STATE_EVICTING = 3; hold briefly so claimCloseTransition exceeds SPIN_BEFORE_PARK.
                closeState.set(3);
                var releaser = executor.schedule(() -> closeState.set(0), 15, TimeUnit.MILLISECONDS);
                var closeResult = executor.submit(() -> {
                    if (interruptedCaller) {
                        Thread.currentThread().interrupt();
                    }
                    try {
                        lease.close();
                        return Thread.currentThread().isInterrupted();
                    } finally {
                        Thread.interrupted();
                    }
                });
                releaser.get(5, TimeUnit.SECONDS);
                assertThat(closeResult.get(5, TimeUnit.SECONDS)).isEqualTo(interruptedCaller);
                assertThat(lease.isClosed()).isTrue();
                assertThat(CarlosDataSource.isConnectionTracked(lease)).isFalse();
            }
            assertThat(pool.getNumActive()).isZero();
        }
    }

    @Test
    void shouldPreserveValidationTimeout_whenLiveBridgeUpdateFails() throws Exception {
        try (var pool = new CarlosDataSource()) {
            pool.setUrl("jdbc:h2:mem:validation_rollback_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
            pool.setMaxTotal(1);
            try (var lease = pool.getConnection()) {
                assertThat(lease.isValid(1)).isTrue();
            }
            assertThat(pool.getValidationQueryTimeoutDuration()).isEqualTo(Duration.ofSeconds(5));

            Field hikariField = CarlosDataSource.class.getDeclaredField("hikariDataSource");
            hikariField.setAccessible(true);
            @SuppressWarnings("unchecked")
            var ref = (AtomicReference<com.zaxxer.hikari.HikariDataSource>) hikariField.get(pool);
            var realHikari = ref.get();
            var failingHikari = spy(realHikari);
            var failingMxBean = mock(com.zaxxer.hikari.HikariConfigMXBean.class);
            doThrow(new IllegalArgumentException("synthetic validation timeout failure"))
                    .when(failingMxBean).setValidationTimeout(anyLong());
            when(failingHikari.getHikariConfigMXBean()).thenReturn(failingMxBean);
            ref.set(failingHikari);
            try {
                assertThatThrownBy(() -> pool.setValidationQueryTimeout(Duration.ofSeconds(9)))
                        .isInstanceOf(IllegalArgumentException.class)
                        .hasMessage("synthetic validation timeout failure");
                assertThat(pool.getValidationQueryTimeoutDuration()).isEqualTo(Duration.ofSeconds(5));
            } finally {
                ref.set(realHikari);
            }
        }
    }

    private Connection track(Connection delegate) {
        return CarlosDataSource.trackConnection(delegate);
    }

    @SuppressWarnings("unchecked")
    private Set<Object> trackedThreadConnectionSets() throws Exception {
        Field field = CarlosDataSource.class.getDeclaredField("trackedThreadConnectionSets");
        field.setAccessible(true);
        return (Set<Object>) field.get(null);
    }

    private Object currentOwner() throws Exception {
        Field field = CarlosDataSource.class.getDeclaredField("connections");
        field.setAccessible(true);
        return ((ThreadLocal<?>) field.get(null)).get();
    }

    private Object newOwner() throws Exception {
        Class<?> type = Class.forName(CarlosDataSource.class.getName() + "$OwnerState");
        var constructor = type.getDeclaredConstructor();
        constructor.setAccessible(true);
        return constructor.newInstance();
    }

    @SuppressWarnings("unchecked")
    private Set<Connection> ownedConnections(Object owner) throws Exception {
        Field field = owner.getClass().getDeclaredField("ownedConnections");
        field.setAccessible(true);
        return (Set<Connection>) field.get(owner);
    }

    @SuppressWarnings("unchecked")
    private Set<Connection> failedCloseRecoveryLeases() throws Exception {
        Field field = CarlosDataSource.class.getDeclaredField("failedCloseRecoveryLeases");
        field.setAccessible(true);
        return (Set<Connection>) field.get(null);
    }
}
