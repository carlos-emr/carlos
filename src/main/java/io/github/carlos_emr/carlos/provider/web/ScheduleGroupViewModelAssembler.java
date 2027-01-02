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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/providerdisplaymygroup.jsp
 * and WEB-INF/jsp/provider/providernewgroup.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.model.MyGroup;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.provider.web.ScheduleGroupListViewModel.MemberRow;
import io.github.carlos_emr.carlos.provider.web.ScheduleNewGroupViewModel.ProviderRow;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles view models for the provider schedule group list and creation pages.
 *
 * @since 2026-12-31
 */
@Service
public class ScheduleGroupViewModelAssembler {

    private final MyGroupDao myGroupDao;
    private final ProviderDao providerDao;
    private final UserAdminTargetValidator scope;

    /**
     * Creates a new assembler.
     *
     * @param myGroupDao  MyGroupDao used to read existing schedule group memberships
     * @param providerDao ProviderDao used to list active providers
     * @param scope       UserAdminTargetValidator used to limit selectable providers for site-scoped administrators
     */
    public ScheduleGroupViewModelAssembler(
            MyGroupDao myGroupDao,
            ProviderDao providerDao,
            UserAdminTargetValidator scope) {
        this.myGroupDao = myGroupDao;
        this.providerDao = providerDao;
        this.scope = scope;
    }

    /**
     * Builds the sorted group membership list model for {@code provider/providerdisplaymygroup.jsp}.
     *
     * @return ScheduleGroupListViewModel immutable list model with alternating group shading flags
     */
    public ScheduleGroupListViewModel assembleList() {
        List<MyGroup> stored = myGroupDao.findAll();
        if (stored == null || stored.isEmpty()) {
            return new ScheduleGroupListViewModel(List.of());
        }
        List<MyGroup> sorted = new ArrayList<>(stored);
        sorted.sort(MyGroup.MyGroupNoComparator);

        List<MemberRow> rows = new ArrayList<>(sorted.size());
        boolean highlighted = false;
        String previousGroupNo = "";
        for (MyGroup myGroup : sorted) {
            if (myGroup == null || myGroup.getId() == null) {
                continue;
            }
            String groupNo = Objects.toString(myGroup.getId().getMyGroupNo(), "");
            String providerNo = Objects.toString(myGroup.getId().getProviderNo(), "");
            if (!groupNo.equals(previousGroupNo)) {
                highlighted = !highlighted;
                previousGroupNo = groupNo;
            }
            String providerName = Objects.toString(myGroup.getLastName(), "")
                    + ", " + Objects.toString(myGroup.getFirstName(), "");
            rows.add(new MemberRow(groupNo, providerNo, groupNo + providerNo, providerName, highlighted));
        }
        return new ScheduleGroupListViewModel(rows);
    }

    /**
     * Builds the selectable active provider list model for {@code provider/providernewgroup.jsp}.
     * Site-scoped administrators see only providers who share an active site with them.
     *
     * @param user LoggedInInfo the acting administrator
     * @return ScheduleNewGroupViewModel immutable form model
     */
    public ScheduleNewGroupViewModel assembleNewGroup(LoggedInInfo user) {
        List<Provider> activeProviders = providerDao.getActiveProviders();
        if (activeProviders == null || activeProviders.isEmpty()) {
            return new ScheduleNewGroupViewModel(List.of());
        }
        boolean siteScoped = user != null && scope.isSiteScoped(user);
        List<ProviderRow> rows = new ArrayList<>(activeProviders.size());
        for (Provider provider : activeProviders) {
            if (provider == null) {
                continue;
            }
            String providerNo = Objects.toString(provider.getProviderNo(), "");
            if (siteScoped && !scope.sharesActiveSiteWith(user, providerNo)) {
                continue;
            }
            rows.add(new ProviderRow(
                    providerNo,
                    Objects.toString(provider.getLastName(), ""),
                    Objects.toString(provider.getFirstName(), "")));
        }
        return new ScheduleNewGroupViewModel(rows);
    }
}
