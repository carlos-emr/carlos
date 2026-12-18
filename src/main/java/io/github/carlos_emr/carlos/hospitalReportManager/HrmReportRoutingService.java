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
package io.github.carlos_emr.carlos.hospitalReportManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.IncomingLabRulesDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.commn.model.IncomingLabRules;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmDocumentSubClassDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import org.apache.commons.lang3.StringUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Clean-room routing service for HRM subclass persistence, transactional provider inbox delivery,
 * and demographic matching.
 *
 * @since 2026-12-18
 */
public class HrmReportRoutingService {

    private static final String HRM_FORWARD_TYPE = "HRM";
    private static final String QUEENS_RESIDENT_TAGGING_PROP = "queens_resident_tagging";
    private static final String DEMO_MATCHING_CRITERIA_PROP = "omd_hrm_demo_matching_criteria";

    private final Supplier<HRMDocumentDao> documentDaoSupplier;
    private final Supplier<HRMDocumentToProviderDao> documentToProviderDaoSupplier;
    private final Supplier<HRMDocumentToDemographicDao> documentToDemographicDaoSupplier;
    private final Supplier<HrmDocumentSubClassDao> documentSubClassDaoSupplier;
    private final Supplier<ProviderDao> providerDaoSupplier;
    private final Supplier<IncomingLabRulesDao> incomingLabRulesDaoSupplier;
    private final Supplier<DemographicDao> demographicDaoSupplier;
    private final Supplier<DemographicCustDao> demographicCustDaoSupplier;
    private final Supplier<PlatformTransactionManager> transactionManagerSupplier;

    public HrmReportRoutingService(
            Supplier<HRMDocumentDao> documentDaoSupplier,
            Supplier<HRMDocumentToProviderDao> documentToProviderDaoSupplier,
            Supplier<HRMDocumentToDemographicDao> documentToDemographicDaoSupplier,
            Supplier<HrmDocumentSubClassDao> documentSubClassDaoSupplier,
            Supplier<ProviderDao> providerDaoSupplier,
            Supplier<IncomingLabRulesDao> incomingLabRulesDaoSupplier,
            Supplier<DemographicDao> demographicDaoSupplier,
            Supplier<DemographicCustDao> demographicCustDaoSupplier,
            Supplier<PlatformTransactionManager> transactionManagerSupplier) {
        this.documentDaoSupplier = documentDaoSupplier;
        this.documentToProviderDaoSupplier = documentToProviderDaoSupplier;
        this.documentToDemographicDaoSupplier = documentToDemographicDaoSupplier;
        this.documentSubClassDaoSupplier = documentSubClassDaoSupplier;
        this.providerDaoSupplier = providerDaoSupplier;
        this.incomingLabRulesDaoSupplier = incomingLabRulesDaoSupplier;
        this.demographicDaoSupplier = demographicDaoSupplier;
        this.demographicCustDaoSupplier = demographicCustDaoSupplier;
        this.transactionManagerSupplier = transactionManagerSupplier;
    }

    /**
     * Persists accompanying subclass observations for Diagnostic Imaging and Cardio Respiratory reports.
     *
     * @param report parsed HRM report (nullable)
     * @param reportId HRM document primary key
     */
    public void routeReportToSubClass(HRMReport report, Integer reportId) {
        if (report == null) {
            return;
        }
        if (!HrmDisplayNameResolver.isImagingOrCardioClass(report.getFirstReportClass())) {
            return;
        }
        List<List<Object>> observations = report.getAccompanyingSubclassList();
        if (observations == null || observations.isEmpty()) {
            return;
        }
        HrmDocumentSubClassDao subClassDao = documentSubClassDaoSupplier.get();
        String sendingFacility = report.getSendingFacilityId();
        for (int i = 0; i < observations.size(); i++) {
            List<Object> entry = observations.get(i);
            if (entry == null) {
                continue;
            }
            HRMDocumentSubClass row = new HRMDocumentSubClass();
            row.setHrmDocumentId(reportId);
            row.setSendingFacilityId(sendingFacility);
            row.setActive(i == 0);
            row.setSubClass(entry.size() > 0 && entry.get(0) != null ? entry.get(0).toString() : null);
            row.setSubClassMnemonic(entry.size() > 1 && entry.get(1) != null ? entry.get(1).toString() : null);
            row.setSubClassDescription(entry.size() > 2 && entry.get(2) != null ? entry.get(2).toString() : null);
            row.setSubClassDateTime(entry.size() > 3 && entry.get(3) instanceof Date date ? date : null);
            subClassDao.persist(row);
        }
    }

