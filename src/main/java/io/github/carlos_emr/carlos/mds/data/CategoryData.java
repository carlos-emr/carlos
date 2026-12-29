/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.mds.data;

import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.Counts;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.DateSearchType;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.Filter;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.Operation;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.PatientCount;
import io.github.carlos_emr.carlos.commn.dao.LegacyLabInboxDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService;
import io.github.carlos_emr.carlos.inboxhub.inboxdata.InboxPatientFilter;
import io.github.carlos_emr.carlos.lab.ca.on.HRMResultsData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.persistence.PersistenceException;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntPredicate;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;

/**
 * Aggregates scoped inbox counts and visible patient summaries across documents,
 * laboratories, and Hospital Report Manager (HRM) records using {@link InboxCategoryDao}.
 *
 * <p>Date bounds are strictly validated before preference or DAO access. A single
 * {@link DateSearchType} snapshot is resolved per population and reused across all
 * category queries and lazy normal/abnormal count calculations. On any population
 * failure, the instance enters a fail-closed state in which all count, patient, and
 * hash accessors throw {@link IllegalStateException} until a subsequent population
 * succeeds cleanly.</p>
 *
 * @since 2026-12-19
 */
public class CategoryData {

    private static final String ABNORMAL_ONLY = "abnormalOnly";
    private static final long FNV_OFFSET_BASIS = 0xcbf29ce484222325L;
    private static final long FNV_PRIME = 0x100000001b3L;

    private final InboxCategoryDao injectedCategoryDao;
    private final InboxDateSearchTypeResolver injectedDateSearchTypeResolver;

    private final String patientLastName;
    private final String patientFirstName;
    private final String patientHealthNumber;
    private final boolean patientSearch;
    private final boolean providerSearch;
    private final String targetProviderNo;
    private final String status;
    private final String abnormalStatus;
    private final String startDate;
    private final String endDate;

    private Instant acknowledgedSince;
    private InboxPatientFilter patientFilter;
    private IntPredicate hrmPatientReadable;
    private HrmVersionService hrmVersions;

    private DateSearchType activeDateSearchType;
    private boolean populated;
    private boolean populationFailed;

    private int totalDocs;
    private int totalLabs;
    private int totalNumDocs;
    private int unmatchedDocs;
    private int unmatchedLabs;
    private int matchedHRMCount;
    private int unmatchedHRMCount;
    private Integer lazyAbnormalCount;
    private long categoryHash;

    private final HashMap<Integer, PatientInfo> patients = new HashMap<>();

    /**
     * Creates a category aggregator resolving Spring-managed DAO and date-mode collaborators.
     *
     * @param patientLastName     String optional patient surname filter
     * @param patientFirstName    String optional patient given-name filter
     * @param patientHealthNumber String optional patient HIN filter (preserved unmodified for null-HIN semantics)
     * @param patientSearch       boolean whether patient filters restrict unmatched counts
     * @param providerSearch      boolean whether provider filtering applies
     * @param targetProviderNo    String target provider number
     * @param status              String routing status code
     * @param abnormalStatus      String normal/abnormal filter ({@code "all"}, {@code "normalOnly"}, {@code "abnormalOnly"})
     * @param startDate           String optional inclusive start date bound
     * @param endDate             String optional inclusive end date bound
     */
    public CategoryData(
            String patientLastName,
            String patientFirstName,
            String patientHealthNumber,
            boolean patientSearch,
            boolean providerSearch,
            String targetProviderNo,
            String status,
            String abnormalStatus,
            String startDate,
            String endDate) {
        this(null, null, patientLastName, patientFirstName, patientHealthNumber,
                patientSearch, providerSearch, targetProviderNo, status, abnormalStatus,
                startDate, endDate);
    }

