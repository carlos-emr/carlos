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
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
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
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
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
    void shouldLogTheAcquisitionTrace_withoutDrainingTheLease() throws Exception {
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

    private static void awaitGarbageCollection(WeakReference<Connection> wrapper) throws InterruptedException {
        for (int attempt = 0; attempt < 50 && !wrapper.refersTo(null); attempt++) {
            System.gc();
            Thread.sleep(10);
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
        var validations = new AtomicInteger();
        try (var pool = new CarlosDataSource() {
            @Override
            protected CarlosConnectionFactory createConnectionFactory() throws SQLException {
                var factory = super.createConnectionFactory();
                return () -> {
                    var physical = factory.createConnection();
                    var connection = mock(Connection.class, delegatesTo(physical));
                    // Target CARLOS checkout validation only, leaving Hikari's startup probe intact.
                    doAnswer(call -> switch (validations.incrementAndGet()) {
                        case 1 -> false;
                        case 2 -> throw new SQLException("Second validation failed");
                        default -> physical.isValid(17);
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

    private Connection track(Connection delegate) throws Exception {
        Method trackConnection = CarlosDataSource.class
                .getDeclaredMethod("trackConnection", Connection.class);
        trackConnection.setAccessible(true);
        return (Connection) trackConnection.invoke(null, delegate);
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
