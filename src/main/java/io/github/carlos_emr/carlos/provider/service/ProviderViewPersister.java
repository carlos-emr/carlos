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
 * Originally written for Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada.
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.provider.service;

import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.dao.ViewDao;
import io.github.carlos_emr.carlos.commn.model.View;

/**
 * Stores how a provider has set the filters of a page.
 *
 * @since 2026-12-31
 */
@Service
public class ProviderViewPersister {

    private final ViewDao views;
    private final UserPropertyDAO preferences;

    public ProviderViewPersister(ViewDao views, UserPropertyDAO preferences) {
        this.views = views;
        this.preferences = preferences;
    }

    /** Two windows of one provider wait for each other, so that none adds a second row for a setting. */
    @Transactional
    public void save(String view, String role, String providerNo, Map<String, String> settings) {
        preferences.lockProviderPreferences(providerNo);
        Map<String, View> stored = views.getView(view, role, providerNo);
        settings.forEach((name, value) -> {
            View setting = stored.getOrDefault(name, new View());
            setting.setProviderNo(providerNo);
            setting.setView_name(view);
            setting.setRole(role);
            setting.setName(name);
            setting.setValue(value);
            views.saveView(setting);
        });
    }
}
