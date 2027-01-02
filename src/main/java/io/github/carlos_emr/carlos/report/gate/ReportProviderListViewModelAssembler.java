/**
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.report.gate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.dao.ReportProviderDao;
import io.github.carlos_emr.carlos.commn.model.MyGroup;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ReportProvider;
import io.github.carlos_emr.carlos.report.gate.ReportProviderListViewModel.Row;

/**
 * Assembles {@link ReportProviderListViewModel} for {@code oscarReport/manageProvider.jsp},
 * keeping group, provider, and report-provider lookups out of the JSP.
 *
 * @since 2027-01-01
 */
@Service
public class ReportProviderListViewModelAssembler {

    private final MyGroupDao myGroupDao;
    private final ProviderDao providerDao;
    private final ReportProviderDao reportProviderDao;

    /**
     * @param myGroupDao        MyGroupDao source of provider groups and memberships
     * @param providerDao       ProviderDao source of provider names
     * @param reportProviderDao ReportProviderDao source of active report assignments
     */
    public ReportProviderListViewModelAssembler(
            MyGroupDao myGroupDao,
            ProviderDao providerDao,
            ReportProviderDao reportProviderDao) {
        this.myGroupDao = myGroupDao;
        this.providerDao = providerDao;
        this.reportProviderDao = reportProviderDao;
    }

    /**
     * Builds the checklist model for the requested report action.
     *
     * @param action String report action identifier, or {@code null}
     * @return ReportProviderListViewModel prepared group/provider rows
     */
    public ReportProviderListViewModel assemble(String action) {
        String safeAction = action == null ? "" : action;
        List<Row> rows = new ArrayList<>();
        for (String groupNo : myGroupDao.getGroups()) {
            for (MyGroup member : myGroupDao.getGroupByGroupNo(groupNo)) {
                Provider provider = providerDao.getProvider(member.getId().getProviderNo());
                if (provider == null) {
                    continue;
                }
                String status = "";
                for (ReportProvider reportProvider : reportProviderDao.findByProviderNoTeamAndAction(
                        provider.getProviderNo(), member.getId().getMyGroupNo(), action)) {
                    status = reportProvider.getStatus() == null ? "" : reportProvider.getStatus();
                }
                rows.add(new Row(
                        member.getId().getMyGroupNo(),
                        provider.getLastName() + ", " + provider.getFirstName(),
                        provider.getProviderNo() + "|" + member.getId().getMyGroupNo(),
                        "A".equals(status)));
            }
        }
        return new ReportProviderListViewModel(safeAction, safeAction.toUpperCase(Locale.ROOT), rows);
    }
}
