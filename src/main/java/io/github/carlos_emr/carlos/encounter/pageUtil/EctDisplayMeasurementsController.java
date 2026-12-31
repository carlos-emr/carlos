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

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBean;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.dao.FlowsheetDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Admission;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroupStyle;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler;
import io.github.carlos_emr.carlos.dxresearch.bean.dxResearchBeanHandler;
import io.github.carlos_emr.carlos.util.DateUtils;
import io.github.carlos_emr.carlos.util.StringUtils;
import org.owasp.encoder.Encode;
import io.github.carlos_emr.carlos.utility.SafeEncode;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Vector;

@PageController
public class EctDisplayMeasurementsController extends EctDisplayController {
    private static final String cmd = "measurements";
    private final transient FlowsheetDao flowsheetDao;
    private static final Logger logger = MiscUtils.getLogger();
    private final AdmissionDao admissionDao;
    private final MeasurementGroupStyleDao measurementGroupStyleDao;
    private final MeasurementDao measurementDao;

    public EctDisplayMeasurementsController(SecurityInfoManager securityInfoManager,
            FlowsheetDao flowsheetDao,
            AdmissionDao admissionDao,
            MeasurementGroupStyleDao measurementGroupStyleDao,
            MeasurementDao measurementDao,
            OscarAppointmentDao oscarAppointmentDao) {
        super(securityInfoManager, oscarAppointmentDao);
        this.flowsheetDao = flowsheetDao;
        this.admissionDao = admissionDao;
        this.measurementGroupStyleDao = measurementGroupStyleDao;
        this.measurementDao = measurementDao;
    }

