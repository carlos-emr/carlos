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

import io.github.carlos_emr.carlos.utility.SafeEncode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("HtmlTeleplanHelper")
@Tag("unit")
class HtmlTeleplanHelperUnitTest {

    @Test
    void shouldLabelCorrectionIdentifiersAsLocal_whenRenderingBothReportHeaders() {
        for (String header : List.of(HtmlTeleplanHelper.htmlNewProviderSection("12345", new java.util.Date()),
                HtmlTeleplanHelper.htmlContentHeaderGen("12345", "20261212", ""))) {
            assertThat(header).contains("style='padding-right:0.75em'>DX3</td>",
                    "align='left' class='bodytext'>LOCAL ID</td>").doesNotContain(">SEQUENCE</td>");
        }
        assertThat(HtmlTeleplanHelper.htmlLine("17", "42", "TEST", "", "", "", "", "", "", "12345"))
                .contains("billingmaster_no=0000017", "style='padding-right:0.75em'>12345</td>", ">0000017</td>");
    }

    @Test
    void shouldEncodeBillingMasterNumber_whenRenderingAdjustmentLink() {
        String html = HtmlTeleplanHelper.htmlLine(
                "1&2=3#4",
                "INV-1",
                "<b>Patient</b>",
                "123&456",
                "2026-06-12",
                "A001A",
                "10.00",
                "250",
                "",
                "");

        assertThat(html)
                .contains("openBrWindow('reprocessBill?billingmaster_no=1%262%3D3%234")
                .contains(SafeEncode.forHtmlContent("<b>Patient</b>"))
                .contains(SafeEncode.forHtmlContent("123&456"))
                .doesNotContain("reprocessBill?billingmaster_no=1&2=3#4")
                .doesNotContain("<b>Patient</b>")
                .doesNotContain(">123&456<");
    }

    @Test
    void shouldEncodeValidationRows_whenRenderingTeleplanErrors() {
        CheckBillingData checkData = new CheckBillingData();

        String errorHtml = checkData.printErrorMsg("1&2=3#4", "bad <message> & more");
        String warningHtml = checkData.printWarningMsg("warn <b>");

        assertThat(errorHtml)
                .contains(SafeEncode.forJavaScriptAttribute(SafeEncode.forUriComponent("1&2=3#4")))
                .contains(SafeEncode.forHtmlContent("bad <message> & more"))
                .doesNotContain("billingmaster_no=1&2=3#4")
                .doesNotContain("bad <message>");
        assertThat(warningHtml)
                .contains(SafeEncode.forHtmlContent("warn <b>"))
                .doesNotContain("warn <b>");

        String headerHtml = HtmlTeleplanHelper.htmlHeaderGen(errorHtml + warningHtml);
        assertThat(headerHtml)
                .contains(errorHtml)
                .contains(warningHtml)
                .doesNotContain("<td colspan='11' class='bodytext'><tr");
    }

    @Test
    void shouldEncodeWcbRowAndLink_whenRenderingWcbClaim() {
        String html = HtmlTeleplanHelper.wcbHtmlLine("1');alert(1);//", "INV", "<img src=x>", "<b>1</b>",
                "20260612", "19950", "10.00", "250", "", "");

        assertThat(html)
                .contains("openBrWindow('billingTeleplanCorrectionWCB?billing_no=")
                .contains(SafeEncode.forHtmlContent("<img src=x>"))
                .doesNotContain("');alert(1)")
                .doesNotContain("<img")
                .doesNotContain("<b>");
    }

    @Test
    void shouldReturnEmpty_whenErrorRowHasNoMessage() {
        assertThat(HtmlTeleplanHelper.adjustBillErrorRow("42", "")).isEmpty();
        assertThat(HtmlTeleplanHelper.wcbCorrectionErrorRow("42", null)).isEmpty();
    }

