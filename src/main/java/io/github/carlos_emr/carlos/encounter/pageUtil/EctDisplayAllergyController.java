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
 */


package io.github.carlos_emr.carlos.encounter.pageUtil;

import java.io.IOException;
import java.util.Date;
import java.util.Locale;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean;
import io.github.carlos_emr.carlos.carlosrx.RxPageResolver;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;

import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.util.DateUtils;

/**
 * retrieves info to display Disease entries for demographic
 */

@PageController
public class EctDisplayAllergyController extends EctDisplayController {

    private static final String cmd = "allergies";

    public EctDisplayAllergyController(SecurityInfoManager securityInfoManager,
            OscarAppointmentDao oscarAppointmentDao) {
        super(securityInfoManager, oscarAppointmentDao);
    }

    public boolean getInfo(EctSessionBean bean, HttpServletRequest request, PageMessages messages,
            NavBarDisplayDAO Dao) {

        LoggedInInfo loggedInInfo = getLoggedInInfo(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_allergy", "r", null)) {
            return true; // Allergies link won't show up on new CME screen.
        } else {

            // set lefthand module heading and link
            String winName = "Allergy" + bean.demographicNo;
            String allergyPath = request.getContextPath() + RxPageResolver.allergies(loggedInInfo) + "?demographicNo=" + bean.demographicNo;
            String chartContext = ChartProgramContext.token(request);
            if (chartContext != null) allergyPath += "&chartContext=" + SafeEncode.forUriComponent(chartContext);
            Dao.setLeftHeading(messages.text("encounter.NavBar.Allergy"));
            Dao.setLeftPopup(580, 900, winName, allergyPath);

            // set righthand link to same as left so we have visual consistency with other modules
            Dao.setRightPopup(580, 900, winName, allergyPath);
            Dao.setRightHeadingID(cmd); // no menu so set div id to unique id for this action

            // grab all of the diseases associated with patient and add a list item for each

            Allergy[] allergies;

            Integer demographicId = Integer.parseInt(bean.demographicNo);
            Locale locale = request.getLocale();

            allergies = RxPatientData.getPatient(loggedInInfo, demographicId).getActiveAllergies();

            CppPreferencesUIBean prefsBean = new CppPreferencesUIBean(loggedInInfo.getLoggedInProviderNo());
            prefsBean.loadValues();

            // --- get local allergies ---
            for (int idx = 0; idx < allergies.length; ++idx) {
                Date date = allergies[idx].getEntryDate();
                Date startDate = allergies[idx].getStartDate();
                String severity = allergies[idx].getSeverityOfReactionDesc();

                NavBarDisplayDAO.Item item = makeItem(date, allergies[idx].getDescription(), allergies[idx].getSeverityOfReaction(), locale, prefsBean, startDate, severity);
                Dao.addItem(item);
            }

            // --- sort all results ---
            Dao.sortItems(NavBarDisplayDAO.DATESORT_ASC);

            return true;
        }
    }

    private static NavBarDisplayDAO.Item makeItem(Date entryDate, String description, String severity, Locale locale, CppPreferencesUIBean prefsBean, Date startDate, String severityDescription) {
        NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
        if (severity != null && severity.equals("3")) {
            item.setColour("red");
        } else if (severity != null && severity.equals("2")) {
            item.setColour("orange");
        }
        item.setDate(entryDate);

        String customDescription = buildCustomDescription(description, locale, prefsBean, startDate, severityDescription);
        // The navbar prints the title as HTML, so it is encoded here. It attribute-encodes the link title
        // (the tooltip) itself, so that gets the plain text: encoding it here too showed "&amp;" on hover.
        item.setTitle(SafeEncode.forHtmlContent(customDescription));
        item.setLinkTitle(customDescription);
        item.setURL("return false;");

        return (item);
    }

    static String buildCustomDescription(String description, Locale locale, CppPreferencesUIBean prefsBean, Date startDate, String severityDescription) {
        String customDescription = description != null ? description : "";
        if (prefsBean != null && "on".equals(prefsBean.getAllergyStartDate())) {
            customDescription = customDescription + " Start Date:" + DateUtils.formatDate(startDate, locale);
        }
        if (prefsBean != null && "on".equals(prefsBean.getAllergySeverity())) {
            customDescription = customDescription + " Severity:" + (severityDescription != null ? severityDescription : "");
        }
        return customDescription;
    }

    public String getCmd() {
        return cmd;
    }

    @GetOrPostMapping("/encounter/displayAllergy")
    @RequiresSignIn("checks _eChart for the patient; a box that needs a right the user lacks stays empty")
    @Outcome(view = "/WEB-INF/jsp/encounter/LeftNavBarDisplay.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/encounter/LeftNavBarError.jsp", onFailure = true)
    public String displayAllergy(HttpServletRequest request, HttpServletResponse response, PageMessages messages)
            throws IOException, ServletException {
        return execute(request, response, messages);
    }
}
