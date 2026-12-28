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
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.sql.SQLTransientConnectionException;
import java.sql.Statement;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.sql.DataSource;

import io.github.carlos_emr.carlos.demographic.cds.jdbc.CdsBinaryReads;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionState;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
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
        assertThat(trackedThreadConnectionSets()).contains(owner);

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
            assertThat(trackedThreadConnectionSets()).doesNotContain(ownerConnections.get());
            // The same worker may borrow again without a request boundary in between.
            var later = owner.submit(() -> track(mock(Connection.class))).get(5, TimeUnit.SECONDS);
            assertThat(trackedThreadConnectionSets()).containsExactly(ownerConnections.get());
            later.close();
            assertThat(trackedThreadConnectionSets()).isEmpty();
            assertThat(CarlosDataSource.isConnectionTracked(connection)).isFalse();
            verify(delegate).close();
        }
    }

    @Test
    void shouldRecreateAnIdleOwner_whenTheContainerReusesAWorkerAfterCollection() throws Exception {
        Connection first = track(mock(Connection.class));
        WeakReference<?> owner = currentOwnerReference();
        assertThat(trackedThreadConnectionSets()).containsExactly(owner.get());
        first.close();
        assertThat(trackedThreadConnectionSets()).isEmpty();

        // Simulate GC between borrows without depending on collector timing.
        owner.clear();
        Connection delegate = mock(Connection.class);
        Connection next = track(delegate);
        assertThat(ownedConnections(currentOwner())).containsExactly(next);
        CarlosDataSource.releaseThreadConnections();
        verify(delegate).close();
        assertThat(currentOwnerReference()).isNull();
        assertThat(trackedThreadConnectionSets()).isEmpty();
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
            assertThat(trackedThreadConnectionSets()).doesNotContain(owner);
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
            var configured = (CarlosDriverConnectionFactory) pool.createConnectionFactory();
            assertThat(configured.driver()).isInstanceOf(MariaDbCompatibilityDriver.class);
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

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldBoundBothBorrowers_whenFirstPhysicalOpenStalls(boolean validate) throws Exception {
        var opening = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var opened = new CountDownLatch(1);
        try (var pool = new CarlosDataSource() {
            @Override
            protected CarlosConnectionFactory createConnectionFactory() throws SQLException {
                var factory = super.createConnectionFactory();
                return () -> {
                    opening.countDown();
                    // A driver handshake may ignore cancellation and finish after both callers leave.
                    while (true) {
                        try {
                            if (!release.await(10, TimeUnit.SECONDS)) throw new SQLException("Stalled test");
                            break;
                        } catch (InterruptedException ignored) {
                            // Only the test can release the driver.
                        }
                    }
                    var connection = factory.createConnection();
                    opened.countDown();
                    return connection;
                };
            }
        }; var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            pool.setUrl("jdbc:h2:mem:startup_" + UUID.randomUUID());
            pool.setMaxTotal(1);
            pool.setMaxWaitMillis(500);
            pool.setTestOnBorrow(validate);
            try {
                var first = executor.submit(() -> pool.getConnection());
                assertThat(opening.await(3, TimeUnit.SECONDS)).isTrue();
                var second = executor.submit(() -> pool.getConnection());
                for (var borrower : java.util.List.of(first, second)) {
                    assertThatThrownBy(() -> borrower.get(3, TimeUnit.SECONDS))
                            .hasCauseInstanceOf(SQLTransientConnectionException.class);
                }
                assertThat(CarlosDataSource.trackedConnectionCount()).isZero();
            } finally {
                release.countDown();
            }
            assertThat(opened.await(3, TimeUnit.SECONDS)).isTrue();
            try (var recovered = pool.getConnection()) {
                assertThat(recovered.isValid(1)).isTrue();
                assertThat(pool.getNumActive()).isOne();
            }
            assertThat(pool.getNumActive()).isZero();
        }
    }

    @Test
    void shouldRestoreTheCallerInterruptAndDiscardLateSuccess_whenColdCheckoutIsInterrupted() throws Exception {
        var borrowing = new CountDownLatch(1);
        var discarded = new CountDownLatch(1);
        var late = mock(Connection.class);
        doAnswer(call -> {
            discarded.countDown();
            return null;
        }).when(late).close();
        var source = mock(DataSource.class);
        when(source.getConnection()).thenAnswer(call -> {
            borrowing.countDown();
            try {
                Thread.sleep(Duration.ofSeconds(10));
                throw new AssertionError("Checkout worker was never interrupted");
            } catch (InterruptedException cancelled) {
                return late;
            }
        });
        try (var pool = new CarlosDataSource() {
            @Override protected DataSource createDataSource() { return source; }
        }; var executor = Executors.newSingleThreadExecutor()) {
            var caller = new AtomicReference<Thread>();
            var result = executor.submit(() -> {
                caller.set(Thread.currentThread());
                assertThatThrownBy(pool::getConnection).isInstanceOf(SQLException.class)
                        .hasCauseInstanceOf(InterruptedException.class);
                return Thread.currentThread().isInterrupted();
            });
            assertThat(borrowing.await(3, TimeUnit.SECONDS)).isTrue();
            caller.get().interrupt();
            assertThat(result.get(3, TimeUnit.SECONDS)).isTrue();
            assertThat(discarded.await(3, TimeUnit.SECONDS)).isTrue();
            verify(late).close();
            assertThat(CarlosDataSource.trackedConnectionCount()).isZero();
        }
    }

    @Test
    void shouldReleaseLateCheckout_whenReadingPhysicalSessionStateThrowsError() throws Exception {
        var driver = new AtomicReference<Connection>();
        try (var pool = singleSlotPool(driver)) {
            var candidate = pool.createDataSource().getConnection();
            var original = driver.get();
            var failure = new AssertionError("failed to read auto-commit");
            doThrow(failure).when(original).getAutoCommit();
            assertThatThrownBy(() -> pool.returnOrEvict(candidate)).isSameAs(failure);
            assertThat(pool.getNumActive()).isZero();
            try (var next = pool.getConnection()) {
                assertThat(driver.get()).isNotSameAs(original);
                assertThat(next.isValid(1)).isTrue();
            }
        }
    }

    @Test
    void shouldReleaseRejectedCheckoutAndKeepValidationFailure_whenEvictionThrows() throws Exception {
        var driver = new AtomicReference<Connection>();
        try (var pool = singleSlotPool(driver); var observer = DriverManager.getConnection(pool.getUrl())) {
            var hikari = (com.zaxxer.hikari.HikariDataSource) pool.createDataSource();
            var candidate = hikari.getConnection();
            long original = sessionId(candidate);
            var validation = new SQLException("validation failed");
            var eviction = new IllegalStateException("eviction failed");
            var abort = new SQLException("abort failed", "HY000");
            doThrow(abort).when(driver.get()).abort(any());
            var failingHikari = spy(hikari);
            doThrow(eviction).doCallRealMethod().when(failingHikari).evictConnection(any());
            var ref = hikariReference(pool);
            ref.set(failingHikari);
            try {
                pool.evictOrClose(candidate, validation);
            } finally {
                ref.set(hikari);
            }

            assertThat(validation.getSuppressed()).containsExactly(eviction, abort);
            assertThat(pool.getDiscardFailureCount()).isEqualTo(2);
            assertThat(pool.getNumActive()).isZero();
            try (var next = pool.getConnection()) {
                assertThat(sessionId(next)).isNotEqualTo(original);
                assertThat(observer.isValid(1)).isTrue();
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
    void shouldCloseThePhysicalSessionWithoutReset_whenARejectedBorrowOutlivesThePool() throws Exception {
        var driver = new AtomicReference<Connection>();
        try (var pool = singleSlotPool(driver)) {
            var candidate = pool.createDataSource().getConnection();
            candidate.setAutoCommit(false);
            pool.close();
            org.mockito.Mockito.clearInvocations(driver.get());
            doThrow(new SQLException("connection closed", "08000")).when(driver.get()).getAutoCommit();
            var failure = new SQLException("validation failed");
            pool.evictOrClose(candidate, failure);
            verify(driver.get(), never()).getAutoCommit();
            verify(driver.get()).close();
            assertThat(failure.getSuppressed()).isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRetireOutstandingLoans_whenThrowableTracesAreOptional(boolean traces, @TempDir Path temp)
            throws Exception {
        var log = temp.resolve("shutdown.log");
        var child = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                traces ? "-XX:+StackTraceInThrowable" : "-XX:-StackTraceInThrowable",
                "-cp", System.getProperty("surefire.test.class.path", System.getProperty("java.class.path")),
                ShutdownProbe.class.getName())
                .redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try {
            assertThat(child.waitFor(30, TimeUnit.SECONDS)).isTrue();
            assertThat(child.exitValue()).as("%s", Files.readString(log)).isZero();
        } finally {
            child.destroyForcibly();
        }
    }

    /** H2 ignores abort. Shutdown still has to close the physical session. */
    public static final class ShutdownProbe {
        public static void main(String[] args) throws Exception {
            for (String state : new String[]{"unchanged", "manual", "isolation", "readOnly"}) {
                try (var pool = new CarlosDataSource()) {
                    pool.setUrl("jdbc:h2:mem:shutdown_" + state);
                    pool.setMaxTotal(1);
                    pool.setLeakDetectionThresholdMillis(60_000);
                    try (var lease = pool.getConnection(); var statement = lease.createStatement();
                         var rows = statement.executeQuery("SELECT 1")) {
                        var physical = lease.unwrap(org.h2.jdbc.JdbcConnection.class);
                        switch (state) {
                            case "manual" -> lease.setAutoCommit(false);
                            case "isolation" -> lease.setTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE);
                            case "readOnly" -> lease.setReadOnly(true);
                            default -> { /* unchanged control */ }
                        }
                        pool.close();
                        lease.close();
                        lease.close();
                        assertThat(physical.isClosed()).as(state).isTrue();
                        assertThat(lease.isClosed()).isTrue();
                        assertThat(statement.isClosed()).isTrue();
                        assertThat(rows.isClosed()).isTrue();
                        assertThatThrownBy(rows::next).isInstanceOf(SQLException.class);
                        assertThatThrownBy(() -> statement.execute("SELECT 1")).isInstanceOf(SQLException.class);
                        assertThat(CarlosDataSource.trackedConnectionCount()).isZero();
                    }
                }
            }
            assertThat(Thread.getAllStackTraces().keySet())
                    .noneMatch(thread -> thread.isAlive() && thread.getName().startsWith("carlos-hikari-"));
        }
    }

    @Test
    void shouldRetireOnlyIssuingPoolsLoans_whenDetachedReportOutlivesTheRequest() throws Exception {
        var driver = new AtomicReference<Connection>();
        try (var pool = singleSlotPool(driver); var other = singleSlotPool(new AtomicReference<>());
             var unaffected = other.getConnection()) {
            var lease = pool.getConnection();
            CarlosDataSource.detachFromRequestCleanup(lease);
            var physical = driver.get().unwrap(Connection.class);
            doAnswer(call -> {
                physical.close();
                return null;
            }).when(driver.get()).abort(any());
            lease.setAutoCommit(false);
            pool.close();
            pool.close();
            assertThat(physical.isClosed()).isTrue();
            assertThatThrownBy(() -> pool.setMaxTotal(-1)).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(pool::getConnection).isInstanceOf(SQLException.class);
            lease.close();
            assertThat(lease.isClosed()).isTrue();
            assertThat(CarlosDataSource.isConnectionTracked(lease)).isFalse();
            assertThat(CarlosDataSource.isConnectionTracked(unaffected)).isTrue();
            assertThat(unaffected.isValid(1)).isTrue();
        }
    }

    @Test
    void shouldRejectLateHandoff_whenShutdownWinsDuringCheckout() throws Exception {
        var acquired = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        var candidate = mock(Connection.class);
        var source = mock(DataSource.class);
        when(source.getConnection()).thenAnswer(call -> {
            acquired.countDown();
            if (!resume.await(10, TimeUnit.SECONDS)) throw new SQLException("Checkout stalled");
            return candidate;
        });
        try (var pool = new CarlosDataSource() {
            @Override protected DataSource createDataSource() { return source; }
        }; var executor = Executors.newSingleThreadExecutor()) {
            var borrower = executor.submit(() -> pool.getConnection());
            try {
                assertThat(acquired.await(3, TimeUnit.SECONDS)).isTrue();
                pool.close();
            } finally {
                resume.countDown();
            }
            assertThatThrownBy(() -> borrower.get(3, TimeUnit.SECONDS)).hasCauseInstanceOf(SQLException.class);
            verify(candidate).close();
            assertThat(CarlosDataSource.trackedConnectionCount()).isZero();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldLetClaimedReturnFinish_whenShutdownArrivesDuringRollback(boolean late) throws Exception {
        var driver = new AtomicReference<Connection>();
        var resetting = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        try (var pool = singleSlotPool(driver); var executor = Executors.newFixedThreadPool(2);
             var other = singleSlotPool(new AtomicReference<>())) {
            var lease = late ? pool.createDataSource().getConnection() : pool.getConnection();
            var physical = driver.get().unwrap(Connection.class);
            startTransaction(lease);
            doAnswer(call -> {
                resetting.countDown();
                if (!resume.await(10, TimeUnit.SECONDS)) throw new SQLException("Reset stalled");
                physical.rollback();
                return null;
            }).when(driver.get()).rollback();
            var returning = executor.submit(() -> {
                if (late) pool.returnOrEvict(lease);
                else lease.close();
                return null;
            });
            assertThat(resetting.await(3, TimeUnit.SECONDS)).isTrue();
            var stopping = executor.submit(() -> { pool.close(); return null; });
            try {
                long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
                while (!pool.isClosed() && System.nanoTime() < end) Thread.sleep(5);
                assertThat(pool.isClosed()).isTrue();
                assertThatThrownBy(pool::getConnection).isInstanceOf(SQLException.class);
                try (var unaffected = other.getConnection()) {
                    assertThat(unaffected.isValid(1)).isTrue();
                }
                assertThat(stopping.isDone()).isFalse();
                verify(driver.get(), never()).abort(any());
                Thread.currentThread().interrupt();
                try {
                    assertThatThrownBy(pool::close).isInstanceOf(SQLException.class)
                            .hasCauseInstanceOf(InterruptedException.class);
                } finally {
                    assertThat(Thread.interrupted()).isTrue();
                }
            } finally {
                resume.countDown();
            }
            returning.get(3, TimeUnit.SECONDS);
            stopping.get(3, TimeUnit.SECONDS);
            assertThat(physical.isClosed()).isTrue();
            assertThat(CarlosDataSource.isConnectionTracked(lease)).isFalse();
        }
    }

    @Test
    void shouldReportIncompleteDrain_whenAReturnExceedsTheShutdownBudget() throws Exception {
        var driver = new AtomicReference<Connection>();
        var resetting = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        try (var pool = singleSlotPool(driver); var executor = Executors.newSingleThreadExecutor();
             var owner = Executors.newSingleThreadExecutor();
             var request = DriverManager.getConnection(pool.getUrl());
             var report = DriverManager.getConnection(pool.getUrl())) {
            var lease = owner.submit(() -> pool.getConnection()).get(5, TimeUnit.SECONDS);
            owner.submit(() -> track(request)).get(5, TimeUnit.SECONDS);
            var detached = owner.submit(() -> track(report)).get(5, TimeUnit.SECONDS);
            CarlosDataSource.detachFromRequestCleanup(detached);
            var physical = driver.get().unwrap(Connection.class);
            startTransaction(lease);
            doAnswer(call -> {
                resetting.countDown();
                if (!resume.await(20, TimeUnit.SECONDS)) throw new SQLException("Reset stalled");
                physical.rollback();
                return null;
            }).when(driver.get()).rollback();
            var returning = executor.submit(() -> { lease.close(); return null; });
            try {
                assertThat(resetting.await(3, TimeUnit.SECONDS)).isTrue();
                assertThatThrownBy(pool::close).isInstanceOf(SQLTimeoutException.class)
                        .hasMessageContaining("shutdown incomplete");
                assertThat(physical.isClosed()).isFalse();
                assertThat(CarlosDataSource.isConnectionTracked(lease)).isTrue();

                // Skip only the pool-owned return. Other leases still follow their own lifetimes.
                owner.submit(CarlosDataSource::releaseThreadConnections).get(3, TimeUnit.SECONDS);
                assertThat(CarlosDataSource.isConnectionTracked(lease)).isTrue();
                assertThat(request.isClosed()).isTrue();
                try (var statement = detached.prepareStatement("SELECT 1"); var rows = statement.executeQuery()) {
                    assertThat(rows.next()).isTrue();
                }
                owner.submit(CarlosDataSource::clearTrackingState).get(3, TimeUnit.SECONDS);
                assertThat(report.isClosed()).isTrue();
                assertThat(CarlosDataSource.isConnectionTracked(lease)).isFalse();
                assertThat(physical.isClosed()).isFalse();
                assertThat(returning.isDone()).isFalse();
            } finally {
                resume.countDown();
            }
            returning.get(5, TimeUnit.SECONDS);
            pool.close();
            assertThat(physical.isClosed()).isTrue();
            assertThat(CarlosDataSource.isConnectionTracked(lease)).isFalse();
        }
    }

    @Test
    void shouldPreserveDriverFailureAndFinishCleanup_whenShutdownAbortThrows() throws Exception {
        var driver = new AtomicReference<Connection>();
        var pool = singleSlotPool(driver);
        var lease = pool.getConnection();
        var physical = driver.get().unwrap(Connection.class);
        var driverFailure = new NullPointerException("driver abort failed");
        doThrow(driverFailure).when(driver.get()).abort(any());
        var evictionFailure = new IllegalStateException("failed to evict");
        var hikari = spy(hikariReference(pool).get());
        doThrow(evictionFailure).when(hikari).evictConnection(any());
        hikariReference(pool).set(hikari);
        assertThatThrownBy(pool::close).isSameAs(driverFailure).hasSuppressedException(evictionFailure);
        assertThat(physical.isClosed()).isTrue();
        assertThat(lease.isClosed()).isTrue();
        assertThat(pool.getDiscardFailureCount()).isEqualTo(2);
        assertThat(CarlosDataSource.isConnectionTracked(lease)).isFalse();
    }

    @Test
    void shouldDiscardTheSlot_whenThePhysicalSessionDiesBeforeReturn() throws Exception {
        var driver = new AtomicReference<Connection>();
        try (var pool = singleSlotPool(driver)) {
            var lease = pool.getConnection();
            var original = driver.get();
            original.close();
            lease.close();
            assertThat(pool.getNumActive()).isZero();
            try (var next = pool.getConnection()) {
                assertThat(driver.get()).isNotSameAs(original);
                assertThat(next.isValid(1)).isTrue();
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"none", "metadata", "admission"})
    void shouldCloseNativeBinaryStatements_whenOnlyTheParentLeaseIsReturned(String guard) throws Exception {
        var driver = new AtomicReference<Connection>();
        try (var pool = singleSlotPool(driver)) {
            if (guard.equals("metadata")) pool.enableCdsMetadataGuard();
            if (guard.equals("admission")) pool.installCdsAdmissionState(new CdsJdbcAdmissionState("fixture"));
            try (var lease = pool.getConnection()) {
                var physical = driver.get();
                var maria = mock(org.mariadb.jdbc.Connection.class);
                var abandoned = mock(org.mariadb.jdbc.ServerPreparedStatement.class);
                var explicit = mock(org.mariadb.jdbc.ServerPreparedStatement.class);
                var parameters = mock(java.sql.ParameterMetaData.class);
                when(abandoned.getParameterMetaData()).thenReturn(parameters);
                when(explicit.getParameterMetaData()).thenReturn(parameters);
                org.mockito.Mockito.doReturn(maria).when(physical).unwrap(org.mariadb.jdbc.Connection.class);
                when(physical.isWrapperFor(org.mariadb.jdbc.Connection.class)).thenReturn(true);
                when(maria.prepareInternal("SELECT 1", Statement.NO_GENERATED_KEYS, ResultSet.TYPE_FORWARD_ONLY,
                        ResultSet.CONCUR_READ_ONLY, true)).thenReturn(abandoned, explicit);
                var capability = lease.unwrap(CdsBinaryReads.Capability.class);
                var statement = CdsBinaryReads.prepare(lease, "SELECT 1");
                assertThat(statement.getConnection()).isSameAs(lease);
                CdsBinaryReads.prepare(lease, "SELECT 1").close();
                verify(explicit).close();
                verify(abandoned, never()).close();
                lease.close();
                statement.close();
                verify(abandoned).close();
                verify(explicit).close();
                assertThat(statement.isClosed()).isTrue();
                try (var next = pool.getConnection()) {
                    assertThat(driver.get()).isSameAs(physical);
                    assertThat(next.isValid(1)).isTrue();
                    assertThatThrownBy(() -> capability.prepareCdsBinaryRead("SELECT 1"))
                            .isInstanceOf(SQLException.class);
                }
            }
        }
    }

    @Test
    void shouldRetireCustomConnectionsOnce_whenShutdownSeesTheSameFailureTwice() throws Exception {
        var source = mock(DataSource.class);
        var first = mock(Connection.class);
        var second = mock(Connection.class);
        var failure = new SQLException("driver stopped");
        when(source.getConnection()).thenReturn(first, second);
        doThrow(failure).when(first).close();
        doThrow(failure).when(second).close();
        var pool = new CarlosDataSource() {
            @Override protected DataSource createDataSource() { return source; }
        };
        try (var a = pool.getConnection(); var b = pool.getConnection()) {
            assertThatThrownBy(pool::close).isSameAs(failure);
            assertThatThrownBy(pool::close).isSameAs(failure);
            assertThat(a.isClosed()).isTrue();
            assertThat(b.isClosed()).isTrue();
            assertThat(failure.getSuppressed()).isEmpty();
            assertThat(pool.getDiscardFailureCount()).isEqualTo(2);
            assertThat(CarlosDataSource.trackedConnectionCount()).isZero();
        }
        verify(first).close();
        verify(second).close();
        var late = mock(Connection.class);
        pool.returnOrEvict(late);
        verify(late).close();
    }

    @Test
    void shouldKeepDedicatedCdsSessionsIndependentOfPoolAndRejectAChangedSession() throws Exception {
        var driver = mock(java.sql.Driver.class);
        var maintenance = mock(Connection.class);
        var ordinary = mock(Connection.class);
        var statement = mock(java.sql.PreparedStatement.class);
        var rows = mock(ResultSet.class);
        when(driver.connect(anyString(), any())).thenReturn(maintenance, ordinary);
        when(ordinary.prepareStatement("SELECT CONNECTION_ID(),@@autocommit")).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(rows);
        when(rows.next()).thenReturn(true);
        var session = new AtomicInteger(21);
        when(rows.getLong(1)).thenAnswer(call -> (long) session.get());
        try (var pool = new CarlosDataSource()) {
            pool.setDriver(driver);
            pool.setUrl("jdbc:mysql://localhost/fixture");
            try (var dedicated = pool.openUnpooledCdsMaintenanceConnection();
                 var admission = pool.acquireOrdinaryAdmissionLease()) {
                assertThat(dedicated).isSameAs(maintenance);
                assertThat(pool.isPoolInitialized()).isFalse();
                assertThat(CarlosDataSource.trackedConnectionCount()).isZero();
                admission.verify();
                session.incrementAndGet();
                assertThatThrownBy(admission::verify).isInstanceOfSatisfying(SQLException.class,
                        failure -> assertThat(failure.getSQLState()).isEqualTo("08007"));
                admission.close();
                assertThatThrownBy(admission::verify).isInstanceOfSatisfying(SQLException.class,
                        failure -> assertThat(failure.getSQLState()).isEqualTo("08003"));
            }
        }
        verify(maintenance).close();
        verify(ordinary).setAutoCommit(false);
        verify(ordinary).rollback();
        verify(ordinary, never()).commit();
        verify(ordinary).close();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldKeepInitialCdsAdmissionFailure_whenDedicatedSessionCleanupFails(boolean same) throws Exception {
        var driver = mock(java.sql.Driver.class);
        var raw = mock(Connection.class);
        var failure = new SQLException("admission failed");
        var cleanup = same ? failure : new SQLException("rollback failed");
        when(driver.connect(anyString(), any())).thenReturn(raw);
        doThrow(failure).when(raw).setAutoCommit(false);
        doThrow(cleanup).when(raw).rollback();
        try (var pool = new CarlosDataSource()) {
            pool.setDriver(driver);
            pool.setUrl("jdbc:mariadb://localhost/fixture");
            assertThatThrownBy(pool::acquireOrdinaryAdmissionLease).isSameAs(failure);
            assertThat(pool.isPoolInitialized()).isFalse();
        }
        if (same) assertThat(failure.getSuppressed()).isEmpty();
        else assertThat(failure.getSuppressed()).containsExactly(cleanup);
        verify(raw).close();
    }

    @Test
    void shouldRequireDrainedPoolForGuardSetupAndRejectDuplicateAdmission() throws Exception {
        try (var pool = new CarlosDataSource()) {
            pool.setUrl("jdbc:h2:mem:admission_" + UUID.randomUUID());
            try (var lease = pool.getConnection()) {
                assertThatThrownBy(pool::enableCdsMetadataGuard)
                        .isInstanceOf(IllegalStateException.class).hasMessageContaining("drained");
                assertThatThrownBy(() -> pool.installCdsAdmissionState(new CdsJdbcAdmissionState("fixture")))
                        .isInstanceOf(IllegalStateException.class).hasMessageContaining("drained");
            }
        }
        try (var pool = new CarlosDataSource()) {
            var state = new CdsJdbcAdmissionState("first");
            pool.installCdsAdmissionState(state);
            assertThatThrownBy(() -> pool.installCdsAdmissionState(new CdsJdbcAdmissionState("other")))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("already initialized");
            assertThat(pool.getCdsAdmissionState()).isSameAs(state);
        }
    }

    @Test
    void shouldClearOptionalDriverSettingsBeforeTheFirstCheckout() throws Exception {
        try (var pool = new CarlosDataSource()) {
            pool.setUrl("jdbc:h2:mem:unused");
            pool.setUrl(null);
            assertThat(pool.getUrl()).isNull();
            pool.setUrl("  ");
            assertThatThrownBy(pool::createConnectionFactory)
                    .isInstanceOf(SQLException.class).hasMessageContaining("URL is not configured");
            pool.setDriverClassName("  ");
            pool.setUrl("jdbc:h2:mem:cleared_" + UUID.randomUUID());
            pool.addConnectionProperty(null, "ignored");
            pool.setConnectionProperties("UNKNOWN_OPTION=1");
            pool.setConnectionProperties("  ");
            pool.addConnectionProperty("UNKNOWN_OPTION", "2");
            pool.setConnectionProperties(null);
            pool.setConnectionInitSqls(java.util.Arrays.asList(null, " ", " SELECT 1 "));
            assertThat(pool.getConnectionInitSqls()).containsExactly("SELECT 1");
            pool.setConnectionInitSqls(null);
            assertThat(pool.getConnectionInitSqls()).isEmpty();
            try (var lease = pool.getConnection()) {
                assertThat(lease.isValid(1)).isTrue();
            }
        }
    }

    @Test
    void shouldRejectConfigurationChanges_whenInitializedOrClosed() throws Exception {
        try (var pool = new CarlosDataSource()) {
            pool.setDriverClassName("org.h2.Driver");
            pool.setUrl("jdbc:h2:mem:setters_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
            pool.setUsername("sa");
            pool.setPassword("");
            pool.setMaxTotal(0);
            assertThat(pool.getMaxTotal()).isEqualTo(CarlosHikariPoolBridge.DEFAULT_MAX_POOL_SIZE);
            pool.setMaxTotal(2);

            assertThatThrownBy(() -> pool.setValidationQueryTimeout(null)).isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> pool.setValidationQueryTimeout(java.time.Duration.ZERO))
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

            assertFrozen(pool);
            assertThat(pool.getMaxTotal()).isEqualTo(2);
            pool.close();
            assertFrozen(pool);
        }
    }

    private static void assertFrozen(CarlosDataSource pool) {
        assertThatThrownBy(() -> pool.setMaxTotal(-1)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> pool.setMaxTotal(5)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> pool.setMinIdle(2)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> pool.setMaxWaitMillis(4_000L)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> pool.setMaxWait(Duration.ofSeconds(4))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> pool.setValidationQueryTimeout(Duration.ofSeconds(3)))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> pool.setMaxLifetimeMillis(60_000L)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> pool.setLeakDetectionThresholdMillis(5_000L)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> pool.setKeepaliveTimeMillis(0L)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> pool.setCaptureAcquisitionTraces(false)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> pool.setTestOnBorrow(true)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> pool.setUrl("jdbc:h2:mem:changed")).isInstanceOf(IllegalStateException.class);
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

    // Instrument the physical driver below Hikari. A failure outside Hikari's
    // proxy cannot reproduce a failure inside its rollback/reset/recycle path.
    @Test
    void shouldDiscardTheSession_whenClosingAnAbandonedMetadataCursorFails() throws Exception {
        var driver = new AtomicReference<Connection>();
        try (var pool = singleSlotPool(driver); var observer = DriverManager.getConnection(pool.getUrl());
                var lease = pool.getConnection()) {
            long original = sessionId(lease);
            var metadata = mock(java.sql.DatabaseMetaData.class);
            var cursor = mock(ResultSet.class);
            when(driver.get().getMetaData()).thenReturn(metadata);
            when(metadata.getCatalogs()).thenReturn(cursor);
            doThrow(new SQLException("cursor cleanup failed")).when(cursor).close();
            lease.getMetaData().getCatalogs();
            assertThatThrownBy(lease::close).isInstanceOf(SQLException.class).hasMessage("cursor cleanup failed");
            try (var next = pool.getConnection()) {
                assertThat(sessionId(next)).isNotEqualTo(original);
                assertThat(observer.isValid(1)).isTrue();
            }
        }
    }

    @Test
    void shouldCloseLateMetadataResults_whenTheLeaseRetiresDuringTheDriverCall() throws Exception {
        var driver = new AtomicReference<Connection>();
        try (var pool = singleSlotPool(driver); var lease = pool.getConnection()) {
            var metadata = mock(java.sql.DatabaseMetaData.class);
            var cursor = mock(ResultSet.class);
            when(driver.get().getMetaData()).thenReturn(metadata);
            when(metadata.getCatalogs()).thenAnswer(call -> {
                lease.close();
                return cursor;
            });
            var tracked = lease.getMetaData();
            assertThatThrownBy(tracked::getCatalogs).isInstanceOf(SQLException.class);
            verify(cursor).close();
        }
    }

    private static CarlosDataSource singleSlotPool(AtomicReference<Connection> driver) {
        var pool = new CarlosDataSource() {
            @Override
            protected CarlosConnectionFactory createConnectionFactory() throws SQLException {
                var factory = super.createConnectionFactory();
                return () -> {
                    var connection = mock(Connection.class, delegatesTo(factory.createConnection()));
                    driver.set(connection);
                    return connection;
                };
            }
        };
        pool.setUrl("jdbc:h2:mem:lease_" + UUID.randomUUID());
        pool.setMaxTotal(1);
        pool.setTestOnBorrow(false);
        return pool;
    }

    private static long sessionId(Connection connection) throws SQLException {
        try (var statement = connection.createStatement(); var rows = statement.executeQuery("SELECT SESSION_ID()")) {
            assertThat(rows.next()).isTrue();
            return rows.getLong(1);
        }
    }

    private static void startTransaction(Connection connection) throws SQLException {
        try (var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE lease_probe (id INT PRIMARY KEY)");
            connection.setAutoCommit(false);
            statement.executeUpdate("INSERT INTO lease_probe VALUES (1)");
        }
    }

    private static void assertNoRows(Connection connection) throws SQLException {
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT COUNT(*) FROM lease_probe")) {
            assertThat(rows.next()).isTrue();
            assertThat(rows.getInt(1)).isZero();
        }
    }

    @ParameterizedTest
    @CsvSource({
            "rollback, sql", "setAutoCommit, sql", "clearWarnings, sql",
            "rollback, runtime", "setAutoCommit, runtime", "clearWarnings, runtime",
            "rollback, error"
    })
    void shouldDiscardThePhysicalSession_whenReturnCleanupFails(String step, String kind) throws Exception {
        var driver = new AtomicReference<Connection>();
        try (var pool = singleSlotPool(driver); var observer = DriverManager.getConnection(pool.getUrl())) {
            var lease = pool.getConnection();
            long original = sessionId(lease);
            startTransaction(lease);
            Throwable failure = switch (kind) {
                case "sql" -> new SQLException("Failed " + step, "HY000");
                case "runtime" -> new IllegalStateException("Failed " + step);
                default -> new AssertionError("Failed " + step);
            };
            switch (step) {
                case "rollback" -> doThrow(failure).when(driver.get()).rollback();
                case "setAutoCommit" -> doThrow(failure).when(driver.get()).setAutoCommit(true);
                case "clearWarnings" -> doThrow(failure).when(driver.get()).clearWarnings();
                default -> throw new AssertionError(step);
            }

            assertThatThrownBy(lease::close).isSameAs(failure);
            assertThat(lease.isClosed()).isTrue();
            assertThat(CarlosDataSource.isConnectionTracked(lease)).isFalse();
            assertThat(pool.getNumActive()).isZero();
            try (var next = pool.getConnection()) {
                assertThat(sessionId(next)).isNotEqualTo(original);
                assertThat(next.getAutoCommit()).isTrue();
                assertNoRows(next);
                next.setAutoCommit(false);
                next.commit();
            }
            assertNoRows(observer);
        }
    }

    @Test
    void shouldResetAndReuseTheSession_whenReturningAnUncommittedTransaction() throws Exception {
        try (var pool = singleSlotPool(new AtomicReference<>())) {
            long original;
            int isolation;
            int timeout;
            try (var lease = pool.getConnection()) {
                original = sessionId(lease);
                isolation = lease.getTransactionIsolation();
                timeout = lease.getNetworkTimeout();
                lease.setTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE);
                lease.setNetworkTimeout(Runnable::run, 12345);
                startTransaction(lease);
                var point = lease.setSavepoint("after_insert");
                lease.rollback(point);
                lease.releaseSavepoint(point);
                lease.setReadOnly(true);
            }
            try (var next = pool.getConnection()) {
                assertThat(sessionId(next)).isEqualTo(original);
                assertThat(next.getTransactionIsolation()).isEqualTo(isolation);
                assertThat(next.getNetworkTimeout()).isEqualTo(timeout);
                assertThat(next.getAutoCommit()).isTrue();
                assertThat(next.isReadOnly()).isFalse();
                org.junit.jupiter.api.Assertions.assertNull(next.getWarnings());
                assertNoRows(next);
            }
        }
    }

    @Test
    void shouldKeepTheSessionReusable_whenAnUncheckedDriverFailureOccursOutsideCleanup() throws Exception {
        var driver = new AtomicReference<Connection>();
        try (var pool = singleSlotPool(driver)) {
            long original;
            try (var lease = pool.getConnection()) {
                original = sessionId(lease);
                var failure = new IllegalStateException("Driver read failed");
                doThrow(failure).when(driver.get()).getCatalog();
                assertThatThrownBy(lease::getCatalog).isSameAs(failure);
            }
            try (var next = pool.getConnection()) {
                assertThat(sessionId(next)).isEqualTo(original);
            }
        }
    }

    @Test
    void shouldKeepTheSessionReusable_whenOrdinarySqlFailsOutsideCleanup() throws Exception {
        try (var pool = singleSlotPool(new AtomicReference<>())) {
            long original;
            try (var lease = pool.getConnection(); var statement = lease.createStatement()) {
                original = sessionId(lease);
                assertThatThrownBy(() -> statement.execute("SELECT * FROM missing_table"))
                        .isInstanceOf(SQLException.class);
                assertThat(sessionId(lease)).isEqualTo(original);
            }
            try (var next = pool.getConnection()) {
                assertThat(sessionId(next)).isEqualTo(original);
            }
        }
    }

    @Test
    void shouldFinishResetWithoutEviction_whenAbortArrivesDuringRollback() throws Exception {
        var driver = new AtomicReference<Connection>();
        var rolledBack = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        try (var pool = singleSlotPool(driver); var executor = Executors.newFixedThreadPool(2)) {
            var lease = pool.getConnection();
            startTransaction(lease);
            var physical = driver.get().unwrap(Connection.class);
            // Pause after rollback but before Hikari reads the physical handle
            // to restore auto-commit. Concurrent eviction used to null it here.
            doAnswer(call -> {
                physical.rollback();
                rolledBack.countDown();
                if (!resume.await(10, TimeUnit.SECONDS)) throw new SQLException("Rollback timed out");
                return null;
            }).when(driver.get()).rollback();
            var closing = executor.submit(() -> {
                lease.close();
                return null;
            });
            try {
                assertThat(rolledBack.await(5, TimeUnit.SECONDS)).isTrue();
                executor.submit(() -> {
                    CarlosDataSource.detachFromRequestCleanup(lease);
                    lease.abort(Runnable::run);
                    return null;
                }).get(2, TimeUnit.SECONDS);
                verify(driver.get(), never()).abort(any());
                assertThat(pool.getNumActive()).isOne();
            } finally {
                resume.countDown();
            }
            closing.get(5, TimeUnit.SECONDS);
            assertThat(lease.isClosed()).isTrue();
            assertThat(CarlosDataSource.isConnectionTracked(lease)).isFalse();
            try (var next = pool.getConnection()) {
                assertThat(next.getAutoCommit()).isTrue();
                assertNoRows(next);
            }
        }
    }

    @Test
    void shouldKeepTheLeaseOutOfCirculation_whenCloseArrivesDuringAbort() throws Exception {
        var driver = new AtomicReference<Connection>();
        var aborting = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        try (var pool = singleSlotPool(driver); var executor = Executors.newFixedThreadPool(2);
             var observer = DriverManager.getConnection(pool.getUrl())) {
            var lease = pool.getConnection();
            long original = sessionId(lease);
            startTransaction(lease);
            doAnswer(call -> {
                aborting.countDown();
                if (!resume.await(10, TimeUnit.SECONDS)) throw new SQLException("Abort timed out");
                return null;
            }).when(driver.get()).abort(any());
            var abort = executor.submit(() -> {
                lease.abort(Runnable::run);
                return null;
            });
            try {
                assertThat(aborting.await(5, TimeUnit.SECONDS)).isTrue();
                executor.submit(() -> {
                    lease.close();
                    return null;
                }).get(2, TimeUnit.SECONDS);
                assertThat(pool.getNumIdle()).isZero();
                assertThat(pool.getNumActive()).isOne();
            } finally {
                resume.countDown();
            }
            abort.get(5, TimeUnit.SECONDS);
            assertThat(lease.isClosed()).isTrue();
            assertThat(CarlosDataSource.isConnectionTracked(lease)).isFalse();
            assertThat(pool.getNumActive()).isZero();
            try (var next = pool.getConnection()) {
                assertThat(sessionId(next)).isNotEqualTo(original);
                assertNoRows(next);
                assertNoRows(observer);
            }
        }
    }

    @Test
    void shouldEvictAndPropagateTheFailure_whenPhysicalAbortThrows() throws Exception {
        var driver = new AtomicReference<Connection>();
        try (var pool = singleSlotPool(driver); var observer = DriverManager.getConnection(pool.getUrl())) {
            var lease = pool.getConnection();
            long original = sessionId(lease);
            startTransaction(lease);
            var failure = new SQLException("Driver abort failed", "HY000");
            doThrow(failure).when(driver.get()).abort(any());

            assertThatThrownBy(() -> lease.abort(Runnable::run)).isSameAs(failure);
            assertThat(pool.getDiscardFailureCount()).isOne();
            assertThat(lease.isClosed()).isTrue();
            assertThat(pool.getNumActive()).isZero();
            assertThat(CarlosDataSource.isConnectionTracked(lease)).isFalse();
            try (var next = pool.getConnection()) {
                assertThat(sessionId(next)).isNotEqualTo(original);
                assertNoRows(next);
                assertNoRows(observer);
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
    void shouldPreserveDelegateForAbortFallback_whenInitialEvictionFails() throws Exception {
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

            var ref = hikariReference(pool);
            var realHikari = ref.get();
            var failingHikari = spy(realHikari);
            doThrow(new IllegalStateException("synthetic eviction failure")).doCallRealMethod()
                    .when(failingHikari).evictConnection(any());
            ref.set(failingHikari);
            try {
                assertThatThrownBy(() -> pool.invalidateConnection(lease))
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessage("synthetic eviction failure");
                // Fallback abort must still reach the physical connection instead of hitting RETIRED.
                lease.abort(Runnable::run);
                assertThat(abortInvoked.get()).isTrue();
                assertThat(pool.getNumActive()).isZero();
            } finally {
                ref.set(realHikari);
                lease.close();
            }
            assertThat(lease.isClosed()).isTrue();
            assertThat(CarlosDataSource.isConnectionTracked(lease)).isFalse();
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
                    lease.close();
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
    void shouldRejectConfigurationChanges_whenClosedBeforeTheFirstCheckout() throws Exception {
        var pool = new CarlosDataSource();
        pool.close();
        assertFrozen(pool);
    }

    @Test
    void shouldAllowShutdownDuringDriverDiscovery_whenAcceptsUrlBlocks() throws Exception {
        var probing = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var driver = new org.h2.Driver() {
            @Override
            public boolean acceptsURL(String url) {
                probing.countDown();
                try {
                    release.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
                return false;
            }
        };
        DriverManager.registerDriver(driver);
        try (var pool = new CarlosDataSource(); var executor = Executors.newFixedThreadPool(2)) {
            pool.setDriverClassName(driver.getClass().getName());
            pool.setUrl("jdbc:h2:mem:stalled_discovery");
            var startup = executor.submit(pool::createDataSource);
            try {
                assertThat(probing.await(3, TimeUnit.SECONDS)).isTrue();
                var shutdown = executor.submit(() -> {
                    pool.close();
                    return pool.isClosed();
                });
                assertThat(shutdown.get(2, TimeUnit.SECONDS)).isTrue();
            } finally {
                release.countDown();
            }
            assertThatThrownBy(() -> startup.get(3, TimeUnit.SECONDS)).hasCauseInstanceOf(SQLException.class);
        } finally {
            DriverManager.deregisterDriver(driver);
        }
    }

    @Test
    void shouldCloseWithoutBlocking_whenColdPoolStartupStalls() throws Exception {
        var opening = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var physicalClosed = new CountDownLatch(1);
        try (var pool = new CarlosDataSource() {
            @Override
            protected CarlosConnectionFactory createConnectionFactory() throws SQLException {
                var factory = super.createConnectionFactory();
                return () -> {
                    opening.countDown();
                    while (true) {
                        try {
                            if (!release.await(10, TimeUnit.SECONDS)) throw new SQLException("Stalled open");
                            break;
                        } catch (InterruptedException ignored) {
                            // Simulate a driver connect that ignores thread interruption.
                        }
                    }
                    var physical = factory.createConnection();
                    var wrapped = mock(Connection.class, delegatesTo(physical));
                    doAnswer(call -> {
                        physicalClosed.countDown();
                        physical.close();
                        return null;
                    }).when(wrapped).close();
                    return wrapped;
                };
            }
        }; var executor = Executors.newFixedThreadPool(2)) {
            pool.setUrl("jdbc:h2:mem:stall_close_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
            pool.setMaxTotal(1);
            pool.setMaxWaitMillis(5_000L);

            var initFuture = executor.submit(() -> {
                pool.createDataSource();
                return null;
            });
            assertThat(opening.await(3, TimeUnit.SECONDS)).isTrue();

            try {
                // Getters, immutable-setter rejection, and close() must not block on the stalled open.
                var controlCheck = executor.submit(() -> {
                    assertThat(pool.getMaxTotal()).isOne();
                    assertThatThrownBy(() -> pool.setUrl("jdbc:h2:mem:other"))
                            .isInstanceOf(IllegalStateException.class);
                    pool.close();
                    assertThat(pool.isClosed()).isTrue();
                    return true;
                });
                assertThat(controlCheck.get(2, TimeUnit.SECONDS)).isTrue();
            } finally {
                release.countDown();
            }

            assertThatThrownBy(() -> initFuture.get(5, TimeUnit.SECONDS))
                    .hasCauseInstanceOf(SQLException.class);
            assertThat(pool.isPoolInitialized()).isFalse();
            assertThat(physicalClosed.await(5, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void shouldFreezeSettingsBeforeOpening_whenTheFirstConnectionStalls() throws Exception {
        var opening = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var pool = new CarlosDataSource() {
            @Override
            protected CarlosConnectionFactory createConnectionFactory() throws SQLException {
                var factory = super.createConnectionFactory();
                return () -> {
                    opening.countDown();
                    try {
                        if (!release.await(10, TimeUnit.SECONDS)) throw new SQLException("Stalled open");
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new SQLException("Interrupted open", interrupted);
                    }
                    return factory.createConnection();
                };
            }
        }; var executor = Executors.newFixedThreadPool(2)) {
            pool.setUrl("jdbc:h2:mem:stall_sync_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
            pool.setMaxTotal(1);
            pool.setMinIdle(0);

            var initFuture = executor.submit(pool::createDataSource);
            assertThat(opening.await(3, TimeUnit.SECONDS)).isTrue();
            try {
                executor.submit(() -> {
                    assertFrozen(pool);
                    assertThat(pool.getMaxTotal()).isOne();
                    return null;
                }).get(2, TimeUnit.SECONDS);
            } finally {
                release.countDown();
            }

            var hikari = (com.zaxxer.hikari.HikariDataSource) initFuture.get(5, TimeUnit.SECONDS);
            assertThat(hikari.getMaximumPoolSize()).isOne();
            assertThat(hikari.getMinimumIdle()).isZero();
            assertThat(hikari.getConnectionTimeout()).isEqualTo(20_000L);
            assertThat(hikari.getValidationTimeout()).isEqualTo(5_000L);
            assertThat(hikari.getMaxLifetime()).isEqualTo(540_000L);
            assertThat(hikari.getLeakDetectionThreshold()).isZero();
        }
    }

    @Test
    void shouldWaitForAReleasedSlot_whenConfiguredWithALongerValidatedCheckout() throws Exception {
        try (var pool = singleSlotPool(new AtomicReference<>()); var callers = Executors.newSingleThreadExecutor()) {
            pool.setTestOnBorrow(true);
            pool.setMinIdle(1);
            pool.setMaxWaitMillis(3_000L);
            try (var held = pool.getConnection()) {
                var waiting = callers.submit(() -> {
                    try (var next = pool.getConnection()) {
                        return next.isValid(1);
                    }
                });
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
                while (pool.getNumWaiters() == 0 && System.nanoTime() < deadline) {
                    Thread.sleep(10);
                }
                assertThat(pool.getNumWaiters()).isOne();
                assertThat(pool.getNumIdle()).isZero();
                assertThat(pool.getNumActive()).isOne();
                assertThatThrownBy(() -> waiting.get(750, TimeUnit.MILLISECONDS))
                        .isInstanceOf(TimeoutException.class);
                held.close();
                assertThat(waiting.get(3, TimeUnit.SECONDS)).isTrue();
                assertThat(pool.getNumWaiters()).isZero();
                assertThat(pool.getNumIdle()).isOne();
                assertThat(pool.getCheckoutTimeoutCount()).isZero();
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldEvictBeforePropagatingError_whenHikariPingsAnAgedEntry(boolean extraValidation) throws Exception {
        var driver = new AtomicReference<Connection>();
        try (var pool = singleSlotPool(driver)) {
            pool.setMinIdle(1);
            pool.setTestOnBorrow(extraValidation);
            try (var first = pool.getConnection()) {
                assertThat(first.isValid(1)).isTrue();
            }
            var stale = driver.get();
            var failure = new AssertionError("aged socket ping failed");
            doThrow(failure).when(stale).isValid(anyInt());
            Thread.sleep(Duration.ofMillis(650)); // Outside Hikari's 500 ms validation bypass.
            assertThatThrownBy(pool::getConnection).isSameAs(failure);
            assertThat(pool.getNumActive()).isZero();
            assertThat(CarlosDataSource.trackedConnectionCount()).isZero();
            try (var replacement = pool.getConnection()) {
                assertThat(driver.get()).isNotSameAs(stale);
                assertThat(replacement.isValid(1)).isTrue();
            }
        }
    }

    @Test
    void shouldBoundWarmCheckout_whenHikariCloserIsSaturated() throws Exception {
        var driver = new AtomicReference<Connection>();
        var closing = new CountDownLatch(1);
        var discarding = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var pool = singleSlotPool(driver); var callers = Executors.newSingleThreadExecutor()) {
            pool.setMinIdle(1);
            pool.setMaxWaitMillis(400L);
            try {
                // Occupy Hikari's closer and its single queue slot.
                try (var first = pool.getConnection()) {
                    blockPhysicalClose(driver.get(), closing, release);
                    pool.invalidateConnection(first);
                }
                assertThat(closing.await(3, TimeUnit.SECONDS)).isTrue();
                try (var second = pool.getConnection()) {
                    pool.invalidateConnection(second);
                }
                try (var third = pool.getConnection()) {
                    blockPhysicalClose(driver.get(), discarding, release);
                    org.mockito.Mockito.doReturn(false).when(driver.get()).isValid(anyInt());
                }
                Thread.sleep(Duration.ofMillis(650));
                var checkout = callers.submit(() -> {
                    try (var replacement = pool.getConnection()) {
                        assertThat(replacement.isClosed()).isFalse();
                    } catch (SQLTransientConnectionException exhausted) {
                        // The caller may legitimately exhaust the checkout budget.
                    }
                    return CarlosDataSource.trackedConnectionCount();
                });
                assertThat(discarding.await(3, TimeUnit.SECONDS)).isTrue();
                assertThat(checkout.get(2, TimeUnit.SECONDS)).isZero();
            } finally {
                release.countDown();
            }
        }
    }

    private static void blockPhysicalClose(Connection driver, CountDownLatch closing, CountDownLatch release)
            throws SQLException {
        var physical = driver.unwrap(org.h2.jdbc.JdbcConnection.class);
        doAnswer(call -> {
            try (physical) {
                closing.countDown();
                if (!release.await(10, TimeUnit.SECONDS)) throw new SQLException("Close still blocked");
            }
            return null;
        }).when(driver).close();
    }

    @Test
    void shouldHonorAShortDeadline_whenWarmPoolIsExhausted() throws Exception {
        try (var callers = Executors.newSingleThreadExecutor(); var pool = new CarlosDataSource()) {
            pool.setUrl("jdbc:h2:mem:short_wait_" + UUID.randomUUID());
            pool.setMaxTotal(1);
            pool.setMaxWaitMillis(300L);
            try (var held = pool.getConnection()) {
                assertThat(pool.getMaxWaitDuration()).isEqualTo(Duration.ofMillis(300));
                assertThat(pool.getCheckoutTimeoutCount()).isZero();
                var waiting = callers.submit(() -> {
                    try (var unexpected = pool.getConnection()) {
                        return unexpected.getAutoCommit();
                    }
                });
                assertThatThrownBy(() -> waiting.get(3, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(SQLTransientConnectionException.class);
                assertThat(held.isValid(1)).isTrue();
                assertThat(pool.getNumActive()).isOne();
                assertThat(pool.getCheckoutTimeoutCount()).isOne();
                assertThat(CarlosDataSource.trackedConnectionCount()).isOne();
            }
            try (var next = pool.getConnection()) {
                assertThat(next.isValid(1)).isTrue();
            }
        }
    }

    @Test
    void shouldPreserveUnexpectedWorkerFailure_whenAsyncCheckoutFailsBeforeDeadline() throws Exception {
        var source = mock(DataSource.class);
        var failure = new java.io.IOException("unexpected worker failure");
        when(source.getConnection()).thenAnswer(call -> { throw failure; });
        try (var pool = new CarlosDataSource() {
            @Override protected DataSource createDataSource() { return source; }
        }) {
            assertThatThrownBy(pool::getConnection).isInstanceOf(SQLException.class)
                    .hasMessage("JDBC checkout failed").hasCause(failure);
            assertThat(CarlosDataSource.trackedConnectionCount()).isZero();
        }
    }

    @Test
    void shouldPreserveTheCallerInterrupt_whenCheckingOutFromAWarmPool() throws Exception {
        try (var pool = new CarlosDataSource()) {
            pool.setUrl("jdbc:h2:mem:interrupted_" + UUID.randomUUID());
            pool.getConnection().close();
            Thread.currentThread().interrupt();
            try {
                assertThatThrownBy(pool::getConnection)
                        .isExactlyInstanceOf(SQLException.class)
                        .hasMessage("Interrupted during JDBC checkout")
                        .hasCauseInstanceOf(InterruptedException.class);
            } finally {
                assertThat(Thread.interrupted()).isTrue();
            }
            assertThat(pool.getNumActive()).isZero();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldExcludeImmediateTransientDriverFailuresFromTimeouts(boolean duringValidation) throws Exception {
        var source = mock(DataSource.class);
        var failure = new SQLTransientConnectionException("driver unavailable", "08006");
        var candidate = mock(Connection.class);
        if (duringValidation) {
            when(source.getConnection()).thenReturn(candidate);
            when(candidate.isValid(anyInt())).thenThrow(failure);
        } else {
            when(source.getConnection()).thenThrow(failure);
        }
        try (var pool = new CarlosDataSource() {
            @Override protected DataSource createDataSource() { return source; }
        }) {
            pool.setMaxTotal(1);
            pool.setTestOnBorrow(duringValidation);
            assertThatThrownBy(pool::getConnection).isSameAs(failure);
            assertThat(pool.getCheckoutTimeoutCount()).isZero();
            verify(candidate, times(duringValidation ? 2 : 0)).close();
        }
    }

    @Test
    void shouldReportCheckoutFailure_whenValidationTimesOutBeforeAnyStatement() throws Exception {
        var source = mock(DataSource.class);
        var candidate = mock(Connection.class);
        var timeout = new SQLTimeoutException("validation");
        when(source.getConnection()).thenReturn(candidate);
        when(candidate.isValid(anyInt())).thenThrow(timeout);
        try (var pool = new CarlosDataSource() {
            @Override protected DataSource createDataSource() { return source; }
        }) {
            pool.setMaxTotal(1);
            pool.setTestOnBorrow(true);
            assertThatThrownBy(pool::getConnection).isInstanceOf(SQLTransientConnectionException.class)
                    .hasCause(timeout);
            assertThat(pool.getCheckoutTimeoutCount()).isOne();
            verify(candidate, times(2)).close();
        }
    }

    @Test
    void shouldCountAnUnderlyingAcquisitionTimeoutOnce() throws Exception {
        var source = mock(DataSource.class);
        var failure = new SQLTimeoutException("driver timeout");
        when(source.getConnection()).thenThrow(failure);
        try (var pool = new CarlosDataSource() {
            @Override protected DataSource createDataSource() { return source; }
        }) {
            assertThatThrownBy(pool::getConnection).isSameAs(failure);
            assertThat(pool.getCheckoutTimeoutCount()).isOne();
        }
    }

    @Test
    void shouldStopRetrying_whenDriverInterruptsTheValidationWorker() throws Exception {
        var source = mock(DataSource.class);
        var candidate = mock(Connection.class);
        var failure = new SQLException("validation interrupted");
        when(source.getConnection()).thenReturn(candidate);
        doAnswer(call -> {
            assertThat(Thread.currentThread().isInterrupted()).isFalse();
            return null;
        }).when(candidate).close();
        when(candidate.isValid(1)).thenAnswer(call -> {
            Thread.currentThread().interrupt();
            throw failure;
        });
        try (var pool = new CarlosDataSource() {
            @Override protected DataSource createDataSource() { return source; }
        }) {
            pool.setMaxWaitMillis(900);
            pool.setTestOnBorrow(true);
            assertThatThrownBy(pool::getConnection).isSameAs(failure);
            verify(source).getConnection();
            verify(candidate).close();
            assertThat(Thread.currentThread().isInterrupted()).isFalse();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldCleanUpWithoutAnInterrupt_whenAnAsyncBorrowReturnsAfterCancellation(boolean validate) throws Exception {
        var source = mock(DataSource.class);
        var late = mock(Connection.class);
        var interruptedDuringClose = new CompletableFuture<Boolean>();
        doAnswer(call -> {
            interruptedDuringClose.complete(Thread.currentThread().isInterrupted());
            return null;
        }).when(late).close();
        when(source.getConnection()).thenAnswer(call -> {
            try {
                new CountDownLatch(1).await(5, TimeUnit.SECONDS);
            } catch (InterruptedException cancelled) {
                Thread.currentThread().interrupt();
            }
            return late;
        });
        try (var pool = new CarlosDataSource() {
            @Override protected DataSource createDataSource() { return source; }
        }) {
            pool.setTestOnBorrow(validate);
            pool.setMaxWaitMillis(500);
            assertThatThrownBy(pool::getConnection).isInstanceOf(SQLTransientConnectionException.class);
            assertThat(interruptedDuringClose.get(3, TimeUnit.SECONDS)).isFalse();
            verify(late).close();
            verify(late, never()).isValid(anyInt());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldPreserveTheWaiterException_whenWorkerStopsBeforeAcquisition(boolean validate) throws Exception {
        var source = mock(DataSource.class);
        var caller = Thread.currentThread();
        try (var pool = new CarlosDataSource() {
            @Override public boolean isPoolInitialized() { return true; }
            @Override protected DataSource createDataSource() {
                if (Thread.currentThread() != caller) Thread.currentThread().interrupt();
                return source;
            }
        }) {
            pool.setTestOnBorrow(validate);
            assertThatThrownBy(pool::getConnection)
                    .isExactlyInstanceOf(SQLException.class)
                    .hasMessage("Interrupted during JDBC checkout")
                    .hasCauseInstanceOf(InterruptedException.class);
            verify(source, never()).getConnection();
        }
    }

    @Test
    void shouldReturnConnectionOffCallerThread_whenCompletionWinsRaceWithExpiredWait() throws Exception {
        var returnedBy = new CompletableFuture<Thread>();
        Connection candidate = mock(Connection.class);
        doAnswer(call -> {
            returnedBy.complete(Thread.currentThread());
            return null;
        }).when(candidate).close();
        try (var pool = new CarlosDataSource()) {
            long deadline = System.nanoTime();
            var result = new CompletableFuture<Connection>();
            Thread worker = Thread.startVirtualThread(() -> result.complete(candidate));
            worker.join();

            // A completed future returns immediately even if get() is given a negative timeout.
            assertThatThrownBy(() -> CarlosConnectionCheckout.await(pool, result, worker, deadline))
                    .isInstanceOf(SQLTransientConnectionException.class)
                    .hasCauseInstanceOf(TimeoutException.class);
            assertThat(returnedBy.get(3, TimeUnit.SECONDS)).isNotSameAs(Thread.currentThread());
            verify(candidate).close();
            assertThat(CarlosDataSource.trackedConnectionCount()).isZero();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldReturnLateHealthyConnectionToPool_whenWarmValidationTimesOut(boolean extraValidation) throws Exception {
        var armed = new AtomicBoolean();
        var validating = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var pool = new CarlosDataSource() {
            @Override
            protected CarlosConnectionFactory createConnectionFactory() throws SQLException {
                var factory = super.createConnectionFactory();
                return () -> {
                    var physical = factory.createConnection();
                    var wrapped = mock(Connection.class, delegatesTo(physical));
                    doAnswer(call -> {
                        if (armed.compareAndSet(true, false)) {
                            validating.countDown();
                            while (release.getCount() != 0) {
                                try {
                                    if (!release.await(10, TimeUnit.SECONDS)) return false;
                                } catch (InterruptedException ignored) {
                                    // Keep waiting until test releases late validation success.
                                }
                            }
                            return physical.isValid(5);
                        }
                        return physical.isValid(call.getArgument(0));
                    }).when(wrapped).isValid(anyInt());
                    return wrapped;
                };
            }
        }) {
            pool.setUrl("jdbc:h2:mem:late_return_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
            pool.setMaxTotal(1);
            pool.setMinIdle(1);
            pool.setMaxWaitMillis(500L);
            pool.setTestOnBorrow(extraValidation);
            pool.createDataSource();

            long original;
            try (var first = pool.getConnection()) {
                original = sessionId(first);
            }
            assertThat(pool.getNumIdle()).isOne();

            // Age past Hikari's 500 ms bypass window to exercise its own JDBC ping
            // when the additional CARLOS validation is disabled.
            if (!extraValidation) Thread.sleep(Duration.ofMillis(650));
            armed.set(true);
            try (var callers = Executors.newSingleThreadExecutor()) {
                var waiting = callers.submit(() -> pool.getConnection());
                try {
                    assertThat(validating.await(3, TimeUnit.SECONDS)).isTrue();
                    assertThatThrownBy(() -> waiting.get(3, TimeUnit.SECONDS))
                            .hasCauseInstanceOf(SQLTransientConnectionException.class);
                    assertThat(CarlosDataSource.trackedConnectionCount()).isZero();
                } finally {
                    release.countDown();
                }
            }

            long waitUntil = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while ((pool.getNumActive() != 0 || pool.getNumIdle() != 1) && System.nanoTime() < waitUntil) {
                java.util.concurrent.locks.LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
            }
            assertThat(pool.getNumActive()).isZero();
            assertThat(pool.getNumIdle()).isOne();

            try (var next = pool.getConnection()) {
                assertThat(sessionId(next)).isEqualTo(original);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void shouldKeepTheLeaseUntilDriverWorkFinishes_whenValidationTimeoutSetupOrRestoreStalls(int stalledCall)
            throws Exception {
        var driver = new AtomicReference<Connection>();
        var blocked = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var changes = new AtomicInteger();
        var validationMs = new AtomicInteger();
        try (var pool = singleSlotPool(driver); var callers = Executors.newSingleThreadExecutor()) {
            pool.setMinIdle(1);
            pool.setMaxWaitMillis(400);
            long original;
            try (var first = pool.getConnection()) {
                original = sessionId(first);
            }
            var initialDriver = driver.get();
            org.mockito.Mockito.clearInvocations(initialDriver);
            doAnswer(call -> {
                int change = changes.incrementAndGet();
                if (change == 1) validationMs.set(call.getArgument(1));
                if (change == stalledCall) {
                    blocked.countDown();
                    while (release.getCount() != 0) {
                        try {
                            if (!release.await(10, TimeUnit.SECONDS)) throw new SQLException("Driver still blocked");
                        } catch (InterruptedException ignored) {
                            // Simulate a driver that cannot cancel a socket option change.
                        }
                    }
                }
                return null;
            }).when(driver.get()).setNetworkTimeout(any(), anyInt());

            Thread.sleep(Duration.ofMillis(650)); // Hikari validates entries idle for more than 500 ms.
            var waiting = callers.submit(() -> pool.getConnection());
            try {
                assertThat(blocked.await(3, TimeUnit.SECONDS)).isTrue();
                assertThat(validationMs.get()).isBetween(1, 400);
                assertThatThrownBy(() -> waiting.get(2, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(SQLTransientConnectionException.class);
                assertThat(pool.getNumActive()).isOne();
                assertThat(CarlosDataSource.trackedConnectionCount()).isZero();
            } finally {
                release.countDown();
            }
            try (var next = pool.getConnection()) {
                if (stalledCall == 1) {
                    // Setup consumed the entire budget. The unvalidated socket must be discarded.
                    verify(initialDriver, never()).isValid(anyInt());
                    assertThat(driver.get()).isNotSameAs(initialDriver);
                    assertThat(next.isValid(1)).isTrue();
                } else {
                    assertThat(sessionId(next)).isEqualTo(original);
                    assertThat(changes.get()).isEqualTo(2);
                }
            }
        }
    }

    @Test
    void shouldBorrowWarmConnectionOnCallerThreadAndValidateAgedConnection_whenPoolIsInitialized() throws Exception {
        var borrowThread = new AtomicReference<Thread>();
        var failValidationOnce = new AtomicBoolean();
        var validationCalls = new AtomicInteger();
        try (var pool = new CarlosDataSource() {
            @Override
            protected DataSource createDataSource() throws SQLException {
                borrowThread.set(Thread.currentThread());
                return super.createDataSource();
            }

            @Override
            protected CarlosConnectionFactory createConnectionFactory() throws SQLException {
                var factory = super.createConnectionFactory();
                return () -> {
                    var physical = factory.createConnection();
                    var wrapped = mock(Connection.class, delegatesTo(physical));
                    doAnswer(call -> {
                        validationCalls.incrementAndGet();
                        if (failValidationOnce.compareAndSet(true, false)) {
                            throw new SQLException("stale socket", "08006");
                        }
                        return physical.isValid(call.getArgument(0));
                    }).when(wrapped).isValid(anyInt());
                    return wrapped;
                };
            }
        }) {
            pool.setUrl("jdbc:h2:mem:warm_caller_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
            pool.setMaxTotal(1);
            pool.setMinIdle(1);
            pool.setMaxWaitMillis(3_000L);
            pool.createDataSource();
            validationCalls.set(0);

            long original;
            try (var first = pool.getConnection()) {
                assertThat(borrowThread.get()).isSameAs(Thread.currentThread());
                assertThat(borrowThread.get().isVirtual()).isFalse();
                original = sessionId(first);
            }
            assertThat(validationCalls.get()).isZero();

            // Age past Hikari's 500 ms bypass window: fast valid ping keeps the session on caller thread.
            Thread.sleep(Duration.ofMillis(650));
            try (var aged = pool.getConnection()) {
                assertThat(borrowThread.get()).isSameAs(Thread.currentThread());
                assertThat(sessionId(aged)).isEqualTo(original);
            }
            assertThat(validationCalls.get()).isEqualTo(1);

            // Age again and fail isValid before deadline: Hikari discards the dead session and opens a fresh one.
            Thread.sleep(Duration.ofMillis(650));
            failValidationOnce.set(true);
            try (var replaced = pool.getConnection()) {
                assertThat(borrowThread.get()).isSameAs(Thread.currentThread());
                assertThat(sessionId(replaced)).isNotEqualTo(original);
            }
        }
    }

    @Test
    void shouldInterruptWarmValidationAndReturnLateHealthyConnection_whenCallerIsInterrupted() throws Exception {
        var armed = new AtomicBoolean();
        var validating = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var pool = new CarlosDataSource() {
            @Override
            protected CarlosConnectionFactory createConnectionFactory() throws SQLException {
                var factory = super.createConnectionFactory();
                return () -> {
                    var physical = factory.createConnection();
                    var wrapped = mock(Connection.class, delegatesTo(physical));
                    when(wrapped.getNetworkTimeout())
                            .thenThrow(new java.sql.SQLFeatureNotSupportedException("network timeout unsupported"));
                    doAnswer(call -> {
                        if (armed.compareAndSet(true, false)) {
                            validating.countDown();
                            while (release.getCount() != 0) {
                                try {
                                    if (!release.await(10, TimeUnit.SECONDS)) return false;
                                } catch (InterruptedException ignored) {
                                    // Keep waiting until the test releases late validation success.
                                }
                            }
                            return physical.isValid(5);
                        }
                        return physical.isValid(call.getArgument(0));
                    }).when(wrapped).isValid(anyInt());
                    return wrapped;
                };
            }
        }; var callers = Executors.newSingleThreadExecutor()) {
            pool.setUrl("jdbc:h2:mem:warm_interrupt_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
            pool.setMaxTotal(1);
            pool.setMinIdle(1);
            pool.setMaxWaitMillis(5_000L);
            pool.createDataSource();

            long original;
            try (var first = pool.getConnection()) {
                original = sessionId(first);
            }

            Thread.sleep(Duration.ofMillis(650));
            armed.set(true);
            var borrowerThread = new AtomicReference<Thread>();
            var interruptFlagPreserved = new AtomicBoolean();
            var failure = new AtomicReference<Throwable>();
            var done = new CountDownLatch(1);
            var task = callers.submit(() -> {
                borrowerThread.set(Thread.currentThread());
                try {
                    pool.getConnection();
                } catch (Throwable thrown) {
                    failure.set(thrown);
                    interruptFlagPreserved.set(Thread.currentThread().isInterrupted());
                } finally {
                    Thread.interrupted();
                    done.countDown();
                }
            });
            try {
                assertThat(validating.await(3, TimeUnit.SECONDS)).isTrue();
                borrowerThread.get().interrupt();
                assertThat(done.await(3, TimeUnit.SECONDS)).isTrue();
                task.get(3, TimeUnit.SECONDS);
                assertThat(failure.get())
                        .isInstanceOfSatisfying(SQLException.class, sql -> {
                            assertThat(sql.getSQLState()).isEqualTo("08006");
                            assertThat(sql.getCause()).isInstanceOf(InterruptedException.class);
                        });
                assertThat(interruptFlagPreserved.get()).isTrue();
                assertThat(CarlosDataSource.trackedConnectionCount()).isZero();
            } finally {
                release.countDown();
            }

            long waitUntil = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while ((pool.getNumActive() != 0 || pool.getNumIdle() != 1) && System.nanoTime() < waitUntil) {
                java.util.concurrent.locks.LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
            }
            assertThat(pool.getNumActive()).isZero();
            assertThat(pool.getNumIdle()).isOne();
            try (var next = pool.getConnection()) {
                assertThat(sessionId(next)).isEqualTo(original);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldDeferNetworkTimeoutRestoreAndEvictUnhealthyOrClosedLateValidation_whenWarmValidationTimesOut(
            boolean restoreError)
            throws Exception {
        var armed = new AtomicBoolean();
        var lateValidResult = new AtomicBoolean(true);
        var throwOnLateValidation = new AtomicBoolean();
        var failNetworkRestore = new AtomicBoolean();
        var inValidation = new AtomicBoolean();
        var concurrentNetworkTimeoutSet = new AtomicBoolean();
        var lastNetworkTimeout = new AtomicInteger(30_000);
        var validating = new AtomicReference<CountDownLatch>();
        var release = new AtomicReference<CountDownLatch>();
        try (var pool = new CarlosDataSource() {
            @Override
            protected CarlosConnectionFactory createConnectionFactory() throws SQLException {
                var factory = super.createConnectionFactory();
                return () -> {
                    var physical = factory.createConnection();
                    var wrapped = mock(Connection.class, delegatesTo(physical));
                    when(wrapped.getNetworkTimeout()).thenAnswer(call -> lastNetworkTimeout.get());
                    doAnswer(call -> {
                        if (inValidation.get()) {
                            concurrentNetworkTimeoutSet.set(true);
                        }
                        int ms = call.getArgument(1);
                        if (ms == 30_000 && failNetworkRestore.compareAndSet(true, false)) {
                            if (restoreError) throw new AssertionError("driver error during timeout restore");
                            throw new SQLException("socket closed during timeout restore", "08006");
                        }
                        lastNetworkTimeout.set(ms);
                        return null;
                    }).when(wrapped).setNetworkTimeout(any(), anyInt());
                    doAnswer(call -> {
                        if (armed.compareAndSet(true, false)) {
                            inValidation.set(true);
                            try {
                                validating.get().countDown();
                                CountDownLatch gate = release.get();
                                while (gate.getCount() != 0) {
                                    try {
                                        if (!gate.await(10, TimeUnit.SECONDS)) return false;
                                    } catch (InterruptedException ignored) {
                                        // Hold until test releases late completion.
                                    }
                                }
                                if (throwOnLateValidation.compareAndSet(true, false)) {
                                    throw new SQLException("late validation failure", "08006");
                                }
                                return lateValidResult.get() && physical.isValid(5);
                            } finally {
                                inValidation.set(false);
                            }
                        }
                        return physical.isValid(call.getArgument(0));
                    }).when(wrapped).isValid(anyInt());
                    return wrapped;
                };
            }
        }; var callers = Executors.newSingleThreadExecutor()) {
            pool.setUrl("jdbc:h2:mem:warm_net_timeout_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
            pool.setMaxTotal(1);
            pool.setMinIdle(1);
            pool.setMaxWaitMillis(400L);
            pool.createDataSource();

            long original;
            try (var first = pool.getConnection()) {
                original = sessionId(first);
            }

            // 1. Deferred setNetworkTimeout restore succeeds after late healthy validation without concurrent access.
            Thread.sleep(Duration.ofMillis(600));
            validating.set(new CountDownLatch(1));
            release.set(new CountDownLatch(1));
            lateValidResult.set(true);
            armed.set(true);
            var call1 = callers.submit(() -> pool.getConnection());
            try {
                assertThat(validating.get().await(3, TimeUnit.SECONDS)).isTrue();
                assertThatThrownBy(() -> call1.get(3, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(SQLTransientConnectionException.class);
                assertThat(concurrentNetworkTimeoutSet.get()).isFalse();
            } finally {
                release.get().countDown();
            }
            long waitUntil = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while ((pool.getNumActive() != 0 || pool.getNumIdle() != 1) && System.nanoTime() < waitUntil) {
                java.util.concurrent.locks.LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
            }
            assertThat(concurrentNetworkTimeoutSet.get()).isFalse();
            assertThat(lastNetworkTimeout.get()).isEqualTo(30_000);
            try (var reused = pool.getConnection()) {
                assertThat(sessionId(reused)).isEqualTo(original);
            }

            // 2. If deferred setNetworkTimeout restore throws, the session is evicted instead of returned.
            Thread.sleep(Duration.ofMillis(600));
            validating.set(new CountDownLatch(1));
            release.set(new CountDownLatch(1));
            lateValidResult.set(true);
            failNetworkRestore.set(true);
            armed.set(true);
            var call2 = callers.submit(() -> pool.getConnection());
            try {
                assertThat(validating.get().await(3, TimeUnit.SECONDS)).isTrue();
                assertThatThrownBy(() -> call2.get(3, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(SQLTransientConnectionException.class);
            } finally {
                release.get().countDown();
            }
            waitUntil = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (pool.getNumActive() != 0 && System.nanoTime() < waitUntil) {
                java.util.concurrent.locks.LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
            }
            long secondSession;
            try (var replaced = pool.getConnection()) {
                secondSession = sessionId(replaced);
                assertThat(secondSession).isNotEqualTo(original);
            }

            // 3. Late unhealthy validation (returns false) evicts the dead session.
            Thread.sleep(Duration.ofMillis(600));
            validating.set(new CountDownLatch(1));
            release.set(new CountDownLatch(1));
            lateValidResult.set(false);
            armed.set(true);
            var call3 = callers.submit(() -> pool.getConnection());
            try {
                assertThat(validating.get().await(3, TimeUnit.SECONDS)).isTrue();
                assertThatThrownBy(() -> call3.get(3, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(SQLTransientConnectionException.class);
            } finally {
                release.get().countDown();
            }
            waitUntil = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (pool.getNumActive() != 0 && System.nanoTime() < waitUntil) {
                java.util.concurrent.locks.LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
            }
            long thirdSession;
            try (var replacedAgain = pool.getConnection()) {
                thirdSession = sessionId(replacedAgain);
                assertThat(thirdSession).isNotEqualTo(secondSession);
            }

            // 4. Late validation throwing SQLException evicts the broken session.
            Thread.sleep(Duration.ofMillis(600));
            validating.set(new CountDownLatch(1));
            release.set(new CountDownLatch(1));
            throwOnLateValidation.set(true);
            armed.set(true);
            var call4 = callers.submit(() -> pool.getConnection());
            try {
                assertThat(validating.get().await(3, TimeUnit.SECONDS)).isTrue();
                assertThatThrownBy(() -> call4.get(3, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(SQLTransientConnectionException.class);
            } finally {
                release.get().countDown();
            }
            waitUntil = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (pool.getNumActive() != 0 && System.nanoTime() < waitUntil) {
                java.util.concurrent.locks.LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
            }
            try (var replacedAfterThrow = pool.getConnection()) {
                assertThat(sessionId(replacedAfterThrow)).isNotEqualTo(thirdSession);
            }

            // 5. Closing the pool before late validation finishes discards the connection cleanly.
            Thread.sleep(Duration.ofMillis(600));
            validating.set(new CountDownLatch(1));
            release.set(new CountDownLatch(1));
            lateValidResult.set(true);
            armed.set(true);
            var call5 = callers.submit(() -> pool.getConnection());
            try {
                assertThat(validating.get().await(3, TimeUnit.SECONDS)).isTrue();
                assertThatThrownBy(() -> call5.get(3, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(SQLTransientConnectionException.class);
                pool.close();
            } finally {
                release.get().countDown();
            }
            assertThat(pool.isClosed()).isTrue();
            assertThat(CarlosDataSource.trackedConnectionCount()).isZero();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldDiscardTheSession_whenSqlModeRestorationIsCancelledAfterCommit(boolean implicit) throws Exception {
        var aborted = new AtomicBoolean();
        try (var pool = cdsMetadataH2Pool(() -> {
            Thread.currentThread().interrupt();
            throw new SQLTimeoutException("restore interrupted");
        }, aborted)) {
            long original;
            try (var lease = pool.getConnection()) {
                original = sessionId(lease);
                lease.setAutoCommit(implicit);
                try (var update = lease.prepareStatement("UPDATE cds_import_run SET operator=? WHERE id=?")) {
                    update.setString(1, "fixture");
                    update.setLong(2, 1L);
                    if (!implicit) update.executeUpdate();
                    assertThatThrownBy(() -> {
                        if (implicit) update.executeUpdate();
                        else lease.commit();
                    })
                            .isInstanceOf(io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsImportException.class)
                            .hasMessage("IMPORT_CANCELLED");
                } finally {
                    assertThat(Thread.interrupted()).isTrue();
                }
            }
            assertThat(aborted.get()).isTrue();
            assertThat(pool.getNumActive()).isZero();
            try (var next = pool.getConnection()) {
                assertThat(sessionId(next)).isNotEqualTo(original);
                try (var query = next.createStatement();
                     var rows = query.executeQuery("SELECT operator FROM cds_import_run WHERE id=1")) {
                    assertThat(rows.next()).isTrue();
                    assertThat(rows.getString(1)).isEqualTo("fixture");
                }
            }
        }
    }

    @Test
    void shouldAllowRetryableSqlModeTimeoutDuringCdsClose_withoutEvictingSession() throws Exception {
        var restoreAttempts = new AtomicInteger();
        try (var pool = cdsMetadataH2Pool(() -> {
            if (restoreAttempts.incrementAndGet() == 1) {
                throw new SQLTimeoutException("transient statement timeout during sql_mode restore");
            }
            return 0;
        }, new AtomicBoolean())) {
            long original;
            try (var lease = pool.getConnection()) {
                original = sessionId(lease);
                lease.setAutoCommit(false);
                try (var update = lease.prepareStatement("UPDATE cds_import_run SET operator=? WHERE id=?")) {
                    update.setString(1, "fixture");
                    update.setLong(2, 1L);
                    update.executeUpdate();
                }
            }
            assertThat(restoreAttempts.get()).isEqualTo(2);
            assertThat(pool.getNumActive()).isZero();
            assertThat(pool.getNumIdle()).isOne();
            try (var next = pool.getConnection()) {
                assertThat(sessionId(next)).isEqualTo(original);
                assertThat(next.getAutoCommit()).isTrue();
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldAbortPhysicalConnectionDuringCdsClose_whenSqlModeRestoreFailsPermanently(
            boolean closePoolFirst) throws Exception {
        var aborted = new AtomicBoolean();
        try (var pool = cdsMetadataH2Pool(() -> {
            throw new SQLException("permanent sql_mode restore failure", "HY000");
        }, aborted)) {
            var lease = pool.getConnection();
            long original = sessionId(lease);
            lease.setAutoCommit(false);
            try (var update = lease.prepareStatement("UPDATE cds_import_run SET operator=? WHERE id=?")) {
                update.setString(1, "fixture");
                update.setLong(2, 1L);
                update.executeUpdate();
            }
            if (closePoolFirst) {
                pool.close();
                // Shutdown owns discard. Returning the retired lease must never
                // attempt SQL-mode restoration on an already aborted session.
                lease.close();
                assertThat(lease.isClosed()).isTrue();
            } else {
                assertThatThrownBy(lease::close)
                        .isInstanceOfSatisfying(SQLException.class,
                                error -> assertThat(error.getSQLState()).isEqualTo("08006"));
            }
            assertThat(aborted.get()).isTrue();
            assertThat(CarlosDataSource.isConnectionTracked(lease)).isFalse();
            assertThat(failedCloseRecoveryLeases()).isEmpty();
            assertThat(pool.getNumActive()).isZero();
            if (!closePoolFirst) {
                try (var next = pool.getConnection()) {
                    assertThat(sessionId(next)).isNotEqualTo(original);
                }
            }
        }
    }

    @FunctionalInterface
    private interface SqlModeRestoreBehavior {
        int execute() throws SQLException;
    }

    private static CarlosDataSource cdsMetadataH2Pool(
            SqlModeRestoreBehavior restoreBehavior,
            AtomicBoolean aborted) throws Exception {
        String url = "jdbc:h2:mem:cds_close_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
        try (var setup = DriverManager.getConnection(url); var stmt = setup.createStatement()) {
            stmt.execute("CREATE TABLE cds_import_run (id BIGINT PRIMARY KEY, operator VARCHAR(64))");
            stmt.execute("INSERT INTO cds_import_run VALUES (1, 'initial')");
        }
        var pool = new CarlosDataSource() {
            @Override
            protected CarlosConnectionFactory createConnectionFactory() throws SQLException {
                var factory = super.createConnectionFactory();
                return () -> {
                    var physical = factory.createConnection();
                    var wrapped = mock(Connection.class, delegatesTo(physical));
                    when(wrapped.isWrapperFor(org.mariadb.jdbc.Connection.class)).thenReturn(true);
                    doAnswer(call -> {
                        aborted.set(true);
                        physical.close();
                        return null;
                    }).when(wrapped).abort(any());
                    doAnswer(call -> {
                        var realStmt = physical.createStatement();
                        var stmtProxy = mock(Statement.class, delegatesTo(realStmt));
                        doAnswer(queryCall -> {
                            String sql = queryCall.getArgument(0);
                            if (sql.contains("@@SESSION.sql_mode")) {
                                var rows = mock(ResultSet.class);
                                when(rows.next()).thenReturn(true, false);
                                when(rows.getString(1)).thenReturn("");
                                when(rows.getString(2)).thenReturn("utf8mb4");
                                when(rows.getString(3)).thenReturn("utf8mb4");
                                when(rows.getString(4)).thenReturn("utf8mb4");
                                return rows;
                            }
                            return realStmt.executeQuery(sql);
                        }).when(stmtProxy).executeQuery(anyString());
                        return stmtProxy;
                    }).when(wrapped).createStatement();
                    var setCalls = new AtomicInteger();
                    doAnswer(call -> {
                        String sql = call.getArgument(0);
                        if ("SET SESSION sql_mode=?".equals(sql)) {
                            var modeStmt = mock(java.sql.PreparedStatement.class);
                            when(modeStmt.executeUpdate()).thenAnswer(execCall -> {
                                if (setCalls.incrementAndGet() == 1) {
                                    return 0;
                                }
                                return restoreBehavior.execute();
                            });
                            return modeStmt;
                        }
                        return physical.prepareStatement(sql);
                    }).when(wrapped).prepareStatement(anyString());
                    return wrapped;
                };
            }
        };
        pool.setUrl(url);
        pool.setMaxTotal(1);
        pool.setMinIdle(1);
        pool.enableCdsMetadataGuard();
        return pool;
    }

    @Test
    void shouldRecoverFromFailedInitAndHandleCheckoutErrors_whenDriverOrValidationFails() throws Exception {
        // 1. A factory failure leaves the same settings available for retry,
        // and unchecked factory errors propagate through CarlosConnectionCheckout.
        var attempts = new AtomicInteger();
        try (var pool = new CarlosDataSource() {
            @Override
            protected CarlosConnectionFactory createConnectionFactory() throws SQLException {
                int call = attempts.incrementAndGet();
                if (call == 1) {
                    throw new IllegalStateException("transient factory misconfiguration");
                }
                return super.createConnectionFactory();
            }
        }) {
            pool.setUrl("jdbc:h2:mem:init_retry_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
            pool.setMaxTotal(2);
            assertThatThrownBy(pool::getConnection)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("transient factory misconfiguration");
            assertFrozen(pool);
            try (var lease = pool.getConnection()) {
                assertThat(lease.isValid(1)).isTrue();
            }
        }

        // 2. Concurrent createDataSource callers share one pool, and an interrupted
        // checkout waiter during stalled startup fails cleanly with SQLState 08006.
        var opening = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var pool = new CarlosDataSource() {
            @Override
            protected CarlosConnectionFactory createConnectionFactory() throws SQLException {
                var factory = super.createConnectionFactory();
                return () -> {
                    opening.countDown();
                    while (release.getCount() != 0) {
                        try {
                            if (!release.await(10, TimeUnit.SECONDS)) throw new SQLException("Stalled");
                        } catch (InterruptedException ignored) {
                            // Keep first physical open stalled until released.
                        }
                    }
                    return factory.createConnection();
                };
            }
        }; var executor = Executors.newFixedThreadPool(3)) {
            pool.setUrl("jdbc:h2:mem:concurrent_init_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
            pool.setMaxTotal(2);
            pool.setMaxWaitMillis(5_000L);

            var first = executor.submit((java.util.concurrent.Callable<Connection>) () -> pool.getConnection());
            assertThat(opening.await(3, TimeUnit.SECONDS)).isTrue();
            var secondWaiter = executor.submit((java.util.concurrent.Callable<DataSource>) pool::createDataSource);
            var checkoutStarted = new CountDownLatch(1);
            var checkoutThread = new AtomicReference<Thread>();
            var checkoutError = new AtomicReference<Throwable>();
            var checkoutDone = new CountDownLatch(1);
            var third = executor.submit(() -> {
                checkoutThread.set(Thread.currentThread());
                checkoutStarted.countDown();
                try {
                    pool.getConnection();
                } catch (Throwable failure) {
                    checkoutError.set(failure);
                } finally {
                    checkoutDone.countDown();
                }
            });
            try {
                assertThat(checkoutStarted.await(3, TimeUnit.SECONDS)).isTrue();
                // Let waiters enter poolInitLock and startup.tryAcquire, then interrupt the third borrower.
                java.util.concurrent.locks.LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(150));
                checkoutThread.get().interrupt();
                assertThat(checkoutDone.await(3, TimeUnit.SECONDS)).isTrue();
                assertThat(checkoutError.get())
                        .isInstanceOfSatisfying(SQLException.class,
                                sql -> assertThat(sql.getSQLState()).isEqualTo("08006"));
                third.get(3, TimeUnit.SECONDS);
            } finally {
                release.countDown();
            }

            try (var firstLease = first.get(5, TimeUnit.SECONDS)) {
                assertThat(firstLease.isValid(1)).isTrue();
            }
            var ds2 = secondWaiter.get(5, TimeUnit.SECONDS);
            assertThat(ds2).isNotNull();
        }

        // 3. Checkout validation catching RuntimeException evicts and retries, returnOrEvict
        // falls back when late close throws, and retired delegate handles JDBC calls safely.
        var failValidationOnce = new AtomicBoolean(false);
        try (var pool = new CarlosDataSource() {
            @Override
            protected CarlosConnectionFactory createConnectionFactory() throws SQLException {
                var factory = super.createConnectionFactory();
                return () -> {
                    var physical = factory.createConnection();
                    var wrapped = mock(Connection.class, delegatesTo(physical));
                    doAnswer(call -> {
                        if (failValidationOnce.compareAndSet(true, false)) {
                            throw new IllegalStateException("validation runtime failure");
                        }
                        return physical.isValid(call.getArgument(0));
                    }).when(wrapped).isValid(anyInt());
                    return wrapped;
                };
            }
        }) {
            pool.setUrl("jdbc:h2:mem:val_runtime_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
            pool.setMaxTotal(2);
            pool.setTestOnBorrow(true);
            pool.createDataSource();
            failValidationOnce.set(true);
            Connection lease = pool.getConnection();
            assertThat(lease.isValid(1)).isTrue();
            lease.close();
            assertThat(lease.isValid(1)).isFalse();
            assertThatThrownBy(() -> lease.setClientInfo(new java.util.Properties()))
                    .isInstanceOf(java.sql.SQLClientInfoException.class);

            var badLate = mock(Connection.class);
            doThrow(new SQLException("late close failed")).when(badLate).close();
            pool.returnOrEvict(badLate);
            verify(badLate, org.mockito.Mockito.atLeast(2)).close();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldCloseTrackedLeaseWithoutProbingDriverStatus_whenCleaningUp(boolean detached) throws Exception {
        Connection connection = mock(Connection.class);
        when(connection.isClosed()).thenThrow(new SQLException("driver status unavailable"));
        Connection lease = track(connection);
        if (detached) {
            CarlosDataSource.detachFromRequestCleanup(lease);
            CarlosDataSource.clearTrackingState();
        } else {
            CarlosDataSource.releaseThreadConnections();
        }
        verify(connection).close();
        assertThat(CarlosDataSource.isConnectionTracked(lease)).isFalse();
    }

    @Test
    void shouldCloseRemainingTrackedConnections_whenOneThrowsRuntimeExceptionDuringCleanup() throws Exception {
        // 1. Thread-scoped releaseThreadConnections() must close every lease and clear ThreadLocal/sets.
        Connection failingThreadLease = mock(Connection.class);
        Connection healthyThreadLease = mock(Connection.class);
        when(failingThreadLease.isClosed()).thenReturn(false);
        when(healthyThreadLease.isClosed()).thenReturn(false);
        doThrow(new IllegalStateException("synthetic runtime close failure")).when(failingThreadLease).close();

        track(failingThreadLease);
        track(healthyThreadLease);

        CarlosDataSource.releaseThreadConnections();

        verify(failingThreadLease).close();
        verify(healthyThreadLease).close();
        assertThat(currentOwner()).isNull();
        assertThat(trackedThreadConnectionSets()).isEmpty();

        // 2. Shutdown clearTrackingState() must also close every detached lease despite RuntimeException.
        Connection failingDetached = mock(Connection.class);
        Connection healthyDetached = mock(Connection.class);
        when(failingDetached.isClosed()).thenReturn(false);
        when(healthyDetached.isClosed()).thenReturn(false);
        doThrow(new IllegalStateException("synthetic shutdown runtime close failure")).when(failingDetached).close();

        Connection trackedFailing = track(failingDetached);
        Connection trackedHealthy = track(healthyDetached);
        CarlosDataSource.detachFromRequestCleanup(trackedFailing);
        CarlosDataSource.detachFromRequestCleanup(trackedHealthy);
        CarlosDataSource.releaseThreadConnections();

        CarlosDataSource.clearTrackingState();

        verify(failingDetached).close();
        verify(healthyDetached).close();
        assertThat(CarlosDataSource.trackedConnectionCount()).isZero();
    }

    @SuppressWarnings("unchecked")
    private static AtomicReference<com.zaxxer.hikari.HikariDataSource> hikariReference(CarlosDataSource pool)
            throws ReflectiveOperationException {
        Field field = CarlosDataSource.class.getDeclaredField("hikariDataSource");
        field.setAccessible(true);
        return (AtomicReference<com.zaxxer.hikari.HikariDataSource>) field.get(pool);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldDiscardInsteadOfRecyclingOnCleanup_whenInvalidationOrAbortFails(boolean abort) throws Exception {
        var driver = new AtomicReference<Connection>();
        try (var pool = singleSlotPool(driver); var observer = DriverManager.getConnection(pool.getUrl())) {
            var lease = pool.getConnection();
            long original = sessionId(lease);
            startTransaction(lease);
            var ref = hikariReference(pool);
            var realHikari = ref.get();
            var failingHikari = spy(realHikari);
            var evictionFailure = new IllegalStateException("eviction failed");
            doThrow(evictionFailure).when(failingHikari).evictConnection(any());
            ref.set(failingHikari);
            try {
                if (abort) {
                    var abortFailure = new SQLException("abort failed", "HY000");
                    doThrow(abortFailure).when(driver.get()).abort(any());
                    assertThatThrownBy(() -> lease.abort(Runnable::run)).isSameAs(abortFailure)
                            .hasSuppressedException(evictionFailure);
                } else {
                    assertThatThrownBy(() -> pool.invalidateConnection(lease)).isSameAs(evictionFailure);
                }
                assertThatThrownBy(lease::close).isSameAs(evictionFailure);
                assertThat(pool.getDiscardFailureCount()).isEqualTo(abort ? 3 : 2);
                assertThat(pool.getNumActive()).isOne();
                assertThat(CarlosDataSource.isConnectionTracked(lease)).isTrue();
            } finally {
                ref.set(realHikari);
            }
            CarlosDataSource.releaseThreadConnections();
            assertThat(lease.isClosed()).isTrue();
            assertThat(failedCloseRecoveryLeases()).isEmpty();
            assertThat(pool.getNumActive()).isZero();
            try (var next = pool.getConnection()) {
                assertThat(sessionId(next)).isNotEqualTo(original);
                assertNoRows(next);
                assertNoRows(observer);
            }
        }
    }

    @Test
    void shouldAllowRecovery_whenStatusThrowsTheCloseFailureOrAnError() throws Exception {
        for (boolean same : new boolean[]{true, false}) {
            var delegate = mock(Connection.class);
            var failure = new SQLException("close failed");
            Throwable status = same ? failure : new AssertionError("status failed");
            doThrow(failure).doNothing().when(delegate).close();
            when(delegate.isClosed()).thenThrow(status);
            Connection tracked = track(delegate);
            assertThatThrownBy(tracked::close).isSameAs(failure);
            assertThat(failure.getSuppressed()).hasSize(same ? 0 : 1);
            tracked.close();
            verify(delegate, times(2)).close();
            assertThat(CarlosDataSource.isConnectionTracked(tracked)).isFalse();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRetryRequestCleanup_whenConcurrentAbortOrEvictionFails(boolean abort) throws Exception {
        var driver = new AtomicReference<Connection>();
        var discarding = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        try (var pool = singleSlotPool(driver); var executor = Executors.newSingleThreadExecutor()) {
            var lease = pool.getConnection();
            var ref = hikariReference(pool);
            var real = ref.get();
            var failing = spy(real);
            var evictionFailure = new AssertionError("synthetic eviction error");
            if (abort) doThrow(new SQLException("abort failed", "HY000")).when(driver.get()).abort(any());
            doAnswer(call -> {
                discarding.countDown();
                assertThat(resume.await(5, TimeUnit.SECONDS)).isTrue();
                throw evictionFailure;
            }).doCallRealMethod().when(failing).evictConnection(any());
            ref.set(failing);
            try {
                var result = executor.submit(() -> {
                    if (abort) lease.abort(Runnable::run);
                    else pool.invalidateConnection(lease);
                    return null;
                });
                try {
                    assertThat(discarding.await(5, TimeUnit.SECONDS)).isTrue();
                    CarlosDataSource.releaseThreadConnections();
                    assertThat(pool.getNumActive()).isOne();
                } finally {
                    resume.countDown();
                }
                assertThatThrownBy(() -> result.get(5, TimeUnit.SECONDS)).satisfies(error -> {
                    if (abort) assertThat(error.getCause()).hasSuppressedException(evictionFailure);
                    else assertThat(error.getCause()).isSameAs(evictionFailure);
                });
                assertThat(lease.isClosed()).isTrue();
                assertThat(pool.getNumActive()).isZero();
                assertThat(failedCloseRecoveryLeases()).doesNotContain(lease);
            } finally {
                ref.set(real);
                lease.close();
            }
        }
    }

    @Test
    void shouldRetainRetryableLeaseAndRecoveryPin_whenAbortAndEvictionBothFail() throws Exception {
        var abortFailure = new SQLException("synthetic physical abort failure", "HY000");
        var evictionFailure = new IllegalStateException("synthetic eviction failure");
        var allowPhysicalAbort = new AtomicBoolean(false);
        try (var pool = new CarlosDataSource() {
            @Override
            protected CarlosConnectionFactory createConnectionFactory() throws SQLException {
                var factory = super.createConnectionFactory();
                return () -> {
                    var physical = factory.createConnection();
                    var wrapped = mock(Connection.class, delegatesTo(physical));
                    doAnswer(call -> {
                        if (!allowPhysicalAbort.get()) {
                            throw abortFailure;
                        }
                        physical.close();
                        return null;
                    }).when(wrapped).abort(any());
                    return wrapped;
                };
            }
        }) {
            pool.setUrl("jdbc:h2:mem:abort_retain_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
            pool.setMaxTotal(1);
            var lease = pool.getConnection();

            var ref = hikariReference(pool);
            var realHikari = ref.get();
            var failingHikari = spy(realHikari);
            doThrow(evictionFailure).doCallRealMethod().when(failingHikari).evictConnection(any());
            ref.set(failingHikari);
            try {
                assertThatThrownBy(() -> lease.abort(Runnable::run))
                        .isSameAs(abortFailure)
                        .hasSuppressedException(evictionFailure);
                // Lease must stay retryable and tracked because neither abort nor eviction succeeded.
                assertThat(lease.isClosed()).isFalse();
                assertThat(CarlosDataSource.isConnectionTracked(lease)).isTrue();
                assertThat(failedCloseRecoveryLeases()).contains(lease);
                assertThat(pool.getNumActive()).isOne();

                allowPhysicalAbort.set(true);
                lease.abort(Runnable::run);
                assertThat(lease.isClosed()).isTrue();
                assertThat(CarlosDataSource.isConnectionTracked(lease)).isFalse();
                assertThat(failedCloseRecoveryLeases()).doesNotContain(lease);
                assertThat(pool.getNumActive()).isZero();
            } finally {
                ref.set(realHikari);
                lease.close();
            }
        }
    }

    @Test
    void shouldRejectNonZeroLoginTimeout_whenConfiguringDataSource() throws Exception {
        try (var pool = new CarlosDataSource()) {
            assertThat(pool.getLoginTimeout()).isZero();
            pool.setLoginTimeout(0);
            assertThat(pool.getLoginTimeout()).isZero();
            assertThatThrownBy(() -> pool.setLoginTimeout(5))
                    .isInstanceOf(java.sql.SQLFeatureNotSupportedException.class);
            assertThatThrownBy(() -> pool.setLoginTimeout(-1))
                    .isInstanceOf(java.sql.SQLFeatureNotSupportedException.class);
            assertThat(pool.getLoginTimeout()).isZero();
        }
    }

    @Test
    void shouldUntrackLease_whenAbortFailsAfterDelegateCloses() throws Exception {
        Connection delegate = mock(Connection.class);
        SQLException abortFailure = new SQLException("abort warning after close");
        doThrow(abortFailure).when(delegate).abort(any());
        when(delegate.isClosed()).thenReturn(true);
        Connection tracked = track(delegate);

        assertThatThrownBy(() -> tracked.abort(Runnable::run)).isSameAs(abortFailure);
        assertThat(tracked.isClosed()).isTrue();
        assertThat(CarlosDataSource.isConnectionTracked(tracked)).isFalse();
        assertThat(failedCloseRecoveryLeases()).doesNotContain(tracked);
    }

    @Test
    void shouldRefuseHikariUnwrap_whenCdsMetadataGuardIsEnabled() throws Exception {
        try (var pool = new CarlosDataSource()) {
            pool.setUrl("jdbc:h2:mem:cds_unwrap_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
            pool.setMaxTotal(1);
            pool.enableCdsMetadataGuard();
            try (var lease = pool.getConnection()) {
                assertThat(lease.isValid(1)).isTrue();
            }
            assertThat(pool.isWrapperFor(CarlosDataSource.class)).isTrue();
            assertThat(pool.unwrap(CarlosDataSource.class)).isSameAs(pool);
            assertThat(pool.isWrapperFor(com.zaxxer.hikari.HikariDataSource.class)).isFalse();
            assertThatThrownBy(() -> pool.unwrap(com.zaxxer.hikari.HikariDataSource.class))
                    .isInstanceOf(SQLException.class);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRetryAbortWithoutReset_whenBothAbortsFailAfterExternalShutdown(boolean sameFailure) throws Exception {
        var driver = new AtomicReference<Connection>();
        try (var pool = singleSlotPool(driver)) {
            pool.enableCdsMetadataGuard();
            var lease = pool.getConnection();
            // Simulate an external shutdown that bypasses the datasource's own drain.
            hikariReference(pool).get().close();
            org.mockito.Mockito.clearInvocations(driver.get());
            var abort = new SQLException("abort failed", "HY000");
            var fallback = sameFailure ? abort : new SQLException("fallback failed", "HY000");
            doThrow(abort, fallback).doNothing().when(driver.get()).abort(any());

            assertThatThrownBy(() -> lease.abort(Runnable::run)).isSameAs(abort);
            if (sameFailure) assertThat(abort.getSuppressed()).isEmpty();
            else assertThat(abort.getSuppressed()).containsExactly(fallback);
            assertThat(failedCloseRecoveryLeases()).contains(lease);
            lease.close();
            verify(driver.get(), times(3)).abort(any());
            verify(driver.get(), never()).clearWarnings();
            assertThat(lease.isClosed()).isTrue();
            assertThat(failedCloseRecoveryLeases()).doesNotContain(lease);
        }
    }

    @Test
    void shouldAbortAndUntrackQuarantinedLease_whenPoolClosesBeforeCleanupRetry() throws Exception {
        var abortFailure = new SQLException("synthetic post-shutdown abort failure", "HY000");
        var evictionFailure = new IllegalStateException("eviction failed before shutdown");
        var allowPhysicalAbort = new AtomicBoolean(false);
        var physicalAborted = new AtomicBoolean(false);
        try (var pool = new CarlosDataSource() {
            @Override
            protected CarlosConnectionFactory createConnectionFactory() throws SQLException {
                var factory = super.createConnectionFactory();
                return () -> {
                    var physical = factory.createConnection();
                    var wrapped = mock(Connection.class, delegatesTo(physical));
                    doAnswer(call -> {
                        if (!allowPhysicalAbort.get()) {
                            throw abortFailure;
                        }
                        physicalAborted.set(true);
                        physical.close();
                        return null;
                    }).when(wrapped).abort(any());
                    return wrapped;
                };
            }
        }) {
            pool.setUrl("jdbc:h2:mem:quarantined_shutdown_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
            pool.setMaxTotal(1);
            var lease = pool.getConnection();

            var ref = hikariReference(pool);
            var realHikari = ref.get();
            var failingHikari = spy(realHikari);
            doThrow(evictionFailure).when(failingHikari).evictConnection(any());
            ref.set(failingHikari);
            assertThatThrownBy(() -> pool.invalidateConnection(lease)).isSameAs(evictionFailure);
            // Bypass the normal drain so we exercise a quarantined lease whose
            // Hikari entry was detached before the owner could retry.
            ref.set(realHikari);
            realHikari.close();

            // First retry sees the closed pool and attempts abort; failure keeps lease retryable.
            assertThatThrownBy(lease::close).isSameAs(abortFailure);
            assertThat(lease.isClosed()).isFalse();
            assertThat(CarlosDataSource.isConnectionTracked(lease)).isTrue();
            assertThat(failedCloseRecoveryLeases()).contains(lease);

            // Second retry aborts the physical socket and retires/untracks the lease cleanly.
            allowPhysicalAbort.set(true);
            CarlosDataSource.clearTrackingState();
            assertThat(physicalAborted).isTrue();
            assertThat(lease.isClosed()).isTrue();
            assertThat(CarlosDataSource.isConnectionTracked(lease)).isFalse();
            assertThat(failedCloseRecoveryLeases()).doesNotContain(lease);
        }
    }

    @Test
    void shouldUntrackQuarantinedLease_whenPoolAndDelegateAreAlreadyClosed() throws Exception {
        var evictionFailure = new IllegalStateException("eviction failed before shutdown");
        try (var pool = new CarlosDataSource()) {
            pool.setUrl("jdbc:h2:mem:quarantined_already_closed_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
            pool.setMaxTotal(1);
            var lease = pool.getConnection();

            var ref = hikariReference(pool);
            var realHikari = ref.get();
            var failingHikari = spy(realHikari);
            doThrow(evictionFailure).when(failingHikari).evictConnection(any());
            ref.set(failingHikari);
            assertThatThrownBy(() -> pool.invalidateConnection(lease)).isSameAs(evictionFailure);
            ref.set(realHikari);

            // Close the underlying Hikari proxy (marking target.isClosed() == true) and close
            // Hikari directly (leaving hikariDataSource pointing at a closed pool) before retry.
            Field pooledField = lease.getClass().getDeclaredField("pooledConnection");
            pooledField.setAccessible(true);
            var pooled = (Connection) pooledField.get(lease);
            pooled.close();
            realHikari.close();
            assertThat(pooled.isClosed()).isTrue();

            lease.close();
            assertThat(lease.isClosed()).isTrue();
            assertThat(CarlosDataSource.isConnectionTracked(lease)).isFalse();
            assertThat(failedCloseRecoveryLeases()).doesNotContain(lease);
        }
    }

    @Test
    void shouldUntrackQuarantinedLease_whenEvictionFailsAfterDelegateClosed() throws Exception {
        var evictionFailure = new IllegalStateException("eviction failed after delegate closed");
        try (var pool = new CarlosDataSource()) {
            pool.setUrl("jdbc:h2:mem:quarantined_closed_evict_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
            pool.setMaxTotal(1);
            var lease = pool.getConnection();

            var ref = hikariReference(pool);
            var realHikari = ref.get();
            var failingHikari = spy(realHikari);
            doThrow(evictionFailure).when(failingHikari).evictConnection(any());
            ref.set(failingHikari);
            try {
                assertThatThrownBy(() -> pool.invalidateConnection(lease)).isSameAs(evictionFailure);
                Field pooledField = lease.getClass().getDeclaredField("pooledConnection");
                pooledField.setAccessible(true);
                var pooled = (Connection) pooledField.get(lease);
                pooled.close();
                assertThat(pooled.isClosed()).isTrue();

                assertThatThrownBy(lease::close).isSameAs(evictionFailure);
                assertThat(lease.isClosed()).isTrue();
                assertThat(CarlosDataSource.isConnectionTracked(lease)).isFalse();
                assertThat(failedCloseRecoveryLeases()).doesNotContain(lease);
            } finally {
                ref.set(realHikari);
            }
        }
    }

    @Test
    void shouldRejectOperationalCallsAndUnwrap_whenLeaseIsQuarantinedAfterEvictionFailure() throws Exception {
        var evictionFailure = new IllegalStateException("eviction failed quarantine test");
        try (var pool = new CarlosDataSource()) {
            pool.setUrl("jdbc:h2:mem:quarantined_gate_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
            pool.setMaxTotal(1);
            var lease = pool.getConnection();
            var statement = lease.createStatement();

            var ref = hikariReference(pool);
            var realHikari = ref.get();
            var failingHikari = spy(realHikari);
            doThrow(evictionFailure).doCallRealMethod().when(failingHikari).evictConnection(any());
            ref.set(failingHikari);
            try {
                assertThatThrownBy(() -> pool.invalidateConnection(lease)).isSameAs(evictionFailure);
                // Quarantined lease must block all operational SQL, setters, and vendor unwrap.
                assertThatThrownBy(lease::createStatement)
                        .isInstanceOf(SQLException.class)
                        .extracting(e -> ((SQLException) e).getSQLState())
                        .isEqualTo("08003");
                assertThatThrownBy(() -> lease.prepareStatement("SELECT 1"))
                        .isInstanceOf(SQLException.class)
                        .extracting(e -> ((SQLException) e).getSQLState())
                        .isEqualTo("08003");
                assertThatThrownBy(() -> lease.setAutoCommit(false))
                        .isInstanceOf(SQLException.class)
                        .extracting(e -> ((SQLException) e).getSQLState())
                        .isEqualTo("08003");
                assertThatThrownBy(() -> lease.unwrap(org.h2.jdbc.JdbcConnection.class))
                        .isInstanceOf(SQLException.class)
                        .extracting(e -> ((SQLException) e).getSQLState())
                        .isEqualTo("08003");
                assertThat(statement.isClosed()).isTrue();
                assertThatThrownBy(() -> statement.executeQuery("SELECT 1"))
                        .isInstanceOf(SQLException.class)
                        .extracting(e -> ((SQLException) e).getSQLState())
                        .isEqualTo("08003");
                // Quarantine recovery via close() still evicts and releases the lease cleanly.
                lease.close();
                assertThat(lease.isClosed()).isTrue();
            } finally {
                ref.set(realHikari);
            }
        }
    }

    @Test
    void shouldSynchronouslyAbortPhysicalSession_whenInvalidatingPoolConnection() throws Exception {
        var latestAborted = new AtomicReference<AtomicBoolean>();
        var latestCloseBlocked = new AtomicReference<CountDownLatch>();
        var releaseClose = new CountDownLatch(1);
        var latestPhysical = new AtomicReference<Connection>();

        try (var pool = new CarlosDataSource() {
            @Override
            protected CarlosConnectionFactory createConnectionFactory() {
                return () -> {
                    var aborted = new AtomicBoolean();
                    var closedByClose = new AtomicBoolean();
                    var closeBlocked = new CountDownLatch(1);
                    var physical = mock(Connection.class);
                    // Model MariaDB Connector/J StandardClient.close(): sets closed=true before blocking on QuitPacket.
                    // If abort() ran after HikariCP's async closeConnectionExecutor began close(), abort() would be skipped.
                    when(physical.isClosed()).thenAnswer(call -> aborted.get() || closedByClose.get());
                    when(physical.isValid(anyInt())).thenAnswer(call -> !aborted.get() && !closedByClose.get());
                    when(physical.getAutoCommit()).thenReturn(true);
                    doAnswer(call -> {
                        if (!closedByClose.get()) {
                            aborted.set(true);
                        }
                        return null;
                    }).when(physical).abort(any());
                    doAnswer(call -> {
                        closedByClose.set(true);
                        closeBlocked.countDown();
                        releaseClose.await(5, TimeUnit.SECONDS);
                        return null;
                    }).when(physical).close();
                    latestAborted.set(aborted);
                    latestCloseBlocked.set(closeBlocked);
                    latestPhysical.set(physical);
                    return physical;
                };
            }
        }) {
            pool.setMaxTotal(1);
            pool.setMinIdle(1);
            var lease = pool.getConnection();
            // Hikari may replenish minimumIdle as soon as this entry leaves the pool.
            var aborted = latestAborted.get();
            var physical = latestPhysical.get();
            var closeBlocked = latestCloseBlocked.get();
            // Even when HikariCP's async closeConnectionExecutor runs close() concurrently,
            // invalidateConnection() must abort the physical connection synchronously BEFORE eviction.
            pool.invalidateConnection(lease);
            assertThat(aborted).isTrue();
            verify(physical, org.mockito.Mockito.atLeastOnce()).abort(any());
            assertThat(closeBlocked.await(5, TimeUnit.SECONDS)).isTrue();
            releaseClose.countDown();
        } finally {
            releaseClose.countDown();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldFreePoolSlotAndPropagateDriverError_whenPhysicalAbortAlwaysFails(boolean abortLease) throws Exception {
        var driver = new AtomicReference<Connection>();
        try (var pool = singleSlotPool(driver)) {
            var lease = pool.getConnection();
            var original = driver.get();
            var abortError = new AbstractMethodError("synthetic driver abort error");
            doThrow(abortError).when(original).abort(any());

            if (abortLease) {
                assertThatThrownBy(() -> lease.abort(Runnable::run)).isSameAs(abortError);
            } else {
                assertThatThrownBy(() -> pool.invalidateConnection(lease)).isSameAs(abortError);
            }
            assertThat(lease.isClosed()).isTrue();
            assertThat(CarlosDataSource.isConnectionTracked(lease)).isFalse();
            assertThat(pool.getNumActive()).isZero();
            try (var replacement = pool.getConnection()) {
                assertThat(driver.get()).isNotSameAs(original);
                assertThat(replacement.isValid(1)).isTrue();
            }
        }
    }

    @Test
    void shouldRetryQuarantinedEviction_whenPhysicalAbortAndPoolEvictionBothFail() throws Exception {
        var driver = new AtomicReference<Connection>();
        try (var pool = singleSlotPool(driver)) {
            var lease = pool.getConnection();
            var abortError = new AssertionError("synthetic fatal abort error");
            doThrow(abortError).when(driver.get()).abort(any());
            var ref = hikariReference(pool);
            var realHikari = ref.get();
            var failingHikari = spy(realHikari);
            var evictionFailure = new IllegalStateException("eviction failed");
            doThrow(evictionFailure).when(failingHikari).evictConnection(any());
            ref.set(failingHikari);
            try {
                assertThatThrownBy(() -> pool.invalidateConnection(lease))
                        .isSameAs(evictionFailure).hasSuppressedException(abortError);
                assertThat(CarlosDataSource.isConnectionQuarantined(lease)).isTrue();
                assertThat(CarlosDataSource.isConnectionTracked(lease)).isTrue();
            } finally {
                ref.set(realHikari);
            }
            assertThatThrownBy(lease::close).isSameAs(abortError);
            assertThat(CarlosDataSource.isConnectionTracked(lease)).isFalse();
            assertThat(pool.getNumActive()).isZero();
        }
    }

    @Test
    void shouldRejectUnpooledCdsMaintenanceConnection_whenDataSourceIsClosed() throws Exception {
        var pool = new CarlosDataSource();
        pool.setUrl("jdbc:h2:mem:closed_unpooled_cds_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
        pool.close();

        assertThatThrownBy(pool::openUnpooledCdsMaintenanceConnection)
                .isInstanceOf(SQLException.class)
                .extracting(e -> ((SQLException) e).getSQLState())
                .isEqualTo("08003");
        assertThatThrownBy(pool::enableCdsMetadataGuard)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("closed");
    }

    @Test
    void shouldNotPersistCdsAdmissionState_whenPoolHasActiveConnections() throws Exception {
        try (var pool = new CarlosDataSource()) {
            pool.setUrl("jdbc:h2:mem:atomic_cds_state_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
            pool.setMaxTotal(1);
            var state = new io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionState("FAKE-atomic");
            try (var lease = pool.getConnection()) {
                assertThat(lease).isNotNull();
                assertThatThrownBy(() -> pool.installCdsAdmissionState(state))
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("drained connection pool");
                assertThat(pool.getCdsAdmissionState()).isNull();
            }
            pool.installCdsAdmissionState(state);
            assertThat(pool.getCdsAdmissionState()).isSameAs(state);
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
        WeakReference<?> owner = currentOwnerReference();
        return owner == null ? null : owner.get();
    }

    private WeakReference<?> currentOwnerReference() throws Exception {
        Field field = CarlosDataSource.class.getDeclaredField("connections");
        field.setAccessible(true);
        return (WeakReference<?>) ((ThreadLocal<?>) field.get(null)).get();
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
