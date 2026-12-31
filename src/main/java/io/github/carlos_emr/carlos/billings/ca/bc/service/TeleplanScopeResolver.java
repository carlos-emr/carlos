/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026: rewritten from GenerateTeleplanFile2Action.java.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcTeleplanAccessValidator.Scope;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.providers.data.ProviderData;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.commons.lang3.StringUtils;

/** Tells whose claims a user may bill, send and read, by the rules of {@link BcTeleplanAccessValidator}. */
@Component
public class TeleplanScopeResolver {

    private final SecurityInfoManager rights;
    private final ProviderDataDao practitioners;
    private final SiteDao sites;
    private final ProviderDao providers;

    public TeleplanScopeResolver(SecurityInfoManager rights, ProviderDataDao practitioners, SiteDao sites,
            ProviderDao providers) {
        this.rights = rights;
        this.practitioners = practitioners;
        this.sites = sites;
        this.providers = providers;
    }

    public Scope readable(LoggedInInfo user) {
        return BcTeleplanAccessValidator.resolveReadScope(rights, user, practitioners, sites, providers);
    }

    public Scope billable(LoggedInInfo user) {
        return BcTeleplanAccessValidator.resolveGenerateScope(rights, user, practitioners, sites, providers);
    }

    public boolean mayBillEveryone(LoggedInInfo user) {
        return BcTeleplanAccessValidator.canGenerateAll(rights, user);
    }

    /**
     * @param selection the number of a practitioner, or {@code all}
     * @return whose claims the user may bill
     * @throws SecurityException when the user may not bill for the selection
     */
    public Scope requireBillable(LoggedInInfo user, String selection) {
        BcTeleplanAccessValidator.requireGeneratePrivilege(rights, user, selection, practitioners, sites, providers);
        return billable(user);
    }

    /** @return the active practitioners with a practitioner number that the selection names */
    public ProviderData[] practitioners(String selection) {
        return activePractitioners(practitioners, selection);
    }

    /** For the pages, which still fetch the practitioners themselves. */
    public static ProviderData[] activePractitioners(ProviderDataDao providerDataDao, String selection) {
        return providerDataDao.findAllBilling("1").stream()
                .filter(p -> StringUtils.isNotBlank(p.getOhipNo()))
                .filter(p -> "all".equals(selection) || p.getOhipNo().equals(selection))
                .map(p -> {
                    ProviderData provider = new ProviderData();
                    provider.setProviderNo(p.getId());
                    provider.setOhip_no(p.getOhipNo());
                    provider.setFirst_name(p.getFirstName());
                    provider.setLast_name(p.getLastName());
                    return provider;
                }).toArray(ProviderData[]::new);
    }
}
