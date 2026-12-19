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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmRoutingService;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

/**
 * Unit tests for {@link HrmRoutingService} and {@link HrmDisplayNameResolver}.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@DisplayName("HRM routing service and display name resolver unit tests")
class HrmRoutingAndDisplayUnitTest {

    @Test
    void shouldUseReadCommittedLockPreserveEightDigitCnoAndClearUnclaimedPlaceholder_whenDelivering() {
        HRMDocumentDao docDao = mock(HRMDocumentDao.class);
        HRMDocumentToProviderDao toProvDao = mock(HRMDocumentToProviderDao.class);
        HrmReportSubClassAssignmentRepository subRepo = mock(HrmReportSubClassAssignmentRepository.class);
        ProviderDao providerDao = mock(ProviderDao.class);
        DemographicDao demoDao = mock(DemographicDao.class);
        DemographicCustDao custDao = mock(DemographicCustDao.class);
        IncomingLabRulesDao rulesDao = mock(IncomingLabRulesDao.class);
        PlatformTransactionManager txMgr = mock(PlatformTransactionManager.class);

        when(txMgr.getTransaction(any(TransactionDefinition.class))).thenReturn(new SimpleTransactionStatus());
        when(docDao.findForUpdate(50)).thenReturn(new HRMDocument());

        Provider npProvider = new Provider();
        npProvider.setProviderNo("999010");
        when(providerDao.getProviderByPractitionerNo("12345678")).thenReturn(npProvider);

        HRMDocumentToProvider existingAuto = new HRMDocumentToProvider();
        existingAuto.setHrmDocumentId(50);
        existingAuto.setProviderNo("999010");
        existingAuto.setMrpDemographicNo(888);
        when(toProvDao.findByHrmDocumentIdAndProviderNoList(50, "999010")).thenReturn(List.of(existingAuto));

        IncomingLabRules forwardRule = mock(IncomingLabRules.class);
        when(forwardRule.getForwardTypeStrings()).thenReturn(List.of("HRM"));
        when(forwardRule.getFrwdProviderNo()).thenReturn("999020");
        when(rulesDao.findCurrentByProviderNo("999010")).thenReturn(List.of(forwardRule));
        when(toProvDao.findByHrmDocumentIdAndProviderNoList(50, "999020")).thenReturn(List.of());

        HRMReport report = mock(HRMReport.class);
        when(report.getDeliverToUserId()).thenReturn("N12345678");
        when(report.getHCN()).thenReturn("");

        HrmRoutingService service = new HrmRoutingService(
                docDao, toProvDao, subRepo, providerDao, demoDao, custDao, rulesDao, txMgr);

        boolean matched = service.deliverToProviders(50, report);

        assertThat(matched).isTrue();
        ArgumentCaptor<TransactionDefinition> defCaptor = ArgumentCaptor.forClass(TransactionDefinition.class);
        verify(txMgr).getTransaction(defCaptor.capture());
        assertThat(defCaptor.getValue().getIsolationLevel())
                .isEqualTo(TransactionDefinition.ISOLATION_READ_COMMITTED);

        verify(docDao).findForUpdate(50);
        verify(toProvDao).deleteByHrmDocumentIdAndProviderNo(50, "-1");
        // Existing automatic-MRP row converted to direct delivery by clearing mrpDemographicNo
        assertThat(existingAuto.getMrpDemographicNo()).isNull();
        verify(toProvDao).merge(existingAuto);

        ArgumentCaptor<HRMDocumentToProvider> persistedCaptor = ArgumentCaptor.forClass(HRMDocumentToProvider.class);
        verify(toProvDao).persist(persistedCaptor.capture());
        assertThat(persistedCaptor.getValue().getProviderNo()).isEqualTo("999020");
        assertThat(persistedCaptor.getValue().getSignedOff()).isEqualTo(0);
        assertThat(persistedCaptor.getValue().getMrpDemographicNo()).isNull();
    }

    @Test
    void shouldValidateQueensResidentProvidersAndSkipBlankDobMatching_whenRouting() {
        HRMDocumentDao docDao = mock(HRMDocumentDao.class);
        HRMDocumentToProviderDao toProvDao = mock(HRMDocumentToProviderDao.class);
        HrmReportSubClassAssignmentRepository subRepo = mock(HrmReportSubClassAssignmentRepository.class);
        ProviderDao providerDao = mock(ProviderDao.class);
        DemographicDao demoDao = mock(DemographicDao.class);
        DemographicCustDao custDao = mock(DemographicCustDao.class);
        IncomingLabRulesDao rulesDao = mock(IncomingLabRulesDao.class);
        PlatformTransactionManager txMgr = mock(PlatformTransactionManager.class);

        when(txMgr.getTransaction(any(TransactionDefinition.class))).thenReturn(new SimpleTransactionStatus());
        when(docDao.findForUpdate(60)).thenReturn(new HRMDocument());

        Demographic patient = new Demographic();
        patient.setDemographicNo(700);
        patient.setProviderNo("999111");
        when(demoDao.searchDemographicByHIN("1234567890")).thenReturn(List.of(patient));

        DemographicCust cust = new DemographicCust();
        cust.setResident("999222");
        cust.setNurse("999999-missing");
        when(custDao.findAllByDemographicNumber(700)).thenReturn(List.of(cust));

        Provider mrp = new Provider();
        mrp.setProviderNo("999111");
        Provider resident = new Provider();
        resident.setProviderNo("999222");
        when(providerDao.getProvider("999111")).thenReturn(mrp);
        when(providerDao.getProvider("999222")).thenReturn(resident);
        when(providerDao.getProvider("999999-missing")).thenReturn(null);

        HRMReport report = mock(HRMReport.class);
        when(report.getDeliverToUserId()).thenReturn("X");
        when(report.getHCN()).thenReturn("1234567890");
        when(report.getDateOfBirthAsString()).thenReturn("");

        String previousTagging = CarlosProperties.getInstance().getProperty("queens_resident_tagging");
        CarlosProperties.getInstance().setProperty("queens_resident_tagging", "yes");
        try {
            HrmRoutingService service = new HrmRoutingService(
                    docDao, toProvDao, subRepo, providerDao, demoDao, custDao, rulesDao, txMgr);

            // Blank DOB must skip demographic matching
            assertThat(service.matchDemographic(report)).isNull();
            // Queens resident tagging adds only verified providers (skipping nonexistent nurse)
            assertThat(service.deliverToProviders(60, report)).isTrue();
            verify(providerDao, never()).getProviderByPractitionerNo(any());
            verify(toProvDao).findByHrmDocumentIdAndProviderNoList(60, "999111");
            verify(toProvDao).findByHrmDocumentIdAndProviderNoList(60, "999222");
            verify(toProvDao, never()).findByHrmDocumentIdAndProviderNoList(60, "999999-missing");
        } finally {
            if (previousTagging == null) {
                CarlosProperties.getInstance().remove("queens_resident_tagging");
            } else {
                CarlosProperties.getInstance().setProperty("queens_resident_tagging", previousTagging);
            }
        }
    }

    @Test
    void shouldPreferActiveSubClassAndPrefixCancelledReports_whenResolvingDisplayName() {
        HRMDocumentSubClass inactiveLowerId = new HRMDocumentSubClass();
        inactiveLowerId.setId(1);
        inactiveLowerId.setSubClass("XR");
        inactiveLowerId.setSubClassDescription("Inactive Older Choice");
        inactiveLowerId.setActive(false);

        HRMDocumentSubClass activeHigherId = new HRMDocumentSubClass();
        activeHigherId.setId(2);
        activeHigherId.setSubClass("CT");
        activeHigherId.setSubClassDescription("Clinician Selected CT");
        activeHigherId.setActive(true);

        HRMDocument doc = new HRMDocument();
        doc.setReportType("Diagnostic Imaging Report");
        doc.setReportStatus("C");
        doc.setAccompanyingSubClasses(Set.of(inactiveLowerId, activeHigherId));

        HrmDisplayNameResolver.ResolvedLabels resolved = HrmDisplayNameResolver.resolve(doc, null);
        assertThat(resolved.displaySubClass()).isEqualTo("Clinician Selected CT");
        assertThat(resolved.displayName()).isEqualTo("(Cancelled) Clinician Selected CT");

        assertThat(HrmDisplayNameResolver.parseCaretOrPlainSubClass("DS^Discharge Summary"))
                .isEqualTo("Discharge Summary");
        assertThat(HrmDisplayNameResolver.parseCaretOrPlainSubClass("Discharge Summary"))
                .isEqualTo("Discharge Summary");
        assertThat(HrmDisplayNameResolver.parseCaretOrPlainSubClass("DS^ "))
                .isEqualTo("DS");
    }
}
