/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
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
package io.github.carlos_emr.carlos.billing.CA.ON;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.app.mvc.form.FormShape;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingDataLoadException;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFileWriteException;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.billings.ca.on.web.OnMohLReportController;
import io.github.carlos_emr.carlos.billings.ca.on.web.OntarioBillingFailures;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;

@DisplayName("Ontario billing routes")
@Tag("unit")
@Tag("billing")
class OntarioBillingRoutesTest {

    static Stream<Arguments> failuresForTheOperator() {
        return Stream.of(
                arguments(new BillingValidationException("FAKE detail"),
                        "/WEB-INF/jsp/billing/CA/ON/billingValidationError.jsp"),
                arguments(new BillingFileWriteException("FAKE detail", new IOException("FAKE disk")),
                        "/WEB-INF/jsp/billing/CA/ON/billingFileWriteError.jsp"),
                arguments(new BillingDataLoadException("FAKE detail"),
                        "/WEB-INF/jsp/billing/CA/ON/billingFileWriteError.jsp"));
    }

    @ParameterizedTest
    @MethodSource("failuresForTheOperator")
    @DisplayName("should show the billing page that says what to do instead of the general error page")
    void shouldShowItsBillingErrorPage_forAFailureTheOperatorCanActOn(Exception failure, String page) throws Exception {
        String address = PageRoutes.of(OnMohLReportController.class).getFirst().address();
        OnMohLReportController controller = mock(OnMohLReportController.class);
        when(controller.show(any(), any(), any(), any(), any(), any())).thenThrow(failure);
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_admin.billing"), eq(SecurityInfoManager.WRITE), isNull(String.class)))
                .thenReturn(true);

        try (PageServletFixture pages = PageServletFixture.with(
                rights, OnMohLReportController.class, () -> controller, OntarioBillingFailures.class)) {
            MockHttpServletRequest request = pages.signedIn("GET", address);
            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getForwardedUrl()).isEqualTo(page);
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(request.getAttribute("exception")).as("what the page explains").isInstanceOf(Exception.class);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"/BillingInvoicePrint", "/BillingInvoiceListPrint"})
    @DisplayName("should let nothing answer in place of an invoice PDF")
    void shouldStreamInvoicePdf_withoutFormValuesOrPages(String address) {
        PageRoutes.Route route = PageRoutes.of(address);

        // A form value that cannot be read would answer with a page before the controller runs.
        assertThat(FormShape.of(route.controllerType()).names()).isEmpty();
        assertThat(route.outcomes()).isEmpty();
        assertThat(route.flags()).contains("bare");
    }
}
