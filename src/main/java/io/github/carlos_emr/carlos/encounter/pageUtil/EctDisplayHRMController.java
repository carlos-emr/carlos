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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.DateUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Populates the eChart left navigation bar with Hospital Report Manager (HRM) documents
 * for the active patient.
 *
 * @since 2026-12-19
 */
@PageController
public class EctDisplayHRMController extends EctDisplayController {

    private static final String CMD_HRM = "HRM";
    private static final String MODULE_HEADING_KEY = "encounter.Index.msgHRMDocuments";
    private static final String DUPLICATE_IDS_PARAM = "&duplicateLabIds=";
    private static final String DEFAULT_BG_COLOUR = "#FFFFFF";
    private static final String UNREAD_BG_COLOUR = "#FF6600";
    private final OscarLogDao oscarLogDao;

    public EctDisplayHRMController(OscarLogDao oscarLogDao, SecurityInfoManager securityInfoManager,
            OscarAppointmentDao oscarAppointmentDao) {
        super(securityInfoManager, oscarAppointmentDao);
        this.oscarLogDao = oscarLogDao;
    }

    /**
     * Formats validated earlier-version identifiers as a query fragment for HRM display links.
     *
     * <p>Validation scans characters in linear time without regular-expression backtracking.</p>
     *
     * @param earlierVersions Object candidate comma-separated ASCII digit sequence
     * @return String {@code "&duplicateLabIds=<ids>"} when valid, otherwise {@code ""}
     */
    public static String earlierVersionsParameter(Object earlierVersions) {
        if (!(earlierVersions instanceof String raw) || raw.isEmpty()) {
            return "";
        }
        if (!isValidDigitCsv(raw)) {
            return "";
        }
        return DUPLICATE_IDS_PARAM + raw;
    }

    /**
     * Returns the encounter navbar command key for this module.
     *
     * @return String {@code "HRM"}
     */
    @Override
    public String getCmd() {
        return CMD_HRM;
    }

    /**
     * Loads authorized HRM documents for the active chart and populates {@code dao}.
     *
     * @param bean    EctSessionBean active encounter session state
     * @param request HttpServletRequest current servlet request
     * @param dao     NavBarDisplayDAO target navbar model
     * @return boolean always {@code true}
     */
    @Override
    public boolean getInfo(EctSessionBean bean, HttpServletRequest request, PageMessages messages,
            NavBarDisplayDAO dao) {
        if (request == null) {
            return true;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)) {
            return true;
        }

        String safeContextPath = safeUrlPathPrefix(request.getContextPath());
        String demographicNo = bean != null ? bean.demographicNo : null;
        String safeDemo = isPositiveAsciiDigits(demographicNo) ? demographicNo : "";

        dao.setLeftHeading(messages.text(MODULE_HEADING_KEY));
        // The page writes the popup call and encodes each part, so the address goes in unescaped.
        dao.setLeftPopup(700, 1000, "hrmDocList" + safeDemo,
                request.getContextPath() + "/hospitalReportManager/ViewDocList"
                        + (safeDemo.isEmpty() ? "" : "?demographic_no=" + safeDemo));
        dao.setRightHeadingID(CMD_HRM);

        ArrayList<HashMap<String, ? extends Object>> documents =
                HRMUtil.listHRMDocumentsWithUnreadable(loggedInInfo, "report_date", false, demographicNo);
        if (documents == null || documents.isEmpty()) {
            return true;
        }

        String providerNo = loggedInInfo != null ? loggedInInfo.getLoggedInProviderNo() : null;

