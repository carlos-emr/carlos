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
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData.ListingVersions;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData.IncompleteCmlVersionChainException;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.mds.data.CategoryData;
import io.github.carlos_emr.carlos.mds.data.PatientInfo;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Null-safe ViewModel assembler converting the request state of the inbox into immutable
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

    private static final Logger logger = MiscUtils.getLogger();
    private static final String DEFAULT_DATE_SEARCH_TYPE = "serviceObservation";
    private static final String RECEIVED_CREATED_DATE_SEARCH_TYPE = "receivedCreated";

    private final OscarLogDao injectedOscarLogDao;
    private final SystemPreferencesDao injectedSystemPreferencesDao;
    private final PatientLabRoutingDao patientLabRoutingDao;
    private final HRMDocumentToProviderDao hrmDocumentToProviderDao;
    private final ProviderLabRoutingDao providerLabRoutingDao;

    /**
     * No-arg constructor for focused unit tests that do not need DAO collaborators.
     */
    public InboxViewModelAssembler() {
        this(null, null, null, null, null);
    }

    /**
     * Constructor accepting optional explicit read-status and preference collaborators for unit testing.
     *
     * @param oscarLogDao          OscarLogDao optional read-status DAO
     * @param systemPreferencesDao SystemPreferencesDao optional preference DAO
     */
    public InboxViewModelAssembler(OscarLogDao oscarLogDao, SystemPreferencesDao systemPreferencesDao) {
        this(oscarLogDao, systemPreferencesDao, null, null, null);
    }

    /**
     * Primary Spring constructor accepting all inbox assembler collaborators.
     *
     * @param oscarLogDao              OscarLogDao read-status DAO
     * @param systemPreferencesDao     SystemPreferencesDao preference DAO
     * @param patientLabRoutingDao     PatientLabRoutingDao HL7 patient match DAO
     * @param hrmDocumentToProviderDao HRMDocumentToProviderDao HRM acknowledgement count DAO
     * @param providerLabRoutingDao    ProviderLabRoutingDao lab acknowledgement count DAO
     */
    @Autowired
    public InboxViewModelAssembler(
            OscarLogDao oscarLogDao,
            SystemPreferencesDao systemPreferencesDao,
            PatientLabRoutingDao patientLabRoutingDao,
            HRMDocumentToProviderDao hrmDocumentToProviderDao,
            ProviderLabRoutingDao providerLabRoutingDao) {
        this.injectedOscarLogDao = oscarLogDao;
        this.injectedSystemPreferencesDao = systemPreferencesDao;
        this.patientLabRoutingDao = patientLabRoutingDao;
        this.hrmDocumentToProviderDao = hrmDocumentToProviderDao;
        this.providerLabRoutingDao = providerLabRoutingDao;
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

        preloadListFlags(labdocs);
        List<String> markers = unreadMarkers(labdocs, providerNo, logDao, "");
        List<InboxPageRowViewModel> rows = new ArrayList<>();
        if (labdocs != null) {
            int index = 0;
            for (LabResultData data : labdocs) {
                String marker = markers.get(index++);
                if (data != null) {
                    rows.add(toRowViewModelWithUnread(data, coalesce(data.getSegmentID()), marker));
                }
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
        String unreadMarker = resolveUnreadMarker(data, providerNo, segmentId, logDao, "");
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

    /**
     * Preloads patient matches and acknowledgement counts for the rows the two web lists
     * display. Keep the caller's filtering, order and revision selection intact.
     *
     * @param rows visible results, which can include documents and other lab sources
     */
    public void preloadListFlags(List<LabResultData> rows) {
        if (rows == null || rows.isEmpty()) return;
        preloadHl7PatientMatches(rows);
        preloadAckCounts(rows);
    }

    private void preloadHl7PatientMatches(List<LabResultData> rows) {
        Map<Integer, List<LabResultData>> pending = new LinkedHashMap<>();
        for (LabResultData row : rows) {
            if (row == null || row.isMatchedToPatient != null || !LabResultData.HL7TEXT.equals(row.getLabType())) {
                continue;
            }
            Integer id = parseIntOrNull(row.getSegmentID());
            if (id != null) pending.computeIfAbsent(id, ignored -> new ArrayList<>()).add(row);
        }
        if (pending.isEmpty() || patientLabRoutingDao == null) return;
        Map<Integer, Integer> matches;
        try {
            matches = patientLabRoutingDao
                    .findFirstDemographicNosByLabTypeAndLabNos(LabResultData.HL7TEXT, pending.keySet());
        } catch (RuntimeException failure) {
            logger.warn("Unable to preload HL7 patient matches, retrying per report: {}",
                    LogSafe.exceptionTrace(failure));
            return;
        }
        if (matches == null) return;
        pending.forEach((id, reports) -> {
            Integer patient = matches.get(id);
            boolean matched = patient != null && patient != 0;
            reports.forEach(report -> report.isMatchedToPatient = matched);
        });
    }

    /** Read markers in the same order as the Inbox Hub links, using the signed-in provider. */
    public List<String> unreadMarkers(List<LabResultData> items, String providerNo) {
        if (items == null || items.isEmpty()) return List.of();
        // Hub marks an item unread until a successful audit lookup confirms it was read.
        return unreadMarkers(items, providerNo, injectedOscarLogDao, "*");
    }

    private static List<String> unreadMarkers(List<LabResultData> items, String providerNo,
                                              OscarLogDao logDao, String unavailable) {
        if (items == null || items.isEmpty()) return List.of();
        var readByType = preloadReadContentIds(items, providerNo, logDao);
        List<String> markers = new ArrayList<>(items.size());
        for (LabResultData item : items) {
            String id = item == null ? "" : coalesce(item.getSegmentID());
            if (id.isEmpty()) {
                markers.add(unavailable);
                continue;
            }
            Set<String> read = readByType.get(contentTypeOf(item));
            // Retry only the failed type, preserving the original per-row error isolation.
            markers.add(read == null ? resolveUnreadMarker(item, providerNo, id, logDao, unavailable)
                    : read.contains(id) ? "" : "*");
        }
        return markers;
    }

    private static Map<String, Set<String>> preloadReadContentIds(
            List<LabResultData> labdocs, String providerNo, OscarLogDao logDao) {
        if (labdocs == null || labdocs.isEmpty() || logDao == null || providerNo == null || providerNo.isBlank()) {
            return Map.of();
        }
        Map<String, Set<String>> idsByType = new LinkedHashMap<>();
        for (LabResultData data : labdocs) {
            if (data == null) {
                continue;
            }
            String segmentId = coalesce(data.getSegmentID());
            if (segmentId.isEmpty()) {
                continue;
            }
            String type = contentTypeOf(data);
            idsByType.computeIfAbsent(type, ignored -> new LinkedHashSet<>()).add(segmentId);
        }
        if (idsByType.isEmpty()) {
            return Map.of();
        }
        Map<String, Set<String>> readByType = new HashMap<>();
        for (Map.Entry<String, Set<String>> entry : idsByType.entrySet()) {
            try {
                Set<String> readIds = logDao.findReadContentIds(providerNo, entry.getKey(), entry.getValue());
                if (readIds != null) {
                    readByType.put(entry.getKey(), readIds);
                }
            } catch (RuntimeException failure) {
                logger.warn("Unable to preload inbox read status, retrying per item: {}",
                        LogSafe.exceptionTrace(failure));
            }
        }
        return readByType;
    }

    private void preloadAckCounts(List<LabResultData> labdocs) {
        Map<String, List<LabResultData>> pending = new LinkedHashMap<>();
        for (LabResultData row : labdocs) {
            if (row != null && row.getLabType() != null
                    && (!row.hasPreloadedAckCount() || !row.hasPreloadedMultipleAckCount())) {
                pending.computeIfAbsent(row.getLabType(), key -> new ArrayList<>()).add(row);
            }
        }
        pending.forEach(this::preloadAckCountsForType);
    }

    private void preloadAckCountsForType(String type, List<LabResultData> rows) {
        Set<Integer> ids = new LinkedHashSet<>();
        ListingVersions hl7Versions = preloadHl7Versions(type, rows);
        Map<LabResultData, List<Integer>> versions = new IdentityHashMap<>();
        CommonLabResultData labs = null;
        for (LabResultData row : rows) {
            Integer id = parseIntOrNull(row.getSegmentID());
            if (id == null) {
                continue;
            }
            if (!row.hasPreloadedAckCount()) {
                ids.add(id);
            }
            if (!row.hasPreloadedMultipleAckCount()) {
                if (row.isHRM() || row.isDocument()) {
                    row.setMultipleAckCount(-1);
                } else {
                    List<Integer> chain = hl7Versions.ordinaryIds(id);
                    if (chain == null) {
                        if (labs == null) labs = new CommonLabResultData();
                        chain = versionIds(row, labs, hl7Versions, id);
                    }
                    if (chain.size() == 1) {
                        row.setMultipleAckCount(-1);
                    } else if (!chain.isEmpty()) {
                        versions.put(row, chain);
                        ids.addAll(chain);
                    }
                }
            }
        }
        Map<Integer, Integer> counts = loadAckCounts(type, ids);
        if (counts == null) {
            return; // Preserve the lazy, per-row fallback on lookup failure.
        }
        for (LabResultData row : rows) {
            Integer id = parseIntOrNull(row.getSegmentID());
            if (id != null && !row.hasPreloadedAckCount()) {
                row.setAckCount(counts.getOrDefault(id, 0));
            }
        }
        versions.forEach((row, chain) -> row.setMultipleAckCount(
                chain.stream().mapToInt(id -> counts.getOrDefault(id, 0)).sum()));
    }

    private static ListingVersions preloadHl7Versions(String type, List<LabResultData> rows) {
        if (!LabResultData.HL7TEXT.equals(type)) return ListingVersions.EMPTY;
        Set<Integer> ids = new LinkedHashSet<>();
        for (LabResultData row : rows) {
            if (row.hasPreloadedMultipleAckCount()) continue;
            Integer id = parseIntOrNull(row.getSegmentID());
            if (id != null) ids.add(id);
        }
        return Hl7textResultsData.preloadInboxVersions(ids);
    }

    private static List<Integer> versionIds(LabResultData row, CommonLabResultData labs,
                                            ListingVersions hl7Versions, int reportId) {
        try {
            String matching = hl7Versions.specializedHistory(reportId);
            if (matching == null) {
                matching = labs.getMatchingLabs(row.getSegmentID(), row.getLabType());
            }
            if (matching == null) {
                return List.of();
            }
            String[] parts = matching.split(",");
            if (parts.length == 1) {
                row.setMultipleAckCount(-1);
                return List.of();
            }
            List<Integer> ids = new ArrayList<>(parts.length);
            for (String part : parts) {
                Integer id = parseIntOrNull(part);
                if (id == null) {
                    return List.of();
                }
                ids.add(id);
            }
            return ids;
        } catch (IncompleteCmlVersionChainException unavailable) {
            logger.warn("CML acknowledgement history is incomplete, aggregate count withheld");
            row.markMultipleAckCountUnavailable();
        } catch (RuntimeException failure) {
            logger.warn("Unable to preload inbox versions, retrying per item: {}", LogSafe.exceptionTrace(failure));
        }
        return List.of();
    }

    private Map<Integer, Integer> loadAckCounts(String type, Set<Integer> ids) {
        if (ids.isEmpty()) {
            return null;
        }
        try {
            if (LabResultData.HRM.equals(type)) {
                return hrmDocumentToProviderDao == null ? null : hrmDocumentToProviderDao.countSignedByHrmDocumentIds(ids);
            }
            return providerLabRoutingDao == null ? null : providerLabRoutingDao.countByLabNosAndTypeAndStatus(ids, type, "A");
        } catch (RuntimeException failure) {
            logger.warn("Unable to preload inbox acknowledgement counts, retrying per item: {}",
                    LogSafe.exceptionTrace(failure));
            return null;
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
        if (data.isHRM()) return "hrm";
        return data.isDocument() ? "document" : "lab";
    }

    private static String resolveUnreadMarker(
            LabResultData data, String providerNo, String segmentId, OscarLogDao logDao, String unavailable) {
        if (logDao == null || providerNo == null || providerNo.isBlank() || segmentId.isEmpty()) {
            return unavailable;
        }
        try {
            return logDao.hasRead(providerNo, contentTypeOf(data), segmentId) ? "" : "*";
        } catch (RuntimeException failure) {
            logger.warn("Unable to read inbox item status ({})", failure.getClass().getSimpleName());
            return unavailable;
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
        return injectedOscarLogDao;
    }

    private SystemPreferencesDao resolveOptionalSystemPreferencesDao() {
        return injectedSystemPreferencesDao;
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
        } catch (RuntimeException failure) {
            logger.warn("Unable to read an inbox count, using the display default ({})", failure.getClass().getSimpleName());
            return fallback;
        }
    }

    private static boolean safeBoolean(BooleanSupplierWithException supplier) {
        try {
            return supplier.getAsBoolean();
        } catch (RuntimeException failure) {
            logger.warn("Unable to read an inbox flag, using the display default ({})", failure.getClass().getSimpleName());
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
