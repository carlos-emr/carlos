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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Covers the server-side transform of Ontario MOH ES/OU reports (#7425). Chromium 161 removed
 * {@code XSLTProcessor}, so the report page can no longer transform in the browser.
 *
 * <p>Runs the real bundled stylesheets against FAKE reports.</p>
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("billing")
class BillingMohReportHtmlComposerUnitTest {

    private static final Path STYLESHEETS = Path.of("src/main/webapp/billing/CA/ON");

    private static String esReport(String reportName) {
        return "<?xml version=\"1.0\"?><REPORT><REPORT-DTL><REPORT-NAME>" + reportName
                + "</REPORT-NAME><REPORT-ID>FAKE-ES-0001</REPORT-ID><REPORT-DATE>20261221</REPORT-DATE>"
                + "</REPORT-DTL><GROUP><GROUP-DTL><GROUP-TYPE>FAKE</GROUP-TYPE><GROUP-ID>0000</GROUP-ID>"
                + "<GROUP-NAME>FAKE-GROUP</GROUP-NAME></GROUP-DTL><PROVIDER><PROVIDER-DTL>"
                + "<PROVIDER-NUMBER>000000</PROVIDER-NUMBER><PROVIDER-LAST-NAME>FAKE-DOCTOR</PROVIDER-LAST-NAME>"
                + "</PROVIDER-DTL></PROVIDER></GROUP></REPORT>";
    }

    private static Optional<String> compose(String report, String stylesheet) throws IOException {
        try (InputStream xsl = Files.newInputStream(STYLESHEETS.resolve(stylesheet + ".xsl"))) {
            return BillingMohReportHtmlComposer.compose(report, xsl);
        }
    }

    @Test
    @DisplayName("should render report text when an ES report is valid")
    void shouldRenderReportText_whenEsReportIsValid() throws IOException {
        Optional<String> html = compose(esReport("FAKE ERROR SUMMARY"), "ES");

        assertThat(html).isPresent();
        assertThat(html.get())
                .contains("FAKE ERROR SUMMARY", "FAKE-ES-0001", "FAKE-DOCTOR", "<header", "<section")
                // The stylesheet's own root carries the class of the report's base style.
                .startsWith("<article class=\"moh-report moh-report-es\">")
                .endsWith("</article>")
                // The fragment goes inside the page's own <div id="MOHreport">.
                .doesNotContain("<html", "<body", "</body>");
    }

    @Test
    @DisplayName("should render report text when an OU report is valid")
    void shouldRenderReportText_whenOuReportIsValid() throws IOException {
        String report = "<REPORT><REPORT-DTL><REPORT-NAME>FAKE OUTSIDE USE</REPORT-NAME>"
                + "<REPORT-ID>FAKE-OU-0001</REPORT-ID><REPORT-PERIOD-START>20261101</REPORT-PERIOD-START>"
                + "</REPORT-DTL><GROUP><PROVIDER><PATIENT><PATIENT-DTL><PATIENT-LAST-NAME>FAKE-PATIENT"
                + "</PATIENT-LAST-NAME></PATIENT-DTL><SERVICE-DTL1><SERVICE-DATE>20261102</SERVICE-DATE>"
                + "</SERVICE-DTL1></PATIENT></PROVIDER></GROUP></REPORT>";

        Optional<String> html = compose(report, "OU");

        assertThat(html).isPresent();
        assertThat(html.get()).contains("FAKE OUTSIDE USE", "FAKE-OU-0001", "FAKE-PATIENT")
                .startsWith("<article class=\"moh-report moh-report-ou\">").endsWith("</article>");
    }

    @Test
    @DisplayName("should render a report when its file starts with a byte order mark")
    void shouldRenderReport_whenFileStartsWithByteOrderMark() throws IOException {
        // A file saved with a UTF-8 byte order mark is read as text starting with U+FEFF, which the
        // XML parser refuses as content before the prolog; the browser transform this replaced
        // accepted it (#7425 review).
        Optional<String> html = compose("\uFEFF" + esReport("FAKE BOM SUMMARY"), "ES");

        assertThat(html).isPresent();
        assertThat(html.get()).contains("FAKE BOM SUMMARY");
    }

    @Test
    @DisplayName("should escape markup-like text when a report field contains tags")
    void shouldEscapeMarkupLikeText_whenReportFieldContainsTags() throws IOException {
        Optional<String> html = compose(esReport("&lt;script&gt;alert(1)&lt;/script&gt; &amp;lt;b&amp;gt;"), "ES");

        assertThat(html).isPresent();
        assertThat(html.get())
                .contains("&lt;script&gt;alert(1)&lt;/script&gt;", "&amp;lt;b&amp;gt;")
                .doesNotContainIgnoringCase("<script");
    }

    @Test
    @DisplayName("should refuse a report when it has a DOCTYPE")
    void shouldRefuse_whenReportHasDoctype() throws IOException {
        String report = "<?xml version=\"1.0\"?><!DOCTYPE REPORT [<!ENTITY x SYSTEM \"file:///etc/passwd\">]>"
                + "<REPORT><REPORT-DTL><REPORT-NAME>&x;</REPORT-NAME></REPORT-DTL></REPORT>";

        assertThat(compose(report, "ES")).isEmpty();
    }

    @Test
    @DisplayName("should refuse a report when its root is not REPORT")
    void shouldRefuse_whenRootIsNotReport() throws IOException {
        assertThat(compose("<OTHER><REPORT-DTL><REPORT-NAME>FAKE</REPORT-NAME></REPORT-DTL></OTHER>", "ES"))
                .isEmpty();
    }

    @Test
    @DisplayName("should refuse a report when it holds nothing to show")
    void shouldRefuse_whenReportHasNoContent() throws IOException {
        assertThat(compose("<REPORT/>", "ES")).isEmpty();
        assertThat(compose("<REPORT> <OTHER>FAKE</OTHER> </REPORT>", "OU")).isEmpty();
    }

    @Test
    @DisplayName("should keep only the body content when the stylesheet writes a whole document")
    void shouldKeepBodyContent_whenStylesheetWritesAWholeDocument() {
        String stylesheet = "<xsl:stylesheet version=\"1.0\" xmlns:xsl=\"http://www.w3.org/1999/XSL/Transform\">"
                + "<xsl:template match=\"/\"><html><head><title>FAKE title</title></head><body><p><xsl:value-of "
                + "select=\"REPORT/REPORT-DTL/REPORT-ID\"/></p><p>FAKE</p></body></html></xsl:template></xsl:stylesheet>";

        assertThat(BillingMohReportHtmlComposer.compose(esReport("FAKE"),
                new java.io.ByteArrayInputStream(stylesheet.getBytes(java.nio.charset.StandardCharsets.UTF_8))))
                .hasValue("<p>FAKE-ES-0001</p><p>FAKE</p>");
    }

    @Test
    @DisplayName("should refuse a report when its XML is malformed")
    void shouldRefuse_whenXmlIsMalformed() throws IOException {
        assertThat(compose("<REPORT><REPORT-DTL>FAKE", "ES")).isEmpty();
        assertThat(compose("", "ES")).isEmpty();
        assertThat(compose(null, "ES")).isEmpty();
    }
}
