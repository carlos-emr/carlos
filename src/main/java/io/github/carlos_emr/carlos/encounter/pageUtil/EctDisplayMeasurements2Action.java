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

import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBean;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import org.apache.logging.log4j.Logger;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.dao.FlowsheetDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao;
import io.github.carlos_emr.carlos.commn.model.Admission;
import io.github.carlos_emr.carlos.commn.model.Flowsheet;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroupStyle;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler;
import io.github.carlos_emr.carlos.dxresearch.bean.dxResearchBeanHandler;
import io.github.carlos_emr.carlos.util.DateUtils;
import io.github.carlos_emr.carlos.util.StringUtils;
import org.owasp.encoder.Encode;
import io.github.carlos_emr.carlos.utility.SafeEncode;

import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Vector;

public class EctDisplayMeasurements2Action extends EctDisplayAction {
    private static final String cmd = "measurements";
    private static final Comparator<Measurement> MEASUREMENT_RECENCY =
            Comparator.comparing(Measurement::getDateObserved, Comparator.nullsFirst(Comparator.naturalOrder()))
                    .thenComparing(Measurement::getCreateDate, Comparator.nullsFirst(Comparator.naturalOrder()))
                    .thenComparing(Measurement::getId, Comparator.nullsFirst(Comparator.naturalOrder()));
    final transient FlowsheetDao flowsheetDao;
    Logger logger = MiscUtils.getLogger();

