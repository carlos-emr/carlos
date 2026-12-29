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
package io.github.carlos_emr.carlos.billings.ca.bc.privateBilling;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreference;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreferencesDAO;
import io.github.carlos_emr.carlos.clinic.ClinicData;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Unit tests for {@link BcPrivateBillingStatementController} and its immutable statement DTOs.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("billing")
@DisplayName("BcPrivateBillingStatementController unit tests")
class BcPrivateBillingStatementControllerUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private BcPrivateBillingStatementRepository statementRepository;
    private ProviderDao providerDao;
    private DemographicManager demographicManager;
    private BillingPreferencesDAO billingPreferencesDao;
    private BcPayeeAndClinicDisplayResolver payeeAndClinicResolver;
    private ClinicData clinicData;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo loggedInInfo;
    private MockedStatic<CurrentRequest> servletContextMock;
    private MockedStatic<CarlosProperties> propsMock;
    private CarlosProperties carlosProperties;
    private BcPrivateBillingStatementController action;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        statementRepository = mock(BcPrivateBillingStatementRepository.class);
        providerDao = mock(ProviderDao.class);
        demographicManager = mock(DemographicManager.class);
        billingPreferencesDao = mock(BillingPreferencesDAO.class);
        payeeAndClinicResolver = mock(BcPayeeAndClinicDisplayResolver.class);
        clinicData = mock(ClinicData.class);

        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        loggedInInfo = new LoggedInInfo();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);

        servletContextMock = mockStatic(CurrentRequest.class);
        servletContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletContextMock.when(CurrentRequest::getResponse).thenReturn(response);

        carlosProperties = mock(CarlosProperties.class);
        propsMock = mockStatic(CarlosProperties.class);
        propsMock.when(CarlosProperties::getInstance).thenReturn(carlosProperties);
        when(carlosProperties.getProperty("billregion", "")).thenReturn("BC");

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "r", null)).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(eq(loggedInInfo), anyInt())).thenReturn(true);

        action = new BcPrivateBillingStatementController(
                securityInfoManager,
                statementRepository,
                providerDao,
                demographicManager,
                billingPreferencesDao,
                payeeAndClinicResolver) {
            @Override
            protected ClinicData createClinicData() {
                return clinicData;
            }
        };
    }

    @AfterEach
    void tearDown() {
        propsMock.close();
        servletContextMock.close();
    }

    @Test
    void shouldThrowSecurityException_whenBillingReadPrivilegeMissing() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "r", null)).thenReturn(false);

        assertThatThrownBy(() -> action.execute()).isInstanceOf(SecurityException.class);
        verifyNoInteractions(statementRepository);
    }

    @Test
    void shouldReturn404_whenDeploymentProvinceIsNotBc() throws Exception {
        when(carlosProperties.getProperty("billregion", "")).thenReturn("ON");

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(404);
        verifyNoInteractions(statementRepository);
    }

    @Test
    void shouldListEnrichedUnpaidSummaries_whenBcProviderRequestsStatements() throws Exception {
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        provider.setFirstName("FAKE-Jane");
        provider.setLastName("FAKE-Doc");
        when(providerDao.getActiveProviders()).thenReturn(List.of(provider));
        when(statementRepository.findUnpaidSummaries("%")).thenReturn(List.of(
                new BcPrivateBillingSummary(
                        101, "FAKE-DOE, JANE", "999998", "", "", "", "O", 2,
                        new BigDecimal("125.00"), "2026-12-19")));

        assertThat(action.execute()).isEqualTo(BcPrivateBillingStatementController.RESULT_LIST);
        @SuppressWarnings("unchecked")
        List<BcPrivateBillingSummary> bills = (List<BcPrivateBillingSummary>) request.getAttribute("bills");
        assertThat(bills).hasSize(1);
        assertThat(bills.get(0).providerName()).contains("FAKE-Doc");
        assertThat(request.getAttribute("providerId")).isEqualTo("%");
    }

    @Test
    void shouldReturn400_whenPreviewBillIdsMissingOrMalformed() throws Exception {
        request.setParameter("billIds", "not-json");

        assertThat(action.preview()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
    }

    @Test
    void shouldThrowSecurityException_whenPatientRecordAccessDeniedOnPreview() {
        request.setParameter("billIds", "[{\"demographicNumber\":101,\"recipientId\":\"\"}]");
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 101)).thenReturn(false);
        when(payeeAndClinicResolver.resolveClinicDisplay(clinicData))
                .thenReturn(new BcPayeeAndClinicDisplayResolver.ClinicDisplayBlock(
                        false, "", "FAKE Clinic", "123 Main, Vancouver, BC V6B 1A1", "604-555-0100", "604-555-0101"));

        assertThatThrownBy(() -> action.preview()).isInstanceOf(SecurityException.class);
    }

    @Test
    void shouldBuildPrintableStatementPreviewWithTotalsAndRecipient_whenValidBillIdsProvided() throws Exception {
        request.setParameter("billIds", "[{\"demographicNumber\":101,\"recipientId\":\"7\"}]");
        request.setParameter("billToClinic", "false");

        Demographic demo = new Demographic();
        demo.setDemographicNo(101);
        demo.setFirstName("FAKE-Pat");
        demo.setLastName("FAKE-Patient");
        demo.setAddress("100 Test St");
        demo.setCity("Victoria");
        demo.setProvince("BC");
        demo.setPostal("V8W 1A1");
        when(demographicManager.getDemographic(loggedInInfo, 101)).thenReturn(demo);

        Provider provider = new Provider();
        provider.setProviderNo("999998");
        provider.setFirstName("FAKE-Jane");
        provider.setLastName("FAKE-Doc");
        when(providerDao.getProvider("999998")).thenReturn(provider);

        BcPrivateBillingLineItem line = new BcPrivateBillingLineItem(
                5001, 6001, "2026-12-19", "999998", "", "12345RT0001", "00100",
                "FAKE Private Visit", new BigDecimal("5.00"), new BigDecimal("105.00"), new BigDecimal("20.00"), new BigDecimal("15.00"));
        when(statementRepository.findUnpaidLineItems(101, "7", "%")).thenReturn(List.of(line));
        when(statementRepository.findRecipientById(7, 101)).thenReturn(Optional.of(
                new BcPrivateBillingRecipient("7", "FAKE Insurer", "200 Oak St", "Vancouver", "BC", "V6B 2B2")));

        BillingPreference pref = new BillingPreference();
        when(billingPreferencesDao.getUserBillingPreference("999998")).thenReturn(pref);
        when(payeeAndClinicResolver.resolveClinicDisplay(clinicData))
                .thenReturn(new BcPayeeAndClinicDisplayResolver.ClinicDisplayBlock(
                        false, "", "FAKE Clinic", "123 Main, Vancouver, BC V6B 1A1", "604-555-0100", "604-555-0101"));
        when(payeeAndClinicResolver.resolvePayeeInfo(pref, "999998", true)).thenReturn("FAKE Payee");
        when(payeeAndClinicResolver.shouldDisplayClinicInfo("999998")).thenReturn(true);

        assertThat(action.preview()).isEqualTo(BcPrivateBillingStatementController.RESULT_PREVIEW);

        @SuppressWarnings("unchecked")
        List<BcPrivateBillingPreview> previews = (List<BcPrivateBillingPreview>) request.getAttribute("patientBills");
        assertThat(previews).hasSize(1);
        BcPrivateBillingPreview preview = previews.get(0);
        assertThat(preview.demographicNo()).isEqualTo(101);
        assertThat(preview.recipient().name()).isEqualTo("FAKE Insurer");
        assertThat(preview.totals().grandTotal()).isEqualByComparingTo("105.00");
        assertThat(preview.totals().totalGst()).isEqualByComparingTo("5.00");
        assertThat(preview.totals().totalPayments()).isEqualByComparingTo("20.00");
        assertThat(preview.totals().adjustments()).isEqualByComparingTo("15.00");
        assertThat(preview.totals().balance()).isEqualByComparingTo("70.00");
    }
}
