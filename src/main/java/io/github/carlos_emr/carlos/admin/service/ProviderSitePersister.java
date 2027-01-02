/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.admin.service;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.model.ProviderSite;
import io.github.carlos_emr.carlos.commn.model.ProviderSitePK;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The sites at which a provider works. An administrator who is bound to sites gives and takes only these; what the provider has
 * at the other sites stays.
 *
 * @since 2026-12-31
 */
@Service
public class ProviderSitePersister {

    private final ProviderSiteDao providerSites;
    private final UserAdminTargetValidator targets;

    public ProviderSitePersister(ProviderSiteDao providerSites, UserAdminTargetValidator targets) {
        this.providerSites = providerSites;
        this.targets = targets;
    }

    /**
     * Makes the chosen sites the sites of the provider. An installation without sites stores nothing.
     *
     * @throws SecurityException if one of the chosen sites is not the administrator's
     */
    @Transactional
    public void replace(LoggedInInfo user, String providerNo, Collection<Integer> chosen) {
        if (!IsPropertiesOn.isMultisitesEnable()) {
            return;
        }
        if (!targets.mayAssignSites(user, chosen)) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }
        Set<Integer> kept = keptSites(user, providerNo);
        Set<Integer> missing = new LinkedHashSet<>(chosen);
        for (ProviderSite stored : providerSites.findByProviderNo(providerNo)) {
            Integer site = stored.getId().getSiteId();
            if (!missing.remove(site) && !kept.contains(site)) {
                providerSites.remove(stored.getId());
            }
        }
        for (Integer site : missing) {
            ProviderSite added = new ProviderSite();
            added.setId(new ProviderSitePK(providerNo, site));
            providerSites.persist(added);
        }
    }

    /** The sites of the provider that this administrator cannot take away. */
    public Set<Integer> keptSites(LoggedInInfo user, String providerNo) {
        Set<Integer> kept = new LinkedHashSet<>();
        if (IsPropertiesOn.isMultisitesEnable() && targets.isSiteScoped(user)) {
            providerSites.findByProviderNo(providerNo).forEach(stored -> kept.add(stored.getId().getSiteId()));
            kept.removeAll(targets.assignedActiveSiteIds(user.getLoggedInProviderNo()));
        }
        return kept;
    }
}
