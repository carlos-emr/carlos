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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/admin/admindisplaymygroup.jsp
 * and WEB-INF/jsp/admin/adminnewgroup.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.admin.web.AdminGroupListViewModel.MemberRow;
import io.github.carlos_emr.carlos.admin.web.AdminNewGroupViewModel.ProviderRow;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.MyGroup;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles view models for the administration schedule group list and creation pages.
 *
 * @since 2026-12-31
 */
@Service
public class AdminScheduleGroupViewModelAssembler {

    private final MyGroupDao myGroupDao;
    private final ProviderDataDao providerDataDao;
    private final SecurityInfoManager rights;
    private final UserAdminTargetValidator scope;

    /**
     * Creates the assembler.
     *
     * @param myGroupDao      MyGroupDao used to read existing group memberships
     * @param providerDataDao ProviderDataDao used to list active providers
     * @param rights          SecurityInfoManager used to check {@code _site_access_privacy}
     * @param scope           UserAdminTargetValidator used for multisite provider filtering
     */
    public AdminScheduleGroupViewModelAssembler(
            MyGroupDao myGroupDao,
            ProviderDataDao providerDataDao,
            SecurityInfoManager rights,
            UserAdminTargetValidator scope) {
        this.myGroupDao = myGroupDao;
        this.providerDataDao = providerDataDao;
        this.rights = rights;
        this.scope = scope;
    }

    /**
     * Builds the group membership list for {@code admin/admindisplaymygroup.jsp}.
     *
     * @param user LoggedInInfo the acting administrator
     * @return AdminGroupListViewModel immutable list model preserving multisite group filtering
     */
    public AdminGroupListViewModel assembleList(LoggedInInfo user) {
        boolean siteAccessPrivacy = IsPropertiesOn.isMultisitesEnable()
                && user != null
                && rights.hasPrivilege(user, "_site_access_privacy", SecurityInfoManager.READ, null);

        List<MyGroup> stored;
        if (siteAccessPrivacy) {
            stored = myGroupDao.getProviderGroups(user.getLoggedInProviderNo());
        } else {
            List<MyGroup> all = myGroupDao.findAll();
            stored = all == null ? List.of() : new ArrayList<>(all);
            if (!stored.isEmpty()) {
                stored.sort(MyGroup.MyGroupNoComparator);
            }
        }
        if (stored == null || stored.isEmpty()) {
            return new AdminGroupListViewModel(List.of());
        }

        List<MemberRow> rows = new ArrayList<>(stored.size());
        String oldNumber = "";
        boolean toggleLine = false;
        for (MyGroup myGroup : stored) {
            if (myGroup == null || myGroup.getId() == null) {
                continue;
            }
            String groupNo = Objects.toString(myGroup.getId().getMyGroupNo(), "");
            String providerNo = Objects.toString(myGroup.getId().getProviderNo(), "");
            if (!groupNo.equals(oldNumber)) {
                toggleLine = !toggleLine;
                oldNumber = groupNo;
            }
            String providerName = Objects.toString(myGroup.getLastName(), "")
                    + "," + Objects.toString(myGroup.getFirstName(), "");
            rows.add(new MemberRow(groupNo, groupNo + providerNo, providerName, !toggleLine));
        }
        return new AdminGroupListViewModel(rows);
    }

    /**
     * Builds the selectable active provider list for {@code admin/adminnewgroup.jsp}.
     *
     * @param user LoggedInInfo the acting administrator
     * @return AdminNewGroupViewModel immutable form model filtered to shared active sites when site-scoped
     * @throws SecurityException if the acting user is null
     */
    public AdminNewGroupViewModel assembleNewGroup(LoggedInInfo user) {
        if (user == null) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }
        List<ProviderData> providerList = providerDataDao.findAll(false);
        if (providerList == null || providerList.isEmpty()) {
            return new AdminNewGroupViewModel(List.of());
        }
        boolean siteScoped = scope.isSiteScoped(user);
        List<ProviderRow> rows = new ArrayList<>(providerList.size());
        for (ProviderData provider : providerList) {
            if (provider == null) {
                continue;
            }
            String providerNo = Objects.toString(provider.getId(), "");
            if (siteScoped && !scope.sharesActiveSiteWith(user, providerNo)) {
                continue;
            }
            rows.add(new ProviderRow(
                    providerNo,
                    Objects.toString(provider.getLastName(), ""),
                    Objects.toString(provider.getFirstName(), "")));
        }
        return new AdminNewGroupViewModel(rows);
    }
}
