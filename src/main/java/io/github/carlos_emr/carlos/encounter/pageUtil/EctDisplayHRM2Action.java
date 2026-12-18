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
import java.util.Locale;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Encounter left-navbar display action for Hospital Report Manager (HRM) documents.
 *
 * @since 2026-12-18
 */
public class EctDisplayHRM2Action extends EctDisplayAction {

    private static final long serialVersionUID = 1L;
    private static final String CMD = "HRM";
    private static final Pattern POSITIVE_DEMOGRAPHIC = Pattern.compile("\\d+");
    // Possessive quantifiers prevent catastrophic backtracking (ReDoS).
    private static final Pattern EARLIER_VERSIONS_PATTERN = Pattern.compile("\\d++(?:,\\d++)*+");

    private final transient OscarLogDao oscarLogDao;

    /**
     * Default constructor resolving Spring-managed collaborators.
     */
    public EctDisplayHRM2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class), SpringUtils.getBean(OscarLogDao.class));
    }

    /**
     * Explicit-collaborator constructor for dependency injection and testing.
     *
     * @param securityInfoManager privilege manager
     * @param oscarLogDao         read-status audit DAO
     */
    public EctDisplayHRM2Action(SecurityInfoManager securityInfoManager, OscarLogDao oscarLogDao) {
        super(securityInfoManager);
        this.oscarLogDao = oscarLogDao;
    }

    @Override
    public String getCmd() {
        return CMD;
    }

    /**
     * Formats a validated comma-separated earlier-version ID list into a query parameter fragment.
     *
     * @param earlierVersions raw attribute value from HRM document listing
     * @return {@code "&duplicateLabIds=<ids>"} when well-formed, otherwise {@code ""}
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
        if (loggedInInfo == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", SecurityInfoManager.READ, null)) {
            return true;
        }

        String heading = getText("encounter.Index.msgHRMDocuments");
        Dao.setLeftHeading(heading);
        Dao.setRightHeadingID(CMD);
        Dao.setMenuHeader(heading);

        String demographicNo = bean == null ? null : bean.demographicNo;
        String safeDemoParam = (demographicNo != null && POSITIVE_DEMOGRAPHIC.matcher(demographicNo).matches())
                ? "&demographicNo=" + demographicNo
                : "";
        String contextPath = request == null ? "" : (request.getContextPath() == null ? "" : request.getContextPath());
        String listUrl = contextPath + "/hospitalReportManager/ViewDocList?demographic_no="
                + (demographicNo != null && POSITIVE_DEMOGRAPHIC.matcher(demographicNo).matches() ? demographicNo : "");
        Dao.setLeftURL("popupPage(700,900,'HRMDocList','" + SafeEncode.forJavaScriptAttribute(listUrl)
                + "'); return false;");

        ArrayList<HashMap<String, ? extends Object>> docs =
                HRMUtil.listHRMDocuments(loggedInInfo, "report_date", false, demographicNo, true);
        if (docs == null || docs.isEmpty()) {
            return true;
        }

        String curProviderNo = loggedInInfo.getLoggedInProviderNo();
        SimpleDateFormat isoDateFormat = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        isoDateFormat.setLenient(false);

        for (HashMap<String, ? extends Object> hrmDocument : docs) {
            if (hrmDocument == null) {
                continue;
            }
            Object rawId = hrmDocument.get("id");
            if (rawId == null) {
                continue;
            }
            String hrmDocumentId = String.valueOf(rawId).trim();
            if (hrmDocumentId.isEmpty()) {
                continue;
            }

            String rawName = resolveDisplayName(hrmDocument);
            String earlierParam = earlierVersionsParameter(hrmDocument.get("duplicateLabIds"));
            String url = SafeEncode.forJavaScriptAttribute(contextPath)
                    + "/hospitalReportManager/Display?id=" + SafeEncode.forUriComponent(hrmDocumentId)
                    + "&segmentID=" + SafeEncode.forUriComponent(hrmDocumentId)
                    + safeDemoParam + earlierParam;

            int nonNegativeHash = url.hashCode() & 0x7fffffff;
            String popupCall = "popupPage(700,800,'" + nonNegativeHash + "','" + url + "')";

            NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
            String truncatedTitle = StringUtils.maxLenString(rawName, MAX_LEN_TITLE, CROP_LEN_TITLE, ELLIPSES);
            String encodedTitle = SafeEncode.forHtmlContent(truncatedTitle);
            boolean unread = oscarLogDao != null
                    && curProviderNo != null
                    && !oscarLogDao.hasRead(curProviderNo, "hrm", hrmDocumentId);
            item.setTitle(unread ? "*" + encodedTitle + "*" : encodedTitle);
            Date parsedDate = parseReportDate(hrmDocument.get("report_date"), isoDateFormat);
            String formattedDate = parsedDate != null ? isoDateFormat.format(parsedDate) : "Error";
            item.setDate(parsedDate);
            item.setValue(formattedDate);
            // Unencoded raw display name so tooltips are never double-encoded.
            item.setLinkTitle(rawName + " " + formattedDate);
            item.setURL(popupCall + "; return false;");

            Dao.addItem(item);
            String key = StringUtils.maxLenString(rawName, MAX_LEN_KEY, CROP_LEN_KEY, ELLIPSES);
            // Autocomplete uses eval-style invocation without trailing "; return false;".
            Dao.addAutoCompleteItem(key, popupCall, item.getBgColour());
        }

        Dao.sortItems(NavBarDisplayDAO.DATESORT_ASC);
        return true;
    }

    private static String resolveDisplayName(HashMap<String, ? extends Object> doc) {
        Object name = doc.get("name");
        if (name != null && !String.valueOf(name).isBlank()) {
            return String.valueOf(name);
        }
        Object reportType = doc.get("report_type");
        if (reportType != null && !String.valueOf(reportType).isBlank()) {
            return String.valueOf(reportType);
        }
        return "HRM Report";
    }

    private static Date parseReportDate(Object rawDate, SimpleDateFormat format) {
        if (rawDate == null) {
            return null;
        }
        if (rawDate instanceof Date d) {
            return d;
        }
        String text = String.valueOf(rawDate).trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            return format.parse(text);
        } catch (ParseException ex) {
            return null;
        }
    }
}