    /**
     * Package-private constructor accepting explicit DAO and date-mode collaborators for testing.
     */
    CategoryData(
            InboxCategoryDao categoryDao,
            InboxDateSearchTypeResolver dateSearchTypeResolver,
            String patientLastName,
            String patientFirstName,
            String patientHealthNumber,
            boolean patientSearch,
            boolean providerSearch,
            String targetProviderNo,
            String status,
            String abnormalStatus,
            String startDate,
            String endDate) {
        this.injectedCategoryDao = categoryDao;
        this.injectedDateSearchTypeResolver = dateSearchTypeResolver;
        this.patientLastName = patientLastName;
        this.patientFirstName = patientFirstName;
        this.patientHealthNumber = patientHealthNumber;
        this.patientSearch = patientSearch;
        this.providerSearch = providerSearch;
        this.targetProviderNo = targetProviderNo;
        this.status = status;
        this.abnormalStatus = abnormalStatus;
        this.startDate = startDate;
        this.endDate = endDate;
    }

    /**
     * Builds a request-local {@link InboxPatientFilter} backed by lazy Spring batch loaders
     * for lab patient routes and stored inbox documents.
     *
     * @param security SecurityInfoManager authorization collaborator
     * @param actor    LoggedInInfo authenticated user (null refuses patient-bound reports)
     * @return InboxPatientFilter configured visibility filter
     */
    public static InboxPatientFilter visibilityFor(SecurityInfoManager security, LoggedInInfo actor) {
        return new InboxPatientFilter(
                security,
                actor,
                ids -> SpringUtils.getBean(PatientLabRoutingDao.class).findRoutesByLabNos(ids),
                ids -> SpringUtils.getBean(DocumentDao.class).findInboxDocuments(ids));
    }

    /** Restrict all categories to acknowledgements at or after the toolbar's clinic-day boundary. */
    public void setAcknowledgedSince(Instant acknowledgedSince) {
        this.acknowledgedSince = acknowledgedSince;
    }

    /**
     * Configures the document/lab visibility filter applied to patient-scoped queries.
     *
     * @param visibility InboxPatientFilter optional visibility predicate loader
     */
    public void setPatientFilter(InboxPatientFilter visibility) {
        this.patientFilter = visibility;
    }

    /**
     * Configures the per-patient readability predicate applied to matched HRM counts.
     *
     * @param readable IntPredicate predicate returning true when a patient's HRM reports are visible
     */
    public void setHrmPatientReadable(IntPredicate readable) {
        this.hrmPatientReadable = readable;
    }

    /**
     * Configures the version choice of the HRM list, so that a report counts once, as its newest version.
     *
     * @param versions HrmVersionService version service; {@code null} counts every stored version
     */
    public void setHrmVersions(HrmVersionService versions) {
        this.hrmVersions = versions;
    }

    /**
     * Validates date bounds, resolves the configured date-search mode once, executes all
     * applicable category count queries, and publishes aggregated totals and sorted patient summaries.
     *
     * @throws SQLException when any database or Spring/JPA data-access failure occurs
     */
    public void populateCountsAndPatients() throws SQLException {
        populate(true, false);
    }

    /**
     * Populate only the Inbox Hub badges and unmatched section. Report visibility still needs
     * each patient/report pair, but the collapsed sidebar needs no names, summaries or sorting.
     *
     * @param unmatchedOnly whether to omit all matched reports
     * @throws SQLException if a category count fails
     */
    public void populateCountsOnly(boolean unmatchedOnly) throws SQLException {
        populate(false, unmatchedOnly);
    }

