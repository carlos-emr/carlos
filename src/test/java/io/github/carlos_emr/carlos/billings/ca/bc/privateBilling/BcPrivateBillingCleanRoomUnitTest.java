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
package io.github.carlos_emr.carlos.billings.ca.bc.privateBilling;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.Vector;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.bc.administration.GstReport;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreference;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreferencesDAO;
import io.github.carlos_emr.carlos.clinic.ClinicData;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.DateRange;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Clean-room unit and JSP render tests for Batch 8b2 Cluster 1:
 * {@link BcPrivateBillingStatement2Action}, {@link BcPrivateBillingStatementRepository},
 * {@link BcPayeeAndClinicDisplayResolver}, {@link GstReport}, {@code viewStatement.jsp},
 * and {@code printPreview.jsp}.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("cleanroom")
@DisplayName("Batch 8b2 BC Private Billing, GstReport, and Payee/Clinic Display Clean-Room Tests")
class BcPrivateBillingCleanRoomUnitTest extends CarlosUnitTestBase {

    @Test
    void shouldRefuseWithoutBillingPrivilege_inListAndPreviewModes() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        BcPrivateBillingStatementRepository repo = mock(BcPrivateBillingStatementRepository.class);
        BcPrivateBillingStatement2Action action = new BcPrivateBillingStatement2Action(
                security, repo, mock(ProviderDao.class), mock(DemographicManager.class),
                mock(BillingPreferencesDAO.class), mock(BcPayeeAndClinicDisplayResolver.class));

        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        LoggedInInfo actor = mock(LoggedInInfo.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        when(security.hasPrivilege(eq(actor), eq("_billing"), eq("r"), isNull())).thenReturn(false);

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(request);
            struts.when(ServletActionContext::getResponse).thenReturn(response);

            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
            assertThatThrownBy(action::preview).isInstanceOf(SecurityException.class);
            verifyNoInteractions(repo);
        }
    }

    @Test
    void shouldReturn404_whenDeploymentIsNotBc() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        BcPrivateBillingStatementRepository repo = mock(BcPrivateBillingStatementRepository.class);
        BcPrivateBillingStatement2Action action = new BcPrivateBillingStatement2Action(
                security, repo, mock(ProviderDao.class), mock(DemographicManager.class),
                mock(BillingPreferencesDAO.class), mock(BcPayeeAndClinicDisplayResolver.class));

        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        LoggedInInfo actor = mock(LoggedInInfo.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        when(security.hasPrivilege(eq(actor), eq("_billing"), eq("r"), isNull())).thenReturn(true);

        CarlosProperties props = mock(CarlosProperties.class);
        when(props.getProperty("billregion", "")).thenReturn("ON");

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class);
             MockedStatic<CarlosProperties> config = mockStatic(CarlosProperties.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(request);
            struts.when(ServletActionContext::getResponse).thenReturn(response);
            config.when(CarlosProperties::getInstance).thenReturn(props);

            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(404);
            verifyNoInteractions(repo);
        }
    }

    @Test
    void shouldPopulateStatementListAndNormalizeProviderFilter_inBcDeployment() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        BcPrivateBillingStatementRepository repo = mock(BcPrivateBillingStatementRepository.class);
        ProviderDao providerDao = mock(ProviderDao.class);
        BcPrivateBillingStatement2Action action = new BcPrivateBillingStatement2Action(
                security, repo, providerDao, mock(DemographicManager.class),
                mock(BillingPreferencesDAO.class), mock(BcPayeeAndClinicDisplayResolver.class));

        Provider provider = new Provider();
        provider.setProviderNo("999998");
        provider.setFirstName("FAKE");
        provider.setLastName("Doctor");
        when(providerDao.getActiveProviders()).thenReturn(List.of(provider));
        when(repo.findUnpaidSummaries("%")).thenReturn(List.of(
                new BcPrivateBillingSummary(1001, "FAKE Patient", "999998", "", "12",
                        "FAKE Insurer", "O", 2, new BigDecimal("145.50"), "2026-12-10")));

        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        LoggedInInfo actor = mock(LoggedInInfo.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        when(security.hasPrivilege(eq(actor), eq("_billing"), eq("r"), isNull())).thenReturn(true);

        CarlosProperties props = mock(CarlosProperties.class);
        when(props.getProperty("billregion", "")).thenReturn("BC");

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class);
             MockedStatic<CarlosProperties> config = mockStatic(CarlosProperties.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(request);
            struts.when(ServletActionContext::getResponse).thenReturn(response);
            config.when(CarlosProperties::getInstance).thenReturn(props);

            assertThat(action.execute()).isEqualTo(BcPrivateBillingStatement2Action.RESULT_LIST);
            assertThat(request.getAttribute("providerId")).isEqualTo("%");
            assertThat(request.getAttribute("providers")).isEqualTo(List.of(provider));
            @SuppressWarnings("unchecked")
            List<BcPrivateBillingSummary> bills = (List<BcPrivateBillingSummary>) request.getAttribute("bills");
            assertThat(bills).hasSize(1);
            assertThat(bills.get(0).providerName()).isEqualTo("FAKE Doctor");
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            "not-json",
            "{}",
            "[]",
            "[{\"demographicNumber\":0}]",
            "[{\"demographicNumber\":\"abc\"}]",
            "[{\"demographicNumber\":10,\"recipientId\":\"bad\"}]"
    })
    void shouldReturn400_whenBillIdsParameterIsMalformed(String badBillIds) throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        BcPrivateBillingStatementRepository repo = mock(BcPrivateBillingStatementRepository.class);
        BcPrivateBillingStatement2Action action = new BcPrivateBillingStatement2Action(
                security, repo, mock(ProviderDao.class), mock(DemographicManager.class),
                mock(BillingPreferencesDAO.class), mock(BcPayeeAndClinicDisplayResolver.class));

        MockHttpServletRequest request = new MockHttpServletRequest();
        if (badBillIds != null) {
            request.setParameter("billIds", badBillIds);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        LoggedInInfo actor = mock(LoggedInInfo.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        when(security.hasPrivilege(eq(actor), eq("_billing"), eq("r"), isNull())).thenReturn(true);

        CarlosProperties props = mock(CarlosProperties.class);
        when(props.getProperty("billregion", "")).thenReturn("BC");

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class);
             MockedStatic<CarlosProperties> config = mockStatic(CarlosProperties.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(request);
            struts.when(ServletActionContext::getResponse).thenReturn(response);
            config.when(CarlosProperties::getInstance).thenReturn(props);

            assertThat(action.preview()).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(400);
            verifyNoInteractions(repo);
        }
    }

    @Test
    void shouldComputeExactBigDecimalTotalsAndBillToClinicToggle_inPreviewMode() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        BcPrivateBillingStatementRepository repo = mock(BcPrivateBillingStatementRepository.class);
        ProviderDao providerDao = mock(ProviderDao.class);
        DemographicManager demographicManager = mock(DemographicManager.class);
        BillingPreferencesDAO preferencesDao = mock(BillingPreferencesDAO.class);
        BcPayeeAndClinicDisplayResolver resolver = mock(BcPayeeAndClinicDisplayResolver.class);

        ClinicData clinicData = mock(ClinicData.class);
        BcPrivateBillingStatement2Action action = new BcPrivateBillingStatement2Action(
                security, repo, providerDao, demographicManager, preferencesDao, resolver) {
            @Override
            protected ClinicData createClinicData() {
                return clinicData;
            }
        };

        Demographic demo = new Demographic();
        demo.setFirstName("FAKE");
        demo.setLastName("Patient");
        demo.setAddress("123 FAKE St");
        demo.setCity("Victoria");
        demo.setProvince("BC");
        demo.setPostal("V8W 1A1");
        demo.setYearOfBirth("1985");
        demo.setMonthOfBirth("04");
        demo.setDateOfBirth("15");

        Provider provider = new Provider();
        provider.setProviderNo("999998");
        provider.setFirstName("FAKE");
        provider.setLastName("Doctor");

        BillingPreference pref = new BillingPreference();
        pref.setDefaultPayeeNo("999998");

        when(security.hasPrivilege(any(), eq("_billing"), eq("r"), isNull())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(true);
        when(demographicManager.getDemographic(any(), eq(1001))).thenReturn(demo);
        when(providerDao.getProvider("999998")).thenReturn(provider);
        when(preferencesDao.getUserBillingPreference("999998")).thenReturn(pref);
        when(resolver.resolveClinicDisplay(clinicData)).thenReturn(
                new BcPayeeAndClinicDisplayResolver.ClinicDisplayBlock(
                        false, "", "FAKE Clinic", "100 FAKE Ave, Victoria, BC V8W 2B2", "250-555-0100", "250-555-0101"));
        when(resolver.resolvePayeeInfo(pref, "999998", true)).thenReturn("Dr. FAKE Doctor");
        when(resolver.shouldDisplayClinicInfo("999998")).thenReturn(true);
        when(repo.findUnpaidLineItems(1001, "")).thenReturn(List.of(
                new BcPrivateBillingLineItem(501, 601, "2026-12-01", "999998", "", "12345RT0001",
                        "A001", "FAKE Consultation", new BigDecimal("5.00"), new BigDecimal("105.00"),
                        new BigDecimal("25.00")),
                new BcPrivateBillingLineItem(502, 602, "2026-12-02", "999998", "", "12345RT0001",
                        "A002", "FAKE Followup", new BigDecimal("2.50"), new BigDecimal("52.50"),
                        new BigDecimal("10.00"))));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("billIds", "[{\"demographicNumber\":1001,\"recipientId\":\"\"}]");
        request.setParameter("billToClinic", "false");
        MockHttpServletResponse response = new MockHttpServletResponse();
        LoggedInInfo actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);

        CarlosProperties props = mock(CarlosProperties.class);
        when(props.getProperty("billregion", "")).thenReturn("BC");

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class);
             MockedStatic<CarlosProperties> config = mockStatic(CarlosProperties.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(request);
            struts.when(ServletActionContext::getResponse).thenReturn(response);
            config.when(CarlosProperties::getInstance).thenReturn(props);

            assertThat(action.preview()).isEqualTo(BcPrivateBillingStatement2Action.RESULT_PREVIEW);
            assertThat(request.getAttribute("billToClinic")).isEqualTo(Boolean.FALSE);
            assertThat(request.getAttribute("date")).asString().matches("\\d{4}-\\d{2}-\\d{2}");
            @SuppressWarnings("unchecked")
            List<BcPrivateBillingPreview> previews =
                    (List<BcPrivateBillingPreview>) request.getAttribute("patientBills");
            assertThat(previews).hasSize(1);
            BcPrivateBillingPreview preview = previews.get(0);
            assertThat(preview.payeeInfo()).isEqualTo("Dr. FAKE Doctor");
            assertThat(preview.recipient().name()).isEqualTo("FAKE Patient");
            assertThat(preview.totals().subtotal()).isEqualByComparingTo("150.00");
            assertThat(preview.totals().totalGst()).isEqualByComparingTo("7.50");
            assertThat(preview.totals().grandTotal()).isEqualByComparingTo("157.50");
            assertThat(preview.totals().totalPayments()).isEqualByComparingTo("35.00");
            assertThat(preview.totals().refunds()).isEqualByComparingTo("0.00");
            assertThat(preview.totals().balance()).isEqualByComparingTo("122.50");
        }
    }

    @Test
    void shouldExecuteParameterizedNativeQueries_inRepository() {
        EntityManager em = mock(EntityManager.class);
        Query summaryQuery = mock(Query.class);
        Query itemQuery = mock(Query.class);
        Query recipientQuery = mock(Query.class);

        when(em.createNativeQuery(anyString())).thenReturn(summaryQuery, itemQuery, recipientQuery);
        when(summaryQuery.getResultList()).thenReturn(Collections.singletonList(new Object[] {
                1001, "FAKE Patient", "999998", "15", "FAKE Corp", "O", 3L, new BigDecimal("210.00"), "2026-12-11"
        }));
        when(itemQuery.getResultList()).thenReturn(Collections.singletonList(new Object[] {
                501, 601, "2026-12-11", "999998", "00100", "FAKE Visit", new BigDecimal("70.00"), new BigDecimal("20.00")
        }));
        when(recipientQuery.getResultList()).thenReturn(Collections.singletonList(new Object[] {
                15, "FAKE Corp", "500 FAKE Rd", "Vancouver", "BC", "V6B1A1"
        }));

        BcPrivateBillingStatementRepository repository = new BcPrivateBillingStatementRepository();
        ReflectionTestUtils.setField(repository, "entityManager", em);

        List<BcPrivateBillingSummary> summaries = repository.findUnpaidSummaries("999998");
        assertThat(summaries).hasSize(1);
        assertThat(summaries.get(0).balance()).isEqualByComparingTo("210.00");
        verify(summaryQuery).setParameter("providerId", "999998");

        List<BcPrivateBillingLineItem> items = repository.findUnpaidLineItems(1001, "15");
        assertThat(items).hasSize(1);
        assertThat(items.get(0).amount()).isEqualByComparingTo("70.00");
        verify(itemQuery).setParameter("demographicNo", 1001);
        verify(itemQuery).setParameter("recipientId", 15);

        Optional<BcPrivateBillingRecipient> recipient = repository.findRecipientById(15);
        assertThat(recipient).isPresent();
        assertThat(recipient.get().name()).isEqualTo("FAKE Corp");
        verify(recipientQuery).setParameter("recipientId", 15);
    }

    @Test
    void shouldResolveGstRowsAndFlags_inGstReport() {
        BillingDao billingDao = createAndRegisterMock(BillingDao.class);
        DemographicManager demographicManager = createAndRegisterMock(DemographicManager.class);
        ProviderDao providerDao = createAndRegisterMock(ProviderDao.class);
        BillingServiceDao billingServiceDao = createAndRegisterMock(BillingServiceDao.class);

        GstReport report = new GstReport();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        assertThat(report.getGST(loggedInInfo, null, "2026-01-01", "2026-12-31")).isEmpty();
        assertThat(report.getGST(loggedInInfo, new String[0], "2026-01-01", "2026-12-31")).isEmpty();

        Billing billing = new Billing();
        ReflectionTestUtils.setField(billing, "id", 777);
        billing.setDemographicNo(1001);
        billing.setProviderNo("999998");
        billing.setBillingDate(new Date());

        Billingmaster bm = new Billingmaster();
        bm.setBillAmount("105.00");

        Demographic demo = new Demographic();
        demo.setFirstName("FAKE");
        demo.setLastName("Patient");

        Provider provider = new Provider();
        provider.setFirstName("FAKE");
        provider.setLastName("Doctor");

        when(billingDao.findProviderBillingsWithGst(eq(new String[] {"999998"}), any(DateRange.class)))
                .thenReturn(Collections.singletonList(new Object[] {bm, billing}));
        when(demographicManager.getDemographic(loggedInInfo, 1001)).thenReturn(demo);
        when(providerDao.getProvider("999998")).thenReturn(provider);

        Vector<Properties> rows = report.getGST(loggedInInfo, new String[] {"999998"}, "2026-01-01", "2026-12-31");
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).getProperty("billNo")).isEqualTo("777");
        assertThat(rows.get(0).getProperty("demographic_no")).isEqualTo("1001");
        assertThat(rows.get(0).getProperty("name")).isEqualTo("FAKE Patient");
        assertThat(rows.get(0).getProperty("providerName")).isEqualTo("FAKE Doctor");
        assertThat(rows.get(0).getProperty("total")).isEqualTo("105.00");

        BillingService service = new BillingService();
        service.setGstFlag(Boolean.TRUE);
        when(billingServiceDao.findGst(eq("P001"), any())).thenReturn(List.of(service));
        when(billingServiceDao.findGst(eq("P002"), any())).thenReturn(List.of());
        assertThat(report.getGstFlag("P001", "2026-12-19")).isEqualTo("1");
        assertThat(report.getGstFlag("P002", "2026-12-19")).isEmpty();
    }

    @Test
    void shouldResolveAllPayeeAndClinicDisplayModes_inBcPayeeAndClinicDisplayResolver() {
        PropertyDao propertyDao = mock(PropertyDao.class);
        SystemPreferencesDao systemPreferencesDao = mock(SystemPreferencesDao.class);
        ProviderDao providerDao = mock(ProviderDao.class);
        BcPayeeAndClinicDisplayResolver resolver =
                new BcPayeeAndClinicDisplayResolver(propertyDao, systemPreferencesDao, providerDao);

        BillingPreference nonePref = new BillingPreference();
        nonePref.setDefaultPayeeNo("NONE");
        assertThat(resolver.resolvePayeeInfo(null, "999998", false)).isEmpty();
        assertThat(resolver.resolvePayeeInfo(nonePref, "999998", false)).isEmpty();

        BillingPreference customPref = new BillingPreference();
        customPref.setDefaultPayeeNo("CUSTOM");
        Property customProp = new Property();
        customProp.setValue("FAKE Payee Line 1\nFAKE Payee Line 2");
        when(propertyDao.findByNameAndProvider(Property.PROPERTY_KEY.invoice_payee_info, "999998"))
                .thenReturn(List.of(customProp));
        assertThat(resolver.resolvePayeeInfo(customPref, "999998", false))
                .isEqualTo("FAKE Payee Line 1\nFAKE Payee Line 2");

        BillingPreference provPref = new BillingPreference();
        provPref.setDefaultPayeeNo("100");
        Provider prov = new Provider();
        prov.setFirstName("FAKE");
        prov.setLastName("Clinician");
        when(providerDao.getProvider("100")).thenReturn(prov);
        assertThat(resolver.resolvePayeeInfo(provPref, "999998", false)).isEqualTo("FAKE Clinician");
        assertThat(resolver.resolvePayeeInfo(provPref, "999998", true)).isEqualTo("Dr. FAKE Clinician");

        when(propertyDao.findByNameAndProvider(Property.PROPERTY_KEY.invoice_payee_display_clinic, "999998"))
                .thenReturn(List.of());
        assertThat(resolver.shouldDisplayClinicInfo("999998")).isTrue();

        Property displayFalse = new Property();
        displayFalse.setValue("false");
        when(propertyDao.findByNameAndProvider(Property.PROPERTY_KEY.invoice_payee_display_clinic, "999999"))
                .thenReturn(List.of(displayFalse));
        when(propertyDao.isActiveBooleanProperty(Property.PROPERTY_KEY.invoice_payee_display_clinic, "999999"))
                .thenReturn(false);
        assertThat(resolver.shouldDisplayClinicInfo("999999")).isFalse();

        // Custom clinic enabled but custom info row null must not crash
        when(systemPreferencesDao.findPreferenceByName(
                SystemPreferences.GENERAL_SETTINGS_KEYS.invoice_use_custom_clinic_info))
                .thenReturn(new SystemPreferences("invoice_use_custom_clinic_info", "true"));
        when(systemPreferencesDao.findPreferenceByName(
                SystemPreferences.GENERAL_SETTINGS_KEYS.invoice_custom_clinic_info))
                .thenReturn(null);
        BcPayeeAndClinicDisplayResolver.ClinicDisplayBlock emptyCustom = resolver.resolveClinicDisplay(null);
        assertThat(emptyCustom.custom()).isTrue();
        assertThat(emptyCustom.customText()).isEmpty();

        // Default ClinicData with pipe-delimited phones/faxes
        when(systemPreferencesDao.findPreferenceByName(
                SystemPreferences.GENERAL_SETTINGS_KEYS.invoice_use_custom_clinic_info))
                .thenReturn(new SystemPreferences("invoice_use_custom_clinic_info", "false"));
        ClinicData clinicData = mock(ClinicData.class);
        when(clinicData.getClinicName()).thenReturn("FAKE Clinic");
        when(clinicData.getClinicAddress()).thenReturn("100 FAKE St");
        when(clinicData.getClinicCity()).thenReturn("Victoria");
        when(clinicData.getClinicProvince()).thenReturn("BC");
        when(clinicData.getClinicPostal()).thenReturn("V8W1A1");
        when(clinicData.getClinicDelimPhone()).thenReturn("250-555-0111|250-555-0222");
        when(clinicData.getClinicDelimFax()).thenReturn("250-555-0333|250-555-0444");
        BcPayeeAndClinicDisplayResolver.ClinicDisplayBlock defaultBlock = resolver.resolveClinicDisplay(clinicData);
        assertThat(defaultBlock.custom()).isFalse();
        assertThat(defaultBlock.clinicName()).isEqualTo("FAKE Clinic");
        assertThat(defaultBlock.addressLine()).isEqualTo("100 FAKE St, Victoria, BC V8W1A1");
        assertThat(defaultBlock.phone()).isEqualTo("250-555-0111");
        assertThat(defaultBlock.fax()).isEqualTo("250-555-0333");
    }

    @Test
    void shouldRenderCleanRoomPrivateBillingJspsWithOwaspEncoding_inTomcat11(@TempDir Path tempDir) throws Exception {
        SecurityInfoManager sec = createAndRegisterMock(SecurityInfoManager.class);
        when(sec.hasPrivilege(any(), eq("_billing"), eq("r"), any())).thenReturn(true);

        Provider prov = new Provider();
        prov.setProviderNo("999998");
        prov.setFirstName("FAKE");
        prov.setLastName("Doc");

        BcPrivateBillingSummary summary = new BcPrivateBillingSummary(
                1001, "FAKE <script>alert(1)</script>", "999998", "Doc, FAKE",
                "42", "FAKE \"Recipient\"", "O", 2, new BigDecimal("125.00"), "2026-12-10");

        BcPrivateBillingLineItem lineItem = new BcPrivateBillingLineItem(
                501, 601, "2026-12-10", "999998", "Doc, FAKE", "GST123",
                "A001", "FAKE <img onerror=alert(1)>", new BigDecimal("5.00"),
                new BigDecimal("105.00"), new BigDecimal("20.00"));
        BcPrivateBillingPreview preview = new BcPrivateBillingPreview(
                1001, "FAKE Patient", "123 FAKE St", "Victoria", "BC", "V8W1A1", "1985-04-15",
                new BcPrivateBillingRecipient("42", "FAKE Recipient", "456 FAKE Ave", "Victoria", "BC", "V8W2B2"),
                new BcPayeeAndClinicDisplayResolver.ClinicDisplayBlock(
                        false, "", "FAKE Clinic", "100 FAKE Blvd, Victoria, BC V8W3C3", "250-555-0100", "250-555-0101"),
                "Dr. FAKE Doc", true, List.of(lineItem), BcPrivateBillingTotals.fromLineItems(List.of(lineItem)));

        try (JspRenderServer server = JspRenderServer.builder(tempDir)
                .jsp("/WEB-INF/jsp/billing/CA/BC/privateBilling/viewStatement.jsp")
                .jsp("/WEB-INF/jsp/billing/CA/BC/privateBilling/printPreview.jsp")
                .start()) {
            JspRenderServer.RenderedPage listPage = server.render(
                    "/WEB-INF/jsp/billing/CA/BC/privateBilling/viewStatement.jsp",
                    req -> {
                        req.getSession().setAttribute("userrole", "doctor");
                        req.getSession().setAttribute("user", "999998");
                        req.setAttribute("providers", List.of(prov));
                        req.setAttribute("providerId", "%");
                        req.setAttribute("bills", List.of(summary));
                    }).assertOk();
            assertThat(listPage.body())
                    .contains("providerList", "cbBillToClinic", "btnPrintSelected", "reprocessBill")
                    .contains("data-demographic-no=\"1001\"", "data-recipient-id=\"42\"")
                    .contains("bc-private-billing-statements.js")
                    .doesNotContain("<script>alert(1)</script>");

            JspRenderServer.RenderedPage previewPage = server.render(
                    "/WEB-INF/jsp/billing/CA/BC/privateBilling/printPreview.jsp",
                    req -> {
                        req.getSession().setAttribute("userrole", "doctor");
                        req.getSession().setAttribute("user", "999998");
                        req.setAttribute("date", "2026-12-19");
                        req.setAttribute("billToClinic", Boolean.FALSE);
                        req.setAttribute("billIds", "[{\"demographicNumber\":1001,\"recipientId\":\"42\"}]");
                        req.setAttribute("patientBills", List.of(preview));
                    }).assertOk();
            assertThat(previewPage.body())
                    .contains("STATEMENT OF ACCOUNT", "data-bill-ids=", "Dr. FAKE Doc", "FAKE Clinic")
                    .doesNotContain("<img onerror=alert(1)>");
        }
    }
}
