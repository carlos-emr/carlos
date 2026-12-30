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
 */
package io.github.carlos_emr.carlos.chartspace;

import io.github.carlos_emr.carlos.casemgmt.web.CaseManagementView2Action;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The legacy eChart's role-based checks (#4349). A block whose legacy box makes one of these checks
 * makes the same one, through the legacy code itself; an interface so a unit test can supply the
 * answers.
 *
 * <p>On this release line the legacy checks read the login's live active roles through
 * {@link SecurityInfoManager} and fail closed where a security object has rules that do not grant
 * read (#6859, #6958), not the role names stored in the session at sign-in. These checks take the
 * login for the same reason.</p>
 *
 * @since 2026-12-03
 */
public interface ChartSpaceRoleChecks {

    /**
     * The legacy navbar gate on a box's module object ({@link EctDisplayAction#canReadModuleObject}):
     * an unconfigured module is shown unless a rule for this patient applies to the login; a
     * configured one needs read.
     *
     * @param login         the signed-in user
     * @param moduleObject  the module's security object ({@link LegacyNavbarCommands#gateObject})
     * @param demographicNo the patient
     * @return {@code true} when the legacy page would show the box
     */
    boolean canReadNavbarModule(LoggedInInfo login, String moduleObject, int demographicNo);

    /**
     * The legacy history box's check on a CPP issue's notes
     * ({@link CaseManagementView2Action#canReadIssueCode}): {@code _casemgmt.notes} read with the
     * {@code "_" + issueCode} override, plus the section's {@code _newCasemgmt.*} read where it has one.
     *
     * @param login         the signed-in user
     * @param issueCode     the CPP issue code, such as {@code RiskFactors}
     * @param demographicNo the patient
     * @return {@code true} when the legacy page would list the issue's notes
     */
    boolean canReadIssueNotes(LoggedInInfo login, String issueCode, int demographicNo);

    /**
     * The legacy eForm lists' role-type check: read of {@code "_eform." + roleType} for the login's
     * provider number and live active roles, as {@code EctDisplayEForm2Action.filterRoles} makes it.
     *
     * @param login    the signed-in user
     * @param roleType the eForm's role type, not blank
     * @return {@code true} when the legacy lists would show an eForm of this role type
     */
    boolean canSeeEFormRole(LoggedInInfo login, String roleType);

    /**
     * @param securityInfoManager the live role and privilege checks the legacy code uses
     * @return the legacy implementations
     */
    static ChartSpaceRoleChecks legacy(SecurityInfoManager securityInfoManager) {
        return new ChartSpaceRoleChecks() {
            @Override
            public boolean canReadNavbarModule(LoggedInInfo login, String moduleObject, int demographicNo) {
                return EctDisplayAction.canReadModuleObject(securityInfoManager, login, moduleObject,
                        String.valueOf(demographicNo));
            }

            @Override
            public boolean canReadIssueNotes(LoggedInInfo login, String issueCode, int demographicNo) {
                return CaseManagementView2Action.canReadIssueCode(securityInfoManager, login,
                        String.valueOf(demographicNo), issueCode);
            }

            @Override
            public boolean canSeeEFormRole(LoggedInInfo login, String roleType) {
                String providerNo = login == null ? null : login.getLoggedInProviderNo();
                if (providerNo == null || providerNo.isBlank()) {
                    // No provider identity to evaluate the rules against: fail closed.
                    return false;
                }
                return OscarRoleObjectPrivilege.checkPrivilege(
                        OscarRoleObjectPrivilege.providerGroup(securityInfoManager, providerNo),
                        OscarRoleObjectPrivilege.resolveActiveRoleNames(securityInfoManager, login),
                        OscarRoleObjectPrivilege.getPrivilegeProp("_eform." + roleType), SecurityInfoManager.READ);
            }
        };
    }
}
