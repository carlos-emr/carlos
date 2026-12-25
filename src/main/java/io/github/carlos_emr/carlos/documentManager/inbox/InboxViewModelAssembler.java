/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.documentManager.inbox;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.mds.data.CategoryData;
import io.github.carlos_emr.carlos.mds.data.PatientInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Null-safe MVC ViewModel assembler converting inbox action state into immutable
 * {@link InboxIndexViewModel} and {@link InboxPageViewModel} snapshots for
 * {@code Index.jsp} and {@code Page.jsp}.
 *
 * <p>Optional Spring collaborators ({@link OscarLogDao}, {@link SystemPreferencesDao})
 * are resolved lazily and tolerated when absent in minimal unit-test contexts. This
 * assembler never invokes additional {@code SecurityInfoManager} checks.</p>
 *
 * @since 2026-12-19
 */
@Service
public class InboxViewModelAssembler {

    private static final String DEFAULT_DATE_SEARCH_TYPE = "serviceObservation";
    private static final String RECEIVED_CREATED_DATE_SEARCH_TYPE = "receivedCreated";

    private final OscarLogDao injectedOscarLogDao;
    private final SystemPreferencesDao injectedSystemPreferencesDao;

    /**
     * Default no-argument constructor for Spring instantiation and direct action fallback.
     */
    public InboxViewModelAssembler() {
        this(null, null);
    }

    /**
     * Constructor accepting optional explicit collaborators for focused unit testing.
     *
     * @param oscarLogDao          OscarLogDao optional read-status DAO
     * @param systemPreferencesDao SystemPreferencesDao optional preference DAO
     */
    public InboxViewModelAssembler(OscarLogDao oscarLogDao, SystemPreferencesDao systemPreferencesDao) {
        this.injectedOscarLogDao = oscarLogDao;
        this.injectedSystemPreferencesDao = systemPreferencesDao;
    }

