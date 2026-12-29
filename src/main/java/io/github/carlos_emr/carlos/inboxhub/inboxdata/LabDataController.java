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

import org.apache.commons.lang3.time.DateFormatUtils;
import io.github.carlos_emr.carlos.commn.dao.InboxResultsDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.inboxhub.query.InboxhubQuery;
import io.github.carlos_emr.carlos.inboxhub.query.InboxhubQuery.ProviderSearchFilter;
import io.github.carlos_emr.carlos.inboxhub.query.InboxhubQuery.StatusFilter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.HRMResultsData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.mds.data.CategoryData;
import io.github.carlos_emr.carlos.mds.data.ProviderData;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Controller for managing laboratory and medical document data in the InboxHub system.
 *
 * <p>This controller provides comprehensive functionality for retrieving, filtering, and processing
 * laboratory results, medical documents, and Hospital Report Manager (HRM) records. It serves as the
 * primary data access layer for the InboxHub feature, handling various types of medical data including:</p>
 *
 * <ul>
 *   <li>Laboratory results (CML, HL7 TEXT, MDS formats)</li>
 *   <li>Medical documents</li>
 *   <li>Hospital Report Manager (HRM) documents</li>
 *   <li>Reference and consultation documents (REF_I12, ORU_R01)</li>
 * </ul>
 *
 * <p>The controller supports advanced filtering capabilities including:</p>
 * <ul>
 *   <li>Provider-based filtering (specific provider, all providers, or unclaimed)</li>
 *   <li>Patient-based filtering (demographic matching, name, health number)</li>
 *   <li>Status filtering (new, acknowledged, filed)</li>
 *   <li>Date range filtering</li>
 *   <li>Abnormal results filtering</li>
 *   <li>Document type filtering (lab, doc, HRM, or all)</li>
 * </ul>
 *
 * <p>Key healthcare features include:</p>
 * <ul>
 *   <li>Status-preserving laboratory result pagination</li>
 *   <li>URL generation for different lab display types with proper encoding</li>
 *   <li>Category-based document counting for inbox organization</li>
 *   <li>Support for matched and unmatched patient records</li>
 * </ul>
 *
 * @see InboxhubQuery
 * @see LabResultData
 * @see CategoryData
 * @see CommonLabResultData
 * @see HRMResultsData
 * @since 2026-01-24
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
public class LabDataController {

    private boolean providerSearch;
    private boolean patientSearch;
    /** The clinic's clock: "today" for the toolbar's Acknowledged list is the clinic's day. */
    private final Clock clock;

    /**
     * Constructs a new LabDataController with default search settings.
     *
     * <p>Initializes the controller with both provider and patient search enabled by default.
     * These flags control whether provider-specific and patient-specific filtering is applied
     * when retrieving laboratory and document data.</p>
     */
    public LabDataController() {
        this(Clock.systemDefaultZone());
    }

    /** Lets a test fix "today" for the toolbar's Acknowledged list. */
    LabDataController(Clock clock) {
        providerSearch = true;
        patientSearch = true;
        this.clock = clock;
    }

    /**
     * Converts a string date representation to a Date object.
     *
     * <p>Parses a date string in ISO 8601 format (yyyy-MM-dd) and converts it to a java.util.Date
     * object. The conversion uses the system default time zone and sets the time to the start of
     * day (00:00:00). If the input string is empty or not in the expected format, returns null.</p>
     *
     * <p>This method is used throughout the InboxHub system to convert user-provided date strings
     * from query parameters into Date objects for database queries and date range filtering.</p>
     *
     * @param stringDate String the date string to convert in yyyy-MM-dd format
     * @return Date the converted Date object set to start of day in system default timezone,
     *         or null if the input is empty or cannot be parsed
     */
    public Date convertDate(String stringDate) {
        if (!stringDate.isEmpty()) {
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern(DateFormatUtils.ISO_DATE_FORMAT.getPattern());
            try {
                LocalDate localDate = LocalDate.parse(stringDate, formatter);
                Instant instant = localDate.atStartOfDay(ZoneId.systemDefault()).toInstant();
                return Date.from(instant);
            } catch (DateTimeParseException e) {
                MiscUtils.getLogger().error(e);
                return null;
            }
        }
        return null;
    }

