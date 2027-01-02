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

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import io.github.carlos_emr.carlos.utility.PathValidationUtils;

import org.jsoup.Jsoup;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@Tag("billing")
@DisplayName("Billing error-page navigation")
class BillingErrorPageNavigationUnitTest {

    private static final Path JSP_ROOT = Path.of("src/main/webapp/WEB-INF/jsp");

    @ParameterizedTest(name = "{0}")
    @MethodSource("billingErrorPages")
    @DisplayName("should not offer Schedule navigation from billing error pages")
    void shouldNotOfferScheduleNavigation_whenBillingErrorPageRendered(Path jspPath)
            throws Exception {
        String jsp = readJsp(jspPath);

        assertThat(Jsoup.parse(jsp).select("a"))
                .noneMatch(link -> link.attr("href").endsWith("/provider/providercontrol"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("billingErrorPages")
    @DisplayName("should use fixed public guidance for every error source and withhold diagnostic context")
    void shouldWithholdRawDiagnostics_whenBillingErrorPageRendered(Path jspPath) throws Exception {
        String jsp = readJsp(jspPath);
        String executable = jsp.replaceAll("(?s)<%--.*?--%>", "").replaceAll("(?s)<%@.*?%>", "");
        assertThat(jsp).contains("billingErrorMessage", "carlosIncidentId");
        assertThat(executable).doesNotContain("<%", ".getMessage()", ".context()", "${entry.value}");
    }

    @Test
    @DisplayName("should delegate public billing error formatting to OntarioBillingFailures")
    void shouldFormatPublicErrorDetails_inControllerAdvice() throws Exception {
        String advice = Files.readString(Path.of(
                "src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/OntarioBillingFailures.java"));
        assertThat(advice).contains("PublicExceptionDetails.message(", "duringClaimFileGeneration()");
    }

    @Test
    @DisplayName("should not embed JSP syntax in scriptlet comments")
    void shouldNotEmbedJspSyntax_whenDocumentingErrorSources() throws Exception {
        String jsp = readJsp(JSP_ROOT.resolve(
                "billing/CA/ON/billingValidationError.jsp"));

        assertThat(jsp).doesNotContain("<%@ page errorPage=");
    }

    private static Stream<Path> billingErrorPages() {
        return Stream.of(
                JSP_ROOT.resolve("billing/CA/ON/billingFileWriteError.jsp"),
                JSP_ROOT.resolve("billing/CA/ON/billingValidationError.jsp"));
    }

    @Test
    void shouldOfferLoadFailureWording_whenFailureIsNotClaimFileGeneration() throws Exception {
        String jsp = readJsp(JSP_ROOT.resolve("billing/CA/ON/billingFileWriteError.jsp"));

        assertThat(jsp).contains("billingDataLoadOnly", "Billing data could not be loaded",
                "OHIP claim file generation failed");
    }

    private static String readJsp(Path jspPath) throws Exception {
        File validatedJsp = PathValidationUtils.validateExistingPath(
                jspPath.toFile(), JSP_ROOT.toFile());
        return Files.readString(validatedJsp.toPath());
    }
}
