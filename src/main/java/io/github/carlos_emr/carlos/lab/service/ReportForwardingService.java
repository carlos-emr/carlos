/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.service;

import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingFavoritesDao;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingFavorite;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** Forwards laboratory reports, hospital reports and documents from the inbox of one provider to those of others. */
@Service
public class ReportForwardingService {

    private final SecurityInfoManager securityInfoManager;
    private final HRMDocumentToDemographicDao hospitalReportPatients;
    private final ProviderDao providers;
    private final ProviderLabRoutingFavoritesDao favorites;
    private final CommonLabResultWriteService reportWrites;

    public ReportForwardingService(SecurityInfoManager securityInfoManager,
            HRMDocumentToDemographicDao hospitalReportPatients, ProviderDao providers,
            @Qualifier("providerLabRoutingFavoritesDaoImpl") ProviderLabRoutingFavoritesDao favorites,
            CommonLabResultWriteService reportWrites) {
        this.securityInfoManager = securityInfoManager;
        this.hospitalReportPatients = hospitalReportPatients;
        this.providers = providers;
        this.favorites = favorites;
        this.reportWrites = reportWrites;
    }

    /**
     * Gives every recipient all of the reports, or nobody any of them. They stay in the inbox of the user.
     *
     * @param reports the number and the type of each
     * @throws IllegalArgumentException if a recipient is no provider: the report would leave the unclaimed ones for an
     *         inbox that nobody reads
     * @throws SecurityException if the user may not change one of the reports
     * @throws CommonLabResultData.RoutingNotConfirmedException if they may have been forwarded all the same
     */
    public void forward(List<String[]> reports, List<String> recipients, LoggedInInfo user) {
        if (!recipients.stream().allMatch(providers::providerExists)) {
            throw new IllegalArgumentException("A recipient is not a provider");
        }
        for (String[] report : reports) {
            if (LabResultData.HRM.equals(report[1])) {
                HRMReportAccess.requireWrite(securityInfoManager, hospitalReportPatients, user,
                        Integer.parseInt(report[0]));
            }
        }
        if (!reportWrites.updateLabRouting(new ArrayList<>(reports), recipients.toArray(String[]::new), user)) {
            throw new IllegalStateException("The reports were not forwarded");
        }
    }

    /** From now on the provider is offered these recipients first, and no others. */
    @Transactional
    public void replaceFavorites(String provider, List<String> recipients) {
        List<ProviderLabRoutingFavorite> stored = favorites.findFavorites(provider);
        stored.stream().filter(favorite -> !recipients.contains(favorite.getRoute_to_provider_no()))
                .forEach(favorite -> favorites.remove(favorite.getId()));
        List<String> known = stored.stream().map(ProviderLabRoutingFavorite::getRoute_to_provider_no).toList();
        recipients.stream().distinct().filter(recipient -> !known.contains(recipient)).forEach(recipient -> {
            ProviderLabRoutingFavorite favorite = new ProviderLabRoutingFavorite();
            favorite.setProvider_no(provider);
            favorite.setRoute_to_provider_no(recipient);
            favorites.persist(favorite);
        });
    }
}
