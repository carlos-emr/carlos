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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins form coordinates, normalization, and deferred order validation.
 *
 * @since 2026-11-06
 */
@Tag("unit")
@Tag("billing")
class BillingFormServiceCodeInputUnitTest extends CarlosUnitTestBase {

    /** Coordinates span all groups; the callers check the posted order values themselves. */
    @Test
    void shouldReadAllGroupsAndBoundaryRows_whenCodesArePadded() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("group1_service0", " A007A ");
        request.setParameter("group2", "Middle group");
        request.setParameter("group2_service10", "\tK005A\n");
        request.setParameter("group2_service10_order", "invalid");
        request.setParameter("group3_service19", " A001A ");

        var inputs = BillingFormServiceCodeInput.read(request);

        assertThat(inputs).extracting(BillingFormServiceCodeInput::parameterName)
                .containsExactly("group1_service0", "group2_service10", "group3_service19");
        assertThat(inputs).extracting(BillingFormServiceCodeInput::serviceCode)
                .containsExactly("A007A", "K005A", "A001A");
        assertThat(inputs.get(0).groupName()).isEmpty();
        assertThat(inputs.get(0).order()).isNull();
        assertThat(inputs.get(1).order()).isEqualTo("invalid");
        var row = inputs.get(1).toRow("42", "Family Medicine", 7);
        assertThat(row.getServiceCode()).isEqualTo("K005A");
        assertThat(row.getServiceType()).isEqualTo("42");
        assertThat(row.getServiceTypeName()).isEqualTo("Family Medicine");
        assertThat(row.getServiceGroup()).isEqualTo("Group2");
        assertThat(row.getServiceGroupName()).isEqualTo("Middle group");
        assertThat(row.getServiceOrder()).isEqualTo(7);
        assertThat(row.getStatus()).isEqualTo("A");
    }

    /** A cell without a code must supply no order for a caller to check. */
    @Test
    void shouldOmitBlankRows_whenTheirOrdersAreInvalid() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("group1_service0", " \t\r\n ");
        request.setParameter("group1_service0_order", "invalid");
        request.setParameter("group2_service10", "");
        request.setParameter("group2_service10_order", "invalid");
        request.setParameter("group3_service19_order", "invalid");

        assertThat(BillingFormServiceCodeInput.read(request)).isEmpty();
    }
}
