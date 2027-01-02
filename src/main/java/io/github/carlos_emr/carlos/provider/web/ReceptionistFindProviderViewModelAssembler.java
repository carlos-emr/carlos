/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/receptionistfindprovider.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import jakarta.servlet.http.HttpSession;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.MyGroupAccessRestrictionDao;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.model.MyGroup;
import io.github.carlos_emr.carlos.commn.model.MyGroupAccessRestriction;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.provider.web.ReceptionistFindProviderViewModel.AutoSelect;
import io.github.carlos_emr.carlos.provider.web.ReceptionistFindProviderViewModel.ResultRow;
import io.github.carlos_emr.carlos.provider.web.ReceptionistFindProviderViewModel.SelectionConfig;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;

/**
 * Assembles search results and selection config for {@code provider/receptionistfindprovider.jsp}.
 *
 * @since 2026-12-31
 */
@Service
public class ReceptionistFindProviderViewModelAssembler {

    private static final int DEFAULT_START_HOUR = 8;
    private static final int DEFAULT_END_HOUR = 18;

    private final MyGroupDao myGroupDao;
    private final ProviderDao providerDao;
    private final MyGroupAccessRestrictionDao restrictionDao;

    /**
     * Creates the assembler.
     *
     * @param myGroupDao     MyGroupDao used to search schedule groups
     * @param providerDao    ProviderDao used to search active providers
     * @param restrictionDao MyGroupAccessRestrictionDao used to hide restricted groups/providers
     */
    public ReceptionistFindProviderViewModelAssembler(
            MyGroupDao myGroupDao,
            ProviderDao providerDao,
            MyGroupAccessRestrictionDao restrictionDao) {
        this.myGroupDao = myGroupDao;
        this.providerDao = providerDao;
        this.restrictionDao = restrictionDao;
    }