    public boolean getInfo(EctSessionBean bean, HttpServletRequest request, PageMessages messages,
            NavBarDisplayDAO Dao) {

        LoggedInInfo loggedInInfo = getLoggedInInfo(request);
        String patient = OscarRoleObjectPrivilege.canonicalizePositiveDemographicNo(bean.demographicNo);

        if (patient == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_measurement", "r", patient)) {
            return true; //Messurement link won't show up on new CME screen.
        } else {

            String menuId = "3"; //div id for popup menu

            //set text for lefthand module title
            Dao.setLeftHeading(messages.text("encounter.Index.measurements"));

            //set link for lefthand module title
            String winName = "measurements" + bean.demographicNo;
            Dao.setLeftPopup(600, 1000, winName, request.getContextPath() + "/encounter/oscarMeasurements/SetupHistoryIndex?demographicNo=" + bean.demographicNo);

            //we're going to display a pop up menu of measurement groups
            Dao.setRightHeadingID(menuId);
            Dao.setMenuHeader(messages.text("encounter.LeftNavBar.InputGrps"));
            Dao.setMenuCallback("measurementLoaded");
            Dao.setRightURL("return !showMenu('" + menuId + "', event);");

            // The configuration owns the universal list. Keep request-specific edits local.
            MeasurementTemplateFlowSheetConfig config = MeasurementTemplateFlowSheetConfig.getInstance();
            List<String> flowsheets = new ArrayList<>(config.getUniveralFlowsheets());

            if (!CarlosProperties.getInstance().getBooleanProperty("new_flowsheet_enabled", "true")) {
                flowsheets.remove("diab3");
            }

            long hash;
            // Health Tracker: a single nav entry for the "tracker" flowsheet, which is
            // deliberately not registered as universal or dx-triggered so it never shows
            // up in the flowsheet loops below. It is added FIRST so it heads the module,
            // as in OSCAR 19: flowsheet items carry no date, and the stable DATESORT_ASC
            // sort at the end keeps undated items at the top in insertion order.
            // Shown unless the health_tracker property is turned off.
            // getBooleanProperty's second argument is the value to MATCH, not a default:
            // "true" means "the property is set to an active value", so an absent property
            // leaves the tracker off. Passing "false" would invert the switch.
            if (CarlosProperties.getInstance().getBooleanProperty("health_tracker", "true")
                    && canReadFlowsheet(loggedInInfo, "tracker", patient)) {
                NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
                String dispname = messages.text("encounter.LeftNavBar.Tracker");

                // EctDisplayController checked this chart's visit. Opening another visit for the
                // same patient must leave this tracker window and its unsaved values alone.
                int appointmentNo = bean.appointmentNo == null ? 0 : Integer.parseInt(bean.appointmentNo);
                winName = "viewTracker" + patient + "_" + appointmentNo;
                String url = "popupPage(700,1000,'" + winName + "','" + request.getContextPath()
                        + "/encounter/oscarMeasurements/ViewHealthTracker?demographic_no="
                        + Encode.forUriComponent(patient) + "&template=tracker&appointmentNo=" + appointmentNo
                        + "');return false;";
                item.setLinkTitle(dispname);
                dispname = StringUtils.maxLenString(dispname, MAX_LEN_TITLE, CROP_LEN_TITLE, ELLIPSES);
                item.setTitle(SafeEncode.forHtmlContent(dispname));
                item.setURL(url);
                Dao.addItem(item);
            }

            dxResearchBeanHandler dxRes = new dxResearchBeanHandler(bean.demographicNo);
            Vector dxCodes = dxRes.getActiveCodeListWithCodingSystem();
            flowsheets.addAll(config.getFlowsheetsFromDxCodes(dxCodes));
            List<String> programs = new ArrayList<>();
            for (Admission admission : admissionDao.getCurrentAdmissions(Integer.parseInt(bean.demographicNo))) {
                programs.add(String.valueOf(admission.getProgramId()));
            }
            flowsheets.addAll(config.getFlowsheetsFromPrograms(programs));

            // Preserve the order of universal, diagnosis and program links, including duplicates.
            flowsheets.removeIf(name -> !canReadFlowsheet(loggedInInfo, name, patient));
            flowsheets.removeAll(flowsheetDao.findDisabledNames(flowsheets));
            for (String flowsheetName : flowsheets) {
                Dao.addItem(flowsheetItem(bean, request, flowsheetName, config.getDisplayName(flowsheetName)));
            }

            // After them the flowsheets made for this patient or this provider only. The configuration leaves out
            // those that are switched off and the one that already opens under a link above.
            for (MeasurementFlowSheet scoped : config.getScopedFlowsheets(loggedInInfo.getLoggedInProviderNo(),
                    Integer.valueOf(bean.demographicNo), new HashSet<>(flowsheets))) {
                if (scoped.isTriggeredBy(dxCodes) && canReadFlowsheet(loggedInInfo, scoped.getName(), patient)) {
                    Dao.addItem(flowsheetItem(bean, request, scoped.getName(), scoped.getDisplayName()));
                }
            }

            List<MeasurementGroupStyle> groups = measurementGroupStyleDao.findAll();
            //now we grab measurement groups for popup menu
            for (int j = 0; j < groups.size(); j++) {

                MeasurementGroupStyle group = groups.get(j);
                winName = group.getGroupName() + bean.demographicNo;
                hash = NavBarDisplayDAO.popupWindowHash(winName);
                Dao.addPopUpMenu(500, 1000, String.valueOf(hash), request.getContextPath() + "/encounter/oscarMeasurements/SetupMeasurements?demographicNo=" + bean.demographicNo + "&groupName=" + group.getGroupName());
                Dao.addPopUpText(group.getGroupName());
            }

            //if there are none, we tell user
            if (groups.isEmpty()) {
                // Use addPopUpUrl("") so this no-op entry renders as an empty onclick (not popupPage(0,0,'',''))
                Dao.addPopUpUrl("");
                Dao.addPopUpText("None");
            }

            //finally we add specific measurements to module item list
            Integer demo = Integer.valueOf(bean.getDemographicNo());
            EctMeasurementsDataBeanHandler hd = new EctMeasurementsDataBeanHandler(demo);
            EctMeasurementsDataBean data;
            Vector measureTypes = (Vector) hd.getMeasurementsDataVector();
            Map<String, Measurement> latestByType = measureTypes.isEmpty()
                    ? Collections.emptyMap()
                    : measurementDao.findLatestByDemographicId(demo);

            for (int idx = 0; idx < measureTypes.size(); ++idx) {
                data = (EctMeasurementsDataBean) measureTypes.get(idx);
                String title = data.getTypeDisplayName();
                String type = data.getType();

                winName = type + bean.demographicNo;
                hash = NavBarDisplayDAO.popupWindowHash(winName);

                Measurement latest = latestByType.get(type);
                if (latest != null) {
                    NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
                    Date date = latest.getDateObserved();
                    if (date == null) {
                        date = latest.getCreateDate();
                    }
                    String dataField = latest.getDataField();

                    String formattedDate = DateUtils.formatDate(date, request.getLocale());
                    item.setLinkTitle(title + " " + dataField + " " + formattedDate);
                    String preview = preview(dataField);
                    // Sized against the preview shown, not the stored value: a long text value
                    // (an OCR'd ECG report) must not crop the type's name away.
                    title = padd(title, preview);
                    String tmp = "<span class=\"measureCol1\">" + SafeEncode.forHtmlContent(title) + "</span>";
                    item.setValue(preview);
                    item.setTitle(tmp);
                    item.setDate(date);
                    item.setURL("popupPage(300,800,'" + hash + "','" + request.getContextPath() + "/encounter/oscarMeasurements/SetupDisplayHistory?type=" + type + "&demographicNo=" + bean.demographicNo + "'); return false;");
                    Dao.addItem(item);
                }

            }
            Dao.sortItems(NavBarDisplayDAO.DATESORT_ASC);
            return true;
        }
    }

