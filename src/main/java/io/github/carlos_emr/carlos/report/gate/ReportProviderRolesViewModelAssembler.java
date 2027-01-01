/**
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.report.gate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Set;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.commn.dao.BilledProviderReportDao;
import io.github.carlos_emr.carlos.commn.dao.BilledProviderReportDao.ProviderDetails;
import io.github.carlos_emr.carlos.commn.dao.BilledProviderReportDao.ProviderRole;
import io.github.carlos_emr.carlos.report.gate.ReportProviderRolesViewModel.ConfirmedProviderRow;
import io.github.carlos_emr.carlos.report.gate.ReportProviderRolesViewModel.NewProviderRow;
import io.github.carlos_emr.carlos.report.gate.ReportProviderRolesViewModel.RoleChoice;
import io.github.carlos_emr.carlos.report.service.ReportProviderRoleService;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles {@link ReportProviderRolesViewModel} for {@code report/reportonbilledvisitprovider.jsp},
 * keeping provider lookups, delegated-admin scope checks, and default-role selection out of the JSP.
 *
 * @since 2027-01-01
 */
@Service
public class ReportProviderRolesViewModelAssembler {

    private static final String[] CLINICAL_ROLES = ReportProviderRoleService.CLINICAL_ROLES.toArray(new String[0]);

    private final BilledProviderReportDao reportDao;
    private final UserAdminTargetValidator targets;

    /**
     * @param reportDao BilledProviderReportDao source of providers and role rows
     * @param targets   UserAdminTargetValidator delegated user-administration boundary check
     */
    public ReportProviderRolesViewModelAssembler(BilledProviderReportDao reportDao, UserAdminTargetValidator targets) {
        this.reportDao = reportDao;
        this.targets = targets;
    }

    /**
     * Builds the immutable page model for the viewer and locale.
     *
     * @param actor     LoggedInInfo the signed-in viewer
     * @param canManage whether the viewer has provider-role administration rights
     * @param locale    Locale requested response locale
     * @return ReportProviderRolesViewModel prepared rows and localized button/role labels
     */
    public ReportProviderRolesViewModel assemble(LoggedInInfo actor, boolean canManage, Locale locale) {
        Locale safeLocale = locale != null ? locale : Locale.getDefault();
        ResourceBundle bundle = LocaleUtils.getBundle(safeLocale);
        String updateLabel = bundle.getString("report.reportonbilledvisitprovider.btnUpdate");
        List<ProviderDetails> providers = reportDao.providers();
        List<ProviderRole> existingRoles = reportDao.providerRoles();

        Set<String> editable = new HashSet<>();
        Set<String> assignable = new HashSet<>();
        boolean superAdmin = false;
        if (canManage) {
            List<String> candidates = new ArrayList<>();
            for (ProviderDetails provider : providers) {
                if (provider.providerNo().matches("[0-9]+")) {
                    candidates.add(provider.providerNo());
                }
            }
            editable.addAll(targets.filterAdministrableProviderNos(actor, candidates));
            assignable.addAll(targets.assignableRoleNames(actor));
            superAdmin = targets.isSuperAdmin(actor);
        }

        // First pass: collect existing providers and remove any provider holding a protected clinical role.
        Set<String> providersWithRoles = new HashSet<>();
        for (ProviderRole provider : existingRoles) {
            if (!superAdmin && ReportProviderRoleService.CLINICAL_ROLES.contains(provider.role())
                    && !assignable.contains(provider.role())) {
                editable.remove(provider.providerNo());
            }
            providersWithRoles.add(provider.providerNo());
        }

        List<NewProviderRow> newRows = new ArrayList<>();
        int newIndex = 0;
        for (ProviderDetails provider : providers) {
            if (provider.lastName().isEmpty() || providersWithRoles.contains(provider.providerNo())) {
                continue;
            }
            boolean canAdd = editable.contains(provider.providerNo());
            String defaultRole = defaultRole(provider);
            List<RoleChoice> choices = new ArrayList<>(CLINICAL_ROLES.length);
            for (String role : CLINICAL_ROLES) {
                choices.add(new RoleChoice(
                        role,
                        roleLabel(bundle, role),
                        role.equals(defaultRole),
                        !canAdd || !assignable.contains(role)));
            }
            newRows.add(new NewProviderRow(
                    provider.providerNo(),
                    provider.firstName(),
                    provider.lastName(),
                    newIndex % 2 != 0,
                    choices));
            newIndex++;
        }

        List<ConfirmedProviderRow> confirmedRows = new ArrayList<>(existingRoles.size());
        int rowNumber = 0;
        for (ProviderRole provider : existingRoles) {
            int offset = rowNumber * 4;
            rowNumber++;
            boolean canUpdate = editable.contains(provider.providerNo())
                    && ReportProviderRoleService.CLINICAL_ROLES.contains(provider.role());
            List<RoleChoice> options = new ArrayList<>(CLINICAL_ROLES.length);
            for (String role : CLINICAL_ROLES) {
                options.add(new RoleChoice(
                        role,
                        roleLabel(bundle, role),
                        role.equals(provider.role()),
                        !assignable.contains(role)));
            }
            confirmedRows.add(new ConfirmedProviderRow(
                    "mySecform" + offset,
                    "clinical-role-" + offset,
                    provider.providerNo(),
                    provider.firstName(),
                    provider.lastName(),
                    rowNumber % 2 != 0,
                    canUpdate,
                    options));
        }

        return new ReportProviderRolesViewModel(canManage, updateLabel, newRows, confirmedRows);
    }

    private static String defaultRole(ProviderDetails provider) {
        if (provider.ohipNo().length() > 3) {
            return CLINICAL_ROLES[0];
        }
        String providerType = provider.providerType();
        if (providerType.matches(".*[rR][eE][sS][iI][dD][eE][nN][tT].*")) {
            return CLINICAL_ROLES[1];
        }
        if (providerType.matches(".*[nN][pP].*|.*[nN][uU][rR][sS][eE].*")) {
            return CLINICAL_ROLES[2];
        }
        return CLINICAL_ROLES[4];
    }

    private static String roleLabel(ResourceBundle bundle, String role) {
        if ("doctor".equals(role)) {
            return bundle.getString("report.reportonbilledvisitprovider.role.doctor");
        }
        if ("resident".equals(role)) {
            return bundle.getString("report.reportonbilledvisitprovider.role.resident");
        }
        if ("nurse".equals(role)) {
            return bundle.getString("report.reportonbilledvisitprovider.role.nurse");
        }
        if ("social worker".equals(role)) {
            return bundle.getString("report.reportonbilledvisitprovider.role.socialWorker");
        }
        return bundle.getString("report.reportonbilledvisitprovider.role.other");
    }
}
