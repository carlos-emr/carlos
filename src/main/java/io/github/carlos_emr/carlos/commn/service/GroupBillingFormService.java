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
 * Modifications by CARLOS Contributors, 2026: rewritten from GroupPreference2Action.java.
 */

package io.github.carlos_emr.carlos.commn.service;

import java.util.Collection;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.model.MyGroup;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The billing form that opens first for the members of a provider group.
 *
 * @since 2026-12-31
 */
@Service
public class GroupBillingFormService {

    private final MyGroupDao groupDao;
    private final UserAdminTargetValidator targets;

    public GroupBillingFormService(MyGroupDao groupDao, UserAdminTargetValidator targets) {
        this.groupDao = groupDao;
        this.targets = targets;
    }

    /** @param usesForm whether the form in question is the default of the group */
    public record Group(String name, boolean usesForm) {
    }

    public List<Group> groups(String billingForm) {
        return groupDao.getGroups().stream()
                .map(name -> new Group(name, billingForm.equals(groupDao.getDefaultBillingForm(name)))).toList();
    }

    /**
     * Changes all the groups or none.
     *
     * @param chosen   get the form as their default
     * @param released lose it, unless somebody has given them another one in the meantime
     * @throws SecurityException when the user is restricted to sites and a member works at none of them
     */
    @Transactional
    public void setDefault(LoggedInInfo user, String billingForm, Collection<String> chosen, Collection<String> released) {
        if (targets.isSiteScoped(user)) {
            chosen.forEach(group -> requireSharedSites(user, group));
            released.forEach(group -> requireSharedSites(user, group));
        }
        chosen.forEach(group -> groupDao.setDefaultBillingForm(group, billingForm));
        released.forEach(group -> groupDao.clearDefaultBillingForm(group, billingForm));
    }

    private void requireSharedSites(LoggedInInfo user, String group) {
        for (MyGroup member : groupDao.getGroupByGroupNo(group)) {
            if (!targets.sharesActiveSiteWith(user, member.getId().getProviderNo())) {
                throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
            }
        }
    }
}
