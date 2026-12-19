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
package io.github.carlos_emr.carlos.documentManager.inbox;

import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.DateSearchType;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.documentManager.inbox.InboxIndexViewModel.PatientSidebarEntry;
import io.github.carlos_emr.carlos.documentManager.inbox.InboxPageRowViewModel.ItemKind;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.mds.data.CategoryData;
import io.github.carlos_emr.carlos.mds.data.PatientInfo;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.CarlosProperties;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Assembles immutable ViewModels for the {@code oscarMDS} inbox shell and content fragment.
 *
 * <p>Intentionally retains a public no-arg constructor with no required {@code @Autowired}
 * multi-argument constructor, resolves optional {@link OscarLogDao} and
 * {@link SystemPreferencesDao} lazily with safe fallbacks, remains null-safe when
 * {@link LoggedInInfo} is absent, and performs no additional authorization checks.</p>
 *
 * @since 2026-12-19
 */
@Service
public class InboxViewModelAssembler {

    private static final int CATEGORY_ALL = 1;
    private static final int CATEGORY_NORMAL = 4;
    private static final int CATEGORY_ABNORMAL = 5;
    private static final int CATEGORY_PATIENT_SUB = 7;

    private static final DateTimeFormatter ISO_LOCAL_DATE_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT);

    private final OscarLogDao injectedOscarLogDao;
    private final SystemPreferencesDao injectedSystemPreferencesDao;

    /**
     * Public no-arg constructor for Spring and direct instantiation.
     */
    public InboxViewModelAssembler() {
        this.injectedOscarLogDao = null;
        this.injectedSystemPreferencesDao = null;
    }

    /**
     * Package-private constructor for unit tests supplying explicit optional DAOs.
     */
    InboxViewModelAssembler(OscarLogDao oscarLogDao, SystemPreferencesDao systemPreferencesDao) {
        this.injectedOscarLogDao = oscarLogDao;
        this.injectedSystemPreferencesDao = systemPreferencesDao;
    }

    /**
     * Builds the immutable {@link InboxIndexViewModel} for {@code Index.jsp}.
     *
     * @param request          HttpServletRequest current servlet request
     * @param providerNo       String authenticated provider number
     * @param searchProviderNo String target search-provider number
     * @param ackStatus        String normalized acknowledgment status filter
     * @param abnormalStatus   String normalized abnormal status filter
     * @param patientFirstName String normalized first-name filter
     * @param patientLastName  String normalized last-name filter
     * @param patientHealthNum String normalized health-number filter
     * @param startDate        String start date parameter
     * @param endDate          String end date parameter
     * @param categoryData     CategoryData populated category summary
     * @return InboxIndexViewModel assembled shell ViewModel
     */
    public InboxIndexViewModel assembleIndexViewModel(
            HttpServletRequest request,
            String providerNo,
            String searchProviderNo,
            String ackStatus,
            String abnormalStatus,
            String patientFirstName,
            String patientLastName,
            String patientHealthNum,
            String startDate,
            String endDate,
            CategoryData categoryData) {
        String demographicNo = request != null ? request.getParameter("demographicNo") : null;
        int selectedCategory = resolveSelectedCategory(
                abnormalStatus, request != null ? request.getParameter("selectedCategory") : null);
        String selectedCategoryPatient = nonNull(request != null ? request.getParameter("selectedCategoryPatient") : null);
        String selectedCategoryType = nonNull(request != null ? request.getParameter("selectedCategoryType") : null);
        Boolean isListViewParam = parseOptionalBoolean(request != null ? request.getParameter("isListView") : null);
        boolean inboxDocumentsIncomplete = request != null
                && Boolean.TRUE.equals(request.getAttribute("inboxDocumentsIncomplete"));

        CarlosProperties props = CarlosProperties.getInstance();
        boolean legacyUploadEnabled = props.getBooleanProperty("legacy_document_upload_enabled", "true");
        boolean bcRegion = props.isBritishColumbiaBillingRegion();
        String baseHref = buildBaseHref(request);

        String lnameParam = request != null ? request.getParameter("lname") : null;
        String fnameParam = request != null ? request.getParameter("fname") : null;
        String hnumParam = request != null ? request.getParameter("hnum") : null;

        int totalNumDocs = categoryData != null ? safeInt(categoryData::getTotalNumDocs) : 0;
        int totalDocs = categoryData != null ? safeInt(categoryData::getTotalDocs) : 0;
        int totalLabs = categoryData != null ? safeInt(categoryData::getTotalLabs) : 0;
        int normalCount = categoryData != null ? safeInt(categoryData::getNormalCount) : 0;
        int abnormalCount = categoryData != null ? safeInt(categoryData::getAbnormalCount) : 0;
        int unmatchedDocs = categoryData != null ? safeInt(categoryData::getUnmatchedDocs) : 0;
        int unmatchedLabs = categoryData != null ? safeInt(categoryData::getUnmatchedLabs) : 0;
        int unmatchedHrms = categoryData != null ? safeInt(categoryData::getUnmatchedHRMCount) : 0;
        int unmatchedTotal = unmatchedDocs + unmatchedLabs + unmatchedHrms;
        long categoryHash = categoryData != null ? safeLong(categoryData::getCategoryHash) : 0L;

        List<PatientSidebarEntry> patientEntries = new ArrayList<>();
        if (categoryData != null) {
            List<PatientInfo> rawPatients = safePatientList(categoryData);
            for (PatientInfo info : rawPatients) {
                if (info == null) {
                    continue;
                }
                int docs = info.getDocCount();
                int labs = info.getLabCount();
                int hrms = info.getHrmCount();
                patientEntries.add(new PatientSidebarEntry(
                        info.getId(),
                        info.toString(),
                        docs + labs,
                        docs,
                        labs,
                        hrms));
            }
        }

        return new InboxIndexViewModel(
                nonNull(providerNo),
                nonNull(searchProviderNo),
                demographicNo,
                nonNull(ackStatus),
                nonNull(abnormalStatus),
                nonNull(patientFirstName),
                nonNull(patientLastName),
                nonNull(patientHealthNum),
                nonNull(startDate),
                nonNull(endDate),
                selectedCategory,
                selectedCategoryPatient,
                selectedCategoryType,
                isListViewParam,
                inboxDocumentsIncomplete,
                legacyUploadEnabled,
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
                categoryHash,
                patientEntries);
    }

    /**
     * Builds the immutable {@link InboxPageViewModel} for {@code Page.jsp}.
     *
     * @param request                  HttpServletRequest current servlet request
     * @param loggedInInfo             LoggedInInfo optional authenticated session info
     * @param pageNum                  int zero-based page number
     * @param pageSize                 Integer page size
     * @param providerNo               String authenticated provider number
     * @param searchProviderNo         String target search-provider number
     * @param ackStatus                String normalized acknowledgment status filter
     * @param inboxDocumentsIncomplete boolean whether any document rows were omitted
     * @param pageFiltered             boolean whether all rows on this page were filtered/omitted
     * @param labdocs                  List of loaded {@link LabResultData} rows
     * @return InboxPageViewModel assembled page-fragment ViewModel
     */
    public InboxPageViewModel assemblePageViewModel(
            HttpServletRequest request,
            LoggedInInfo loggedInInfo,
            int pageNum,
            Integer pageSize,
            String providerNo,
            String searchProviderNo,
            String ackStatus,
            boolean inboxDocumentsIncomplete,
            boolean pageFiltered,
            List<LabResultData> labdocs) {
        boolean isListView = request != null && Boolean.parseBoolean(request.getParameter("isListView"));
        String dateSearchType = resolveDateSearchMode();
        String curUserNo = resolveCurrentUserNo(loggedInInfo, providerNo);
        OscarLogDao oscarLogDao = resolveOptionalOscarLogDao();

        List<InboxPageRowViewModel> rows = new ArrayList<>();
        if (labdocs != null) {
            for (LabResultData result : labdocs) {
                if (result != null) {
                    rows.add(buildRowViewModel(result, curUserNo, oscarLogDao));
                }
            }
        }

        boolean showNoMoreItems = rows.isEmpty() && !pageFiltered;
        boolean noMoreItemsFirstPage = pageNum == 0;

        return new InboxPageViewModel(
                isListView,
                pageNum,
                pageSize,
                nonNull(providerNo),
                nonNull(searchProviderNo),
                nonNull(ackStatus),
                inboxDocumentsIncomplete,
                pageFiltered,
                dateSearchType,
                showNoMoreItems,
                noMoreItemsFirstPage,
                rows.size(),
                rows);
    }

    private InboxPageRowViewModel buildRowViewModel(
            LabResultData result,
            String curUserNo,
            OscarLogDao oscarLogDao) {
        String segmentId = nonNull(result.getSegmentID());
        String labType = nonNull(result.getLabType());
        String acknowledgedStatus = nonNull(result.getAcknowledgedStatus());
        String patientName = nonNull(result.getPatientName());
        String sex = nonNull(result.getSex());
        boolean abnormal = safeIsAbnormal(result);
        boolean matchedToPatient = safeIsMatchedToPatient(result);
        String label = nonNull(result.getLabel());

        String dateTime = nonNull(result.getDateTime());
        String lastUpdateDate = nonNull(result.getLastUpdateDate());
        String dateDisplay = result.isDocument() && !lastUpdateDate.isEmpty()
                ? dateTime + " / " + lastUpdateDate
                : dateTime;
        String sortDateIso = computeSortDateIso(result, dateTime);

        String requestingClient = nonNull(result.getRequestingClient());
        String rawDiscipline = nonNull(safeGetDiscipline(result));
        String disciplineDisplay = result.isDocument()
                ? normalizeDocumentDiscipline(rawDiscipline)
                : nonNull(safeGetDisciplineDisplay(result));
        String reportStatus = nonNull(result.getReportStatus());

        int ackCount = safeAckCount(result);
        int multipleAckCount = -1;
        boolean multipleAckCountUnavailable = false;
        try {
            multipleAckCount = result.getMultipleAckCount();
            multipleAckCountUnavailable = result.isMultipleAckCountUnavailable();
        } catch (RuntimeException ignored) {
            multipleAckCount = -1;
            multipleAckCountUnavailable = false;
        }

        String rowName = result.isDocument() ? "scannedDoc" : "HL7lab";
        String rowCssClass = (abnormal ? "AbnormalRes" : "NormalRes")
                + " "
                + (matchedToPatient ? "AssignedRes" : "UnassignedRes");

        String unreadMarker = computeUnreadMarker(result, segmentId, curUserNo, oscarLogDao);
        ItemKind itemKind = classifyItemKind(result, rawDiscipline);
        String duplicateLabIdsCsv = joinDuplicateLabIds(result.getDuplicateLabIds());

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
                multipleAckCountUnavailable,
                rowName,
                rowCssClass,
                unreadMarker,
                itemKind,
                duplicateLabIdsCsv);
    }

    private static int resolveSelectedCategory(String abnormalStatus, String rawSelectedCategory) {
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
            int parsed = Integer.parseInt(rawSelectedCategory.trim());
            if (parsed >= CATEGORY_ALL && parsed <= CATEGORY_PATIENT_SUB) {
                return parsed;
            }
        } catch (NumberFormatException ignored) {
            // Fall back to CATEGORY_ALL on malformed parameter.
        }
        return CATEGORY_ALL;
    }

    private static Boolean parseOptionalBoolean(String rawValue) {
        if (rawValue == null) {
            return null;
        }
        return Boolean.valueOf(Boolean.parseBoolean(rawValue.trim()));
    }

    private static String buildBaseHref(HttpServletRequest request) {
        if (request == null) {
            return "/";
        }
        String scheme = nonNull(request.getScheme());
        String serverName = nonNull(request.getServerName());
        int serverPort = request.getServerPort();
        String contextPath = nonNull(request.getContextPath());
        if (scheme.isEmpty() || serverName.isEmpty()) {
            return contextPath.endsWith("/") ? contextPath : contextPath + "/";
        }
        return scheme + "://" + serverName + ":" + serverPort + contextPath + "/";
    }

    private String resolveDateSearchMode() {
        SystemPreferencesDao dao = resolveOptionalSystemPreferencesDao();
        if (dao == null) {
            return DateSearchType.SERVICE_OBSERVATION.preferenceValue();
        }
        try {
            SystemPreferences preference = dao.findPreferenceByName(
                    SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType);
            return DateSearchType.fromPreference(preference == null ? null : preference.getValue()).preferenceValue();
        } catch (RuntimeException ignored) {
            return DateSearchType.SERVICE_OBSERVATION.preferenceValue();
        }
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

    private static String resolveCurrentUserNo(LoggedInInfo loggedInInfo, String fallbackProviderNo) {
        if (loggedInInfo != null && loggedInInfo.getLoggedInProviderNo() != null
                && !loggedInInfo.getLoggedInProviderNo().isEmpty()) {
            return loggedInInfo.getLoggedInProviderNo();
        }
        return nonNull(fallbackProviderNo);
    }

    private static String computeUnreadMarker(
            LabResultData result,
            String segmentId,
            String curUserNo,
            OscarLogDao oscarLogDao) {
        if (oscarLogDao == null || curUserNo.isEmpty() || segmentId.isEmpty()) {
            return "";
        }
        String logType = result.isHRM() ? "hrm" : (result.isDocument() ? "document" : "lab");
        try {
            return oscarLogDao.hasRead(curUserNo, logType, segmentId) ? "" : "*";
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    private static ItemKind classifyItemKind(LabResultData result, String rawDiscipline) {
        if (result.isDocument()) {
            return ItemKind.DOCUMENT;
        }
        if (result.isHRM()) {
            return ItemKind.HRM;
        }
        if (result.isMDS()) {
            return ItemKind.MDS;
        }
        if (result.isCML()) {
            return ItemKind.CML;
        }
        if (result.isHL7TEXT()) {
            return "REF_I12".equals(rawDiscipline) ? ItemKind.HL7_REF_I12 : ItemKind.HL7_TEXT;
        }
        return ItemKind.BC_LAB;
    }

    private static String normalizeDocumentDiscipline(String discipline) {
        if (discipline == null) {
            return "";
        }
        String trimmed = discipline.trim();
        return "null".equalsIgnoreCase(trimmed) ? "" : discipline;
    }

    private static String computeSortDateIso(LabResultData result, String rawDateTime) {
        try {
            Date dateObj = result.getDateObj();
            if (dateObj != null) {
                Instant instant = dateObj.toInstant();
                return ISO_LOCAL_DATE_TIME.format(instant.atZone(ZoneId.systemDefault()));
            }
        } catch (RuntimeException ignored) {
            // Fall through to string normalization.
        }
        if (rawDateTime == null || rawDateTime.isBlank()) {
            return "";
        }
        String trimmed = rawDateTime.trim();
        if (trimmed.length() >= 19 && trimmed.charAt(10) == ' ') {
            return trimmed.substring(0, 10) + "T" + trimmed.substring(11, 19);
        }
        if (trimmed.length() == 10) {
            return trimmed + "T00:00:00";
        }
        return trimmed;
    }

    private static String joinDuplicateLabIds(List<Integer> duplicateLabIds) {
        if (duplicateLabIds == null || duplicateLabIds.isEmpty()) {
            return "";
        }
        return duplicateLabIds.stream()
                .filter(id -> id != null)
                .map(String::valueOf)
                .collect(Collectors.joining(","));
    }

    private static boolean safeIsAbnormal(LabResultData result) {
        try {
            return result.isAbnormal();
        } catch (RuntimeException ignored) {
            return result.abn;
        }
    }

    private static boolean safeIsMatchedToPatient(LabResultData result) {
        if (result.isMatchedToPatient != null) {
            return result.isMatchedToPatient;
        }
        try {
            return result.isMatchedToPatient();
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private static String safeGetDiscipline(LabResultData result) {
        try {
            return result.getDiscipline();
        } catch (RuntimeException ignored) {
            return result.discipline;
        }
    }

    private static String safeGetDisciplineDisplay(LabResultData result) {
        try {
            return result.getDisciplineDisplayString();
        } catch (RuntimeException ignored) {
            return result.discipline;
        }
    }

    private static int safeAckCount(LabResultData result) {
        try {
            return result.getAckCount();
        } catch (RuntimeException ignored) {
            return 0;
        }
    }

    private static int safeInt(java.util.function.IntSupplier supplier) {
        try {
            return supplier.getAsInt();
        } catch (RuntimeException ignored) {
            return 0;
        }
    }

    private static long safeLong(java.util.function.Supplier<Long> supplier) {
        try {
            Long value = supplier.get();
            return value == null ? 0L : value;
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

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }
}
