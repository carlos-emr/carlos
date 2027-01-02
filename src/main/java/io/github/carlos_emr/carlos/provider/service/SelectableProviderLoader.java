/*
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 *
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.provider.service;

import java.util.List;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The colleagues whom a provider can name in the preferences, for example as the one who gets the ticklers.
 *
 * @since 2026-12-29
 */
@Service
public class SelectableProviderLoader {

    private final ProviderDao providers;
    private final ProviderSiteDao providerSites;
    private final SecurityInfoManager securityInfoManager;

    public SelectableProviderLoader(ProviderDao providers, ProviderSiteDao providerSites,
            SecurityInfoManager securityInfoManager) {
        this.providers = providers;
        this.providerSites = providerSites;
        this.securityInfoManager = securityInfoManager;
    }

    /** The active providers by last name; for a user who is restricted to certain sites, only those who work at one of them. */
    public List<Provider> load(LoggedInInfo user) {
        return isRestrictedToOwnSites(user)
                ? providerSites.findActiveProvidersBySharedSites(user.getLoggedInProviderNo())
                : providers.getActiveProviders();
    }

    public boolean isSelectable(LoggedInInfo user, String providerNo) {
        return load(user).stream().anyMatch(provider -> provider.getProviderNo().equals(providerNo));
    }

    /** This right takes something away: if it cannot be read, the error has to go on, or everybody would be offered. */
    private boolean isRestrictedToOwnSites(LoggedInInfo user) {
        return IsPropertiesOn.isMultisitesEnable() && securityInfoManager.hasPrivilegeOrThrow(user,
                "_site_access_privacy", SecurityInfoManager.READ, null);
    }
}
