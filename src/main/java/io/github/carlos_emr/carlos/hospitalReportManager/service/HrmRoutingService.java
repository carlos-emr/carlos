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
package io.github.carlos_emr.carlos.hospitalReportManager.service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.IncomingLabRulesDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.commn.model.IncomingLabRules;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmReportSubClassAssignmentRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Clean-room Hospital Report Manager (HRM) ingestion routing service handling
 * accompanying-subclass persistence, non-empty-DOB patient matching, and transactional
 * {@code ISOLATION_READ_COMMITTED} provider delivery with 8-digit CNO / 6-digit CPSO
 * lookup, {@code queens_resident_tagging}, stale {@code "-1"} cleanup, and
 * {@link IncomingLabRules} {@code "HRM"} forwarding.
 *
 * @since 2026-12-19
 */
@Service
public class HrmRoutingService {

    private static final String UNCLAIMED_PROVIDER_NO = "-1";
    private static final String FORWARD_TYPE_HRM = "HRM";

    private final HRMDocumentDao hrmDocumentDao;
    private final HRMDocumentToProviderDao hrmDocumentToProviderDao;
    private final HrmReportSubClassAssignmentRepository subClassRepository;
    private final ProviderDao providerDao;
    private final DemographicDao demographicDao;
    private final DemographicCustDao demographicCustDao;
    private final IncomingLabRulesDao incomingLabRulesDao;
    private final PlatformTransactionManager transactionManager;

    /**
     * Constructs the HRM routing service with its required persistence and transaction collaborators.
     *
     * @param hrmDocumentDao           HRMDocumentDao report lock/lookup DAO
     * @param hrmDocumentToProviderDao HRMDocumentToProviderDao provider routing DAO
     * @param subClassRepository       HrmReportSubClassAssignmentRepository subclass assignment repository
     * @param providerDao              ProviderDao practitioner lookup DAO
     * @param demographicDao           DemographicDao patient lookup DAO
     * @param demographicCustDao       DemographicCustDao patient care-team lookup DAO
     * @param incomingLabRulesDao      IncomingLabRulesDao forwarding rules DAO
     * @param transactionManager       PlatformTransactionManager transaction manager
     */
    @Autowired
    public HrmRoutingService(
            HRMDocumentDao hrmDocumentDao,
            HRMDocumentToProviderDao hrmDocumentToProviderDao,
            HrmReportSubClassAssignmentRepository subClassRepository,
            ProviderDao providerDao,
            DemographicDao demographicDao,
            DemographicCustDao demographicCustDao,
            IncomingLabRulesDao incomingLabRulesDao,
            PlatformTransactionManager transactionManager) {
        this.hrmDocumentDao = Objects.requireNonNull(hrmDocumentDao);
        this.hrmDocumentToProviderDao = Objects.requireNonNull(hrmDocumentToProviderDao);
        this.subClassRepository = Objects.requireNonNull(subClassRepository);
        this.providerDao = Objects.requireNonNull(providerDao);
        this.demographicDao = Objects.requireNonNull(demographicDao);
        this.demographicCustDao = Objects.requireNonNull(demographicCustDao);
        this.incomingLabRulesDao = Objects.requireNonNull(incomingLabRulesDao);
        this.transactionManager = Objects.requireNonNull(transactionManager);
    }

    /**
     * Persists accompanying {@link HRMDocumentSubClass} rows for Diagnostic Imaging or
     * Cardio Respiratory reports, marking only the first entry active.
     *
     * @param documentId Integer owning HRM document ID
     * @param report     HRMReport parsed HRM report (no-op when {@code null})
     */
    public void persistSubClasses(Integer documentId, HRMReport report) {
        if (documentId == null || report == null) {
            return;
        }
        String reportClass = report.getFirstReportClass();
        if (!"Diagnostic Imaging Report".equalsIgnoreCase(reportClass)
                && !"Cardio Respiratory Report".equalsIgnoreCase(reportClass)) {
            return;
        }
        List<HRMReport.AccompanyingObservation> observations = report.getAccompanyingObservations();
        boolean first = true;
        for (HRMReport.AccompanyingObservation obs : observations) {
            HRMDocumentSubClass sub = new HRMDocumentSubClass();
            sub.setHrmDocumentId(documentId);
            sub.setSendingFacilityId(report.getSendingFacilityId());
            sub.setSubClass(obs.subClass());
            sub.setSubClassMnemonic(obs.mnemonic());
            sub.setSubClassDescription(obs.description());
            sub.setSubClassDateTime(obs.observationTime() == null ? null : obs.observationTime().getTime());
            sub.setActive(first);
            subClassRepository.persist(sub);
            first = false;
        }
    }

