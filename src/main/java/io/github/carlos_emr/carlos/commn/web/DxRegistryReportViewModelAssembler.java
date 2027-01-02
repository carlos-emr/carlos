/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.web;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.model.MyGroup;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.web.DxRegistryReportViewModel.ProviderChoice;
import io.github.carlos_emr.carlos.dxresearch.util.dxResearchCodingSystem;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;

/**
 * Assembles {@link DxRegistryReportViewModel} for {@code oscarReport/oscarReportDxReg.jsp},
 * restricting the coding system selector to systems backed by JSON search endpoints (DEF-052).
 *
 * @since 2027-01-01
 */
@Service
public class DxRegistryReportViewModelAssembler {

    /** Only coding systems with a JSON autocomplete endpoint in {@code dxJSONCodeSearch.js} (DEF-052). */
    private static final Set<String> SEARCHABLE_CODING_SYSTEMS = Set.of("icd9", "icd10", "msp");

    private final ProviderDao providerDao;
    private final MyGroupDao myGroupDao;
    private final SecurityInfoManager securityInfoManager;

    /**
     * Creates the assembler.
     *
     * @param providerDao         ProviderDao active provider lookup
     * @param myGroupDao          MyGroupDao group lookup
     * @param securityInfoManager SecurityInfoManager role-based visibility check
     */
    public DxRegistryReportViewModelAssembler(ProviderDao providerDao,
                                              MyGroupDao myGroupDao,
                                              SecurityInfoManager securityInfoManager) {
        this.providerDao = providerDao;
        this.myGroupDao = myGroupDao;
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Builds selector state for the Disease Registry report form.
     *
     * @param user    LoggedInInfo authenticated caller
     * @param request HttpServletRequest current request
     * @return DxRegistryReportViewModel prepared selector state
     */
    public DxRegistryReportViewModel assemble(LoggedInInfo user, HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        ProviderPreference preference = session != null
                && session.getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE) instanceof ProviderPreference p
                ? p
                : null;
        String requestedProvider = request.getParameter("provider_no");
        boolean useProviderPreference = requestedProvider == null || requestedProvider.isBlank();
        String selectedProvider = requestedProvider;
        if (useProviderPreference && preference != null) {
            selectedProvider = preference.getMyGroupNo();
        }
        if (selectedProvider == null || selectedProvider.isBlank()) {
            selectedProvider = "*";
        }

        boolean teamScheduleOnly = user != null
                && securityInfoManager.hasPrivilege(user, "_team_schedule_only", SecurityInfoManager.READ, null);

        List<ProviderChoice> providerOptions = new ArrayList<>();
        if (!teamScheduleOnly) {
            List<MyGroup> groups = myGroupDao.searchmygroupno();
            if (groups != null) {
                for (MyGroup group : groups) {
                    String groupNo = group.getId().getMyGroupNo();
                    String optionValue = "_grp_" + groupNo;
                    boolean selected = selectedProvider.equals(optionValue)
                            || (useProviderPreference && selectedProvider.equals(groupNo));
                    providerOptions.add(new ProviderChoice(optionValue, groupNo, selected));
                }
            }
        }
        List<Provider> providers = providerDao.getActiveProviders();
        if (providers != null) {
            for (Provider provider : providers) {
                String providerNo = provider.getProviderNo();
                providerOptions.add(new ProviderChoice(
                        providerNo, provider.getFormattedName(), selectedProvider.equals(providerNo)));
            }
        }

        List<String> searchableSystems = filterSearchableSystems(new dxResearchCodingSystem().getCodingSystems());
        return new DxRegistryReportViewModel(searchableSystems, "*".equals(selectedProvider), providerOptions);
    }

    static List<String> filterSearchableSystems(String[] configuredSystems) {
        if (configuredSystems == null) {
            return List.of();
        }
        List<String> filtered = new ArrayList<>();
        for (String raw : configuredSystems) {
            if (raw == null) {
                continue;
            }
            String candidate = raw.trim();
            if (!candidate.isEmpty() && SEARCHABLE_CODING_SYSTEMS.contains(candidate.toLowerCase(Locale.ROOT))) {
                filtered.add(candidate);
            }
        }
        return filtered;
    }
}