    /**
     * Generates display URLs for laboratory results and medical documents.
     *
     * <p>Creates properly formatted and URL-encoded links for viewing different types of laboratory
     * results and medical documents in the EMR system. The method determines the appropriate display
     * JSP or servlet based on the result type and constructs URLs with all necessary query parameters.</p>
     *
     * <p>Supported result types and their display destinations:</p>
     * <ul>
     *   <li><b>MDS</b>: Routed to /oscarMDS/ViewSegmentDisplay for Medical Data Systems results</li>
     *   <li><b>CML</b>: Routed to /lab/CA/ON/ViewCMLDisplay for Ontario CML lab results</li>
     *   <li><b>HL7 TEXT</b>: Generic HL7 display via /lab/CA/ALL/ViewLabDisplay, stored referrals
     *     (REF_I12) included: they are not local consultations, so the consultation page cannot show them</li>
     *   <li><b>Document</b>: Routed to /documentManager/ViewShowDocument for medical documents</li>
     *   <li><b>HRM</b>: Hospital Report Manager display via /hospitalReportManager/Display with duplicate handling</li>
     *   <li><b>Other</b>: Default BC lab display via /lab/CA/BC/ViewLabDisplay</li>
     * </ul>
     *
     * <p>All URLs include properly encoded parameters for segment ID, provider numbers, result status,
     * patient demographics, and search criteria to maintain context when viewing results.</p>
     *
     * @param results ArrayList&lt;LabResultData&gt; the list of laboratory results to generate links for
     * @param query InboxhubQuery the query object containing search parameters and filters
     * @param contextPath String the web application context path for URL construction
     * @param providerNo String the provider number of the currently logged-in user
     * @return ArrayList&lt;String&gt; list of fully constructed and encoded URLs for each lab result,
     *         in the same order as the input results
     */
    public ArrayList<String> getLabLink(ArrayList<LabResultData> results, InboxhubQuery query, String contextPath, String providerNo) {
        ArrayList<String> labLinks = new ArrayList<String>();
        for (int i = 0; i < results.size(); i++) {
            StringBuilder url = new StringBuilder(contextPath);
            LabResultData labResult = results.get(i);
            //Setting inbox item type:
            if (labResult.isMDS()) {
                url.append("/oscarMDS/ViewSegmentDisplay?");
            }
            else if (labResult.isCML()) {
                url.append("/lab/CA/ON/ViewCMLDisplay?");
            }
            else if (labResult.isHL7TEXT()) {
                url.append("/lab/CA/ALL/ViewLabDisplay?inWindow=true");
                // Open the report represented by this row, including a filed older
                // version. Substituting another version breaks the row's identity
                // and can acknowledge a different report from the one selected.
                url.append("&showLatest=false");
            }
            else if (labResult.isDocument()) {
                url.append("/documentManager/ViewShowDocument?inWindow=true");
            }
            else if (labResult.isHRM()) {
                // inWindow marks a report the INBOX opened, the same way the HL7 and document
                // links above do. The HRM viewer closes itself after a sign-off only when it sees
                // this: ticklers and the eChart open the very same route in a popup, and closing
                // those would take away the revoke affordance they rely on.
                url.append("/hospitalReportManager/Display?inWindow=true");
                StringBuilder duplicateLabIds=new StringBuilder();
                for (Integer duplicateLabId : labResult.getDuplicateLabIds())
                {
                    if (duplicateLabIds.length()>0) duplicateLabIds.append(',');
                    duplicateLabIds.append(duplicateLabId);
                }
                url.append("&duplicateLabIds=");
                url.append(encodeURL(duplicateLabIds.toString()));
                url.append("&id=");
                url.append(encodeURL(labResult.getSegmentID()));
            }
            else {
                url.append("/lab/CA/BC/ViewLabDisplay?");
            }
            url.append("&segmentID=");
            url.append(encodeURL(labResult.getSegmentID()));
            url.append("&providerNo=");
            url.append(encodeURL(providerNo));
            url.append("&searchProviderNo=");
            url.append(encodeURL(query.getSearchProviderNo()));
            url.append("&status=");
            url.append(encodeURL(labResult.resultStatus));
            url.append("&demoName=");
            url.append(encodeURL(labResult.getPatientName()));
            labLinks.add(url.toString());
        }
        return labLinks;
    }

