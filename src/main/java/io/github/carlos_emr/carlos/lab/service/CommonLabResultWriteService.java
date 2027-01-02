/**
 * Copyright (c) 2027 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2027: extracted from CommonLabResultData.java.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.stream.Stream;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.TableModificationDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.commn.model.QueueDocumentLink;
import io.github.carlos_emr.carlos.db.ArchiveDeletedRecords;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmProviderRoutingService;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmReportAudit;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import io.github.carlos_emr.carlos.lab.ca.all.upload.ProviderLabRouting;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData.FilingFailure;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData.ReportChainUpdate;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData.RoutingNotConfirmedException;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Transactional writes for reviewing, commenting on, forwarding, sending to MRP, and filing inbox
 * reports (laboratory reports, documents, and hospital reports).
 *
 * <p>Uses explicit {@link TransactionTemplate} boundaries with {@code ISOLATION_READ_COMMITTED}
 * rather than class-level {@code @Transactional} so that:
 * <ul>
 *   <li>{@link #updateLabRouting} and {@link #sendToPatientMrp} can distinguish a commit failure
 *       after all writes ran ({@link RoutingNotConfirmedException}) from an explicit rollback;</li>
 *   <li>{@link #fileLabs(ArrayList, LoggedInInfo)} can commit each selected item in its own
 *       {@code ISOLATION_READ_COMMITTED} transaction ({@code REQUIRES_NEW} for documents and
 *       hospital reports) and track whether earlier items were accepted before a later item fails;
 *       and</li>
 *   <li>every unit and integration test executes the exact same transaction boundaries without
 *       requiring a Spring AOP proxy.</li>
 * </ul>
 * </p>
 *
 * @since 2027-01-01
 */
@Service
public class CommonLabResultWriteService {

    private static final Logger logger = MiscUtils.getLogger();

    private final PatientLabRoutingDao patientLabRoutingDao;
    private final ProviderLabRoutingDao providerLabRoutingDao;
    private final QueueDocumentLinkDao queueDocumentLinkDao;
    private final DocumentDao documentDao;
    private final CtlDocumentDao ctlDocumentDao;
    private final HRMDocumentDao hrmDocumentDao;
    private final HRMDocumentToDemographicDao hrmDocumentToDemographicDao;
    private final HRMDocumentToProviderDao hrmDocumentToProviderDao;
    private final HrmProviderRoutingService hrmProviderRoutingService;
    private final SecurityInfoManager securityInfoManager;
    private final TableModificationDao tableModificationDao;
    private final PlatformTransactionManager transactionManager;
    private final TransactionTemplate readCommittedTransaction;
    private final TransactionTemplate requiresNewReadCommittedTransaction;

