/**
 * Copyright (c) 2008-2012 Indivica Inc.
 * <p>
 * This software is made available under the terms of the
 * GNU General Public License, Version 2, 1991 (GPLv2).
 * License details are available via "indivica.ca/gplv2"
 * and "gnu.org/licenses/gpl-2.0.html".
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.lab.ca.on;

import java.util.*;
import java.util.function.Predicate;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.DateSearchType;
import io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService.ReportGroup;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao.PatientSearch;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/** Supplies inbox HRM results with provider, patient, date and review-status filters. */
public class HRMResultsData {

    private static Logger logger = MiscUtils.getLogger();
    private HRMDocumentDao hrmDocumentDao = (HRMDocumentDao) SpringUtils.getBean(HRMDocumentDao.class);
    private HRMDocumentToProviderDao hrmDocumentToProviderDao = (HRMDocumentToProviderDao) SpringUtils.getBean(HRMDocumentToProviderDao.class);
    private HRMDocumentToDemographicDao hrmDocumentToDemographicDao = (HRMDocumentToDemographicDao) SpringUtils.getBean(HRMDocumentToDemographicDao.class);
    private DemographicManager demographicManager = SpringUtils.getBean(DemographicManager.class);

    /** Creates a result reader backed by the configured HRM and demographic services. */
    public HRMResultsData() {
    }

    /**
     * Loads HRM results without patient-name or demographic restrictions.
     *
     * @param loggedInInfo authenticated caller used for demographic access
     * @param providerNo provider identifier, empty/null for all or "0" for unassigned
     * @param status empty for all, null/N for unsigned, A/F for signed-off reports
     * @param newestDate optional newest received-date bound
     * @param oldestDate optional oldest received-date bound
     * @param isPaged whether to limit the DAO result page
     * @param page requested page number
     * @param pageSize maximum results per page
     * @return HRM results keyed internally by report identity
     */
    public Collection<LabResultData> populateHRMdocumentsResultsData(LoggedInInfo loggedInInfo, String providerNo, String status, Date newestDate, Date oldestDate,
                                                                     boolean isPaged, Integer page, Integer pageSize) {
        return populateHRMdocumentsResultsData(loggedInInfo, providerNo, "", "", "", null, status, newestDate, oldestDate, isPaged, page, pageSize);
    }


    /**
     * Loads HRM results while keeping sign-off status independent of viewing.
     *
     * @param loggedInInfo authenticated caller used for demographic access
     * @param providerNo provider identifier, empty/null for all or "0" for unassigned
     * @param firstName optional patient given-name search
     * @param lastName optional patient surname search
     * @param hin optional patient health-number search
     * @param demographicNumber optional specific patient identifier
     * @param status empty for all, null/N for unsigned, A/F for signed-off reports
     * @param newestDate optional newest received-date bound
     * @param oldestDate optional oldest received-date bound
     * @param isPaged whether to limit the DAO result page
     * @param page requested page number
     * @param pageSize maximum results per page
     * @return HRM results keyed internally by report identity
     */
    public Collection<LabResultData> populateHRMdocumentsResultsData(LoggedInInfo loggedInInfo, String providerNo, String firstName, String lastName, String hin, String demographicNumber, String status, Date newestDate, Date oldestDate,
                                                                     boolean isPaged, Integer page, Integer pageSize) {
        return populateHRMdocumentsResultsData(loggedInInfo, providerNo, firstName, lastName, hin, demographicNumber, status, newestDate, oldestDate, isPaged, page, pageSize, null);
    }

