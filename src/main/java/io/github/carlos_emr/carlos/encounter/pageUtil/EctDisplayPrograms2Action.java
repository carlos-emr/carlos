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
package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.carlos.commn.model.ClinicalProgramReferral;
import io.github.carlos_emr.carlos.programs.dto.PatientProgramSummary;
import io.github.carlos_emr.carlos.programs.service.ProgramReferralManager;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;

import java.util.List;

/**
 * Encounter right-sidebar tile showing the patient's active Clinical Programs and a 1-click
 * referral shortcut. Confidential programs are masked for non-staff callers.
 *
 * @since 2026-12-13
 */
public class EctDisplayPrograms2Action extends EctDisplayAction {

    private static final long serialVersionUID = 1L;
    private static final String CMD = "clinicalPrograms";

    @Override
    public boolean getInfo(EctSessionBean bean, HttpServletRequest request, NavBarDisplayDAO dao) {
        LoggedInInfo loggedInInfo = getLoggedInInfo(request);
        if (loggedInInfo == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_program", "r", null)) {
            return true;
        }

        int demographicNo;
        try {
            demographicNo = Integer.parseInt(bean.demographicNo);
        } catch (NumberFormatException ex) {
            return true;
        }

        String waitlistUrl = request.getContextPath() + "/programs/ProgramWaitlist";
        dao.setLeftHeading("Clinical Programs");
        dao.setLeftPopup(650, 1050, "ProgramWaitlist", waitlistUrl);
        dao.setRightHeadingID(CMD);

        if (securityInfoManager.hasPrivilege(loggedInInfo, "_program", "w", null)) {
            String referUrl = request.getContextPath() + "/programs/ProgramReferral?demographicNo=" + demographicNo;
            dao.setRightPopup(640, 760, "ReferProgram" + demographicNo, referUrl);
        }

        ProgramReferralManager referralManager = SpringUtils.getBean(ProgramReferralManager.class);
        List<PatientProgramSummary> summaries =
                referralManager.getPatientProgramSummaries(loggedInInfo, demographicNo);

        for (PatientProgramSummary summary : summaries) {
            NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
            if (summary.getReferredAt() != null) {
                item.setDate(summary.getReferredAt());
            }
            String truncatedName = StringUtils.maxLenString(
                    summary.getDisplayName(), MAX_LEN_TITLE, CROP_LEN_TITLE, ELLIPSES);
            String safeName = SafeEncode.forHtmlContent(truncatedName);
            String safeStatus = SafeEncode.forHtmlContent(summary.getStatus());
            item.setTitle(safeName + " (" + safeStatus + ")");
            item.setLinkTitle(summary.getDisplayName() + " - " + summary.getStatus());

            if (ClinicalProgramReferral.STATUS_WAITLISTED.equals(summary.getStatus())) {
                item.setColour("#0d6efd");
            } else if (ClinicalProgramReferral.STATUS_ON_HOLD.equals(summary.getStatus())) {
                item.setColour("#6c757d");
            }

            if (summary.isMasked()) {
                item.setURL("return false;");
            } else {
                String safeWaitlistUrl = request.getContextPath()
                        + "/programs/ProgramWaitlist?programId=" + summary.getProgramId();
                item.setURL("popupPage(650,1050,'ProgramWaitlist','" + safeWaitlistUrl + "'); return false;");
            }
            dao.addItem(item);
        }

        return true;
    }

    @Override
    public String getCmd() {
        return CMD;
    }
}
