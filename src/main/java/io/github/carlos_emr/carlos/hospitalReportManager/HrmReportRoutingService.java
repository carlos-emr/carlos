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

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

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
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmReportSubClassAssignmentRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;

/**
 * Coordinates HRM accompanying subclass persistence, transactional provider delivery
 * ({@code ISOLATION_READ_COMMITTED} + {@code findForUpdate}), 8-digit CNO / CPSO lookup,
 * Queen's resident tagging with validated {@link DemographicCust} providers,
 * {@link IncomingLabRules} forwarding, and demographic matching.
 *
 * @since 2026-12-18
 */
@Service
public class HrmReportRoutingService {

    private static final String UNCLAIMED_PROVIDER_SENTINEL = "-1";
    private static final String FORWARD_TYPE_HRM = "HRM";

    private final HRMDocumentDao hrmDocumentDao;
    private final HRMDocumentToProviderDao hrmDocumentToProviderDao;
    private final HrmReportSubClassAssignmentRepository subClassRepository;
    private final ProviderDao providerDao;
    private final IncomingLabRulesDao incomingLabRulesDao;
    private final DemographicDao demographicDao;
    private final DemographicCustDao demographicCustDao;
    private final PlatformTransactionManager transactionManager;

    @Autowired
    public HrmReportRoutingService(
            HRMDocumentDao hrmDocumentDao,
            HRMDocumentToProviderDao hrmDocumentToProviderDao,
            HrmReportSubClassAssignmentRepository subClassRepository,
            ProviderDao providerDao,
            IncomingLabRulesDao incomingLabRulesDao,
            DemographicDao demographicDao,
            DemographicCustDao demographicCustDao,
            PlatformTransactionManager transactionManager) {
        this.hrmDocumentDao = hrmDocumentDao;
        this.hrmDocumentToProviderDao = hrmDocumentToProviderDao;
        this.subClassRepository = subClassRepository;
        this.providerDao = providerDao;
        this.incomingLabRulesDao = incomingLabRulesDao;
        this.demographicDao = demographicDao;
        this.demographicCustDao = demographicCustDao;
        this.transactionManager = transactionManager;
    }

    /**
     * Persists accompanying subclass observations for Diagnostic Imaging and Cardio Respiratory reports.
     *
     * @param reportId HRM document ID
     * @param report   parsed HRM report (no-op when {@code null})
     */
    public void persistAccompanyingSubClasses(int reportId, HRMReport report) {
        if (report == null) {
            return;
        }
        String reportClass = report.getFirstReportClass();
        if (!"Diagnostic Imaging Report".equalsIgnoreCase(reportClass)
                && !"Cardio Respiratory Report".equalsIgnoreCase(reportClass)) {
            return;
        }
        List<List<Object>> observations = report.getAccompanyingSubclassList();
        for (int i = 0; i < observations.size(); i++) {
            List<Object> row = observations.get(i);
            HRMDocumentSubClass entity = new HRMDocumentSubClass();
            entity.setHrmDocumentId(reportId);
            entity.setSendingFacilityId(report.getSendingFacilityId());
            entity.setActive(i == 0);
            if (!row.isEmpty() && row.get(0) instanceof String subClass) {
                entity.setSubClass(subClass);
            }
            if (row.size() > 1 && row.get(1) instanceof String mnemonic) {
                entity.setSubClassMnemonic(mnemonic);
            }
            if (row.size() > 2 && row.get(2) instanceof String desc) {
                entity.setSubClassDescription(desc);
            }
            if (row.size() > 3 && row.get(3) instanceof Date obsDate) {
                entity.setSubClassDateTime(obsDate);
            }
            subClassRepository.persist(entity);
        }
    }

    /**
     * Routes an HRM report to matched recipient provider(s), Queen's resident-tagged team members,
     * and active {@code HRM} incoming-lab forwarding targets inside an explicit
     * {@code ISOLATION_READ_COMMITTED} transaction.
     *
     * @param reportId HRM document ID
     * @param report   parsed HRM report (returns {@code false} when {@code null})
     * @return {@code true} if at least one recipient provider was matched
     */
    public boolean routeToProviders(int reportId, HRMReport report) {
        if (report == null) {
            return false;
        }
        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        txTemplate.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        Boolean matched = txTemplate.execute(status -> routeToProvidersInTransaction(reportId, report));
        return Boolean.TRUE.equals(matched);
    }

