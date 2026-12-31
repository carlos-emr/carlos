/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.assembler;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingCodeAttribute;
import io.github.carlos_emr.carlos.billings.ca.on.dto.PrivateBillingCode;
import io.github.carlos_emr.carlos.billings.ca.on.service.ServiceCodeLoader;
import io.github.carlos_emr.carlos.billings.ca.on.service.ServiceCodePersister.PrivateCodeResult;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnEditPrivateCodeViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnEditPrivateCodeViewModel.PrivateCodeOption;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * What the page of the private codes shows before a search, after it, and after a change.
 *
 * @since 2026-12-10
 */
@Tag("unit")
@Tag("billing")
class BillingOnEditPrivateCodeViewModelAssemblerUnitTest {

    private final ServiceCodeLoader loader = mock(ServiceCodeLoader.class);
    private final BillingOnEditPrivateCodeViewModelAssembler editor = new BillingOnEditPrivateCodeViewModelAssembler(loader);

    @BeforeEach
    void onePrivateCode() {
        when(loader.getPrivateBillingCodeDesc()).thenReturn(List.of(
                new PrivateBillingCode("_X1", "FAKE note with a description of forty letters")));
    }

    @Test
    void shouldAskForASearch_whenThePageIsOpened() {
        BillingOnEditPrivateCodeViewModel page = editor.beforeSearch();

        assertThat(page.message()).contains("search first");
        assertThat(page.searchedCode()).isNull();
        assertThat(page.options()).containsExactly(new PrivateCodeOption("X1", "X1| FAKE note with a description o"));
    }

    @ParameterizedTest
    @CsvSource(value = {"true,1", "false,0", "NULL,0"}, nullValues = "NULL")
    void shouldShowTheStoredValues_whenTheSearchFindsTheCode(String storedGst, String shownGst) {
        when(loader.getBillingCodeAttr("_X1")).thenReturn(List.of(
                new BillingCodeAttribute("_X1", "Desc", "10.00", "0.00", "2026-01-15", storedGst)));

        BillingOnEditPrivateCodeViewModel page = editor.search("X1");

        assertThat(page.newCode()).isFalse();
        assertThat(page.searchedCode()).isEqualTo("X1");
        assertThat(page.formFields()).containsEntry("service_code", "X1").containsEntry("description", "Desc")
                .containsEntry("value", "10.00").containsEntry("billingservice_date", "2026-01-15")
                .containsEntry("gstFlag", shownGst);
    }

    @Test
    void shouldOfferANewCode_whenTheSearchFindsNone() {
        when(loader.getBillingCodeAttr("_X2")).thenReturn(List.of());

        BillingOnEditPrivateCodeViewModel page = editor.search("X2");

        assertThat(page.newCode()).isTrue();
        assertThat(page.searchedCode()).isEqualTo("X2");
        assertThat(page.message()).isEqualTo("It is a NEW service code. You can add it.");
        assertThat(page.formFields()).containsOnlyKeys("service_code");
    }

    @Test
    void shouldAskForASearch_afterAChange() {
        BillingOnEditPrivateCodeViewModel page = editor.afterChange(new PrivateCodeResult("danger", "FAKE result", "X1"));

        assertThat(page.alertLevel()).isEqualTo("danger");
        assertThat(page.message()).isEqualTo("FAKE result");
        assertThat(page.searchedCode()).isNull();
        assertThat(page.formFields()).containsEntry("service_code", "X1");
    }
}
