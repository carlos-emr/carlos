/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.hrm.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmReportDate;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmProviderRoutingService;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmENotificationClassifier;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmENotificationClassifier.HrmENotificationMetadata;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Clean-room Struts 7 action replacing {@code /hospitalReportManager/hrm} for HRM inbox
 * DataTables listing, category autocomplete search, inline category assignment, and explicit
 * HTTP 405/410 responses for retired provider confidentiality statements.
 *
 * <p>Enforces strict numeric parameter validation, safe sort-column mapping, non-admin provider
 * scoping, {@link HRMReportAccess} patient-lockout enforcement with non-leaking row counts, and
 * OntarioMD HRM v4.3 eNotification and unmatched-workqueue metadata.</p>
 *
 * @since 2026-12-20
 */
@PageController
public class HrmInboxListAndCategoryController extends PageSupport {

    private static final long serialVersionUID = 1L;
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String JSON_CONTENT_TYPE = "application/json;charset=UTF-8";
    private static final String DATE_TIME_PATTERN = "yyyy-MM-dd HH:mm";
    private static final int DEFAULT_PAGE_LENGTH = 25;
    private static final int MAX_PAGE_LENGTH = 500;
    private static final int MAX_COUNT_SCAN_ROWS = 500;
    private static final int MAX_FILTERED_SCAN_ROWS = 5000;

    private static final Map<String, String> DATATABLES_SORT_COLUMNS = Map.of(
            "patient_dob", "dob",
            "dob", "dob",
            "patient_name", "formattedName",
            "formattedName", "formattedName",
            "report_date", "reportDate",
            "reportDate", "reportDate",
            "sending_facility", "sourceFacility",
            "sourceFacility", "sourceFacility",
            "received_date", "timeReceived",
            "timeReceived", "timeReceived");

    private final transient SecurityInfoManager securityInfoManager;
    private final transient HRMDocumentDao hrmDocumentDao;
    private final transient HRMCategoryDao hrmCategoryDao;
    private final transient HRMDocumentToDemographicDao hrmDocumentToDemographicDao;
    private final transient HRMDocumentToProviderDao hrmDocumentToProviderDao;

    /**
     * Public no-argument constructor resolving Spring-managed collaborators lazily for Struts
     * dispatch and test-harness instantiation.
     */
    public HrmInboxListAndCategoryController() {
        this(
                SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(HRMDocumentDao.class),
                SpringUtils.getBean(HRMCategoryDao.class),
                SpringUtils.getBean(HRMDocumentToDemographicDao.class),
                optionalBean(HRMDocumentToProviderDao.class));
    }

    /**
     * Explicit constructor for dependency injection and unit testing.
     *
     * @param securityInfoManager         SecurityInfoManager privilege evaluator
     * @param hrmDocumentDao              HRMDocumentDao HRM report DAO
     * @param hrmCategoryDao              HRMCategoryDao category DAO
     * @param hrmDocumentToDemographicDao HRMDocumentToDemographicDao patient link DAO
     * @param hrmDocumentToProviderDao    HRMDocumentToProviderDao optional provider routing DAO
     */
    public HrmInboxListAndCategoryController(
            SecurityInfoManager securityInfoManager,
            HRMDocumentDao hrmDocumentDao,
            HRMCategoryDao hrmCategoryDao,
            HRMDocumentToDemographicDao hrmDocumentToDemographicDao,
            HRMDocumentToProviderDao hrmDocumentToProviderDao) {
        this.securityInfoManager = securityInfoManager;
        this.hrmDocumentDao = hrmDocumentDao;
        this.hrmCategoryDao = hrmCategoryDao;
        this.hrmDocumentToDemographicDao = hrmDocumentToDemographicDao;
        this.hrmDocumentToProviderDao = hrmDocumentToProviderDao;
    }

