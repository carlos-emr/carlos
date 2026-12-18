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
package io.github.carlos_emr.carlos.documentManager.actions;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.mds.data.CategoryData;
import io.github.carlos_emr.carlos.mds.data.PatientInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Null-safe ViewModel assembler for {@link DmsInboxManage2Action}'s {@code dms_index} and
 * {@code dms_page} results.
 *
 * <p>Intentionally provides a no-arg default constructor (with no required {@code @Autowired}
 * on the 2-arg test constructor) so Spring and standalone unit tests can instantiate the
 * assembler even when optional DAOs ({@link OscarLogDao}, {@link SystemPreferencesDao}) are
 * absent. Performs zero {@code SecurityInfoManager} calls.</p>
 *
 * @since 2026-12-18
 */
@Service
public class DmsInboxViewModelAssembler {

    public static final String INDEX_VIEW_MODEL_ATTR = "inboxIndexViewModel";
    public static final String PAGE_VIEW_MODEL_ATTR = "inboxPageViewModel";

    private static final String DEFAULT_DATE_SEARCH_TYPE = "serviceObservation";
    private static final int CATEGORY_ALL = 1;
    private static final int CATEGORY_NORMAL = 4;
    private static final int CATEGORY_ABNORMAL = 5;

    private final OscarLogDao explicitOscarLogDao;
    private final SystemPreferencesDao explicitSystemPreferencesDao;
    private final boolean useSpringLookup;

    /**
     * No-arg constructor resolving optional DAOs lazily via {@link SpringUtils} when available.
     */
    public DmsInboxViewModelAssembler() {
        this.explicitOscarLogDao = null;
        this.explicitSystemPreferencesDao = null;
        this.useSpringLookup = true;
    }

    /**
     * Explicit-collaborator constructor for unit testing (intentionally not {@code @Autowired}).
     *
     * @param oscarLogDao          optional read-status DAO (may be {@code null})
     * @param systemPreferencesDao optional system preferences DAO (may be {@code null})
     */
    public DmsInboxViewModelAssembler(
            OscarLogDao oscarLogDao,
            SystemPreferencesDao systemPreferencesDao) {
        this.explicitOscarLogDao = oscarLogDao;
        this.explicitSystemPreferencesDao = systemPreferencesDao;
        this.useSpringLookup = false;
    }

