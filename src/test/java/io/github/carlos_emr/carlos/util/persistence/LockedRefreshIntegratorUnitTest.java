/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.util.persistence;

import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import jakarta.persistence.LockModeType;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.hibernate.LockMode;
import org.hibernate.cfg.Configuration;
import org.hibernate.engine.spi.EntityEntry;
import org.hibernate.engine.spi.PersistenceContext;
import org.hibernate.event.spi.EventSource;
import org.hibernate.event.spi.RefreshContext;
import org.hibernate.event.spi.RefreshEvent;
import org.hibernate.event.spi.RefreshEventListener;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
@DisplayName("LockedRefreshIntegrator Unit Tests")
class LockedRefreshIntegratorUnitTest {

    @Test
    @DisplayName("should not downgrade a write lock when refreshing with a read lock")
    void shouldNotDowngradeWriteLock_whenRefreshedWithPessimisticRead() {
        Object entity = new Object();
        EntityEntry entry = mock(EntityEntry.class);
        when(entry.getLockMode()).thenReturn(LockMode.PESSIMISTIC_WRITE);
        RefreshEvent event = mockRefreshEvent(entity, entry, LockMode.PESSIMISTIC_READ);
        RefreshEventListener delegate = mock(RefreshEventListener.class);

        var listener = new LockedRefreshIntegrator.KeepRequestedLock(new RefreshEventListener[] {delegate});
        listener.onRefresh(event);

        verify(entry, never()).setLockMode(LockMode.READ);
        verify(delegate).onRefresh(event);
    }

    @Test
    @DisplayName("should restore the previous lock mode if the delegate refresh throws")
    void shouldRestorePreviousLockMode_whenDelegateRefreshThrows() {
        Object entity = new Object();
        AtomicReference<LockMode> currentMode = new AtomicReference<>(LockMode.PESSIMISTIC_WRITE);
        EntityEntry entry = mock(EntityEntry.class);
        when(entry.getLockMode()).thenAnswer(inv -> currentMode.get());
        doAnswer(inv -> {
            currentMode.set(inv.getArgument(0));
            return null;
        }).when(entry).setLockMode(org.mockito.ArgumentMatchers.any(LockMode.class));

        RefreshEvent event = mockRefreshEvent(entity, entry, LockMode.PESSIMISTIC_WRITE);
        RefreshEventListener delegate = mock(RefreshEventListener.class);
        doAnswer(inv -> {
            assertThat(currentMode.get()).isEqualTo(LockMode.READ);
            throw new IllegalStateException("FAKE lock wait timeout");
        }).when(delegate).onRefresh(event);

        var listener = new LockedRefreshIntegrator.KeepRequestedLock(new RefreshEventListener[] {delegate});

        assertThatThrownBy(() -> listener.onRefresh(event))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("FAKE lock wait timeout");
        assertThat(currentMode.get()).isEqualTo(LockMode.PESSIMISTIC_WRITE);
    }

    @Test
    @DisplayName("should restore the previous lock mode when a cascaded refresh returns early")
    void shouldRestorePreviousLockMode_whenCascadedRefreshReturnsEarly() {
        Object entity = new Object();
        AtomicReference<LockMode> currentMode = new AtomicReference<>(LockMode.PESSIMISTIC_WRITE);
        EntityEntry entry = mock(EntityEntry.class);
        when(entry.getLockMode()).thenAnswer(inv -> currentMode.get());
        doAnswer(inv -> {
            currentMode.set(inv.getArgument(0));
            return null;
        }).when(entry).setLockMode(org.mockito.ArgumentMatchers.any(LockMode.class));

        RefreshEvent event = mockRefreshEvent(entity, entry, LockMode.PESSIMISTIC_WRITE);
        RefreshContext context = mock(RefreshContext.class);
        RefreshEventListener delegate = mock(RefreshEventListener.class);
        // Simulate DefaultRefreshEventListener returning early when entity is already in refreshedAlready.
        doAnswer(inv -> {
            assertThat(currentMode.get()).isEqualTo(LockMode.READ);
            return null;
        }).when(delegate).onRefresh(event, context);

        var listener = new LockedRefreshIntegrator.KeepRequestedLock(new RefreshEventListener[] {delegate});
        listener.onRefresh(event, context);

        assertThat(currentMode.get()).isEqualTo(LockMode.PESSIMISTIC_WRITE);
    }

    @Test
    @DisplayName("should re-emit FOR UPDATE on repeated write refresh and keep write lock across read refresh")
    void shouldReEmitWriteLockAndPreserveWriteLockAcrossReadRefresh_withHibernateSession() {
        List<String> statements = new ArrayList<>();
        var configuration = new Configuration().addAnnotatedClass(ProviderLabRoutingModel.class)
                .setProperty("hibernate.connection.driver_class", "org.h2.Driver")
                .setProperty("hibernate.connection.url",
                        "jdbc:h2:mem:locked-refresh-" + UUID.randomUUID() + ";MODE=MySQL")
                .setProperty("hibernate.dialect", OscarMySQL5Dialect.class.getName())
                .setProperty("hibernate.hbm2ddl.auto", "create-drop")
                .setProperty("hibernate.show_sql", "false");
        configuration.setStatementInspector((StatementInspector) sql -> {
            statements.add(sql);
            return sql;
        });

        try (var factory = configuration.buildSessionFactory(); var session = factory.openSession()) {
            var transaction = session.beginTransaction();
            var row = new ProviderLabRoutingModel();
            row.setLabNo(171);
            row.setLabType("HL7");
            row.setProviderNo("999998");
            row.setStatus("A");
            session.persist(row);
            session.flush();
            session.clear();

            var locked = session.find(ProviderLabRoutingModel.class, row.getId(), LockModeType.PESSIMISTIC_WRITE);
            assertThat(session.getLockMode(locked)).isEqualTo(LockModeType.PESSIMISTIC_WRITE);

            statements.clear();
            session.refresh(locked, LockModeType.PESSIMISTIC_WRITE);
            assertThat(statements).anyMatch(sql -> sql.toLowerCase(Locale.ROOT).contains(" for update"));
            assertThat(session.getLockMode(locked)).isEqualTo(LockModeType.PESSIMISTIC_WRITE);

            session.refresh(locked, LockModeType.PESSIMISTIC_READ);
            assertThat(session.getLockMode(locked)).isEqualTo(LockModeType.PESSIMISTIC_WRITE);

            transaction.rollback();
        }
    }

    private static RefreshEvent mockRefreshEvent(Object entity, EntityEntry entry, LockMode requested) {
        EventSource session = mock(EventSource.class);
        PersistenceContext persistenceContext = mock(PersistenceContext.class);
        when(session.getPersistenceContextInternal()).thenReturn(persistenceContext);
        when(persistenceContext.getEntry(entity)).thenReturn(entry);
        RefreshEvent event = mock(RefreshEvent.class);
        when(event.getLockMode()).thenReturn(requested);
        when(event.getObject()).thenReturn(entity);
        when(event.getSession()).thenReturn(session);
        return event;
    }
}