    /**
     * Assembles an immutable {@link InboxIndexViewModel} for {@code Index.jsp}.
     *
     * @param request             HttpServletRequest current request (nullable)
     * @param categoryData        CategoryData populated sidebar totals (nullable)
     * @param providerNo          String authenticated provider number
     * @param searchProviderNo    String target inbox provider filter
     * @param ackStatus           String acknowledgment status filter
     * @param abnormalStatus      String abnormal filter value
     * @param patientFirstName    String patient first-name filter
     * @param patientLastName     String patient last-name filter
     * @param patientHealthNumber String patient health-number filter
     * @param startDate           String start-date string
     * @param endDate             String end-date string
     * @return InboxIndexViewModel immutable ViewModel snapshot
     * @since 2026-12-19
     */
    public InboxIndexViewModel buildIndexViewModel(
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
            String endDate) {
        String safeAbnormal = (abnormalStatus == null || abnormalStatus.isBlank()) ? "all" : abnormalStatus;
        int selectedCategory = resolveSelectedCategory(safeAbnormal);
        String activeCategoryKind = resolveCategoryKind(safeAbnormal);

        String demographicNo = request != null ? coalesce(request.getParameter("demographicNo")) : "";
        String lnameParam = request != null ? request.getParameter("lname") : null;
        String fnameParam = request != null ? request.getParameter("fname") : null;
        String hnumParam = request != null ? request.getParameter("hnum") : null;
        Boolean isListViewParam = parseNullableBoolean(request != null ? request.getParameter("isListView") : null);
        boolean incomplete = request != null && Boolean.TRUE.equals(request.getAttribute("inboxDocumentsIncomplete"));

        String contextPath = request != null && request.getContextPath() != null ? request.getContextPath() : "";
        String baseHref = contextPath + "/documentManager/inboxManage";

        CarlosProperties props = CarlosProperties.getInstance();
        boolean legacyUpload = props.getBooleanProperty("legacy_document_upload_enabled", "true");
        boolean bcRegion = "BC".equalsIgnoreCase(props.getProperty("billregion", ""));

        int totalNumDocs = 0;
        int totalDocs = 0;
        int totalLabs = 0;
        int normalCount = 0;
        int abnormalCount = 0;
        int unmatchedDocs = 0;
        int unmatchedLabs = 0;
        int unmatchedHrms = 0;
        long categoryDigest = 0L;
        List<InboxIndexViewModel.PatientSidebarEntry> patientEntries = new ArrayList<>();

        if (categoryData != null) {
            totalNumDocs = safeCount(categoryData::getTotalNumDocs);
            totalDocs = safeCount(categoryData::getTotalDocs);
            totalLabs = safeCount(categoryData::getTotalLabs);
            normalCount = safeCount(categoryData::getNormalCount);
            abnormalCount = safeCount(categoryData::getAbnormalCount);
            unmatchedDocs = safeCount(categoryData::getUnmatchedDocs);
            unmatchedLabs = safeCount(categoryData::getUnmatchedLabs);
            unmatchedHrms = safeCount(categoryData::getUnmatchedHRMCount);
            Long hash = safeCategoryHash(categoryData);
            categoryDigest = hash != null ? hash : 0L;

            List<PatientInfo> rawPatients = safePatientList(categoryData);
            for (PatientInfo info : rawPatients) {
                if (info == null) {
                    continue;
                }
                patientEntries.add(new InboxIndexViewModel.PatientSidebarEntry(
                        info.getId(),
                        info.getLastName(),
                        info.getFirstName(),
                        info.getDocCount(),
                        info.getLabCount(),
                        info.getHrmCount()));
            }
        }

        int unmatchedTotal = unmatchedDocs + unmatchedLabs + unmatchedHrms;

        return new InboxIndexViewModel(
                providerNo,
                searchProviderNo,
                demographicNo,
                ackStatus,
                safeAbnormal,
                patientFirstName,
                patientLastName,
                patientHealthNumber,
                startDate,
                endDate,
                selectedCategory,
                demographicNo,
                activeCategoryKind,
                isListViewParam,
                incomplete,
                legacyUpload,
                bcRegion,
                baseHref,
                lnameParam,
                fnameParam,
                hnumParam,
                totalNumDocs,
                totalDocs,
                totalLabs,
                normalCount,
                abnormalCount,
                unmatchedTotal,
                unmatchedDocs,
                unmatchedLabs,
                unmatchedHrms,
                categoryDigest,
                patientEntries);
    }