    /**
     * Builds the view model for a provider/group search request.
     *
     * @param contextPath  application context path
     * @param providerName raw {@code providername} parameter (leading {@code .} triggers group search outside custom mode)
     * @param caisi        whether CAISI tickler selection mode is active
     * @param custom       whether custom opener-form mode is active (suppresses group search/results)
     * @param form         optional opener form name in custom mode
     * @param elementName  optional opener display-name element in custom mode
     * @param elementId    optional opener ID element in custom mode
     * @param user         LoggedInInfo signed-in user
     * @param session      HttpSession supplying provider preference and default service type
     * @param locale       Locale for localized alert texts
     * @return ReceptionistFindProviderViewModel immutable view model
     */
    public ReceptionistFindProviderViewModel assemble(
            String contextPath,
            String providerName,
            boolean caisi,
            boolean custom,
            String form,
            String elementName,
            String elementId,
            LoggedInInfo user,
            HttpSession session,
            Locale locale) {
        String keywords = providerName == null ? "" : providerName;
        String curUserNo = resolveProviderNo(user, session);
        ProviderPreference pref = resolvePreference(session);
        int startHour = pref.getStartHour() != null ? pref.getStartHour() : DEFAULT_START_HOUR;
        int endHour = pref.getEndHour() != null ? pref.getEndHour() : DEFAULT_END_HOUR;
        int everyMin = ProviderPreference.slotMinutes(pref);

        String defaultServiceType = session != null ? (String) session.getAttribute("default_servicetype") : null;
        if (defaultServiceType == null) {
            defaultServiceType = pref.getDefaultServiceType();
        }
        if (defaultServiceType == null) {
            defaultServiceType = "";
        }

        List<MyGroupAccessRestriction> restrictions = safeRestrictions(curUserNo);
        boolean isGroupSearch = !custom && keywords.startsWith(".");
        String searchTerm = isGroupSearch ? keywords.substring(1) : keywords;

        String[] params = splitSearchTerm(searchTerm);
        List<ResultRow> rows = new ArrayList<>();
        boolean shadeToggle = true;

        if (isGroupSearch) {
            List<MyGroup> groups = myGroupDao.search_providersgroup(params[0], params[1]);
            if (groups != null) {
                for (MyGroup group : groups) {
                    if (group == null || group.getId() == null) {
                        continue;
                    }
                    String groupNo = String.valueOf(group.getId().getMyGroupNo());
                    if (isRestricted(restrictions, groupNo)) {
                        continue;
                    }
                    shadeToggle = !shadeToggle;
                    rows.add(new ResultRow(groupNo, "", "", ", ", false, shadeToggle));
                }
            }
        } else {
            List<Provider> providers = providerDao.getActiveProviderLikeFirstLastName(params[1], params[0]);
            if (providers != null) {
                for (Provider provider : providers) {
                    if (provider == null) {
                        continue;
                    }
                    String id = String.valueOf(provider.getProviderNo());
                    if (isRestricted(restrictions, id)) {
                        continue;
                    }
                    String lastName = String.valueOf(provider.getLastName());
                    String firstName = String.valueOf(provider.getFirstName());
                    shadeToggle = !shadeToggle;
                    rows.add(new ResultRow(id, lastName, firstName, lastName + ", " + firstName, false, shadeToggle));
                }
            }
        }

        if (!custom && searchTerm.indexOf(',') == -1) {
            List<MyGroup> groups = myGroupDao.search_mygroup(searchTerm + "%");
            if (groups != null) {
                for (MyGroup group : groups) {
                    if (group == null || group.getId() == null) {
                        continue;
                    }
                    String groupNo = String.valueOf(group.getId().getMyGroupNo());
                    if (isRestricted(restrictions, groupNo)) {
                        continue;
                    }
                    rows.add(new ResultRow(groupNo, "", "", "", true, false));
                }
            }
        }

        AutoSelect autoSelect = rows.size() == 1
                ? new AutoSelect(rows.get(0).id(), rows.get(0).displayName())
                : null;

        Locale effectiveLocale = locale != null ? locale : Locale.getDefault();
        SelectionConfig config = new SelectionConfig(
                Objects.toString(contextPath, ""),
                Objects.toString(curUserNo, ""),
                startHour,
                endHour,
                everyMin,
                defaultServiceType,
                caisi,
                custom,
                custom ? Objects.toString(form, "") : "",
                custom ? Objects.toString(elementName, "") : "",
                custom ? Objects.toString(elementId, "") : "",
                LocaleUtils.getMessage(effectiveLocale, "receptionist.receptionistfindprovider.msgMissingSecurityToken"),
                LocaleUtils.getMessage(effectiveLocale, "receptionist.receptionistfindprovider.msgMissingFormConfig"),
                autoSelect);

        return new ReceptionistFindProviderViewModel(keywords, rows, config);
    }

    private static String resolveProviderNo(LoggedInInfo user, HttpSession session) {
        if (user != null && user.getLoggedInProviderNo() != null) {
            return user.getLoggedInProviderNo();
        }
        if (session != null && session.getAttribute("user") != null) {
            return String.valueOf(session.getAttribute("user"));
        }
        return "";
    }

    private static ProviderPreference resolvePreference(HttpSession session) {
        if (session != null
                && session.getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE) instanceof ProviderPreference pref) {
            return pref;
        }
        return new ProviderPreference();
    }

    private List<MyGroupAccessRestriction> safeRestrictions(String curUserNo) {
        if (curUserNo == null || curUserNo.isEmpty()) {
            return List.of();
        }
        List<MyGroupAccessRestriction> found = restrictionDao.findByProviderNo(curUserNo);
        return found == null ? List.of() : found;
    }

    private static String[] splitSearchTerm(String searchTerm) {
        int comma = searchTerm.indexOf(',');
        if (comma > 0) {
            return new String[]{
                    searchTerm.substring(0, comma).trim() + "%",
                    searchTerm.substring(comma + 1).trim() + "%"
            };
        }
        return new String[]{searchTerm.trim() + "%", "%"};
    }

    private static boolean isRestricted(List<MyGroupAccessRestriction> restrictions, String name) {
        for (MyGroupAccessRestriction restriction : restrictions) {
            if (restriction != null && Objects.equals(restriction.getMyGroupNo(), name)) {
                return true;
            }
        }
        return false;
    }
}
