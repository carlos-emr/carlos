/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.billing.CA.ON.model.Billing3rdPartyAddress;
import io.github.carlos_emr.carlos.commn.dao.Billing3rdPartyAddressDao;

@Tag("unit")
@Tag("billing")
@DisplayName("BcThirdPartyAddressSearchViewModelAssembler")
class BcThirdPartyAddressSearchViewModelAssemblerUnitTest {

    private final Billing3rdPartyAddressDao addresses = mock(Billing3rdPartyAddressDao.class);
    private final BcThirdPartyAddressSearchViewModelAssembler assembler =
            new BcThirdPartyAddressSearchViewModelAssembler(addresses);

    @Test
    void shouldSkipQuery_whenSubmitTriggerIsAbsentOrUnknown() {
        BcThirdPartyAddressSearchViewModel model = assembler.assemble(
                "billTo", "", "FAKE", "postcode", "city", "-5", "0", "Preview");

        assertThat(model.addresses()).isEmpty();
        assertThat(model.offset()).isZero();
        assertThat(model.pageSize()).isEqualTo(20);
        assertThat(model.previousOffset()).isNull();
        assertThat(model.nextOffset()).isNull();
        verifyNoInteractions(addresses);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Search", "Next Page", "Last Page"})
    void shouldClampBoundsAndMapRows_whenSearchSubmitted(String submit) {
        Billing3rdPartyAddress row = new Billing3rdPartyAddress();
        row.setAttention("FAKE Desk");
        row.setCompanyName("FAKE INSURANCE CO");
        row.setAddress("123 FAKE STREET");
        row.setCity("Vancouver");
        row.setProvince("BC");
        row.setPostalCode("V6B 1A1");
        row.setTelephone("604-555-0100");
        row.setFax("604-555-0199");
        when(addresses.findAddresses("search_name", "company_name", "FAKE", "20", "200"))
                .thenReturn(List.of(row));

        BcThirdPartyAddressSearchViewModel model = assembler.assemble(
                "billTo", "remitTo", "FAKE", "", "", "20", "999", submit);

        verify(addresses).findAddresses("search_name", "company_name", "FAKE", "20", "200");
        assertThat(model.pageSize()).isEqualTo(200);
        assertThat(model.previousOffset()).isZero();
        assertThat(model.nextOffset()).isNull();
        assertThat(model.addresses()).singleElement().satisfies(entry -> {
            assertThat(entry.companyName()).isEqualTo("FAKE INSURANCE CO");
            assertThat(entry.displayCompanyName()).isEqualTo("Fake Insurance Co");
            assertThat(entry.displayAddress()).isEqualTo("123 Fake Street");
            assertThat(entry.billTo())
                    .contains("FAKE Desk\n")
                    .contains("FAKE INSURANCE CO\n")
                    .contains("Vancouver BC\n");
        });
    }

    @Test
    void shouldComputeNextOffset_whenPageIsFull() {
        Billing3rdPartyAddress row = new Billing3rdPartyAddress();
        row.setCompanyName("FAKE CO");
        when(addresses.findAddresses("search_name", "company_name", "", "0", "1"))
                .thenReturn(List.of(row));

        BcThirdPartyAddressSearchViewModel model = assembler.assemble(
                null, null, null, null, null, "0", "1", "Search");

        assertThat(model.previousOffset()).isNull();
        assertThat(model.nextOffset()).isEqualTo(1);
    }
}
