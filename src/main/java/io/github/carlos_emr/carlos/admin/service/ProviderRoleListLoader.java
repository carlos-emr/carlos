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
/*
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
 */
package io.github.carlos_emr.carlos.admin.service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.daos.security.SecuserroleDao;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** Reads the providers and their roles for the page "Update Provider Role". */
@Service
public class ProviderRoleListLoader {

    private final UserAdminTargetValidator targets;
    private final ProviderDataDao providers;
    private final SecuserroleDao assignments;
    private final SecRoleDao roles;
    private final ProgramProviderDAO memberships;

    public ProviderRoleListLoader(UserAdminTargetValidator targets, ProviderDataDao providers, SecuserroleDao assignments,
            SecRoleDao roles, ProgramProviderDAO memberships) {
        this.targets = targets;
        this.providers = providers;
        this.assignments = assignments;
        this.roles = roles;
        this.memberships = memberships;
    }

    /**
     * What the page shows.
     *
     * @param keyword          the last name, or last and first name with a comma between them, that the list is cut to
     * @param assignableRoles  the roles that this administrator may give
     * @param entries          one entry for each role of a provider, and one for a provider without a role
     * @param primaryRolesUsed whether providers have a primary role in this clinic
     * @param withoutPrimary   the providers with a role, of the whole clinic, who have no primary role yet
     */
    public record ProviderRoleList(String keyword, List<String> assignableRoles, List<Entry> entries,
            boolean primaryRolesUsed, List<String> withoutPrimary) {

        /** @return the first entry of each provider, for a list that names every provider once */
        public List<Entry> providers() {
            Set<String> seen = new HashSet<>();
            return entries.stream().filter(entry -> seen.add(entry.providerNo())).toList();
        }
    }

    /**
     * @param roleId   the number of the assignment, empty for a provider without a role
     * @param mayLead  whether the role is active, so that it can become the primary role
     * @param primary  whether it is the primary role now
     */
    public record Entry(String providerNo, String firstName, String lastName, String roleId, String roleName,
            boolean mayLead, boolean primary) {
    }

    /** @param programId the program that holds the primary roles, or {@code null} if there is none */
    @Transactional(readOnly = true)
    public ProviderRoleList load(LoggedInInfo actor, String keyword, Long programId) {
        String[] names = keyword.split(",");
        boolean both = names.length > 1;
        List<Object[]> found = providers.findProviderSecUserRoles((both ? names[0] : keyword) + "%",
                both ? names[1] + "%" : "%");
        // Everybody but an administrator of the whole clinic sees only the accounts that they may change.
        boolean all = targets.isSuperAdmin(actor);
        Set<String> visible = all ? Set.of() : targets.filterAdministrableProviderNos(actor,
                found.stream().map(row -> text(row[2])).toList());

        Set<String> active = new HashSet<>();
        List<String> withoutPrimary = new ArrayList<>();
        if (programId != null) {
            Set<String> holders = new LinkedHashSet<>();
            for (Object each : assignments.findAll()) {
                Secuserrole assignment = (Secuserrole) each;
                holders.add(assignment.getProviderNo());
                if (Integer.valueOf(1).equals(assignment.getActiveyn())) {
                    active.add(String.valueOf(assignment.getId()));
                }
            }
            for (String holder : holders) {
                if (all || targets.mayAdministerProvider(actor, holder)) {
                    addWithoutPrimary(holder, withoutPrimary);
                }
            }
        }

        List<Entry> entries = new ArrayList<>();
        for (Object[] row : found) {
            String providerNo = text(row[2]);
            if (!all && !visible.contains(providerNo)) {
                continue;
            }
            String roleId = text(row[0]);
            String roleName = text(row[1]);
            entries.add(new Entry(providerNo, text(row[3]), text(row[4]), roleId, roleName, active.contains(roleId),
                    programId != null && isPrimary(providerNo, roleName, programId)));
        }
        return new ProviderRoleList(keyword, targets.assignableRoleNames(actor), entries, programId != null, withoutPrimary);
    }

    private void addWithoutPrimary(String providerNo, List<String> withoutPrimary) {
        List<ProgramProvider> held = memberships.getProgramProvidersByProvider(providerNo);
        if (held == null || held.isEmpty()) {
            ProviderData provider = providers.findByProviderNo(providerNo);
            if (provider != null) {
                withoutPrimary.add(provider.getFirstName() + " " + provider.getLastName());
            }
        }
    }

    private boolean isPrimary(String providerNo, String roleName, Long programId) {
        SecRole role = roleName.isEmpty() ? null : roles.findByName(roleName);
        return role != null && memberships.getProgramProvider(providerNo, programId, role.getId().longValue()) != null;
    }

    private static String text(Object column) {
        return column == null ? "" : column.toString();
    }
}