    /**
     * Routes an HRM report to matching recipient providers inside an
     * {@link TransactionDefinition#ISOLATION_READ_COMMITTED} transaction while holding
     * a pessimistic row lock via {@link HRMDocumentDao#findForUpdate(int)}.
     *
     * @param reportId Integer HRM document ID
     * @param report   HRMReport parsed report ({@code null} returns {@code false})
     * @return boolean {@code true} iff at least one recipient provider was matched
     * @throws IllegalArgumentException if the locked HRM document does not exist
     */
    public boolean deliverToProviders(Integer reportId, HRMReport report) {
        if (reportId == null || report == null) {
            return false;
        }
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);

        Boolean matched = template.execute(status -> {
            HRMDocument locked = hrmDocumentDao.findForUpdate(reportId.intValue());
            if (locked == null) {
                throw new IllegalArgumentException("HRM report does not exist");
            }

            Set<String> targetProviders = resolveTargetProviders(report);
            if (targetProviders.isEmpty()) {
                return Boolean.FALSE;
            }

            // Clear stale unclaimed placeholder once real provider delivery succeeds.
            hrmDocumentToProviderDao.deleteByHrmDocumentIdAndProviderNo(reportId, UNCLAIMED_PROVIDER_NO);

            Set<String> deliveredOrForwarded = new LinkedHashSet<>();
            for (String providerNo : targetProviders) {
                upsertDirectRouting(reportId, providerNo);
                deliveredOrForwarded.add(providerNo);
                applyHrmForwardingRules(reportId, providerNo, deliveredOrForwarded);
            }
            return Boolean.TRUE;
        });

