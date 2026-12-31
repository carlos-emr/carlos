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
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.time.LocalDate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.carlos.billing.CA.dao.BillingDetailDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillingDetail;
import io.github.carlos_emr.carlos.billings.ca.on.service.InrBatchBillingService.SelectedRow;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.model.Billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@Tag("unit")
@Tag("billing")
@DisplayName("The bill of an INR row")
class InrBillPersisterUnitTest {

    private static final LocalDate SERVICE_DATE = LocalDate.of(2026, 4, 26);

    private final BillingDao bills = mock(BillingDao.class);
    private final BillingDetailDao lines = mock(BillingDetailDao.class);
    private final InrBillPersister persister = new InrBillPersister(bills, lines);
    private final SelectedRow row = InrRowFixture.row();

    @BeforeEach
    void setUp() {
        doAnswer(call -> {
            ReflectionTestUtils.setField(call.<Billing>getArgument(0), "id", 9999);
            return null;
        }).when(bills).persist(any(Billing.class));
    }

    private Billing persist() {
        persister.persist(row, SERVICE_DATE, "12", "REF1", "999998", "2026/4/27");
        ArgumentCaptor<Billing> bill = ArgumentCaptor.forClass(Billing.class);
        verify(bills).persist(bill.capture());
        return bill.getValue();
    }

    private BillingDetail persistedLine() {
        ArgumentCaptor<BillingDetail> line = ArgumentCaptor.forClass(BillingDetail.class);
        verify(lines).persist(line.capture());
        return line.getValue();
    }

    @Test
    void shouldStoreTheBill_ofTheRowAndItsPatient() {
        Billing bill = persist();

        assertThat(bill).extracting(Billing::getDemographicNo, Billing::getDemographicName, Billing::getHin,
                Billing::getDob).containsExactly(101, "FAKE, Jane", "9876543225AB", "19850615");
        assertThat(bill).extracting(Billing::getProviderNo, Billing::getProviderOhipNo, Billing::getProviderRmaNo,
                Billing::getCreator).containsExactly("999997", "123456", "RMA1", "999998");
        assertThat(bill).extracting(Billing::getClinicNo, Billing::getClinicRefCode, Billing::getAppointmentNo,
                Billing::getVisitType, Billing::getStatus).containsExactly(12, "REF1", 0, "00", "O");
        assertThat(bill.getBillingDate()).hasSameTimeAs(java.sql.Date.valueOf(SERVICE_DATE));
        assertThat(bill.getVisitDate()).hasSameTimeAs(java.sql.Date.valueOf(SERVICE_DATE));
        assertThat(bill.getUpdateDate()).hasSameTimeAs(java.sql.Date.valueOf("2026-04-27"));
    }

    @Test
    void shouldStoreOneLine_thatBelongsToTheNewBill() {
        persist();

        BillingDetail line = persistedLine();
        assertThat(line).extracting(BillingDetail::getBillingNo, BillingDetail::getServiceCode,
                BillingDetail::getServiceDesc, BillingDetail::getDiagnosticCode, BillingDetail::getBillingUnit,
                BillingDetail::getStatus).containsExactly(9999, "G271A", "INR management", "401", "1", "O");
        assertThat(line.getAppointmentDate()).hasSameTimeAs(java.sql.Date.valueOf(SERVICE_DATE));
    }

    /** The column of the row may be empty, that of the bill may not. */
    @Test
    void shouldStoreTheBill_whenTheRowHasNoProvider() {
        row.billing().setProviderNo(null);

        assertThat(persist().getProviderNo()).isEqualTo("null");
    }

    @ParameterizedTest
    @CsvSource({"33.70,3370", "45,45"})
    void shouldStoreTheAmount_withoutItsPoint(String amount, String stored) {
        row.billing().setBillingAmount(amount);

        assertThat(persist().getTotal()).isEqualTo(stored);
        assertThat(persistedLine().getBillingAmount()).isEqualTo(stored);
    }

    @Test
    void shouldBillTheHealthNumberAlone_whenTheCardHasNoVersion() {
        row.demographic().setVer(null);

        assertThat(persist().getHin()).isEqualTo("9876543225");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "not-a-number")
    void shouldStoreNothing_whenTheClinicHasNoNumber(String clinicNo) {
        assertThatThrownBy(() -> persister.persist(row, SERVICE_DATE, clinicNo, "REF1", "999998", "2026/4/27"))
                .isInstanceOf(BillingValidationException.class).hasMessageContaining("clinic_no");

        verifyNoInteractions(bills, lines);
    }
}