    /**
     * Assembles an immutable {@link InboxIndexViewModel} for {@code oscarMDS/Index.jsp}.
     */
    public InboxIndexViewModel assembleIndexViewModel(
            HttpServletRequest request,
            CategoryData categoryData,
            String providerNo,
            String searchProviderNo,
            String ackStatus,
            String abnormalStatus,
            String patientFirstName,
            String patientLastName,
            String patientHealthNumber,
            String startDate,
            String endDate,
            boolean inboxDocumentsIncomplete) {

        String demographicNo = request == null ? null : request.getParameter("demographicNo");
        int selectedCategory = resolveSelectedCategory(
                request == null ? null : request.getParameter("selectedCategory"),
                abnormalStatus);
        String selectedCategoryPatient = request == null ? "" : safeStr(request.getParameter("selectedCategoryPatient"));
        String selectedCategoryType = request == null ? "" : safeStr(request.getParameter("selectedCategoryType"));
        String abnormalStatusCode = mapAbnormalStatusCode(abnormalStatus);
        Boolean isListViewParam = parseNullableBoolean(request == null ? null : request.getParameter("isListView"));

        CarlosProperties props = CarlosProperties.getInstance();
        boolean legacyDocUpload = props.getBooleanProperty("legacy_document_upload_enabled", "true");
        boolean bcBillingRegion = props.isBritishColumbiaBillingRegion();
        String baseHref = buildBaseHref(request);

        String lnameParam = request == null ? null : request.getParameter("lname");
        String fnameParam = request == null ? null : request.getParameter("fname");
        String hnumParam = request == null ? null : request.getParameter("hnum");

        String categoryHash = "-1";
        int totalNumDocs = 0;
        int totalDocs = 0;
        int totalLabs = 0;
        int unmatchedDocs = 0;
        int unmatchedLabs = 0;
        int unmatchedHrmCount = 0;
        Integer normalCount = null;
        Integer abnormalCount = null;
        List<InboxIndexViewModel.PatientSummaryItem> patients = List.of();

        if (categoryData != null) {
            categoryHash = safeCategoryHash(categoryData);
            totalNumDocs = safeInt(() -> categoryData.getTotalNumDocs(), 0);
            totalDocs = safeInt(() -> categoryData.getTotalDocs(), 0);
            totalLabs = safeInt(() -> categoryData.getTotalLabs(), 0);
            unmatchedDocs = safeInt(() -> categoryData.getUnmatchedDocs(), 0);
            unmatchedLabs = safeInt(() -> categoryData.getUnmatchedLabs(), 0);
            unmatchedHrmCount = safeInt(() -> categoryData.getUnmatchedHRMCount(), 0);
            normalCount = safeLazyInteger(() -> categoryData.getNormalCount());
            abnormalCount = safeLazyInteger(() -> categoryData.getAbnormalCount());
            patients = extractPatientSummaries(categoryData);
        }

        int totalUnmatched = unmatchedDocs + unmatchedLabs + unmatchedHrmCount;

        return new InboxIndexViewModel(
                providerNo,
                searchProviderNo,
                demographicNo,
                ackStatus,
                abnormalStatus,
                patientFirstName,
                patientLastName,
                patientHealthNumber,
                startDate,
                endDate,
                selectedCategory,
                selectedCategoryPatient,
                selectedCategoryType,
                abnormalStatusCode,
                isListViewParam,
                inboxDocumentsIncomplete,
                legacyDocUpload,
                bcBillingRegion,
                baseHref,
                lnameParam,
                fnameParam,
                hnumParam,
                categoryHash,
                totalNumDocs,
                totalDocs,
                totalLabs,
                unmatchedDocs,
                unmatchedLabs,
                unmatchedHrmCount,
                totalUnmatched,
                normalCount,
                abnormalCount,
                patients);
    }

    /**
     * Assembles an immutable {@link InboxPageViewModel} for {@code oscarMDS/Page.jsp}.
     */
    public InboxPageViewModel assemblePageViewModel(
            HttpServletRequest request,
            List<LabResultData> labdocs,
            int pageNum,
            Integer pageSize,
            String providerNo,
            String searchProviderNo,
            String ackStatus,
            boolean inboxDocumentsIncomplete,
            boolean pageFiltered,
            String oldestLab) {

        boolean isListView = request != null && Boolean.parseBoolean(request.getParameter("isListView"));
        String dateSearchType = resolveDateSearchType();
        OscarLogDao oscarLogDao = resolveOscarLogDao();
        String curUserNo = providerNo != null ? providerNo : "";

        List<InboxPageRowViewModel> rows = new ArrayList<>();
        if (labdocs != null) {
            for (int idx = 0; idx < labdocs.size(); idx++) {
                LabResultData result = labdocs.get(idx);
                if (result != null) {
                    rows.add(toRowViewModel(result, idx, curUserNo, oscarLogDao));
                }
            }
        }

        boolean showNoMoreItems = rows.isEmpty() && !pageFiltered;
        boolean noMoreItemsFirstPage = pageNum == 0;

        return new InboxPageViewModel(
                isListView,
                pageNum,
                pageSize,
                providerNo,
                searchProviderNo,
                ackStatus,
                inboxDocumentsIncomplete,
                pageFiltered,
                dateSearchType,
                showNoMoreItems,
                noMoreItemsFirstPage,
                rows.size(),
                oldestLab,
                rows);
    }

