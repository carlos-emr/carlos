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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import io.github.carlos_emr.carlos.billings.ca.on.support.BillingOnRequestParameters;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The SLI code on the Ontario shortcut confirmation page: the posted value has
 * no pipe, and it reads "Not Applicable" only when blank or the clinic number (#7141).
 */
@Tag("unit")
@Tag("billing")
class BillingShortcutPg2SliLabelUnitTest {

    @Test
    void shouldReturnWholeValue_whenValueHasNoPipe() {
        assertThat(BillingShortcutPg2Service.splitOnPipeAfter("HDS ")).isEqualTo("HDS ");
    }

    @Test
    void shouldReturnTextAfterPipe_whenValueHasPipe() {
        assertThat(BillingShortcutPg2Service.splitOnPipeAfter("00|Clinic Visit")).isEqualTo("Clinic Visit");
    }

    @Test
    void shouldReturnEmpty_whenValueIsNull() {
        assertThat(BillingShortcutPg2Service.splitOnPipeAfter(null)).isEmpty();
    }

    @Test
    void shouldShowSliCode_whenClinicNoIsUnset() {
        assertThat(BillingShortcutPg2Service.isSliNotApplicable("HDS ", "")).isFalse();
    }

    @Test
    void shouldDistinguishServiceLocations_whenSelectionIsMissingOrReal() {
        assertThat(BillingShortcutPg2Service.isSliNotApplicable(null, "1234")).isTrue();
        assertThat(BillingShortcutPg2Service.isSliNotApplicable("HOP", null)).isFalse();
        assertThat(BillingShortcutPg2Service.isSliNotApplicable("HOP", "1234")).isFalse();
    }

    @Test
    void shouldBeNotApplicable_whenSliIsTheClinicNumber() {
        assertThat(BillingShortcutPg2Service.isSliNotApplicable("1234", "1234")).isTrue();
    }

    @Test
    void shouldBeNotApplicable_whenSliIsBlank() {
        assertThat(BillingShortcutPg2Service.isSliNotApplicable("", "1234")).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"' OFF ',OFF", "HED,HED", "OTN,OTN", "1234,1234", "OFF|Office,Office"})
    void shouldShowServiceLocation_whenSelectionIsBareOrLabelled(String posted, String expected) {
        assertThat(BillingOnRequestParameters.sliLabel(posted)).isEqualTo(expected);
    }
}
