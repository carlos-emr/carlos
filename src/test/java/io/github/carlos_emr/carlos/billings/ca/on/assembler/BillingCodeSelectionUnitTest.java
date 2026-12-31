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

import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingCodeSelectionViewModel;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.IchppccodeDao;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/** The codes that a search window gives to the page that opened it. */
@DisplayName("The codes that were ticked in a search window")
@Tag("unit")
@Tag("billing")
class BillingCodeSelectionUnitTest {

    private final BillingCodeSearchViewModelAssembler assembler =
            new BillingCodeSearchViewModelAssembler(mock(BillingServiceDao.class), mock(IchppccodeDao.class));

    @Test
    void shouldKeepTheFirstThree_whenMoreAreTicked() {
        assertThat(assembler.assembleSelection(List.of("a001a", "B002B", "C003C", "D004D"), null))
                .isEqualTo(new BillingCodeSelectionViewModel("A001A", "B002B", "C003C", ""));
        assertThat(assembler.assembleSelection(List.of("A001A"), null))
                .isEqualTo(new BillingCodeSelectionViewModel("A001A", "", "", ""));
    }

    @Test
    void shouldBeEmpty_whenNothingIsTicked() {
        assertThat(assembler.assembleSelection(null, null)).isEqualTo(new BillingCodeSelectionViewModel("", "", "", ""));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "document.forms[1].elements['servicecode0'].value",
        "document.forms[1].elements['servicecode11'].value",
        "document.forms[0].elements['serviceCode0'].value",
        "document.forms[0].elements['serviceCode11'].value",
        "document.serviceform.xml_other1.value"
    })
    void shouldPreserveSupportedAttachmentTarget(String target) {
        assertThat(assembler.assembleSelection(List.of("A007A"), target).nameFSafe()).isEqualTo(target);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "document.forms[1].elements['servicecode0'].value;alert(1)",
        "document.forms[1].elements['servicecode0\\'];alert(1)//'].value",
        "document.forms[1].elements['servicecode0'].innerHTML",
        "document.forms[2].elements['servicecode0'].value",
        "document.forms[1].elements['demographic_no'].value",
        "document.forms[1].elements['servicecode0'].value\n",
        "document.forms[alert(1)].elements['servicecode0'].value",
        "<script>alert(1)</script>"
    })
    void shouldRejectExecutableOrUnsupportedAttachmentTarget(String target) {
        assertThat(assembler.assembleSelection(List.of("A007A"), target).nameFSafe()).isEmpty();
    }
}
