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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Renders {@code billingValidationError.jsp}, the answer to every {@link BillingValidationException} of the
 * Ontario billing controllers, with the exception the page servlet leaves on the request.
 *
 * @since 2026-12-10
 */
@Tag("integration")
@Tag("billing")
class BillingValidationErrorJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/billing/CA/ON/billingValidationError.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).jsp(PAGE).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void shouldNameTheRegistryCode_whenTheRegistryRefusalIsRaised() throws Exception {
        Document html = render(new BillingValidationException(
                BillingValidationException.PublicReason.REGISTRY_CODE_NOT_OFFERED));

        assertThat(html.select("div.alert").text())
                .contains(BillingValidationException.PublicReason.REGISTRY_CODE_NOT_OFFERED.publicMessage())
                .contains("No data was saved");
    }

    @Test
    void shouldSayNothingWasSaved_whenAHospitalBillDateCannotBePriced() throws Exception {
        Document html = render(new BillingValidationException(
                BillingValidationException.PublicReason.HOSPITAL_DATE_NOT_PRICED));

        assertThat(html.select("div.alert").text())
                .contains(BillingValidationException.PublicReason.HOSPITAL_DATE_NOT_PRICED.publicMessage())
                .doesNotContain("Billing information could not be validated.");
    }

    @Test
    void shouldShowTheGenericText_whenAnyOtherValidationFailureIsRaised() throws Exception {
        Document html = render(new BillingValidationException("PRIVATE_PATIENT detail"));

        assertThat(html.select("div.alert").text())
                .contains("Billing information could not be validated.")
                .doesNotContain("disease registry")
                .doesNotContain("PRIVATE_PATIENT");
    }

    private static Document render(Exception failure) throws Exception {
        return server.request(PAGE)
                .header("Accept-Language", "en-CA")
                .post()
                .render(request -> request.setAttribute("exception", failure))
                .assertOk()
                .document();
    }
}
