/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean;
import io.github.carlos_emr.carlos.carlosrx.RxPageResolver;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsTemporalReadService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Locale;

@PageController
public class EctDisplayRxController extends EctDisplayController {
    private static final String cmd = "Rx";
    private final transient CdsTemporalReadService medicationDates;

    EctDisplayRxController(CdsTemporalReadService medicationDates, SecurityInfoManager securityInfoManager,
            OscarAppointmentDao oscarAppointmentDao) {
        super(securityInfoManager, oscarAppointmentDao);
        this.medicationDates = medicationDates;
    }

    public boolean getInfo(EctSessionBean bean, HttpServletRequest request, PageMessages messages,
            NavBarDisplayDAO Dao) {

        LoggedInInfo loggedInInfo = getLoggedInInfo(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_rx", "r", null)) {
            return true; //Prescription link won't show up on new CME screen.
        } else {

            //set lefthand module heading and link
            String winName = "Rx" + bean.demographicNo;
            String rxPath = request.getContextPath() + RxPageResolver.prescribe(loggedInInfo) + "?providerNo=" + bean.providerNo + "&demographicNo=" + bean.demographicNo;
            String chartContext = io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.token(request);
            if (chartContext != null) rxPath += "&chartContext=" + SafeEncode.forUriComponent(chartContext);
            Dao.setLeftHeading(messages.text("encounter.NavBar.Medications"));
            Dao.setLeftPopup(580, 1027, winName, rxPath);

            //set righthand link to same as left so we have visual consistency with other modules
            Dao.setRightPopup(580, 1027, winName, rxPath);
            Dao.setRightHeadingID(cmd);  //no menu so set div id to unique id for this action

            RxPrescriptionData prescriptData = new RxPrescriptionData();
            Prescription[] arr = prescriptData.getUniquePrescriptionsByPatient(Integer.parseInt(bean.demographicNo));

            ArrayList<Prescription> uniqueDrugs = new ArrayList<Prescription>();
            for (Prescription p : arr) uniqueDrugs.add(p);

            CppPreferencesUIBean prefsBean = new CppPreferencesUIBean(loggedInInfo.getLoggedInProviderNo());
            prefsBean.loadValues();

            // Stable partition: active prescriptions first, preserving relative order.
            ChartMedications.stablePartitionActiveFirst(uniqueDrugs);

            long now = System.currentTimeMillis();
            long month = 1000L * 60L * 60L * 24L * 30L;
            for (Prescription drug : uniqueDrugs) {
                if (drug.isArchived())
                    continue;
                if (drug.isHideCpp()) {
                    continue;
                }

                NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();

                if (prefsBean != null && "on".equals(prefsBean.getEnable())) {
                    Locale locale = request.getLocale();

                    String descr = "";

                    if (!StringUtils.isNullOrEmpty(drug.getCustomName())) {
                        descr = drug.getCustomName();
                    } else {
                        descr = drug.getBrandName();
                    }

                    descr += ChartMedications.preferenceDates(medicationDates, drug, locale, prefsBean);
                    String tmp = "";
                    if (drug.getFullOutLine() != null)
                        tmp = drug.getFullOutLine().replaceAll(";", " ");
                    if (drug.getCdsCurrentness() == null) tmp = stripQtyRepeats(tmp);

                    item.setTitle(titleSpan(getClassColour(drug, now, month), descr));
                    item.setLinkTitle(tmp);

                } else {
                    String tmp = "";
                    if (drug.getFullOutLine() != null)
                        tmp = drug.getFullOutLine().replaceAll(";", " ");
                    if (drug.getCdsCurrentness() == null) tmp = stripQtyRepeats(tmp);

                    String strTitle = StringUtils.maxLenString(tmp, MAX_LEN_TITLE, CROP_LEN_TITLE, ELLIPSES);
                    item.setTitle(titleSpan(getClassColour(drug, now, month), strTitle));
                    item.setLinkTitle(tmp);
                }

                item.setURL("return false;");
                Dao.addItem(item);
            }

            return true;
        }
    }

    /**
     * Builds a navbar item title: the colour span is markup, the stored drug text inside it is not.
     *
     * <p>LeftNavBarDisplay.jsp prints titles as built, so the drug name and outline (stored raw,
     * #3952) are HTML-encoded here; the link title is passed raw because the JSP encodes it for its
     * attribute, and encoding it here as well showed {@code CHILDREN&#39;S} in the tooltip.
     *
     * @param classColour the span's class attribute from {@link #getClassColour}
     * @param storedText the drug text as stored, already cropped for display
     * @return the title markup with {@code storedText} encoded
     */
    static String titleSpan(String classColour, String storedText) {
        return "<span " + classColour + ">" + SafeEncode.forHtmlContent(storedText) + "</span>";
    }

    static String stripQtyRepeats(String text) {
        return io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter.stripSummaryFooter(text);
    }

    String getClassColour(Prescription drug, long referenceTime, long durationToSoon) {
        StringBuilder sb = new StringBuilder("class=\"");

        if (!drug.isLongTerm() && (drug.isCurrent() && drug.getEndDate() != null && (drug.getEndDate().getTime() - referenceTime <= durationToSoon))) {
            sb.append("expireInReference ");
        }

        if (ChartMedications.isActiveDrug(drug)) {
            sb.append("currentDrug ");
        }

        if (drug.isArchived()) {
            sb.append("archivedDrug ");
        }

        if (!drug.isLongTerm() && !drug.isCurrent()) {
            sb.append("expiredDrug ");
        }

        if (drug.isLongTerm()) {
            sb.append("longTermMed ");
        }

        if (drug.isDiscontinued()) {
            sb.append("discontinued ");
        }

        if (drug.getOutsideProviderName() != null && !drug.getOutsideProviderName().equals("")) {
            sb = new StringBuilder("class=\"");
            sb.append("external ");
        }

        String retval = sb.toString();

        if (retval.equals("class=\"")) {
            return "";
        }

        return retval + "\"";

    }

    public String getCmd() {
        return cmd;
    }

    @GetOrPostMapping("/encounter/displayRx")
    @RequiresSignIn("checks _eChart for the patient; a box that needs a right the user lacks stays empty")
    @Outcome(view = "/WEB-INF/jsp/encounter/LeftNavBarDisplay.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/encounter/LeftNavBarError.jsp", onFailure = true)
    public String displayRx(HttpServletRequest request, HttpServletResponse response, PageMessages messages)
            throws IOException, ServletException {
        return execute(request, response, messages);
    }
}