    /**
     * Constructs an {@code EctDisplayMeasurements2Action} resolving collaborators via {@link SpringUtils}.
     */
    public EctDisplayMeasurements2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(FlowsheetDao.class));
    }

    /**
     * Constructs an {@code EctDisplayMeasurements2Action} with explicit collaborator dependencies.
     *
     * @param securityInfoManager SecurityInfoManager for patient and privilege checks
     * @param flowsheetDao FlowsheetDao for flowsheet configuration lookups
     */
    public EctDisplayMeasurements2Action(SecurityInfoManager securityInfoManager,
            FlowsheetDao flowsheetDao) {
        super(securityInfoManager);
        this.flowsheetDao = flowsheetDao;
    }

    public boolean getInfo(EctSessionBean bean, HttpServletRequest request, NavBarDisplayDAO Dao) {

        LoggedInInfo loggedInInfo = getLoggedInInfo(request);
        String patient = OscarRoleObjectPrivilege.canonicalizePositiveDemographicNo(bean.demographicNo);

        if (patient == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_measurement", "r", null)) {
            return true; //Messurement link won't show up on new CME screen.
        } else {

            String menuId = "3"; //div id for popup menu

            //set text for lefthand module title
            Dao.setLeftHeading(getText("encounter.Index.measurements"));

            //set link for lefthand module title
            String winName = "measurements" + bean.demographicNo;
            Dao.setLeftPopup(600, 1000, winName, request.getContextPath() + "/encounter/oscarMeasurements/SetupHistoryIndex?demographicNo=" + bean.demographicNo);

            String url;

            //we're going to display a pop up menu of measurement groups
            Dao.setRightHeadingID(menuId);
            Dao.setMenuHeader(getText("encounter.LeftNavBar.InputGrps"));
            Dao.setMenuCallback("measurementLoaded");
            Dao.setRightURL("return !showMenu('" + menuId + "', event);");

            ArrayList<String> flowsheets = MeasurementTemplateFlowSheetConfig.getInstance().getUniveralFlowsheets();

            if (!CarlosProperties.getInstance().getBooleanProperty("new_flowsheet_enabled", "true")) {
                flowsheets.remove("diab3");
            }

            int hash;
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
                String dispname = getText("encounter.LeftNavBar.Tracker");

                winName = "viewTracker" + bean.demographicNo;
                // Mask the sign bit rather than Math.abs: hashCode() can return
                // Integer.MIN_VALUE, which survives Math.abs as a negative number.
                hash = winName.hashCode() & Integer.MAX_VALUE;
                url = "popupPage(700,1000,'" + hash + "','" + request.getContextPath()
                        + "/encounter/oscarMeasurements/ViewHealthTracker?demographic_no="
                        + Encode.forUriComponent(bean.demographicNo) + "&template=tracker');return false;";
                item.setLinkTitle(dispname);
                dispname = StringUtils.maxLenString(dispname, MAX_LEN_TITLE, CROP_LEN_TITLE, ELLIPSES);
                item.setTitle(SafeEncode.forHtmlContent(dispname));
                item.setURL(url);
                Dao.addItem(item);
            }

            // Batch-load all flowsheet definitions once instead of N per-flowsheet findByName() queries.
            Map<String, Flowsheet> flowsheetsByName = indexFlowsheets(flowsheetDao.findAll());

            for (int f = 0; f < flowsheets.size(); f++) {
                NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
                String flowsheetName = flowsheets.get(f);
                if (canReadFlowsheet(loggedInInfo, flowsheetName, patient)) {
                    Flowsheet fs = flowsheetsByName.get(normalizeLookupKey(flowsheetName));
                    if (fs != null && !fs.isEnabled()) {
                        continue;
                    }
                    String dispname = MeasurementTemplateFlowSheetConfig.getInstance().getDisplayName(flowsheetName);

                    winName = flowsheetName + bean.demographicNo;
                    hash = Math.abs(winName.hashCode());
                    url = "popupPage(700,1000,'" + hash + "','" + request.getContextPath() + "/encounter/oscarMeasurements/ViewTemplateFlowSheet?demographic_no=" + Encode.forUriComponent(bean.demographicNo) + "&template=" + Encode.forUriComponent(flowsheetName) + "');return false;";
                    item.setLinkTitle(dispname);
                    dispname = StringUtils.maxLenString(dispname, MAX_LEN_TITLE, CROP_LEN_TITLE, ELLIPSES);
                    item.setTitle(SafeEncode.forHtmlContent(dispname));
                    item.setURL(url);
                    Dao.addItem(item);
                }
            }

            //next we add dx triggered flowsheets to the module items
            dxResearchBeanHandler dxRes = new dxResearchBeanHandler(bean.demographicNo);
            Vector dxCodes = dxRes.getActiveCodeListWithCodingSystem();
            flowsheets = MeasurementTemplateFlowSheetConfig.getInstance().getFlowsheetsFromDxCodes(dxCodes);

            //let's figure out which ones to show

            for (int f = 0; f < flowsheets.size(); f++) {
                NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
                String flowsheetName = flowsheets.get(f);
                if (canReadFlowsheet(loggedInInfo, flowsheetName, patient)) {
                    Flowsheet fs = flowsheetsByName.get(normalizeLookupKey(flowsheetName));
                    if (fs != null && !fs.isEnabled()) {
                        continue;
                    }
                    String dispname = MeasurementTemplateFlowSheetConfig.getInstance().getDisplayName(flowsheetName);

                    winName = flowsheetName + bean.demographicNo;
                    hash = Math.abs(winName.hashCode());
                    url = "popupPage(700,1000,'" + hash + "','" + request.getContextPath() + "/encounter/oscarMeasurements/ViewTemplateFlowSheet?demographic_no=" + Encode.forUriComponent(bean.demographicNo) + "&template=" + Encode.forUriComponent(flowsheetName) + "');return false;";
                    item.setLinkTitle(dispname);
                    dispname = StringUtils.maxLenString(dispname, MAX_LEN_TITLE, CROP_LEN_TITLE, ELLIPSES);
                    item.setTitle(SafeEncode.forHtmlContent(dispname));
                    item.setURL(url);
                    Dao.addItem(item);
                }
            }
/*
			FlowSheetUserCreatedDao flowsheetUserCreatedDao = SpringUtils.getBean(FlowSheetUserCreatedDao.class);
			List<FlowSheetUserCreated> customFlowsheets = flowsheetUserCreatedDao.findActiveNoTemplate();
			for(FlowSheetUserCreated cf : customFlowsheets) {
				NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
				String flowsheetName = cf.getName();
				if (securityMgr.hasReadAccess("_flowsheet." + flowsheetName, roleName$)) {
					Flowsheet fs = null;
					if ((fs = flowsheetDao.findByName(flowsheetName)) != null) {
						if (!fs.isEnabled()) {
							continue;
						}
					}
					String dispname = cf.getDisplayName();

					winName = flowsheetName + bean.demographicNo;
					hash = Math.abs(winName.hashCode());
					url = "popupPage(700,1000,'" + hash + "','" + request.getContextPath() + "/encounter/oscarMeasurements/ViewTemplateFlowSheet?demographic_no=" + Encode.forUriComponent(bean.demographicNo) + "&name=" + Encode.forUriComponent(flowsheetName) + "');return false;";
					item.setLinkTitle(dispname);
					dispname = StringUtils.maxLenString(dispname, MAX_LEN_TITLE, CROP_LEN_TITLE, ELLIPSES);
					item.setTitle(SafeEncode.forHtmlContent(dispname));
					item.setURL(url);
					Dao.addItem(item);
				}
			}
*/
            //next we add program based flowsheets
            List<String> programs = new ArrayList<String>();
            AdmissionDao admissionDao = (AdmissionDao) SpringUtils.getBean(AdmissionDao.class);
            List<Admission> admissions = admissionDao.getCurrentAdmissions(Integer.parseInt(bean.demographicNo));
            for (Admission admission : admissions) {
                programs.add(String.valueOf(admission.getProgramId()));
            }
            flowsheets = MeasurementTemplateFlowSheetConfig.getInstance().getFlowsheetsFromPrograms(programs);
            for (int f = 0; f < flowsheets.size(); f++) {
                NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
                String flowsheetName = flowsheets.get(f);
                if (canReadFlowsheet(loggedInInfo, flowsheetName, patient)) {
                    Flowsheet fs = flowsheetsByName.get(normalizeLookupKey(flowsheetName));
                    if (fs != null && !fs.isEnabled()) {
                        continue;
                    }
                    String dispname = MeasurementTemplateFlowSheetConfig.getInstance().getDisplayName(flowsheetName);

                    winName = flowsheetName + bean.demographicNo;
                    hash = Math.abs(winName.hashCode());
                    url = "popupPage(700,1000,'" + hash + "','" + request.getContextPath() + "/encounter/oscarMeasurements/ViewTemplateFlowSheet?demographic_no=" + Encode.forUriComponent(bean.demographicNo) + "&template=" + Encode.forUriComponent(flowsheetName) + "');return false;";
                    item.setLinkTitle(dispname);
                    dispname = StringUtils.maxLenString(dispname, MAX_LEN_TITLE, CROP_LEN_TITLE, ELLIPSES);
                    item.setTitle(SafeEncode.forHtmlContent(dispname));
                    item.setURL(url);
                    Dao.addItem(item);
                }
            }

            MeasurementGroupStyleDao groupDao = SpringUtils.getBean(MeasurementGroupStyleDao.class);
            List<MeasurementGroupStyle> groups = groupDao.findAll();
            //now we grab measurement groups for popup menu
            for (int j = 0; j < groups.size(); j++) {

                MeasurementGroupStyle group = groups.get(j);
                winName = group.getGroupName() + bean.demographicNo;
                hash = Math.abs(winName.hashCode());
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
            MeasurementDao measurementDao = SpringUtils.getBean(MeasurementDao.class);
            Map<String, Measurement> latestByType = measureTypes.isEmpty()
                    ? Collections.emptyMap()
                    : indexLatestMeasurements(measurementDao.findLatestByDemographicId(demo));

            for (int idx = 0; idx < measureTypes.size(); ++idx) {
                data = (EctMeasurementsDataBean) measureTypes.get(idx);
                String title = data.getTypeDisplayName();
                String type = data.getType();

                winName = type + bean.demographicNo;
                hash = Math.abs(winName.hashCode());

                Measurement latest = latestByType.get(normalizeLookupKey(type));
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

    static Map<String, Flowsheet> indexFlowsheets(List<Flowsheet> allFlowsheets) {
        if (allFlowsheets == null || allFlowsheets.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, Flowsheet> flowsheetsByName = new HashMap<>(allFlowsheets.size() * 2);
        for (Flowsheet fs : allFlowsheets) {
            if (fs != null && fs.getName() != null) {
                flowsheetsByName.putIfAbsent(normalizeLookupKey(fs.getName()), fs);
            }
        }
        return flowsheetsByName;
    }

    static Map<String, Measurement> indexLatestMeasurements(Map<String, Measurement> rawLatest) {
        if (rawLatest == null || rawLatest.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, Measurement> indexed = new HashMap<>(rawLatest.size() * 2);
        for (Map.Entry<String, Measurement> entry : rawLatest.entrySet()) {
            String key = normalizeLookupKey(entry.getKey());
            Measurement measurement = entry.getValue();
            if (key != null && measurement != null) {
                indexed.merge(key, measurement, (existing, candidate) ->
                        MEASUREMENT_RECENCY.compare(candidate, existing) > 0 ? candidate : existing);
            }
        }
        return indexed;
    }

    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    static String normalizeLookupKey(String value) {
        if (value == null) {
            return null;
        }
        int end = value.length();
        while (end > 0 && value.charAt(end - 1) == ' ') {
            end--;
        }
        return value.substring(0, end).toLowerCase(Locale.ROOT);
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

    private boolean canReadFlowsheet(LoggedInInfo loggedInInfo, String flowsheetName, String patient) {
        return OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                securityInfoManager, loggedInInfo, "_measurement",
                "_flowsheet." + flowsheetName, SecurityInfoManager.READ, patient);
    }

}