    /**
     * Constructs the service with all required DAOs, authorization helper, and transaction manager.
     *
     * @param patientLabRoutingDao PatientLabRoutingDao patient ownership routing DAO
     * @param providerLabRoutingDao ProviderLabRoutingDao provider inbox routing DAO
     * @param queueDocumentLinkDao QueueDocumentLinkDao document queue link DAO
     * @param documentDao DocumentDao stored document DAO
     * @param ctlDocumentDao CtlDocumentDao document-to-module link DAO
     * @param hrmDocumentDao HRMDocumentDao hospital report document DAO
     * @param hrmDocumentToDemographicDao HRMDocumentToDemographicDao hospital report patient link DAO
     * @param hrmDocumentToProviderDao HRMDocumentToProviderDao hospital report provider link DAO
     * @param hrmProviderRoutingService HrmProviderRoutingService hospital report routing service
     * @param securityInfoManager SecurityInfoManager privilege and chart access checker
     * @param tableModificationDao TableModificationDao DAO used when archiving deleted routing rows
     * @param transactionManager PlatformTransactionManager transaction manager
     */
    public CommonLabResultWriteService(
            PatientLabRoutingDao patientLabRoutingDao,
            ProviderLabRoutingDao providerLabRoutingDao,
            QueueDocumentLinkDao queueDocumentLinkDao,
            DocumentDao documentDao,
            CtlDocumentDao ctlDocumentDao,
            HRMDocumentDao hrmDocumentDao,
            HRMDocumentToDemographicDao hrmDocumentToDemographicDao,
            HRMDocumentToProviderDao hrmDocumentToProviderDao,
            HrmProviderRoutingService hrmProviderRoutingService,
            SecurityInfoManager securityInfoManager,
            TableModificationDao tableModificationDao,
            PlatformTransactionManager transactionManager) {
        this.patientLabRoutingDao = patientLabRoutingDao;
        this.providerLabRoutingDao = providerLabRoutingDao;
        this.queueDocumentLinkDao = queueDocumentLinkDao;
        this.documentDao = documentDao;
        this.ctlDocumentDao = ctlDocumentDao;
        this.hrmDocumentDao = hrmDocumentDao;
        this.hrmDocumentToDemographicDao = hrmDocumentToDemographicDao;
        this.hrmDocumentToProviderDao = hrmDocumentToProviderDao;
        this.hrmProviderRoutingService = hrmProviderRoutingService;
        this.securityInfoManager = securityInfoManager;
        this.tableModificationDao = tableModificationDao;
        this.transactionManager = transactionManager;
        this.readCommittedTransaction = new TransactionTemplate(transactionManager);
        this.readCommittedTransaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.requiresNewReadCommittedTransaction = new TransactionTemplate(transactionManager);
        this.requiresNewReadCommittedTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.requiresNewReadCommittedTransaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /**
     * Updates the reviewed report's status and files older versions in the same chain inside one
     * {@code READ_COMMITTED} transaction, carrying the authenticated actor for lock-time
     * authorization checks.
     *
     * @param labNo int the version the clinician reviewed
     * @param actor LoggedInInfo the authenticated provider performing the review
     * @param status char status to apply to {@code labNo}; older versions are filed as {@code F}
     *               unless already acknowledged
     * @param comment String review comment, may be null or empty
     * @param labType String routing lab type, e.g. {@code HL7} or {@code DOC}
     * @param skipCommentOnUpdate boolean true to leave an existing comment untouched
     * @param multiId String client-supplied version chain, ignored for server-side resolution
     * @return ReportChainUpdate summary of cleared NEW rows, touched version ids, and patient id
     * @throws SecurityException if {@code actor} is missing or lacks access to any locked report
     */
    public ReportChainUpdate updateReviewedReportStatus(int labNo, LoggedInInfo actor, char status,
            String comment, String labType, boolean skipCommentOnUpdate, String multiId) {
        if (actor == null || StringUtils.isBlank(actor.getLoggedInProviderNo())) {
            throw new SecurityException("Missing authenticated provider");
        }
        String providerNo = actor.getLoggedInProviderNo();
        // MariaDB 11.8 enables snapshot isolation: a REPEATABLE_READ snapshot taken while
        // resolving versions can reject rows committed before our lock is acquired.
        // Report locks serialize writers; each subsequent read must see their committed rows.
        return readCommittedTransaction.execute(transactionStatus ->
                updateReportChainInTransaction(labNo, providerNo, status, comment, labType,
                        skipCommentOnUpdate, multiId, actor));
    }

    /**
     * Writes a review comment on one report after rechecking stored ownership under the report lock
     * inside one {@code READ_COMMITTED} transaction.
     *
     * @param id int report identifier
     * @param actor LoggedInInfo authenticated reviewer
     * @param status char review status
     * @param comment String review text
     * @param type String report type
     * @return boolean whether the status change was confirmed
     * @throws SecurityException if any stored patient or report is inaccessible
     */
    public boolean commentOnReviewedReport(int id, LoggedInInfo actor, char status, String comment, String type) {
        return Boolean.TRUE.equals(readCommittedTransaction.execute(tx -> {
            if (LabResultData.DOCUMENT.equals(type)) {
                lockStoredDocument(id);
            }
            if (!LabResultData.HRM.equals(type)) {
                providerLabRoutingDao.lockRoutingReport(id);
            }
            requireReportWrite(actor, id, type, null);
            return updateReportStatusInTransaction(id, actor.getLoggedInProviderNo(), status, comment, type,
                    false, false);
        }));
    }

    /**
     * Forwards the selection to the providers named in one comma-separated value.
     *
     * @param flaggedLabs ArrayList&lt;String[]&gt; the selection, as [id, type] pairs
     * @param selectedProviders String the recipients' provider numbers, separated by commas
     * @param actor LoggedInInfo the signed-in user making the change, as for
     *        {@link #updateLabRouting(ArrayList, String[], LoggedInInfo)}
     * @return boolean true when the selection was routed; false when it was not and nothing was
     *         written
     * @throws SecurityException when the actor may not change a hospital report in the selection
     *         by the time its row is held; nothing was written
     * @throws RoutingNotConfirmedException when the commit failed after every write was made
     */
    public boolean updateLabRouting(ArrayList<String[]> flaggedLabs, String selectedProviders,
            LoggedInInfo actor) {
        String[] providersArray;
        if (selectedProviders != null && selectedProviders.contains(",")) {
            providersArray = selectedProviders.split(",");
        } else {
            providersArray = new String[]{selectedProviders};
        }
        return updateLabRouting(flaggedLabs, providersArray, actor);
    }

    /**
     * Forwards every lab, document and hospital report of the selection to the providers, in one
     * {@code READ_COMMITTED} transaction: all of it is routed or none of it is.
     *
     * @param flaggedLabs ArrayList&lt;String[]&gt; the selection, as [id, type] pairs
     * @param providersArray String[] the recipients' provider numbers
     * @param actor LoggedInInfo the signed-in user making the change
     * @return boolean true when the selection was routed; false when it was not and nothing was
     *         written
     * @throws SecurityException when the actor may not change a report in the selection under lock
     * @throws RoutingNotConfirmedException when every write was made but the commit failed
     */
    public boolean updateLabRouting(ArrayList<String[]> flaggedLabs, String[] providersArray,
            LoggedInInfo actor) {
        return routeSelection(flaggedLabs, providersArray, actor, null);
    }

    /**
     * Sends the selection to a patient's most responsible provider in one {@code READ_COMMITTED}
     * transaction, verifying under the report lock that each lab or hospital report is still filed
     * to {@code patient}.
     *
     * @param flaggedLabs ArrayList&lt;String[]&gt; the selection, as [id, type] pairs
     * @param mrp String the provider number of the patient's most responsible provider
     * @param patient int the demographic number of the patient whose MRP {@code mrp} is
     * @param actor LoggedInInfo the signed-in user making the change
     * @return boolean true when the selection was routed; false when it was not and nothing was
     *         written
     * @throws SecurityException when the actor may not change a report in the selection under lock
     * @throws HRMReportAccess.NotFiledToPatientException when a hospital report is no longer filed
     *         to {@code patient} under its row lock
     * @throws RoutingNotConfirmedException when every write was made but the commit failed
     */
    public boolean sendToPatientMrp(ArrayList<String[]> flaggedLabs, String mrp, int patient,
            LoggedInInfo actor) {
        return routeSelection(flaggedLabs, new String[]{mrp}, actor, patient);
    }

    /**
     * Files every selected lab, document, or hospital report for the authenticated provider.
     * Validates and authorizes the full selection before committing any item; each item then commits
     * in its own transaction so a later failure reports whether earlier items may have been accepted.
     *
     * @param flaggedLabs ArrayList&lt;String[]&gt; the selection, as [id, type] pairs
     * @param loggedInInfo LoggedInInfo the authenticated user filing the selection
     * @return boolean true when all selected items were filed
     * @throws SecurityException if {@code loggedInInfo} lacks {@code _lab} write or item access
     * @throws IllegalArgumentException if the selection is empty or malformed
     * @throws FilingFailure if filing an item fails or its commit outcome cannot be confirmed
     */
    public boolean fileLabs(ArrayList<String[]> flaggedLabs, LoggedInInfo loggedInInfo) {
        if (loggedInInfo == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_lab", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }
        return fileLabsChecked(flaggedLabs, loggedInInfo.getLoggedInProviderNo(), loggedInInfo);
    }

    /**
     * Legacy provider-only overload for non-document, non-HRM lab filing callers without an
     * authenticated {@link LoggedInInfo} context.
     *
     * @param flaggedLabs ArrayList&lt;String[]&gt; the selection, as [id, type] pairs
     * @param provider String provider number filing the labs
     * @return boolean true when all selected items were filed
     * @throws SecurityException if any selected item is a document or hospital report
     * @throws IllegalArgumentException if the selection or provider is empty or malformed
     * @throws FilingFailure if filing an item fails or its commit outcome cannot be confirmed
     */
    public boolean fileLabs(ArrayList<String[]> flaggedLabs, String provider) {
        return fileLabsChecked(flaggedLabs, provider, null);
    }

    private ReportChainUpdate updateReportChainInTransaction(int labNo, String providerNo, char status,
            String comment, String labType, boolean skipCommentOnUpdate, String multiId, LoggedInInfo actor) {
        // Resolve the chain BEFORE the first write so a query failure leaves nothing written.
        // Membership is fixed at this lookup; report locks serialize writes to selected members.
        List<Integer> olderLabNos = CommonLabResultData.olderVersionsOf(labNo, labType, multiId);

        SortedSet<Integer> versions = new TreeSet<>(olderLabNos);
        versions.add(labNo);
        if (LabResultData.DOCUMENT.equals(labType)) {
            versions.forEach(this::lockStoredDocument);
        }
        for (Integer version : versions) {
            providerLabRoutingDao.lockRoutingReport(version);
        }
        if (LabResultData.HL7TEXT.equals(labType)) {
            var patients = Hl7textResultsData.retainReviewedPatient(labNo, versions, patientLabRoutingDao);
            LabFilingService.requirePatientAccess(securityInfoManager, actor, patients);
        }
        for (Integer version : versions) {
            requireReportWrite(actor, version, labType, null);
        }
        int clearedFromNew = 0;
        for (Integer version : versions) {
            char destination = version == labNo ? status : 'F';
            if (destination != 'N') {
                clearedFromNew += providerLabRoutingDao.transitionNewRoutingRows(
                        version, labType, providerNo, destination);
            }
        }
        for (Integer version : versions) {
            if (version == labNo) {
                updateReportStatusInTransaction(labNo, providerNo, status, comment, labType,
                        skipCommentOnUpdate, false);
            } else {
                // The chain locks are held by this transaction. Preserve each acknowledged
                // routing row's audit data, including when duplicate routes have mixed states.
                updateReportStatusInTransaction(version, providerNo, 'F', "", labType, false, true);
            }
        }
        return new ReportChainUpdate(clearedFromNew, new ArrayList<>(versions), patientOf(labNo, labType));
    }

    private String patientOf(int reportNo, String type) {
        if (!LabResultData.DOCUMENT.equals(type)) {
            return LabPatientAccess.auditPatient(patientLabRoutingDao, reportNo, type);
        }
        CtlDocument link = ctlDocumentDao.getCtrlDocument(reportNo);
        return link != null && link.isDemographicDocument() && link.getId().getModuleId() > 0
                ? link.getId().getModuleId().toString() : null;
    }

    private boolean updateReportStatusInTransaction(int labNo, String providerNo, char status,
            String comment, String labType, boolean skipCommentOnUpdate, boolean preserveAcknowledged) {
        String effectiveComment = comment == null ? "" : comment;

        List<ProviderLabRoutingModel> providerLabRoutingModelList =
                providerLabRoutingDao.findRoutingForUpdate(labNo, labType, providerNo);
        if (providerLabRoutingModelList != null && !providerLabRoutingModelList.isEmpty()) {
            for (ProviderLabRoutingModel providerLabRoutingModel : providerLabRoutingModelList) {
                // Automatic filing of an older version must not erase a prior acknowledgement.
                if (preserveAcknowledged && "A".equals(providerLabRoutingModel.getStatus())) {
                    continue;
                }
                providerLabRoutingModel.setStatus("" + status);

                String currentComment = providerLabRoutingModel.getComment();
                if (currentComment == null) {
                    currentComment = "";
                }

                if (!skipCommentOnUpdate && !effectiveComment.isBlank()
                        && !effectiveComment.equals(currentComment)) {
                    providerLabRoutingModel.setComment(effectiveComment);
                }
                providerLabRoutingModel.setTimestamp(new Date());
                providerLabRoutingDao.merge(providerLabRoutingModel);
            }
        } else {
            ProviderLabRoutingModel providerLabRouting = new ProviderLabRoutingModel();
            providerLabRouting.setProviderNo(providerNo);
            providerLabRouting.setLabNo(labNo);
            providerLabRouting.setStatus(String.valueOf(status));
            providerLabRouting.setComment(effectiveComment);
            providerLabRouting.setLabType(labType);
            providerLabRouting.setTimestamp(new Date());
            providerLabRoutingDao.persist(providerLabRouting);
        }

        if (!"0".equals(providerNo)) {
            List<ProviderLabRoutingModel> rowsToDelete =
                    providerLabRoutingDao.findRoutingForUpdate(labNo, labType, "0");
            if (rowsToDelete != null && !rowsToDelete.isEmpty()) {
                ArchiveDeletedRecords adr = new ArchiveDeletedRecords(tableModificationDao);
                int archived = adr.recordRowsToBeDeleted(rowsToDelete, "0", "providerLabRouting");
                if (archived < 0) {
                    // Fail closed on cleanup only: preserve the audit trail without failing the review.
                    logger.error("Provider-lab routing cleanup incomplete for lab {}: archival of the "
                            + "unassigned (provider-0) rows failed, so they are left in place to "
                            + "preserve the audit trail; the acknowledgement itself succeeded", labNo);
                    return Boolean.TRUE;
                }
                for (ProviderLabRoutingModel plr : rowsToDelete) {
                    providerLabRoutingDao.remove(plr.getId());
                }
            }
        }
        return Boolean.TRUE;
    }

    private boolean routeSelection(ArrayList<String[]> flaggedLabs, String[] providersArray,
            LoggedInInfo actor, Integer expectedPatient) {
        try {
            CommonLabResultData data = new CommonLabResultData();
            record ForwardVersion(int id, String type) {
            }
            List<ForwardVersion> versions = new ArrayList<>();
            List<List<Integer>> hl7Chains = new ArrayList<>();
            // Resolve the complete selection before any write so an uncertain chain leaves nothing committed.
            for (String[] flaggedLab : flaggedLabs) {
                String chain = expectedPatient != null && LabResultData.HL7TEXT.equals(flaggedLab[1])
                        ? data.getMatchingLabsForMutation(flaggedLab[0], flaggedLab[1])
                        : data.getMatchingLabsForWrite(flaggedLab[0], flaggedLab[1]);
                var ids = Arrays.stream(chain.split(",")).map(Integer::valueOf).toList();
                if (LabResultData.HL7TEXT.equals(flaggedLab[1]) && ids.size() > 1) {
                    hl7Chains.add(ids);
                }
                for (int id : ids) {
                    versions.add(new ForwardVersion(id, flaggedLab[1]));
                }
            }
            boolean[] routed = {false};
            try {
                readCommittedTransaction.executeWithoutResult(status -> {
                    // Lock every selected document before its routing row to preserve lock order.
                    versions.stream().filter(version -> LabResultData.DOCUMENT.equals(version.type()))
                            .map(ForwardVersion::id).distinct().sorted().forEach(this::lockStoredDocument);
                    // Hospital reports have their own ID space and routing table.
                    versions.stream().filter(version -> !LabResultData.HRM.equals(version.type()))
                            .map(ForwardVersion::id).distinct().sorted()
                            .forEach(providerLabRoutingDao::lockRoutingReport);
                    hl7Chains.forEach(this::requireSingleHl7Chart);
                    List<Integer> hospitalReports = versions.stream()
                            .filter(version -> LabResultData.HRM.equals(version.type()))
                            .map(ForwardVersion::id).distinct().sorted().toList();
                    for (Integer report : hospitalReports) {
                        forwardHrmReport(report, providersArray, actor, expectedPatient);
                    }
                    ProviderLabRouting routing = new ProviderLabRouting(providerLabRoutingDao, transactionManager);
                    for (ForwardVersion version : versions) {
                        if (LabResultData.HRM.equals(version.type())) {
                            continue;
                        }
                        requireReportWrite(actor, version.id(), version.type(), expectedPatient);
                        for (String provider : providersArray) {
                            routing.routeMagic(version.id(), provider, version.type());
                        }
                        for (ProviderLabRoutingModel unassigned :
                                providerLabRoutingDao.findByLabNoAndLabTypeAndProviderNo(
                                        version.id(), version.type(), "0")) {
                            providerLabRoutingDao.remove(unassigned.getId());
                        }
                    }
                    routed[0] = true;
                });
            } catch (RuntimeException commitFailure) {
                // Every write was made and the commit then failed. Unless marked rollback-only,
                // the database may have committed before its answer was lost.
                if (routed[0] && !(commitFailure instanceof UnexpectedRollbackException)) {
                    throw new RoutingNotConfirmedException(commitFailure);
                }
                throw commitFailure;
            }
            return true;
        } catch (RoutingNotConfirmedException unconfirmed) {
            throw unconfirmed;
        } catch (SecurityException | HRMReportAccess.NotFiledToPatientException
                | LabAssignmentReviewService.Changed refused) {
            throw refused;
        } catch (Exception e) {
            logger.error("Failed to update lab routing: {}", LogSafe.exceptionTrace(e));
            return false;
        }
    }

    private void forwardHrmReport(int report, String[] providers, LoggedInInfo actor, Integer filedTo) {
        if (hrmDocumentDao.findForUpdate(report) == null) {
            throw new IllegalArgumentException("HRM report does not exist");
        }
        requireHrmWriteAccess(actor, report);
        if (filedTo != null) {
            HRMReportAccess.requireFiledTo(hrmDocumentToDemographicDao, report, filedTo);
        }
        HrmReportAudit audit = hrmReportAudit();
        String assignedBy = actor == null ? null : actor.getLoggedInProviderNo();
        for (String provider : providers) {
            audit.recordRouting(actor, LogConst.UPDATE, report, "provider " + provider + " assigned",
                    () -> hrmProviderRoutingService.assignProvider(report, provider, assignedBy));
        }
    }

    private HrmReportAudit hrmReportAudit() {
        return new HrmReportAudit(hrmDocumentToDemographicDao, hrmDocumentToProviderDao, hrmDocumentDao);
    }

    private boolean fileLabsChecked(ArrayList<String[]> flaggedLabs, String provider, LoggedInInfo info) {
        if (flaggedLabs == null || flaggedLabs.isEmpty() || provider == null || provider.isBlank()) {
            throw new IllegalArgumentException("Missing filing selection");
        }
        // Validate and authorize the complete selection before any per-item commit.
        for (String[] selection : flaggedLabs) {
            if (selection == null || selection.length != 2
                    || !IncomingDocumentCapacityResponse.positiveId(selection[0])
                    || !LabResultData.isReportType(selection[1])) {
                throw new IllegalArgumentException("Invalid filing selection");
            }
            if (LabResultData.DOCUMENT.equals(selection[1])) {
                requireDocumentFilingAccess(info, Integer.parseInt(selection[0]));
            }
            if (LabResultData.HRM.equals(selection[1])) {
                requireHrmWriteAccess(info, Integer.parseInt(selection[0]));
            }
        }
        CommonLabResultData data = new CommonLabResultData();
        Map<String, String> cmlChains = new HashMap<>();
        for (String[] selection : flaggedLabs) {
            if (LabResultData.CML.equals(selection[1])) {
                cmlChains.put(selection[0], data.getMatchingLabsForMutation(selection[0], LabResultData.CML));
            }
        }
        Map<String, List<Integer>> labVersions = new HashMap<>();
        for (String[] selection : flaggedLabs) {
            String type = selection[1];
            if (LabResultData.DOCUMENT.equals(type) || LabResultData.HRM.equals(type)) {
                continue;
            }
            String matching = LabResultData.CML.equals(type) ? cmlChains.get(selection[0])
                    : data.getMatchingLabsForWrite(selection[0], type);
            List<Integer> ids = Stream.concat(Stream.of(selection[0]),
                    matching == null || matching.isEmpty() ? Stream.empty()
                            : Arrays.stream(matching.split(",")))
                    .map(Integer::valueOf).distinct().sorted().toList();
            labVersions.put(type + ":" + selection[0], ids);
            if (info != null) {
                readCommittedTransaction.executeWithoutResult(
                        tx -> ids.forEach(id -> requireReportWrite(info, id, type, null)));
            }
        }
        boolean committed = false;
        for (String[] selection : flaggedLabs) {
            try {
                if (LabResultData.DOCUMENT.equals(selection[1])) {
                    fileDocument(Integer.parseInt(selection[0]), provider, info);
                    committed = true;
                    continue;
                }
                if (LabResultData.HRM.equals(selection[1])) {
                    fileHrmReport(Integer.parseInt(selection[0]), provider, info);
                    committed = true;
                    continue;
                }
                fileLabChain(labVersions.get(selection[1] + ":" + selection[0]), provider, selection[1], info);
                committed = true;
            } catch (RuntimeException failure) {
                boolean accepted = committed || failure instanceof FilingFailure filing && filing.accepted();
                throw new FilingFailure(failure, accepted);
            }
        }
        return true;
    }

    private void fileLabChain(List<Integer> versions, String provider, String type, LoggedInInfo actor) {
        int[] completion = {-1};
        try {
            readCommittedTransaction.executeWithoutResult(status -> {
                completion[0] = TransactionSynchronization.STATUS_UNKNOWN;
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int result) {
                        completion[0] = result;
                    }
                });
                versions.forEach(providerLabRoutingDao::lockRoutingReport);
                if (LabResultData.HL7TEXT.equals(type) && versions.size() > 1) {
                    requireSingleHl7Chart(versions);
                }
                if (actor != null) {
                    versions.forEach(id -> requireReportWrite(actor, id, type, null));
                }
                for (Integer version : versions) {
                    if (!updateReportStatusInTransaction(version, provider, 'F', "", type, false, false)) {
                        throw new IllegalStateException("Lab filing was not confirmed");
                    }
                }
            });
        } catch (RuntimeException failure) {
            throw new FilingFailure(failure, completion[0] != -1
                    && completion[0] != TransactionSynchronization.STATUS_ROLLED_BACK);
        }
    }

    private void requireSingleHl7Chart(List<Integer> versions) {
        var owners = patientLabRoutingDao.findDemographicNosByLabTypeAndLabNos(PatientLabRoutingDao.HL7, versions);
        Integer chart = null;
        for (var assignments : owners.values()) {
            if (assignments.size() != 1) {
                throw new LabAssignmentReviewService.Changed();
            }
            Integer patient = assignments.iterator().next();
            if (PatientLabRoutingDao.UNMATCHED.equals(patient)) {
                continue;
            }
            if (patient == null || patient < 0 || (chart != null && !chart.equals(patient))) {
                throw new LabAssignmentReviewService.Changed();
            }
            chart = patient;
        }
    }

    private void lockStoredDocument(int id) {
        if (documentDao.findForPageMutation(id) == null) {
            throw new SecurityException("Document is not available");
        }
    }

    private void requireReportWrite(LoggedInInfo actor, int id, String type, Integer expectedPatient) {
        if (actor == null) {
            throw new SecurityException("Authenticated report context required");
        }
        if (LabResultData.DOCUMENT.equals(type)) {
            requireDocumentFilingAccess(actor, id);
            if (expectedPatient != null && !IncomingDocumentCapacityResponse
                    .mayChangeFiledPatient(securityInfoManager, actor, String.valueOf(id), expectedPatient.toString())) {
                throw new LabAssignmentReviewService.Changed();
            }
            return;
        }
        if (LabResultData.HRM.equals(type)) {
            if (hrmDocumentDao.findForUpdate(id) == null) {
                throw new SecurityException("Report is not available");
            }
            requireHrmWriteAccess(actor, id);
            return;
        }
        var owners = patientLabRoutingDao.findByLabNoAndLabTypeForUpdate(id, type);
        if (expectedPatient != null && (owners.isEmpty()
                || owners.stream().anyMatch(owner -> !expectedPatient.equals(owner.getDemographicNo())))) {
            throw new LabAssignmentReviewService.Changed();
        }
        if (expectedPatient == null
                && owners.stream().allMatch(owner -> PatientLabRoutingDao.UNMATCHED.equals(owner.getDemographicNo()))) {
            if (!securityInfoManager.hasPrivilege(actor, "_lab", SecurityInfoManager.WRITE, (String) null)) {
                throw new SecurityException("missing required sec object (_lab)");
            }
            return;
        }
        if (owners.isEmpty() || owners.stream().anyMatch(owner ->
                owner.getDemographicNo() == null || owner.getDemographicNo() <= 0)) {
            throw new SecurityException("A filed report is required");
        }
        for (PatientLabRouting owner : owners) {
            Integer chart = owner.getDemographicNo();
            if (!securityInfoManager.hasPrivilege(actor, "_lab", SecurityInfoManager.WRITE, chart.toString())) {
                throw new SecurityException("missing required sec object (_lab)");
            }
            LabPatientAccess.requirePatient(securityInfoManager, actor, chart);
        }
    }

    private void requireDocumentFilingAccess(LoggedInInfo info, int document) {
        if (info == null) {
            throw new SecurityException("Authenticated document filing context required");
        }
        IncomingDocumentCapacityResponse.requireStoredDocumentWriteAccess(
                securityInfoManager, info, String.valueOf(document));
        for (QueueDocumentLink queue : queueDocumentLinkDao.getQueueFromDocument(document)) {
            if (queue.getStatus() != null && !"I".equals(queue.getStatus())) {
                IncomingDocumentCapacityResponse.requireQueueAccess(
                        securityInfoManager, info, String.valueOf(queue.getQueueId()));
            }
        }
    }

    private void requireHrmWriteAccess(LoggedInInfo info, int report) {
        HRMReportAccess.requireWrite(securityInfoManager, hrmDocumentToDemographicDao, info, report);
    }

    private void fileHrmReport(int report, String provider, LoggedInInfo info) {
        int[] completion = {-1};
        try {
            requiresNewReadCommittedTransaction.executeWithoutResult(status -> {
                completion[0] = TransactionSynchronization.STATUS_UNKNOWN;
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int result) {
                        completion[0] = result;
                    }
                });
                if (hrmDocumentDao.findForUpdate(report) == null) {
                    throw new IllegalArgumentException("HRM report does not exist");
                }
                requireHrmWriteAccess(info, report);
                hrmReportAudit().recordRouting(info, LogConst.REVIEWED, report, "signed off", () ->
                        hrmProviderRoutingService.setSignedOff(report, provider, 1, new Date()));
            });
        } catch (RuntimeException failure) {
            throw new FilingFailure(failure, completion[0] != -1
                    && completion[0] != TransactionSynchronization.STATUS_ROLLED_BACK);
        }
    }

    private void fileDocument(int document, String provider, LoggedInInfo info) {
        int[] completion = {-1};
        try {
            requiresNewReadCommittedTransaction.executeWithoutResult(status -> {
                completion[0] = TransactionSynchronization.STATUS_UNKNOWN;
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int result) {
                        completion[0] = result;
                    }
                });
                Document source = documentDao.findForPageMutation(document);
                if (source == null) {
                    throw new SecurityException("Document is not available");
                }
                requireDocumentFilingAccess(info, document);
                providerLabRoutingDao.lockRoutingReport(document);
                if (!updateReportStatusInTransaction(document, provider, 'F', "", LabResultData.DOCUMENT,
                        false, false)) {
                    throw new IllegalStateException("Document provider filing was not confirmed");
                }
                removeFromQueue(document, info);
            });
        } catch (RuntimeException failure) {
            throw new FilingFailure(failure, completion[0] != -1
                    && completion[0] != TransactionSynchronization.STATUS_ROLLED_BACK);
        }
    }

    private void removeFromQueue(Integer document, LoggedInInfo info) {
        List<QueueDocumentLink> queues = queueDocumentLinkDao.getQueueFromDocument(document);
        for (QueueDocumentLink queue : queues) {
            if (queue.getStatus() != null && !"I".equals(queue.getStatus())) {
                IncomingDocumentCapacityResponse.requireQueueAccess(
                        securityInfoManager, info, String.valueOf(queue.getQueueId()));
            }
        }
        for (QueueDocumentLink queue : queues) {
            if (queue.getStatus() != null && !"I".equals(queue.getStatus())) {
                queue.setStatus("I");
                queueDocumentLinkDao.merge(queue);
            }
        }
    }
}