    /**
     * As above, additionally keeping only reports signed off at or after {@code signedOffSince}.
     *
     * @param signedOffSince inclusive lower bound on the sign-off time, or null for none; the
     *                       Inbox Hub sets it to list the reports signed off today
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public Collection<LabResultData> populateHRMdocumentsResultsData(LoggedInInfo loggedInInfo, String providerNo, String firstName, String lastName, String hin, String demographicNumber, String status, Date newestDate, Date oldestDate,
                                                                     boolean isPaged, Integer page, Integer pageSize, Date signedOffSince) {
        if (providerNo == null || "".equals(providerNo)) {
            providerNo = "%";
        } else if (providerNo.equalsIgnoreCase("0")) {
            providerNo = "-1";
        }

        // Viewing and signing off are independent. A report can be signed off
        // without first being opened here, and must remain in the review filters.
        int viewed = 2;
        int signedOff = 0;
        if (status == null || status.equalsIgnoreCase("N")) {
            viewed = 2;
        } else if (status != null && (status.equalsIgnoreCase("A") || status.equalsIgnoreCase("F"))) {
            signedOff = 1;
        }

        if (status != null && status.equalsIgnoreCase("")) {
            viewed = 2;
            signedOff = 2;
        }

        List<Integer> demographicNumbers = demographicNumber == null ? List.of() : List.of(Integer.valueOf(demographicNumber));
        PatientSearch patient = demographicNumber == null ? PatientSearch.from(firstName, lastName, hin) : null;
        if (patient != null) {
            demographicManager.checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        }
        var mode = SpringUtils.getBean(InboxDateSearchTypeResolver.class).resolve();
        List<HRMDocumentToProvider> hrmDocResultsProvider = hrmDocumentToProviderDao.findForInbox(
                providerNo, demographicNumbers, patient, newestDate, oldestDate, viewed, signedOff,
                isPaged, page, pageSize, signedOffSince, mode);

        return groupReports(loggedInInfo, hrmDocResultsProvider, mode);
    }

    /** Read all unsigned routes in a stable order. A version group can span several pages. */
    public Collection<LabResultData> unsignedForProvider(LoggedInInfo loggedInInfo) {
        String provider = loggedInInfo.getLoggedInProviderNo();
        if (provider == null || provider.isBlank()) return List.of();
        var mode = SpringUtils.getBean(InboxDateSearchTypeResolver.class).resolve();
        int pageSize = 100;
        var pages = java.util.stream.IntStream.iterate(0, page -> page + 1)
                .mapToObj(page -> hrmDocumentToProviderDao.findForInbox(provider, List.of(), null,
                        null, null, 2, 0, true, page, pageSize, null, mode))
                .takeWhile(page -> !page.isEmpty())
                .flatMap(Collection::stream)
                .filter(route -> provider.equals(route.getProviderNo()));
        return groupReports(loggedInInfo, pages::iterator, mode);
    }

    private Collection<LabResultData> groupReports(LoggedInInfo loggedInInfo, Iterable<HRMDocumentToProvider> routes,
            DateSearchType mode) {
        HashMap<ReportGroup, LabResultData> labResults = new HashMap<>();
        HashMap<ReportGroup, HRMReport> labReports = new HashMap<>();
        Set<Integer> seenDocumentIds = new HashSet<>();

        // A report routed to this provider can be filed to a patient they are locked out of. Its
        // row is the patient's name, sex and health number, so it is left out, decided from the
        // link alone before the report or the patient is read. (The patient lookup below refuses
        // such a patient by throwing, which used to fail the whole list.) The module right is not
        // part of this decision: the inbox has always listed a routed report without it.
        Predicate<Collection<HRMDocumentToDemographic>> listable = HRMReportAccess.listFilter(
                SpringUtils.getBean(SecurityInfoManager.class), loggedInInfo, false);

        for (HRMDocumentToProvider hrmDocResult : routes) {
            Integer id = hrmDocResult.getHrmDocumentId();
            // A report can have several provider routes; only distinct documents are versions.
            if (!seenDocumentIds.add(id)) {
                continue;
            }
            List<HRMDocumentToDemographic> hrmDocResultsDemographic = hrmDocumentToDemographicDao.findByHrmDocumentId(id);
            if (!listable.test(hrmDocResultsDemographic)) {
                continue;
            }
            LabResultData lbData = new LabResultData(LabResultData.HRM);

            HRMDocument document = hrmDocumentDao.findById(id).getFirst();

            lbData.dateTime = Objects.toString(document.getTimeReceived(), "");
            lbData.acknowledgedStatus = "U";
            lbData.reportStatus = document.getReportStatus();
            lbData.segmentID = document.getId().toString();
            lbData.setDateObj(mode == DateSearchType.RECEIVED_CREATED
                    ? document.getTimeReceived() : document.getReportDate());
            lbData.patientName = "Not, Assigned";

            // check if patient is matched (the links were read above, for the access decision)
            HRMReport hrmReport = HRMReportParser.parseReport(loggedInInfo, document.getReportFile());
            if (hrmReport == null) continue;

            hrmReport.setHrmDocumentId(id);

            if (hrmDocResultsDemographic.size() > 0) {
                Demographic demographic = demographicManager.getDemographic(loggedInInfo, hrmDocResultsDemographic.get(0).getDemographicNo());
                if (demographic != null) {
                    lbData.patientName = demographic.getLastName() + "," + demographic.getFirstName();
                    lbData.sex = demographic.getSex();
                    lbData.healthNumber = demographic.getHin();
                    lbData.isMatchedToPatient = true;
                }
            } else {
                lbData.sex = hrmReport.getGender();
                lbData.healthNumber = hrmReport.getHCN();
                lbData.patientName = hrmReport.getLegalName();

            }

            lbData.reportStatus = hrmReport.getResultStatus();
            lbData.priority = "----";
            lbData.requestingClient = "";
            lbData.discipline = "HRM";
            lbData.resultStatus = hrmReport.getResultStatus();

            ReportGroup duplicateKey = ReportGroup.forLinks(hrmReport, hrmDocResultsDemographic, id);
            // if no duplicate
            if (!labResults.containsKey(duplicateKey)) {
                labResults.put(duplicateKey, lbData);
                labReports.put(duplicateKey, hrmReport);
            } else // there exists an entry like this one
            {
                HRMReport previousHrmReport = labReports.get(duplicateKey);

                logger.debug("Duplicate report found : previous=" + previousHrmReport.getHrmDocumentId() + ", current=" + hrmReport.getHrmDocumentId());

                // if the current entry is newer than the previous one then replace it, other wise just keep the previous entry
                if (isNewer(hrmReport, previousHrmReport)) {
                    LabResultData olderLabData = labResults.get(duplicateKey);

                    lbData.getDuplicateLabIds().addAll(olderLabData.getDuplicateLabIds());
                    lbData.getDuplicateLabIds().add(previousHrmReport.getHrmDocumentId());

                    labResults.put(duplicateKey, lbData);
                    labReports.put(duplicateKey, hrmReport);
                } else {
                    LabResultData newerLabData = labResults.get(duplicateKey);
                    newerLabData.getDuplicateLabIds().add(hrmReport.getHrmDocumentId());
                }
            }

        }

        logger.debug("HRM result count: {}", labResults.size());

        return labResults.values();
    }