    /**
     * Retrieves category data and document counts for the InboxHub based on query parameters.
     *
     * <p>Creates and populates a CategoryData object containing comprehensive statistics about
     * laboratory results, medical documents, and HRM records matching the query criteria. The
     * category data includes document counts by type, patient lists, and filtering metadata.</p>
     *
     * <p>The method analyzes the query to determine search modes:</p>
     * <ul>
     *   <li><b>Provider search disabled</b>: When searchProviderNo is "-1" (all providers)</li>
     *   <li><b>Patient search disabled</b>: When no demographic number, patient name, or health number provided</li>
     * </ul>
     *
     * <p>The CategoryData object provides counts for:</p>
     * <ul>
     *   <li>Total documents (matched and unmatched)</li>
     *   <li>Total laboratory results (matched and unmatched)</li>
     *   <li>Total HRM documents (matched and unmatched)</li>
     *   <li>Patient lists associated with the results</li>
     * </ul>
     *
     * <p>These counts are essential for displaying inbox statistics, pagination controls,
     * and category filters in the InboxHub user interface.</p>
     *
     * @param query InboxhubQuery the query object containing search filters including patient demographics,
     *              provider number, status filter, abnormal filter, and date range
     * @return CategoryData the populated category data object containing document counts and patient lists,
     *         or throws if population fails
     */
    public CategoryData getCategoryData(InboxhubQuery query) {
        return getCategoryData(null, query);
    }

    /**
     * As {@link #getCategoryData(InboxhubQuery)}, leaving out of the HRM counts and the patient
     * list any patient the signed-in user may not open.
     *
     * @param loggedInInfo LoggedInInfo the signed-in user; {@code null} applies no patient rule
     * @param query InboxhubQuery the search filters
     * @return CategoryData the populated counts and patient list
     */
    public CategoryData getCategoryData(LoggedInInfo loggedInInfo, InboxhubQuery query) {
        return loadCategories(loggedInInfo, query, true);
    }

    /** Read authorized counts for the form without assembling the closed patient sidebar. */
    public CategoryData getCategoryTotals(LoggedInInfo loggedInInfo, InboxhubQuery query) {
        return loadCategories(Objects.requireNonNull(loggedInInfo), query, false);
    }

