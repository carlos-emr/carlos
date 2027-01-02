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
 */
package io.github.carlos_emr.carlos.provider.service;

import java.util.Objects;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference.QuickLink;
import io.github.carlos_emr.carlos.utility.AppointmentQuickLinks;

/**
 * Adds and removes the links that a provider has put on the appointments of the schedule.
 *
 * <p>Saving a preference writes its whole row, so each change locks the row first and then reads it.</p>
 *
 * @since 2026-12-31
 */
@Service
public class AppointmentQuickLinkService {

    private final ProviderPreferenceDao preferences;

    public AppointmentQuickLinkService(ProviderPreferenceDao preferences) {
        this.preferences = preferences;
    }

    /**
     * @throws IllegalArgumentException if the address is not allowed or the link would lose its end in the database
     */
    @Transactional
    public void add(String providerNo, String name, String url) {
        if (!AppointmentQuickLinks.allowed(url) || !AppointmentQuickLinks.fits(name, url)) {
            throw new IllegalArgumentException("Invalid appointment quick link");
        }
        ProviderPreference preference = preferences.findForUpdate(providerNo);
        if (preference == null) {
            preference = new ProviderPreference();
            preference.setProviderNo(providerNo);
            preference.getAppointmentScreenQuickLinks().add(new QuickLink(name, url));
            preferences.persist(preference);
        } else {
            preference.getAppointmentScreenQuickLinks().add(new QuickLink(name, url));
            preferences.merge(preference);
        }
    }

    /** Removes the first link with this name. A link that was stored without a name has the name "" on the page. */
    @Transactional
    public void remove(String providerNo, String name) {
        ProviderPreference preference = preferences.findForUpdate(providerNo);
        if (preference == null) {
            return;
        }
        preference.getAppointmentScreenQuickLinks().stream()
                .filter(link -> name.equals(Objects.toString(link.getName(), "")))
                .findFirst()
                .ifPresent(link -> {
                    preference.getAppointmentScreenQuickLinks().remove(link);
                    preferences.merge(preference);
                });
    }
}
