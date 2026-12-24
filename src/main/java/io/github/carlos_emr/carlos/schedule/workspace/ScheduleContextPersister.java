/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import org.hibernate.Hibernate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;

/**
 * Saves the schedule view a provider picks in the Schedule Workspace's group selector (#7452): the
 * same {@code provider_preference.mygroup_no} the legacy day sheet's selector saves, so the legacy
 * pages and the workspace always open on the same view.
 *
 * @since 2026-12-21
 */
@Service
public class ScheduleContextPersister {

    private final ProviderPreferenceDao providerPreferenceDao;
    private final TransactionTemplate transactions;

    /**
     * @param providerPreferenceDao the preference rows
     * @param transactionManager    the application's transaction manager; each save commits in a
     *                              transaction of its own
     */
    @Autowired
    public ScheduleContextPersister(ProviderPreferenceDao providerPreferenceDao,
                                    PlatformTransactionManager transactionManager) {
        this.providerPreferenceDao = providerPreferenceDao;
        this.transactions = new TransactionTemplate(transactionManager);
        // Committed here, not by a caller's transaction, so a key conflict can be answered below.
        this.transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        // Read committed, as ProviderLabRouting does: under repeatable read MariaDB 11.8's default
        // innodb_snapshot_isolation refuses the losing insert as "Record has changed since last read"
        // (error 1020) instead of as the duplicate key it is.
        this.transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /**
     * Stores a provider's schedule view, creating the preference row as the legacy page does when
     * the provider has none.
     *
     * <p>The provider number is the row's key, so when two sessions of a provider with no row save
     * a first choice at the same moment, both find no row and both insert one, and the insert that
     * commits second fails on the key. That save is then made again in a new transaction, which
     * finds the row the other session committed and updates it: both choices are saved, the later
     * one standing, as two choices made one after the other would be. A second failure is not
     * retried.</p>
     *
     * @param providerNo the provider
     * @param myGroupNo  a group name, a provider number, or {@code .default}; already checked
     *                   against the choices the provider is offered
     * @return the stored preferences, with the collections the schedule reads loaded, for the
     *         session copy the legacy pages read
     */
    public ProviderPreference saveGroup(String providerNo, String myGroupNo) {
        try {
            return transactions.execute(status -> store(providerNo, myGroupNo));
        } catch (DataIntegrityViolationException createdMeanwhile) {
            return transactions.execute(status -> store(providerNo, myGroupNo));
        }
    }

    private ProviderPreference store(String providerNo, String myGroupNo) {
        // Locked, not only read: the save below writes every column of the row, so a preference page
        // that commits between an unlocked read and the save would have its change written back.
        ProviderPreference preference = providerPreferenceDao.findForUpdate(providerNo);
        if (preference == null) {
            preference = new ProviderPreference();
            preference.setProviderNo(providerNo);
            preference.setMyGroupNo(myGroupNo);
            providerPreferenceDao.persist(preference);
        } else {
            preference.setMyGroupNo(myGroupNo);
            providerPreferenceDao.merge(preference);
        }
        // The session copy outlives this transaction; load what the schedule pages read from it.
        Hibernate.initialize(preference.getAppointmentScreenForms());
        Hibernate.initialize(preference.getAppointmentScreenEForms());
        Hibernate.initialize(preference.getAppointmentScreenQuickLinks());
        return preference;
    }
}