    private InboxPageRowViewModel toRowViewModel(
            LabResultData result,
            int rowIndex,
            String curUserNo,
            OscarLogDao oscarLogDao) {

        String segmentId = safeStr(result.getSegmentID());
        String labType = safeStr(result.getLabType());
        String acknowledgedStatus = safeStr(result.getAcknowledgedStatus());
        String patientName = safeStr(result.getPatientName());
        String sex = safeStr(result.getSex());
        boolean abnormal = safeAbnormal(result);
        boolean matched = safeMatchedToPatient(result);
        String label = safeStr(result.getLabel());
        boolean isDoc = result.isDocument();
        boolean isHrm = result.isHRM();

        String dateTime = safeStr(result.getDateTime());
        String lastUpdate = safeStr(result.getLastUpdateDate());
        String dateDisplay = isDoc
                ? (lastUpdate.isEmpty() ? dateTime : dateTime + " / " + lastUpdate)
                : dateTime;

        String requestingClient = safeStr(result.getRequestingClient());
        String rawDiscipline = safeRawDiscipline(result);
        String disciplineDisplay = isDoc
                ? normalizeDocumentDiscipline(rawDiscipline)
                : safeDisciplineDisplay(result);

        String reportStatus = safeStr(result.getReportStatus());
        int ackCount = safeInt(result::getAckCount, 0);
        int multipleAckCount = safeInt(result::getMultipleAckCount, -1);
        boolean multipleAckUnavailable = safeBoolean(result::isMultipleAckCountUnavailable, false);

        String rowBgColor = !matched
                ? "#FFCC00"
                : (rowIndex % 2 == 0 ? "#e0e0ff" : "#ccccff");
        String rowName = isDoc ? "scannedDoc" : "HL7lab";
        String rowCssClass = (abnormal ? "AbnormalRes" : "NormalRes")
                + " " + (matched ? "AssignedRes" : "UnassignedRes");

        String logType = isHrm ? "hrm" : (isDoc ? "document" : "lab");
        String unreadMarker = computeUnreadMarker(oscarLogDao, curUserNo, logType, segmentId);

        InboxItemKind itemKind = classifyItemKind(result, rawDiscipline);
        String duplicateLabIdsCsv = formatDuplicateLabIds(result);

        return new InboxPageRowViewModel(
                segmentId,
                labType,
                acknowledgedStatus,
                patientName,
                sex,
                abnormal,
                matched,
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
                itemKind,
                duplicateLabIdsCsv);
    }

