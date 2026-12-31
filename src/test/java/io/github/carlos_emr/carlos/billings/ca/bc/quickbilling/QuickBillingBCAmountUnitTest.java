/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * This file is part of CARLOS EMR. See LICENSE for terms.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.quickbilling;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.junit.jupiter.MockitoSettings;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import io.github.carlos_emr.carlos.billings.ca.bc.service.FeeRows;
import io.github.carlos_emr.carlos.billings.ca.service.GstSettingsService;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

@DisplayName("What a bill of BC Quick Billing costs")
@Tag("unit")
@Tag("billing")
@MockitoSettings
class QuickBillingBCAmountUnitTest extends CarlosUnitTestBase {

    private final ClinicSettings settings = new ClinicSettings().set("visitlocation", "00|FAKE");
    @Captor private ArgumentCaptor<List<Billingmaster>> claims;
    private QuickBillingBCInvoicePersister store;

    @BeforeEach
    void openClinic() {
        registerMock(BillingServiceDao.class, FeeRows.schedule());
        createAndRegisterMock(GstSettingsService.class);
        store = createAndRegisterMock(QuickBillingBCInvoicePersister.class);
        ProviderData physician = new ProviderData();
        physician.setLastName("FAKE-Doctor");
        physician.setFirstName("FAKE");
        when(createAndRegisterMock(ProviderDataDao.class).findByProviderNo("999998")).thenReturn(physician);
        Demographic patient = new Demographic();
        patient.setDemographicNo(101);
        patient.setLastName("FAKE-Lastname");
        patient.setFirstName("FAKE-First");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("02");
        when(createAndRegisterMock(DemographicManager.class).getDemographic(any(), anyString())).thenReturn(patient);
    }

    @AfterEach
    void closeClinic() {
        settings.close();
    }

    @ParameterizedTest(name = "a service of {0}: {1}")
    @CsvSource({"31-5-2026,10.00", "01-06-2026,12.00", "31-12-2026,12.00", "01-01-2027,14.00"})
    void shouldStoreTheFee_ofTheDayOfTheService(String day, String amount) {
        QuickBillingBCHandler quickBilling = new QuickBillingBCHandler(new QuickBillingBCFormBean());
        ObjectNode entry = new ObjectMapper().valueToTree(Map.of("visitLocation", "A", "visitDate", day,
                "provider", "999998", "creator", "999998", "ptNumber", "101", "billingCode", "00100", "dxCode1", "780",
                "halfBilling", "1"));
        quickBilling.setHeader(entry);

        assertThat(quickBilling.addBill(mock(LoggedInInfo.class), entry)).isTrue();
        assertThat(quickBilling.saveBills()).isTrue();

        ArgumentCaptor<Billing> invoice = ArgumentCaptor.forClass(Billing.class);
        verify(store).saveInvoice(invoice.capture(), claims.capture(), anyString(), anyString());
        assertThat(invoice.getValue().getTotal()).isEqualTo(amount);
        assertThat(claims.getValue()).extracting(Billingmaster::getBillAmount).containsExactly(amount);
    }
}
