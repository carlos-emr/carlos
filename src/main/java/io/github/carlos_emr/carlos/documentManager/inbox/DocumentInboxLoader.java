/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Derived from DmsInboxManage2Action.java.
 */
package io.github.carlos_emr.carlos.documentManager.inbox;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.PMmodule.utility.UtilDateUtilities;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao;
import io.github.carlos_emr.carlos.commn.dao.InboxDocumentResults;
import io.github.carlos_emr.carlos.commn.dao.InboxResultsDao;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.HRMResultsData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mds.data.CategoryData;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Loads the sidebar index and paged content views for the classic clinical document and lab inbox.
 *
 * @since 2026-12-31
 */
@Component
public class DocumentInboxLoader {
    private static final Logger logger = MiscUtils.getLogger();

    private final SecurityInfoManager securityInfoManager;
    private final HrmVersionService hrmVersionService;
    private final InboxResultsDao inboxResultsDao;
    private final InboxViewModelAssembler inboxViewModelAssembler;
    private final OlisFeatureAvailability olisFeatureAvailability;
    private final ObjectProvider<OlisConfigDao> configDao;
    private final DemographicManager demographicManager;
    private final HRMDocumentToProviderDao hrmDocumentToProviderDao;
    private final HRMDocumentToDemographicDao hrmDocumentToDemographicDao;
    private final HRMDocumentDao hrmDocumentDao;
    private final InboxDateSearchTypeResolver inboxDateSearchTypeResolver;

    public DocumentInboxLoader(SecurityInfoManager securityInfoManager,
            HrmVersionService hrmVersionService,
            InboxResultsDao inboxResultsDao,
            InboxViewModelAssembler inboxViewModelAssembler,
            OlisFeatureAvailability olisFeatureAvailability,
            ObjectProvider<OlisConfigDao> configDao,
            DemographicManager demographicManager,
            HRMDocumentToProviderDao hrmDocumentToProviderDao,
            HRMDocumentToDemographicDao hrmDocumentToDemographicDao,
            HRMDocumentDao hrmDocumentDao,
            InboxDateSearchTypeResolver inboxDateSearchTypeResolver) {
        this.securityInfoManager = securityInfoManager;
        this.hrmVersionService = hrmVersionService;
        this.inboxResultsDao = inboxResultsDao;
        this.inboxViewModelAssembler = inboxViewModelAssembler;
        this.olisFeatureAvailability = olisFeatureAvailability;
        this.configDao = configDao;
        this.demographicManager = demographicManager;
        this.hrmDocumentToProviderDao = hrmDocumentToProviderDao;
        this.hrmDocumentToDemographicDao = hrmDocumentToDemographicDao;
        this.hrmDocumentDao = hrmDocumentDao;
        this.inboxDateSearchTypeResolver = inboxDateSearchTypeResolver;
    }

    public record IndexResult(InboxIndexViewModel viewModel, boolean olisSearchEnabled) {
    }

    public IndexResult loadIndex(HttpServletRequest request, LoggedInInfo loggedInInfo, String providerNo,
            DocumentInboxSearchForm form) throws SQLException {
        String searchProviderNo = form.inboxOf(providerNo);
        auditCrossProvider(loggedInInfo, providerNo, searchProviderNo, "accessed inbox for provider: ");

        InboxCategoryDao.parseDateBound(form.startDate());
        InboxCategoryDao.parseDateBound(form.endDate());

        boolean providerSearch = !"-1".equals(searchProviderNo);
        CategoryData categoryData = new CategoryData(
                form.lname(),
                form.fname(),
                form.hnum(),
                form.isForPatients(),
                providerSearch,
                searchProviderNo,
                form.status(),
                form.abnormalStatus(),
                form.startDate(),
                form.endDate());
        categoryData.setPatientFilter(CategoryData.visibilityFor(securityInfoManager, loggedInInfo));
        categoryData.setHrmPatientReadable(HRMReportAccess.inboxPatientFilter(securityInfoManager, loggedInInfo));
        categoryData.setHrmVersions(hrmVersionService);
        categoryData.populateCountsAndPatients();

        InboxIndexViewModel indexViewModel = inboxViewModelAssembler.buildIndexViewModel(
                request,
                categoryData,
                providerNo,
                searchProviderNo,
                form.status(),
                form.abnormalStatus(),
                form.fname(),
                form.lname(),
                form.hnum(),
                form.startDate(),
                form.endDate());
        return new IndexResult(indexViewModel, isOlisConfiguredAndEnabled());
    }

