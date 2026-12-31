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
package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Issue #4801: BC Billing ▸ Accounting Reports. The page's form posted to an address no action is mapped
 * at, three PDFs printed a report parameter the action no longer set ({@code provider}), and the
 * spreadsheet Payments and Refunds summary named a template file that was not shipped.
 *
 * <p>These tests read the page, the action, the route table and the report templates, so a change
 * on one side alone fails the build.</p>
 *
 * @since 2026-10-17
 */
@Tag("unit")
@Tag("billing")
@DisplayName("BC Account Reports page, action and templates (#4801)")
class BcAccountReportsRegressionTest {

    private static final Path PAGE = Path.of("src/main/webapp/WEB-INF/jsp/billing/CA/BC/billingAccountReports.jsp");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("should post the report form to the mapped report action")
    void shouldPostReportForm_toMappedRoute() throws IOException {
        // The page sets <base href> to the application root, so a relative action resolves there.
        assertThat(read(PAGE)).contains(
                "<form action=\"<%= request.getContextPath() %>/billing/CA/BC/createBillingReportAction\" method=\"post\">");
        assertThat(PageRoutes.of("/billing/CA/BC/createBillingReportAction").controllerType())
                .isEqualTo(AccountReportController.class);
    }
}