        return Boolean.TRUE.equals(matched);
    }

    /**
     * Matches an HRM report against patient demographic records using HIN and non-empty DOB,
     * honoring {@code omd_hrm_demo_matching_criteria} (4-way HIN + gender + DOB + legal last
     * name when enabled, else 2-way HIN + DOB). Returns {@code null} when HIN or DOB is blank
     * or when no unique match exists.
     *
     * @param report HRMReport parsed HRM report
     * @return Demographic matched patient record, or {@code null}
     */
    public Demographic matchDemographic(HRMReport report) {
        if (report == null) {
            return null;
        }
        String hcn = report.getHCN();
        String dob = report.getDateOfBirthAsString();
        if (hcn == null || hcn.isBlank() || dob == null || dob.isBlank()) {
            return null;
        }

        List<Demographic> candidates = demographicDao.searchDemographicByHIN(hcn.trim());
        if (candidates == null || candidates.isEmpty()) {
            return null;
        }

        boolean strictFourWay = CarlosProperties.getInstance()
                .getBooleanProperty("omd_hrm_demo_matching_criteria", "true");
        String reportGender = report.getGender();
        String reportLastName = report.getLegalLastName();

        for (Demographic candidate : candidates) {
            if (candidate == null) {
                continue;
            }
            String candidateDob = candidate.getFormattedDob();
            if (candidateDob == null || !dob.equalsIgnoreCase(candidateDob.trim())) {
                continue;
            }
            if (strictFourWay) {
                if (reportGender == null
                        || candidate.getSex() == null
                        || !reportGender.trim().equalsIgnoreCase(candidate.getSex().trim())) {
                    continue;
                }
                if (reportLastName == null
                        || candidate.getLastName() == null
                        || !reportLastName.trim().equalsIgnoreCase(candidate.getLastName().trim())) {
                    continue;
                }
            }
            return candidate;
        }
        return null;
    }

    private Set<String> resolveTargetProviders(HRMReport report) {
        Set<String> targets = new LinkedHashSet<>();

        String deliverToUserId = report.getDeliverToUserId();
        if (deliverToUserId != null && deliverToUserId.length() >= 2) {
            String practitionerNo = deliverToUserId.substring(1).trim();
            if (!practitionerNo.isEmpty()) {
                Provider recipient = providerDao.getProviderByPractitionerNo(practitionerNo);
                if (recipient != null && recipient.getProviderNo() != null && !recipient.getProviderNo().isBlank()) {
                    targets.add(recipient.getProviderNo());
                }
            }
        }

        if (CarlosProperties.getInstance().isPropertyActive("queens_resident_tagging")) {
            addQueensResidentTaggingProviders(report, targets);
        }
        return targets;
    }

    private void addQueensResidentTaggingProviders(HRMReport report, Set<String> targets) {
        String hcn = report.getHCN();
        if (hcn == null || hcn.isBlank()) {
            return;
        }
        List<Demographic> matches = demographicDao.searchDemographicByHIN(hcn.trim());
        if (matches == null || matches.isEmpty()) {
            return;
        }
        for (Demographic demo : matches) {
            if (demo == null || demo.getDemographicNo() == null) {
                continue;
            }
            addVerifiedProvider(demo.getProviderNo(), targets);
            List<DemographicCust> custRows =
                    demographicCustDao.findAllByDemographicNumber(demo.getDemographicNo().intValue());
            if (custRows != null) {
                for (DemographicCust cust : custRows) {
                    if (cust == null) {
                        continue;
                    }
                    addVerifiedProvider(cust.getMidwife(), targets);
                    addVerifiedProvider(cust.getNurse(), targets);
                    addVerifiedProvider(cust.getResident(), targets);
                }
            }
        }
    }

    private void addVerifiedProvider(String candidateProviderNo, Set<String> targets) {
        if (candidateProviderNo == null || candidateProviderNo.isBlank()) {
            return;
        }
        String trimmed = candidateProviderNo.trim();
        if (targets.contains(trimmed)) {
            return;
        }
        Provider existing = providerDao.getProvider(trimmed);
        if (existing != null && existing.getProviderNo() != null && !existing.getProviderNo().isBlank()) {
            targets.add(existing.getProviderNo());
        }
    }

    private void upsertDirectRouting(Integer reportId, String providerNo) {
        List<HRMDocumentToProvider> existingRows =
                hrmDocumentToProviderDao.findByHrmDocumentIdAndProviderNoList(reportId, providerNo);
        if (existingRows == null || existingRows.isEmpty()) {
            HRMDocumentToProvider routing = new HRMDocumentToProvider();
            routing.setHrmDocumentId(reportId);
            routing.setProviderNo(providerNo);
            routing.setSignedOff(Integer.valueOf(0));
            routing.setViewed(Integer.valueOf(0));
            routing.setMrpDemographicNo(null);
            hrmDocumentToProviderDao.persist(routing);
            return;
        }
        for (HRMDocumentToProvider existing : existingRows) {
            if (existing != null && existing.getMrpDemographicNo() != null) {
                existing.setMrpDemographicNo(null);
                hrmDocumentToProviderDao.merge(existing);
            }
        }
    }

    private void applyHrmForwardingRules(
            Integer reportId, String sourceProviderNo, Set<String> deliveredOrForwarded) {
        List<IncomingLabRules> rules = incomingLabRulesDao.findCurrentByProviderNo(sourceProviderNo);
        if (rules == null || rules.isEmpty()) {
            return;
        }
        for (IncomingLabRules rule : rules) {
            if (rule == null) {
                continue;
            }
            List<String> forwardTypes = rule.getForwardTypeStrings();
            if (forwardTypes == null || !forwardTypes.contains(FORWARD_TYPE_HRM)) {
                continue;
            }
            String forwardProvider = rule.getFrwdProviderNo();
            if (forwardProvider == null || forwardProvider.isBlank()) {
                continue;
            }
            String trimmedForward = forwardProvider.trim();
            if (deliveredOrForwarded.add(trimmedForward)) {
                upsertDirectRouting(reportId, trimmedForward);
            }
        }
    }
}
