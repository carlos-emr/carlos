/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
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
 * Modifications by CARLOS Contributors, 2026: rewritten from BcCsvDownloadUnitTest.java, BcAccountReportsRegressionTest.java and BcRemittanceSummaryReportRegressionTest.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;

import io.github.carlos_emr.OscarDocumentCreator;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillingRows.RemittanceRow;
import io.github.carlos_emr.carlos.entities.MSPBill;
import io.github.carlos_emr.carlos.entities.Provider;
import io.github.carlos_emr.carlos.entities.S21;

/** @since 2026-10-15 */
@DisplayName("Contents of the accounting reports of British Columbia")
@Tag("unit")
@Tag("billing")
class AccountReportComposerUnitTest {

    private static final Path TEMPLATES = Path.of("src/main/resources").resolve(AccountReportComposer.FOLDER);

    private final AccountReportComposer reports = new AccountReportComposer();

    private static AccountReportForm asked(String type, String account, String payee, String provider) {
        return new AccountReportForm("pdf", type, account, payee, provider, "20261101", "20261130", true, true, true, true, "7");
    }

    private static Provider provider(String number, String lastName) {
        Provider provider = new Provider();
        provider.setProviderNo(number);
        provider.setFirstName("FAKE");
        provider.setLastName(lastName);
        return provider;
    }

    private static MSPBill bill(String insurer, String amount) {
        MSPBill bill = new MSPBill();
        bill.billingtype = insurer;
        bill.amount = amount;
        bill.billMasterNo = "9001";
        bill.demoNo = "1";
        bill.providerFirstName = "FAKE";
        bill.providerLastName = "Serviceperson";
        bill.setAmtOwing("0.00");
        bill.paymentMethod = "1";
        bill.paymentDate = "20261101";
        bill.serviceDate = "20261101";
        return bill;
    }

    /** The account of 999998 belongs to Accountholder; 999997 gave the service; 81234 is the billing number that is paid. */
    private static MockedConstruction<MSPReconcile> clinicWith(MSPBill... lines) {
        return mockConstruction(MSPReconcile.class, (bills, context) -> {
            MSPReconcile.BillSearch found = bills.new BillSearch();
            found.list = new ArrayList<>(List.of(lines));
            when(bills.getBillsByType(any(), any(), any(), any(), any(), anyBoolean(), anyBoolean(), anyBoolean(),
                    anyBoolean(), any())).thenReturn(found);
            when(bills.getPayments(any(), any(), any(), any(), any(), anyBoolean(), anyBoolean(), anyBoolean(),
                    anyBoolean(), any())).thenReturn(found);
            when(bills.getProvider(any(), anyInt())).thenAnswer(call -> switch (call.getArgument(0) + "/" + call.getArgument(1)) {
                case "999998/0" -> provider("999998", "Accountholder");
                case "999997/0" -> provider("999997", "Serviceperson");
                case "81234/1" -> provider("999996", "Payeeperson");
                default -> provider("", "Wrongperson");
            });
            when(bills.getS21Record("7")).thenReturn(new S21());
        });
    }

