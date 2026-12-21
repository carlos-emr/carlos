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

import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingCodeUpdateViewModel;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

/** Unit coverage for {@code BillingCodeUpdateViewModelAssembler} edit-screen state assembly. */
@DisplayName("BillingCodeUpdateViewModelAssembler")
@Tag("unit")
@Tag("billing")
class BillingCodeUpdateViewModelAssemblerUnitTest {

    @Test
    void shouldOnlySelectParameters_withCodePrefix() {
        BillingCodeUpdateViewModelAssembler assembler = new BillingCodeUpdateViewModelAssembler();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("update", "Confirm");
        request.setParameter("decode_A001A", "on");
        request.setParameter("code_B002B", "on");

        BillingCodeUpdateViewModel model = assembler.assemble(request, null);

        assertThat(model.getMode()).isEqualTo(BillingCodeUpdateViewModel.Mode.CONFIRM_SELECTION);
        assertThat(model.getSelected0()).isEqualTo("B002B");
        assertThat(model.getSelected1()).isEmpty();
    }

    @Test
    void shouldReturnUpdateMode_whenUpdateParamPresent() {
        BillingCodeUpdateViewModelAssembler assembler = new BillingCodeUpdateViewModelAssembler();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("update", "update A001A");

        BillingCodeUpdateViewModel model = assembler.assemble(request, null);

        assertThat(model.getMode()).isEqualTo(BillingCodeUpdateViewModel.Mode.UPDATE_DESCRIPTION);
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
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("update", "Confirm");
        request.setParameter("nameF", target);
        request.setParameter("code_A007A", "on");
        var model = new BillingCodeUpdateViewModelAssembler().assemble(request, null);
        assertThat(model.getNameFSafe()).isEqualTo(target);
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
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("update", "Confirm");
        request.setParameter("nameF", target);
        request.setParameter("code_A007A", "on");
        var model = new BillingCodeUpdateViewModelAssembler().assemble(request, null);
        assertThat(model.getNameFSafe()).isEmpty();
    }
}
