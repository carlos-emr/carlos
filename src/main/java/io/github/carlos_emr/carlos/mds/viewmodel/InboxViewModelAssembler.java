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
package io.github.carlos_emr.carlos.mds.viewmodel;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;

/**
 * Null-safe Spring {@code @Service} assembling immutable {@link InboxIndexViewModel} and
 * {@link InboxPageViewModel} instances for {@code oscarMDS/Index.jsp} and {@code oscarMDS/Page.jsp}.
 *
 * <p>Performs zero additional {@code SecurityInfoManager} privilege checks and gracefully tolerates
 * absent sessions or optional DAOs ({@link OscarLogDao}, {@link SystemPreferencesDao}) in unit-test
 * harnesses.</p>
 *
 * @since 2026-12-18
 */
@Service
public class InboxViewModelAssembler {

    public static final String INDEX_VIEW_MODEL_ATTRIBUTE = "inboxIndexViewModel";
    public static final String PAGE_VIEW_MODEL_ATTRIBUTE = "inboxPageViewModel";

    private static final String DEFAULT_DATE_SEARCH_TYPE = "serviceObservation";
    private static final String UNMATCHED_BG = "#FFCC00";
    private static final String EVEN_BG = "#e0e0ff";
    private static final String ODD_BG = "#ccccff";

    private final OscarLogDao explicitOscarLogDao;
    private final SystemPreferencesDao explicitSystemPreferencesDao;

    public InboxViewModelAssembler() {
        this(null, null);
    }

    public InboxViewModelAssembler(OscarLogDao oscarLogDao, SystemPreferencesDao systemPreferencesDao) {
        this.explicitOscarLogDao = oscarLogDao;
        this.explicitSystemPreferencesDao = systemPreferencesDao;
    }

    /**
     * Assembles the immutable {@link InboxIndexViewModel} for {@code oscarMDS/Index.jsp}.
     */
    public InboxIndexViewModel assembleIndexViewModel(
            HttpServletRequest request,
            String providerNo,
            String searchProviderNo,
            String ackStatus,
            String abnormalStatus,
            String patientFirstName,
            String patientLastName,
            String patientHealthNumber,
            String startDate,
            String endDate) {
        String normalizedAbnormal = normalizeAbnormalStatus(abnormalStatus);
        int selectedCategory = resolveSelectedCategory(
                request == null ? null : request.getParameter("selectedCategory"),
                normalizedAbnormal);
        String abnormalStatusCode = toAbnormalStatusCode(normalizedAbnormal);

        String demographicNo = request == null ? null : request.getParameter("demographicNo");
        String selectedCategoryPatient = request == null ? "" : nullToEmpty(request.getParameter("selectedCategoryPatient"));
        String selectedCategoryType = request == null ? "" : nullToEmpty(request.getParameter("selectedCategoryType"));

        Boolean isListViewParam = null;
        if (request != null) {
            String rawListView = request.getParameter("isListView");
            if (rawListView != null) {
                isListViewParam = Boolean.valueOf(rawListView);
            }
        }

        boolean incomplete = request != null && Boolean.TRUE.equals(request.getAttribute("inboxDocumentsIncomplete"));

        CarlosProperties props = CarlosProperties.getInstance();
        boolean legacyUploadEnabled = props.getBooleanProperty("legacy_document_upload_enabled", "true");
        boolean bcRegion = props.isBritishColumbiaBillingRegion();

        String baseHref = buildBaseHref(request);
        String lnameParam = request == null ? null : request.getParameter("lname");
        String fnameParam = request == null ? null : request.getParameter("fname");
        String hnumParam = request == null ? null : request.getParameter("hnum");

        return new InboxIndexViewModel(
                nullToEmpty(providerNo),
                nullToEmpty(searchProviderNo),
                demographicNo,
                nullToEmpty(ackStatus),
                normalizedAbnormal,
                nullToEmpty(patientFirstName),
                nullToEmpty(patientLastName),
                nullToEmpty(patientHealthNumber),
                nullToEmpty(startDate),
                nullToEmpty(endDate),
                selectedCategory,
                selectedCategoryPatient,
                selectedCategoryType,
                abnormalStatusCode,
                isListViewParam,
                incomplete,
                legacyUploadEnabled,
                bcRegion,
                baseHref,
                lnameParam,
                fnameParam,
                hnumParam);
    }