    private CategoryData loadCategories(LoggedInInfo loggedInInfo, InboxhubQuery query, boolean includePatients) {
        if (Objects.equals(query.getSearchProviderNo(), "-1")) {
            providerSearch = false;
        }
        if ((query.getDemographicNo() == null || query.getDemographicNo().equals("0")) && query.getPatientFirstName().isEmpty() && query.getPatientLastName().isEmpty() && query.getPatientHealthNumber().isEmpty()) {
            patientSearch = false;
        }

        CategoryData categoryData = new CategoryData(query.getPatientLastName(), query.getPatientFirstName(), query.getPatientHealthNumber(), patientSearch, providerSearch, query.getSearchProviderNo(), query.getStatusFilter().getValue(), query.getAbnormalFilter().getValue(), query.getStartDate(), query.getEndDate());
        Date cutoff = acknowledgedSince(query);
        if (cutoff != null) {
            categoryData.setAcknowledgedSince(cutoff.toInstant());
        }
        if (loggedInInfo != null) {
            categoryData.setPatientFilter(CategoryData.visibilityFor(
                    SpringUtils.getBean(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class), loggedInInfo));
            categoryData.setHrmPatientReadable(io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess
                    .inboxPatientFilter(SpringUtils.getBean(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class), loggedInInfo));
        }
        categoryData.setHrmVersions(SpringUtils.getBean(io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService.class));
        try {
            if (includePatients) {
                categoryData.populateCountsAndPatients();
            } else {
                categoryData.populateCountsOnly(query.getUnmatched());
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Could not read inbox category counts", e);
        }
        return categoryData;
    }

    /**
     * Retrieves laboratory results, medical documents, and HRM data based on query parameters.
     *
     * <p>This is the primary data retrieval method for the InboxHub, aggregating results from multiple
     * data sources (laboratory results, medical documents, Hospital Report Manager records) into a
     * unified list. The method applies various filters including provider, patient demographics,
     * status, date range, and abnormal results flags.</p>
     *
     * <p>Data source selection logic:</p>
     * <ul>
     *   <li>If no type flags are set (lab, doc, hrm all false), retrieves data from all sources</li>
     *   <li>If specific type flags are set, retrieves only the selected types</li>
     *   <li>Mixed mode: When both lab and doc flags are set, results are interleaved</li>
     * </ul>
     *
     * <p>Special processing for laboratory results:</p>
     * <ul>
     *   <li>Uses a laboratory page size of 100 results</li>
     *   <li>Preserves all laboratory rows selected by the query, including version history</li>
     * </ul>
     *
     * <p>HRM-specific behavior:</p>
     * <ul>
     *   <li>HRM results are excluded when abnormal filter is explicitly enabled</li>
     *   <li>Provider filtering for HRM uses empty string for "ANY_PROVIDER" mode</li>
     * </ul>
     *
     * <p>The method uses pagination (configurable page size, default handling) and supports
     * both matched and unmatched patient records. All date conversions use the convertDate
     * method for consistent ISO 8601 formatting.</p>
     *
     * @param loggedInInfo LoggedInInfo the logged-in user session information for security context
     * @param query InboxhubQuery the query object containing all search parameters, filters, pagination
     *              settings, and type flags (lab, doc, hrm)
     * @return ArrayList&lt;LabResultData&gt; unified list of laboratory results, documents, and HRM records
     *         matching the query criteria, with results from
     *         selected data sources combined
     */
    public ArrayList<LabResultData> getLabData(LoggedInInfo loggedInInfo, InboxhubQuery query) {
        Integer page = query.getPage() - 1;
        Integer pageSize = query.getPageSize();

        // Retain the established laboratory page size independently of document pagination.
        Integer labPageSize = 100;

        //Whether to use the paging functionality. Currently setting this to false does not function and crashes the inbox.
        Boolean isPaged = true;
        Boolean mixLabsAndDocs = true;
        Date startDate = convertDate(query.getStartDate());
        Date endDate = convertDate(query.getEndDate());
        CommonLabResultData comLab = new CommonLabResultData();
        InboxResultsDao inboxResultsDao = (InboxResultsDao) SpringUtils.getBean("inboxResultsDao");
        ArrayList<LabResultData> labDocs = new ArrayList<LabResultData>();

        boolean sourcePageOccupied = false;
        var visibility = CategoryData.visibilityFor(
                SpringUtils.getBean(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class), loggedInInfo);
        Boolean all = (!query.getDoc() && !query.getLab() && !query.getHrm());
        mixLabsAndDocs = query.getDoc() && query.getLab();
        Date acknowledgedSince = acknowledgedSince(query);
        if (query.getDoc() || all) {
            var documents = inboxResultsDao.readDocumentResults(query.getSearchProviderNo(), query.getDemographicNo(), query.getPatientFirstName(),
                query.getPatientLastName(), query.getPatientHealthNumber(), query.getStatusFilter().getValue(), isPaged, page, pageSize, mixLabsAndDocs, query.getAbnormalBool(), startDate, endDate, acknowledgedSince);
            sourcePageOccupied = !documents.items().isEmpty();
            for (var batch : com.google.common.collect.Lists.partition(documents.items(), 500)) {
                visibility.prepareDocuments(batch.stream()
                        .map(row -> io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess.number(row.getSegmentID()))
                        .filter(id -> id != null && id > 0).distinct().toList());
                for (var row : batch) {
                    var id = io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess.number(row.getSegmentID());
                    if (id != null && visibility.document(id)) labDocs.add(row);
                }
            }
            if (documents.omittedRows() != 0) org.apache.struts2.ServletActionContext.getRequest()
                    .setAttribute("inboxDocumentsIncomplete", true);
        }
        if (query.getLab() || all) {
            List<LabResultData> labs = comLab.populateLabResultsData(loggedInInfo, query.getSearchProviderNo(), query.getDemographicNo(), query.getPatientFirstName(),
                                                query.getPatientLastName(), query.getPatientHealthNumber(), query.getStatusFilter().getValue(), isPaged, page, labPageSize, mixLabsAndDocs, query.getAbnormalBool(), startDate, endDate, acknowledgedSince);
            // Preserve the rows selected by the status-aware, paginated query. Collapsing
            // accession numbers afterwards hid reports (even from different patients),
            // made All disagree with New/Acknowledged/Filed, and disagreed with the
            // database counts. Version history belongs in the lab viewer, not in a
            // second lossy filter over one page of an already-filtered result set.
            sourcePageOccupied |= !labs.isEmpty();
            for (var batch : com.google.common.collect.Lists.partition(labs, 500)) {
                visibility.prepareLabs(batch.stream()
                        .map(row -> io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess.number(row.getSegmentID()))
                        .filter(id -> id != null && id > 0).distinct().toList());
                for (var row : batch) {
                    var id = io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess.number(row.getSegmentID());
                    var patient = io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess.number(row.getLabPatientId());
                    if (id != null && visibility.lab(id, row.getLabType(), patient)) labDocs.add(row);
                }
            }
        }
        if ((query.getHrm() || all) && (query.getAbnormalBool() == null || !query.getAbnormalBool())) {
            // HRM compares timestamps directly. The clinic date picker includes the whole final day.
            Date newest = endDate == null ? null : Date.from(endDate.toInstant().atZone(ZoneId.systemDefault())
                    .toLocalDate().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().minusMillis(1));
            HRMResultsData hrmResult = new HRMResultsData();
            String searchProvider = query.getProviderSearchFilter().equals(ProviderSearchFilter.ANY_PROVIDER) ? "" : query.getSearchProviderNo();
            labDocs.addAll(hrmResult.populateHRMdocumentsResultsData(loggedInInfo, searchProvider, query.getPatientFirstName(),
                query.getPatientLastName(), query.getPatientHealthNumber(), query.getDemographicNo(), query.getStatusFilter().getValue(), newest, startDate, isPaged, page, pageSize, acknowledgedSince));
            sourcePageOccupied |= hrmResult.isPageOccupied();
        }
        if (sourcePageOccupied && labDocs.isEmpty()) {
            org.apache.struts2.ServletActionContext.getRequest().setAttribute("inboxPageFiltered", true);
        }
        return labDocs;
    }

    /**
     * The earliest acknowledgement the toolbar's Acknowledged list shows: the start of the clinic's
     * day, or null for every other search.
     *
     * <p>The toolbar keeps this bound across pages. It uses the acknowledgement timestamp
     * because a result can be older than the day it was acknowledged (#2515). The search
     * panel's Acknowledged status leaves older acknowledgements reachable.</p>
     *
     * @param query the inbox query being run
     * @return start of today in the clinic's zone when the toolbar asked for today's
     *         acknowledgements and the query is for acknowledged results; otherwise null
     */
    private Date acknowledgedSince(InboxhubQuery query) {
        if (!Boolean.TRUE.equals(query.getAcknowledgedToday())
                || query.getStatusFilter() != StatusFilter.ACKNOWLEDGED) {
            return null;
        }
        return Date.from(LocalDate.now(clock).atStartOfDay(clock.getZone()).toInstant());
    }

    /**
     * Sanitizes and validates InboxHub query parameters from form submission.
     *
     * <p>This method processes and normalizes query parameters received from the InboxHub form,
     * applying business logic and security rules to ensure valid and consistent search criteria.
     * It handles provider filtering, patient matching, and document type selection based on
     * user input and session context.</p>
     *
     * <p>Provider filtering logic:</p>
     * <ul>
     *   <li><b>ANY_PROVIDER</b>: Sets searchProviderNo to "-1" for all providers</li>
     *   <li><b>NO_PROVIDER</b>: Sets searchProviderNo to "0" for unclaimed results</li>
     *   <li><b>Invalid values ("0" or "-1")</b>: Resets to logged-in provider for security</li>
     *   <li>Valid provider number: Preserved as-is</li>
     * </ul>
     *
     * <p>Patient filtering logic:</p>
     * <ul>
     *   <li><b>Unmatched flag set</b>: Forces demographicNo to "0" and clears all patient search fields</li>
     *   <li><b>demographicFilter provided</b>: Overrides query's demographicNo with filter value</li>
     * </ul>
     *
     * <p>Type filtering logic (when typeFilterValue provided):</p>
     * <ul>
     *   <li><b>DOC</b>: Sets doc=true, lab=false, hrm=false</li>
     *   <li><b>LAB</b>: Sets lab=true, doc=false, hrm=false</li>
     *   <li><b>HRM</b>: Sets hrm=true, doc=false, lab=false</li>
     *   <li><b>Other/null</b>: No changes to type flags</li>
     * </ul>
     *
     * <p>This method ensures that queries are properly scoped to the logged-in provider's
     * permissions and that patient privacy is maintained by preventing unauthorized access
     * to all-provider or unclaimed results without proper authorization.</p>
     *
     * @param loggedInInfo LoggedInInfo the logged-in user session containing provider number
     *                     and session attributes for security context
     * @param query InboxhubQuery the query object to sanitize and validate, modified in-place
     * @param demographicFilter String optional demographic number to override query's demographic
     *                          filter, or null to use query's existing value
     * @param typeFilterValue String optional document type filter ("doc", "lab", "hrm"),
     *                        or null to preserve existing type flags
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public void sanitizeInboxFormQuery(LoggedInInfo loggedInInfo, InboxhubQuery query, String demographicFilter, String typeFilterValue) {
        // Callers pass the session login; without one there is no provider to scope the inbox to.
        if (loggedInInfo == null) throw new SecurityException("missing session");
        String loggedInProviderNo = (String) loggedInInfo.getSession().getAttribute("user");
        Provider loggedInProvider = ProviderData.getProvider(loggedInProviderNo);

        //Checking unclaimed vs claimed physician. If no searchAll/providers search filter is provided reset search to logged in providers.
        if (Objects.equals(query.getProviderSearchFilter(), ProviderSearchFilter.ANY_PROVIDER)) {//All
            query.setSearchProviderNo("-1");
            query.setSearchProviderName("");
        }
        else if (Objects.equals(query.getProviderSearchFilter(), ProviderSearchFilter.NO_PROVIDER)) {
            query.setSearchProviderNo("0");
            query.setSearchProviderName("");
        }
        else if (Objects.equals(query.getSearchProviderNo(), "0") || Objects.equals(query.getSearchProviderNo(), "-1")) {
            query.setSearchProviderNo(loggedInProviderNo);
            query.setSearchProviderName(loggedInProvider == null ? "" : loggedInProvider.getFormattedName());
        }

        //checking unmatched vs matched patient. Setting demographic number to 0 will grab inbox objects with no patient attached. This should overwrite all current patient queries.
        if (query.getUnmatched()) {
            query.setDemographicNo("0");
            query.setPatientFirstName("");
            query.setPatientLastName("");
            query.setPatientHealthNumber("");
        }

        if (demographicFilter != null) {
            query.setDemographicNo(demographicFilter);
        }

        if (typeFilterValue != null) {
            InboxhubQuery.TypeFilter typeFilter = InboxhubQuery.TypeFilter.fromValue(typeFilterValue.toLowerCase());
            switch (typeFilter) {
                case DOC: query.setLab(false); query.setDoc(true); query.setHrm(false); break;
                case LAB: query.setLab(true); query.setDoc(false); query.setHrm(false); break;
                case HRM: query.setLab(false); query.setDoc(false); query.setHrm(true); break;
                default: break;
            }
        }
    }

    /**
     * Configures the query to display only unclaimed inbox results.
     *
     * <p>When the unclaimed parameter is set to "1", this method resets the query to a specific
     * configuration designed to show only unclaimed (unassigned) laboratory results and documents.
     * This is a common use case in healthcare workflows where results need to be triaged and
     * assigned to providers.</p>
     *
     * <p>Unclaimed query configuration:</p>
     * <ul>
     *   <li>Resets all existing query parameters to defaults (preserving null session)</li>
     *   <li>Sets provider filter to NO_PROVIDER mode (searchProviderNo = "0")</li>
     *   <li>Sets status filter to NEW only (excludes acknowledged and filed results)</li>
     * </ul>
     *
     * <p>If the unclaimed parameter is null or not "1", the method returns immediately without
     * modifying the query, allowing other filtering criteria to remain active.</p>
     *
     * @param query InboxhubQuery the query object to configure for unclaimed results, modified in-place
     * @param unclaimed String flag indicating whether to show unclaimed results, must be "1" to activate,
     *                  null or any other value leaves query unchanged
     */
    public void setInboxFormQueryUnclaimed(InboxhubQuery query, String unclaimed) {
        if (unclaimed == null || !unclaimed.equals("1")) { return; }
        query.reset(null);
        query.setSearchAll(ProviderSearchFilter.NO_PROVIDER.getValue());
        query.setStatus(StatusFilter.NEW.getValue());
    }

    /**
     * Calculates total result counts for documents, labs, and HRM records based on query filters.
     *
     * <p>This method computes comprehensive statistics about the number of results matching the
     * query criteria, broken down by document type (documents, laboratory results, HRM records).
     * The counts are calculated from pre-populated CategoryData and are essential for displaying
     * pagination controls, result summaries, and category tabs in the InboxHub interface.</p>
     *
     * <p>Type selection logic:</p>
     * <ul>
     *   <li>If no type flags are set (lab, doc, hrm all false), counts all three types</li>
     *   <li>If specific type flags are set, counts only the selected types</li>
     * </ul>
     *
     * <p>Special handling for HRM counts:</p>
     * <ul>
     *   <li>HRM results are excluded when abnormal filter is explicitly enabled</li>
     *   <li>This prevents HRM records from appearing in abnormal results views</li>
     * </ul>
     *
     * <p>The method delegates to private helper methods (getDocumentCount, getLabCount, getHRMCount)
     * which apply patient search and unmatched filtering logic to the CategoryData counts.</p>
     *
     * @param query InboxhubQuery the query object containing type flags (doc, lab, hrm) and
     *              abnormal filter settings
     * @param categoryData CategoryData pre-populated category data containing total, matched,
     *                     and unmatched counts for all document types
     * @return int[] array of four integers containing:
     *         [0] total documents count (excluding HRMs),
     *         [1] total laboratory results count,
     *         [2] total HRM records count,
     *         [3] combined total of all selected types
     */
    public int[] getTotalResultsCountBasedOnQuery(InboxhubQuery query, CategoryData categoryData) {
        int totalDocsCount = 0;
        int totalLabsCount = 0;
        int totalHRMCount = 0;
        int totalResultsCount = 0;

        Boolean all = (!query.getDoc() && !query.getLab() && !query.getHrm());

        // Documents
        if (query.getDoc() || all) {
            totalDocsCount = getDocumentCount(query, categoryData);
            totalResultsCount += totalDocsCount;
        }

        // Labs
        if (query.getLab() || all) {
            totalLabsCount = getLabCount(query, categoryData);
            totalResultsCount += totalLabsCount;
        }

        // HRMs
        if ((query.getHrm() || all) && (query.getAbnormalBool() == null || !query.getAbnormalBool())) {
            totalHRMCount = getHRMCount(query, categoryData);
            totalResultsCount += totalHRMCount;
        }

        int[] resultCounts = {0, 0, 0, 0};
        // Set values in the result array
        resultCounts[0] = totalDocsCount;   // Docs count
        resultCounts[1] = totalLabsCount;   // Labs count
        resultCounts[2] = totalHRMCount;    // HRMs count
        resultCounts[3] = totalResultsCount; // Total count

        return resultCounts;
    }

    private String encodeURL(String url) {
        // An HRM report without a ResultStatus element has no status at all (#7001). One such
        // report must not stop the links for every other result on the page from being built.
        if (url == null) {
            return "";
        }
        String encodedUrl = "";
        try {
            encodedUrl = URLEncoder.encode(url, StandardCharsets.UTF_8.toString());
        } catch (UnsupportedEncodingException e) {
            MiscUtils.getLogger().error(e);
        }
        return encodedUrl;
    }

    /*
     * Subtracting MatchedHRMCount and UnmatchedHRMCount from total docs because totalDocs include both documents and HRMs
     */
    private int getDocumentCount(InboxhubQuery query, CategoryData categoryData) {
        int documentCount = 0;
        if (patientSearch) {
            documentCount = (categoryData.getTotalDocs() - categoryData.getUnmatchedDocs()) - categoryData.getMatchedHRMCount() - categoryData.getUnmatchedHRMCount();
        } else if (query.getUnmatched()) {
            documentCount = categoryData.getUnmatchedDocs();
        } else {
            documentCount = categoryData.getTotalDocs() - categoryData.getMatchedHRMCount() - categoryData.getUnmatchedHRMCount();
        }
        return documentCount;
    }

    private int getLabCount(InboxhubQuery query, CategoryData categoryData) {
        int labCount = 0;
        if (patientSearch) {
            labCount = categoryData.getTotalLabs() - categoryData.getUnmatchedLabs();
        } else if (query.getUnmatched()) {
            labCount = categoryData.getUnmatchedLabs();
        } else {
            labCount = categoryData.getTotalLabs();
        }
        return labCount;
    }

    private int getHRMCount(InboxhubQuery query, CategoryData categoryData) {
        int hrmCount = 0;
        if (patientSearch) {
            hrmCount = categoryData.getMatchedHRMCount();
        } else if (query.getUnmatched()) {
            hrmCount = categoryData.getUnmatchedHRMCount();
        } else {
            hrmCount = categoryData.getMatchedHRMCount() + categoryData.getUnmatchedHRMCount();
        }
        return hrmCount;
    }
}
