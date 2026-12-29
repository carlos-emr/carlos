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
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.ObjectProvider;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.*;

@PageController
public class EctDisplayLabController extends EctDisplayController {
    private static final Logger logger = MiscUtils.getLogger();
    private static final String cmd = "labs";
    private final OscarLogDao oscarLogDao;
    private final ObjectProvider<OlisConfigDao> configDao;

    public EctDisplayLabController(OscarLogDao oscarLogDao, ObjectProvider<OlisConfigDao> configDao,
            SecurityInfoManager securityInfoManager, OscarAppointmentDao oscarAppointmentDao) {
        super(securityInfoManager, oscarAppointmentDao);
        this.oscarLogDao = oscarLogDao;
        this.configDao = configDao;
    }

    public boolean getInfo(EctSessionBean bean, HttpServletRequest request, PageMessages messages,
            NavBarDisplayDAO Dao) {
        LoggedInInfo loggedInInfo = getLoggedInInfo(request);

        logger.debug("EctDisplayLabAction2");

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "r", null)) {
            return true; // Lab result link won't show up on new CME screen.
        } else {

            CommonLabResultData comLab = new CommonLabResultData();
            ArrayList<LabResultData> labs = comLab.populateLabResultsData(loggedInInfo, "", bean.demographicNo, "", "", "", "U");
            logger.debug("local labs found : " + labs.size());

            // set text for lefthand module title
            Dao.setLeftHeading(messages.text("encounter.LeftNavBar.Labs"));

            // set link for lefthand module title
            String winName = "Labs" + bean.demographicNo;
            Dao.setLeftPopup(800, 1100, winName, request.getContextPath() + "/lab/ViewDemographicLab?demographicNo=" + bean.demographicNo);

            // we're going to display popup menu of 2 selections - row display and grid display
            String menuId = "2";
            Dao.setRightHeadingID(menuId);
            Dao.setRightURL("return !showMenu('" + menuId + "', event);");
            Dao.setMenuHeader(messages.text("encounter.LeftNavBar.LabMenuHeading"));

            winName = "AllLabs" + bean.demographicNo;

            Dao.addPopUpMenu(950, 1000, winName, request.getContextPath() + "/lab/ViewCumulativeLabValues3?demographic_no=" + bean.demographicNo);
            Dao.addPopUpText(messages.text("encounter.LeftNavBar.LabMenuItem1"));
            Dao.addPopUpMenu(700, 1000, winName, request.getContextPath() + "/lab/ViewCumulativeLabValues?demographic_no=" + bean.demographicNo);
            Dao.addPopUpText(messages.text("encounter.LeftNavBar.LabMenuItem2"));

            if (new io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability().isAvailable()
                    && isOlisConfiguredAndEnabled()) {
                String olisWinName = "OlisSearch" + SafeEncode.forUriComponent(bean.demographicNo);
                Dao.addPopUpMenu(800, 1100, olisWinName,
                        request.getContextPath() + "/olis/search?demographicNo="
                                + SafeEncode.forUriComponent(bean.demographicNo));
                Dao.addPopUpText(messages.text("olis.encounter.menuSearch"));
            }

            // now we add individual module items
            LabResultData result;
            String labDisplayName, label;
            String url;
            // String bgcolour = "FFFFCC";
            StringBuilder func;
            int hash;

            // Comment out this code and instead using the correct method to
            // get latest lab versions, which is the getLatestLabVersions() function below.
            // LinkedHashMap<String,LabResultData> accessionMap = new LinkedHashMap<String,LabResultData>();
            // for (int i = 0; i < labs.size(); i++) {
            // 	result = labs.get(i);
            // 	if (result.accessionNumber == null || result.accessionNumber.equals("")) {
            // 		accessionMap.put("noAccessionNum" + i + result.labType, result);
            // 	} else {
            // 		if (!accessionMap.containsKey(result.accessionNumber + result.labType)) accessionMap.put(result.accessionNumber + result.labType, result);
            // 	}
            // }
            // labs = new ArrayList<LabResultData>(accessionMap.values());

            //First, getting the latest versions of the lab results and then sorting them ensures
            //that they will be displayed in the correct date order in the encounter window.
            labs = getLatestLabVersions(labs);
            Collections.sort(labs);

            List<String> segmentIds = new ArrayList<>(labs.size());
            for (LabResultData lab : labs) {
                if (lab != null && lab.segmentID != null) {
                    segmentIds.add(lab.segmentID);
                }
            }
            java.util.Set<String> readSegmentIds = segmentIds.isEmpty()
                    ? Collections.emptySet()
                    : oscarLogDao.findReadContentIds(getProviderNo(request), "lab", segmentIds);

            var serviceDates = LabServiceDateCache.forDisplay(labs, lab -> getServiceDate(loggedInInfo, lab));
            for (int j = 0; j < labs.size(); j++) {
                result = labs.get(j);
                Date date = serviceDates.apply(result);
                String formattedDate = "";
                func = new StringBuilder("popupPage(700,960,'");
                label = result.isAttachmentUnavailable()
                        ? messages.text("oscarMDS.index.msgReportUnavailable") : result.getLabel();

                if (result.isMDS()) {
                    if (label == null || label.equals("")) labDisplayName = result.getDiscipline();
                    else labDisplayName = label;
                    url = request.getContextPath() + "/oscarMDS/ViewSegmentDisplay?demographicId=" + bean.demographicNo + "&providerNo=" + bean.providerNo + "&segmentID=" + result.segmentID + "&multiID=" + result.multiLabId + "&status=" + result.getReportStatus();
                } else if (result.isCML()) {
                    if (label == null || label.equals("")) labDisplayName = result.getDiscipline();
                    else labDisplayName = label;
                    url = request.getContextPath() + "/lab/CA/ON/ViewCMLDisplay?demographicId=" + bean.demographicNo + "&providerNo=" + bean.providerNo + "&segmentID=" + result.segmentID + "&multiID=" + result.multiLabId;
                } else if (result.isHL7TEXT()) {
                    if (label == null || label.equals("")) {
                        labDisplayName = result.getDiscipline();
                    } else {
                        labDisplayName = label;
                    }
                    url = request.getContextPath() + "/lab/CA/ALL/ViewLabDisplay?demographicId=" + bean.demographicNo + "&providerNo=" + bean.providerNo + "&segmentID=" + result.segmentID + "&multiID=" + result.multiLabId;
                } else {
                    if (label == null || label.equals("")) {
                        labDisplayName = result.getDiscipline();
                    } else {
                        labDisplayName = label;
                    }
                    url = request.getContextPath() + "/lab/CA/BC/ViewLabDisplay?demographicId=" + bean.demographicNo + "&segmentID=" + result.segmentID + "&providerNo=" + bean.providerNo + "&multiID=" + result.multiLabId;
                }
                String labRead = "";
                if (readSegmentIds == null || !readSegmentIds.contains(result.segmentID)) {
                    labRead = "*";
                }

                NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();

                item.setLinkTitle(labDisplayName + " " + formattedDate);
                labDisplayName = StringUtils.maxLenString(labDisplayName, MAX_LEN_TITLE, CROP_LEN_TITLE, ELLIPSES); // +" "+formattedDate;
                if (labDisplayName == null) {
                    labDisplayName = "";
                }
                hash = winName.hashCode();
                hash = hash < 0 ? hash * -1 : hash;
                func.append(hash + "','" + url + "'); return false;");

                // The navbar prints titles as HTML; the discipline and label come from the lab message (#7107).
                item.setTitle(labRead + SafeEncode.forHtmlContent(labDisplayName) + labRead);
                item.setURL(func.toString());
                item.setDate(date);
                if (result.isAbnormal()) {
                    item.setColour("red");
                }


                // item.setBgColour(bgcolour);
                Dao.addItem(item);
            }

            return true;
        }
    }

    private ArrayList<LabResultData> getLatestLabVersions(ArrayList<LabResultData> labs) {
        return CommonLabResultData.latestVisibleVersions(labs);
    }

    public Date getServiceDate(LoggedInInfo loggedInInfo, LabResultData labData) {
        if (labData == null) {
            return null;
        }
        Date resultDate = resolveCachedServiceDate(loggedInInfo, labData);
        if (resultDate != null) {
            return resultDate;
        }
        return labData.getDateObj();
    }

    private Date resolveCachedServiceDate(LoggedInInfo loggedInInfo, LabResultData labData) {
        if (!LabResultData.HL7TEXT.equals(labData.labType)) {
            return null;
        }
        LabServiceDateCache serviceDateCache = LabServiceDateCache.resolve();
        if (serviceDateCache == null) {
            return new ServiceDateLoader(labData).determineResultDate(loggedInInfo);
        }
        return serviceDateCache.getOrLoad(labData.getSegmentID(),
                mapping -> new ServiceDateLoader(labData, mapping).determineResultDate(loggedInInfo));
    }

    public String getCmd() {
        return cmd;
    }

    /**
     * Attempts to determine service date for any given lab.
     */
    public static class ServiceDateLoader {

        private final LabResultData labData;
        private final Factory.MappingSnapshot mapping;

        public ServiceDateLoader(LabResultData labData) {
            this(labData, null);
        }

        private ServiceDateLoader(LabResultData labData, Factory.MappingSnapshot mapping) {
            this.labData = labData;
            this.mapping = mapping;
        }

        /**
         * Attempts to determine service date for the aggregated
         * lab.
         *
         * @return Returns the service date or null if date can
         * not be determined
         */
        public Date determineResultDate(LoggedInInfo loggedInInfo) {
            return LabServiceDateCache.parseServiceDate(getServiceDate(loggedInInfo));
        }

        private String getServiceDate(LoggedInInfo loggedInInfo) {
            String segmentId = labData.getSegmentID();
            MessageHandler handler = null;

            try {
                handler = getLocalHandler(segmentId);
            } catch (Exception e) {
                logger.error("Unable to get handler for " + labData, e);
            }

            if (handler == null) {
                return null;
            }

            String serviceDate = handler.getServiceDate();
            return serviceDate;
        }

        public MessageHandler getLocalHandler(String segmentId) {
            // Numeric report IDs overlap between source tables. Only HL7 IDs belong to this factory.
            if (!LabResultData.HL7TEXT.equals(labData.labType)) return null;
            return mapping == null ? Factory.getHandler(segmentId) : mapping.getHandler(segmentId);
        }
    }

    private boolean isOlisConfiguredAndEnabled() {
        try {
            io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao configDao = this.configDao.getObject();
            return configDao.findSingleton()
                    .map(io.github.carlos_emr.carlos.integration.olis.model.OlisConfig::isEnabled)
                    .orElse(false);
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    @GetOrPostMapping("/encounter/displayLabs")
    @RequiresSignIn("checks _eChart for the patient; a box that needs a right the user lacks stays empty")
    @Outcome(view = "/WEB-INF/jsp/encounter/LeftNavBarDisplay.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/encounter/LeftNavBarError.jsp", onFailure = true)
    public String displayLabs(HttpServletRequest request, HttpServletResponse response, PageMessages messages)
            throws IOException, ServletException {
        return execute(request, response, messages);
    }
}
