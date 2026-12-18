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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.regex.Pattern;

import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.DateUtils;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Clean-room Tier B eChart left-navbar module displaying Hospital Report Manager (HRM) documents.
 *
 * @since 2026-12-18
 */
public class EctDisplayHRM2Action extends EctDisplayAction {

    private static final String CMD = "HRM";
    private static final Pattern DIGITS_ONLY = Pattern.compile("^\\d+$");
    private static final Pattern EARLIER_VERSIONS_PATTERN = Pattern.compile("^\\d++(?:,\\d++)*+$");

    private final transient OscarLogDao oscarLogDao;

    public EctDisplayHRM2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(OscarLogDao.class));
    }

    public EctDisplayHRM2Action(
            SecurityInfoManager securityInfoManager,
            OscarLogDao oscarLogDao) {
        super(securityInfoManager);
        this.oscarLogDao = oscarLogDao;
    }

    /**
     * Validates a comma-separated list of earlier HRM document IDs using possessive quantifiers
     * to prevent catastrophic regex backtracking.
     *
     * @param earlierVersions candidate {@code duplicateLabIds} value from report metadata
     * @return {@code "&duplicateLabIds=<ids>"} when valid, otherwise {@code ""}
     */
    public static String earlierVersionsParameter(Object earlierVersions) {
        if (earlierVersions instanceof String ids && EARLIER_VERSIONS_PATTERN.matcher(ids).matches()) {
            return "&duplicateLabIds=" + ids;
        }
        return "";
    }

    @Override
    public boolean getInfo(EctSessionBean bean, HttpServletRequest request, NavBarDisplayDAO Dao) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)) {
            return true;
        }

        String demoNo = bean == null || bean.demographicNo == null ? "" : bean.demographicNo;
        String winName = "HRM" + demoNo;
        Dao.setLeftHeading(getText("encounter.LeftNavBar.HRM"));
        String listUrl = request.getContextPath()
                + "/hospitalReportManager/ViewDocList?demographic_no="
                + SafeEncode.forUriComponent(demoNo);
        Dao.setLeftPopup(500, 1115, winName, listUrl);
        Dao.setRightHeadingID(CMD);
        Dao.setRightURL("");

        String chartPatientParameter = DIGITS_ONLY.matcher(demoNo).matches()
                ? "&demographicNo=" + demoNo
                : "";
        String bgColour = request.getParameter("hC");
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        ArrayList<HashMap<String, ? extends Object>> hrmDocs =
                HRMUtil.listHRMDocuments(loggedInInfo, "report_date", false, demoNo, true);

        SimpleDateFormat dateParser = new SimpleDateFormat("yyyy-MM-dd");
        dateParser.setLenient(false);

        if (hrmDocs != null) {
            for (HashMap<String, ? extends Object> hrmDocument : hrmDocs) {
                if (hrmDocument == null) {
                    continue;
                }
                Object rawId = hrmDocument.get("id");
                if (rawId == null) {
                    continue;
                }
                String hrmDocumentId = String.valueOf(rawId);
                Object rawName = hrmDocument.get("name");
                String displayName = rawName == null ? "" : String.valueOf(rawName);
                String versionsParameter = earlierVersionsParameter(hrmDocument.get("duplicateLabIds"));

                String truncatedTitle = StringUtils.maxLenString(displayName, MAX_LEN_TITLE, CROP_LEN_TITLE, ELLIPSES);
                String encodedTitle = SafeEncode.forHtmlContent(truncatedTitle);
                if (oscarLogDao != null && providerNo != null
                        && !oscarLogDao.hasRead(providerNo, "hrm", hrmDocumentId)) {
                    encodedTitle = "*" + encodedTitle + "*";
                }

                Date parsedDate = null;
                String serviceDateStr = "Error";
                Object rawDate = hrmDocument.get("report_date");
                if (rawDate instanceof Date d) {
                    parsedDate = d;
                    serviceDateStr = DateUtils.formatDate(d, request.getLocale());
                } else if (rawDate != null) {
                    String rawDateStr = String.valueOf(rawDate).trim();
                    if (!rawDateStr.isEmpty()) {
                        try {
                            parsedDate = dateParser.parse(rawDateStr);
                            serviceDateStr = DateUtils.formatDate(parsedDate, request.getLocale());
                        } catch (ParseException ignored) {
                            parsedDate = null;
                            serviceDateStr = "Error";
                        }
                    }
                }

                int hash = Math.abs((winName + hrmDocumentId).hashCode());
                String displayUrl = request.getContextPath()
                        + "/hospitalReportManager/Display?id=" + SafeEncode.forUriComponent(hrmDocumentId)
                        + "&segmentID=" + SafeEncode.forUriComponent(hrmDocumentId)
                        + chartPatientParameter
                        + versionsParameter;
                String popupJs = "popupPage(700,900,'" + hash + "','" + displayUrl + "'); return false;";

                NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
                item.setDate(parsedDate);
                item.setTitle(encodedTitle);
                item.setLinkTitle(encodedTitle + " " + serviceDateStr);
                item.setURL(popupJs);
                item.setURLJavaScript(true);

                String key = StringUtils.maxLenString(displayName, MAX_LEN_KEY, CROP_LEN_KEY, ELLIPSES)
                        + "(" + serviceDateStr + ")";
                Dao.addAutoCompleteItem(key, popupJs, bgColour);
                Dao.addItem(item);
            }
        }

        Dao.sortItems(NavBarDisplayDAO.DATESORT_ASC);
        return true;
    }

    @Override
    public String getCmd() {
        return CMD;
    }
}
