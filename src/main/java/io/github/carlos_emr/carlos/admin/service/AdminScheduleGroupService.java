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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/admin/adminsavemygroup.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.service;

import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.model.MyGroup;
import io.github.carlos_emr.carlos.commn.model.MyGroupPrimaryKey;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Persists schedule group memberships posted from {@code admin/adminnewgroup.jsp}.
 *
 * @since 2026-12-31
 */
@Service
public class AdminScheduleGroupService {

    private final MyGroupDao myGroupDao;
    private final UserAdminTargetValidator scope;

    /**
     * Creates the service.
     *
     * @param myGroupDao MyGroupDao used to check and persist {@link MyGroup} rows
     * @param scope      UserAdminTargetValidator used to enforce multisite boundaries
     */
    public AdminScheduleGroupService(MyGroupDao myGroupDao, UserAdminTargetValidator scope) {
        this.myGroupDao = myGroupDao;
        this.scope = scope;
    }

    /**
     * Persists all selected group rows in a single transaction after verifying site scope for
     * every selected provider when the acting administrator is site-scoped.
     *
     * @param user       LoggedInInfo the acting administrator
     * @param parameters Map&lt;String, String[]&gt; submitted form parameters
     * @return int number of selected rows processed
     * @throws SecurityException if the acting user is null or a site-scoped administrator selects any provider outside active sites
     */
    @Transactional
    public int saveGroup(LoggedInInfo user, Map<String, String[]> parameters) {
        if (user == null) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }
        if (parameters == null) {
            return 0;
        }
        String[] nums = parameters.get("data");
        if (nums == null || nums.length == 0) {
            return 0;
        }
        if (scope.isSiteScoped(user)) {
            for (String datano : nums) {
                String targetProviderNo = firstValue(parameters, "provider_no" + datano);
                if (!scope.sharesActiveSiteWith(user, targetProviderNo)) {
                    throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
                }
            }
        }
        String groupNo = firstValue(parameters, "mygroup_no");
        int rowsAffected = 0;
        for (String datano : nums) {
            MyGroup myGroup = new MyGroup();
            myGroup.setId(new MyGroupPrimaryKey());
            myGroup.getId().setMyGroupNo(groupNo);
            myGroup.getId().setProviderNo(firstValue(parameters, "provider_no" + datano));
            myGroup.setFirstName(firstValue(parameters, "first_name" + datano));
            myGroup.setLastName(firstValue(parameters, "last_name" + datano));
            if (myGroupDao.find(myGroup.getId()) == null) {
                myGroupDao.persist(myGroup);
            }
            rowsAffected++;
        }
        return rowsAffected;
    }

    private static String firstValue(Map<String, String[]> parameters, String name) {
        String[] values = parameters.get(name);
        return values != null && values.length > 0 ? values[0] : null;
    }
}
