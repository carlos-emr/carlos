/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.math.BigDecimal;
import java.util.Date;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.billings.ca.bc.MSP.CheckBillingData;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.HtmlTeleplanHelper;

import static org.assertj.core.api.Assertions.assertThat;

/** Unit tests for {@link TeleplanSimulationViewModelAssembler}. */
@Tag("unit")
@Tag("billing-bc")
@DisplayName("TeleplanSimulationViewModelAssembler")
class TeleplanSimulationViewModelAssemblerUnitTest {

    @Test
    void shouldParseHeaderClaimsErrorsAndFooter_fromGeneratedTeleplanHtml() {
        String errorRow = new CheckBillingData().printErrorMsg("42", "Invoice 12 — bad <input>");
        String html = HtmlTeleplanHelper.htmlHeaderGen(errorRow)
                + HtmlTeleplanHelper.htmlNewProviderSection("12345", new Date())
                + HtmlTeleplanHelper.htmlLine("42", "12", "FAKE, PATIENT", "9012372173",
                        "20261201", "00100", "23.00", "780", "", "")
                + HtmlTeleplanHelper.wcbHtmlLine("7", "13", "FAKE, WORKER", "9012372173",
                        "20261202", "19950", "50.00", "800", "", "")
                + HtmlTeleplanHelper.htmlFooter("", 2, new BigDecimal("73.00"))
                + HtmlTeleplanHelper.htmlBottom();

        TeleplanSimulationViewModelAssembler.ParsedReport parsed =
                TeleplanSimulationViewModelAssembler.parseReport(html);

        assertThat(parsed.fallbackText()).isNull();
        assertThat(parsed.rows()).isNotEmpty();

        TeleplanSimulationViewModel.ReportRow redRow = parsed.rows().stream()
                .filter(row -> "red".equals(row.bgColor()))
                .findFirst().orElseThrow();
        assertThat(redRow.cells()).singleElement().satisfies(cell -> {
            assertThat(cell.colspan()).isEqualTo("11");
            assertThat(cell.hasLink()).isTrue();
            assertThat(cell.linkPage()).isEqualTo("reprocessBill");
            assertThat(cell.linkParam()).isEqualTo("billingmaster_no");
            assertThat(cell.linkId()).isEqualTo("42");
            assertThat(cell.text()).isEqualTo("Invoice 12 — bad <input>");
        });

        assertThat(parsed.rows().stream()
                .flatMap(row -> row.cells().stream())
                .filter(TeleplanSimulationViewModel.ReportCell::hasLink))
                .extracting(TeleplanSimulationViewModel.ReportCell::linkPage,
                        TeleplanSimulationViewModel.ReportCell::linkParam,
                        TeleplanSimulationViewModel.ReportCell::linkId)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("reprocessBill", "billingmaster_no", "42"),
                        org.assertj.core.groups.Tuple.tuple("reprocessBill", "billingmaster_no", "0000042"),
                        org.assertj.core.groups.Tuple.tuple("billingTeleplanCorrectionWCB", "billing_no", "0000007"));

        assertThat(parsed.rows().getLast().cells())
                .extracting(TeleplanSimulationViewModel.ReportCell::text)
                .containsExactly("Report total: 2 RECORDS PROCESSED", "TOTAL: 73.00");
    }

    @Test
    void shouldRejectDisallowedLinkTargetsAndColors_whenParsingUntrustedMarkup() {
        String html = "<table><tr bgcolor='purple'><td>"
                + "<a href='#' onclick=\"openBrWindow('https://evil.example?billingmaster_no=1','','')\">bad</a>"
                + "</td><td><a href='#' onclick=\"openBrWindow('reprocessBill?billing_no=1','','')\">wrongParam</a>"
                + "</td></tr></table>";

        TeleplanSimulationViewModelAssembler.ParsedReport parsed =
                TeleplanSimulationViewModelAssembler.parseReport(html);

        assertThat(parsed.rows()).singleElement().satisfies(row -> {
            assertThat(row.bgColor()).isEmpty();
            assertThat(row.cells()).allSatisfy(cell -> assertThat(cell.hasLink()).isFalse());
            assertThat(row.cells()).extracting(TeleplanSimulationViewModel.ReportCell::text)
                    .containsExactly("bad", "wrongParam");
        });
    }

    @Test
    void shouldReturnFallbackText_whenReportHasNoTable() {
        TeleplanSimulationViewModelAssembler.ParsedReport parsed =
                TeleplanSimulationViewModelAssembler.parseReport("preview <script>alert(1)</script>");

        assertThat(parsed.rows()).isEmpty();
        assertThat(parsed.fallbackText()).isEqualTo("preview");
    }
}
