/**
 * Copyright (c) 2008-2012 Indivica Inc.
 * <p>
 * This software is made available under the terms of the
 * GNU General Public License, Version 2, 1991 (GPLv2).
 * License details are available via "indivica.ca/gplv2"
 * and "gnu.org/licenses/gpl-2.0.html".
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.encounter.pageUtil;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.util.DateUtils;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;

import jakarta.servlet.http.HttpServletRequest;
import java.text.DateFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;

public class EctDisplayHRM2Action extends EctDisplayAction {

    private static Logger logger = MiscUtils.getLogger();
    private static final String cmd = "HRM";
    private final transient OscarLogDao oscarLogDao;

    /**
     * Constructs an {@code EctDisplayHRM2Action} resolving collaborators via {@link SpringUtils}.
     */
    public EctDisplayHRM2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(OscarLogDao.class));
    }

    /**
     * Constructs an {@code EctDisplayHRM2Action} with explicit collaborator dependencies.
     *
     * @param securityInfoManager SecurityInfoManager for patient and privilege checks
     * @param oscarLogDao OscarLogDao for audit log lookups
     */
    public EctDisplayHRM2Action(SecurityInfoManager securityInfoManager,
            OscarLogDao oscarLogDao) {
        super(securityInfoManager);
        this.oscarLogDao = oscarLogDao;
    }

    public boolean getInfo(EctSessionBean bean, HttpServletRequest request, NavBarDisplayDAO Dao) {
        LoggedInInfo loggedInInfo = getLoggedInInfo(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)) {
            return true; //Prevention link won't show up on new CME screen.
        } else {

            String winName = "docs" + bean.demographicNo;
            Dao.setLeftPopup(500, 1115, winName, request.getContextPath() + "/hospitalReportManager/ViewDocList?demographic_no=" + bean.demographicNo);
            Dao.setLeftHeading(getText("encounter.Index.msgHRMDocuments"));

            Dao.setRightHeadingID(cmd); //no menu so set div id to unique id for this action

            String dbFormat = "yyyy-MM-dd";
            String serviceDateStr = "";
            String key;
            int hash;
            String BGCOLOUR = request.getParameter("hC");
            String url;
            Date date;

            ArrayList<HashMap<String, ? extends Object>> allHRMDocuments = HRMUtil.listHRMDocuments(loggedInInfo, "report_date", false, bean.demographicNo, true);
            String chartPatientParameter = bean.demographicNo != null && bean.demographicNo.matches("\\d+")
                    ? "&demographicNo=" + bean.demographicNo : "";
            for (HashMap<String, ? extends Object> hrmDocument : allHRMDocuments) {
                String hrmDocumentId = String.valueOf(hrmDocument.get("id"));
                String displayHRMName = (String) hrmDocument.get("name");

                displayHRMName = StringUtils.maxLenString(displayHRMName, MAX_LEN_TITLE, CROP_LEN_TITLE, ELLIPSES);

                DateFormat formatter = new SimpleDateFormat(dbFormat);
                String dateStr = (String) hrmDocument.get("report_date");
                NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
                try {
                    date = formatter.parse(dateStr);
                    serviceDateStr = DateUtils.formatDate(date, request.getLocale());
                } catch (ParseException ex) {
                    logger.debug("EctDisplayHRM2Action: Error creating date " + ex.getMessage());
                    serviceDateStr = "Error";
                    date = null;
                }

                String user = getProviderNo(request);
                item.setDate(date);
                hash = Math.abs(winName.hashCode());

                String versionsParameter = earlierVersionsParameter(hrmDocument.get("duplicateLabIds"));
                // The chart's patient, so a report linked to more than one patient acts for this one (#5060).
                // 900 wide: the report page needs about 870 px, so 800 scrolled sideways (#3711).
                url = "popupPage(700,900,'" + hash + "', '" + request.getContextPath() + "/hospitalReportManager/Display?id=" + hrmDocumentId
                        + "&segmentID=" + hrmDocumentId + chartPatientParameter + versionsParameter + "');";

                String labRead = "";
                if (!oscarLogDao.hasRead(user, "hrm", hrmDocumentId)) {
                    labRead = "*";
                }


                item.setLinkTitle(displayHRMName + serviceDateStr);
                // The navbar prints titles as HTML; the report name comes from the outside sender (#7107).
                item.setTitle(labRead + SafeEncode.forHtmlContent(displayHRMName) + labRead);
                key = StringUtils.maxLenString((String) hrmDocument.get("report_type"), MAX_LEN_KEY, CROP_LEN_KEY, ELLIPSES) + "(" + serviceDateStr + ")";

                Dao.addAutoCompleteItem(key, url, BGCOLOUR);
                url += "return false;";
                item.setURL(url);
                Dao.addItem(item);
            }

            Dao.sortItems(NavBarDisplayDAO.DATESORT_ASC);

            return true;
        }
    }

    /**
     * The earlier versions of a report, so the viewer lists its history as it did in OSCAR 19 and as
     * the Inbox's link does. HRMUtil joins their numeric ids with commas; the viewer checks each
     * against the displayed report before showing it.
     *
     * @param earlierVersions the report's {@code duplicateLabIds} entry from HRMUtil
     * @return the URL parameter, or an empty string when there is no well-formed id list
     */
    public static String earlierVersionsParameter(Object earlierVersions) {
        // Possessive quantifiers: a long id list is matched without backtracking.
        if (earlierVersions instanceof String ids && ids.matches("\\d++(?:,\\d++)*+")) {
            return "&duplicateLabIds=" + ids;
        }
        return "";
    }

    @Override
    public String getCmd() {
        return cmd;
    }

}