    /**
     * Assembles an immutable {@link InboxPageViewModel} for {@code Page.jsp}.
     *
     * @param request                  HttpServletRequest current request (nullable)
     * @param labdocs                  List of hydrated {@link LabResultData} rows
     * @param pageNum                  int zero-indexed page number
     * @param pageSize                 int configured page size
     * @param providerNo               String authenticated provider number
     * @param searchProviderNo         String target inbox provider filter
     * @param ackStatus                String acknowledgment status filter
     * @param inboxDocumentsIncomplete boolean true when document rows were omitted
     * @param pageFiltered             boolean true when all rows on this page were filtered out
     * @return InboxPageViewModel immutable ViewModel snapshot
     * @since 2026-12-19
     */
    public InboxPageViewModel buildPageViewModel(
            HttpServletRequest request,
            List<LabResultData> labdocs,
            int pageNum,
            int pageSize,
            String providerNo,
            String searchProviderNo,
            String ackStatus,
            boolean inboxDocumentsIncomplete,
            boolean pageFiltered) {
        String rawListView = request != null ? request.getParameter("isListView") : null;
        boolean isListView = !"false".equalsIgnoreCase(rawListView);

        String dateSearchType = resolveDateSearchType();
        OscarLogDao logDao = resolveOptionalOscarLogDao();

        preloadAckCounts(labdocs);
        java.util.Map<String, java.util.Set<String>> readIdsByType =
                preloadReadContentIds(labdocs, providerNo, logDao);

        List<InboxPageRowViewModel> rows = new ArrayList<>();
        if (labdocs != null) {
            for (LabResultData data : labdocs) {
                if (data == null) {
                    continue;
                }
                rows.add(toRowViewModel(data, providerNo, readIdsByType));
            }
        }

        boolean endOfResults = rows.isEmpty() && !pageFiltered;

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
                endOfResults,
                rows);
    }

    /**
     * Maps a single {@link LabResultData} entry to an immutable {@link InboxPageRowViewModel}.
     *
     * @param data       LabResultData source row
     * @param providerNo String authenticated provider number for unread indicator lookup
     * @param logDao     OscarLogDao optional audit log DAO
     * @return InboxPageRowViewModel immutable row representation
     */
    InboxPageRowViewModel toRowViewModel(LabResultData data, String providerNo, OscarLogDao logDao) {
        String segmentId = coalesce(data.getSegmentID());
        String unreadMarker = resolveUnreadMarker(data, providerNo, segmentId, logDao);
        return toRowViewModelWithUnread(data, segmentId, unreadMarker);
    }

    private InboxPageRowViewModel toRowViewModel(
            LabResultData data, String providerNo, java.util.Map<String, java.util.Set<String>> readIdsByType) {
        String segmentId = coalesce(data.getSegmentID());
        String unreadMarker = resolveUnreadMarkerFromBatch(data, providerNo, segmentId, readIdsByType);
        return toRowViewModelWithUnread(data, segmentId, unreadMarker);
    }

    private InboxPageRowViewModel toRowViewModelWithUnread(
            LabResultData data, String segmentId, String unreadMarker) {
        String labType = coalesce(data.getLabType());
        String acknowledgedStatus = coalesce(data.getAcknowledgedStatus());
        String patientName = coalesce(data.getPatientName());
        String sex = coalesce(data.getSex());
        boolean abnormal = data.isAbnormal();
        boolean matchedToPatient = safeBoolean(data::isMatchedToPatient);
        String label = coalesce(data.getLabel());
        String dateDisplay = coalesce(data.getDateTime());
        String sortDateIso = formatSortDate(data.getDateObj(), dateDisplay);
        String requestingClient = coalesce(data.getRequestingClient());
        String rawDiscipline = coalesce(data.getDiscipline());
        String disciplineDisplay = coalesce(data.getDisciplineDisplayString());
        String reportStatus = coalesce(data.getReportStatus());
        int ackCount = safeCount(data::getAckCount, 0);
        int multipleAckCount = safeCount(data::getMultipleAckCount, -1);
        boolean multipleAckUnavailable = safeBoolean(data::isMultipleAckCountUnavailable);

        boolean isDoc = data.isDocument();
        String rowName = isDoc ? "scannedDoc" : "HL7lab";
        String rowCssClass = (abnormal ? "AbnormalRes" : "NormalRes")
                + (matchedToPatient ? "" : " UnassignedRes");

        InboxPageRowViewModel.ItemKind itemKind = classifyItemKind(data, rawDiscipline);
        String duplicateIdsCsv = joinDuplicateIds(data.getDuplicateLabIds());

        return new InboxPageRowViewModel(
                segmentId,
                labType,
                acknowledgedStatus,
                patientName,
                sex,
                abnormal,
                matchedToPatient,
                label,
                dateDisplay,
                sortDateIso,
                requestingClient,
                disciplineDisplay,
                rawDiscipline,
                reportStatus,
                ackCount,
                multipleAckCount,
                multipleAckUnavailable,
                rowName,
                rowCssClass,
                unreadMarker,
                itemKind,
                duplicateIdsCsv);
    }

    private java.util.Map<String, java.util.Set<String>> preloadReadContentIds(
            List<LabResultData> labdocs, String providerNo, OscarLogDao logDao) {
        if (labdocs == null || labdocs.isEmpty() || logDao == null || providerNo == null || providerNo.isBlank()) {
            return null;
        }
        java.util.Map<String, java.util.Set<String>> idsByType = new java.util.LinkedHashMap<>();
        for (LabResultData data : labdocs) {
            if (data == null) {
                continue;
            }
            String segmentId = coalesce(data.getSegmentID());
            if (segmentId.isEmpty()) {
                continue;
            }
            String type = contentTypeOf(data);
            idsByType.computeIfAbsent(type, ignored -> new java.util.LinkedHashSet<>()).add(segmentId);
        }
        if (idsByType.isEmpty()) {
            return java.util.Collections.emptyMap();
        }
        java.util.Map<String, java.util.Set<String>> readByType = new java.util.HashMap<>();
        for (java.util.Map.Entry<String, java.util.Set<String>> entry : idsByType.entrySet()) {
            try {
                java.util.Set<String> readIds = logDao.findReadContentIds(providerNo, entry.getKey(), entry.getValue());
                readByType.put(entry.getKey(), readIds != null ? readIds : java.util.Set.of());
            } catch (RuntimeException ignored) {
                // Omit key so resolveUnreadMarkerFromBatch returns "" matching single-row error handling.
            }
        }
        return readByType;
    }

    private void preloadAckCounts(List<LabResultData> labdocs) {
        if (labdocs == null || labdocs.isEmpty()) {
            return;
        }
        boolean anyMissingAck = false;
        boolean anyMissingMultiAck = false;
        for (LabResultData data : labdocs) {
            if (data == null) {
                continue;
            }
            if (!data.hasPreloadedAckCount()) {
                anyMissingAck = true;
            }
            if (!data.hasPreloadedMultipleAckCount()) {
                anyMissingMultiAck = true;
            }
        }
        if (!anyMissingAck && !anyMissingMultiAck) {
            return;
        }

        io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao routingDao =
                resolveOptionalProviderLabRoutingDao();
        io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao hrmDao =
                resolveOptionalHrmDocumentToProviderDao();

        java.util.Set<Integer> hrmIds = new java.util.LinkedHashSet<>();
        java.util.Map<String, java.util.Set<Integer>> routingIdsByType = new java.util.LinkedHashMap<>();
        java.util.Map<LabResultData, List<Integer>> multiVersionIdsByRow = new java.util.IdentityHashMap<>();
        io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData commonLabData = null;

        for (LabResultData data : labdocs) {
            if (data == null) {
                continue;
            }
            Integer segId = parseIntOrNull(data.getSegmentID());
            if (data.isHRM()) {
                if (!data.hasPreloadedAckCount() && segId != null) {
                    hrmIds.add(segId);
                }
                if (!data.hasPreloadedMultipleAckCount()) {
                    data.setMultipleAckCount(-1);
                }
            } else if (data.isDocument()) {
                String labType = data.getLabType();
                if (!data.hasPreloadedAckCount() && segId != null && labType != null) {
                    routingIdsByType.computeIfAbsent(labType, ignored -> new java.util.LinkedHashSet<>()).add(segId);
                }
                if (!data.hasPreloadedMultipleAckCount()) {
                    data.setMultipleAckCount(-1);
                }
            } else {
                String labType = data.getLabType();
                if (labType == null) {
                    continue;
                }
                if (!data.hasPreloadedAckCount() && segId != null) {
                    routingIdsByType.computeIfAbsent(labType, ignored -> new java.util.LinkedHashSet<>()).add(segId);
                }
                if (!data.hasPreloadedMultipleAckCount() && routingDao != null && data.getSegmentID() != null) {
                    if (commonLabData == null) {
                        commonLabData = new io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData();
                    }
                    try {
                        String matching = commonLabData.getMatchingLabs(data.getSegmentID(), labType);
                        if (matching != null) {
                            String[] parts = matching.split(",");
                            if (parts.length == 1) {
                                data.setMultipleAckCount(-1);
                            } else {
                                List<Integer> versionIds = new ArrayList<>(parts.length);
                                boolean allNumeric = true;
                                for (String part : parts) {
                                    Integer parsed = parseIntOrNull(part);
                                    if (parsed == null) {
                                        allNumeric = false;
                                        break;
                                    }
                                    versionIds.add(parsed);
                                }
                                if (allNumeric) {
                                    routingIdsByType
                                            .computeIfAbsent(labType, ignored -> new java.util.LinkedHashSet<>())
                                            .addAll(versionIds);
                                    multiVersionIdsByRow.put(data, versionIds);
                                }
                            }
                        }
                    } catch (io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData.IncompleteCmlVersionChainException unavailable) {
                        data.markMultipleAckCountUnavailable();
                    } catch (RuntimeException ignored) {
                        // Leave unset for safeCount fallback.
                    }
                }
            }
        }

        java.util.Map<Integer, Integer> hrmAckCounts = null;
        if (!hrmIds.isEmpty() && hrmDao != null) {
            try {
                hrmAckCounts = hrmDao.countSignedByHrmDocumentIds(hrmIds);
            } catch (RuntimeException ignored) {
                hrmAckCounts = null;
            }
        }

        java.util.Map<String, java.util.Map<Integer, Integer>> routingAckCountsByType = new java.util.HashMap<>();
        if (routingDao != null) {
            for (java.util.Map.Entry<String, java.util.Set<Integer>> entry : routingIdsByType.entrySet()) {
                if (entry.getValue().isEmpty()) {
                    continue;
                }
                try {
                    java.util.Map<Integer, Integer> counts = routingDao.countByLabNosAndTypeAndStatus(
                            entry.getValue(), entry.getKey(), "A");
                    if (counts != null) {
                        routingAckCountsByType.put(entry.getKey(), counts);
                    }
                } catch (RuntimeException ignored) {
                    // Leave unset for lazy fallback.
                }
            }
        }

        for (LabResultData data : labdocs) {
            if (data == null) {
                continue;
            }
            Integer segId = parseIntOrNull(data.getSegmentID());
            if (!data.hasPreloadedAckCount() && segId != null) {
                if (data.isHRM()) {
                    if (hrmAckCounts != null) {
                        data.setAckCount(hrmAckCounts.getOrDefault(segId, 0));
                    }
                } else {
                    String labType = data.getLabType();
                    java.util.Map<Integer, Integer> counts =
                            labType == null ? null : routingAckCountsByType.get(labType);
                    if (counts != null) {
                        data.setAckCount(counts.getOrDefault(segId, 0));
                    }
                }
            }
            if (!data.hasPreloadedMultipleAckCount()) {
                List<Integer> versionIds = multiVersionIdsByRow.get(data);
                String labType = data.getLabType();
                java.util.Map<Integer, Integer> counts =
                        labType == null ? null : routingAckCountsByType.get(labType);
                if (versionIds != null && counts != null) {
                    int total = 0;
                    for (Integer versionId : versionIds) {
                        total += counts.getOrDefault(versionId, 0);
                    }
                    data.setMultipleAckCount(total);
                }
            }
        }
    }

    private InboxPageRowViewModel.ItemKind classifyItemKind(LabResultData data, String rawDiscipline) {
        if (data.isDocument()) {
            return InboxPageRowViewModel.ItemKind.DOCUMENT;
        }
        if (data.isHRM()) {
            return InboxPageRowViewModel.ItemKind.HRM;
        }
        if (data.isMDS()) {
            return InboxPageRowViewModel.ItemKind.MDS;
        }
        if (data.isCML()) {
            return InboxPageRowViewModel.ItemKind.CML;
        }
        if (data.isHL7TEXT()) {
            if ("REF_I12".equals(rawDiscipline)) {
                return InboxPageRowViewModel.ItemKind.HL7_REF_I12;
            }
            return InboxPageRowViewModel.ItemKind.HL7_TEXT;
        }
        return InboxPageRowViewModel.ItemKind.BC_LAB;
    }

    private static String contentTypeOf(LabResultData data) {
        return data.isHRM() ? "hrm" : (data.isDocument() ? "document" : "lab");
    }

    private String resolveUnreadMarkerFromBatch(
            LabResultData data,
            String providerNo,
            String segmentId,
            java.util.Map<String, java.util.Set<String>> readIdsByType) {
        if (readIdsByType == null || providerNo == null || providerNo.isBlank() || segmentId.isEmpty()) {
            return "";
        }
        java.util.Set<String> readIds = readIdsByType.get(contentTypeOf(data));
        if (readIds == null) {
            return "";
        }
        return readIds.contains(segmentId) ? "" : "*";
    }

    private String resolveUnreadMarker(
            LabResultData data, String providerNo, String segmentId, OscarLogDao logDao) {
        if (logDao == null || providerNo == null || providerNo.isBlank() || segmentId.isEmpty()) {
            return "";
        }
        try {
            return logDao.hasRead(providerNo, contentTypeOf(data), segmentId) ? "" : "*";
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    private static Integer parseIntOrNull(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        try {
            return Integer.valueOf(trimmed);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private String resolveDateSearchType() {
        SystemPreferencesDao dao = resolveOptionalSystemPreferencesDao();
        if (dao == null) {
            return DEFAULT_DATE_SEARCH_TYPE;
        }
        try {
            SystemPreferences pref = dao.findPreferenceByName(
                    SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType);
            if (pref != null && RECEIVED_CREATED_DATE_SEARCH_TYPE.equals(pref.getValue())) {
                return RECEIVED_CREATED_DATE_SEARCH_TYPE;
            }
        } catch (RuntimeException ignored) {
            return DEFAULT_DATE_SEARCH_TYPE;
        }
        return DEFAULT_DATE_SEARCH_TYPE;
    }

    private OscarLogDao resolveOptionalOscarLogDao() {
        if (injectedOscarLogDao != null) {
            return injectedOscarLogDao;
        }
        try {
            return SpringUtils.getBean(OscarLogDao.class);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private SystemPreferencesDao resolveOptionalSystemPreferencesDao() {
        if (injectedSystemPreferencesDao != null) {
            return injectedSystemPreferencesDao;
        }
        try {
            return SpringUtils.getBean(SystemPreferencesDao.class);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao resolveOptionalProviderLabRoutingDao() {
        try {
            return SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao.class);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao
            resolveOptionalHrmDocumentToProviderDao() {
        try {
            return SpringUtils.getBean(
                    io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao.class);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static int resolveSelectedCategory(String abnormalStatus) {
        if ("normalOnly".equals(abnormalStatus)) {
            return 4;
        }
        if ("abnormalOnly".equals(abnormalStatus)) {
            return 5;
        }
        return 1;
    }

    private static String resolveCategoryKind(String abnormalStatus) {
        if ("normalOnly".equals(abnormalStatus)) {
            return "normal";
        }
        if ("abnormalOnly".equals(abnormalStatus)) {
            return "abnormal";
        }
        return "all";
    }

    private static Boolean parseNullableBoolean(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        if ("true".equalsIgnoreCase(raw.trim())) {
            return Boolean.TRUE;
        }
        if ("false".equalsIgnoreCase(raw.trim())) {
            return Boolean.FALSE;
        }
        return null;
    }

    private static String formatSortDate(Date dateObj, String fallback) {
        if (dateObj == null) {
            return fallback;
        }
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(dateObj);
    }

    private static String joinDuplicateIds(List<Integer> ids) {
        if (ids == null || ids.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Integer id : ids) {
            if (id == null) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(id);
        }
        return sb.toString();
    }

    private static int safeCount(IntSupplierWithException supplier) {
        return safeCount(supplier, 0);
    }

    private static int safeCount(IntSupplierWithException supplier, int fallback) {
        try {
            return supplier.getAsInt();
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private static boolean safeBoolean(BooleanSupplierWithException supplier) {
        try {
            return supplier.getAsBoolean();
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private static Long safeCategoryHash(CategoryData categoryData) {
        try {
            return categoryData.getCategoryHash();
        } catch (RuntimeException ignored) {
            return 0L;
        }
    }

    private static List<PatientInfo> safePatientList(CategoryData categoryData) {
        try {
            List<PatientInfo> list = categoryData.getPatientList();
            return list == null ? List.of() : list;
        } catch (RuntimeException ignored) {
            return List.of();
        }
    }

    private static String coalesce(String value) {
        return value == null ? "" : value;
    }

    @FunctionalInterface
    private interface IntSupplierWithException {
        int getAsInt();
    }

    @FunctionalInterface
    private interface BooleanSupplierWithException {
        boolean getAsBoolean();
    }
}
