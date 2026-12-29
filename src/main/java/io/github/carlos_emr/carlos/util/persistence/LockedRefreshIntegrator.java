/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.util.persistence;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.hibernate.Hibernate;
import org.hibernate.LockMode;
import org.hibernate.boot.Metadata;
import org.hibernate.boot.spi.BootstrapContext;
import org.hibernate.engine.spi.EntityEntry;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.event.service.spi.EventListenerGroup;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.EventType;
import org.hibernate.event.spi.RefreshContext;
import org.hibernate.event.spi.RefreshEvent;
import org.hibernate.event.spi.RefreshEventListener;
import org.hibernate.integrator.spi.Integrator;

/**
 * Makes {@code refresh(row, PESSIMISTIC_WRITE)} read the row as it is now, also when this transaction has already
 * locked it.
 *
 * <p>The DAOs lock a row and then refresh it with the same lock, so that a save starts from what the previous save
 * stored. Hibernate 7 takes the second lock for superfluous (HHH-19937) and reads without {@code FOR UPDATE}. Under
 * REPEATABLE READ such a read answers from the transaction's snapshot, which can be older than the lock. MariaDB
 * refuses the lock in that case only since 11.6.2 ({@code innodb_snapshot_isolation}); an earlier server, 11.4
 * included, let the save write the older values back.</p>
 *
 * <p>Hibernate finds this class through {@code META-INF/services}.</p>
 *
 * @since 2026-12-26
 */
public final class LockedRefreshIntegrator implements Integrator {

    @Override
    public void integrate(Metadata metadata, BootstrapContext bootstrapContext, SessionFactoryImplementor factory) {
        EventListenerGroup<RefreshEventListener> group = factory.getServiceRegistry()
                .requireService(EventListenerRegistry.class)
                .getEventListenerGroup(EventType.REFRESH);
        List<RefreshEventListener> delegates = new ArrayList<>();
        group.fireEventOnEachListener(delegates, (listener, collected) -> collected.add(listener));
        if (delegates.isEmpty() || (delegates.size() == 1 && delegates.get(0) instanceof KeepRequestedLock)) {
            return;
        }
        group.clearListeners();
        group.appendListener(new KeepRequestedLock(delegates.toArray(RefreshEventListener[]::new)));
    }

    /**
     * Wraps Hibernate's refresh listeners so a locked refresh re-issues its database lock when the
     * persistence context already records that exact lock mode, without downgrading a stronger lock
     * or leaving the entry downgraded if refresh throws or returns early.
     */
    static final class KeepRequestedLock implements RefreshEventListener {

        private static final long serialVersionUID = 1L;

        private final RefreshEventListener[] delegates;

        KeepRequestedLock(RefreshEventListener[] delegates) {
            this.delegates = delegates.clone();
        }

        @Override
        public void onRefresh(RefreshEvent event) {
            runWithRequestedLock(event, delegate -> delegate.onRefresh(event));
        }

        @Override
        public void onRefresh(RefreshEvent event, RefreshContext refreshedAlready) {
            runWithRequestedLock(event, delegate -> delegate.onRefresh(event, refreshedAlready));
        }

        private void runWithRequestedLock(RefreshEvent event, Consumer<RefreshEventListener> dispatch) {
            LockMode requested = event.getLockMode();
            Object target = event.getObject();
            Object entity = null;
            LockMode previous = null;
            if ((requested == LockMode.PESSIMISTIC_WRITE || requested == LockMode.PESSIMISTIC_READ)
                    && target != null && Hibernate.isInitialized(target)) {
                entity = Hibernate.unproxy(target);
                EntityEntry entry = event.getSession().getPersistenceContextInternal().getEntry(entity);
                if (entry != null && requested == entry.getLockMode()) {
                    previous = entry.getLockMode();
                    // The database still holds the lock. Lowering the cached mode forces Hibernate's
                    // refresh listener to re-emit the requested lock clause; finally restores it if
                    // the refresh fails or exits early without re-recording the lock.
                    entry.setLockMode(LockMode.READ);
                }
            }
            try {
                for (RefreshEventListener delegate : delegates) {
                    dispatch.accept(delegate);
                }
            } finally {
                if (previous != null) {
                    EntityEntry current = event.getSession().getPersistenceContextInternal().getEntry(entity);
                    if (current != null
                            && (current.getLockMode() == null || previous.greaterThan(current.getLockMode()))) {
                        current.setLockMode(previous);
                    }
                }
            }
        }
    }
}
