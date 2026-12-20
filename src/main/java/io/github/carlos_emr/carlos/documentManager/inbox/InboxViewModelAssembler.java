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

        List<InboxPageRowViewModel> rows = new ArrayList<>();
        if (labdocs != null) {
            for (LabResultData data : labdocs) {
                if (data == null) {
                    continue;
                }
                rows.add(toRowViewModel(data, providerNo, logDao));
            }
        }

        boolean endOfResults = rows.isEmpty() && !pageFiltered;
        boolean emptyFirstPage = pageNum <= 0;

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
                emptyFirstPage,
                rows.size(),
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

        String unreadMarker = resolveUnreadMarker(data, providerNo, segmentId, logDao);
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

    private String resolveUnreadMarker(
            LabResultData data, String providerNo, String segmentId, OscarLogDao logDao) {
        if (logDao == null || providerNo == null || providerNo.isBlank() || segmentId.isEmpty()) {
            return "";
        }
        try {
            String type = data.isHRM() ? "hrm" : (data.isDocument() ? "document" : "lab");
            return logDao.hasRead(providerNo, type, segmentId) ? "" : "*";
        } catch (RuntimeException ignored) {
            return "";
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