    public static LabResultData populateHrmResultWithDemographicFromReport(LoggedInInfo loggedInInfo, LabResultData resultData) {
        HRMReport report = HRMReportParser.parseReport(loggedInInfo, Integer.parseInt(resultData.segmentID));
        if (report != null) {
            if (report.getLegalName() != null && !report.getLegalName().replaceAll(",", "").trim().isEmpty()) {
                resultData.patientName = report.getLegalName();
            }
        }

        return resultData;
    }

    public static String getMessageDate(String messageUniqueId) {
        String[] parts = messageUniqueId.split("\\^");
        if (parts.length > 5) {
            return parts[5];
        }
        return null;
    }

    /**
     * @return true if the currentEntry is deemed to be newer than the previousEntry
     * <Hospital Report Manager Process Date>^<Accession Number>^<Sending Facility>^<Report Class>^<Report Number>^<Message Date>^<Environment Mode>^<Site Instance>^<Report Status>^<Visit Number>
     */
    public static boolean isNewer(HRMReport currentEntry, HRMReport previousEntry) {
        // try to parse messageUniqueId for date portion to compare, no gurantees it exists or is well formed.
        try {
            String currentUid = currentEntry.getMessageUniqueId();
            String previousUid = previousEntry.getMessageUniqueId();
            String currentDatePart = getMessageDate(currentUid);
            String previousDatePart = getMessageDate(previousUid);
            long currentDateNum = Long.parseLong(currentDatePart);
            long previousDateNum = Long.parseLong(previousDatePart);

            if (currentDateNum > previousDateNum) return (true);
            if (currentDateNum < previousDateNum) return (false);
            // if they are equal, then we can not determine it based on this field
        } catch (Exception e) {
            // can ignore, messageUniqueId's are note guranteed to exist, nor their format.
            logger.debug("Error attempting to use messageUniqueId, currentUid=" + currentEntry.getMessageUniqueId() + ", prevUId=" + previousEntry.getMessageUniqueId(), e);
        }

        logger.debug("could not determine newer based on messageUniqueId");

        // try to pick the one that's not canceled.
        if (!"C".equals(currentEntry.getResultStatus()) && "C".equals(previousEntry.getResultStatus())) return (true);
        if ("C".equals(currentEntry.getResultStatus()) && !"C".equals(previousEntry.getResultStatus())) return (false);
        // if both canceled or neither canceled then we can't figure it out from this field.

        // at this point I have to make a random guess, we know it's a duplicate but we can't tell which is newer.
        return (currentEntry.getHrmDocumentId() > previousEntry.getHrmDocumentId());
    }

}
