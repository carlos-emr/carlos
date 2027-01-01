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
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * BC Administration ▸ Billing ▸ Manage Referral Doctors, as pages: the list ({@code billingManageReferralDoc.jsp})
 * and the Add / Update form ({@code billingAddReferralDoc.jsp}). These pin the markup that lets a doctor's Edit
 * update that doctor, the form's own checks run, and both pages work inside and outside the Administration panel.
 *
 * @since 2026-10-17
 */
@DisplayName("BC referral doctor pages")
@Tag("unit")
@Tag("billing")
class BcReferralDoctorPagesRegressionTest {

    private static final Path BC_JSP = Path.of("src", "main", "webapp", "WEB-INF", "jsp", "billing", "CA", "BC");
    private static final Path BC_JS = Path.of("src", "main", "webapp", "js", "billing", "CA", "BC");

    private static String read(String page) throws IOException {
        return Files.readString(BC_JSP.resolve(page), StandardCharsets.UTF_8);
    }

    private static String readJs(String script) throws IOException {
        return Files.readString(BC_JS.resolve(script), StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("should name the form the way its billing number check and the panel look it up")
    void shouldNameForm_forItsCheckAndThePanel() throws IOException {
        String jsp = read("billingAddReferralDoc.jsp");
        String js = readJs("billingAddReferralDoc.js");

        // The billing-number check reads the form by its name, AddReferralDocForm, and the panel's submit binding finds
        // it by its id, addReferralDocform. Without either, the check threw, the form posted unchecked, and Save left
        // the Administration panel.
        assertThat(jsp)
                .contains("<form name=\"AddReferralDocForm\" id=\"addReferralDocform\"")
                .contains("action=\"${pageContext.request.contextPath}/billing/CA/BC/AddReferralDoc\" method=\"post\"")
                .contains("data-start=\"billing.bc.addReferralDoc\"")
                .contains("<carlos:script src=\"/js/billing/CA/BC/billingAddReferralDoc.js\" defer=\"defer\"/>")
                .doesNotContain("style=\"addReferralDocform\"");
        assertThat(js)
                .contains("document.AddReferralDocForm")
                .contains("referral_no")
                .contains("form.addEventListener('submit', checkBillingNumber);")
                .contains("window.registerFormSubmit('addReferralDocform', 'dynamic-content');");
    }

    @Test
    @DisplayName("should stop the panel's own submit handler when the billing number is refused")
    void shouldStopPanelSubmit_whenBillingNumberRefused() throws IOException {
        String js = readJs("billingAddReferralDoc.js");

        // registerFormSubmit posts by AJAX from a submit handler of its own; returning false alone does not stop it.
        assertThat(js)
                .containsSubsequence("function refuseSubmit(event) {", "event.preventDefault();",
                        "event.stopImmediatePropagation();", "return false;")
                .containsSubsequence("window.alert('You must enter a Billing Number');", "return refuseSubmit(event);",
                        "window.alert('Billing Number must be digits');", "return refuseSubmit(event);");
    }

    @ParameterizedTest
    @CsvSource({
            "billingAddReferralDoc.jsp, billingAddReferralDoc.js",
            "billingManageReferralDoc.jsp, billingManageReferralDoc.js"
    })
    @DisplayName("should call the panel's registerFormSubmit only where the panel defines it")
    void shouldCallRegisterFormSubmit_onlyWhereDefined(String page, String script) throws IOException {
        assertThat(read(page)).contains("<carlos:script src=\"/js/billing/CA/BC/" + script + "\" defer=\"defer\"/>");
        // Only administration/index.jsp defines it; opened on their own the pages threw a ReferenceError.
        assertThat(readJs(script))
                .containsSubsequence("if (typeof window.registerFormSubmit === 'function') {", "window.registerFormSubmit('");
    }
}
