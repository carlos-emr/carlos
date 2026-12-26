/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.util.persistence;

import org.hibernate.Hibernate;
import org.hibernate.LockMode;
import org.hibernate.boot.Metadata;
import org.hibernate.boot.spi.BootstrapContext;
import org.hibernate.engine.spi.EntityEntry;
import org.hibernate.engine.spi.SessionFactoryImplementor;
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
        factory.getServiceRegistry().requireService(EventListenerRegistry.class)
                .prependListeners(EventType.REFRESH, new KeepRequestedLock());
    }

    /** Runs before Hibernate's own listener, which drops the requested lock when the entry already records it. */
    private static final class KeepRequestedLock implements RefreshEventListener {

        @Override
        public void onRefresh(RefreshEvent event) {
            LockMode requested = event.getLockMode();
            if (requested != LockMode.PESSIMISTIC_WRITE && requested != LockMode.PESSIMISTIC_READ
                    || !Hibernate.isInitialized(event.getObject())) {
                return;
            }
            EntityEntry entry = event.getSession().getPersistenceContextInternal()
                    .getEntry(Hibernate.unproxy(event.getObject()));
            if (entry != null && !requested.greaterThan(entry.getLockMode())) {
                // The database still holds the lock. The refresh records it again.
                entry.setLockMode(LockMode.READ);
            }
        }

        @Override
        public void onRefresh(RefreshEvent event, RefreshContext refreshedAlready) {
            onRefresh(event);
        }
    }
}
