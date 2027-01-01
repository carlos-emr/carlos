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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/providersavemygroup.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.service;

import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.model.MyGroup;
import io.github.carlos_emr.carlos.commn.model.MyGroupPrimaryKey;

/**
 * Persists new provider schedule group memberships posted from {@code provider/providernewgroup.jsp}.
 *
 * @since 2026-12-31
 */
@Service
public class ScheduleGroupSaveService {

    private static final Pattern ROW_SELECTION = Pattern.compile("data[0-9]+");

    private final MyGroupDao myGroupDao;

    /**
     * Creates the save service.
     *
     * @param myGroupDao MyGroupDao used to check and persist {@link MyGroup} memberships
     */
    public ScheduleGroupSaveService(MyGroupDao myGroupDao) {
        this.myGroupDao = myGroupDao;
    }

    /**
     * Saves all selected provider rows into the named group when {@code mygroup_no} is non-empty.
     * Non-selection fields (including the CSRF token) are ignored. Existing group memberships are
     * left unchanged while still counting as a processed row, matching the legacy JSP behavior.
     *
     * @param parameters Map&lt;String, String[]&gt; submitted form parameters
     * @return int {@code 1} when at least one selected provider row was processed, otherwise {@code 0}
     */
    @Transactional
    public int saveNewGroup(Map<String, String[]> parameters) {
        if (parameters == null) {
            return 0;
        }
        String groupNo = firstValue(parameters, "mygroup_no");
        if (groupNo == null || groupNo.isEmpty()) {
            return 0;
        }
        int rowsAffected = 0;
        for (Map.Entry<String, String[]> entry : parameters.entrySet()) {
            String parameterName = entry.getKey();
            if (parameterName == null || !ROW_SELECTION.matcher(parameterName).matches()) {
                continue;
            }
            String rowNumber = firstValue(parameters, parameterName);
            String providerNo = rowNumber == null ? null : firstValue(parameters, "provider_no" + rowNumber);
            if (providerNo == null || providerNo.isEmpty()) {
                continue;
            }
            MyGroupPrimaryKey key = new MyGroupPrimaryKey();
            key.setMyGroupNo(groupNo);
            key.setProviderNo(providerNo);
            if (myGroupDao.find(key) == null) {
                MyGroup myGroup = new MyGroup();
                myGroup.setId(key);
                myGroup.setFirstName(firstValue(parameters, "first_name" + rowNumber));
                myGroup.setLastName(firstValue(parameters, "last_name" + rowNumber));
                myGroupDao.persist(myGroup);
            }
            rowsAffected = 1;
        }
        return rowsAffected;
    }

    private static String firstValue(Map<String, String[]> parameters, String name) {
        String[] values = parameters.get(name);
        return values != null && values.length > 0 ? values[0] : null;
    }
}