    public String getCmd() {
        return cmd;
    }

    /** Longest value the Measurements box shows whole; a longer one is cut to {@link #PREVIEW_CROP_LEN}. */
    static final int PREVIEW_MAX_LEN = 12;
    static final int PREVIEW_CROP_LEN = 10;

    /**
     * The value as the Measurements box previews it: line breaks and runs of spaces become one
     * space, and a value longer than {@link #PREVIEW_MAX_LEN} is cut with an ellipsis. The full
     * value stays in the row's tooltip and the type's history. The page encodes it for HTML.
     *
     * @param dataField the stored value; may be null
     * @return the plain-text preview, never null
     */
    static String preview(String dataField) {
        String flat = dataField == null ? "" : dataField.trim().replaceAll("\\s+", " ");
        return StringUtils.maxLenString(flat, PREVIEW_MAX_LEN, PREVIEW_CROP_LEN, ELLIPSES);
    }

    /**
     * truncate string to specified length so that measurements are always displayed
     * in a column
     */
    public String padd(String str, String data) {
        String tmp;
        int overflow = str.length() + data.length() - MAX_LEN_TITLE;
        //if we are over limit, truncate
        if (overflow > 0) {
            int maxsize = (str.length() - overflow) > 0 ? str.length() - overflow : 1;
            int minsize = maxsize > 3 ? maxsize - 3 : 0;
            String ellipses = new String();
            ellipses = org.apache.commons.lang3.StringUtils.rightPad(ellipses, maxsize - minsize, '.');
            tmp = StringUtils.maxLenString(str, maxsize, minsize, ellipses);
        } else tmp = str;

        return tmp;
    }

    private static NavBarDisplayDAO.Item flowsheetItem(EctSessionBean bean, HttpServletRequest request,
                                                       String flowsheetName, String title) {
        NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
        long hash = NavBarDisplayDAO.popupWindowHash(flowsheetName + bean.demographicNo);
        item.setLinkTitle(title);
        item.setTitle(SafeEncode.forHtmlContent(
                StringUtils.maxLenString(title, MAX_LEN_TITLE, CROP_LEN_TITLE, ELLIPSES)));
        item.setURL("popupPage(700,1000,'" + hash + "','" + request.getContextPath()
                + "/encounter/oscarMeasurements/ViewTemplateFlowSheet?demographic_no="
                + Encode.forUriComponent(bean.demographicNo) + "&template="
                + Encode.forUriComponent(flowsheetName) + "');return false;");
        return item;
    }

    private boolean canReadFlowsheet(LoggedInInfo loggedInInfo, String flowsheetName, String patient) {
        return OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                securityInfoManager, loggedInInfo, "_measurement",
                "_flowsheet." + flowsheetName, SecurityInfoManager.READ, patient);
    }

    @GetOrPostMapping("/encounter/displayMeasurements")
    @RequiresSignIn("checks _eChart for the patient; a box that needs a right the user lacks stays empty")
    @Outcome(view = "/WEB-INF/jsp/encounter/LeftNavBarDisplay.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/encounter/LeftNavBarError.jsp", onFailure = true)
    public String displayMeasurements(HttpServletRequest request, HttpServletResponse response, PageMessages messages)
            throws IOException, ServletException {
        return execute(request, response, messages);
    }
}
