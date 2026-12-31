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
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingClaimHeaderDto;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingClaimItemDto;
import io.github.carlos_emr.carlos.billings.ca.on.service.InrBatchBillingService.SelectedRow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("billing")
@DisplayName("The claim of an INR row")
class InrClaimPersisterUnitTest {

    private final BillingOnClaimPersister claims = mock(BillingOnClaimPersister.class);
    private final InrClaimPersister persister = new InrClaimPersister(claims);
    private final SelectedRow row = InrRowFixture.row();

    private BillingClaimHeaderDto persist() {
        ArgumentCaptor<BillingClaimHeaderDto> header = ArgumentCaptor.forClass(BillingClaimHeaderDto.class);
        when(claims.addOneClaimHeaderRecord(header.capture())).thenReturn(555);
        persister.persist(row, LocalDate.of(2026, 4, 26), "C1", "REF1", "999998");
        return header.getValue();
    }

    @Test
    void shouldStoreTheClaim_ofTheRowAndItsPatient() {
        BillingClaimHeaderDto claim = persist();

        assertThat(claim).extracting(BillingClaimHeaderDto::demographicNo, BillingClaimHeaderDto::getHin,
                BillingClaimHeaderDto::getVer, BillingClaimHeaderDto::getDob)
                .containsExactly("101", "9876543225", "AB", "19850615");
        assertThat(claim).extracting(BillingClaimHeaderDto::getProviderNo, BillingClaimHeaderDto::providerOhipNo,
                BillingClaimHeaderDto::getCreator).containsExactly("999997", "123456", "999998");
        assertThat(claim).extracting(BillingClaimHeaderDto::getLocation, BillingClaimHeaderDto::facilityNumber,
                BillingClaimHeaderDto::billingDate, BillingClaimHeaderDto::getTotal)
                .containsExactly("C1", "REF1", "2026-04-26", "33.70");
    }

    /** The column of the row may be empty, that of the claim may not. */
    @Test
    void shouldStoreTheClaim_whenTheRowHasNoProvider() {
        row.billing().setProviderNo(null);

        assertThat(persist().getProviderNo()).isEqualTo("null");
    }

    @Test
    void shouldStoreOneItem_thatBelongsToTheClaim() {
        persist();

        ArgumentCaptor<List<BillingClaimItemDto>> items = ArgumentCaptor.captor();
        verify(claims).addItemRecord(items.capture(), eq(555));
        assertThat(items.getValue()).extracting(BillingClaimItemDto::serviceCode, BillingClaimItemDto::getDx,
                BillingClaimItemDto::getFee).containsExactly(tuple("G271A", "401", "33.70"));
    }

    @ParameterizedTest
    @CsvSource({"ON,HCP", "QC,RMB", ",RMB"})
    void shouldClaimFromTheProvince_thatInsuresThePatient(String province, String program) {
        row.demographic().setHcType(province);

        assertThat(persist().payProgram()).isEqualTo(program);
    }
}
