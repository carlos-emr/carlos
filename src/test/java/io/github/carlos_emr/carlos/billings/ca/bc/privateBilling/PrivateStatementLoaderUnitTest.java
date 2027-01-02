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
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreference;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreferencesDAO;
import io.github.carlos_emr.carlos.clinic.ClinicData;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@Tag("billing")
class PrivateStatementLoaderUnitTest {

    private static final String ALL = BcPrivateBillingStatementRepository.ALL_PROVIDERS;

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final BcPrivateBillingStatementRepository bills = mock(BcPrivateBillingStatementRepository.class);
    private final ProviderDao providers = mock(ProviderDao.class);
    private final DemographicManager patients = mock(DemographicManager.class);
    private final BillingPreferencesDAO preferences = mock(BillingPreferencesDAO.class);
    private final BcPayeeAndClinicDisplayResolver display = mock(BcPayeeAndClinicDisplayResolver.class);
    private final LoggedInInfo user = new LoggedInInfo();
    private final PrivateStatementLoader statements =
            new PrivateStatementLoader(rights, bills, providers, patients, preferences, display) {
                @Override
                protected ClinicData clinic() {
                    return mock(ClinicData.class);
                }
            };

    @BeforeEach
    void storeAPatientAndTwoPractitioners() {
        when(rights.isAllowedAccessToPatientRecord(eq(user), anyInt())).thenReturn(true);
        practitioner("101", "FAKE-Doc");
        practitioner("102", "FAKE-Other");
        Demographic patient = new Demographic();
        patient.setFirstName("FAKE-Pat");
        patient.setLastName("FAKE-Patient");
        patient.setAddress("100 Test St");
        patient.setCity("Victoria");
        patient.setProvince("CA-BC");
        patient.setPostal("V8W 1A1");
        when(patients.getDemographic(user, 55)).thenReturn(patient);
        when(display.resolveClinicDisplay(any())).thenReturn(new BcPayeeAndClinicDisplayResolver.ClinicDisplayBlock(
                false, "", "FAKE Clinic", "123 Main, Vancouver, BC V6B 1A1", "604-555-0100", "604-555-0101"));
        when(display.resolvePayeeInfo(any(), nullable(String.class), eq(true))).thenAnswer(call -> "FAKE payee of " + call.getArgument(1));
        when(display.shouldDisplayClinicInfo(anyString())).thenReturn(true);
    }

    private void practitioner(String number, String lastName) {
        Provider provider = new Provider();
        provider.setProviderNo(number);
        provider.setFirstName("FAKE-Jane");
        provider.setLastName(lastName);
        when(providers.getProvider(number)).thenReturn(provider);
        when(preferences.getUserBillingPreference(number)).thenReturn(new BillingPreference());
    }

    private static BcPrivateBillingLineItem item(int billingNo, String provider) {
        return new BcPrivateBillingLineItem(billingNo, billingNo + 1000, "2026-12-19", provider, "", "12345RT0001", "00100",
                "FAKE Private Visit", new BigDecimal("5.00"), new BigDecimal("105.00"), new BigDecimal("20.00"),
                new BigDecimal("15.00"));
    }

    private static BcPrivateBillingSummary summary(int patient, String provider) {
        return new BcPrivateBillingSummary(patient, "FAKE-DOE, JANE", provider, "", "", "", "O", 2, new BigDecimal("125.00"),
                "2026-12-19");
    }

    @Test
    void shouldNameThePractitioners_andLeaveOutThePatientsWhoseRecordIsNotForThisUser() {
        when(rights.isAllowedAccessToPatientRecord(user, 56)).thenReturn(false);
        when(bills.findUnpaidSummaries(ALL)).thenReturn(List.of(summary(55, "101"), summary(56, "101"), summary(57, "999"), summary(58, "")));

        assertThat(statements.unpaid(user, ALL)).extracting(BcPrivateBillingSummary::demographicNo, BcPrivateBillingSummary::providerName)
                .containsExactly(tuple(55, "FAKE-Jane FAKE-Doc"),
                        tuple(57, "999"), tuple(58, ""));
    }