    private void populate(boolean includePatients, boolean unmatchedOnly) throws SQLException {
        this.populationFailed = true;
        this.populated = false;
        this.lazyAbnormalCount = null;
        this.patients.clear();

        validateDateBounds();

        try {
            DateSearchType snapshotMode = resolveDateSearchTypeResolver().resolve();
            this.activeDateSearchType = snapshotMode;
            Filter filter = buildFilter(snapshotMode);
            InboxCategoryDao dao = resolveCategoryDao();

            Map<Integer, PatientInfo> assembledPatients = new HashMap<>();

            boolean skipHrm = ABNORMAL_ONLY.equals(abnormalStatus);
            int matchedDocs = 0;
            int matchedLabs = 0;
            int matchedHrm = 0;
            if (includePatients) {
                Counts documentPatients = patientFilter != null
                        ? dao.count(filter, Operation.DOCUMENT_PATIENT, null, patientFilter::prepareDocuments)
                        : dao.count(filter, Operation.DOCUMENT_PATIENT, null);
                matchedDocs = mergePatientCounts(assembledPatients, documentPatients, Operation.DOCUMENT_PATIENT);

                Counts labPatients = countLabs(dao, filter, Operation.LAB_PATIENT, null);
                matchedLabs = mergePatientCounts(assembledPatients, labPatients, Operation.LAB_PATIENT);

                if (!skipHrm) {
                    Counts hrmPatients = countHrmPatients(dao, filter);
                    matchedHrm = mergePatientCounts(assembledPatients, hrmPatients, Operation.HRM_PATIENT);
                }
            } else if (patientFilter == null || hrmPatientReadable == null) {
                throw new IllegalStateException("Inbox summary requires patient visibility filters");
            } else if (!unmatchedOnly) {
                matchedDocs = dao.countVisibleTotal(filter, Operation.DOCUMENT_PATIENT, patientFilter::prepareDocuments);
                matchedLabs = dao.countVisibleTotal(filter, Operation.LAB_PATIENT, patientFilter::prepareLabs);
                for (LegacyLabInboxDao.Source source : LegacyLabInboxDao.Source.listed()) {
                    matchedLabs += SpringUtils.getBean(LegacyLabInboxDao.class).countVisibleTotal(
                            source, filter, ids -> patientFilter.prepareLabs(ids, source.labType()));
                }
                if (!skipHrm) {
                    Set<Integer> superseded = supersededHrmReports();
                    matchedHrm = dao.countVisibleTotal(filter, Operation.HRM_PATIENT,
                            ids -> (patient, report) -> !superseded.contains(report) && hrmPatientReadable.test(patient));
                }
            }

            int nextUnmatchedDocs = 0;
            int nextUnmatchedLabs = 0;
            int nextUnmatchedHrm = 0;
            if (!patientSearch) {
                nextUnmatchedDocs = (patientFilter != null
                        ? dao.count(filter, Operation.DOCUMENT_UNMATCHED, null, patientFilter::prepareDocuments)
                        : dao.count(filter, Operation.DOCUMENT_UNMATCHED, null)).total();
                nextUnmatchedLabs = countLabs(dao, filter, Operation.LAB_UNMATCHED, null).total();
                if (!skipHrm) {
                    nextUnmatchedHrm = dao.count(filter, Operation.HRM_UNMATCHED, null).total();
                }
            }

            this.unmatchedDocs = nextUnmatchedDocs;
            this.unmatchedLabs = nextUnmatchedLabs;
            this.matchedHRMCount = matchedHrm;
            this.unmatchedHRMCount = nextUnmatchedHrm;
            this.totalDocs = matchedDocs + nextUnmatchedDocs + matchedHrm + nextUnmatchedHrm;
            this.totalLabs = matchedLabs + nextUnmatchedLabs;
            this.totalNumDocs = this.totalDocs + this.totalLabs;

            this.patients.putAll(assembledPatients);
            this.categoryHash = computeCategoryHash(assembledPatients);
            this.populated = true;
            this.populationFailed = false;
        } catch (DataAccessException | PersistenceException | TransactionException failure) {
            throw new SQLException("Failed to populate inbox category counts", failure);
        }
    }

    /**
     * Returns total documents (matched + unmatched documents plus matched + unmatched HRMs).
     *
     * @return int aggregated document count
     */
    public int getTotalDocs() {
        ensureNotFailed();
        return totalDocs;
    }

    /**
     * Returns total laboratories (matched + unmatched).
     *
     * @return int aggregated lab count
     */
    public int getTotalLabs() {
        ensureNotFailed();
        return totalLabs;
    }

    /**
     * Returns combined total of documents, HRMs, and laboratories.
     *
     * @return int total item count
     */
    public int getTotalNumDocs() {
        ensureNotFailed();
        return totalNumDocs;
    }

    /**
     * Returns unmatched document count (strictly document-only, excluding HRMs).
     *
     * @return int unmatched documents
     */
    public int getUnmatchedDocs() {
        ensureNotFailed();
        return unmatchedDocs;
    }

