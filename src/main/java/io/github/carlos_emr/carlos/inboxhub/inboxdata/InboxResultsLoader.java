/*
 *Copyright (c) 2023. Magenta Health Inc. All Rights Reserved.
 *
 *This software is published under the GPL GNU General Public License.
 *
 *This program is free software; you can redistribute it and/or
 *modify it under the terms of the GNU General Public License
 *as published by the Free Software Foundation; either version 3
 *of the License, or (at your option) any later version.
 *This program is distributed in the hope that it will be useful,
 *but WITHOUT ANY WARRANTY; without even the implied warranty of
 *MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 *GNU General Public License for more details.
 *
 *You should have received a copy of the GNU General Public License
 *along with this program; if not, write to the Free Software
 *Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA
 */

package io.github.carlos_emr.carlos.inboxhub.inboxdata;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;

import com.google.common.collect.Lists;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.commn.dao.InboxResultsDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.inboxhub.query.InboxhubQuery;
import io.github.carlos_emr.carlos.inboxhub.query.InboxhubQuery.ProviderSearchFilter;
import io.github.carlos_emr.carlos.inboxhub.query.InboxhubQuery.StatusFilter;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.HRMResultsData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mds.data.CategoryData;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Reads what the inbox shows: one page of documents, laboratory reports and hospital reports, the
 * links that open them, and how many there are of each kind and for each patient.
 *
 * <p>A search covers providers, patients, status, dates, abnormal results and kinds of report. Only
 * what the user may see is counted and listed.</p>
 *
 * @since 2026-01-24
 */
@Component
public class InboxResultsLoader {
    /** Laboratory reports keep a page size of their own, whatever the page size of the documents is. */
    private static final int LABS_PER_PAGE = 100;
    /** How many rows are checked at once for what the user may see. */
    private static final int ROWS_CHECKED_TOGETHER = 500;

    private final InboxResultsDao documentResults;
    private final SecurityInfoManager rights;
    private final HrmVersionService hrmVersions;
    /** "Today" of the toolbar's Acknowledged list is the clinic's day. */
    private final Clock clock;

    @Autowired
    private DemographicManager demographicManager;
    @Autowired
    private HRMDocumentToProviderDao hrmDocumentToProviderDao;
    @Autowired
    private HRMDocumentToDemographicDao hrmDocumentToDemographicDao;
    @Autowired
    private HRMDocumentDao hrmDocumentDao;
    @Autowired
    private InboxDateSearchTypeResolver inboxDateSearchTypeResolver;

    @Autowired
    public InboxResultsLoader(InboxResultsDao documentResults, SecurityInfoManager rights, HrmVersionService hrmVersions) {
        this(documentResults, rights, hrmVersions, Clock.systemDefaultZone());
    }

    /** Lets a test fix "today". */
    InboxResultsLoader(InboxResultsDao documentResults, SecurityInfoManager rights, HrmVersionService hrmVersions,
                       Clock clock) {
        this.documentResults = documentResults;
        this.rights = rights;
        this.hrmVersions = hrmVersions;
        this.clock = clock;
    }

    /**
     * One page of the inbox.
     *
     * @param results    what is shown, in this order
     * @param filtered   the database page had rows, but the user may see none of them
     * @param incomplete some documents could not be read and are left out
     */
    public record InboxPage(List<LabResultData> results, boolean filtered, boolean incomplete) {
        /** An omitted row took a place in this database page, so the next page can hold results that are shown. */
        public boolean mayHaveMore() {
            return !results.isEmpty() || filtered || incomplete;
        }
    }

    /** How many reports of each kind match a search; zero for a kind that it leaves out. */
    public record InboxCounts(int documents, int labs, int hospitalReports) {
        public int total() {
            return documents + labs + hospitalReports;
        }
    }

    /** The day in the form {@code yyyy-MM-dd}, or {@code null} for an empty or unreadable text. */
    static Date startOfDay(String day) {
        try {
            return day.isEmpty() ? null : startOf(LocalDate.parse(day, DateTimeFormatter.ISO_LOCAL_DATE));
        } catch (DateTimeParseException unreadable) {
            return null;
        }
    }

    private static Date startOf(LocalDate day) {
        return Date.from(day.atStartOfDay(ZoneId.systemDefault()).toInstant());
    }