    @Test
    void shouldAddUpAStatement_forTheOneWhoPays() {
        when(bills.findUnpaidLineItems(55, "7", ALL)).thenReturn(List.of(item(5001, "101")));
        when(bills.findRecipientById(7, 55)).thenReturn(Optional.of(
                new BcPrivateBillingRecipient("7", "FAKE Insurer", "200 Oak St", "Vancouver", "BC", "V6B 2B2")));

        BcPrivateBillingPreview statement = only(statements.printable(user, List.of(new BcPrivateBillingBillRef(55, "7")), ALL, false));

        assertThat(statement.recipient().name()).isEqualTo("FAKE Insurer");
        assertThat(statement.patientName()).isEqualTo("FAKE-Pat FAKE-Patient");
        assertThat(statement.patientProvince()).isEqualTo("BC");
        assertThat(statement.payeeInfo()).isEqualTo("FAKE payee of 101");
        assertThat(statement.items()).extracting(BcPrivateBillingLineItem::practitionerName).containsExactly("FAKE-Jane FAKE-Doc");
        assertThat(statement.totals().grandTotal()).isEqualByComparingTo("105.00");
        assertThat(statement.totals().totalGst()).isEqualByComparingTo("5.00");
        assertThat(statement.totals().totalPayments()).isEqualByComparingTo("20.00");
        assertThat(statement.totals().adjustments()).isEqualByComparingTo("15.00");
        assertThat(statement.totals().balance()).isEqualByComparingTo("70.00");
    }

    @Test
    void shouldMakeAStatementForEachPayee_whenSeveralPractitionersBilled() {
        when(bills.findUnpaidLineItems(55, "", ALL)).thenReturn(List.of(item(1, "102"), item(2, ""), item(3, "101"), item(4, "102")));

        var printed = statements.printable(user, List.of(new BcPrivateBillingBillRef(55, "")), ALL, false);

        assertThat(printed).extracting(BcPrivateBillingPreview::payeeInfo).containsExactly("FAKE payee of 102", "FAKE payee of 101");
        assertThat(printed.getFirst().items()).extracting(BcPrivateBillingLineItem::billingNo).containsExactly(1, 2, 4);
        assertThat(printed.getFirst().recipient()).isEqualTo(new BcPrivateBillingRecipient("", "FAKE-Pat FAKE-Patient",
                "100 Test St", "Victoria", "BC", "V8W 1A1"));
    }

    @Test
    void shouldMakeOneStatement_whenTheClinicAsksForTheMoney() {
        when(bills.findUnpaidLineItems(55, "", ALL)).thenReturn(List.of(item(1, "102"), item(3, "101")));

        BcPrivateBillingPreview statement = only(statements.printable(user, List.of(new BcPrivateBillingBillRef(55, "")), ALL, true));

        assertThat(statement.payeeInfo()).isEmpty();
        assertThat(statement.displayClinicInfo()).isTrue();
        assertThat(statement.items()).hasSize(2);
        verify(display, never()).resolvePayeeInfo(any(), any(), anyBoolean());
    }

    @Test
    void shouldReadNoBill_whenTheRecordOfThePatientIsNotForThisUser() {
        when(rights.isAllowedAccessToPatientRecord(user, 55)).thenReturn(false);
        var chosen = List.of(new BcPrivateBillingBillRef(55, ""));

        assertThatThrownBy(() -> statements.printable(user, chosen, ALL, false)).isInstanceOf(SecurityException.class);

        verifyNoInteractions(bills, patients);
    }

    private static BcPrivateBillingPreview only(List<BcPrivateBillingPreview> statements) {
        assertThat(statements).hasSize(1);
        return statements.getFirst();
    }
}