    public InboxPageViewModel loadContent(HttpServletRequest request, LoggedInInfo loggedInInfo, String providerNo,
            String requestedSearchProviderNo, String requestedStatus, String demographicNo,
            String patientFirstName, String patientLastName, String patientHealthNumber,
            String pageParam, String pageSizeParam, String requestedView,
            String startDateParam, String endDateParam) {
        String searchProviderNo = requestedSearchProviderNo == null ? providerNo : requestedSearchProviderNo;
        String ackStatus = DocumentInboxSearchForm.storedStatus(requestedStatus);

        int page = parsePage(pageParam);
        int pageSize = parsePageSize(pageSizeParam);
        String view = (requestedView == null || requestedView.isEmpty()) ? "all" : requestedView;
        boolean mixLabsAndDocs = "normal".equals(view) || "all".equals(view);

        ZoneId clinicZone = ZoneId.systemDefault();
        LocalDate parsedStart = InboxCategoryDao.parseDateBound(startDateParam);
        LocalDate parsedEnd = InboxCategoryDao.parseDateBound(endDateParam);
        Date startDate = parsedStart == null ? null : Date.from(parsedStart.atStartOfDay(clinicZone).toInstant());
        Date endDate = parsedEnd == null ? null
                : Date.from(parsedEnd.plusDays(1).atStartOfDay(clinicZone).toInstant().minusMillis(1));

        Boolean isAbnormal = null;
        if ("abnormal".equals(view)) {
            isAbnormal = Boolean.TRUE;
        } else if ("normal".equals(view)) {
            isAbnormal = Boolean.FALSE;
        }

        auditCrossProvider(loggedInInfo, providerNo, searchProviderNo, "accessed inbox content for provider: ");

        ArrayList<LabResultData> labdocs = new ArrayList<>();
        boolean documentPageOccupied = false;
        boolean labPageOccupied = false;
        boolean hospitalReportPageOccupied = false;
        boolean inboxDocumentsIncomplete = false;

        if (!"labs".equals(view) && !"hrms".equals(view)) {
            InboxDocumentResults docResults = inboxResultsDao.readDocumentResults(
                    searchProviderNo,
                    demographicNo,
                    patientFirstName,
                    patientLastName,
                    patientHealthNumber,
                    ackStatus,
                    true,
                    page,
                    pageSize,
                    mixLabsAndDocs,
                    isAbnormal,
                    startDate,
                    endDate,
                    null);
            if (docResults != null) {
                inboxDocumentsIncomplete = docResults.omittedRows() != 0;
                List<LabResultData> docItems = docResults.items() == null ? List.of() : docResults.items();
                documentPageOccupied = !docItems.isEmpty() || inboxDocumentsIncomplete;
                for (LabResultData doc : docItems) {
                    if (doc == null) {
                        continue;
                    }
                    String segId = doc.getSegmentID();
                    if (IncomingDocumentCapacityResponse.positiveId(segId)
                            && mayListDocument(loggedInInfo, Integer.parseInt(segId))) {
                        labdocs.add(doc);
                    }
                }
            }
        }

        // The page itself asks for _edoc. Laboratory reports have their own right, as in the counts of this inbox.
        if (!"documents".equals(view) && !"hrms".equals(view)
                && securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "r", null)) {
            CommonLabResultData commonLabResultData = new CommonLabResultData();
            ArrayList<LabResultData> labs = commonLabResultData.populateLabResultsData(
                    loggedInInfo,
                    searchProviderNo,
                    demographicNo,
                    patientFirstName,
                    patientLastName,
                    patientHealthNumber,
                    ackStatus,
                    true,
                    page,
                    pageSize,
                    mixLabsAndDocs,
                    isAbnormal,
                    startDate,
                    endDate);
            if (labs != null) {
                labPageOccupied = !labs.isEmpty();
                for (LabResultData lab : labs) {
                    if (lab != null) {
                        labdocs.add(lab);
                    }
                }
            }
        }

        if (!"labs".equals(view) && !"abnormal".equals(view)) {
            HRMResultsData hrmResult = new HRMResultsData(new HRMResultsData.Collaborators(
                    demographicManager, hrmDocumentToProviderDao, hrmDocumentToDemographicDao,
                    hrmDocumentDao, securityInfoManager, hrmVersionService, inboxDateSearchTypeResolver));
            Collection<LabResultData> hrmDocuments = hrmResult.populateHRMdocumentsResultsData(
                    loggedInInfo,
                    // "-1" searches every inbox here, but names the unclaimed reports in the HRM routes.
                    "-1".equals(searchProviderNo) ? "" : searchProviderNo,
                    patientFirstName,
                    patientLastName,
                    patientHealthNumber,
                    demographicNo,
                    ackStatus,
                    endDate,
                    startDate,
                    true,
                    page,
                    pageSize);
            hospitalReportPageOccupied = hrmResult.isPageOccupied();
            if (hrmDocuments != null) {
                labdocs.addAll(hrmDocuments);
            }
        }