    /** The address that opens each result, in the same order. */
    public List<String> linksOf(List<LabResultData> results, InboxhubQuery query, String contextPath, String providerNo) {
        List<String> links = new ArrayList<>();
        for (LabResultData result : results) {
            links.add(contextPath + viewerOf(result)
                    + "&segmentID=" + encode(result.getSegmentID())
                    + "&providerNo=" + encode(providerNo)
                    + "&searchProviderNo=" + encode(query.getSearchProviderNo())
                    + "&status=" + encode(result.resultStatus)
                    + "&demoName=" + encode(result.getPatientName()));
        }
        return links;
    }

    private static String viewerOf(LabResultData result) {
        if (result.isMDS()) {
            return "/oscarMDS/ViewSegmentDisplay?";
        }
        if (result.isCML()) {
            return "/lab/CA/ON/ViewCMLDisplay?";
        }
        if (result.isHL7TEXT()) {
            // Open the report represented by this row, including a filed older version. Substituting
            // another version breaks the row's identity and can acknowledge a different report from
            // the one selected.
            return "/lab/CA/ALL/ViewLabDisplay?inWindow=true&showLatest=false";
        }
        if (result.isDocument()) {
            return "/documentManager/ViewShowDocument?inWindow=true";
        }
        if (result.isHRM()) {
            // inWindow marks a report the INBOX opened, the same way the HL7 and document links above
            // do. The HRM viewer closes itself after a sign-off only when it sees this: ticklers and
            // the eChart open the very same address in a popup, and closing those would take away the
            // revoke affordance they rely on.
            return "/hospitalReportManager/Display?inWindow=true&duplicateLabIds="
                    + encode(result.getDuplicateLabIds().stream().map(String::valueOf).collect(Collectors.joining(",")))
                    + "&id=" + encode(result.getSegmentID());
        }
        return "/lab/CA/BC/ViewLabDisplay?";
    }

