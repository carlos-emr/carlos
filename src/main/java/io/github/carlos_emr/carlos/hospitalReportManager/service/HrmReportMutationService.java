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
package io.github.carlos_emr.carlos.hospitalReportManager.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentCommentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmFacilitySubClassRuleRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmReportSubClassAssignmentRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentComment;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HrmFacilitySubClassRule;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmReportMutationOutcome.AssignedProviderSummary;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.function.Function;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Executes all 12 inline Hospital Report Manager (HRM) viewer mutations inside explicit
 * {@link TransactionDefinition#ISOLATION_READ_COMMITTED} transactions after acquiring a
 * {@link HRMDocumentDao#findForUpdate(int)} lock and verifying {@link HRMReportAccess}
 * inside the lock. Each change writes its audit row in the same transaction ({@link HrmReportAudit}).
 *
 * @since 2026-12-19
 */
@Service
public class HrmReportMutationService {

    private static final Logger logger = MiscUtils.getLogger();
    private static final String DATE_TIME_PATTERN = "yyyy-MM-dd HH:mm:ss";
    private static final String MSG_INVALID_REPORT = "Invalid HRM report identifier";
    private static final String MSG_REPORT_NOT_FOUND = "HRM report not found";
    private static final String MSG_ACCESS_DENIED = "Access denied";
    private static final String MSG_MUTATION_FAILED = "Unable to update HRM report";

    private final SecurityInfoManager securityInfoManager;
    private final HRMDocumentDao hrmDocumentDao;
    private final HRMDocumentToDemographicDao hrmDocumentToDemographicDao;
    private final HRMDocumentToProviderDao hrmDocumentToProviderDao;
    private final HRMDocumentCommentDao hrmDocumentCommentDao;
    private final HRMCategoryDao hrmCategoryDao;
    private final HrmReportSubClassAssignmentRepository subClassAssignmentRepository;
    private final HrmFacilitySubClassRuleRepository facilitySubClassRuleRepository;
    private final DemographicDao demographicDao;
    private final ProviderDao providerDao;
    private final HrmProviderRoutingService hrmProviderRoutingService;
    private final MrpRoutingService mrpRoutingService;
    private final PlatformTransactionManager transactionManager;
    private final HrmReportAudit audit;

    /**
     * Constructs the mutation service with injected repositories, services, and transaction manager.
     */
    @Autowired
    public HrmReportMutationService(
            SecurityInfoManager securityInfoManager,
            HRMDocumentDao hrmDocumentDao,
            HRMDocumentToDemographicDao hrmDocumentToDemographicDao,
            HRMDocumentToProviderDao hrmDocumentToProviderDao,
            HRMDocumentCommentDao hrmDocumentCommentDao,
            HRMCategoryDao hrmCategoryDao,
            HrmReportSubClassAssignmentRepository subClassAssignmentRepository,
            HrmFacilitySubClassRuleRepository facilitySubClassRuleRepository,
            DemographicDao demographicDao,
            ProviderDao providerDao,
            HrmProviderRoutingService hrmProviderRoutingService,
            MrpRoutingService mrpRoutingService,
            PlatformTransactionManager transactionManager) {
        this.securityInfoManager = securityInfoManager;
        this.hrmDocumentDao = hrmDocumentDao;
        this.hrmDocumentToDemographicDao = hrmDocumentToDemographicDao;
        this.hrmDocumentToProviderDao = hrmDocumentToProviderDao;
        this.hrmDocumentCommentDao = hrmDocumentCommentDao;
        this.hrmCategoryDao = hrmCategoryDao;
        this.subClassAssignmentRepository = subClassAssignmentRepository;
        this.facilitySubClassRuleRepository = facilitySubClassRuleRepository;
        this.demographicDao = demographicDao;
        this.providerDao = providerDao;
        this.hrmProviderRoutingService = hrmProviderRoutingService;
        this.mrpRoutingService = mrpRoutingService;
        this.transactionManager = transactionManager;
        this.audit = new HrmReportAudit(hrmDocumentToDemographicDao, hrmDocumentToProviderDao, hrmDocumentDao);
    }

    /**
     * Records or revokes sign-off for the signed-in provider on one HRM report.
     */
    public HrmReportMutationOutcome signOff(
            LoggedInInfo actor, String[] reportIdValues, String[] signedOffValues) {
        if (reportIdValues == null || reportIdValues.length != 1
                || signedOffValues == null || signedOffValues.length != 1) {
            return HrmReportMutationOutcome.failSignOff(400, "Invalid sign-off request parameters");
        }
        Integer reportId = parsePositiveInt(reportIdValues[0]);
        Integer signedOff = parseZeroOrOne(signedOffValues[0]);
        if (reportId == null || signedOff == null) {
            return HrmReportMutationOutcome.failSignOff(400, "Invalid sign-off parameters");
        }
        String providerNo = actor != null ? actor.getLoggedInProviderNo() : null;
        if (providerNo == null || providerNo.isBlank()) {
            return HrmReportMutationOutcome.failSignOff(403, MSG_ACCESS_DENIED);
        }
        return runLocked(actor, reportId.intValue(), true, locked -> {
            // A sign-off belongs to the version the provider reviewed. The Inbox leaves out the versions
            // it replaces, so they are not signed here: that would record a review nobody made.
            boolean signing = signedOff.intValue() == 1;
            int cleared = audit.recordRouting(actor, signing ? LogConst.REVIEWED : LogConst.UPDATE, reportId.intValue(),
                    signing ? "signed off" : "sign-off withdrawn",
                    () -> hrmProviderRoutingService.setSignedOff(
                            reportId.intValue(), providerNo, signedOff.intValue(), new Date()));
            return HrmReportMutationOutcome.okSignOff(cleared);
        });
    }

    /**
     * Routes the report to an existing provider and applies forwarding rules.
     */
    public HrmReportMutationOutcome assignProvider(
            LoggedInInfo actor, String rawReportId, String rawProviderNo) {
        Integer reportId = parsePositiveInt(rawReportId);
        String providerNo = rawProviderNo == null ? "" : rawProviderNo.trim();
        if (reportId == null || providerNo.isEmpty()) {
            return HrmReportMutationOutcome.fail(400, "Invalid report or provider identifier");
        }
        if (providerDao == null || providerDao.getProvider(providerNo) == null) {
            return HrmReportMutationOutcome.fail(400, "Provider not found");
        }
        String actorProviderNo = actor != null ? actor.getLoggedInProviderNo() : null;
        return runLocked(actor, reportId.intValue(), false, locked -> {
            audit.recordRouting(actor, LogConst.UPDATE, reportId.intValue(), "provider " + providerNo + " assigned",
                    () -> hrmProviderRoutingService.assignProvider(reportId.intValue(), providerNo, actorProviderNo));
            return providersUpdated(locked, reportId.intValue());
        });
    }

    /**
     * Takes the report off the unclaimed list when no provider needs the copy of a recipient CARLOS does not know.
     */
    public HrmReportMutationOutcome dismissUnknownRecipients(LoggedInInfo actor, String rawReportId) {
        Integer reportId = parsePositiveInt(rawReportId);
        if (reportId == null) {
            return HrmReportMutationOutcome.fail(400, MSG_INVALID_REPORT);
        }
        return runLocked(actor, reportId.intValue(), false, locked ->
                audit.recordRouting(actor, LogConst.UPDATE, reportId.intValue(), "unknown recipients dismissed",
                        () -> hrmProviderRoutingService.dismissUnknownRecipients(reportId.intValue())
                                ? providersUpdated(locked, reportId.intValue())
                                : HrmReportMutationOutcome.fail(400, "Assign the report to a provider first")));
    }

    private HrmReportMutationOutcome providersUpdated(HRMDocument locked, int reportId) {
        return HrmReportMutationOutcome.okProvidersUpdated(
                loadAssignedProviderSummaries(reportId), !HrmUnmatchedProviders.names(locked).isEmpty());
    }

    /**
     * Bulk-deletes a provider routing row under document lock and inserts an unclaimed
     * {@code "-1"} placeholder row if no routing rows remain (#6928 W2B-D10-06).
     */
    public HrmReportMutationOutcome removeProvider(LoggedInInfo actor, String rawMappingId) {
        Integer mappingId = parsePositiveInt(rawMappingId);
        if (mappingId == null) {
            return HrmReportMutationOutcome.fail(400, "Invalid provider mapping identifier");
        }
        HRMDocumentToProvider initialMapping = hrmDocumentToProviderDao.find(mappingId.intValue());
        if (initialMapping == null || initialMapping.getHrmDocumentId() == null) {
            return HrmReportMutationOutcome.fail(403, MSG_ACCESS_DENIED);
        }
        int reportId = initialMapping.getHrmDocumentId().intValue();
        return runLocked(actor, reportId, false, locked -> {
            HRMDocumentToProvider verifiedMapping = hrmDocumentToProviderDao.find(mappingId.intValue());
            if (verifiedMapping == null
                    || !Integer.valueOf(reportId).equals(verifiedMapping.getHrmDocumentId())) {
                return HrmReportMutationOutcome.fail(403, MSG_ACCESS_DENIED);
            }
            return audit.recordRouting(actor, LogConst.UPDATE, reportId,
                    "provider " + verifiedMapping.getProviderNo() + " removed",
                    () -> removeRoute(locked, reportId, mappingId));
        });
    }

    private HrmReportMutationOutcome removeRoute(HRMDocument locked, int reportId, Integer mappingId) {
        hrmDocumentToProviderDao.deleteByRoutingId(mappingId);
        List<HRMDocumentToProvider> remaining = hrmDocumentToProviderDao.findByHrmDocumentId(reportId);
        if (remaining == null || remaining.isEmpty()) {
            HRMDocumentToProvider unclaimed = new HRMDocumentToProvider();
            unclaimed.setHrmDocumentId(reportId);
            unclaimed.setProviderNo(HrmProviderRoutingService.UNCLAIMED_PROVIDER_NO);
            unclaimed.setSignedOff(0);
            unclaimed.setViewed(0);
            hrmDocumentToProviderDao.persist(unclaimed);
        }
        return providersUpdated(locked, reportId);
    }

    /**
     * Links the report to an authorized, existing patient and reconciles MRP routing atomically.
     */
    public HrmReportMutationOutcome assignDemographic(
            LoggedInInfo actor, String rawReportId, String rawDemographicNo) {
        Integer reportId = parsePositiveInt(rawReportId);
        Integer patientId = parsePositiveInt(rawDemographicNo);
        if (reportId == null || patientId == null) {
            return HrmReportMutationOutcome.fail(400, "Invalid report or patient identifier");
        }
        if (!HRMReportAccess.mayReadPatient(securityInfoManager, actor, patientId.intValue())) {
            return HrmReportMutationOutcome.fail(403, MSG_ACCESS_DENIED);
        }
        Demographic demographic = demographicDao != null ? demographicDao.getDemographicById(patientId) : null;
        if (demographic == null) {
            return HrmReportMutationOutcome.fail(400, "Patient not found");
        }
        String actorProviderNo = actor != null ? actor.getLoggedInProviderNo() : null;
        return runLocked(actor, reportId.intValue(), false, locked -> {
            if (!HRMReportAccess.mayReadPatient(securityInfoManager, actor, patientId.intValue())) {
                return HrmReportMutationOutcome.fail(403, MSG_ACCESS_DENIED);
            }
            boolean mrpRouted = audit.recordFiling(actor, reportId.intValue(), patientId, () -> {
                hrmDocumentToDemographicDao.deleteByHrmDocumentId(reportId);
                HRMDocumentToDemographic link = new HRMDocumentToDemographic();
                link.setHrmDocumentId(reportId);
                link.setDemographicNo(patientId);
                link.setTimeAssigned(new Date());
                hrmDocumentToDemographicDao.merge(link);
                return mrpRoutingService != null
                        && mrpRoutingService.routeMatchedHrmToMrp(
                                reportId.intValue(), patientId, actorProviderNo);
            });
            List<AssignedProviderSummary> providers = loadAssignedProviderSummaries(reportId.intValue());
            return HrmReportMutationOutcome.okDemographicAssigned(mrpRouted, providers);
        });
    }

    /**
     * Unlinks the report from all patients and reconciles MRP routing atomically.
     */
    public HrmReportMutationOutcome removeDemographic(LoggedInInfo actor, String rawReportId) {
        Integer reportId = parsePositiveInt(rawReportId);
        if (reportId == null) {
            return HrmReportMutationOutcome.fail(400, MSG_INVALID_REPORT);
        }
        String actorProviderNo = actor != null ? actor.getLoggedInProviderNo() : null;
        return runLocked(actor, reportId.intValue(), false, locked -> {
            audit.recordFiling(actor, reportId.intValue(), null, () -> {
                hrmDocumentToDemographicDao.deleteByHrmDocumentId(reportId);
                return mrpRoutingService != null
                        && mrpRoutingService.routeMatchedHrmToMrp(reportId.intValue(), null, actorProviderNo);
            });
            List<AssignedProviderSummary> providers = loadAssignedProviderSummaries(reportId.intValue());
            return HrmReportMutationOutcome.okDemographicRemoved(providers);
        });
    }

    /**
     * Activates one owned subclass assignment after verifying ownership under document lock.
     */
    public HrmReportMutationOutcome makeActiveSubClass(
            LoggedInInfo actor, String rawReportId, String rawSubClassId) {
        Integer reportId = parsePositiveInt(rawReportId);
        Integer subClassId = parsePositiveInt(rawSubClassId);
        if (reportId == null || subClassId == null) {
            return HrmReportMutationOutcome.fail(400, "Invalid report or subclass identifier");
        }
        if (subClassAssignmentRepository == null) {
            return HrmReportMutationOutcome.fail(500, MSG_MUTATION_FAILED);
        }
        return runLocked(actor, reportId.intValue(), false, locked -> {
            HRMDocumentSubClass target = subClassAssignmentRepository.find(subClassId.intValue());
            if (target == null || !Integer.valueOf(reportId).equals(target.getHrmDocumentId())) {
                return HrmReportMutationOutcome.fail(400, "Subclass assignment not found");
            }
            List<HRMDocumentSubClass> previous = subClassAssignmentRepository.findActiveByDocumentId(reportId);
            String detail = "active subclass before: " + previous.stream().map(HRMDocumentSubClass::getId).toList()
                    + "; after: " + subClassId;
            // The category stored on arrival came from the first sub-class. A category that a person chose stays.
            Integer category = locked.getHrmCategoryId();
            boolean mapped = category != null
                    && previous.stream().anyMatch(former -> category.equals(mappedCategoryId(locked, former)));
            Integer newCategory = mapped ? mappedCategoryId(locked, target) : category;
            subClassAssignmentRepository.deactivateAllForDocument(reportId);
            try {
                subClassAssignmentRepository.refresh(target);
            } catch (RuntimeException ignored) {
                // Detached or mock instances do not require persistence-context refresh.
            }
            target.setActive(true);
            subClassAssignmentRepository.merge(target);
            if (!Objects.equals(category, newCategory)) {
                locked.setHrmCategoryId(newCategory);
                hrmDocumentDao.merge(locked);
                detail += "; category before: " + category + "; after: " + (newCategory == null ? "none" : newCategory);
            }
            audit.recordUpdate(actor, reportId.intValue(), detail);
            return HrmReportMutationOutcome.ok();
        });
    }

    /** The clinic's category for a sub-class of the report, or {@code null} when none is mapped. */
    private Integer mappedCategoryId(HRMDocument report, HRMDocumentSubClass subClass) {
        if (facilitySubClassRuleRepository == null) {
            return null;
        }
        HrmFacilitySubClassRule rule = facilitySubClassRuleRepository.findApplicable(
                report.getClassName(), subClass.getSubClass(), report.getSourceFacility(), subClass.getSubClassMnemonic());
        return rule == null || rule.getHrmCategory() == null ? null : rule.getHrmCategory().getId();
    }

    /**
     * Detaches a report from its parent/sibling group, safely handling zero and self-parent
     * links and promoting a remaining child when detaching a root. The report is marked, since
     * lists would otherwise still group the two by the report number they share. Locks root and
     * all child reports in ascending ID order and verifies read authorization on every affected report.
     */
    public HrmReportMutationOutcome makeIndependent(LoggedInInfo actor, String rawReportId) {
        Integer reportId = parsePositiveInt(rawReportId);
        if (reportId == null) {
            return HrmReportMutationOutcome.fail(400, MSG_INVALID_REPORT);
        }
        int id = reportId.intValue();
        try {
            TransactionTemplate tx = new TransactionTemplate(transactionManager);
            tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
            HrmReportMutationOutcome outcome = tx.execute(status -> {
                java.util.TreeSet<Integer> idsToLock = new java.util.TreeSet<>();
                idsToLock.add(reportId);
                List<HRMDocument> initialChildren = hrmDocumentDao.findChildrenOfParent(reportId);
                if (initialChildren != null) {
                    for (HRMDocument child : initialChildren) {
                        if (child != null && child.getId() != null && child.getId().intValue() != id) {
                            idsToLock.add(child.getId());
                        }
                    }
                }
                java.util.Map<Integer, HRMDocument> lockedDocs = new java.util.LinkedHashMap<>();
                for (Integer targetId : idsToLock) {
                    HRMDocument lockedDoc = hrmDocumentDao.findForUpdate(targetId.intValue());
                    if (lockedDoc != null) {
                        lockedDocs.put(targetId, lockedDoc);
                    }
                }
                HRMDocument locked = lockedDocs.get(reportId);
                if (locked == null) {
                    status.setRollbackOnly();
                    return HrmReportMutationOutcome.fail(400, MSG_REPORT_NOT_FOUND);
                }
                if (!HRMReportAccess.mayReadReport(
                        securityInfoManager, hrmDocumentToDemographicDao, actor, id)) {
                    status.setRollbackOnly();
                    return HrmReportMutationOutcome.fail(403, MSG_ACCESS_DENIED);
                }
                locked.setIndependent(true);
                Integer parent = locked.getParentReport();
                if (parent != null && parent.intValue() > 0 && parent.intValue() != id) {
                    locked.setParentReport(null);
                    hrmDocumentDao.merge(locked);
                    audit.recordUpdate(actor, id, "made independent; original report before: " + parent);
                    return HrmReportMutationOutcome.ok();
                }
                List<HRMDocument> postLockChildren = hrmDocumentDao.findChildrenOfParent(reportId);
                List<HRMDocument> remainingChildren = new ArrayList<>();
                if (postLockChildren != null) {
                    for (HRMDocument child : postLockChildren) {
                        if (child == null || child.getId() == null || child.getId().intValue() == id) {
                            continue;
                        }
                        Integer childId = child.getId();
                        HRMDocument lockedChild = lockedDocs.get(childId);
                        if (lockedChild == null) {
                            lockedChild = hrmDocumentDao.findForUpdate(childId.intValue());
                            if (lockedChild == null) {
                                continue;
                            }
                            lockedDocs.put(childId, lockedChild);
                        }
                        if (!HRMReportAccess.mayReadReport(
                                securityInfoManager, hrmDocumentToDemographicDao, actor, childId.intValue())) {
                            status.setRollbackOnly();
                            return HrmReportMutationOutcome.fail(403, MSG_ACCESS_DENIED);
                        }
                        remainingChildren.add(lockedChild);
                    }
                }
                locked.setParentReport(null);
                hrmDocumentDao.merge(locked);
                audit.recordUpdate(actor, id, "made independent; original report before: none");
                if (!remainingChildren.isEmpty()) {
                    HRMDocument newRoot = remainingChildren.get(0);
                    newRoot.setParentReport(null);
                    hrmDocumentDao.merge(newRoot);
                    Integer newRootId = newRoot.getId();
                    audit.recordUpdate(actor, newRootId, "original report before: " + id + "; after: none");
                    for (int i = 1; i < remainingChildren.size(); i++) {
                        HRMDocument sibling = remainingChildren.get(i);
                        sibling.setParentReport(newRootId);
                        hrmDocumentDao.merge(sibling);
                        audit.recordUpdate(actor, sibling.getId(),
                                "original report before: " + id + "; after: " + newRootId);
                    }
                }
                return HrmReportMutationOutcome.ok();
            });
            return outcome != null ? outcome : HrmReportMutationOutcome.fail(500, MSG_MUTATION_FAILED);
        } catch (RuntimeException failure) {
            logger.error("HRM report mutation failed: {}", LogSafe.exceptionTrace(failure));
            return HrmReportMutationOutcome.fail(500, MSG_MUTATION_FAILED);
        }
    }

    /**
     * Updates the report description after enforcing the 255 Unicode code-point column limit.
     */
    public HrmReportMutationOutcome setDescription(
            LoggedInInfo actor, String rawReportId, String rawDescription, Locale locale) {
        Integer reportId = parsePositiveInt(rawReportId);
        if (reportId == null) {
            return HrmReportMutationOutcome.fail(400, MSG_INVALID_REPORT);
        }
        String description = rawDescription == null ? "" : rawDescription;
        if (!HRMDocument.fitsDescriptionColumn(description)) {
            Locale effectiveLocale = locale != null ? locale : Locale.ENGLISH;
            String tooLong = ResourceBundle.getBundle("oscarResources", effectiveLocale)
                    .getString("dms.error.descriptionTooLong");
            return HrmReportMutationOutcome.fail(400, tooLong);
        }
        return runLocked(actor, reportId.intValue(), false, locked -> {
            String previous = locked.getDescription() == null ? "" : locked.getDescription();
            locked.setDescription(description);
            hrmDocumentDao.merge(locked);
            audit.recordUpdate(actor, reportId.intValue(), "description before: " + previous + "; after: " + description);
            return HrmReportMutationOutcome.ok();
        });
    }

    /**
     * Adds a non-blank comment raw (un-escaped) under document lock (#6928 MED1-D10-07).
     */
    public HrmReportMutationOutcome addComment(
            LoggedInInfo actor, String rawReportId, String rawComment) {
        Integer reportId = parsePositiveInt(rawReportId);
        if (reportId == null) {
            return HrmReportMutationOutcome.fail(400, MSG_INVALID_REPORT);
        }
        if (rawComment == null || rawComment.isBlank()) {
            return HrmReportMutationOutcome.fail(400, "Comment cannot be empty");
        }
        String providerNo = actor != null ? actor.getLoggedInProviderNo() : null;
        return runLocked(actor, reportId.intValue(), false, locked -> {
            HRMDocumentComment comment = new HRMDocumentComment();
            comment.setHrmDocumentId(reportId);
            comment.setProviderNo(providerNo);
            comment.setComment(rawComment);
            comment.setCommentTime(new Date());
            comment.setDeleted(Boolean.FALSE);
            hrmDocumentCommentDao.persist(comment);
            audit.recordUpdate(actor, reportId.intValue(), "comment " + comment.getId() + " added");
            return HrmReportMutationOutcome.ok();
        });
    }

    /**
     * Soft-deletes a comment by ID after acquiring its owning report lock and verifying access.
     */
    public HrmReportMutationOutcome deleteComment(LoggedInInfo actor, String rawCommentId) {
        Integer commentId = parsePositiveInt(rawCommentId);
        if (commentId == null) {
            return HrmReportMutationOutcome.fail(400, "Invalid comment identifier");
        }
        HRMDocumentComment initialComment = hrmDocumentCommentDao.find(commentId.intValue());
        if (initialComment == null || initialComment.getHrmDocumentId() == null) {
            return HrmReportMutationOutcome.fail(403, MSG_ACCESS_DENIED);
        }
        int reportId = initialComment.getHrmDocumentId().intValue();
        return runLocked(actor, reportId, false, locked -> {
            HRMDocumentComment verified = hrmDocumentCommentDao.find(commentId.intValue());
            if (verified == null || !Integer.valueOf(reportId).equals(verified.getHrmDocumentId())) {
                return HrmReportMutationOutcome.fail(403, MSG_ACCESS_DENIED);
            }
            verified.setDeleted(Boolean.TRUE);
            hrmDocumentCommentDao.merge(verified);
            audit.recordUpdate(actor, reportId, "comment " + commentId + " deleted");
            return HrmReportMutationOutcome.ok();
        });
    }

    /**
     * Updates the report category after validating both report and category existence under lock.
     */
    public HrmReportMutationOutcome updateCategory(
            LoggedInInfo actor, String rawReportId, String rawCategoryId) {
        Integer reportId = parsePositiveInt(rawReportId);
        Integer categoryId = parsePositiveInt(rawCategoryId);
        if (reportId == null || categoryId == null) {
            return HrmReportMutationOutcome.fail(400, "Invalid report or category identifier");
        }
        return runLocked(actor, reportId.intValue(), false, locked -> {
            HRMCategory category = hrmCategoryDao != null ? hrmCategoryDao.find(categoryId.intValue()) : null;
            if (category == null) {
                return HrmReportMutationOutcome.fail(400, "HRM category not found");
            }
            Integer previous = locked.getHrmCategoryId();
            locked.setHrmCategoryId(categoryId);
            hrmDocumentDao.merge(locked);
            audit.recordUpdate(actor, reportId.intValue(),
                    "category before: " + (previous == null ? "none" : previous) + "; after: " + categoryId);
            return HrmReportMutationOutcome.ok();
        });
    }

    private HrmReportMutationOutcome runLocked(
            LoggedInInfo actor,
            int reportId,
            boolean signOffShape,
            Function<HRMDocument, HrmReportMutationOutcome> action) {
        try {
            TransactionTemplate tx = new TransactionTemplate(transactionManager);
            tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
            HrmReportMutationOutcome outcome = tx.execute(status -> {
                HRMDocument locked = hrmDocumentDao.findForUpdate(reportId);
                if (locked == null) {
                    status.setRollbackOnly();
                    return signOffShape
                            ? HrmReportMutationOutcome.failSignOff(400, MSG_REPORT_NOT_FOUND)
                            : HrmReportMutationOutcome.fail(400, MSG_REPORT_NOT_FOUND);
                }
                if (!HRMReportAccess.mayReadReport(
                        securityInfoManager, hrmDocumentToDemographicDao, actor, reportId)) {
                    status.setRollbackOnly();
                    return signOffShape
                            ? HrmReportMutationOutcome.failSignOff(403, MSG_ACCESS_DENIED)
                            : HrmReportMutationOutcome.fail(403, MSG_ACCESS_DENIED);
                }
                HrmReportMutationOutcome result = action.apply(locked);
                if (result == null || !result.success()) {
                    status.setRollbackOnly();
                }
                return result;
            });
            if (outcome == null) {
                return signOffShape
                        ? HrmReportMutationOutcome.failSignOff(500, MSG_MUTATION_FAILED)
                        : HrmReportMutationOutcome.fail(500, MSG_MUTATION_FAILED);
            }
            return outcome;
        } catch (RuntimeException failure) {
            logger.error("HRM report mutation failed: {}", LogSafe.exceptionTrace(failure));
            return signOffShape
                    ? HrmReportMutationOutcome.failSignOff(500, MSG_MUTATION_FAILED)
                    : HrmReportMutationOutcome.fail(500, MSG_MUTATION_FAILED);
        }
    }

    private List<AssignedProviderSummary> loadAssignedProviderSummaries(int reportId) {
        List<HRMDocumentToProvider> rows = hrmDocumentToProviderDao.findByHrmDocumentId(reportId);
        List<AssignedProviderSummary> summaries = new ArrayList<>();
        if (rows == null) {
            return summaries;
        }
        SimpleDateFormat fmt = new SimpleDateFormat(DATE_TIME_PATTERN, Locale.ROOT);
        for (HRMDocumentToProvider row : rows) {
            if (row == null || HrmProviderRoutingService.UNCLAIMED_PROVIDER_NO.equals(row.getProviderNo())) {
                continue;
            }
            String name = resolveProviderName(row.getProviderNo());
            boolean signed = Integer.valueOf(1).equals(row.getSignedOff());
            String ts = row.getSignedOffTimestamp() != null ? fmt.format(row.getSignedOffTimestamp()) : "";
            summaries.add(new AssignedProviderSummary(
                    row.getId() != null ? row.getId().intValue() : 0,
                    name,
                    signed,
                    ts));
        }
        return summaries;
    }

    private String resolveProviderName(String providerNo) {
        if (providerNo == null || providerNo.isBlank()) {
            return "";
        }
        if (providerDao != null) {
            Provider provider = providerDao.getProvider(providerNo);
            if (provider != null && provider.getFullName() != null && !provider.getFullName().isBlank()) {
                return provider.getFullName().trim();
            }
        }
        return providerNo;
    }

    private static Integer parsePositiveInt(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        try {
            int parsed = Integer.parseInt(trimmed);
            return parsed > 0 ? Integer.valueOf(parsed) : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static Integer parseZeroOrOne(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if ("0".equals(trimmed)) {
            return Integer.valueOf(0);
        }
        if ("1".equals(trimmed)) {
            return Integer.valueOf(1);
        }
        return null;
    }
}