    /**
     * Returns unmatched laboratory count.
     *
     * @return int unmatched laboratories
     */
    public int getUnmatchedLabs() {
        ensureNotFailed();
        return unmatchedLabs;
    }

    /**
     * Returns matched visible HRM count.
     *
     * @return int matched HRM count
     */
    public int getMatchedHRMCount() {
        ensureNotFailed();
        return matchedHRMCount;
    }

    /**
     * Returns unmatched HRM count.
     *
     * @return int unmatched HRM count
     */
    public int getUnmatchedHRMCount() {
        ensureNotFailed();
        return unmatchedHRMCount;
    }

    /**
     * Returns the lazily evaluated abnormal laboratory count using the populated date-mode snapshot.
     *
     * @return int abnormal lab count, or 0 prior to population
     * @throws IllegalStateException when population failed or the lazy query fails
     */
    public int getAbnormalCount() {
        ensureNotFailed();
        if (!populated) {
            return 0;
        }
        if (lazyAbnormalCount == null) {
            try {
                lazyAbnormalCount = executeSingleOperation(Operation.ABNORMAL, null);
            } catch (SQLException failure) {
                throw new IllegalStateException("Failed to evaluate abnormal lab count", failure);
            }
        }
        return lazyAbnormalCount;
    }

    /**
     * Returns the normal laboratory count derived from {@code totalLabs - getAbnormalCount()}.
     *
     * @return int normal lab count, or 0 prior to population
     * @throws IllegalStateException when population failed or lazy abnormal evaluation fails
     */
    public int getNormalCount() {
        ensureNotFailed();
        if (!populated) {
            return 0;
        }
        return Math.max(0, totalLabs - getAbnormalCount());
    }

    /**
     * Returns a copy of the demographic-to-summary map for visible matched patients.
     *
     * @return HashMap of demographic IDs to {@link PatientInfo}
     */
    public HashMap<Integer, PatientInfo> getPatients() {
        ensureNotFailed();
        return new HashMap<>(patients);
    }

    /**
     * Returns visible matched patients sorted by surname then given name.
     *
     * @return List of sorted {@link PatientInfo} entries
     */
    public List<PatientInfo> getPatientList() {
        ensureNotFailed();
        List<PatientInfo> sorted = new ArrayList<>(patients.values());
        sorted.sort(java.util.Comparator.<PatientInfo>naturalOrder().thenComparingInt(PatientInfo::getId));
        return sorted;
    }

    /**
     * Returns the preference name of the active date-search mode snapshot.
     *
     * @return String preference value ({@code "serviceObservation"} or {@code "receivedCreated"})
     */
    public String getDateSearchType() {
        ensureNotFailed();
        DateSearchType mode = activeDateSearchType != null
                ? activeDateSearchType
                : DateSearchType.SERVICE_OBSERVATION;
        return mode.preferenceValue();
    }

    /**
     * Returns a deterministic hash summarizing populated totals and patient breakdown.
     *
     * @return Long category summary hash
     */
    public Long getCategoryHash() {
        ensureNotFailed();
        return categoryHash;
    }

    /**
     * Executes a single unmatched-lab count query.
     *
     * @return int unmatched lab count
     * @throws SQLException on query failure
     */
    public int getLabCountForUnmatched() throws SQLException {
        return executeSingleOperation(Operation.LAB_UNMATCHED, null);
    }

    /**
     * Executes a single abnormal or normal lab count query.
     *
     * @param isAbnormal boolean true for abnormal, false for normal
     * @return int matching lab count
     * @throws SQLException on query failure
     */
    public int getAbnormalCount(boolean isAbnormal) throws SQLException {
        return executeSingleOperation(isAbnormal ? Operation.ABNORMAL : Operation.NORMAL, null);
    }

    /**
     * Executes a single unmatched-document count query.
     *
     * @return int unmatched document count
     * @throws SQLException on query failure
     */
    public int getDocumentCountForUnmatched() throws SQLException {
        return executeSingleOperation(Operation.DOCUMENT_UNMATCHED, null);
    }