    /** A hospital report without a status has none at all; it must not stop the links of the others. */
    private static String encode(String value) {
        return value == null ? "" : URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    /** The counts of a search and the patients that have results. */
    public CategoryData loadPatients(LoggedInInfo user, InboxhubQuery query) {
        CategoryData categories = categoriesOf(user, query);
        return read(categories, categories::populateCountsAndPatients);
    }

    /** The counts of a search without its patients, which take much longer to read. */
    public CategoryData loadTotals(LoggedInInfo user, InboxhubQuery query) {
        CategoryData categories = categoriesOf(Objects.requireNonNull(user), query);
        return read(categories, () -> categories.populateCountsOnly(query.getUnmatched()));
    }

    /** One reading of the counts. */
    private interface Reading {
        void run() throws SQLException;
    }

    private static CategoryData read(CategoryData categories, Reading reading) {
        try {
            reading.run();
            return categories;
        } catch (SQLException e) {
            throw new IllegalStateException("Could not read inbox category counts", e);
        }
    }

    private CategoryData categoriesOf(LoggedInInfo user, InboxhubQuery query) {
        CategoryData categories = new CategoryData(query.getPatientLastName(), query.getPatientFirstName(),
                query.getPatientHealthNumber(), isForPatients(query), !Objects.equals(query.getSearchProviderNo(), "-1"),
                query.getSearchProviderNo(), query.getStatusFilter().getValue(), query.getAbnormalFilter().getValue(),
                query.getStartDate(), query.getEndDate());
        Date cutoff = acknowledgedSince(query);
        if (cutoff != null) {
            categories.setAcknowledgedSince(cutoff.toInstant());
        }
        if (user != null) {
            categories.setPatientFilter(CategoryData.visibilityFor(rights, user));
            categories.setHrmPatientReadable(HRMReportAccess.inboxPatientFilter(rights, user));
        }
        categories.setHrmVersions(hrmVersions);
        return categories;
    }

    /** Whether the search names a patient. The number 0 stands for reports without a patient. */
    private static boolean isForPatients(InboxhubQuery query) {
        return query.getDemographicNo() != null && !query.getDemographicNo().equals("0")
                || !query.getPatientFirstName().isEmpty() || !query.getPatientLastName().isEmpty()
                || !query.getPatientHealthNumber().isEmpty();
    }

    /** Reads the page that the query asks for from every kind of report that it includes. */
    public InboxPage loadPage(LoggedInInfo user, InboxhubQuery query) {
        List<LabResultData> shown = new ArrayList<>();
        boolean all = isForAllKinds(query);
        boolean mixed = query.getDoc() && query.getLab();
        InboxPatientFilter visibility = CategoryData.visibilityFor(rights, user);
        boolean occupied = false;
        boolean incomplete = false;
        if (query.getDoc() || all) {
            var documents = documentResults.readDocumentResults(query.getSearchProviderNo(), query.getDemographicNo(),
                    query.getPatientFirstName(), query.getPatientLastName(), query.getPatientHealthNumber(),
                    query.getStatusFilter().getValue(), true, query.getPage() - 1, query.getPageSize(), mixed,
                    query.getAbnormalBool(), startOfDay(query.getStartDate()), startOfDay(query.getEndDate()),
                    acknowledgedSince(query));
            occupied = !documents.items().isEmpty();
            incomplete = documents.omittedRows() != 0;
            addVisibleDocuments(documents.items(), visibility, shown);
        }
        if (query.getLab() || all) {
            List<LabResultData> labs = new CommonLabResultData().populateLabResultsData(user, query.getSearchProviderNo(),
                    query.getDemographicNo(), query.getPatientFirstName(), query.getPatientLastName(),
                    query.getPatientHealthNumber(), query.getStatusFilter().getValue(), true, query.getPage() - 1,
                    LABS_PER_PAGE, mixed, query.getAbnormalBool(), startOfDay(query.getStartDate()),
                    startOfDay(query.getEndDate()), acknowledgedSince(query));
            occupied |= !labs.isEmpty();
            addVisibleLabs(labs, visibility, shown);
        }
        if ((query.getHrm() || all) && !Boolean.TRUE.equals(query.getAbnormalBool())) {
            occupied |= addHospitalReports(user, query, shown);
        }
        return new InboxPage(shown, occupied && shown.isEmpty(), incomplete);
    }

    private static void addVisibleDocuments(List<LabResultData> rows, InboxPatientFilter visibility,
                                            List<LabResultData> shown) {
        for (List<LabResultData> batch : Lists.partition(rows, ROWS_CHECKED_TOGETHER)) {
            visibility.prepareDocuments(numbersOf(batch));
            for (LabResultData row : batch) {
                Integer id = HRMReportAccess.number(row.getSegmentID());
                if (id != null && visibility.document(id)) {
                    shown.add(row);
                }
            }
        }
    }

    /**
     * Keeps every row that the database selected by status and page. Versions of a report share an
     * accession number, but so do reports of different patients: to join them here would hide reports
     * and disagree with the counts. The viewer of a report shows its other versions.
     */
    private static void addVisibleLabs(List<LabResultData> rows, InboxPatientFilter visibility,
                                       List<LabResultData> shown) {
        for (List<LabResultData> batch : Lists.partition(rows, ROWS_CHECKED_TOGETHER)) {
            visibility.prepareLabs(numbersOf(batch));
            for (LabResultData row : batch) {
                Integer id = HRMReportAccess.number(row.getSegmentID());
                if (id != null && visibility.lab(id, row.getLabType(), HRMReportAccess.number(row.getLabPatientId()))) {
                    shown.add(row);
                }
            }
        }
    }

    private static List<Integer> numbersOf(List<LabResultData> rows) {
        return rows.stream().map(row -> HRMReportAccess.number(row.getSegmentID()))
                .filter(id -> id != null && id > 0).distinct().toList();
    }

    /** Whether the database page had rows, seen or not. */
    private boolean addHospitalReports(LoggedInInfo user, InboxhubQuery query, List<LabResultData> shown) {
        HRMResultsData reports = new HRMResultsData(new HRMResultsData.Collaborators(
                demographicManager, hrmDocumentToProviderDao, hrmDocumentToDemographicDao,
                hrmDocumentDao, rights, hrmVersions, inboxDateSearchTypeResolver));
        String provider = query.getProviderSearchFilter() == ProviderSearchFilter.ANY_PROVIDER ? ""
                : query.getSearchProviderNo();
        shown.addAll(reports.populateHRMdocumentsResultsData(user, provider, query.getPatientFirstName(),
                query.getPatientLastName(), query.getPatientHealthNumber(), query.getDemographicNo(),
                query.getStatusFilter().getValue(), endOfDay(startOfDay(query.getEndDate())),
                startOfDay(query.getStartDate()), true, query.getPage() - 1, query.getPageSize(),
                acknowledgedSince(query)));
        return reports.isPageOccupied();
    }

    /** Hospital reports are compared by time, and the last day of a search counts as a whole. */
    private static Date endOfDay(Date day) {
        if (day == null) {
            return null;
        }
        LocalDate next = day.toInstant().atZone(ZoneId.systemDefault()).toLocalDate().plusDays(1);
        return new Date(startOf(next).getTime() - 1);
    }

    /** The toolbar's Acknowledged list reaches back to the start of today only; every other search has no bound. */
    private Date acknowledgedSince(InboxhubQuery query) {
        if (!Boolean.TRUE.equals(query.getAcknowledgedToday()) || query.getStatusFilter() != StatusFilter.ACKNOWLEDGED) {
            return null;
        }
        return Date.from(LocalDate.now(clock).atStartOfDay(clock.getZone()).toInstant());
    }

    /**
     * Completes a search: which provider and which patient it is about, and which kinds of report.
     *
     * @param patient the patient chosen beside the list, or {@code null}; 0 for reports without a patient
     * @param kind    the kind of report chosen there (doc, lab, hrm or all), or {@code null}
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public void complete(LoggedInInfo user, InboxhubQuery query, String patient, String kind) {
        if (user == null) {
            throw new SecurityException("missing session");
        }
        ProviderSearchFilter providers = query.getProviderSearchFilter();
        if (providers == ProviderSearchFilter.ANY_PROVIDER) {
            query.setSearchProviderNo("-1");
            query.setSearchProviderName("");
        } else if (providers == ProviderSearchFilter.NO_PROVIDER) {
            query.setSearchProviderNo("0");
            query.setSearchProviderName("");
        } else if (Objects.equals(query.getSearchProviderNo(), "0") || Objects.equals(query.getSearchProviderNo(), "-1")) {
            Provider own = user.getLoggedInProvider();
            query.setSearchProviderNo(user.getLoggedInProviderNo());
            query.setSearchProviderName(own == null ? "" : own.getFormattedName());
        }

        // Reports without a patient have no name to search for.
        if (query.getUnmatched()) {
            query.setDemographicNo("0");
            query.setPatientFirstName("");
            query.setPatientLastName("");
            query.setPatientHealthNumber("");
        }
        if (patient != null) {
            query.setDemographicNo(patient);
        }
        if (kind != null) {
            InboxhubQuery.TypeFilter only = InboxhubQuery.TypeFilter.fromValue(kind.toLowerCase(Locale.ROOT));
            if (only != InboxhubQuery.TypeFilter.ALL) {
                query.setDoc(only == InboxhubQuery.TypeFilter.DOC);
                query.setLab(only == InboxhubQuery.TypeFilter.LAB);
                query.setHrm(only == InboxhubQuery.TypeFilter.HRM);
            }
        }
    }

    /** The counts that belong to a search, out of all the counts that were read for it. */
    public InboxCounts countsOf(InboxhubQuery query, CategoryData categories) {
        boolean all = isForAllKinds(query);
        int hospitalReports = categories.getMatchedHRMCount() + categories.getUnmatchedHRMCount();
        int documents = 0;
        if (query.getDoc() || all) {
            // Hospital reports are among the documents of a patient.
            documents = isForPatients(query) ? categories.getTotalDocs() - categories.getUnmatchedDocs() - hospitalReports
                    : query.getUnmatched() ? categories.getUnmatchedDocs() : categories.getTotalDocs() - hospitalReports;
        }
        int labs = 0;
        if (query.getLab() || all) {
            labs = isForPatients(query) ? categories.getTotalLabs() - categories.getUnmatchedLabs()
                    : query.getUnmatched() ? categories.getUnmatchedLabs() : categories.getTotalLabs();
        }
        if (!(query.getHrm() || all) || Boolean.TRUE.equals(query.getAbnormalBool())) {
            hospitalReports = 0;
        } else if (isForPatients(query)) {
            hospitalReports = categories.getMatchedHRMCount();
        } else if (query.getUnmatched()) {
            hospitalReports = categories.getUnmatchedHRMCount();
        }
        return new InboxCounts(documents, labs, hospitalReports);
    }

    private static boolean isForAllKinds(InboxhubQuery query) {
        return !query.getDoc() && !query.getLab() && !query.getHrm();
    }
}
