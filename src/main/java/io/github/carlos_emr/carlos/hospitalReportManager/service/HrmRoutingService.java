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
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmSftpConfigDao;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmSftpConfig;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.ObjectProvider;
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

    /**
     * Stored licence types by the college prefix of an addressee: the OLIS names, and for Ontario nurses also
     * the {@code CNOR...} types that the provider record offers.
     */
    private static final Map<Character, Set<String>> LICENCE_TYPES_BY_PREFIX = Map.of(
            'D', Set.of("CPSO", "MDL"),
            'N', Set.of("CNO", "NPL", "CNORNP", "CNORN", "CNORPN"),
            'C', Set.of("CMO", "ML"),
            'M', Set.of("CMO", "ML"),
            'P', Set.of("OCP", "PHL"));

    private static final Logger logger = MiscUtils.getLogger();

    private final HRMDocumentDao hrmDocumentDao;
    private final HRMDocumentToProviderDao hrmDocumentToProviderDao;
    private final HrmReportSubClassAssignmentRepository subClassRepository;
    private final ProviderDao providerDao;
    private final DemographicDao demographicDao;
    private final DemographicCustDao demographicCustDao;
    private final IncomingLabRulesDao incomingLabRulesDao;
    private final PlatformTransactionManager transactionManager;
    private final ObjectProvider<HrmSftpConfigDao> hrmSftpConfigDao;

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
    public HrmRoutingService(
            HRMDocumentDao hrmDocumentDao,
            HRMDocumentToProviderDao hrmDocumentToProviderDao,
            HrmReportSubClassAssignmentRepository subClassRepository,
            ProviderDao providerDao,
            DemographicDao demographicDao,
            DemographicCustDao demographicCustDao,
            IncomingLabRulesDao incomingLabRulesDao,
            PlatformTransactionManager transactionManager) {
        this(hrmDocumentDao, hrmDocumentToProviderDao, subClassRepository, providerDao,
                demographicDao, demographicCustDao, incomingLabRulesDao, transactionManager, null);
    }

    /**
     * Constructs the HRM routing service with an optional lazy {@link HrmSftpConfigDao} provider so
     * non-Ontario and minimal contexts avoid instantiating HRM transport persistence beans.
     *
     * @param hrmDocumentDao           HRMDocumentDao report lock/lookup DAO
     * @param hrmDocumentToProviderDao HRMDocumentToProviderDao provider routing DAO
     * @param subClassRepository       HrmReportSubClassAssignmentRepository subclass assignment repository
     * @param providerDao              ProviderDao practitioner lookup DAO
     * @param demographicDao           DemographicDao patient lookup DAO
     * @param demographicCustDao       DemographicCustDao patient care-team lookup DAO
     * @param incomingLabRulesDao      IncomingLabRulesDao forwarding rules DAO
     * @param transactionManager       PlatformTransactionManager transaction manager
     * @param hrmSftpConfigDao         ObjectProvider&lt;HrmSftpConfigDao&gt; optional lazy HRM config DAO provider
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
            PlatformTransactionManager transactionManager,
            ObjectProvider<HrmSftpConfigDao> hrmSftpConfigDao) {
        this.hrmDocumentDao = Objects.requireNonNull(hrmDocumentDao);
        this.hrmDocumentToProviderDao = Objects.requireNonNull(hrmDocumentToProviderDao);
        this.subClassRepository = Objects.requireNonNull(subClassRepository);
        this.providerDao = Objects.requireNonNull(providerDao);
        this.demographicDao = Objects.requireNonNull(demographicDao);
        this.demographicCustDao = Objects.requireNonNull(demographicCustDao);
        this.incomingLabRulesDao = Objects.requireNonNull(incomingLabRulesDao);
        this.transactionManager = Objects.requireNonNull(transactionManager);
        this.hrmSftpConfigDao = hrmSftpConfigDao;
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
            sub.setSendingFacilityId(truncateColumn(report.getSendingFacilityId(), 50));
            sub.setSubClass(truncateColumn(obs.subClass(), 50));
            sub.setSubClassMnemonic(truncateColumn(obs.mnemonic(), 50));
            sub.setSubClassDescription(truncateColumn(obs.description(), 255));
            sub.setSubClassDateTime(obs.observationTime() == null ? null : obs.observationTime().getTime());
            sub.setActive(first);
            subClassRepository.persist(sub);
            first = false;
        }
    }

    private static String truncateColumn(String value, int maxCodePoints) {
        if (value == null || value.codePointCount(0, value.length()) <= maxCodePoints) {
            return value;
        }
        int endIndex = value.offsetByCodePoints(0, maxCodePoints);
        return value.substring(0, endIndex);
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

            if (HrmUnmatchedProviders.remove(locked, report)) {
                hrmDocumentDao.merge(locked);
            }
            // The unclaimed placeholder goes once a real provider has the report, unless it still stands for
            // the copy of another recipient.
            if (HrmUnmatchedProviders.names(locked).isEmpty()) {
                hrmDocumentToProviderDao.deleteByHrmDocumentIdAndProviderNo(reportId, UNCLAIMED_PROVIDER_NO);
            }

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
     * Puts a new version of a report, unsigned, in the inbox of every provider who held an earlier
     * version. Sign-off belongs to one version, so the rows of the earlier versions are only read. An
     * automatic route keeps its source patient, so it is still withdrawn when that patient changes.
     *
     * @param newVersionId   Integer HRM document ID of the version just stored
     * @param firstVersionId Integer HRM document ID every later version names as its parent
     */
    public void deliverToEarlierHolders(Integer newVersionId, Integer firstVersionId) {
        Set<Integer> earlierVersions = new LinkedHashSet<>();
        earlierVersions.add(firstVersionId);
        for (HRMDocument later : hrmDocumentDao.findChildrenOfParent(firstVersionId)) {
            earlierVersions.add(later.getId());
        }
        earlierVersions.remove(newVersionId);

        Map<String, HRMDocumentToProvider> holders = new LinkedHashMap<>();
        for (Integer version : earlierVersions) {
            for (HRMDocumentToProvider held : hrmDocumentToProviderDao.findByHrmDocumentId(version)) {
                String providerNo = held.getProviderNo() == null ? "" : held.getProviderNo().trim();
                if (!providerNo.isEmpty() && !UNCLAIMED_PROVIDER_NO.equals(providerNo)) {
                    // A provider who was also given the report by hand keeps that independent access.
                    holders.merge(providerNo, held,
                            (known, other) -> known.getMrpDemographicNo() == null ? known : other);
                }
            }
        }

        for (Map.Entry<String, HRMDocumentToProvider> holder : holders.entrySet()) {
            List<HRMDocumentToProvider> existing =
                    hrmDocumentToProviderDao.findByHrmDocumentIdAndProviderNoList(newVersionId, holder.getKey());
            if (existing == null || existing.isEmpty()) {
                HRMDocumentToProvider routing = new HRMDocumentToProvider();
                routing.setHrmDocumentId(newVersionId);
                routing.setProviderNo(holder.getKey());
                routing.setSignedOff(Integer.valueOf(0));
                routing.setViewed(Integer.valueOf(0));
                routing.setMrpDemographicNo(holder.getValue().getMrpDemographicNo());
                hrmDocumentToProviderDao.persist(routing);
            }
        }
    }

    /**
     * Matches an HRM report against patient demographic records using HIN and non-empty DOB,
     * honoring {@code hrm_sftp_config.demo_matching_mode} ({@code FOUR_WAY} vs {@code TWO_WAY})
     * when available in Ontario deployments with fallback to {@code omd_hrm_demo_matching_criteria}
     * (4-way HIN + gender + DOB + legal last name when enabled, else 2-way HIN + DOB). Returns
     * {@code null} when HIN or DOB is blank, when no candidate matches, or when multiple candidates
     * match ambiguously.
     *
     * @param report HRMReport parsed HRM report
     * @return Demographic uniquely matched patient record, or {@code null}
     */
    public Demographic matchDemographic(HRMReport report) {
        return matchDemographic(report, resolveConfiguredDemoMatchingMode());
    }

    /**
     * Matches an HRM report against patient demographic records using an explicit matching mode
     * ({@code "FOUR_WAY"} or {@code "TWO_WAY"}, or {@code null}/blank to fall back to
     * {@code omd_hrm_demo_matching_criteria}).
     *
     * @param report             HRMReport parsed HRM report
     * @param configuredMode     String optional matching mode ({@code "FOUR_WAY"} or {@code "TWO_WAY"})
     * @return Demographic uniquely matched patient record, or {@code null} when unmatched or ambiguous
     */
    public Demographic matchDemographic(HRMReport report, String configuredMode) {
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

        boolean strictFourWay = isStrictFourWayMatching(configuredMode);
        String reportGender = report.getGender();
        String reportLastName = report.getLegalLastName();

        Demographic uniqueMatch = null;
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
            if (uniqueMatch != null
                    && !Objects.equals(uniqueMatch.getDemographicNo(), candidate.getDemographicNo())) {
                // Ambiguous match across distinct patient charts: queue as unmatched rather than misattach.
                return null;
            }
            uniqueMatch = candidate;
        }
        return uniqueMatch;
    }

    /**
     * Resolves whether strict 4-way demographic matching applies for the given configured mode.
     *
     * @param configuredMode String optional {@code hrm_sftp_config.demo_matching_mode} value
     * @return boolean {@code true} for 4-way (HIN + DOB + Gender + Last Name), {@code false} for 2-way (HIN + DOB)
     */
    static boolean isStrictFourWayMatching(String configuredMode) {
        if (configuredMode != null && !configuredMode.isBlank()) {
            String normalized = configuredMode.trim().toUpperCase(java.util.Locale.ROOT);
            if ("TWO_WAY".equals(normalized)) {
                return false;
            }
            if ("FOUR_WAY".equals(normalized)) {
                return true;
            }
        }
        return CarlosProperties.getInstance()
                .getBooleanProperty("omd_hrm_demo_matching_criteria", "true");
    }

    private String resolveConfiguredDemoMatchingMode() {
        if (!CarlosProperties.getInstance().isOntarioBillingRegion()) {
            return null;
        }
        try {
            HrmSftpConfigDao configDao = hrmSftpConfigDao == null ? null : hrmSftpConfigDao.getIfAvailable();
            if (configDao != null) {
                return configDao.findSingleton()
                        .map(HrmSftpConfig::getDemoMatchingMode)
                        .orElse(null);
            }
        } catch (RuntimeException ignored) {
            // Fall back to carlos.properties when transport config DAO is unavailable or uninitialized.
        }
        return null;
    }

    private Set<String> resolveTargetProviders(HRMReport report) {
        Set<String> targets = new LinkedHashSet<>();

        String rawDeliverTo = report.getDeliverToUserId();
        if (rawDeliverTo != null) {
            String deliverTo = rawDeliverTo.trim();
            if (deliverTo.length() >= 2 && deliverTo.length() <= 9) {
                resolveDeliverToProvider(deliverTo, targets);
            }
        }

        if (CarlosProperties.getInstance().isPropertyActive("queens_resident_tagging")) {
            addQueensResidentTaggingProviders(report, targets);
        }
        return targets;
    }

    private void resolveDeliverToProvider(String deliverTo, Set<String> targets) {
        char firstChar = deliverTo.charAt(0);
        boolean hasAuthorityPrefix = Character.isLetter(firstChar);
        String identifier = hasAuthorityPrefix ? deliverTo.substring(1).trim() : deliverTo;
        if (identifier.isEmpty()) {
            return;
        }

        Set<String> addressedTypes = hasAuthorityPrefix
                ? LICENCE_TYPES_BY_PREFIX.getOrDefault(Character.toUpperCase(firstChar), Set.of())
                : Set.of();
        // With this option on, only a record that states the addressed college may receive the report.
        boolean typeMustBeStated = !addressedTypes.isEmpty() && CarlosProperties.getInstance()
                .isPropertyActive("OMD_match_using_OLIS_identifier_type");

        List<Provider> fitting = providerDao.getProvidersByPractitionerNo(identifier).stream()
                .filter(provider -> provider.getProviderNo() != null && !provider.getProviderNo().isBlank())
                .filter(provider -> typeMustBeStated
                        ? statesOneOf(addressedTypes, provider)
                        : !statesAnotherCollege(addressedTypes, provider))
                .toList();
        if (fitting.isEmpty()) {
            // Of the colleges, only the physicians' numbers may have been entered as billing numbers instead.
            if (!typeMustBeStated || Character.toUpperCase(firstChar) == 'D') {
                addUnambiguousOhipProvider(identifier, targets);
            }
            return;
        }

        // A departed provider still receives the report when nobody else fits: forwarding rules may pass it on.
        List<Provider> preferred = preferring(fitting, provider -> "1".equals(provider.getStatus()));
        preferred = preferring(preferred, provider -> statesOneOf(addressedTypes, provider));
        if (preferred.size() == 1) {
            targets.add(preferred.get(0).getProviderNo().trim());
        } else {
            logger.warn("HRM report left unassigned: {} provider records fit the addressed licence number",
                    preferred.size());
        }
    }

    private static List<Provider> preferring(List<Provider> candidates, Predicate<Provider> preference) {
        List<Provider> preferred = candidates.stream().filter(preference).toList();
        return preferred.isEmpty() ? candidates : preferred;
    }

    private static boolean statesOneOf(Set<String> licenceTypes, Provider provider) {
        String stated = provider.getPractitionerNoType();
        return stated != null && licenceTypes.contains(stated.trim().toUpperCase(Locale.ROOT));
    }

    /** A blank type, or one that only this clinic knows, says nothing about the college and rules nobody out. */
    private static boolean statesAnotherCollege(Set<String> addressedTypes, Provider provider) {
        return !addressedTypes.isEmpty()
                && !statesOneOf(addressedTypes, provider)
                && LICENCE_TYPES_BY_PREFIX.values().stream().anyMatch(types -> statesOneOf(types, provider));
    }

    private void addUnambiguousOhipProvider(String ohipOrBillingNo, Set<String> targets) {
        List<Provider> ohipMatches = providerDao.getBillableProvidersByOHIPNo(ohipOrBillingNo);
        if (ohipMatches == null || ohipMatches.isEmpty()) {
            return;
        }
        Set<String> distinctProviderNos = new LinkedHashSet<>();
        for (Provider candidate : ohipMatches) {
            if (candidate != null && candidate.getProviderNo() != null && !candidate.getProviderNo().isBlank()) {
                distinctProviderNos.add(candidate.getProviderNo().trim());
            }
        }
        // Only route when exactly one provider matches; ambiguous matches fall back to unmatchedProviders.
        if (distinctProviderNos.size() == 1) {
            targets.add(distinctProviderNos.iterator().next());
        }
    }

    private void addQueensResidentTaggingProviders(HRMReport report, Set<String> targets) {
        Demographic demo = matchDemographic(report);
        if (demo == null
                && (report.getDateOfBirthAsString() == null || report.getDateOfBirthAsString().isBlank())
                && report.getHCN() != null && !report.getHCN().isBlank()) {
            List<Demographic> candidates = demographicDao.searchDemographicByHIN(report.getHCN().trim());
            if (candidates != null && candidates.size() == 1) {
                demo = candidates.get(0);
            }
        }
        if (demo == null || demo.getDemographicNo() == null) {
            return;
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