    @Test
    void shouldEncodeMessageAndId_whenRenderingCorrectionErrorRows() {
        String adjust = HtmlTeleplanHelper.adjustBillErrorRow("1\"onmouseover=\"x", ": bad <b>");
        String wcb = HtmlTeleplanHelper.wcbCorrectionErrorRow("7", ": bad <b>");

        assertThat(adjust)
                .contains("reprocessBill?billingmaster_no=")
                .contains(SafeEncode.forHtmlContent(": bad <b>"))
                .doesNotContain("\"onmouseover")
                .doesNotContain("<b>");
        assertThat(wcb)
                .contains("billingTeleplanCorrectionWCB?billing_no=0000007")
                .doesNotContain("<b>");
    }

    @Test
    void shouldDistinguishTheOverallTotal_whenNoProviderNumberIsPresent() {
        for (String number : new String[]{null, "", "  "}) {
            assertThat(HtmlTeleplanHelper.htmlFooter(number, 2, new java.math.BigDecimal("54.50")))
                    .contains("Report total: 2 RECORDS PROCESSED", "TOTAL: 54.50")
                    .doesNotContain("Billing No:");
        }
    }

    @Test
    void shouldEncodeProviderAndCount_whenRenderingFooter() {
        String footer = HtmlTeleplanHelper.htmlFooter("<b>P</b>", "<i>3</i>", java.math.BigDecimal.TEN);

        assertThat(footer)
                .contains(SafeEncode.forHtmlContent("<b>P</b>"))
                .contains(SafeEncode.forHtmlContent("<i>3</i>"))
                .contains("TOTAL: 10")
                .doesNotContain("<b>")
                .doesNotContain("<i>");
        assertThat(HtmlTeleplanHelper.htmlFooter("P", 3, java.math.BigDecimal.ONE)).contains("Billing No: P: 3 RECORDS");
    }

    @Test
    void shouldBlankPatientColumnsAndEncodeValues_whenRenderingContinuationRow() {
        String html = HtmlTeleplanHelper.continuationLine("42", "<u>01</u>", "<s>1</s>", "<a>", null, "");

        assertThat(html)
                .startsWith("<tr><td class='bodytext'></td><td class='bodytext'></td><td class='bodytext'></td><td class='bodytext'></td>")
                .contains(SafeEncode.forHtmlContent("<u>01</u>"))
                .contains("<td class='bodytext'>0000042</td>")
                .doesNotContain("<u>")
                .doesNotContain("<s>")
                .doesNotContain("<a>");
        assertThat(html.split("<td", -1)).hasSize(12);
    }

    /**
     * The adjust bill page lives under WEB-INF since #1632, so a generated {@code adjustBill.jsp}
     * link 404s. Teleplan reports, WCB checks and billing checks must link to the page's address,
     * which opens the page for a GET with {@code billingmaster_no} (#4343).
     */
    @Test
    @DisplayName("should link generated billing reports to the reprocessBill route, never to adjustBill.jsp")
    void shouldLinkToReprocessBillRoute_inEveryGeneratedReportLink() throws IOException {
        Path sources = projectPath("src/main/java/io/github/carlos_emr/carlos/billings");
        List<String> stale;
        try (Stream<Path> files = Files.walk(sources)) {
            stale = files.filter(file -> file.toString().endsWith(".java"))
                    // a built link ("adjustBill.jsp?...") or a page constant ("adjustBill.jsp")
                    .filter(file -> read(file).contains("adjustBill.jsp?") || read(file).contains("\"adjustBill.jsp"))
                    .map(file -> sources.relativize(file).toString())
                    .toList();
        }

        assertThat(stale).as("Java sources that still link to adjustBill.jsp").isEmpty();
    }

    private static String read(Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(file.toString(), e);
        }
    }

    private static Path projectPath(String relative) {
        Path current = Path.of(System.getProperty("basedir", System.getProperty("user.dir"))).toAbsolutePath();
        for (int up = 0; current != null && up < 6; up++, current = current.getParent()) {
            Path candidate = current.resolve(relative);
            if (Files.isDirectory(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Unable to locate " + relative);
    }
}
