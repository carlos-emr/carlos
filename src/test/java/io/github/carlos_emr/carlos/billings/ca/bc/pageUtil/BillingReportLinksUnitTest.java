/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * This file is part of CARLOS EMR. See LICENSE for terms.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;

/**
 * The billing reports of British Columbia, which link each bill.
 *
 * @since 2026-12-31
 */
@DisplayName("Links of the BC billing reports")
@Tag("unit")
@Tag("billing")
class BillingReportLinksUnitTest {

    private static final Pattern ADDRESS = Pattern.compile("\\$\\{pageContext\\.request\\.contextPath\\}(/[\\w/]+)");

    /** The report of flu shots sent every other bill to an address that nothing answers. */
    @ParameterizedTest
    @ValueSource(strings = {"billed", "billob", "flu", "unsettled"})
    void shouldLeadToAPage_fromEveryLink(String report) throws IOException {
        String fragment = Files.readString(
                Path.of("src/main/webapp/WEB-INF/jsp/billing/CA/BC/billingReport_" + report + ".jspf"), StandardCharsets.UTF_8);

        List<String> addresses = ADDRESS.matcher(fragment).results().map(link -> link.group(1)).distinct().toList();

        assertThat(addresses).contains("/billing/CA/BC/billingView").allMatch(PageRoutes::has);
    }
}
