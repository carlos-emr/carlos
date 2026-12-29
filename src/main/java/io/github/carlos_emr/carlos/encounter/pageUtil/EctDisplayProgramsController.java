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
package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.ClinicalProgramReferral;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.programs.dto.PatientProgramSummary;
import io.github.carlos_emr.carlos.programs.service.ProgramReferralManager;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.List;

/**
 * Encounter right-sidebar tile showing the patient's active Clinical Programs and a 1-click
 * referral shortcut. Confidential programs are masked for non-staff callers.
 *
 * @since 2026-12-13
 */
@PageController
public class EctDisplayProgramsController extends EctDisplayController {

    private static final long serialVersionUID = 1L;
    private static final String CMD = "clinicalPrograms";
    private final ProgramReferralManager referralManager;

    public EctDisplayProgramsController(ProgramReferralManager referralManager, SecurityInfoManager securityInfoManager,
            OscarAppointmentDao oscarAppointmentDao) {
        super(securityInfoManager, oscarAppointmentDao);
        this.referralManager = referralManager;
    }

    @Override
    public boolean getInfo(EctSessionBean bean, HttpServletRequest request, PageMessages messages,
            NavBarDisplayDAO dao) {
        LoggedInInfo loggedInInfo = getLoggedInInfo(request);
        int demographicNo;
        try {
            demographicNo = Integer.parseInt(bean.demographicNo);
        } catch (NumberFormatException ex) {
            return true;
        }

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_program", "r", bean.demographicNo)) {
            return true;
        }

        String waitlistUrl = request.getContextPath() + "/programs/ProgramWaitlist";
        dao.setLeftHeading("Clinical Programs");
        dao.setLeftPopup(650, 1050, "ProgramWaitlist", waitlistUrl);

        if (securityInfoManager.hasPrivilege(loggedInInfo, "_program", "w", bean.demographicNo)) {
            dao.setRightHeadingID(CMD);
            String referUrl = request.getContextPath() + "/programs/ProgramReferral?demographicNo=" + demographicNo;
            dao.setRightPopup(640, 760, "ReferProgram" + demographicNo, referUrl);
        }

        List<PatientProgramSummary> summaries =
                referralManager.getPatientProgramSummaries(loggedInInfo, demographicNo);

        for (PatientProgramSummary summary : summaries) {
            NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
            String truncatedName = StringUtils.maxLenString(
                    summary.getDisplayName(), MAX_LEN_TITLE, CROP_LEN_TITLE, ELLIPSES);
            String safeName = SafeEncode.forHtmlContent(truncatedName);

            if (summary.isMasked()) {
                item.setTitle(safeName);
                item.setLinkTitle(summary.getDisplayName());
                item.setURL("return false;");
            } else {
                if (summary.getReferredAt() != null) {
                    item.setDate(summary.getReferredAt());
                }
                String safeStatus = SafeEncode.forHtmlContent(summary.getStatus());
                item.setTitle(safeName + " (" + safeStatus + ")");
                item.setLinkTitle(summary.getDisplayName() + " - " + summary.getStatus());

                if (ClinicalProgramReferral.STATUS_WAITLISTED.equals(summary.getStatus())) {
                    item.setColour("#0d6efd");
                } else if (ClinicalProgramReferral.STATUS_ON_HOLD.equals(summary.getStatus())) {
                    item.setColour("#6c757d");
                }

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

    @GetOrPostMapping("/encounter/displayPrograms")
    @RequiresSignIn("checks _eChart for the patient; a box that needs a right the user lacks stays empty")
    @Outcome(view = "/WEB-INF/jsp/encounter/LeftNavBarDisplay.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/encounter/LeftNavBarError.jsp", onFailure = true)
    public String displayPrograms(HttpServletRequest request, HttpServletResponse response, PageMessages messages)
            throws IOException, ServletException {
        return execute(request, response, messages);
    }
}
