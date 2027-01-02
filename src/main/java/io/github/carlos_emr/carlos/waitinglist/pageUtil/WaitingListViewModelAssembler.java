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
 * Modifications by CARLOS Contributors, 2026: rewritten from WLSetupDisplayWaitingList2Action.java and WLWaitingListBeanHandler.java.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.waitinglist.pageUtil;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.WaitingListDao;
import io.github.carlos_emr.carlos.commn.dao.WaitingListNameDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.MyGroup;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.commn.model.WaitingList;
import io.github.carlos_emr.carlos.commn.model.WaitingListName;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.waitinglist.pageUtil.WaitingListViewModel.ListName;
import io.github.carlos_emr.carlos.waitinglist.pageUtil.WaitingListViewModel.Provider;
import io.github.carlos_emr.carlos.waitinglist.pageUtil.WaitingListViewModel.Refused;
import io.github.carlos_emr.carlos.waitinglist.pageUtil.WaitingListViewModel.Row;

/**
 * Collects what the page of a waiting list shows.
 *
 * @since 2026-12-31
 */
@Service
public class WaitingListViewModelAssembler {

    /** The group of everybody who has not chosen another one. */
    private static final String DEFAULT_GROUP = ".default";

    private final SecurityInfoManager rights;
    private final WaitingListNameDao lists;
    private final WaitingListDao entries;
    private final MyGroupDao groups;
    private final ProviderDataDao providers;
    private final ReportCohortAccessResolver cohortAccessResolver;

    public WaitingListViewModelAssembler(SecurityInfoManager rights, WaitingListNameDao lists, WaitingListDao entries,
            MyGroupDao groups, ProviderDataDao providers, ReportCohortAccessResolver cohortAccessResolver) {
        this.rights = rights;
        this.lists = lists;
        this.entries = entries;
        this.groups = groups;
        this.providers = providers;
        this.cohortAccessResolver = cohortAccessResolver;
    }

    /**
     * @param group   the schedule group of the user; empty if there is none
     * @param listId  0 if no list was chosen
     * @param refused the change that was not stored, or {@code null}
     */
    public WaitingListViewModel assemble(LoggedInInfo user, String group, int listId, Refused refused) {
        WaitingListName list = listId > 0 ? lists.find(listId) : null;
        return new WaitingListViewModel(listId, list == null ? null : list.getName(),
                lists.findCurrentByGroup(group).stream().map(each -> new ListName(each.getId(), each.getName())).toList(),
                listId > 0 ? rows(user, listId) : List.of(), providers(user, group), LocalDate.now().toString(),
                OscarRoleObjectPrivilege.hasExactActiveRole(rights, user, "admin"), refused, WaitingList.NOTE_MAX_LENGTH);
    }

    private List<Row> rows(LoggedInInfo user, int listId) {
        List<Row> all = entries.findWaitingListsAndDemographics(listId).stream()
                .map(found -> row((WaitingList) found[0], (Demographic) found[1])).toList();
        Set<Integer> visible = cohortAccessResolver
                .filterAllowedDemographics(user, all.stream().map(Row::patient).toList());
        return all.stream().filter(row -> visible.contains(row.patient())).toList();
    }

    private static Row row(WaitingList entry, Demographic patient) {
        return new Row(entry.getDemographicNo(), patient.getFullName(), entry.getPosition(), entry.getNote(),
                ConversionUtils.toDateString(entry.getOnListSince()));
    }

    /** The members of the group. A group that has none can be the number of a provider who works alone. */
    private List<Provider> providers(LoggedInInfo user, String group) {
        List<MyGroup> members = groups.getGroupByGroupNo(group);
        if (!members.isEmpty()) {
            return members.stream()
                    .sorted(Comparator.comparing(MyGroup::getFirstName, Comparator.nullsFirst(Comparator.naturalOrder())))
                    .map(member -> new Provider(member.getId().getProviderNo(),
                            member.getLastName() + ", " + member.getFirstName())).toList();
        }
        if (DEFAULT_GROUP.equals(group)) {
            return List.of(new Provider(user.getLoggedInProviderNo(), user.getLoggedInProvider().getFormattedName()));
        }
        ProviderData alone = providers.findByProviderNo(group);
        return alone == null || StringUtils.isAnyEmpty(alone.getLastName(), alone.getFirstName()) ? List.of()
                : List.of(new Provider(group, alone.getLastName() + ", " + alone.getFirstName()));
    }
}