    private boolean routeToProvidersInTransaction(int reportId, HRMReport report) {
        HRMDocument locked = hrmDocumentDao.findForUpdate(reportId);
        if (locked == null) {
            throw new IllegalArgumentException("HRM report does not exist");
        }

        Set<String> targetProviderNos = new LinkedHashSet<>();

        // Direct practitioner lookup: preserve full 8-digit CNO / 6-digit CPSO after 1-char prefix.
        String deliverToUserId = report.getDeliverToUserId();
        String directProviderNo = null;
        if (deliverToUserId != null && deliverToUserId.length() >= 2) {
            String stripped = deliverToUserId.substring(1);
            Provider matchedProvider = providerDao.getProviderByPractitionerNo(stripped);
            if (matchedProvider != null && matchedProvider.getProviderNo() != null) {
                directProviderNo = matchedProvider.getProviderNo();
                targetProviderNos.add(directProviderNo);
            }
        }

        // Queen's resident tagging with DemographicCust provider validation.
        if (CarlosProperties.getInstance().isPropertyActive("queens_resident_tagging")
                && report.getHCN() != null && !report.getHCN().isBlank()) {
            addQueensResidentTargets(report.getHCN(), directProviderNo, targetProviderNos);
        }

        if (targetProviderNos.isEmpty()) {
            return false;
        }

        // Remove stale unclaimed "-1" placeholder now that real provider(s) are assigned.
        hrmDocumentToProviderDao.deleteByHrmDocumentIdAndProviderNo(reportId, UNCLAIMED_PROVIDER_SENTINEL);

        for (String providerNo : targetProviderNos) {
            assignDirectProvider(reportId, providerNo);
            applyHrmForwardingRules(reportId, providerNo);
        }
        return true;
    }

    private void addQueensResidentTargets(
            String hcn, String directProviderNo, Set<String> targetProviderNos) {
        List<Demographic> matches = demographicDao.searchDemographicByHIN(hcn);
        if (matches == null || matches.isEmpty()) {
            return;
        }
        Demographic demo = matches.get(0);
        if (demo == null) {
            return;
        }
        Provider mrp = demo.getProvider();
        if (mrp != null && mrp.getProviderNo() != null
                && !mrp.getProviderNo().equals(directProviderNo)) {
            targetProviderNos.add(mrp.getProviderNo());
        }
        if (demo.getDemographicNo() == null) {
            return;
        }
        List<DemographicCust> custRows = demographicCustDao.findAllByDemographicNumber(demo.getDemographicNo());
        if (custRows == null) {
            return;
        }
        for (DemographicCust cust : custRows) {
            if (cust == null) {
                continue;
            }
            addValidatedProviderIfPresent(cust.getMidwife(), targetProviderNos);
            addValidatedProviderIfPresent(cust.getNurse(), targetProviderNos);
            addValidatedProviderIfPresent(cust.getResident(), targetProviderNos);
        }
    }

    private void addValidatedProviderIfPresent(String candidateProviderNo, Set<String> targetProviderNos) {
        if (candidateProviderNo == null || candidateProviderNo.isBlank()) {
            return;
        }
        String trimmed = candidateProviderNo.trim();
        if (providerDao.getProvider(trimmed) != null) {
            targetProviderNos.add(trimmed);
        }
    }

    private void assignDirectProvider(int reportId, String providerNo) {
        List<HRMDocumentToProvider> existing =
                hrmDocumentToProviderDao.findByHrmDocumentIdAndProviderNoList(reportId, providerNo);
        if (existing == null || existing.isEmpty()) {
            HRMDocumentToProvider link = new HRMDocumentToProvider();
            link.setHrmDocumentId(reportId);
            link.setProviderNo(providerNo);
            link.setSignedOff(0);
            link.setViewed(0);
            link.setMrpDemographicNo(null);
            hrmDocumentToProviderDao.merge(link);
            return;
        }
        for (HRMDocumentToProvider row : existing) {
            if (row.getMrpDemographicNo() != null) {
                row.setMrpDemographicNo(null);
                hrmDocumentToProviderDao.merge(row);
            }
        }
    }

