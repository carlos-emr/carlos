/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * The legacy eChart's role checks that ChartSpace's boxes repeat, so a box is hidden from exactly
 * the people the legacy box is hidden from (#4349). Each one calls the legacy page's own check, never
 * a copy of it, so a change to how the legacy chart decides reaches ChartSpace too. An interface so
 * tests can decide without a privilege table.
 *
 * @since 2026-12-03
 */
public interface ChartSpaceRoleChecks {

    /**
     * The legacy navbar gate on a box ({@link EctDisplayAction#isModuleReadable}).
     *
     * @param login         the caller
     * @param command       the box's legacy display command, such as {@code allergies}
     * @param demographicNo the patient
     * @return whether the box may be shown
     */
    boolean canShowModule(LoggedInInfo login, String command, String demographicNo);

    /**
     * The legacy check on a CPP section's notes ({@link CaseManagementView2Action#canReadIssueCode}).
     *
     * @param login         the caller
     * @param issueCode     the section's issue code, such as {@code RiskFactors}
     * @param demographicNo the patient
     * @return whether the section's notes may be read
     */
    boolean canReadIssue(LoggedInInfo login, String issueCode, String demographicNo);

    /**
     * The legacy check on an eForm with a role type ({@code _eform.<roleType>} read for the caller's
     * provider number and live roles, as the legacy eForm box filters them).
     *
     * @param login    the caller
     * @param roleType the eForm's role type; blank means every role
     * @return whether the eForm may be listed
     */
    boolean canReadEFormRole(LoggedInInfo login, String roleType);

    /**
     * @param securityInfoManager the privilege evaluator
     * @return the legacy implementations
     */
    static ChartSpaceRoleChecks legacy(SecurityInfoManager securityInfoManager) {
        return new ChartSpaceRoleChecks() {
            @Override
            public boolean canShowModule(LoggedInInfo login, String command, String demographicNo) {
                return EctDisplayAction.isModuleReadable(securityInfoManager, login, command, demographicNo);
            }

            @Override
            public boolean canReadIssue(LoggedInInfo login, String issueCode, String demographicNo) {
                return CaseManagementView2Action.canReadIssueCode(securityInfoManager, login, demographicNo, issueCode);
            }

            @Override
            public boolean canReadEFormRole(LoggedInInfo login, String roleType) {
                if (roleType == null || roleType.isBlank()) {
                    return true;
                }
                String providerNo = login == null ? null : login.getLoggedInProviderNo();
                if (providerNo == null || providerNo.isBlank()) {
                    return false;
                }
                return OscarRoleObjectPrivilege.checkPrivilege(providerNo,
                        OscarRoleObjectPrivilege.resolveActiveRoleNames(securityInfoManager, login),
                        OscarRoleObjectPrivilege.getPrivilegeProp("_eform." + roleType), SecurityInfoManager.READ);
            }
        };
    }
}
