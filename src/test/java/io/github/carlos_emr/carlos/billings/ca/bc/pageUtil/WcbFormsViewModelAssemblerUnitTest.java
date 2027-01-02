/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.entities.WCB;

@Tag("unit")
@Tag("billing")
@DisplayName("WcbFormsViewModelAssembler")
class WcbFormsViewModelAssemblerUnitTest {

    private final BillingmasterDAO claims = mock(BillingmasterDAO.class);
    private final WcbFormsViewModelAssembler assembler = new WcbFormsViewModelAssembler(claims);

    @Test
    void shouldMapSelectionAndTooltips_whenFormsLoaded() {
        WCB first = new WCB();
        first.setId(7);
        first.setW_diagnosis("FAKE sprain");
        first.setW_icd9("780");
        first.setW_feeitem("19937");
        first.setW_extrafeeitem("19940");

        WCB second = new WCB();
        second.setId(8);
        second.setW_diagnosis("FAKE strain");

        when(claims.getWCBForms(101)).thenReturn(List.of(first, second));

        WcbFormsViewModel model = assembler.assemble(101, "8", "19937", "999998", Locale.ENGLISH);

        verify(claims).getWCBForms(101);
        assertThat(model.demographicNo()).isEqualTo("101");
        assertThat(model.billingCode()).isEqualTo("19937");
        assertThat(model.userProviderNo()).isEqualTo("999998");
        assertThat(model.forms()).hasSize(2);
        assertThat(model.forms().get(0).selected()).isFalse();
        assertThat(model.forms().get(0).icd9()).isEqualTo("780");
        assertThat(model.forms().get(0).formNotNeededCount()).isPositive();
        assertThat(model.forms().get(0).formNotNeededTooltip()).isNotBlank();
        assertThat(model.forms().get(0).fullFormCount()).isPositive();
        assertThat(model.forms().get(0).fullFormTooltip()).isNotBlank();
        assertThat(model.forms().get(1).selected()).isTrue();
    }

    @Test
    void shouldLeaveAllUnselected_whenWcbIdIsNotNumeric() {
        WCB form = new WCB();
        form.setId(7);

        WcbFormsViewModel model = WcbFormsViewModelAssembler.fromForms(
                101, "not-a-number", null, null, List.of(form), Locale.ENGLISH);

        assertThat(model.forms()).singleElement().satisfies(entry -> assertThat(entry.selected()).isFalse());
        assertThat(model.billingCode()).isEmpty();
        assertThat(model.userProviderNo()).isEmpty();
    }
}