    /**
     * Routes an HRM report to its recipient provider(s) under a pessimistic write lock on the
     * {@link HRMDocument} row, applying Queen's resident tagging, {@code mrpDemographicNo}
     * direct-delivery promotion, and one-hop {@code HRM} incoming-lab forwarding rules.
     *
     * @param report parsed HRM report
     * @param reportId HRM document primary key
     * @return {@code true} iff at least one recipient provider was matched
     */
    public boolean routeReportToProvider(HRMReport report, Integer reportId) {
        if (report == null) {
            return false;
        }
        TransactionTemplate txTemplate = new TransactionTemplate(transactionManagerSupplier.get());
        Boolean matched = txTemplate.execute(status -> routeReportToProviderLocked(report, reportId));
        return Boolean.TRUE.equals(matched);
    }

    /**
     * Routes a report directly to a single provider without transaction management.
     *
     * @param reportId HRM document primary key
     * @param providerNo recipient provider number
     */
    public void routeReportToProvider(Integer reportId, String providerNo) {
        HRMDocumentToProvider row = new HRMDocumentToProvider();
        row.setHrmDocumentId(reportId);
        row.setProviderNo(providerNo);
        documentToProviderDaoSupplier.get().merge(row);
    }

    /**
     * Links an HRM document to a patient demographic record.
     *
     * @param reportId HRM document primary key
     * @param demographicNo patient demographic primary key
     */
    public void routeReportToDemographic(Integer reportId, Integer demographicNo) {
        HRMDocumentToDemographic link = new HRMDocumentToDemographic();
        link.setHrmDocumentId(reportId);
        link.setDemographicNo(demographicNo);
        link.setTimeAssigned(new Date());
        documentToDemographicDaoSupplier.get().merge(link);
    }

    /**
     * Matches candidate patient demographics for an HRM report using either 4-way
     * (HIN + gender + DOB + last name) or 2-way (HIN + DOB) matching controlled by
     * {@code omd_hrm_demo_matching_criteria}.
     *
     * @param report parsed HRM report
     * @return matched patient demographics, never {@code null}
     */
    public List<Demographic> matchDemographics(HRMReport report) {
        if (report == null || StringUtils.isBlank(report.getHCN())) {
            return Collections.emptyList();
        }
        List<Demographic> candidates = demographicDaoSupplier.get().searchDemographicByHIN(report.getHCN());
        if (candidates == null || candidates.isEmpty()) {
            return Collections.emptyList();
        }
        boolean fourWay = CarlosProperties.getInstance().isPropertyActive(DEMO_MATCHING_CRITERIA_PROP);
        String reportDob = StringUtils.trimToEmpty(report.getDateOfBirthAsString());
        String reportGender = StringUtils.trimToEmpty(report.getGender());
        String reportLastName = StringUtils.trimToEmpty(report.getLegalLastName());

        List<Demographic> matches = new ArrayList<>();
        for (Demographic candidate : candidates) {
            if (candidate == null) {
                continue;
            }
            String candidateDob = StringUtils.trimToEmpty(candidate.getBirthDayAsString());
            if (!reportDob.equalsIgnoreCase(candidateDob)) {
                continue;
            }
            if (fourWay) {
                String candidateGender = StringUtils.trimToEmpty(candidate.getSex());
                String candidateLastName = StringUtils.trimToEmpty(candidate.getLastName());
                if (!reportGender.equalsIgnoreCase(candidateGender)
                        || !reportLastName.equalsIgnoreCase(candidateLastName)) {
                    continue;
                }
            }
            matches.add(candidate);
        }
        return matches;
    }

    private boolean routeReportToProviderLocked(HRMReport report, Integer reportId) {
        HRMDocumentDao documentDao = documentDaoSupplier.get();
        HRMDocument lockedDocument = documentDao.findForUpdate(reportId);
        if (lockedDocument == null) {
            throw new IllegalArgumentException("HRM report does not exist");
        }

        Set<String> targetProviderNos = resolveTargetProviders(report);
        if (targetProviderNos.isEmpty()) {
            return false;
        }

        HRMDocumentToProviderDao toProviderDao = documentToProviderDaoSupplier.get();
        IncomingLabRulesDao rulesDao = incomingLabRulesDaoSupplier.get();

        for (String providerNo : targetProviderNos) {
            deliverDirectAndPromote(toProviderDao, reportId, providerNo);
            applyHrmForwardingRules(toProviderDao, rulesDao, reportId, providerNo);
        }
        return true;
    }