    /**
     * Executes a single patient-scoped lab count query.
     *
     * @return int matching lab count
     * @throws SQLException on query failure
     */
    public int getLabCountForPatientSearch() throws SQLException {
        return executeSingleOperation(Operation.LAB_PATIENT, null);
    }

    /**
     * Executes a single lab count query scoped to one demographic number.
     *
     * @param demographicNo String patient demographic identifier
     * @return int matching lab count
     * @throws SQLException on query failure
     */
    public int getLabCountForDemographic(String demographicNo) throws SQLException {
        return executeSingleOperation(Operation.LAB_DEMOGRAPHIC, demographicNo);
    }

    /**
     * Executes a single patient-scoped document count query.
     *
     * @return int matching document count
     * @throws SQLException on query failure
     */
    public int getDocumentCountForPatientSearch() throws SQLException {
        return executeSingleOperation(Operation.DOCUMENT_PATIENT, null);
    }

    /**
     * Executes a single patient-scoped HRM count query, withholding unreadable patients when configured.
     *
     * @return int matching visible HRM count
     * @throws SQLException on query failure
     */
    public int getHRMDocumentCountForPatient() throws SQLException {
        validateDateBounds();
        try {
            Filter filter = buildFilter(resolveOrReuseDateSearchType());
            Counts counts = countHrmPatients(resolveCategoryDao(), filter);
            return mergePatientCounts(this.patients, counts, Operation.HRM_PATIENT);
        } catch (DataAccessException | PersistenceException | TransactionException failure) {
            throw new SQLException("Failed to execute inbox category count", failure);
        }
    }

    /**
     * Executes a single unmatched HRM count query.
     *
     * @return int unmatched HRM count
     * @throws SQLException on query failure
     */
    public int getHRMDocumentCountForUnmatched() throws SQLException {
        return executeSingleOperation(Operation.HRM_UNMATCHED, null);
    }

    private Set<Integer> supersededHrmReports() {
        return hrmVersions == null
                ? Set.of()
                : HRMResultsData.inboxVersions(hrmVersions, providerSearch ? targetProviderNo : null, status).superseded();
    }

    /** Unmatched reports need no such choice: only reports filed to the same patients are versions of one another. */
    private Counts countHrmPatients(InboxCategoryDao dao, Filter filter) throws SQLException {
        Set<Integer> superseded = supersededHrmReports();
        return superseded.isEmpty()
                ? dao.count(filter, Operation.HRM_PATIENT, null)
                : dao.count(filter, Operation.HRM_PATIENT, null,
                        ids -> (patient, report) -> !superseded.contains(report));
    }

    /** Adds up HL7 labs and the lab types with tables of their own, for the types the inbox lists. */
    private Counts countLabs(InboxCategoryDao dao, Filter filter, Operation operation, String demographicNo) throws SQLException {
        Counts hl7 = patientFilter != null
                ? dao.count(filter, operation, demographicNo, patientFilter::prepareLabs)
                : dao.count(filter, operation, demographicNo);
        int total = hl7.total();
        List<PatientCount> patientCounts = new ArrayList<>(hl7.patients());
        for (LegacyLabInboxDao.Source source : LegacyLabInboxDao.Source.listed()) {
            Counts counts = SpringUtils.getBean(LegacyLabInboxDao.class).count(source, filter, operation,
                    patientFilter == null ? null : ids -> patientFilter.prepareLabs(ids, source.labType()));
            total += counts.total();
            patientCounts.addAll(counts.patients());
        }
        return new Counts(total, patientCounts);
    }

    private int executeSingleOperation(Operation operation, String demographicNo) throws SQLException {
        validateDateBounds();
        try {
            Filter filter = buildFilter(resolveOrReuseDateSearchType());
            InboxCategoryDao dao = resolveCategoryDao();
            Counts counts;
            if ((operation == Operation.DOCUMENT_PATIENT || operation == Operation.DOCUMENT_UNMATCHED)
                    && patientFilter != null) {
                counts = dao.count(filter, operation, demographicNo, patientFilter::prepareDocuments);
            } else if (operation == Operation.LAB_PATIENT
                    || operation == Operation.LAB_UNMATCHED
                    || operation == Operation.ABNORMAL
                    || operation == Operation.NORMAL) {
                counts = countLabs(dao, filter, operation, demographicNo);
            } else {
                counts = dao.count(filter, operation, demographicNo);
            }
            return mergePatientCounts(this.patients, counts, operation);
        } catch (DataAccessException | PersistenceException | TransactionException failure) {
            throw new SQLException("Failed to execute inbox category count", failure);
        }
    }

