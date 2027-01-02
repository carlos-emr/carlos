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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.privateBilling;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

@Tag("unit")
@Tag("billing")
class PrivateStatementControllerUnitTest {

    private static final String PAGES = "/billing/CA/BC/privateBilling/";

    private final ClinicSettings settings = new ClinicSettings().set("billregion", "BC");
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final PrivateStatementLoader statements = mock(PrivateStatementLoader.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, PrivateStatementController.class,
            () -> new PrivateStatementController(statements));

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void allowToReadBills() {
        when(rights.hasPrivilege(any(), eq("_billing"), eq("r"), nullable(String.class))).thenReturn(true);
    }

    @AfterEach
    void close() {
        pages.close();
        settings.close();
    }

    private void send(String method, String address, String... parameters) throws Exception {
        request = pages.signedIn(method, PAGES + address);
        for (int i = 0; i < parameters.length; i += 2) {
            request.addParameter(parameters[i], parameters[i + 1]);
        }
        response = pages.send(request);
    }

    @ParameterizedTest
    @CsvSource({"%, %", "'', %", "' 999998 ', 999998"})
    void shouldListWhatIsNotPaid_forTheChosenPractitioner(String sent, String asked) throws Exception {
        var owed = List.of(new BcPrivateBillingSummary(101, "FAKE-DOE, JANE", "999998", "FAKE-Doc", "", "", "O", 2,
                new BigDecimal("125.00"), "2026-12-19"));
        when(statements.unpaid(any(), eq(asked))).thenReturn(owed);

        send("GET", "Statements", "providerId", sent);

        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/BC/privateBilling/viewStatement.jsp");
        assertThat(request.getAttribute("bills")).isEqualTo(owed);
        assertThat(request.getAttribute("providerId")).isEqualTo(asked);
    }

    @Test
    void shouldShowTheStatements_thatWereTicked() throws Exception {
        List<BcPrivateBillingPreview> printed = List.of(mock(BcPrivateBillingPreview.class));
        when(statements.printable(any(), eq(List.of(new BcPrivateBillingBillRef(101, "7"), new BcPrivateBillingBillRef(102, ""))),
                eq("999998"), eq(true))).thenReturn(printed);

        send("POST", "StatementPreview", "providerId", "999998", "billToClinic", "true", "billIds",
                "[{\"demographicNumber\":101,\"recipientId\":\"7\"},{\"demographicNumber\":\"102\",\"recipientId\":\"\"}]");

        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/BC/privateBilling/printPreview.jsp");
        assertThat(request.getAttribute("patientBills")).isEqualTo(printed);
        assertThat(request.getAttribute("billToClinic")).isEqualTo(true);
        assertThat(request.getAttribute("providerId")).isEqualTo("999998");
        assertThat(request.getAttribute("billIds")).as("what the page sends when its options change").isEqualTo(
                "[{\"demographicNumber\":101,\"recipientId\":\"7\"},{\"demographicNumber\":102,\"recipientId\":\"\"}]");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "not-json", "[]", "{}", "[7]", "[{}]", "[{\"demographicNumber\":0}]", "[{\"demographicNumber\":-1}]",
            "[{\"demographicNumber\":\"1 or more\"}]", "[{\"demographicNumber\":9999999999}]",
            "[{\"demographicNumber\":101,\"recipientId\":\"x\"}]", "[{\"demographicNumber\":101},{\"demographicNumber\":\"\"}]"})
    void shouldRefuseTheSelection_whenItCannotBeRead(String selection) throws Exception {
        send("POST", "StatementPreview", selection == null ? new String[0] : new String[] {"billIds", selection});

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(statements);
    }

    @Test
    void shouldRefuseTheStatement_whenTheRecordOfThePatientIsNotForThisUser() throws Exception {
        when(statements.printable(any(), any(), anyString(), anyBoolean()))
                .thenThrow(new SecurityException("missing required patient record access"));

        send("POST", "StatementPreview", "billIds", "[{\"demographicNumber\":101}]");

        assertThat(response.getStatus()).isEqualTo(403);
    }

    @ParameterizedTest
    @CsvSource({"ViewStatement, BC60, &providerview=BC60", "PrintPreview, BC60, &providerview=BC60",
            "ViewStatement, %, ''", "PrintPreview, '', ''"})
    void shouldLeadToThePrivateBills_fromAnOldBookmark(String address, String practitioner, String added) throws Exception {
        send("GET", address, "providerId", practitioner);

        assertThat(response.getRedirectedUrl())
                .isEqualTo(request.getContextPath() + "/billing/CA/BC/reprocessBill?showPRIV=show" + added);
    }

    @ParameterizedTest
    @CsvSource({"GET, Statements", "POST, StatementPreview", "GET, ViewStatement", "GET, PrintPreview"})
    void shouldRefuse_withoutTheRightToReadBills(String method, String address) throws Exception {
        when(rights.hasPrivilege(any(), eq("_billing"), eq("r"), nullable(String.class))).thenReturn(false);

        send(method, address, "billIds", "[{\"demographicNumber\":101}]");

        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(statements);
    }

    @ParameterizedTest
    @CsvSource({"GET, Statements", "POST, StatementPreview", "GET, ViewStatement", "GET, PrintPreview"})
    void shouldNotBeFound_inAnotherProvince(String method, String address) throws Exception {
        settings.set("billregion", "ON");

        send(method, address, "billIds", "[{\"demographicNumber\":101}]");

        assertThat(response.getStatus()).isEqualTo(404);
        verifyNoInteractions(statements);
    }
}
