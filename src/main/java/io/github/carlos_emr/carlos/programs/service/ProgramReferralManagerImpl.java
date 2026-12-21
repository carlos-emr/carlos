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
 */
package io.github.carlos_emr.carlos.programs.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicalProgramDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicalProgramReferralDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicalProgramStaffDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.model.ClinicalProgram;
import io.github.carlos_emr.carlos.commn.model.ClinicalProgramReferral;
import io.github.carlos_emr.carlos.commn.model.ClinicalProgramStaff;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicMerged;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.programs.dto.PatientProgramSummary;
import io.github.carlos_emr.carlos.programs.dto.ProgramReferralFormDto;
import io.github.carlos_emr.carlos.programs.dto.ProgramReportRowDto;
import io.github.carlos_emr.carlos.programs.dto.WaitlistRowDto;
import io.github.carlos_emr.carlos.utility.DatabaseWriteConflict;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.persistence.PersistenceException;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Default implementation of {@link ProgramReferralManager}.
 *
 * <p>Enforces RBAC, multisite fail-closed scoping, per-patient lockout via
 * {@link SecurityInfoManager#isAllowedAccessToPatientRecord(LoggedInInfo, Integer)}, confidential
 * program staff isolation, Tickler hard-disable for confidential programs, merged chart referral
 * visibility, small-cell suppression ({@code <5}) on confidential aggregate reports, CSV formula
 * escaping, and opaque-ID audit logging.</p>
 *
 * @since 2026-12-13
 */
@Service
@Transactional
public class ProgramReferralManagerImpl implements ProgramReferralManager {

    private static final Logger logger = MiscUtils.getLogger();
    private static final int MAX_REASON_LENGTH = 255;
    private static final int MAX_NOTES_LENGTH = 4000;
    private static final int MAX_PROVIDER_NO_LENGTH = 6;
    private static final int MERGE_BATCH_SIZE = 500;
    private static final int MAX_MERGE_DEPTH = 10;
    private static final long SECONDS_PER_DAY = 86400L;
    private static final String MASKED_STATUS_LABEL = "Active";

    private final ClinicalProgramDao programDao;
    private final ClinicalProgramStaffDao staffDao;
    private final ClinicalProgramReferralDao referralDao;
    private final DemographicDao demographicDao;
    private final DemographicMergedDao demographicMergedDao;
    private final ProviderDao providerDao;
    private final SecurityInfoManager securityInfoManager;
    private final TicklerManager ticklerManager;
    private final ProgramAccessService accessService;
    private PlatformTransactionManager transactionManager;

    @Autowired
    public ProgramReferralManagerImpl(
            ClinicalProgramDao programDao,
            ClinicalProgramStaffDao staffDao,
            ClinicalProgramReferralDao referralDao,
            DemographicDao demographicDao,
            DemographicMergedDao demographicMergedDao,
            ProviderDao providerDao,
            SecurityInfoManager securityInfoManager,
            TicklerManager ticklerManager,
            ProgramAccessService accessService) {
        this.programDao = programDao;
        this.staffDao = staffDao;
        this.referralDao = referralDao;
        this.demographicDao = demographicDao;
        this.demographicMergedDao = demographicMergedDao;
        this.providerDao = providerDao;
        this.securityInfoManager = securityInfoManager;
        this.ticklerManager = ticklerManager;
        this.accessService = accessService;
    }

    @Autowired(required = false)
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.transactionManager = transactionManager;
    }

    @Override
    @Transactional(readOnly = true)
    public void requireProgramPrivilege(LoggedInInfo loggedInInfo, String right) {
        accessService.requireProgramPrivilege(loggedInInfo, right);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClinicalProgram> getAvailableProgramsForReferral(LoggedInInfo loggedInInfo) {
        accessService.requireProgramPrivilege(loggedInInfo, "r");
        if (accessService.isSiteRestricted(loggedInInfo)) {
            Set<Integer> allowedSites = accessService.getProviderSiteIds(loggedInInfo.getLoggedInProviderNo());
            if (allowedSites.isEmpty()) {
                return Collections.emptyList();
            }
            return programDao.findActiveBySiteIds(allowedSites);
        }
        return programDao.findActive();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClinicalProgram> getAccessibleProgramsForClinicalView(LoggedInInfo loggedInInfo) {
        accessService.requireProgramPrivilege(loggedInInfo, "r");
        return filterAccessibleClinicalPrograms(loggedInInfo, loadProgramsInSiteScope(loggedInInfo));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClinicalProgram> getAccessibleProgramsForReport(LoggedInInfo loggedInInfo) {
        accessService.requireReportPrivilege(loggedInInfo);
        return filterAccessibleClinicalPrograms(loggedInInfo, loadProgramsInSiteScope(loggedInInfo));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Provider> getSelectableProviders(LoggedInInfo loggedInInfo) {
        return accessService.getSelectableProviders(loggedInInfo);
    }

    @Override
    @Transactional(readOnly = true)
    public String getPatientDisplayName(LoggedInInfo loggedInInfo, Integer demographicNo) {
        accessService.requireProgramPrivilege(loggedInInfo, "r");
        if (demographicNo == null || demographicNo <= 0) {
            return null;
        }
        Demographic demo = demographicDao.getDemographicById(demographicNo);
        if (demo == null || !accessService.canAccessPatient(loggedInInfo, demographicNo, demo, null, "r")) {
            throw new SecurityException("Patient record access is not permitted.");
        }
        Integer canonicalHead = resolveCanonicalHead(demographicNo);
        if (!canonicalHead.equals(demographicNo)) {
            Demographic headDemo = demographicDao.getDemographicById(canonicalHead);
            if (headDemo == null || !accessService.canAccessPatient(loggedInInfo, canonicalHead, headDemo, null, "r")) {
                throw new SecurityException("Patient record access is not permitted.");
            }
            return formatPatientName(headDemo);
        }
        return formatPatientName(demo);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ClinicalProgramReferral referPatient(LoggedInInfo loggedInInfo, ProgramReferralFormDto form) {
        accessService.requireProgramPrivilege(loggedInInfo, "w");
        if (form == null) {
            throw new IllegalArgumentException("Referral details are required.");
        }
        Integer demographicNo = form.getDemographicNo();
        Integer programId = form.getProgramId();
        if (demographicNo == null || demographicNo <= 0) {
            throw new IllegalArgumentException("A valid patient demographic number is required.");
        }
        if (programId == null || programId <= 0) {
            throw new IllegalArgumentException("Please select a clinical program.");
        }

        // Validate all pure inputs BEFORE any DB lookups on existing referrals, capacity, or
        // staff rosters so malformed submissions can never act as zero-side-effect oracles.
        String rawPriority = StringUtils.trimToNull(form.getPriority());
        final String priority;
        if (rawPriority == null) {
            priority = ClinicalProgramReferral.PRIORITY_ROUTINE;
        } else {
            priority = rawPriority.toUpperCase(Locale.ROOT);
            if (!ClinicalProgramReferral.isValidPriority(priority)) {
                throw new IllegalArgumentException("Invalid referral priority.");
            }
        }
        final String explicitAssigned = StringUtils.trimToNull(form.getAssignedProviderNo());
        if (explicitAssigned != null && explicitAssigned.length() > MAX_PROVIDER_NO_LENGTH) {
            throw new IllegalArgumentException("Assigned provider number is invalid.");
        }
        final String reason = StringUtils.trimToNull(form.getReason());
        if (reason != null && reason.length() > MAX_REASON_LENGTH) {
            throw new IllegalArgumentException("Reason for referral exceeds 255 characters.");
        }
        final String notes = StringUtils.trimToNull(form.getNotes());
        if (notes != null && notes.length() > MAX_NOTES_LENGTH) {
            throw new IllegalArgumentException("Referral notes exceed maximum length.");
        }

        Demographic demo = demographicDao.getDemographicById(demographicNo);
        if (demo == null || !accessService.canAccessPatient(loggedInInfo, demographicNo, demo, null, "w")) {
            throw new SecurityException("Patient record access is not permitted.");
        }

        final Integer canonicalDemographicNo = resolveCanonicalHead(demographicNo);
        if (!canonicalDemographicNo.equals(demographicNo)) {
            Demographic headDemo = demographicDao.getDemographicById(canonicalDemographicNo);
            if (headDemo == null || !accessService.canAccessPatient(loggedInInfo, canonicalDemographicNo, headDemo, null, "w")) {
                throw new SecurityException("Patient record access is not permitted.");
            }
        }

        final boolean[] confidentialNonStaffHolder = {false};
        final boolean[] waitlistEnabledHolder = {false};
        try {
            return runInReadCommittedTransaction(() -> {
                ClinicalProgram program = programDao.findForUpdate(programId);
                if (program == null || !accessService.isProgramWithinClinicalSiteScope(loggedInInfo, program)) {
                    throw new SecurityException("Selected clinical program is not accessible.");
                }
                if (!program.isActive()) {
                    throw new IllegalStateException("Inactive programs cannot accept new referrals.");
                }

                boolean confidentialNonStaff = program.isConfidential()
                        && !staffDao.isActiveStaff(programId, loggedInInfo.getLoggedInProviderNo());
                confidentialNonStaffHolder[0] = confidentialNonStaff;
                waitlistEnabledHolder[0] = program.isWaitlistEnabled();

                String assignedProviderNo;
                if (confidentialNonStaff) {
                    // Do not probe confidential staff rosters using caller-supplied provider IDs.
                    String defaultLead = StringUtils.trimToNull(program.getDefaultLeadProviderNo());
                    if (defaultLead != null
                            && defaultLead.length() <= MAX_PROVIDER_NO_LENGTH
                            && accessService.isDefaultLeadEligibleForProgram(defaultLead, program.getSiteId())
                            && staffDao.isActiveStaff(programId, defaultLead)) {
                        assignedProviderNo = defaultLead;
                    } else {
                        assignedProviderNo = null;
                    }
                } else if (explicitAssigned != null) {
                    accessService.validateActiveProviderInScope(loggedInInfo, explicitAssigned, program.getSiteId(), true);
                    if (program.isConfidential() && !staffDao.isActiveStaff(programId, explicitAssigned)) {
                        throw new IllegalArgumentException(
                                "Assigned provider must be an active staff member of this confidential program.");
                    }
                    assignedProviderNo = explicitAssigned;
                } else {
                    String defaultLead = StringUtils.trimToNull(program.getDefaultLeadProviderNo());
                    if (defaultLead != null
                            && defaultLead.length() <= MAX_PROVIDER_NO_LENGTH
                            && accessService.isDefaultLeadEligibleForProgram(defaultLead, program.getSiteId())
                            && (!program.isConfidential() || staffDao.isActiveStaff(programId, defaultLead))) {
                        assignedProviderNo = defaultLead;
                    } else {
                        assignedProviderNo = null;
                    }
                }

                Set<Integer> chartCluster = resolveMergedDemographicCluster(canonicalDemographicNo);
                ClinicalProgramReferral existing = referralDao.findActiveByProgramAndDemographics(programId, chartCluster);
                if (existing != null) {
                    if (confidentialNonStaff) {
                        return absorbConfidentialDuplicate(
                                loggedInInfo, program.getId(), program.isWaitlistEnabled(), canonicalDemographicNo);
                    }
                    throw new IllegalStateException("Patient already has an active referral or enrollment in this program.");
                }

                Integer capacity = program.getCapacity();
                long enrolled = capacity == null ? 0L : referralDao.countEnrolledByProgram(programId);
                boolean atCapacity = capacity != null && enrolled >= capacity;
                if (atCapacity && !confidentialNonStaff && !form.isConfirmOverCapacity()) {
                    if (program.isWaitlistEnabled()) {
                        throw new IllegalStateException(
                                "This program is currently at capacity (" + enrolled + "/" + capacity
                                        + "). Confirm over-capacity referral to add the patient to the waitlist.");
                    }
                    throw new IllegalStateException(
                            "This program is at capacity (" + enrolled + "/" + capacity
                                    + ") and does not use a waitlist. Confirm over-capacity enrollment to proceed.");
                }

                Date now = new Date();
                ClinicalProgramReferral referral = new ClinicalProgramReferral();
                referral.setProgramId(programId);
                referral.setDemographicNo(canonicalDemographicNo);
                referral.setReferringProviderNo(loggedInInfo.getLoggedInProviderNo());
                referral.setAssignedProviderNo(assignedProviderNo);
                referral.setPriority(priority);
                referral.setActiveKey(ClinicalProgramReferral.ACTIVE_KEY_ACTIVE);
                referral.setReason(reason);
                referral.setNotes(notes);
                referral.setReferredAt(now);
                referral.setHoldTotalSeconds(0L);
                referral.setCreatedAt(now);
                referral.setUpdatedAt(now);

                // Only program staff can confirm a confidential over-capacity enrollment.
                // Keep the request for their review, even for a normally direct-enrollment program.
                if (program.isWaitlistEnabled() || (confidentialNonStaff && atCapacity)) {
                    referral.setStatus(ClinicalProgramReferral.STATUS_WAITLISTED);
                } else {
                    referral.setStatus(ClinicalProgramReferral.STATUS_ENROLLED);
                    referral.setEnrolledAt(now);
                }

                referralDao.persist(referral);
                referralDao.flush();

                // Ticklers are strictly forbidden for confidential programs so confidential enrollment
                // never leaks into shared Tickler queues.
                if (form.isCreateTickler() && !program.isConfidential()) {
                    scheduleCreateReferralTicklerAfterCommit(loggedInInfo, program, referral);
                }

                LogAction.addLogSynchronous(
                        loggedInInfo,
                        "ClinicalProgramReferral.create",
                        "referralId=" + referral.getId()
                                + ",programId=" + program.getId()
                                + ",status=" + referral.getStatus());
                return referral;
            });
        } catch (DataIntegrityViolationException | PersistenceException ex) {
            if (!isConcurrentReferralDuplicate(ex, programId, canonicalDemographicNo)) {
                logger.error("Clinical program referral could not be saved ({})", ex.getClass().getSimpleName());
                throw new IllegalStateException("The referral could not be saved. Please try again.", ex);
            }
            if (confidentialNonStaffHolder[0]) {
                return absorbConfidentialDuplicate(
                        loggedInInfo, programId, waitlistEnabledHolder[0], canonicalDemographicNo);
            }
            throw new IllegalStateException(
                    "Patient already has an active referral or enrollment in this program.", ex);
        }
    }

    private boolean isConcurrentReferralDuplicate(Throwable failure, Integer programId, Integer demographicNo) {
        // MariaDB reports duplicate keys as 1062. H2 uses SQLState 23505. Either can refer to
        // another constraint, so confirm the active row after the write transaction rolls back.
        boolean duplicateKey = DatabaseWriteConflict.hasCause(failure, cause ->
                cause instanceof DuplicateKeyException
                        || (cause instanceof SQLException sql && (sql.getErrorCode() == 1062 || "23505".equals(sql.getSQLState()))));
        return duplicateKey && referralDao.findActiveByProgramAndDemographic(programId, demographicNo) != null;
    }

    private ClinicalProgramReferral absorbConfidentialDuplicate(
            LoggedInInfo loggedInInfo,
            Integer programId,
            boolean waitlistEnabled,
            Integer canonicalDemographicNo) {
        LogAction.addLogSynchronousInNewTransaction(
                loggedInInfo,
                "ClinicalProgramReferral.duplicateSuppressed",
                "ClinicalProgramReferral",
                String.valueOf(programId),
                String.valueOf(canonicalDemographicNo),
                "programId=" + programId + ",demographicNo=" + canonicalDemographicNo);
        ClinicalProgramReferral synthetic = new ClinicalProgramReferral();
        synthetic.setProgramId(programId);
        synthetic.setDemographicNo(canonicalDemographicNo);
        synthetic.setStatus(waitlistEnabled
                ? ClinicalProgramReferral.STATUS_WAITLISTED
                : ClinicalProgramReferral.STATUS_ENROLLED);
        return synthetic;
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ClinicalProgramReferral transitionReferral(
            LoggedInInfo loggedInInfo,
            Integer referralId,
            String action,
            boolean confirmOverCapacity,
            String outcomeNotes) {
        accessService.requireProgramPrivilege(loggedInInfo, "w");
        if (referralId == null || referralId <= 0) {
            throw new IllegalArgumentException("Referral ID is required.");
        }
        String normalizedAction = StringUtils.trimToEmpty(action).toLowerCase(Locale.ROOT);
        String cleanedOutcome = StringUtils.trimToNull(outcomeNotes);
        if (cleanedOutcome != null && cleanedOutcome.length() > MAX_NOTES_LENGTH) {
            throw new IllegalArgumentException("Outcome notes exceed maximum length.");
        }

        // Pre-authorize using a scalar projection so neither ClinicalProgram nor
        // ClinicalProgramReferral enters the Hibernate L1 cache before acquiring FOR UPDATE locks.
        ClinicalProgramReferralDao.ReferralAuthProjection projection = referralDao.findAuthProjection(referralId);
        if (projection == null
                || !accessService.canAccessProgramQueue(
                        loggedInInfo, projection.programId(), projection.siteId(), projection.confidential())) {
            throw new SecurityException("Referral access is not permitted.");
        }
        requireMergedPatientAccess(loggedInInfo, projection.demographicNo(), "w");

        // Maintain consistent lock ordering (ClinicalProgram before ClinicalProgramReferral)
        // to prevent deadlocks between referPatient and concurrent enroll transitions.
        ClinicalProgram program = "enroll".equals(normalizedAction)
                ? programDao.findForUpdate(projection.programId())
                : programDao.find(projection.programId());
        if (program == null) {
            throw new SecurityException("Referral access is not permitted.");
        }
        ClinicalProgramReferral referral = referralDao.findForUpdate(referralId);
        if (referral == null || !accessService.canAccessProgramQueue(loggedInInfo, program)) {
            throw new SecurityException("Referral access is not permitted.");
        }
        requireMergedPatientAccess(loggedInInfo, referral.getDemographicNo(), "w");

        Date now = new Date();
        String currentStatus = referral.getStatus();
        boolean shouldCompleteTickler = false;

        switch (normalizedAction) {
            case "enroll":
                if (!ClinicalProgramReferral.STATUS_WAITLISTED.equals(currentStatus)
                        && !ClinicalProgramReferral.STATUS_ON_HOLD.equals(currentStatus)) {
                    throw new IllegalStateException("Only waitlisted or on-hold referrals can be enrolled.");
                }
                if (!program.isActive()) {
                    throw new IllegalStateException("Cannot enroll patients into a deactivated program.");
                }
                long enrolled = referralDao.countEnrolledByProgram(program.getId());
                if (program.getCapacity() != null && enrolled >= program.getCapacity() && !confirmOverCapacity) {
                    throw new IllegalStateException(
                            "Program is at capacity (" + enrolled + "/" + program.getCapacity()
                                    + "). Confirm over-capacity enrollment to proceed.");
                }
                if (ClinicalProgramReferral.STATUS_ON_HOLD.equals(currentStatus)) {
                    accumulateHoldTime(referral, now);
                }
                referral.setStatus(ClinicalProgramReferral.STATUS_ENROLLED);
                referral.setEnrolledAt(now);
                referral.setActiveKey(ClinicalProgramReferral.ACTIVE_KEY_ACTIVE);
                shouldCompleteTickler = true;
                break;

            case "hold":
                if (!ClinicalProgramReferral.STATUS_WAITLISTED.equals(currentStatus)) {
                    throw new IllegalStateException("Only waitlisted referrals can be placed on hold.");
                }
                referral.setStatus(ClinicalProgramReferral.STATUS_ON_HOLD);
                referral.setHoldStartedAt(now);
                referral.setActiveKey(ClinicalProgramReferral.ACTIVE_KEY_ACTIVE);
                break;

            case "resume":
                if (!ClinicalProgramReferral.STATUS_ON_HOLD.equals(currentStatus)) {
                    throw new IllegalStateException("Only on-hold referrals can be resumed.");
                }
                accumulateHoldTime(referral, now);
                referral.setStatus(ClinicalProgramReferral.STATUS_WAITLISTED);
                referral.setActiveKey(ClinicalProgramReferral.ACTIVE_KEY_ACTIVE);
                break;

            case "complete":
                if (!ClinicalProgramReferral.STATUS_ENROLLED.equals(currentStatus)) {
                    throw new IllegalStateException("Only enrolled referrals can be completed.");
                }
                referral.setStatus(ClinicalProgramReferral.STATUS_COMPLETED);
                referral.setCompletedAt(now);
                referral.setActiveKey(null);
                shouldCompleteTickler = true;
                break;

            case "decline":
                if (!ClinicalProgramReferral.STATUS_WAITLISTED.equals(currentStatus)
                        && !ClinicalProgramReferral.STATUS_ON_HOLD.equals(currentStatus)) {
                    throw new IllegalStateException("Only waitlisted or on-hold referrals can be declined.");
                }
                if (ClinicalProgramReferral.STATUS_ON_HOLD.equals(currentStatus)) {
                    accumulateHoldTime(referral, now);
                }
                referral.setStatus(ClinicalProgramReferral.STATUS_DECLINED);
                referral.setCompletedAt(now);
                referral.setActiveKey(null);
                shouldCompleteTickler = true;
                break;

            case "withdraw":
                if (!ClinicalProgramReferral.isActiveStatus(currentStatus)) {
                    throw new IllegalStateException("Only active referrals or enrollments can be withdrawn.");
                }
                if (ClinicalProgramReferral.STATUS_ON_HOLD.equals(currentStatus)) {
                    accumulateHoldTime(referral, now);
                }
                referral.setStatus(ClinicalProgramReferral.STATUS_WITHDRAWN);
                referral.setCompletedAt(now);
                referral.setActiveKey(null);
                shouldCompleteTickler = true;
                break;

            default:
                throw new IllegalArgumentException("Unsupported referral transition action.");
        }

        if (cleanedOutcome != null) {
            referral.setOutcomeNotes(cleanedOutcome);
        }
        referral.setUpdatedAt(now);
        referralDao.merge(referral);

        if (shouldCompleteTickler && referral.getTicklerId() != null && !program.isConfidential()) {
            scheduleCompleteReferralTicklerAfterCommit(loggedInInfo, referral.getDemographicNo(), referral.getTicklerId());
        }

        LogAction.addLogSynchronous(
                loggedInInfo,
                "ClinicalProgramReferral." + normalizedAction,
                "referralId=" + referral.getId()
                        + ",programId=" + program.getId()
                        + ",status=" + referral.getStatus());
        return referral;
    }

    @Override
    @Transactional(readOnly = true)
    public List<WaitlistRowDto> getWaitlistRows(
            LoggedInInfo loggedInInfo,
            Integer programId,
            String statusFilter,
            String assignedProviderNo) {
        accessService.requireProgramPrivilege(loggedInInfo, "r");
        List<ClinicalProgram> accessiblePrograms = getAccessibleProgramsForClinicalView(loggedInInfo);
        if (accessiblePrograms.isEmpty()) {
            return Collections.emptyList();
        }

        Map<Integer, ClinicalProgram> programById = new LinkedHashMap<>();
        for (ClinicalProgram p : accessiblePrograms) {
            programById.put(p.getId(), p);
        }

        Collection<Integer> targetProgramIds;
        if (programId != null && programId > 0) {
            if (!programById.containsKey(programId)) {
                return Collections.emptyList();
            }
            targetProgramIds = Collections.singleton(programId);
        } else {
            targetProgramIds = programById.keySet();
        }

        Collection<String> statuses = resolveStatusFilter(statusFilter);
        String resolvedAssigned = StringUtils.trimToNull(assignedProviderNo);
        if ("ME".equalsIgnoreCase(resolvedAssigned)) {
            resolvedAssigned = loggedInInfo.getLoggedInProviderNo();
        }

        List<ClinicalProgramReferral> rawReferrals =
                referralDao.findForWaitlist(targetProgramIds, statuses, resolvedAssigned);
        if (rawReferrals.isEmpty()) {
            return Collections.emptyList();
        }

        Set<Integer> demoIds = collectDemographicIds(rawReferrals);
        Map<Integer, Integer> canonicalHeads = resolveCanonicalHeads(demoIds);
        Set<Integer> allDemoIds = new LinkedHashSet<>(demoIds);
        allDemoIds.addAll(canonicalHeads.values());
        Map<Integer, Demographic> demographicsById = loadDemographicsMap(allDemoIds);
        ProgramAccessService.PatientAccessContext accessContext =
                accessService.createPatientAccessContext(loggedInInfo, allDemoIds, "r");

        Map<Integer, Long> enrolledCounts = referralDao.countEnrolledByProgramIds(targetProgramIds);
        StaffSnapshot staffSnapshot = loadStaffSnapshot(targetProgramIds);
        Map<String, String> providerNameCache = new HashMap<>();

        Date now = new Date();
        List<WaitlistRowDto> rows = new ArrayList<>();
        for (ClinicalProgramReferral ref : rawReferrals) {
            if (!canAccessMergedPatient(accessContext, demographicsById, ref.getDemographicNo(), canonicalHeads)) {
                continue;
            }
            ClinicalProgram prog = programById.get(ref.getProgramId());
            if (prog == null) {
                continue;
            }
            Integer headDemoNo = canonicalHeads.getOrDefault(ref.getDemographicNo(), ref.getDemographicNo());
            Demographic displayDemo = demographicsById.get(headDemoNo);
            long enrolledCount = enrolledCounts.getOrDefault(prog.getId(), 0L);
            boolean atCap = prog.getCapacity() != null && enrolledCount >= prog.getCapacity();
            long waitDays = computeWaitDays(ref, now);
            String assignedNo = StringUtils.trimToNull(ref.getAssignedProviderNo());
            String assignedName = resolveProviderDisplayName(assignedNo, providerNameCache);
            Set<String> programStaff = staffSnapshot.activeByProgram.getOrDefault(prog.getId(), Collections.emptySet());
            boolean hasStaffRoster = prog.isConfidential() || staffSnapshot.programsWithAnyStaff.contains(prog.getId());
            boolean reassignmentNeeded = assignedNo != null
                    && hasStaffRoster
                    && !programStaff.contains(assignedNo);

            rows.add(new WaitlistRowDto(
                    ref,
                    prog.getName(),
                    prog.isActive(),
                    atCap,
                    enrolledCount,
                    prog.getCapacity(),
                    headDemoNo,
                    formatPatientName(displayDemo),
                    waitDays,
                    assignedName,
                    reassignmentNeeded));
        }
        return rows;
    }

    @Override
    @Transactional(readOnly = true)
    public long countPendingWaitlistForProvider(LoggedInInfo loggedInInfo) {
        if (loggedInInfo == null
                || StringUtils.isBlank(loggedInInfo.getLoggedInProviderNo())
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_program", "r", null)) {
            return 0L;
        }
        List<ClinicalProgram> accessiblePrograms = filterAccessibleClinicalPrograms(
                loggedInInfo, loadProgramsInSiteScope(loggedInInfo));
        if (accessiblePrograms.isEmpty()) {
            return 0L;
        }
        List<Integer> programIds = new ArrayList<>(accessiblePrograms.size());
        for (ClinicalProgram prog : accessiblePrograms) {
            programIds.add(prog.getId());
        }

        List<ClinicalProgramReferral> pending = referralDao.findPendingWaitlistByProgramIds(programIds);
        if (pending.isEmpty()) {
            return 0L;
        }

        Set<Integer> demoIds = collectDemographicIds(pending);
        Map<Integer, Integer> canonicalHeads = resolveCanonicalHeads(demoIds);
        Set<Integer> allDemoIds = new LinkedHashSet<>(demoIds);
        allDemoIds.addAll(canonicalHeads.values());
        Map<Integer, Demographic> demographicsById = loadDemographicsMap(allDemoIds);
        ProgramAccessService.PatientAccessContext accessContext =
                accessService.createPatientAccessContext(loggedInInfo, allDemoIds, "r");

        long count = 0L;
        for (ClinicalProgramReferral ref : pending) {
            if (canAccessMergedPatient(accessContext, demographicsById, ref.getDemographicNo(), canonicalHeads)) {
                count++;
            }
        }
        return count;
    }

    @Override
    @Transactional(readOnly = true)
    public List<PatientProgramSummary> getPatientProgramSummaries(LoggedInInfo loggedInInfo, Integer demographicNo) {
        if (loggedInInfo == null
                || demographicNo == null
                || demographicNo <= 0
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_program", "r", null)) {
            return Collections.emptyList();
        }
        Demographic demo = demographicDao.getDemographicById(demographicNo);
        if (!accessService.canAccessPatient(loggedInInfo, demographicNo, demo, null, "r")) {
            return Collections.emptyList();
        }
        Integer canonicalHead = resolveCanonicalHead(demographicNo);
        Demographic headDemo = demo;
        if (!canonicalHead.equals(demographicNo)) {
            headDemo = demographicDao.getDemographicById(canonicalHead);
            if (!accessService.canAccessPatient(loggedInInfo, canonicalHead, headDemo, null, "r")) {
                return Collections.emptyList();
            }
        }

        Set<Integer> chartCluster = resolveMergedDemographicCluster(canonicalHead);
        List<ClinicalProgramReferral> referrals = referralDao.findByDemographicNos(chartCluster);
        if (referrals.isEmpty()) {
            return Collections.emptyList();
        }

        Set<Integer> referralDemoIds = collectDemographicIds(referrals);
        Map<Integer, Demographic> demographicsById = new HashMap<>(loadDemographicsMap(referralDemoIds));
        if (demo != null) {
            demographicsById.putIfAbsent(demographicNo, demo);
        }
        if (headDemo != null) {
            demographicsById.putIfAbsent(canonicalHead, headDemo);
        }
        for (Integer refDemoNo : referralDemoIds) {
            if (!demographicsById.containsKey(refDemoNo)) {
                Demographic loaded = demographicDao.getDemographicById(refDemoNo);
                if (loaded != null) {
                    demographicsById.put(refDemoNo, loaded);
                }
            }
        }
        ProgramAccessService.PatientAccessContext accessContext =
                accessService.createPatientAccessContext(loggedInInfo, referralDemoIds, "r");

        Set<Integer> programIds = new LinkedHashSet<>();
        for (ClinicalProgramReferral ref : referrals) {
            if (ref.getProgramId() != null) {
                programIds.add(ref.getProgramId());
            }
        }
        Map<Integer, ClinicalProgram> programsById = new HashMap<>();
        for (ClinicalProgram p : programDao.findByIds(programIds)) {
            programsById.put(p.getId(), p);
        }
        Set<Integer> staffProgramIds = staffDao.findActiveProgramIdsByProviderNo(loggedInInfo.getLoggedInProviderNo());

        List<PatientProgramSummary> summaries = new ArrayList<>();
        boolean maskedIndicatorAdded = false;
        for (ClinicalProgramReferral ref : referrals) {
            if (!ClinicalProgramReferral.isActiveStatus(ref.getStatus())) {
                continue;
            }
            Integer refDemoNo = ref.getDemographicNo();
            if (refDemoNo == null || !accessContext.canAccess(refDemoNo, demographicsById.get(refDemoNo))) {
                continue;
            }
            ClinicalProgram prog = programsById.get(ref.getProgramId());
            if (prog == null) {
                continue;
            }
            if (!accessService.isProgramWithinClinicalSiteScope(loggedInInfo, prog)) {
                continue;
            }
            boolean masked = prog.isConfidential() && !staffProgramIds.contains(prog.getId());
            if (masked) {
                if (maskedIndicatorAdded) {
                    continue;
                }
                maskedIndicatorAdded = true;
            }
            String displayName = masked ? CONFIDENTIAL_MASKED_LABEL : prog.getName();
            summaries.add(new PatientProgramSummary(
                    masked ? null : ref.getId(),
                    masked ? null : prog.getId(),
                    displayName,
                    masked ? MASKED_STATUS_LABEL : ref.getStatus(),
                    masked ? null : ref.getPriority(),
                    masked ? null : ref.getReferredAt(),
                    masked));
        }
        return summaries;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProgramReportRowDto> buildReport(
            LoggedInInfo loggedInInfo,
            Date startDate,
            Date endDate,
            Integer programId) {
        accessService.requireReportPrivilege(loggedInInfo);
        // Restrict confidential program reports to active staff of those programs so non-staff
        // callers cannot probe confidential membership via narrow date-range differencing.
        List<ClinicalProgram> accessiblePrograms = filterAccessibleClinicalPrograms(
                loggedInInfo, loadProgramsInSiteScope(loggedInInfo));
        if (accessiblePrograms.isEmpty()) {
            return Collections.emptyList();
        }

        List<ClinicalProgram> targetPrograms = new ArrayList<>();
        for (ClinicalProgram p : accessiblePrograms) {
            if (programId == null || programId <= 0 || programId.equals(p.getId())) {
                targetPrograms.add(p);
            }
        }
        if (targetPrograms.isEmpty()) {
            return Collections.emptyList();
        }

        List<Integer> targetIds = new ArrayList<>(targetPrograms.size());
        for (ClinicalProgram p : targetPrograms) {
            targetIds.add(p.getId());
        }
        List<ClinicalProgramReferral> rawReferrals = referralDao.findForReport(targetIds, startDate, endDate);
        if (rawReferrals.isEmpty()) {
            return Collections.emptyList();
        }

        // Enforce patient-level multisite and lockout controls before aggregating.
        Set<Integer> demoIds = collectDemographicIds(rawReferrals);
        Map<Integer, Integer> canonicalHeads = resolveCanonicalHeads(demoIds);
        Set<Integer> allDemoIds = new LinkedHashSet<>(demoIds);
        allDemoIds.addAll(canonicalHeads.values());
        Map<Integer, Demographic> demographicsById = loadDemographicsMap(allDemoIds);
        ProgramAccessService.PatientAccessContext accessContext =
                accessService.createReportPatientAccessContext(loggedInInfo, allDemoIds);

        Map<Integer, List<ClinicalProgramReferral>> byProgram = new HashMap<>();
        for (ClinicalProgramReferral ref : rawReferrals) {
            if (!canAccessMergedPatient(accessContext, demographicsById, ref.getDemographicNo(), canonicalHeads)) {
                continue;
            }
            byProgram.computeIfAbsent(ref.getProgramId(), k -> new ArrayList<>()).add(ref);
        }

        Date now = new Date();
        List<ProgramReportRowDto> rows = new ArrayList<>();
        for (ClinicalProgram program : targetPrograms) {
            List<ClinicalProgramReferral> progRefs = byProgram.getOrDefault(program.getId(), Collections.emptyList());
            if (progRefs.isEmpty()) {
                continue;
            }
            long total = progRefs.size();
            long waitlisted = 0L;
            long onHold = 0L;
            long enrolled = 0L;
            long completed = 0L;
            long declined = 0L;
            long withdrawn = 0L;
            List<Long> waitSamples = new ArrayList<>();

            for (ClinicalProgramReferral ref : progRefs) {
                switch (ref.getStatus()) {
                    case ClinicalProgramReferral.STATUS_WAITLISTED:
                        waitlisted++;
                        waitSamples.add(computeWaitDays(ref, now));
                        break;
                    case ClinicalProgramReferral.STATUS_ON_HOLD:
                        onHold++;
                        waitSamples.add(computeWaitDays(ref, now));
                        break;
                    case ClinicalProgramReferral.STATUS_ENROLLED:
                        enrolled++;
                        waitSamples.add(computeWaitDays(ref, now));
                        break;
                    case ClinicalProgramReferral.STATUS_COMPLETED:
                        completed++;
                        if (ref.getEnrolledAt() != null) {
                            waitSamples.add(computeWaitDays(ref, now));
                        }
                        break;
                    case ClinicalProgramReferral.STATUS_DECLINED:
                        declined++;
                        break;
                    case ClinicalProgramReferral.STATUS_WITHDRAWN:
                        withdrawn++;
                        break;
                    default:
                        break;
                }
            }

            boolean confidential = program.isConfidential();
            boolean anySmallCell = confidential && (total < SMALL_CELL_THRESHOLD
                    || waitlisted < SMALL_CELL_THRESHOLD
                    || onHold < SMALL_CELL_THRESHOLD
                    || enrolled < SMALL_CELL_THRESHOLD
                    || completed < SMALL_CELL_THRESHOLD
                    || declined < SMALL_CELL_THRESHOLD
                    || withdrawn < SMALL_CELL_THRESHOLD);
            String avgWaitDisplay = formatWaitAggregate(waitSamples, total, confidential, anySmallCell, false);
            String medianWaitDisplay = formatWaitAggregate(waitSamples, total, confidential, anySmallCell, true);

            String[] formattedCounts = formatReportCounts(
                    total, waitlisted, onHold, enrolled, completed, declined, withdrawn, confidential);

            rows.add(new ProgramReportRowDto(
                    program.getId(),
                    program.getName(),
                    confidential,
                    formattedCounts[0],
                    formattedCounts[1],
                    formattedCounts[2],
                    formattedCounts[3],
                    formattedCounts[4],
                    formattedCounts[5],
                    formattedCounts[6],
                    avgWaitDisplay,
                    medianWaitDisplay));
        }
        return rows;
    }

    @Override
    @Transactional(readOnly = true)
    public String formatReportCsv(List<ProgramReportRowDto> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append("Program,Referrals,Waitlisted,On Hold,Enrolled,Completed,Declined,Withdrawn,Avg Wait (d),Median Wait (d)\r\n");
        if (rows != null) {
            for (ProgramReportRowDto row : rows) {
                sb.append(escapeCsvCell(row.getProgramName())).append(',')
                        .append(escapeCsvCell(row.getTotalReferralsDisplay())).append(',')
                        .append(escapeCsvCell(row.getWaitlistedDisplay())).append(',')
                        .append(escapeCsvCell(row.getOnHoldDisplay())).append(',')
                        .append(escapeCsvCell(row.getEnrolledDisplay())).append(',')
                        .append(escapeCsvCell(row.getCompletedDisplay())).append(',')
                        .append(escapeCsvCell(row.getDeclinedDisplay())).append(',')
                        .append(escapeCsvCell(row.getWithdrawnDisplay())).append(',')
                        .append(escapeCsvCell(row.getAvgWaitDaysDisplay())).append(',')
                        .append(escapeCsvCell(row.getMedianWaitDaysDisplay())).append("\r\n");
            }
        }
        return sb.toString();
    }

    /**
     * Computes net wait days excluding accumulated and ongoing {@code ON_HOLD} time.
     *
     * @param referral ClinicalProgramReferral the referral record
     * @param now Date current timestamp fallback for active waitlisted/on-hold rows
     * @return long non-negative whole wait days
     */
    static long computeWaitDays(ClinicalProgramReferral referral, Date now) {
        if (referral == null || referral.getReferredAt() == null) {
            return 0L;
        }
        Date end = referral.getEnrolledAt() != null
                ? referral.getEnrolledAt()
                : (referral.getCompletedAt() != null ? referral.getCompletedAt() : now);
        if (end == null) {
            return 0L;
        }
        long elapsedSeconds = Math.max(0L, (end.getTime() - referral.getReferredAt().getTime()) / 1000L);
        long holdSeconds = Math.max(0L, referral.getHoldTotalSeconds());
        if (ClinicalProgramReferral.STATUS_ON_HOLD.equals(referral.getStatus())
                && referral.getHoldStartedAt() != null) {
            long ongoingHold = Math.max(0L, (end.getTime() - referral.getHoldStartedAt().getTime()) / 1000L);
            holdSeconds += ongoingHold;
        }
        long netSeconds = Math.max(0L, elapsedSeconds - holdSeconds);
        return netSeconds / SECONDS_PER_DAY;
    }

    /**
     * Escapes a single CSV field using RFC 4180 quoting and neutralizes spreadsheet formula
     * injection prefixes ({@code =}, {@code +}, {@code -}, {@code @}, tab, CR).
     *
     * @param raw String cell text
     * @return String quoted and neutralized CSV cell
     */
    static String escapeCsvCell(String raw) {
        String value = raw != null ? raw : "";
        if (needsFormulaPrefix(value)) {
            value = "'" + value;
        }
        String escaped = value.replace("\"", "\"\"");
        return "\"" + escaped + "\"";
    }

    private static boolean needsFormulaPrefix(String value) {
        if (value.isEmpty()) {
            return false;
        }
        char first = value.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
            return true;
        }
        String trimmed = value.trim();
        if (!trimmed.isEmpty()) {
            char firstNonSpace = trimmed.charAt(0);
            return firstNonSpace == '=' || firstNonSpace == '+' || firstNonSpace == '-' || firstNonSpace == '@';
        }
        return false;
    }

    /**
     * Formats report counts with complementary small-cell suppression on confidential programs
     * so hidden {@code <5} counts cannot be reconstructed via {@code total - visible}.
     */
    private static String[] formatReportCounts(
            long total,
            long waitlisted,
            long onHold,
            long enrolled,
            long completed,
            long declined,
            long withdrawn,
            boolean confidential) {
        long[] values = {total, waitlisted, onHold, enrolled, completed, declined, withdrawn};
        String[] formatted = new String[values.length];
        if (!confidential) {
            for (int i = 0; i < values.length; i++) {
                formatted[i] = Long.toString(values[i]);
            }
            return formatted;
        }
        if (total < SMALL_CELL_THRESHOLD) {
            for (int i = 0; i < formatted.length; i++) {
                formatted[i] = "<5";
            }
            return formatted;
        }
        // Any confidential row with a small breakdown cell suppresses the breakdown so
        // complementary subtraction (total - sum(other cells)) cannot expose small cells
        // and zero cells are not distinguishable from 1..4.
        boolean anySmallCell = false;
        for (int i = 1; i < values.length; i++) {
            if (values[i] < SMALL_CELL_THRESHOLD) {
                anySmallCell = true;
                break;
            }
        }
        formatted[0] = Long.toString(total);
        if (anySmallCell) {
            for (int i = 1; i < values.length; i++) {
                formatted[i] = "Suppressed";
            }
        } else {
            for (int i = 1; i < values.length; i++) {
                formatted[i] = Long.toString(values[i]);
            }
        }
        return formatted;
    }

    private static String formatWaitAggregate(
            List<Long> samples,
            long total,
            boolean confidential,
            boolean anySmallCell,
            boolean median) {
        if (confidential) {
            if (total < SMALL_CELL_THRESHOLD) {
                return "<5";
            }
            long excluded = total - samples.size();
            if (anySmallCell
                    || samples.size() < SMALL_CELL_THRESHOLD
                    || (excluded > 0 && excluded < SMALL_CELL_THRESHOLD)) {
                return "Suppressed";
            }
        }
        if (samples.isEmpty()) {
            return "N/A";
        }
        if (median) {
            List<Long> sorted = new ArrayList<>(samples);
            Collections.sort(sorted);
            int mid = sorted.size() / 2;
            double med = (sorted.size() % 2 == 1)
                    ? sorted.get(mid)
                    : (sorted.get(mid - 1) + sorted.get(mid)) / 2.0d;
            return String.format(Locale.ROOT, "%.1f", med);
        }
        long sum = 0L;
        for (Long sample : samples) {
            sum += sample;
        }
        double avg = (double) sum / samples.size();
        return String.format(Locale.ROOT, "%.1f", avg);
    }

    private static void accumulateHoldTime(ClinicalProgramReferral referral, Date now) {
        if (referral.getHoldStartedAt() != null && now != null) {
            long deltaSeconds = Math.max(0L, (now.getTime() - referral.getHoldStartedAt().getTime()) / 1000L);
            referral.setHoldTotalSeconds(Math.max(0L, referral.getHoldTotalSeconds()) + deltaSeconds);
        }
        referral.setHoldStartedAt(null);
    }

    private void scheduleCreateReferralTicklerAfterCommit(
            LoggedInInfo loggedInInfo,
            ClinicalProgram program,
            ClinicalProgramReferral referral) {
        Integer referralId = referral.getId();
        Integer demographicNo = referral.getDemographicNo();
        String demoKey = demographicNo != null ? String.valueOf(demographicNo) : null;
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_tickler", "w", demoKey)) {
            return;
        }
        String creatorProviderNo = loggedInInfo.getLoggedInProviderNo();
        String taskAssignedTo = StringUtils.isNotBlank(referral.getAssignedProviderNo())
                ? referral.getAssignedProviderNo()
                : creatorProviderNo;
        Tickler.PRIORITY ticklerPriority = mapTicklerPriority(referral.getPriority());
        String programName = program.getName();

        runAfterCommitBestEffort(() -> {
            try {
                runInIsolatedTransaction(() -> {
                    Tickler tickler = new Tickler();
                    tickler.setDemographicNo(demographicNo);
                    tickler.setCreator(creatorProviderNo);
                    tickler.setTaskAssignedTo(taskAssignedTo);
                    tickler.setStatus(Tickler.STATUS.A);
                    tickler.setPriority(ticklerPriority);
                    tickler.setServiceDate(new Date());
                    // Non-PHI notification text only (no patient identifiers, reason, or clinical notes).
                    tickler.setMessage("Program referral pending review (Program: "
                            + programName + ", Ref #" + referralId + ")");
                    Integer createdTicklerId = ticklerManager.addTickler(loggedInInfo, tickler)
                            ? tickler.getId()
                            : null;
                    if (createdTicklerId != null && referralId != null) {
                        referralDao.linkTicklerIfUnset(referralId, createdTicklerId);
                    }
                    return createdTicklerId;
                });
            } catch (RuntimeException ex) {
                logger.warn("Skipping follow-up Tickler for clinical program referral id={}", referralId, ex);
            }
        });
    }

    private void scheduleCompleteReferralTicklerAfterCommit(
            LoggedInInfo loggedInInfo,
            Integer demographicNo,
            Integer ticklerId) {
        String demoKey = demographicNo != null ? String.valueOf(demographicNo) : null;
        if (ticklerId == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_tickler", "u", demoKey)) {
            return;
        }
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        runAfterCommitBestEffort(() -> {
            try {
                runInIsolatedTransaction(() -> {
                    ticklerManager.updateStatusIfCurrent(
                            loggedInInfo,
                            ticklerId,
                            providerNo,
                            Tickler.STATUS.A,
                            Tickler.STATUS.C);
                    return Boolean.TRUE;
                });
            } catch (RuntimeException ex) {
                logger.warn("Unable to auto-complete linked Tickler id={}", ticklerId, ex);
            }
        });
    }

    /**
     * Defers optional post-commit work until after the outer transaction commits and releases its
     * JDBC connection and row locks. When no Spring transaction synchronization is active (such as
     * pure unit tests), executes inline immediately.
     */
    private static void runAfterCommitBestEffort(Runnable work) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    try {
                        work.run();
                    } catch (RuntimeException ex) {
                        logger.warn("Post-commit clinical program hook failed; referral state already committed.", ex);
                    }
                }
            });
        } else {
            work.run();
        }
    }

    private <T> T runInReadCommittedTransaction(Supplier<T> work) {
        if (transactionManager == null) {
            return work.get();
        }
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        template.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        return template.execute(status -> work.get());
    }

    private <T> T runInIsolatedTransaction(Supplier<T> work) {
        if (transactionManager == null) {
            return work.get();
        }
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template.execute(status -> work.get());
    }

    private static Tickler.PRIORITY mapTicklerPriority(String referralPriority) {
        if (ClinicalProgramReferral.PRIORITY_URGENT.equals(referralPriority)) {
            return Tickler.PRIORITY.High;
        }
        return Tickler.PRIORITY.Normal;
    }

    private List<ClinicalProgram> loadProgramsInSiteScope(LoggedInInfo loggedInInfo) {
        if (accessService.isSiteRestricted(loggedInInfo)) {
            Set<Integer> allowedSites = accessService.getProviderSiteIds(loggedInInfo.getLoggedInProviderNo());
            if (allowedSites.isEmpty()) {
                return Collections.emptyList();
            }
            List<ClinicalProgram> all = programDao.findAllOrdered();
            List<ClinicalProgram> scoped = new ArrayList<>();
            for (ClinicalProgram p : all) {
                if (p.getSiteId() == null || allowedSites.contains(p.getSiteId())) {
                    scoped.add(p);
                }
            }
            return scoped;
        }
        return programDao.findAllOrdered();
    }

    private List<ClinicalProgram> filterAccessibleClinicalPrograms(
            LoggedInInfo loggedInInfo,
            List<ClinicalProgram> programs) {
        if (programs.isEmpty()) {
            return Collections.emptyList();
        }
        Set<Integer> staffProgramIds = staffDao.findActiveProgramIdsByProviderNo(loggedInInfo.getLoggedInProviderNo());
        List<ClinicalProgram> accessible = new ArrayList<>();
        for (ClinicalProgram p : programs) {
            if (!p.isConfidential() || staffProgramIds.contains(p.getId())) {
                accessible.add(p);
            }
        }
        return accessible;
    }

    private static Collection<String> resolveStatusFilter(String statusFilter) {
        String normalized = StringUtils.trimToEmpty(statusFilter).toUpperCase(Locale.ROOT);
        if (normalized.isEmpty() || "ACTIVE".equals(normalized)) {
            return ClinicalProgramReferral.ACTIVE_STATUSES;
        }
        if (ClinicalProgramReferral.ALL_STATUSES.contains(normalized)) {
            return Collections.singleton(normalized);
        }
        return ClinicalProgramReferral.ACTIVE_STATUSES;
    }

    private static Set<Integer> collectDemographicIds(List<ClinicalProgramReferral> referrals) {
        Set<Integer> demoIds = new LinkedHashSet<>();
        for (ClinicalProgramReferral ref : referrals) {
            if (ref != null && ref.getDemographicNo() != null) {
                demoIds.add(ref.getDemographicNo());
            }
        }
        return demoIds;
    }

    private void requireMergedPatientAccess(LoggedInInfo loggedInInfo, Integer demographicNo, String right) {
        Demographic demo = demographicDao.getDemographicById(demographicNo);
        if (demo == null || !accessService.canAccessPatient(loggedInInfo, demographicNo, demo, null, right)) {
            throw new SecurityException("Referral access is not permitted.");
        }
        Integer canonicalHead = resolveCanonicalHead(demographicNo);
        if (!canonicalHead.equals(demographicNo)) {
            Demographic headDemo = demographicDao.getDemographicById(canonicalHead);
            if (headDemo == null || !accessService.canAccessPatient(loggedInInfo, canonicalHead, headDemo, null, right)) {
                throw new SecurityException("Referral access is not permitted.");
            }
        }
    }

    private boolean canAccessMergedPatient(
            ProgramAccessService.PatientAccessContext accessContext,
            Map<Integer, Demographic> demographicsById,
            Integer storedDemoNo,
            Map<Integer, Integer> canonicalHeads) {
        if (storedDemoNo == null) {
            return false;
        }
        Demographic storedDemo = demographicsById.get(storedDemoNo);
        if (!accessContext.canAccess(storedDemoNo, storedDemo)) {
            return false;
        }
        Integer headNo = canonicalHeads.getOrDefault(storedDemoNo, storedDemoNo);
        if (!headNo.equals(storedDemoNo)) {
            Demographic headDemo = demographicsById.get(headNo);
            return accessContext.canAccess(headNo, headDemo);
        }
        return true;
    }

    private Map<Integer, Integer> resolveCanonicalHeads(Collection<Integer> demoIds) {
        if (demoIds == null || demoIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Integer, Integer> current = new LinkedHashMap<>(demoIds.size());
        Map<Integer, Set<Integer>> visitedByOriginal = new HashMap<>(demoIds.size());
        Set<Integer> frontier = new LinkedHashSet<>();
        for (Integer demoNo : demoIds) {
            if (demoNo != null && demoNo > 0) {
                current.put(demoNo, demoNo);
                Set<Integer> visited = new HashSet<>();
                visited.add(demoNo);
                visitedByOriginal.put(demoNo, visited);
                frontier.add(demoNo);
            }
        }
        for (int depth = 0; depth < MAX_MERGE_DEPTH && !frontier.isEmpty(); depth++) {
            Map<Integer, Integer> parents = loadCurrentMergeParents(frontier);
            if (parents.isEmpty()) {
                break;
            }
            Set<Integer> nextFrontier = new LinkedHashSet<>();
            for (Map.Entry<Integer, Integer> entry : current.entrySet()) {
                Integer node = entry.getValue();
                Integer parent = parents.get(node);
                if (parent != null && parent > 0 && !parent.equals(node)) {
                    Set<Integer> visited = visitedByOriginal.get(entry.getKey());
                    if (visited.add(parent)) {
                        entry.setValue(parent);
                        nextFrontier.add(parent);
                    }
                }
            }
            frontier = nextFrontier;
        }
        return current;
    }

    private Map<Integer, Integer> loadCurrentMergeParents(Collection<Integer> demoIds) {
        if (demoIds == null || demoIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Integer> allIds = new ArrayList<>(demoIds);
        Map<Integer, Integer> parents = new HashMap<>();
        for (int start = 0; start < allIds.size(); start += MERGE_BATCH_SIZE) {
            int end = Math.min(start + MERGE_BATCH_SIZE, allIds.size());
            List<DemographicMerged> rows = demographicMergedDao.findCurrentByDemographicNos(
                    new ArrayList<>(allIds.subList(start, end)));
            if (rows != null) {
                for (DemographicMerged row : rows) {
                    if (row != null && row.getDemographicNo() > 0 && row.getMergedTo() > 0) {
                        parents.putIfAbsent(row.getDemographicNo(), row.getMergedTo());
                    }
                }
            }
        }
        return parents;
    }

    private Map<Integer, Demographic> loadDemographicsMap(Set<Integer> demoIds) {
        if (demoIds == null || demoIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Integer> allIds = new ArrayList<>(demoIds);
        int batchSize = DemographicDao.MAX_SEARCH_RESULT_SIZE;
        Map<Integer, Demographic> map = new HashMap<>(allIds.size());
        for (int start = 0; start < allIds.size(); start += batchSize) {
            int end = Math.min(start + batchSize, allIds.size());
            List<Demographic> loaded = demographicDao.getDemographics(new ArrayList<>(allIds.subList(start, end)));
            if (loaded != null) {
                for (Demographic d : loaded) {
                    if (d != null && d.getDemographicNo() != null) {
                        map.put(d.getDemographicNo(), d);
                    }
                }
            }
        }
        return map;
    }

    private StaffSnapshot loadStaffSnapshot(Collection<Integer> programIds) {
        Map<Integer, Set<String>> activeByProgram = new HashMap<>();
        Set<Integer> programsWithAnyStaff = new HashSet<>();
        List<ClinicalProgramStaff> allStaff = staffDao.findByProgramIds(programIds);
        if (allStaff != null && !allStaff.isEmpty()) {
            for (ClinicalProgramStaff member : allStaff) {
                if (member != null && member.getProgramId() != null) {
                    programsWithAnyStaff.add(member.getProgramId());
                    if (member.isActive() && StringUtils.isNotBlank(member.getProviderNo())) {
                        activeByProgram.computeIfAbsent(member.getProgramId(), k -> new HashSet<>())
                                .add(member.getProviderNo().trim());
                    }
                }
            }
        } else {
            // Fallback for mocks that only stub findActiveByProgramIds.
            List<ClinicalProgramStaff> activeStaff = staffDao.findActiveByProgramIds(programIds);
            if (activeStaff != null) {
                for (ClinicalProgramStaff member : activeStaff) {
                    if (member != null && member.getProgramId() != null && StringUtils.isNotBlank(member.getProviderNo())) {
                        programsWithAnyStaff.add(member.getProgramId());
                        activeByProgram.computeIfAbsent(member.getProgramId(), k -> new HashSet<>())
                                .add(member.getProviderNo().trim());
                    }
                }
            }
        }
        return new StaffSnapshot(activeByProgram, programsWithAnyStaff);
    }

    private static final class StaffSnapshot {
        private final Map<Integer, Set<String>> activeByProgram;
        private final Set<Integer> programsWithAnyStaff;

        private StaffSnapshot(Map<Integer, Set<String>> activeByProgram, Set<Integer> programsWithAnyStaff) {
            this.activeByProgram = activeByProgram;
            this.programsWithAnyStaff = programsWithAnyStaff;
        }
    }

    private Integer resolveCanonicalHead(Integer demographicNo) {
        DemographicMergeResolver resolver = new DemographicMergeResolver(demographicMergedDao);
        Integer head = resolver.findHead(demographicNo);
        return (head != null && head > 0) ? head : demographicNo;
    }

    private Set<Integer> resolveMergedDemographicCluster(Integer demographicNo) {
        Set<Integer> cluster = new LinkedHashSet<>();
        cluster.add(demographicNo);
        DemographicMergeResolver resolver = new DemographicMergeResolver(demographicMergedDao);
        Integer head = resolver.findHead(demographicNo);
        int headNo = (head != null && head > 0) ? head : demographicNo;
        cluster.add(headNo);
        List<String> tail = resolver.getTail(headNo);
        if (tail != null) {
            for (String childId : tail) {
                try {
                    int parsed = Integer.parseInt(StringUtils.trimToEmpty(childId));
                    if (parsed > 0) {
                        cluster.add(parsed);
                    }
                } catch (NumberFormatException ignored) {
                    // Skip malformed merge link IDs
                }
            }
        }
        return cluster;
    }

    private String resolveProviderDisplayName(String providerNo, Map<String, String> cache) {
        if (StringUtils.isBlank(providerNo)) {
            return "Unassigned";
        }
        return cache.computeIfAbsent(providerNo, key -> {
            Provider p = providerDao.getProvider(key);
            return p != null ? p.getFormattedName() : key;
        });
    }

    private static String formatPatientName(Demographic demo) {
        if (demo == null) {
            return "Unknown Patient";
        }
        String last = StringUtils.trimToEmpty(demo.getLastName());
        String first = StringUtils.trimToEmpty(demo.getFirstName());
        if (!last.isEmpty() && !first.isEmpty()) {
            return last + ", " + first;
        }
        return !last.isEmpty() ? last : (!first.isEmpty() ? first : "Patient #" + demo.getDemographicNo());
    }
}