        List<QuickOpenEntry> quickOpenEntries = new ArrayList<>();
        Map<String, Integer> reportsPerKey = new HashMap<>();
        for (HashMap<String, ? extends Object> doc : documents) {
            if (doc == null || doc.get("id") == null) {
                continue;
            }
            String reportId = String.valueOf(doc.get("id")).trim();
            if (!isPositiveAsciiDigits(reportId)) {
                continue;
            }

            String rawName = resolveDisplayName(doc);
            String truncatedTitle = crop(rawName, MAX_LEN_TITLE, CROP_LEN_TITLE);

            StringBuilder targetUrl = new StringBuilder(safeContextPath)
                    .append("/hospitalReportManager/Display?id=").append(reportId)
                    .append("&segmentID=").append(reportId);
            if (!safeDemo.isEmpty()) {
                targetUrl.append("&demographicNo=").append(safeDemo);
            }
            targetUrl.append(earlierVersionsParameter(doc.get("duplicateLabIds")));

            String windowKey = "hrmReport_" + ((targetUrl.toString().hashCode()) & 0x7fffffff);
            String popupInvocation = "popupPage(700, 1000, '" + windowKey + "', '" + targetUrl + "')";

            NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
            item.setLinkTitle(rawName);
            item.setURL(popupInvocation + "; return false;");

            // A year or month alone, or "Unknown date", is shown as it is; the row keeps its place by the stored date.
            Date parsedDate = parseReportDate(doc.get("report_date"));
            String shownDate = parsedDate == null ? Objects.toString(doc.get("report_date"), "")
                    : DateUtils.formatDate(parsedDate, request.getLocale());
            item.setDate(parsedDate == null ? parseReportDate(doc.get("report_date_order")) : parsedDate);
            if (parsedDate == null && !shownDate.isEmpty()) {
                item.setDateText(shownDate);
            }
            String quickOpenKey = crop(rawName, MAX_LEN_KEY, CROP_LEN_KEY)
                    + (shownDate.isEmpty() ? "" : "(" + shownDate + ")");

            // The chart's style sheet paints over the row colour, so the mark is text, as for unread labs.
            String unreadMark = "";
            String bgColour = DEFAULT_BG_COLOUR;
            if (providerNo != null && !providerNo.isEmpty()) {
                try {
                    if (!oscarLogDao.hasRead(providerNo, "hrm", reportId)) {
                        unreadMark = "*";
                        bgColour = UNREAD_BG_COLOUR;
                    }
                } catch (RuntimeException ignored) {
                    bgColour = DEFAULT_BG_COLOUR;
                }
            }
            item.setTitle(unreadMark + SafeEncode.forHtmlContent(truncatedTitle) + unreadMark);
            item.setBgColour(bgColour);

            dao.addItem(item);
            quickOpenEntries.add(new QuickOpenEntry(quickOpenKey, reportId, popupInvocation, bgColour));
            reportsPerKey.merge(quickOpenKey, 1, Integer::sum);
        }
        // The page keeps one action per key, so reports that share name and date also need their number.
        for (QuickOpenEntry entry : quickOpenEntries) {
            String key = reportsPerKey.get(entry.key()) > 1 ? entry.key() + " #" + entry.reportId() : entry.key();
            dao.addAutoCompleteItem(key, entry.popupInvocation(), entry.bgColour());
        }

        dao.sortItems(NavBarDisplayDAO.DATESORT_ASC);
        return true;
    }

    private record QuickOpenEntry(String key, String reportId, String popupInvocation, String bgColour) {
    }

    private static String resolveDisplayName(HashMap<String, ? extends Object> doc) {
        Object name = doc.get("name");
        if (name != null && !name.toString().isBlank()) {
            return name.toString().trim();
        }
        Object reportType = doc.get("report_type");
        if (reportType != null && !reportType.toString().isBlank()) {
            return reportType.toString().trim();
        }
        return CMD_HRM;
    }

    private static Date parseReportDate(Object rawDate) {
        if (rawDate == null) {
            return null;
        }
        String text = rawDate.toString().trim();
        if (text.length() < 10) {
            return null;
        }
        try {
            LocalDate localDate = LocalDate.parse(text.substring(0, 10));
            return Date.from(localDate.atStartOfDay(ZoneId.systemDefault()).toInstant());
        } catch (DateTimeParseException ignored) {
            return null;
        }
    }

    private static String crop(String text, int maxLen, int cropLen) {
        if (text == null) {
            return "";
        }
        if (text.length() <= maxLen) {
            return text;
        }
        return text.substring(0, cropLen) + ELLIPSES;
    }

    private static boolean isPositiveAsciiDigits(String value) {
        if (value == null || value.isEmpty()) {
            return false;
        }
        boolean anyNonZero = false;
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch < '0' || ch > '9') {
                return false;
            }
            if (ch != '0') {
                anyNonZero = true;
            }
        }
        return anyNonZero;
    }

    private static boolean isValidDigitCsv(String value) {
        int segmentLength = 0;
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch >= '0' && ch <= '9') {
                segmentLength++;
            } else if (ch == ',') {
                if (segmentLength == 0) {
                    return false;
                }
                segmentLength = 0;
            } else {
                return false;
            }
        }
        return segmentLength > 0;
    }

    private static String safeUrlPathPrefix(String contextPath) {
        if (contextPath == null || contextPath.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder(contextPath.length());
        for (int i = 0; i < contextPath.length(); i++) {
            char ch = contextPath.charAt(i);
            if ((ch >= 'A' && ch <= 'Z') || (ch >= 'a' && ch <= 'z')
                    || (ch >= '0' && ch <= '9') || ch == '/' || ch == '-' || ch == '_' || ch == '.') {
                out.append(ch);
            } else {
                out.append(SafeEncode.forJavaScript(String.valueOf(ch)));
            }
        }
        return out.toString();
    }

    @GetOrPostMapping("/encounter/displayHRM")
    @RequiresSignIn("checks _eChart for the patient; a box that needs a right the user lacks stays empty")
    @Outcome(view = "/WEB-INF/jsp/encounter/LeftNavBarDisplay.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/encounter/LeftNavBarError.jsp", onFailure = true)
    public String displayHRM(HttpServletRequest request, HttpServletResponse response, PageMessages messages)
            throws IOException, ServletException {
        return execute(request, response, messages);
    }
}
