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
package io.github.carlos_emr.carlos.form;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("FrmController redirect construction")
@Tag("unit")
@Tag("security")
class FrmControllerRedirectUnitTest {

    @Test
    @DisplayName("should encode form_link before redirecting to FormSaved")
    void shouldEncodeFormLink_whenBuildingFormSavedRedirect() {
        String redirect = FrmController.formSavedRedirectUrl(
                "/carlos",
                "formDischargeSummary.jsp&demographic_no=999",
                "save?demographic_no=123&formId=456");

        assertThat(redirect).isEqualTo(
                "/carlos/form/FormSaved?form_link=formDischargeSummary.jsp%26demographic_no%3D999"
                        + "&demographic_no=123&formId=456");
    }

    @Test
    @DisplayName("should reject non-save forward actions")
    void shouldRejectForwardAction_whenNonSave() {
        assertThatThrownBy(() -> FrmController.formSavedRedirectUrl(
                "/carlos",
                "formDischargeSummary.jsp",
                "https://evil.example"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should reject unsafe FormSaved redirect shape")
    void shouldRejectRedirect_whenFormSavedShapeUnsafe() {
        assertThatThrownBy(() -> FrmController.formSavedRedirectUrl(
                "//evil.example",
                "formDischargeSummary.jsp",
                "save?demographic_no=123"))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> FrmController.formSavedRedirectUrl(
                "/carlos",
                "formDischargeSummary.jsp",
                "save?next=%0d%0aLocation:%20https://evil.example"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
