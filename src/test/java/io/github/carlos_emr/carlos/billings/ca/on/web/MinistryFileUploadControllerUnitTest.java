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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@Tag("billing")
@DisplayName("The forms for a file of the Ministry")
class MinistryFileUploadControllerUnitTest {

    private final MinistryFileUploadController controller = new MinistryFileUploadController();

    @ParameterizedTest
    @ValueSource(strings = {"show", "showEligibilityForm"})
    void shouldNeedTheRightToAdministerBilling_forEveryForm(String handler) {
        DeclaredRights.assertNeeds(controller, handler, "w", "_admin.billing");
    }

    @Test
    void shouldAskForAnEligibilityFile_onAFormOfItsOwn() {
        assertThat(controller.show()).isEqualTo("billing/CA/ON/billingONUpload");
        assertThat(controller.showEligibilityForm()).isEqualTo("billing/CA/ON/billingOBECEA");
    }
}
