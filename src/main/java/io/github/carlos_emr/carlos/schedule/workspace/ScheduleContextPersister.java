/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import org.hibernate.Hibernate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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

    @Autowired
    public ScheduleContextPersister(ProviderPreferenceDao providerPreferenceDao) {
        this.providerPreferenceDao = providerPreferenceDao;
    }

    /**
     * Stores a provider's schedule view, creating the preference row as the legacy page does when
     * the provider has none.
     *
     * @param providerNo the provider
     * @param myGroupNo  a group name, a provider number, or {@code .default}; already checked
     *                   against the choices the provider is offered
     * @return the stored preferences, with the collections the schedule reads loaded, for the
     *         session copy the legacy pages read
     */
    @Transactional
    public ProviderPreference saveGroup(String providerNo, String myGroupNo) {
        ProviderPreference preference = providerPreferenceDao.find(providerNo);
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
