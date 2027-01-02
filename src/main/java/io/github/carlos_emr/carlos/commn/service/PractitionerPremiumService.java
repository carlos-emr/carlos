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
 * Modifications by CARLOS Contributors, 2026: rewritten from ApplyPractitionerPremium2Action.java.
 */

package io.github.carlos_emr.carlos.commn.service;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONPremiumDao;
import io.github.carlos_emr.carlos.commn.model.BillingONPremium;

/** Assigns the premiums that OHIP pays with a remittance advice to the providers of the clinic. */
@Service
public class PractitionerPremiumService {

    private final BillingONPremiumDao premiums;
    private final ProviderDao providers;

    public PractitionerPremiumService(BillingONPremiumDao premiums, ProviderDao providers) {
        this.premiums = premiums;
        this.providers = providers;
    }

    /** What stands beside one premium. */
    public record Choice(String provider, boolean applied) {
    }

    /**
     * Stores the choices all or none. A premium without a choice stays as it is; one that is not applied has no provider.
     *
     * @param choices by the number of the premium; numbers that are not on the remittance are ignored
     * @return false if a provider is unknown
     */
    @Transactional
    public boolean apply(int remittance, Map<String, Choice> choices) {
        List<BillingONPremium> chosen = premiums.getRAPremiumsByRaHeaderNo(remittance).stream()
                .filter(premium -> choices.containsKey(String.valueOf(premium.getId()))).toList();
        for (BillingONPremium premium : chosen) {
            if (providers.getProvider(choices.get(String.valueOf(premium.getId())).provider()) == null) {
                return false;
            }
        }
        for (BillingONPremium premium : chosen) {
            Choice choice = choices.get(String.valueOf(premium.getId()));
            premium.setStatus(choice.applied());
            premium.setProviderNo(choice.applied() ? choice.provider() : null);
            premiums.merge(premium);
        }
        return true;
    }
}