    private void applyHrmForwardingRules(int reportId, String providerNo) {
        List<IncomingLabRules> rules = incomingLabRulesDao.findCurrentByProviderNo(providerNo);
        if (rules == null) {
            return;
        }
        for (IncomingLabRules rule : rules) {
            if (rule == null || rule.getFrwdProviderNo() == null || rule.getFrwdProviderNo().isBlank()) {
                continue;
            }
            List<String> forwardTypes = rule.getForwardTypeStrings();
            if (forwardTypes == null || !forwardTypes.contains(FORWARD_TYPE_HRM)) {
                continue;
            }
            String forwardTo = rule.getFrwdProviderNo().trim();
            List<HRMDocumentToProvider> existing =
                    hrmDocumentToProviderDao.findByHrmDocumentIdAndProviderNoList(reportId, forwardTo);
            if (existing == null || existing.isEmpty()) {
                HRMDocumentToProvider forwarded = new HRMDocumentToProvider();
                forwarded.setHrmDocumentId(reportId);
                forwarded.setProviderNo(forwardTo);
                forwarded.setSignedOff(0);
                forwarded.setViewed(0);
                forwarded.setMrpDemographicNo(null);
                hrmDocumentToProviderDao.persist(forwarded);
            } else {
                for (HRMDocumentToProvider row : existing) {
                    if (row.getMrpDemographicNo() != null) {
                        row.setMrpDemographicNo(null);
                        hrmDocumentToProviderDao.merge(row);
                    }
                }
            }
        }
    }

    /**
     * Matches patient demographics against the report's HCN and non-empty DOB (with optional
     * 4-way gender + last-name matching when {@code omd_hrm_demo_matching_criteria} is active).
     *
     * @param report parsed HRM report
     * @return matching demographics (empty when HCN or DOB is blank)
     */
    public List<Demographic> findMatchingDemographics(HRMReport report) {
        if (report == null) {
            return Collections.emptyList();
        }
        String hcn = report.getHCN();
        String dob = report.getDateOfBirthAsString();
        if (hcn == null || hcn.isBlank() || dob == null || dob.isBlank()) {
            return Collections.emptyList();
        }
        List<Demographic> candidates = demographicDao.searchDemographicByHIN(hcn);
        if (candidates == null || candidates.isEmpty()) {
            return Collections.emptyList();
        }
        boolean fourWay = CarlosProperties.getInstance().isPropertyActive("omd_hrm_demo_matching_criteria");
        String reportGender = report.getGender();
        String reportLastName = report.getLegalLastName();

        List<Demographic> matched = new ArrayList<>();
        for (Demographic demo : candidates) {
            if (demo == null) {
                continue;
            }
            String demoDob = formatDemographicDob(demo);
            if (!dob.equalsIgnoreCase(demoDob)) {
                continue;
            }
            if (fourWay) {
                if (reportGender == null || demo.getSex() == null
                        || !reportGender.equalsIgnoreCase(demo.getSex())) {
                    continue;
                }
                if (reportLastName == null || demo.getLastName() == null
                        || !reportLastName.equalsIgnoreCase(demo.getLastName())) {
                    continue;
                }
            }
            matched.add(demo);
        }
        return matched;
    }

    private static String formatDemographicDob(Demographic demo) {
        String year = demo.getYearOfBirth();
        String month = demo.getMonthOfBirth();
        String day = demo.getDateOfBirth();
        if (year == null || year.isBlank() || month == null || month.isBlank() || day == null || day.isBlank()) {
            return "";
        }
        return year.trim() + "-" + padTwo(month.trim()) + "-" + padTwo(day.trim());
    }

    private static String padTwo(String value) {
        return value.length() == 1 ? "0" + value : value;
    }
}