    @RequestMapping(path = "/hospitalReportManager/hrm", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();

        String rawMethod = request.getParameter("method");
        String normalizedMethod = rawMethod == null ? "" : rawMethod.trim().toLowerCase(Locale.ROOT);

        return switch (normalizedMethod) {
            case "getconfidentialitystatement" -> handleGetConfidentialityStatement(response);
            case "saveconfidentialitystatement" -> handleSaveConfidentialityStatement(request, response);
            case "searchcategory" -> handleSearchCategory(request, response);
            case "savecategory" -> handleSaveCategory(request, response);
            case "" -> handleListReports(request, response);
            default -> {
                writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Unsupported HRM method");
                yield NONE;
            }
        };
    }

    private String handleGetConfidentialityStatement(HttpServletResponse response) throws IOException {
        writeError(response, HttpServletResponse.SC_GONE, "Confidentiality statements are retired");
        return NONE;
    }

    private String handleSaveConfidentialityStatement(
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!isPost(request)) {
            response.setHeader("Allow", "POST");
            writeError(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST method required");
            return NONE;
        }
        writeError(response, HttpServletResponse.SC_GONE, "Confidentiality statements are retired");
        return NONE;
    }

    private String handleSearchCategory(
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Authentication required");
            return NONE;
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_hrm)");
        }

        String query = request.getParameter("query");
        List<HRMCategory> categories = hrmCategoryDao.search(query);
        ObjectNode root = JSON.createObjectNode();
        ArrayNode results = JSON.createArrayNode();
        if (categories != null) {
            for (HRMCategory cat : categories) {
                if (cat == null) {
                    continue;
                }
                ObjectNode item = JSON.createObjectNode();
                if (cat.getId() != null) {
                    item.put("id", cat.getId().intValue());
                }
                item.put("mnemonic", safe(cat.getSubClassNameMnemonic()));
                item.put("name", safe(cat.getCategoryName()));
                results.add(item);
            }
        }
        root.set("results", results);
        writeJson(response, HttpServletResponse.SC_OK, root);
        return NONE;
    }

    private String handleSaveCategory(
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!isPost(request)) {
            response.setHeader("Allow", "POST");
            writeError(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST method required");
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Authentication required");
            return NONE;
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", SecurityInfoManager.WRITE, null)) {
            writeJson(response, HttpServletResponse.SC_FORBIDDEN, JSON.createObjectNode());
            return NONE;
        }

        Integer hrmDocumentId = parsePositiveInteger(request.getParameter("hrmDocumentId"));
        Integer categoryId = parsePositiveInteger(request.getParameter("categoryId"));
        if (hrmDocumentId == null || categoryId == null) {
            writeJson(response, HttpServletResponse.SC_OK, JSON.createObjectNode());
            return NONE;
        }

        io.github.carlos_emr.carlos.hospitalReportManager.service.HrmReportMutationService mutationService =
                optionalBean(io.github.carlos_emr.carlos.hospitalReportManager.service.HrmReportMutationService.class);
        HRMCategory category = hrmCategoryDao.find(categoryId.intValue());
        if (category == null) {
            writeJson(response, HttpServletResponse.SC_OK, JSON.createObjectNode());
            return NONE;
        }
        if (mutationService != null) {
            io.github.carlos_emr.carlos.hospitalReportManager.service.HrmReportMutationOutcome outcome =
                    mutationService.updateCategory(loggedInInfo, String.valueOf(hrmDocumentId), String.valueOf(categoryId));
            if (outcome == null || !outcome.success()) {
                // Return the same 200 {} response as a missing document to avoid a locked-patient existence oracle.
                writeJson(response, HttpServletResponse.SC_OK, JSON.createObjectNode());
                return NONE;
            }
        } else {
            if (!HRMReportAccess.mayReadReport(
                    securityInfoManager, hrmDocumentToDemographicDao, loggedInInfo, hrmDocumentId)) {
                writeJson(response, HttpServletResponse.SC_OK, JSON.createObjectNode());
                return NONE;
            }
            HRMDocument doc = hrmDocumentDao.find(hrmDocumentId.intValue());
            if (doc == null) {
                writeJson(response, HttpServletResponse.SC_OK, JSON.createObjectNode());
                return NONE;
            }
            doc.setHrmCategoryId(category.getId());
            hrmDocumentDao.merge(doc);
        }

        LogAction.addLogSynchronous(
                loggedInInfo,
                LogConst.UPDATE,
                LogConst.CON_HRM,
                String.valueOf(hrmDocumentId),
                null,
                "categoryId=" + category.getId());

        ObjectNode result = JSON.createObjectNode();
        result.put("value", safe(category.getSubClassNameMnemonic()) + ":" + safe(category.getCategoryName()));
        writeJson(response, HttpServletResponse.SC_OK, result);
        return NONE;
    }

    private String handleListReports(
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Authentication required");
            return NONE;
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_hrm)");
        }

        Integer draw = parseOptionalInteger(request.getParameter("draw"), 1);
        if (draw == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid draw parameter");
            return NONE;
        }

        Integer start = parseOptionalInteger(request.getParameter("start"), 0);
        if (start == null || start.intValue() < 0) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid start parameter");
            return NONE;
        }

        Integer rawLength = parseOptionalInteger(request.getParameter("length"), DEFAULT_PAGE_LENGTH);
        if (rawLength == null || rawLength.intValue() < 0) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid length parameter");
            return NONE;
        }
        int effectiveLength = Math.min(rawLength.intValue(), MAX_PAGE_LENGTH);

        String orderColumn = null;
        String rawOrderCol = request.getParameter("order[0][column]");
        if (rawOrderCol != null && !rawOrderCol.isBlank()) {
            Integer colIndex = parseOptionalInteger(rawOrderCol, -1);
            if (colIndex == null || colIndex.intValue() < 0) {
                writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid order column parameter");
                return NONE;
            }
            String submittedColumnKey = request.getParameter("columns[" + colIndex + "][data]");
            if (submittedColumnKey != null && !submittedColumnKey.isBlank()) {
                orderColumn = DATATABLES_SORT_COLUMNS.get(submittedColumnKey.trim());
            }
        }

        String rawOrderDir = request.getParameter("order[0][dir]");
        String orderDirection = "DESC";
        if (rawOrderDir != null && !rawOrderDir.isBlank()) {
            String upperDir = rawOrderDir.trim().toUpperCase(Locale.ROOT);
            if ("ASC".equals(upperDir) || "DESC".equals(upperDir)) {
                orderDirection = upperDir;
            }
        }

        boolean isAdmin = securityInfoManager.hasPrivilege(
                loggedInInfo, "_hrm.administrator", SecurityInfoManager.READ, null)
                || securityInfoManager.hasPrivilege(
                        loggedInInfo, "_admin.hrm", SecurityInfoManager.READ, null);
        String requestedProviderNo = trimToNull(request.getParameter("providerNo"));
        String effectiveProviderNo;
        if (!isAdmin) {
            effectiveProviderNo = trimToNull(loggedInInfo.getLoggedInProviderNo());
            if (effectiveProviderNo == null) {
                writeError(response, HttpServletResponse.SC_FORBIDDEN, "Provider identity required");
                return NONE;
            }
        } else if (requestedProviderNo == null || "ALL".equalsIgnoreCase(requestedProviderNo)) {
            effectiveProviderNo = null;
        } else {
            effectiveProviderNo = requestedProviderNo;
        }

        boolean providerUnmatched = "true".equalsIgnoreCase(safe(request.getParameter("providerUnmatched")));
        boolean noSignOff = "true".equalsIgnoreCase(safe(request.getParameter("noSignOff")));
        boolean demographicUnmatched = "true".equalsIgnoreCase(safe(request.getParameter("demographicUnmatched")));
        String reportClassFilter = trimToNull(request.getParameter("reportClass"));
        boolean eNotificationOnly = "true".equalsIgnoreCase(safe(request.getParameter("eNotificationOnly")));
        boolean hasExtraFilter = reportClassFilter != null || eNotificationOnly;

        Predicate<Collection<HRMDocumentToDemographic>> accessFilter =
                HRMReportAccess.listFilter(securityInfoManager, loggedInInfo, true);

        Map<Integer, String> categoryLabelCache = new HashMap<>();
        SimpleDateFormat dateFormat = new SimpleDateFormat(DATE_TIME_PATTERN, Locale.ROOT);
        ArrayNode dataArray = JSON.createArrayNode();
        long visibleCount;

        if (hasExtraFilter) {
            // Scan ordered DAO pages sequentially so matching reportClass/eNotificationOnly rows
            // beyond DB page 1 remain reachable at their true filtered DataTables offsets.
            long rawCount = hrmDocumentDao.queryForCount(
                    effectiveProviderNo,
                    providerUnmatched,
                    noSignOff,
                    demographicUnmatched,
                    0,
                    effectiveLength,
                    orderColumn,
                    orderDirection);
            long scanCap = Math.min(Math.max(0L, rawCount), MAX_FILTERED_SCAN_ROWS);
            int batchChunk = Math.min(MAX_PAGE_LENGTH, Math.max(effectiveLength, 100));
            long matchedIndex = 0L;
            int dbOffset = 0;
            while (dbOffset < scanCap) {
                int fetchSize = (int) Math.min(batchChunk, scanCap - dbOffset);
                List<HRMDocument> batch = hrmDocumentDao.query(
                        effectiveProviderNo,
                        providerUnmatched,
                        noSignOff,
                        demographicUnmatched,
                        dbOffset,
                        fetchSize,
                        orderColumn,
                        orderDirection);
                if (batch == null || batch.isEmpty()) {
                    break;
                }
                for (HRMDocument doc : batch) {
                    if (doc == null) {
                        continue;
                    }
                    Collection<HRMDocumentToDemographic> links = resolveDemographicLinks(doc);
                    if (!accessFilter.test(links)) {
                        continue;
                    }
                    boolean patientLinked = hasLinkedDemographic(links);
                    HrmENotificationMetadata eNotif = HrmENotificationClassifier.classify(doc, patientLinked);
                    if (reportClassFilter != null && !matchesReportClass(doc, reportClassFilter)) {
                        continue;
                    }
                    if (eNotificationOnly && !eNotif.eNotification()) {
                        continue;
                    }
                    if (matchedIndex >= start.intValue() && dataArray.size() < effectiveLength) {
                        dataArray.add(buildRowJson(doc, links, patientLinked, eNotif, categoryLabelCache, dateFormat));
                    }
                    matchedIndex++;
                }
                dbOffset += batch.size();
                if (batch.size() < fetchSize) {
                    break;
                }
            }
            visibleCount = matchedIndex;
        } else {
            List<HRMDocument> pageRows = hrmDocumentDao.query(
                    effectiveProviderNo,
                    providerUnmatched,
                    noSignOff,
                    demographicUnmatched,
                    start.intValue(),
                    effectiveLength,
                    orderColumn,
                    orderDirection);
            if (pageRows == null) {
                pageRows = List.of();
            }
            long rawCount = hrmDocumentDao.queryForCount(
                    effectiveProviderNo,
                    providerUnmatched,
                    noSignOff,
                    demographicUnmatched,
                    start.intValue(),
                    effectiveLength,
                    orderColumn,
                    orderDirection);

            int hiddenLockedCount = 0;
            for (HRMDocument doc : pageRows) {
                if (doc == null) {
                    continue;
                }
                Collection<HRMDocumentToDemographic> links = resolveDemographicLinks(doc);
                if (!accessFilter.test(links)) {
                    hiddenLockedCount++;
                    continue;
                }
                boolean patientLinked = hasLinkedDemographic(links);
                HrmENotificationMetadata eNotif = HrmENotificationClassifier.classify(doc, patientLinked);
                dataArray.add(buildRowJson(doc, links, patientLinked, eNotif, categoryLabelCache, dateFormat));
            }

            visibleCount = computeNonLeakingCount(
                    rawCount,
                    pageRows.size(),
                    dataArray.size(),
                    hiddenLockedCount,
                    0,
                    effectiveProviderNo,
                    providerUnmatched,
                    noSignOff,
                    demographicUnmatched,
                    null,
                    false,
                    orderColumn,
                    orderDirection,
                    accessFilter);
        }

        if (!dataArray.isEmpty()) {
            LogAction.addLogSynchronous(loggedInInfo, LogConst.READ, LogConst.CON_HRM);
        }

        ObjectNode payload = JSON.createObjectNode();
        payload.put("draw", draw.intValue());
        payload.put("recordsTotal", visibleCount);
        payload.put("recordsFiltered", visibleCount);
        payload.set("data", dataArray);
        writeJson(response, HttpServletResponse.SC_OK, payload);
        return NONE;
    }

    private long computeNonLeakingCount(
            long rawCount,
            int fetchedPageSize,
            int visibleOnPage,
            int hiddenLockedOnPage,
            int excludedExtraOnPage,
            String effectiveProviderNo,
            boolean providerUnmatched,
            boolean noSignOff,
            boolean demographicUnmatched,
            String reportClassFilter,
            boolean eNotificationOnly,
            String orderColumn,
            String orderDirection,
            Predicate<Collection<HRMDocumentToDemographic>> accessFilter) {
        if (rawCount <= 0L) {
            return 0L;
        }
        boolean hasExtraFilter = reportClassFilter != null || eNotificationOnly;
        // When the single page already holds the entire query result, use the exact filtered count.
        if (fetchedPageSize >= rawCount) {
            return visibleOnPage;
        }
        // When locked-patient rows or v4.3 filters were encountered on a bounded multi-page set,
        // compute exact accessible totals without leaking locked rows from later pages.
        if ((hiddenLockedOnPage > 0 || hasExtraFilter) && rawCount <= MAX_COUNT_SCAN_ROWS) {
            List<HRMDocument> allCandidates = hrmDocumentDao.query(
                    effectiveProviderNo,
                    providerUnmatched,
                    noSignOff,
                    demographicUnmatched,
                    0,
                    (int) rawCount,
                    orderColumn,
                    orderDirection);
            if (allCandidates != null) {
                long exact = 0L;
                for (HRMDocument candidate : allCandidates) {
                    if (candidate == null) {
                        continue;
                    }
                    Collection<HRMDocumentToDemographic> links = resolveDemographicLinks(candidate);
                    if (!accessFilter.test(links)) {
                        continue;
                    }
                    if (reportClassFilter != null && !matchesReportClass(candidate, reportClassFilter)) {
                        continue;
                    }
                    if (eNotificationOnly
                            && !HrmENotificationClassifier.classify(candidate, hasLinkedDemographic(links))
                                    .eNotification()) {
                        continue;
                    }
                    exact++;
                }
                return exact;
            }
        }
        long adjusted = rawCount - hiddenLockedOnPage - excludedExtraOnPage;
        return Math.max(visibleOnPage, Math.max(0L, adjusted));
    }

    private ObjectNode buildRowJson(
            HRMDocument doc,
            Collection<HRMDocumentToDemographic> links,
            boolean patientLinked,
            HrmENotificationMetadata eNotif,
            Map<Integer, String> categoryCache,
            SimpleDateFormat dateFormat) {
        ObjectNode row = JSON.createObjectNode();
        Integer docId = doc.getId();
        row.put("id", docId == null ? 0 : docId.intValue());

        String providerNo = resolveProviderNo(doc);
        String demographicNo = resolveFirstDemographicNo(links);
        boolean providerIsUnmatched = isProviderUnmatched(doc, providerNo);

        row.put("provider_no", providerNo);
        row.put("demographic_no", demographicNo);
        row.put("recipient_name", safe(doc.getRecipientName()));
        row.put("patient_name", safe(doc.getFormattedName()));
        row.put("patient_dob", safe(doc.getDob()));
        row.put("patient_hcn", safe(doc.getHcn()));
        row.put("patient_gender", safe(doc.getGender()));
        row.put("report_date", HrmReportDate.text(
                doc, HRMReportParser.parseReport(null, doc.getReportFile()), dateFormat));
        row.put("sending_facility", safe(doc.getSourceFacility()));
        row.put("class_subclass", formatClassSubClass(doc));
        row.put("received_date", formatDate(doc.getTimeReceived(), dateFormat));
        row.put("category", resolveCategoryLabel(doc.getHrmCategoryId(), categoryCache));
        row.put("description", safe(doc.getDescription()));

        // Additive HRM v4.3 metadata fields preserving existing frontend contract.
        row.put("report_status", safe(doc.getReportStatus()));
        row.put("is_enotification", eNotif.eNotification());
        row.put("enotification_event_type", eNotif.eventTypeLabel());
        row.put("unmatched_reason", resolveUnmatchedReason(patientLinked, providerIsUnmatched));
        return row;
    }

    private Collection<HRMDocumentToDemographic> resolveDemographicLinks(HRMDocument doc) {
        Set<HRMDocumentToDemographic> eagerLinks = doc.getMatchedDemographics();
        if (eagerLinks != null && !eagerLinks.isEmpty()) {
            return eagerLinks;
        }
        if (doc.getId() == null || hrmDocumentToDemographicDao == null) {
            return List.of();
        }
        List<HRMDocumentToDemographic> queried = hrmDocumentToDemographicDao.findByHrmDocumentId(doc.getId());
        return queried == null ? List.of() : queried;
    }

    private String resolveProviderNo(HRMDocument doc) {
        if (doc.getRecipientProviderNo() != null && !doc.getRecipientProviderNo().isBlank()) {
            return doc.getRecipientProviderNo().trim();
        }
        Set<HRMDocumentToProvider> matched = doc.getMatchedProviders();
        if (matched != null) {
            for (HRMDocumentToProvider route : matched) {
                if (route != null && route.getProviderNo() != null
                        && !route.getProviderNo().isBlank()
                        && !HrmProviderRoutingService.UNCLAIMED_PROVIDER_NO.equals(route.getProviderNo())) {
                    return route.getProviderNo().trim();
                }
            }
        }
        if (hrmDocumentToProviderDao != null && doc.getId() != null) {
            List<HRMDocumentToProvider> rows = hrmDocumentToProviderDao.findByHrmDocumentId(doc.getId());
            if (rows != null) {
                for (HRMDocumentToProvider route : rows) {
                    if (route != null && route.getProviderNo() != null
                            && !route.getProviderNo().isBlank()
                            && !HrmProviderRoutingService.UNCLAIMED_PROVIDER_NO.equals(route.getProviderNo())) {
                        return route.getProviderNo().trim();
                    }
                }
            }
        }
        return "";
    }

    private boolean isProviderUnmatched(HRMDocument doc, String resolvedProviderNo) {
        if (doc.getUnmatchedProviders() != null && !doc.getUnmatchedProviders().isBlank()) {
            return true;
        }
        if (!resolvedProviderNo.isEmpty()) {
            return false;
        }
        Set<HRMDocumentToProvider> matched = doc.getMatchedProviders();
        if (matched != null) {
            for (HRMDocumentToProvider route : matched) {
                if (route != null
                        && HrmProviderRoutingService.UNCLAIMED_PROVIDER_NO.equals(route.getProviderNo())) {
                    return true;
                }
            }
        }
        return true;
    }

    private String resolveCategoryLabel(Integer categoryId, Map<Integer, String> cache) {
        if (categoryId == null || hrmCategoryDao == null) {
            return "";
        }
        return cache.computeIfAbsent(categoryId, id -> {
            HRMCategory category = hrmCategoryDao.find(id.intValue());
            if (category == null) {
                return "";
            }
            String mnemonic = safe(category.getSubClassNameMnemonic());
            String name = safe(category.getCategoryName());
            if (mnemonic.isEmpty()) {
                return name;
            }
            if (name.isEmpty()) {
                return mnemonic;
            }
            return mnemonic + ":" + name;
        });
    }

    private static boolean hasLinkedDemographic(Collection<HRMDocumentToDemographic> links) {
        if (links == null) {
            return false;
        }
        for (HRMDocumentToDemographic link : links) {
            if (link != null && link.getDemographicNo() != null && link.getDemographicNo().intValue() > 0) {
                return true;
            }
        }
        return false;
    }

    private static String resolveFirstDemographicNo(Collection<HRMDocumentToDemographic> links) {
        if (links == null) {
            return "";
        }
        for (HRMDocumentToDemographic link : links) {
            if (link != null && link.getDemographicNo() != null && link.getDemographicNo().intValue() > 0) {
                return String.valueOf(link.getDemographicNo());
            }
        }
        return "";
    }

    private static String resolveUnmatchedReason(boolean patientLinked, boolean providerUnmatched) {
        if (!patientLinked && providerUnmatched) {
            return "DEMOGRAPHIC_AND_PROVIDER";
        }
        if (!patientLinked) {
            return "DEMOGRAPHIC";
        }
        if (providerUnmatched) {
            return "PROVIDER";
        }
        return "";
    }

    private static boolean matchesReportClass(HRMDocument doc, String expectedClass) {
        String className = safe(doc.getClassName());
        String reportType = safe(doc.getReportType());
        return expectedClass.equalsIgnoreCase(className) || expectedClass.equalsIgnoreCase(reportType);
    }

    private static String formatClassSubClass(HRMDocument doc) {
        String cls = !safe(doc.getClassName()).isEmpty() ? safe(doc.getClassName()) : safe(doc.getReportType());
        String sub = safe(doc.getSubClassName());
        if (cls.isEmpty()) {
            return sub;
        }
        if (sub.isEmpty()) {
            return cls;
        }
        return cls + " : " + sub;
    }

    private static String formatDate(Date date, SimpleDateFormat format) {
        return date == null ? "" : format.format(date);
    }

    private static boolean isPost(HttpServletRequest request) {
        String method = request.getMethod();
        return method != null && "POST".equalsIgnoreCase(method.trim());
    }

    private static Integer parseOptionalInteger(String raw, int defaultValue) {
        if (raw == null || raw.isBlank()) {
            return Integer.valueOf(defaultValue);
        }
        try {
            return Integer.valueOf(Integer.parseInt(raw.trim()));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Integer parsePositiveInteger(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            int parsed = Integer.parseInt(raw.trim());
            return parsed > 0 ? Integer.valueOf(parsed) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }

    private static void writeError(HttpServletResponse response, int status, String message) throws IOException {
        ObjectNode node = JSON.createObjectNode();
        node.put("error", message);
        writeJson(response, status, node);
    }

    @SuppressFBWarnings(
            value = "XSS_SERVLET",
            justification = "response is application/json serialized by Jackson ObjectMapper, not an HTML XSS sink")
    private static void writeJson(HttpServletResponse response, int status, ObjectNode body) throws IOException {
        response.setStatus(status);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(JSON_CONTENT_TYPE);
        response.setHeader("Cache-Control", "no-store");
        response.getWriter().write(body.toString());
    }

    private static <T> T optionalBean(Class<T> beanClass) {
        try {
            return SpringUtils.getBean(beanClass);
        } catch (RuntimeException ignored) {
            return null;
        }
    }
}