    private Set<String> resolveTargetProviders(HRMReport report) {
        Set<String> providerNos = new LinkedHashSet<>();

        String deliverToUserId = report.getDeliverToUserId();
        if (deliverToUserId != null && deliverToUserId.length() >= 2) {
            // Strip only the 1-character regulatory prefix (e.g., C/D/N) so 8-digit CNO IDs stay intact (#6928).
            String practitionerNo = deliverToUserId.substring(1);
            Provider matched = providerDaoSupplier.get().getProviderByPractitionerNo(practitionerNo);
            if (matched != null && StringUtils.isNotBlank(matched.getProviderNo())) {
                providerNos.add(matched.getProviderNo());
            }
        }

        if (CarlosProperties.getInstance().isPropertyActive(QUEENS_RESIDENT_TAGGING_PROP)
                && StringUtils.isNotBlank(report.getHCN())) {
            addQueensResidentTaggingProviders(report.getHCN(), providerNos);
        }
        return providerNos;
    }

    private void addQueensResidentTaggingProviders(String hcn, Set<String> providerNos) {
        List<Demographic> demographics = demographicDaoSupplier.get().searchDemographicByHIN(hcn);
        if (demographics == null || demographics.isEmpty()) {
            return;
        }
        Demographic demo = demographics.get(0);
        if (demo == null) {
            return;
        }
        Provider mrp = demo.getProvider();
        if (mrp != null && StringUtils.isNotBlank(mrp.getProviderNo())) {
            providerNos.add(mrp.getProviderNo());
        }
        if (demo.getDemographicNo() != null) {
            List<DemographicCust> custRecords =
                    demographicCustDaoSupplier.get().findAllByDemographicNumber(demo.getDemographicNo());
            if (custRecords != null) {
                for (DemographicCust cust : custRecords) {
                    if (cust == null) {
                        continue;
                    }
                    addIfNotBlank(providerNos, cust.getMidwife());
                    addIfNotBlank(providerNos, cust.getNurse());
                    addIfNotBlank(providerNos, cust.getResident());
                }
            }
        }
    }

    private static void addIfNotBlank(Set<String> target, String providerNo) {
        if (StringUtils.isNotBlank(providerNo)) {
            target.add(providerNo);
        }
    }

    private static void deliverDirectAndPromote(
            HRMDocumentToProviderDao toProviderDao,
            Integer reportId,
            String providerNo) {
        List<HRMDocumentToProvider> existing =
                toProviderDao.findByHrmDocumentIdAndProviderNoList(reportId, providerNo);
        if (existing == null || existing.isEmpty()) {
            HRMDocumentToProvider row = new HRMDocumentToProvider();
            row.setHrmDocumentId(reportId);
            row.setProviderNo(providerNo);
            row.setSignedOff(0);
            row.setMrpDemographicNo(null);
            toProviderDao.merge(row);
            return;
        }
        for (HRMDocumentToProvider row : existing) {
            if (row != null && row.getMrpDemographicNo() != null) {
                row.setMrpDemographicNo(null);
                toProviderDao.merge(row);
            }
        }
    }

    private static void applyHrmForwardingRules(
            HRMDocumentToProviderDao toProviderDao,
            IncomingLabRulesDao rulesDao,
            Integer reportId,
            String providerNo) {
        List<IncomingLabRules> rules = rulesDao.findCurrentByProviderNo(providerNo);
        if (rules == null || rules.isEmpty()) {
            return;
        }
        for (IncomingLabRules rule : rules) {
            if (rule == null || StringUtils.isBlank(rule.getFrwdProviderNo())) {
                continue;
            }
            List<String> forwardTypes = rule.getForwardTypeStrings();
            if (forwardTypes == null || !forwardTypes.contains(HRM_FORWARD_TYPE)) {
                continue;
            }
            String forwardedProviderNo = rule.getFrwdProviderNo();
            List<HRMDocumentToProvider> existing =
                    toProviderDao.findByHrmDocumentIdAndProviderNoList(reportId, forwardedProviderNo);
            if (existing == null || existing.isEmpty()) {
                HRMDocumentToProvider forwarded = new HRMDocumentToProvider();
                forwarded.setHrmDocumentId(reportId);
                forwarded.setProviderNo(forwardedProviderNo);
                forwarded.setSignedOff(0);
                forwarded.setMrpDemographicNo(null);
                toProviderDao.persist(forwarded);
            } else {
                for (HRMDocumentToProvider row : existing) {
                    if (row != null && row.getMrpDemographicNo() != null) {
                        row.setMrpDemographicNo(null);
                        toProviderDao.merge(row);
                    }
                }
            }
        }
    }
}