    private String resolveDateSearchType() {
        SystemPreferencesDao dao = resolveSystemPreferencesDao();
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
            // Fall back safely when preference lookup is unavailable.
        }
        return DEFAULT_DATE_SEARCH_TYPE;
    }

    private OscarLogDao resolveOscarLogDao() {
        if (!useSpringLookup) {
            return explicitOscarLogDao;
        }
        try {
            return SpringUtils.getBean(OscarLogDao.class);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private SystemPreferencesDao resolveSystemPreferencesDao() {
        if (!useSpringLookup) {
            return explicitSystemPreferencesDao;
        }
        try {
            return SpringUtils.getBean(SystemPreferencesDao.class);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static String computeUnreadMarker(
            OscarLogDao oscarLogDao, String curUserNo, String logType, String segmentId) {
        if (oscarLogDao == null || curUserNo == null || curUserNo.isBlank() || segmentId.isEmpty()) {
            return "";
        }
        try {
            return oscarLogDao.hasRead(curUserNo, logType, segmentId) ? "" : "*";
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    static InboxItemKind classifyItemKind(LabResultData result, String rawDiscipline) {
        if (result.isDocument()) {
            return InboxItemKind.DOCUMENT;
        }
        if (result.isHRM()) {
            return InboxItemKind.HRM;
        }
        if (result.isMDS()) {
            return InboxItemKind.MDS;
        }
        if (result.isCML()) {
            return InboxItemKind.CML;
        }
        if (result.isHL7TEXT()) {
            if ("REF_I12".equals(rawDiscipline)) {
                return InboxItemKind.HL7_REF_I12;
            }
            return InboxItemKind.HL7_TEXT;
        }
        return InboxItemKind.BC_LAB;
    }

    static String normalizeDocumentDiscipline(String raw) {
        if (raw == null || raw.isBlank() || "null".equalsIgnoreCase(raw.trim())) {
            return "";
        }
        return raw;
    }

    static int resolveSelectedCategory(String rawSelectedCategory, String abnormalStatus) {
        if ("normalOnly".equals(abnormalStatus)) {
            return CATEGORY_NORMAL;
        }
        if ("abnormalOnly".equals(abnormalStatus)) {
            return CATEGORY_ABNORMAL;
        }
        if (rawSelectedCategory == null || rawSelectedCategory.isBlank()) {
            return CATEGORY_ALL;
        }
        try {
            return Integer.parseInt(rawSelectedCategory.trim());
        } catch (NumberFormatException ex) {
            return CATEGORY_ALL;
        }
    }

    static String mapAbnormalStatusCode(String abnormalStatus) {
        if ("normalOnly".equals(abnormalStatus)) {
            return "N";
        }
        if ("abnormalOnly".equals(abnormalStatus)) {
            return "A";
        }
        return "L";
    }

    private static Boolean parseNullableBoolean(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return Boolean.parseBoolean(raw.trim());
    }

    private static String buildBaseHref(HttpServletRequest request) {
        if (request == null) {
            return "/";
        }
        String scheme = safeStr(request.getScheme());
        String host = safeStr(request.getServerName());
        int port = request.getServerPort();
        String ctx = safeStr(request.getContextPath());
        if (scheme.isEmpty() || host.isEmpty()) {
            return ctx.endsWith("/") ? ctx : ctx + "/";
        }
        StringBuilder sb = new StringBuilder();
        sb.append(scheme).append("://").append(host);
        if (port > 0) {
            sb.append(':').append(port);
        }
        sb.append(ctx);
        if (!ctx.endsWith("/")) {
            sb.append('/');
        }
        return sb.toString();
    }

    private static List<InboxIndexViewModel.PatientSummaryItem> extractPatientSummaries(CategoryData categoryData) {
        try {
            List<PatientInfo> rawList = categoryData.getPatientList();
            if (rawList == null || rawList.isEmpty()) {
                return List.of();
            }
            List<InboxIndexViewModel.PatientSummaryItem> result = new ArrayList<>(rawList.size());
            for (PatientInfo info : rawList) {
                if (info == null) {
                    continue;
                }
                int docs = info.getDocCount();
                int labs = info.getLabCount();
                int hrms = info.getHrmCount();
                result.add(new InboxIndexViewModel.PatientSummaryItem(
                        info.getId(),
                        info.toString(),
                        docs,
                        labs,
                        hrms,
                        docs + labs));
            }
            return List.copyOf(result);
        } catch (RuntimeException ignored) {
            return List.of();
        }
    }

    private static String safeCategoryHash(CategoryData categoryData) {
        try {
            Long hash = categoryData.getCategoryHash();
            return hash == null ? "-1" : Long.toString(hash);
        } catch (RuntimeException ignored) {
            return "-1";
        }
    }

    private static boolean safeAbnormal(LabResultData result) {
        try {
            return result.isAbnormal();
        } catch (RuntimeException ignored) {
            return result.abn;
        }
    }

    private static boolean safeMatchedToPatient(LabResultData result) {
        if (result.isMatchedToPatient != null) {
            return result.isMatchedToPatient;
        }
        try {
            return result.isMatchedToPatient();
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private static String safeRawDiscipline(LabResultData result) {
        try {
            return safeStr(result.getDiscipline());
        } catch (RuntimeException ignored) {
            return safeStr(result.discipline);
        }
    }

    private static String safeDisciplineDisplay(LabResultData result) {
        try {
            return safeStr(result.getDisciplineDisplayString());
        } catch (RuntimeException ignored) {
            return safeStr(result.discipline);
        }
    }

    private static String formatDuplicateLabIds(LabResultData result) {
        try {
            List<Integer> dups = result.getDuplicateLabIds();
            if (dups == null || dups.isEmpty()) {
                return "";
            }
            return dups.stream()
                    .filter(id -> id != null)
                    .map(String::valueOf)
                    .collect(Collectors.joining(","));
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    private static int safeInt(IntSupplier supplier, int fallback) {
        try {
            return supplier.getAsInt();
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private static Integer safeLazyInteger(IntSupplier supplier) {
        try {
            return supplier.getAsInt();
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static boolean safeBoolean(BooleanSupplier supplier, boolean fallback) {
        try {
            return supplier.getAsBoolean();
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private static String safeStr(String value) {
        return value == null ? "" : value;
    }

    @FunctionalInterface
    private interface IntSupplier {
        int getAsInt();
    }

    @FunctionalInterface
    private interface BooleanSupplier {
        boolean getAsBoolean();
    }
}