    private int mergePatientCounts(
            Map<Integer, PatientInfo> target,
            Counts counts,
            Operation operation) {
        int total = counts.total();
        if (counts.patients().isEmpty()) {
            return total;
        }
        for (PatientCount pc : counts.patients()) {
            if (operation == Operation.HRM_PATIENT
                    && hrmPatientReadable != null
                    && !hrmPatientReadable.test(pc.id())) {
                total -= pc.hrm();
                continue;
            }
            PatientInfo info = target.computeIfAbsent(
                    pc.id(), id -> new PatientInfo(pc.id(), pc.firstName(), pc.lastName()));
            if (operation == Operation.DOCUMENT_PATIENT) {
                info.addDocCount(pc.documents());
            } else if (operation == Operation.LAB_PATIENT || operation == Operation.LAB_DEMOGRAPHIC) {
                info.addLabCount(pc.labs());
            } else if (operation == Operation.HRM_PATIENT) {
                info.addHrmCount(pc.hrm());
                info.addDocCount(pc.hrm());
            } else {
                if (pc.documents() != 0) {
                    info.addDocCount(pc.documents());
                }
                if (pc.labs() != 0) {
                    info.addLabCount(pc.labs());
                }
                if (pc.hrm() != 0) {
                    info.addHrmCount(pc.hrm());
                    info.addDocCount(pc.hrm());
                }
            }
        }
        return Math.max(0, total);
    }

    private void validateDateBounds() {
        InboxCategoryDao.parseDateBound(startDate);
        InboxCategoryDao.parseDateBound(endDate);
    }

    private DateSearchType resolveOrReuseDateSearchType() {
        if (activeDateSearchType == null) {
            activeDateSearchType = resolveDateSearchTypeResolver().resolve();
        }
        return activeDateSearchType;
    }

    private Filter buildFilter(DateSearchType mode) {
        return new Filter(
                patientLastName,
                patientFirstName,
                patientHealthNumber,
                patientSearch,
                providerSearch,
                targetProviderNo,
                status,
                abnormalStatus,
                startDate,
                endDate,
                mode,
                acknowledgedSince);
    }

    private InboxCategoryDao resolveCategoryDao() {
        return injectedCategoryDao != null ? injectedCategoryDao : SpringUtils.getBean(InboxCategoryDao.class);
    }

    private InboxDateSearchTypeResolver resolveDateSearchTypeResolver() {
        return injectedDateSearchTypeResolver != null
                ? injectedDateSearchTypeResolver
                : SpringUtils.getBean(InboxDateSearchTypeResolver.class);
    }

    private void ensureNotFailed() {
        if (populationFailed) {
            throw new IllegalStateException("Inbox category counts are unavailable after a failed population");
        }
    }

    private long computeCategoryHash(Map<Integer, PatientInfo> assembledPatients) {
        long hash = FNV_OFFSET_BASIS;
        hash = mixLong(hash, totalDocs);
        hash = mixLong(hash, totalLabs);
        hash = mixLong(hash, unmatchedDocs);
        hash = mixLong(hash, unmatchedLabs);
        hash = mixLong(hash, matchedHRMCount);
        hash = mixLong(hash, unmatchedHRMCount);
        List<PatientInfo> sorted = new ArrayList<>(assembledPatients.values());
        Collections.sort(sorted);
        for (PatientInfo info : sorted) {
            hash = mixLong(hash, info.getId());
            hash = mixLong(hash, info.getDocCount());
            hash = mixLong(hash, info.getLabCount());
            hash = mixLong(hash, info.getHrmCount());
        }
        return hash;
    }

    private static long mixLong(long hash, long value) {
        long mixed = hash ^ value;
        return mixed * FNV_PRIME;
    }
}