    private String pdf(AccountReportForm asked) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        reports.writePdf(asked, output);
        try (var pdf = Loader.loadPDF(output.toByteArray())) {
            return new PDFTextStripper().getText(pdf);
        }
    }

    // The templates

    static Set<String> types() {
        return AccountReportComposer.TEMPLATES.keySet();
    }

    private static Set<String> found(String file, String expression) throws IOException {
        return new TreeSet<>(Pattern.compile(expression)
                .matcher(Files.readString(TEMPLATES.resolve(file), StandardCharsets.UTF_8)).results()
                .map((MatchResult match) -> match.group(1)).toList());
    }

    /** A value that is missing prints as "null", without an error. The connection comes from the engine itself. */
    @ParameterizedTest
    @MethodSource("types")
    void shouldGiveATemplate_everyValueThatItPrints(String type) throws IOException {
        try (var clinic = clinicWith(bill("MSP", "23.00"))) {
            var content = reports.contentOf(asked(type, "999998", "81234", "999997"), new MSPReconcile(true));
            Set<String> printed = found(AccountReportComposer.TEMPLATES.get(type), "\\$P\\{(\\w+)\\}");
            printed.remove("REPORT_CONNECTION");

            assertThat(content.values().keySet()).containsAll(printed);
        }
    }

    @ParameterizedTest
    @MethodSource("types")
    void shouldOpenTheTemplate_ofEveryReport(String type) throws IOException {
        try (var template = new OscarDocumentCreator().getDocumentStream(
                AccountReportComposer.FOLDER + AccountReportComposer.TEMPLATES.get(type))) {
            assertThat(template).isNotNull();
        }
    }

    /** It used to load a report that was never there, and the summary answered 500 (#4895). */
    @Test
    void shouldLoadTheParts_thatTheTemplateOfTheSummaryNames() throws IOException {
        assertThat(AccountReportComposer.PARTS_OF_SUMMARY.keySet()).containsExactlyInAnyOrderElementsOf(
                found(AccountReportComposer.TEMPLATES.get("REP_MSPREMSUM"),
                        "<parameter name=\"(\\w+)\" class=\"net\\.sf\\.jasperreports\\.engine\\.JasperReport\""));
    }

    // The people

    /** Accounts Receivable takes the account from each bill. */
    @ParameterizedTest
    @ValueSource(strings = {"REP_INVOICE", "REP_REJ", "REP_WO"})
    void shouldNameTheProvider_whoseAccountItIs(String type) throws IOException {
        try (var clinic = clinicWith(bill("MSP", "23.00"))) {
            assertThat(pdf(asked(type, "999998", "ALL", "ALL"))).contains("Accountholder").doesNotContain("Wrongperson");
        }
    }

    /** A full name does not fit on one line of its box, and the last name used to be missing. */
    @Test
    void shouldPrintTheWholeNames_onTheWriteOffReport() throws IOException {
        try (var clinic = clinicWith(bill("MSP", "23.00"))) {
            assertThat(pdf(asked("REP_WO", "999998", "81234", "999997"))).contains("Accountholder", "Payeeperson", "Serviceperson");
        }
    }

    @Test
    void shouldNamePayeeAndProvider_eachFromTheirOwnNumber() {
        try (var clinic = clinicWith(bill("MSP", "23.00"))) {
            MSPReconcile bills = new MSPReconcile(true);

            assertThat(reports.contentOf(asked("REP_WO", "999998", "81234", "999997"), bills).values())
                    .containsEntry("account", "FAKE Accountholder").containsEntry("payee", "FAKE Payeeperson")
                    .containsEntry("provider", "FAKE Serviceperson");
            assertThat(reports.contentOf(asked("REP_PAYREF", "999998", "81234", "999997"), bills).values())
                    .containsEntry("account", "FAKE Accountholder").containsEntry("payee", "FP")
                    .containsEntry("provider", "FS");
            assertThat(reports.contentOf(asked("REP_PAYREF", "ALL", "ALL", "ALL"), bills).values())
                    .containsEntry("account", "ALL").containsEntry("payee", "ALL").containsEntry("provider", "ALL");
            assertThat(reports.contentOf(asked("REP_MSPREMSUM", null, null, "ALL"), bills).values())
                    .containsEntry("provider", "ALL");
        }
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {"true, true, true, true, ALL", "true, false, true, false, 'ICBC,Private,'",
            "false, true, false, true, 'MSP,WCB,'", "false, false, false, false, ''"})
    void shouldNameTheInsurers_thatWereTicked(boolean icbc, boolean msp, boolean privately, boolean wcb, String named) {
        try (var clinic = clinicWith()) {
            assertThat(reports.contentOf(new AccountReportForm("pdf", "REP_INVOICE", "ALL", "ALL", "ALL", "", "", icbc, msp,
                    privately, wcb, null), new MSPReconcile(true)).values()).containsEntry("insurers", named);
        }
    }

    // Amounts

    @ParameterizedTest
    @CsvSource({
            "REP_PAYREF,Pri,NaN,NaN,NaN",
            "REP_PAYREF_SUM,Pri,NaN,Known amounts only,12.50",
            "REP_PAYREF_SUM,MSP,0.00,Known amounts only,12.50",
            "REP_PAYREF,MSP,Unparsed Teleplan amount: 12.3,Unparsed,12.3",
            "REP_PAYREF_SUM,MSP,Unparsed Teleplan amount: 12.3,Known amounts only,12.50"})
    void shouldSayWhatIsNotCounted_whenAnAmountCannotBeRead(String type, String insurer, String stored, String note,
            String amount) throws IOException {
        MSPBill unknown = bill(insurer, stored);
        unknown.recordUnparsedAmount();
        try (var clinic = clinicWith(unknown, bill("Pri", "12.50"))) {
            String text = pdf(asked(type, "ALL", "ALL", "ALL"));

            assertThat(text).contains("12.50", note, "Unparsed amount fields excluded: 1").doesNotContain("$NaN", "$12.30");
            assertThat(text.replaceAll("\\s+", "")).contains(amount);
        }
    }

    /** One such line used to throw from the template, and nobody got the report of the whole remittance. */
    @ParameterizedTest
    @ValueSource(strings = {"12.5", "+123", "00012A"})
    void shouldShowTheRemittance_whenOnePaidAmountCannotBeRead(String stored) throws IOException {
        try (var clinic = mockConstruction(MSPReconcile.class, (bills, context) -> {
            when(bills.getMSPRemittanceQuery("81234", "7")).thenReturn(List.of(paid("0001234", "0000001"), paid(stored, "0000002")));
            when(bills.getProvider("81234", 1)).thenReturn(provider("999996", "Payeeperson"));
        })) {
            assertThat(pdf(asked("REP_MSPREM", null, "81234", null)).replaceAll("\\s+", " ")).contains("Payeeperson",
                    "0000001", "0000002", "12.34", "Unparsed Teleplan amount: " + stored,
                    "Known amounts only. Unparsed amount fields excluded: 1");
        }
    }

    private static RemittanceRow paid(String amount, String claim) {
        return new RemittanceRow("00100", "FAKE", "Provider", "91234", "S01", "20261015", "20261016", "00001", "FAKE,BC",
                9855, amount, null, null, null, null, null, null, claim);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "00000000", "20260230", "not a date"})
    void shouldKeepAClaimInTheTable_whenItsDayCannotBeRead(String stored) throws IOException {
        MSPBill claim = bill("MSP", "23.45");
        claim.serviceDate = stored;
        claim.setAmtOwing("23.45");
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (var clinic = clinicWith(claim)) {
            reports.writeCsv(asked("REP_ACCOUNT_REC", "ALL", "ALL", "ALL"), output);
        }

        assertThat(output.toString(StandardCharsets.UTF_8)).contains("\"Unknown age\"", ",\"23.45\"\n");
    }
}