    /**
     * Assembles the immutable {@link InboxPageViewModel} for {@code oscarMDS/Page.jsp}.
     */
    public InboxPageViewModel assemblePageViewModel(
            HttpServletRequest request,
            List<LabResultData> labdocs,
            int pageNum,
            Integer pageSize,
            String providerNo,
            String searchProviderNo,
            String ackStatus) {
        boolean isListView = request != null && Boolean.parseBoolean(request.getParameter("isListView"));
        boolean incomplete = request != null && Boolean.TRUE.equals(request.getAttribute("inboxDocumentsIncomplete"));
        boolean pageFiltered = request != null && Boolean.TRUE.equals(request.getAttribute("inboxPageFiltered"));
        Integer pageCount = resolvePageCount(request);
        String dateSearchType = resolveDateSearchType();
        OscarLogDao oscarLogDao = resolveOscarLogDao();

        String currentUserNo = resolveCurrentUserNo(request, providerNo);
        List<LabResultData> safeItems = labdocs == null ? List.of() : labdocs;
        List<InboxPageRowViewModel> rows = new ArrayList<>(safeItems.size());

        for (int i = 0; i < safeItems.size(); i++) {
            LabResultData item = safeItems.get(i);
            if (item == null) {
                continue;
            }
            rows.add(buildRowViewModel(item, i, currentUserNo, oscarLogDao));
        }

        boolean showNoMoreItems = (rows.isEmpty() && !pageFiltered)
                || (pageCount != null && pageCount == pageNum + 1);
        boolean noMoreItemsFirstPage = (pageNum == 1);

        return new InboxPageViewModel(
                isListView,
                pageNum,
                pageSize,
                pageCount,
                nullToEmpty(providerNo),
                nullToEmpty(searchProviderNo),
                nullToEmpty(ackStatus),
                incomplete,
                pageFiltered,
                dateSearchType,
                showNoMoreItems,
                noMoreItemsFirstPage,
                rows.size(),
                rows);
    }

    private InboxPageRowViewModel buildRowViewModel(
            LabResultData item,
            int rowIndex,
            String currentUserNo,
            OscarLogDao oscarLogDao) {
        String segmentId = nullToEmpty(item.getSegmentID());
        String labType = nullToEmpty(item.getLabType());
        String ackStatus = nullToEmpty(item.getAcknowledgedStatus());
        String patientName = nullToEmpty(item.getPatientName());
        String sex = nullToEmpty(item.getSex());
        boolean abnormal = safeIsAbnormal(item);
        boolean matchedToPatient = safeIsMatchedToPatient(item);
        String label = nullToEmpty(item.getLabel());
        boolean isDocument = item.isDocument();
        boolean isHrm = item.isHRM();

        String dateTime = nullToEmpty(item.getDateTime());
        String dateDisplay = isDocument
                ? dateTime + " / " + nullToEmpty(item.getLastUpdateDate())
                : dateTime;

        String requestingClient = nullToEmpty(item.getRequestingClient());
        String rawDiscipline = safeGetDiscipline(item);
        String disciplineDisplay;
        if (isDocument) {
            disciplineDisplay = normalizeDocumentDiscipline(rawDiscipline);
        } else {
            String display = safeGetDisciplineDisplay(item);
            disciplineDisplay = display == null ? "" : display;
        }

        String reportStatus = nullToEmpty(item.getReportStatus());
        int ackCount = safeGetAckCount(item);
        int multipleAckCount = safeGetMultipleAckCount(item);
        boolean multipleAckUnavailable = safeIsMultipleAckCountUnavailable(item);

        String rowBgColor = !matchedToPatient
                ? UNMATCHED_BG
                : (rowIndex % 2 == 0 ? EVEN_BG : ODD_BG);
        String rowName = isDocument ? "scannedDoc" : "HL7lab";
        String rowCssClass = (abnormal ? "AbnormalRes" : "NormalRes")
                + " "
                + (matchedToPatient ? "AssignedRes" : "UnassignedRes");

        String unreadMarker = computeUnreadMarker(oscarLogDao, currentUserNo, isHrm, isDocument, segmentId);
        InboxItemKind kind = classifyItemKind(item, rawDiscipline);
        String duplicateLabIdsCsv = joinDuplicateLabIds(item);

        return new InboxPageRowViewModel(
                segmentId,
                labType,
                ackStatus,
                patientName,
                sex,
                abnormal,
                matchedToPatient,
                label,
                dateDisplay,
                requestingClient,
                disciplineDisplay,
                rawDiscipline,
                reportStatus,
                ackCount,
                multipleAckCount,
                multipleAckUnavailable,
                rowBgColor,
                rowName,
                rowCssClass,
                unreadMarker,
                kind,
                duplicateLabIdsCsv);
    }

    static InboxItemKind classifyItemKind(LabResultData item, String rawDiscipline) {
        if (item.isDocument()) {
            return InboxItemKind.DOCUMENT;
        }
        if (item.isHRM()) {
            return InboxItemKind.HRM;
        }
        if (item.isMDS()) {
            return InboxItemKind.MDS;
        }
        if (item.isCML()) {
            return InboxItemKind.CML;
        }
        if (item.isHL7TEXT()) {
            if ("REF_I12".equals(rawDiscipline)) {
                return InboxItemKind.HL7_REF_I12;
            }
            return InboxItemKind.HL7_TEXT;
        }
        return InboxItemKind.BC_LAB;
    }

    static String normalizeDocumentDiscipline(String discipline) {
        if (discipline == null || "null".equalsIgnoreCase(discipline.trim())) {
            return "";
        }
        return discipline;
    }

