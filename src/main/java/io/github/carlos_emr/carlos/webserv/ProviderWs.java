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
 */

package io.github.carlos_emr.carlos.webserv;

import java.util.List;

import jakarta.jws.WebService;

import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.transfer_objects.ProviderPropertyTransfer;
import io.github.carlos_emr.carlos.webserv.transfer_objects.ProviderTransfer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@WebService(targetNamespace = "http://ws.oscarehr.org/")
@Component
public class ProviderWs extends AbstractWs {
    @Autowired
    private ProviderManager2 providerManager;

    public ProviderTransfer getLoggedInProviderTransfer() {
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        requirePrivilege(loggedInInfo, "_pref", "r");
        return (ProviderTransfer.toTransfer(loggedInInfo.getLoggedInProvider()));
    }

    /**
     * @deprecated 2013-03-27 parameter should have been an object to allow nulls
     */
    @Deprecated
    public ProviderTransfer[] getProviders(boolean active) {
        return (getProviders2(active));
    }

    /**
     * The providers of the clinic, for every account that can sign in. Programs match providers with this list and
     * sign in with the account of a doctor or a receptionist, so it asks for no further right; only an account with
     * {@code _admin} READ gets the whole records, any other the short form.
     *
     * @param active Boolean the status of the providers to return, or {@code null} for all of them
     * @return ProviderTransfer[] whole records or {@link ProviderTransfer#toShortForm short forms}, in the same order
     */
    public ProviderTransfer[] getProviders2(Boolean active) {
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        if (loggedInInfo == null) {
            auditDenial(null, "_admin", "r", null);
            throw new SecurityException("missing required sec object (_admin)");
        }
        List<Provider> providers = providerManager.getProviders(loggedInInfo, active);
        if (getSecurityInfoManager().hasPrivilege(loggedInInfo, "_admin", "r", null)) {
            return ProviderTransfer.toTransfers(providers);
        }
        return providers.stream().map(ProviderTransfer::toShortForm).toArray(ProviderTransfer[]::new);
    }

    public ProviderPropertyTransfer[] getProviderProperties(String providerNo, String propertyName) {
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        boolean selfRequest = loggedInInfo != null
                && providerNo != null
                && providerNo.equals(loggedInInfo.getLoggedInProviderNo());
        if (selfRequest) {
            requirePrivilege(loggedInInfo, "_pref", "r");
        } else {
            requirePrivilege(loggedInInfo, "_admin", "r");
        }
        List<Property> tempResults = providerManager.getProviderProperties(loggedInInfo, providerNo, propertyName);
        ProviderPropertyTransfer[] results = ProviderPropertyTransfer.toTransfers(tempResults);
        return (results);
    }
}
