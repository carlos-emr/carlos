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
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * BC billing code pages (Add Code, Add Private Code, a code's Edit) that the container renders: the browser checks
 * behind them only run once the pages are reachable, so these pin the markup their scripts rely on.
 *
 * @since 2026-10-17
 */
@DisplayName("BC billing code forms")
@Tag("unit")
@Tag("billing")
class BcBillingCodeFormsRegressionTest {

    private static final Path BC_JSP = Path.of("src", "main", "webapp", "WEB-INF", "jsp", "billing", "CA", "BC");
    private static final Path BC_JS = Path.of("src", "main", "webapp", "js", "billing", "CA", "BC");

    private static String read(String page) throws IOException {
        return Files.readString(BC_JSP.resolve(page), StandardCharsets.UTF_8);
    }

    private static String readJs(String script) throws IOException {
        return Files.readString(BC_JS.resolve(script), StandardCharsets.UTF_8);
    }

    @ParameterizedTest
    @ValueSource(strings = {"billingAddCode.jsp", "billingAddPrivateCode.jsp"})
    @DisplayName("should name the Add form the way its price check looks it up")
    void shouldNameAddForm_forItsPriceCheck(String page) throws IOException {
        String jsp = read(page);
        String js = readJs("billingAddCode.js");

        // checkUnits() reads document.BillingAddCodeForm; without the name it throws and the form posts unchecked.
        assertThat(js).contains("document.BillingAddCodeForm");
        assertThat(jsp)
                .contains("<form name=\"BillingAddCodeForm\" action=\"${pageContext.request.contextPath}/billing/CA/BC/" + page.replace(".jsp", "") + "\" method=\"post\" data-on-submit=\"billing.bc.fee.checkUnits\"")
                .contains("<carlos:script src=\"/js/billing/CA/BC/billingAddCode.js\" defer=\"defer\"/>");
    }

    @ParameterizedTest
    @ValueSource(strings = {"billingAddCode.jsp", "billingCodeAdjust.jsp"})
    @DisplayName("should not call a setValues the page never defines when it opens")
    void shouldNotCallUndefinedSetValues_whenPageOpens(String page) throws IOException {
        String jsp = read(page);

        assertThat(jsp).doesNotContain("setValues");
    }

    @Test
    @DisplayName("should take Add Code's service code in a text box")
    void shouldTakeServiceCode_inTextBox() throws IOException {
        String jsp = read("billingAddCode.jsp");

        // As a checkbox the field could only ever send "on", never the code typed for it.
        assertThat(jsp)
                .contains("<input type=\"text\" name=\"code\" maxlength=\"5\" ")
                .doesNotContain("<input type=\"checkbox\" name=\"code\"");
    }

    @Test
    @DisplayName("should show and post a missing fee row date as empty on a code's Edit page")
    void shouldShowMissingDate_asEmptyOnEditPage() throws IOException {
        String jsp = read("billingEditCode.jsp");

        // fmt:formatDate leaves null dates empty instead of rendering the literal word "null".
        assertThat(jsp)
                .contains("<fmt:formatDate value=\"${bs.billingserviceDate}\" pattern=\"yyyy-MM-dd\" var=\"serviceDate\"/>")
                .contains("<fmt:formatDate value=\"${bs.terminationDate}\" pattern=\"yyyy-MM-dd\" var=\"terminationDate\"/>")
                .doesNotContain("String.valueOf(bs.getBillingserviceDate())")
                .doesNotContain("String.valueOf(bs.getTerminationDate())");
    }

    @Test
    @DisplayName("should show the saved fee row dates whatever shape the save answers them in")
    void shouldShowSavedDates_whateverTheirShape() throws IOException {
        String jsp = read("billingEditCode.jsp");
        String js = readJs("billingEditCode.js");

        assertThat(jsp).contains("<carlos:script src=\"/js/billing/CA/BC/billingEditCode.js\" defer=\"defer\"/>");
        // The save answers dates as epoch milliseconds, and an open-ended row's end date can be null; reading
        // .time off either left the row stuck in edit mode or showed NaN.
        assertThat(js)
                .contains("function shownDate(value) {")
                .contains("if (value === null || value === undefined || value === '') {")
                .contains("const d = new Date(typeof value === 'object' ? value.time : value);")
                // In UTC, so a browser west of a UTC server does not show the day before.
                .contains("d.getUTCFullYear() + '-' + String(d.getUTCMonth() + 1).padStart(2, '0') + '-' + String(d.getUTCDate()).padStart(2, '0')")
                .contains("textContent = shownDate(data.billingserviceDate);")
                .contains("textContent = shownDate(data.terminationDate);")
                .doesNotContain("data.billingserviceDate.time")
                .doesNotContain("data.terminationDate.time");
    }
}