    static int resolveSelectedCategory(String rawSelectedCategory, String abnormalStatus) {
        if ("normalOnly".equals(abnormalStatus)) {
            return 4;
        }
        if ("abnormalOnly".equals(abnormalStatus)) {
            return 5;
        }
        if (rawSelectedCategory == null || rawSelectedCategory.isBlank()) {
            return 1;
        }
        try {
            return Integer.parseInt(rawSelectedCategory.trim());
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    static String toAbnormalStatusCode(String abnormalStatus) {
        if ("normalOnly".equals(abnormalStatus)) {
            return "N";
        }
        if ("abnormalOnly".equals(abnormalStatus)) {
            return "A";
        }
        return "L";
    }

    private static String normalizeAbnormalStatus(String abnormalStatus) {
        if ("normalOnly".equals(abnormalStatus) || "abnormalOnly".equals(abnormalStatus)) {
            return abnormalStatus;
        }
        return "all";
    }

    private static String buildBaseHref(HttpServletRequest request) {
        if (request == null) {
            return "/";
        }
        String scheme = request.getScheme() == null ? "http" : request.getScheme();
        String host = request.getServerName() == null ? "localhost" : request.getServerName();
        int port = request.getServerPort();
        String ctx = request.getContextPath() == null ? "" : request.getContextPath();
        return scheme + "://" + host + ":" + port + ctx + "/";
    }

    private static Integer resolvePageCount(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        Object attr = request.getAttribute("pageCount");
        if (attr == null) {
            attr = request.getAttribute("totalNoPages");
        }
        if (attr instanceof Integer count) {
            return count;
        }
        return null;
    }

    private static String resolveCurrentUserNo(HttpServletRequest request, String fallbackProviderNo) {
        if (request != null && request.getSession(false) != null) {
            Object sessionUser = request.getSession(false).getAttribute("user");
            if (sessionUser instanceof String userStr && !userStr.isBlank()) {
                return userStr;
            }
        }
        return nullToEmpty(fallbackProviderNo);
    }

    private String resolveDateSearchType() {
        SystemPreferencesDao dao = explicitSystemPreferencesDao != null
                ? explicitSystemPreferencesDao
                : optionalBean(SystemPreferencesDao.class);
        if (dao == null) {
            return DEFAULT_DATE_SEARCH_TYPE;
        }
        try {
            SystemPreferences pref = dao.findPreferenceByName(
                    SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType);
            if (pref != null && pref.getValue() != null && !pref.getValue().isBlank()) {
                return pref.getValue().trim();
            }
        } catch (RuntimeException ignored) {
            // Optional preference lookup falls back to default in isolated unit-test harnesses.
        }
        return DEFAULT_DATE_SEARCH_TYPE;
    }

    private OscarLogDao resolveOscarLogDao() {
        return explicitOscarLogDao != null ? explicitOscarLogDao : optionalBean(OscarLogDao.class);
    }

    private static <T> T optionalBean(Class<T> beanClass) {
        try {
            return SpringUtils.getBean(beanClass);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static String computeUnreadMarker(
            OscarLogDao oscarLogDao,
            String curUserNo,
            boolean isHrm,
            boolean isDocument,
            String segmentId) {
        if (oscarLogDao == null || curUserNo == null || curUserNo.isBlank() || segmentId.isBlank()) {
            return "";
        }
        String logType = isHrm ? "hrm" : (isDocument ? "document" : "lab");
        try {
            return oscarLogDao.hasRead(curUserNo, logType, segmentId) ? "" : "*";
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    private static boolean safeIsAbnormal(LabResultData item) {
        try {
            return item.isAbnormal();
        } catch (RuntimeException ignored) {
            return item.abn;
        }
    }

    private static boolean safeIsMatchedToPatient(LabResultData item) {
        if (item.isMatchedToPatient != null) {
            return item.isMatchedToPatient;
        }
        try {
            return item.isMatchedToPatient();
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private static String safeGetDiscipline(LabResultData item) {
        try {
            return nullToEmpty(item.getDiscipline());
        } catch (RuntimeException ignored) {
            return nullToEmpty(item.discipline);
        }
    }

    private static String safeGetDisciplineDisplay(LabResultData item) {
        try {
            return item.getDisciplineDisplayString();
        } catch (RuntimeException ignored) {
            return item.discipline;
        }
    }

    private static int safeGetAckCount(LabResultData item) {
        try {
            return item.getAckCount();
        } catch (RuntimeException ignored) {
            return 0;
        }
    }

    private static int safeGetMultipleAckCount(LabResultData item) {
        try {
            return item.getMultipleAckCount();
        } catch (RuntimeException ignored) {
            return -1;
        }
    }

    private static boolean safeIsMultipleAckCountUnavailable(LabResultData item) {
        try {
            return item.isMultipleAckCountUnavailable();
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private static String joinDuplicateLabIds(LabResultData item) {
        if (item.getDuplicateLabIds() == null || item.getDuplicateLabIds().isEmpty()) {
            return "";
        }
        return item.getDuplicateLabIds().stream()
                .filter(Objects::nonNull)
                .map(String::valueOf)
                .collect(Collectors.joining(","));
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
