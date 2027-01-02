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
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.admin.service;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.MyGroupAccessRestrictionDao;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.model.MyGroupAccessRestriction;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Who may not open which schedule. A restriction names a schedule group or, in the same column, the provider whose own
 * schedule is closed.
 *
 * @since 2026-12-31
 */
@Service
public class GroupAccessRestrictionService {

    /**
     * What the page "Access Control" offers and shows.
     *
     * @param groups     names of all schedule groups
     * @param providers  the active providers: each has a schedule to choose and a box to tick
     * @param restricted numbers of the providers who may not open the chosen schedule
     */
    public record GroupAccess(List<String> groups, List<Provider> providers, Set<String> restricted) {
    }

    private final MyGroupDao groups;
    private final ProviderDao providers;
    private final MyGroupAccessRestrictionDao restrictions;

    public GroupAccessRestrictionService(MyGroupDao groups, ProviderDao providers,
            MyGroupAccessRestrictionDao restrictions) {
        this.groups = groups;
        this.providers = providers;
        this.restrictions = restrictions;
    }

    /** @param chosen the group or the provider number of the schedule; empty when none is chosen yet */
    @Transactional(readOnly = true)
    public GroupAccess load(String chosen) {
        Set<String> restricted = chosen.isEmpty() ? Set.of()
                : restrictions.findByGroupId(chosen).stream().map(MyGroupAccessRestriction::getProviderNo)
                        .collect(Collectors.toUnmodifiableSet());
        return new GroupAccess(groups.getGroups(), providers.getActiveProviders(), restricted);
    }

    /**
     * Puts new restrictions in the place of all restrictions of one schedule. Together: a schedule whose old restrictions
     * are gone while the new ones are missing would be open to everyone.
     *
     * @param user who saves
     */
    @Transactional
    public void replace(String chosen, Collection<String> restricted, LoggedInInfo user) {
        List<MyGroupAccessRestriction> before = restrictions.findByGroupId(chosen);
        for (MyGroupAccessRestriction old : before) {
            restrictions.remove(old.getId());
        }
        Set<String> providerNumbers = new LinkedHashSet<>(restricted);
        for (String providerNo : providerNumbers) {
            MyGroupAccessRestriction restriction = new MyGroupAccessRestriction();
            restriction.setMyGroupNo(chosen);
            restriction.setProviderNo(providerNo);
            restriction.setLastUpdateUser(user.getLoggedInProviderNo());
            restrictions.persist(restriction);
        }
        LogAction.addLogStrict(user, LogConst.UPDATE, "schedule access", chosen, null,
                "closed to: " + String.join(",", providerNumbers) + "; before: "
                        + before.stream().map(MyGroupAccessRestriction::getProviderNo).collect(Collectors.joining(",")));
    }
}