        Collections.sort(labdocs);
        labdocs = preserveSelectedReports(labdocs);
        // Rows this user may not see still took places on this database page, so an empty result
        // is not the end of the inbox: the next offset can hold rows they may see.
        boolean pageFiltered = (documentPageOccupied || labPageOccupied || hospitalReportPageOccupied) && labdocs.isEmpty();
        logger.debug("labdocs.size()={}", labdocs.size()); // nosemgrep: crlf-injection-logs-deepsemgrep, crlf-injection-logs

        return inboxViewModelAssembler.buildPageViewModel(
                request,
                labdocs,
                page,
                pageSize,
                providerNo,
                searchProviderNo,
                ackStatus,
                inboxDocumentsIncomplete,
                pageFiltered);
    }

    private record ReportIdentity(String source, String id) {
    }

    private record AccessionIdentity(String source, String accession) {
    }

    /** Keeps HL7 review identities separate and preserves the other legacy source grouping. */
    public static ArrayList<LabResultData> preserveSelectedReports(List<LabResultData> selected) {
        Map<ReportIdentity, LabResultData> reports = new LinkedHashMap<>();
        for (LabResultData result : selected) {
            reports.put(new ReportIdentity(result.labType, result.getSegmentID()), result);
        }
        Map<Object, List<LabResultData>> groups = new LinkedHashMap<>();
        for (var entry : reports.entrySet()) {
            LabResultData result = entry.getValue();
            String accession = result.accessionNumber;
            // An HL7 version is an independently reviewed report. Missing accessions
            // also carry no evidence of a shared family, whatever their source.
            Object key = "HL7".equals(result.labType) || accession == null
                    || accession.isEmpty() || "null".equals(accession)
                    ? entry.getKey() : new AccessionIdentity(result.labType, accession);
            List<LabResultData> group = groups.computeIfAbsent(key, ignored -> new ArrayList<>());
            if (group.stream().noneMatch(previous -> sameLegacyReportPeriod(previous, result))) {
                group.add(result);
            }
        }
        ArrayList<LabResultData> retained = new ArrayList<>();
        for (List<LabResultData> group : groups.values()) {
            retained.addAll(group.reversed());
        }
        return retained;
    }

    /** Legacy non-HL7 sources group a shared accession only within four calendar months; unknown dates stay separate. */
    private static boolean sameLegacyReportPeriod(LabResultData first, LabResultData second) {
        Date firstDate = first.getDateObj();
        Date secondDate = second.getDateObj();
        if (firstDate == null || secondDate == null) {
            return false;
        }
        return (firstDate.before(secondDate) ? UtilDateUtilities.getNumMonths(firstDate, secondDate)
                : UtilDateUtilities.getNumMonths(secondDate, firstDate)) < 4;
    }

    private void auditCrossProvider(LoggedInInfo loggedInInfo, String providerNo, String searchProviderNo,
            String message) {
        if (searchProviderNo != null && !searchProviderNo.equals(providerNo) && !"-1".equals(searchProviderNo)) {
            try {
                if (loggedInInfo != null) {
                    LogAction.addLog(loggedInInfo, LogConst.READ, LogConst.CON_PROVIDER_INBOX, searchProviderNo, null,
                            "Provider " + providerNo + " " + message + searchProviderNo);
                }
            } catch (Exception e) {
                logger.error("Failed to audit cross-provider inbox access: {}", LogSafe.exceptionTrace(e));
            }
        }
    }

    private static int parsePage(String pageParam) {
        if (pageParam != null && !pageParam.isBlank()) {
            try {
                int parsedPage = Integer.parseInt(pageParam.trim());
                if (parsedPage > 0) {
                    return parsedPage - 1;
                }
            } catch (NumberFormatException ignored) {
                return 0;
            }
        }
        return 0;
    }

    private static int parsePageSize(String pageSizeParam) {
        if (pageSizeParam != null && !pageSizeParam.isBlank()) {
            try {
                int parsedSize = Integer.parseInt(pageSizeParam.trim());
                if (parsedSize > 0) {
                    return Math.min(parsedSize, 200);
                }
            } catch (NumberFormatException ignored) {
                return 20;
            }
        }
        return 20;
    }

    private boolean mayListDocument(LoggedInInfo actor, int document) {
        try {
            IncomingDocumentCapacityResponse.requireStoredDocumentListReadAccess(securityInfoManager, actor, document);
            return true;
        } catch (SecurityException denied) {
            return false;
        }
    }

    private boolean isOlisConfiguredAndEnabled() {
        try {
            if (!olisFeatureAvailability.isAvailable()) {
                return false;
            }
            OlisConfigDao dao = this.configDao.getObject();
            return dao.findSingleton()
                    .map(OlisConfig::isEnabled)
                    .orElse(false);
        } catch (RuntimeException ignored) {
            return false;
        }
    }
}
