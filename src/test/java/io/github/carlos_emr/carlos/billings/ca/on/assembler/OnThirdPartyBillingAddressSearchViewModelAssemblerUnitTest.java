/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.on.assembler;

import io.github.carlos_emr.carlos.billing.CA.ON.model.Billing3rdPartyAddress;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnThirdPartyBillingAddressSearchViewModel;
import io.github.carlos_emr.carlos.commn.dao.Billing3rdPartyAddressDao;

import java.util.Collections;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The search in the bill-to address book. */
@Tag("unit")
@Tag("billing")
class OnThirdPartyBillingAddressSearchViewModelAssemblerUnitTest {

    private final Billing3rdPartyAddressDao addresses = mock(Billing3rdPartyAddressDao.class);
    private final OnThirdPartyBillingAddressSearchViewModelAssembler assembler =
            new OnThirdPartyBillingAddressSearchViewModelAssembler(addresses);

    @Test
    void shouldSearchNothing_beforeTheUserHasAskedForAKeyword() {
        OnThirdPartyBillingAddressSearchViewModel window = assembler.assemble("billTo", null, null, null);

        assertThat(window.addresses()).isEmpty();
        assertThat(window.nextOffset()).isNull();
        verifyNoInteractions(addresses);
    }

    @ParameterizedTest
    @CsvSource({
            "  ,  0, 20,   , 20",
            " 0,  0,  3,   ,   ",
            "20, 20, 20,  0, 40",
            "40, 40,  0, 20,   ",
            " 5,  5, 20,  0, 25",
            "-7,  0, 20,   , 20"})
    void shouldLeadToTheNeighbouringPages_ofTheResult(Integer start, String offset, int found, Integer previous, Integer next) {
        when(addresses.findAddresses("postcode", "company_name", "L8", offset, "20"))
                .thenReturn(Collections.nCopies(found, new Billing3rdPartyAddress()));

        OnThirdPartyBillingAddressSearchViewModel window = assembler.assemble("billTo", "L8", "postcode", start);

        assertThat(window.addresses()).hasSize(found);
        assertThat(window.previousOffset()).isEqualTo(previous);
        assertThat(window.nextOffset()).isEqualTo(next);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
            "FAKE Clerk, L8P 1H1, 905-555-0100, 'FAKE Clerk|FAKE INSURANCE|1 FAKE street|Hamilton ON L8P 1H1|905-555-0100|'",
            "         -,       -, 905-555-0100, 'FAKE INSURANCE|1 FAKE street|Hamilton ON|905-555-0100|'",
            "        '',      '',           '', 'FAKE INSURANCE|1 FAKE street|Hamilton ON|'"})
    void shouldWriteOneLineForEachPart_ofTheAddressThatIsKnown(String attention, String postcode, String telephone, String billTo) {
        Billing3rdPartyAddress address = new Billing3rdPartyAddress();
        address.setAttention(attention);
        address.setCompanyName("FAKE INSURANCE");
        address.setAddress("1 FAKE street");
        address.setCity("Hamilton");
        address.setProvince("ON");
        address.setPostalCode(postcode);
        address.setTelephone(telephone);
        when(addresses.findAddresses(any(), any(), any(), any(), any())).thenReturn(Collections.singletonList(address));

        assertThat(assembler.assemble("billTo", "", null, null).addresses()).singleElement().satisfies(entry -> {
            assertThat(entry.billTo()).isEqualTo(billTo.replace('|', '\n'));
            assertThat(entry.companyName()).isEqualTo("Fake Insurance");
        });
    }
}
