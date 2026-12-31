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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingErrorReportDto;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingClaimsErrorReportRecordDto;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import org.mockito.ArgumentCaptor;

/**
 * Behavioral tests for {@link BillingClaimsErrorReportImportService}, the
 * fixed-width MOH claims-error-report parser. Covers the three line shapes
 * used during a successful parse (header "1", claim "H" + transaction "T",
 * footer "9") plus the malformed-input failure path which now throws
 * {@link BillingFileImportException} so the surrounding {@code @Transactional}
 * boundary rolls back every per-line write.
 */
@DisplayName("BillingClaimsErrorReportImportService")
@Tag("unit")
@Tag("billing")
class BillingClaimsErrorReportImportServiceUnitTest extends CarlosUnitTestBase {

    @TempDir
    Path tempDir;

    private BillingOnErrorReportService erRepObj;
    private BillingClaimsErrorReportImportService svc;

    @BeforeEach
    void setUp() {
        erRepObj = mock(BillingOnErrorReportService.class);
        svc = new BillingClaimsErrorReportImportService(erRepObj);
    }

    @Test
    void shouldParseHeaderClaimAndTransaction_andPersistOneErrorReportRecord() throws IOException {
        // Build a minimal valid 3-line report: H1 header (provider/group)
        // → HE claim (HIN/billing-no) → HET transaction (service-code/fee).
        // Each line is 79 chars wide (the fixed-width spec the parser
        // unpacks substrings out of).
        String content = headerLine("1") + "\n" + claimLine() + "\n"
                + transactionLine() + "\n" + footerLine() + "\n";
        FileInputStream input = writeAndOpen(content);

        BillingClaimsErrorReportParser parser = svc.importStream(input, "test.err");

        assertThat(parser.isVerdict()).isTrue();
        // Per H line, the parser deletes any prior error report row.
        verify(erRepObj, atLeastOnce()).deleteErrorReport(org.mockito.ArgumentMatchers.any(BillingErrorReportDto.class));
        // Per T line, the parser persists the new error report row.
        verify(erRepObj, atLeastOnce()).addErrorReportRecord(org.mockito.ArgumentMatchers.any(BillingErrorReportDto.class));
    }

    @Test
    void shouldThrowBillingFileImportException_whenLineIsTooShortToSubstring() throws IOException {
        // Lines under the substring offsets the parser uses raise a
        // StringIndexOutOfBoundsException — pre-fix the catch silently set
        // verdict=false and KEPT every prior persist committed. The new
        // contract throws so Spring rolls back the entire batch.
        String content = "AB1" + repeat(' ', 80) + "\n"  // header passes
                + "ABH" + repeat(' ', 5) + "\n"           // claim: too short for substring(15, 23)
                + footerLine() + "\n";
        FileInputStream input = writeAndOpen(content);

        assertThatThrownBy(() -> svc.importStream(input, "malformed.err"))
                .isInstanceOf(BillingFileImportException.class)
                .hasMessageContaining("malformed.err");
    }

    @Test
    void shouldThrowBillingFileImportException_whenTransactionAmountIsMalformed() throws IOException {
        String content = headerLine("1") + "\n" + claimLine() + "\n"
                + transactionLine("ABCDEF") + "\n" + footerLine() + "\n";
        FileInputStream input = writeAndOpen(content);

        assertThatThrownBy(() -> svc.importStream(input, "bad-amount.err"))
                .isInstanceOf(BillingFileImportException.class)
                .hasMessageContaining("bad-amount.err");
    }

    @Test
    void shouldThrowBillingFileImportException_whenDependentRecordPrecedesHeader() throws IOException {
        String content = claimLine() + "\n" + transactionLine() + "\n" + footerLine() + "\n";
        FileInputStream input = writeAndOpen(content);

        assertThatThrownBy(() -> svc.importStream(input, "out-of-order.err"))
                .isInstanceOf(BillingFileImportException.class)
                .hasMessageContaining("out-of-order.err")
                .hasMessageContaining("before header");
    }

    @Test
    void shouldThrowBillingFileImportException_whenHeaderCountLineIsTooShort() throws IOException {
        // Lines under 3 chars cannot yield a headerCount substring. Treating
        // that as "skip and continue" can partially persist a truncated MOH
        // report while reporting success.
        String content = "AB" + "\n"               // 2 chars - too short for headerCount
                + headerLine("1") + "\n"
                + claimLine() + "\n"
                + transactionLine() + "\n"
                + footerLine() + "\n";
        FileInputStream input = writeAndOpen(content);

        assertThatThrownBy(() -> svc.importStream(input, "mixed.err"))
                .isInstanceOf(BillingFileImportException.class)
                .hasMessageContaining("mixed.err");
        verify(erRepObj, never()).addErrorReportRecord(org.mockito.ArgumentMatchers.any(BillingErrorReportDto.class));
    }

    @Test
    void shouldNotPersistAnything_whenInputIsEmpty() throws IOException {
        FileInputStream input = writeAndOpen("");

        BillingClaimsErrorReportParser parser = svc.importStream(input, "empty.err");

        assertThat(parser.isVerdict()).isTrue();
        verify(erRepObj, never()).addErrorReportRecord(org.mockito.ArgumentMatchers.any(BillingErrorReportDto.class));
        verify(erRepObj, never()).deleteErrorReport(org.mockito.ArgumentMatchers.any(BillingErrorReportDto.class));
    }

    @Test
    void shouldRecordExtractedFieldsOnTransactionLine_whenInputValid() throws IOException {
        String content = headerLine("1") + "\n" + claimLine() + "\n"
                + transactionLine() + "\n" + footerLine() + "\n";
        FileInputStream input = writeAndOpen(content);

        BillingClaimsErrorReportParser parser = svc.importStream(input, "fields.err");

        assertThat(parser.getClaimsErrorReportRecords()).isNotEmpty();
        // Header "1", transaction "T", footer "9" each push a record — the
        // claim "H" line mutates erObj but does NOT push a record. So the
        // expected count for this fixture is 3.
        assertThat(parser.getClaimsErrorReportRecords()).hasSize(3);
    }

    @Test
    void shouldParseRegistrationAndExplanationRows_andStripFcBillingNumberPrefix() throws IOException {
        String content = headerLine("1") + "\n" + claimLine("FC123456") + "\n"
                + registrationLine() + "\n" + transactionLine() + "\n"
                + explanationLine() + "\n" + footerLine() + "\n";
        FileInputStream input = writeAndOpen(content);

        BillingClaimsErrorReportParser parser = svc.importStream(input, "branches.err");

        assertThat(parser.getClaimsErrorReportRecords())
                .extracting(BillingClaimsErrorReportRecordDto::getRegNumber)
                .contains("REG000000001");
        assertThat(parser.getClaimsErrorReportRecords())
                .extracting(BillingClaimsErrorReportRecordDto::getExplain)
                .contains("01");
        ArgumentCaptor<BillingErrorReportDto> persisted =
                ArgumentCaptor.forClass(BillingErrorReportDto.class);
        verify(erRepObj).addErrorReportRecord(persisted.capture());
        assertThat(persisted.getValue().getBilling_no()).isEqualTo("123456");
        assertThat(persisted.getValue().getClaim_error()).contains("R01");
        assertThat(persisted.getValue().getExp()).startsWith("01|");
        for (BillingClaimsErrorReportParser rendered : List.of(parser,
                new BillingClaimsErrorReportParser(writeAndOpen(content)))) {
            assertThat(rendered.getClaimsErrorReportRecords())
                    .filteredOn(row -> "A001A".equals(row.getServicecode()))
                    .singleElement().satisfies(row -> {
                        assertThat(row.getAccount()).isEqualTo("FC123456");
                        assertThat(row.getHin()).isEqualTo("9999999990");
                        assertThat(row.getVer()).isEqualTo("AB");
                    });
            assertThat(rendered.getClaimsErrorReportRecords())
                    .filteredOn(row -> "REG000000001".equals(row.getRegNumber()))
                    .singleElement().satisfies(row -> assertThat(row.getServicecode()).isNull());
        }
    }

    @Test
    void shouldPersistExplanationAtSaveTime_whenExplanationFollowsTransaction() throws IOException {
        List<String> saved = capturePersistedItems();
        svc.importStream(writeAndOpen(headerLine("1") + "\n" + claimLine() + "\n"
                + transactionLine() + "\n" + explanationLine() + "\n" + footerLine() + "\n"), "explain.err");
        assertThat(saved).containsExactly("A001A|01|Explanation row text");
    }

    @Test
    void shouldKeepExplanationsWithTheirOwnItem_whenMultipleItemsReuseTheCarrier() throws IOException {
        List<String> saved = capturePersistedItems();
        svc.importStream(writeAndOpen(headerLine("1") + "\n" + claimLine() + "\n"
                + transactionLine() + "\n" + explanationLine() + "\n"
                + transactionLine().replace("A001A", "A007A") + "\n" + footerLine() + "\n"), "items.err");
        assertThat(saved).containsExactly("A001A|01|Explanation row text", "A007A|");
    }

    @Test
    void shouldPersistTheLastItem_whenTheFileEndsAfterItsExplanation() throws IOException {
        List<String> saved = capturePersistedItems();
        svc.importStream(writeAndOpen(headerLine("1") + "\n" + claimLine() + "\n"
                + transactionLine() + "\n" + explanationLine()), "eof.err");
        assertThat(saved).containsExactly("A001A|01|Explanation row text");
    }

    @Test
    void shouldPreserveFourFullWidthExplanations_thenResetForTheNextItem() throws IOException {
        List<String> saved = capturePersistedItems();
        StringBuilder report = new StringBuilder(headerLine("1") + "\n" + claimLine() + "\n" + transactionLine());
        List<String> explanations = new ArrayList<>();
        for (int i = 1; i <= 4; i++) {
            String message = "Message " + i + " " + repeat('X', 44) + "!";
            assertThat(message).hasSize(55);
            report.append("\nHE80").append(i).append(message);
            explanations.add("0" + i + "|" + message);
        }
        report.append("\n").append(transactionLine().replace("A001A", "A007A"));
        svc.importStream(writeAndOpen(report.toString()), "four.err");
        assertThat(saved).containsExactly("A001A|" + String.join("; ", explanations), "A007A|");
    }

    @Test
    void shouldPreserveAllTenErrors_whenClaimAndRegistrationErrorsArePresent() throws IOException {
        List<String> errors = new ArrayList<>();
        doAnswer(call -> {
            errors.add(((BillingErrorReportDto) call.getArgument(0)).getClaim_error());
            return 1;
        }).when(erRepObj).addErrorReportRecord(org.mockito.ArgumentMatchers.any(BillingErrorReportDto.class));
        svc.importStream(writeAndOpen(headerLine("1") + "\n" + claimLine() + "\n"
                + registrationLine() + "\n" + transactionLine()), "ten-errors.err");
        assertThat(errors).containsExactly("E01 E02 E03 E04 E05 R01 R02 R03 R04 R05");
    }

    private List<String> capturePersistedItems() {
        List<String> saved = new ArrayList<>();
        // Snapshot at the call: retaining the mutable DTO in an ArgumentCaptor can
        // accidentally observe a later HX8 mutation that never reached persistence.
        doAnswer(call -> {
            BillingErrorReportDto row = call.getArgument(0);
            saved.add(row.getCode() + "|" + row.getExp().stripTrailing());
            return 1;
        }).when(erRepObj).addErrorReportRecord(org.mockito.ArgumentMatchers.any(BillingErrorReportDto.class));
        return saved;
    }

    // ---- fixtures --------------------------------------------------------

    /** A "1" header line padded to 79 chars (parser substrings up to index 46). */
    private static String headerLine(String code) {
        // Layout — substrings used: [3,6) techSpec, [6,7) MOH office,
        // [17,23) operator, [23,27) group, [27,33) provider, [33,35) specialty,
        // [35,38) station, [38,46) claim-process-date.
        StringBuilder sb = new StringBuilder();
        sb.append("HE").append(code);            // 0..2: HE marker + code
        sb.append("V03");                          // 3..6: techSpec
        sb.append("G");                            // 6..7: MOH office
        sb.append(repeat(' ', 10));                // 7..17: pad
        sb.append("OP1234");                       // 17..23: operator
        sb.append("GRP1");                         // 23..27: group
        sb.append("PRV001");                       // 27..33: provider
        sb.append("00");                           // 33..35: specialty
        sb.append("ST1");                          // 35..38: station
        sb.append("20260101");                     // 38..46: claim-process-date
        sb.append(repeat(' ', 79 - sb.length()));
        return sb.toString();
    }

    private static String claimLine() {
        return claimLine("00012345");
    }

    private static String claimLine(String account) {
        // Layout — substrings used: [3,13) HIN, [13,15) ver, [15,23) DOB,
        // [23,31) account, [31,34) billtype, [34,35) payee, [35,41) referNumber,
        // [41,45) facilityNumber, [45,53) admitDate, [53,57) referLab,
        // [57,61) location, [64,67) heCode1, [67,70) heCode2, [70,73) heCode3,
        // [73,76) heCode4, [76,79) heCode5.
        StringBuilder sb = new StringBuilder();
        sb.append("HEH");                          // 0..3: HE marker + H
        sb.append("9999999990");                   // 3..13: HIN
        sb.append("AB");                           // 13..15: ver
        sb.append("19800101");                     // 15..23: DOB
        sb.append(account);                         // 23..31: account
        sb.append("HCP");                          // 31..34: billtype
        sb.append("P");                            // 34..35: payee
        sb.append("REF001");                       // 35..41: referNumber
        sb.append("FAC1");                         // 41..45: facilityNumber
        sb.append("20260101");                     // 45..53: admitDate
        sb.append("LAB1");                         // 53..57: referLab
        sb.append("LOC1");                         // 57..61: location
        sb.append(repeat(' ', 3));                 // 61..64: pad
        sb.append("E01");                          // 64..67: heCode1
        sb.append("E02");                          // 67..70: heCode2
        sb.append("E03");                          // 70..73: heCode3
        sb.append("E04");                          // 73..76: heCode4
        sb.append("E05");                          // 76..79: heCode5
        return sb.toString();
    }

    private static String registrationLine() {
        StringBuilder sb = new StringBuilder();
        sb.append("HER");                          // 0..3: HE marker + R
        sb.append("REG000000001");                 // 3..15: reg number
        sb.append("LASTNAME1");                     // 15..24: patient last
        sb.append("FIRST");                        // 24..29: patient first
        sb.append("F");                            // 29..30: sex
        sb.append("ON");                           // 30..32: province
        sb.append(repeat(' ', 32));                 // 32..64
        sb.append("R01");                          // 64..67
        sb.append("R02");                          // 67..70
        sb.append("R03");                          // 70..73
        sb.append("R04");                          // 73..76
        sb.append("R05");                          // 76..79
        return sb.toString();
    }

    private static String transactionLine() {
        return transactionLine("003500");
    }

    private static String transactionLine(String amountSubmitted) {
        // Layout — substrings used: [3,8) servicecode, [10,16) amountsubmit,
        // [16,18) serviceno, [18,26) servicedate, [26,30) dxcode,
        // [64,79) error codes.
        StringBuilder sb = new StringBuilder();
        sb.append("HET");                          // 0..3: HE marker + T
        sb.append("A001A");                        // 3..8: service code
        sb.append("  ");                           // 8..10: pad
        sb.append(amountSubmitted);                 // 10..16: amount-submitted
        sb.append("01");                           // 16..18: service-no
        sb.append("20260101");                     // 18..26: service-date
        sb.append("V70");                          // 26..29: dx-code (3 chars)
        sb.append(' ');                            // 29..30: dx pad
        sb.append(repeat(' ', 34));                // 30..64
        sb.append("E11");                          // 64..67
        sb.append("E12");                          // 67..70
        sb.append("E13");                          // 70..73
        sb.append("E14");                          // 73..76
        sb.append("E15");                          // 76..79
        return sb.toString();
    }

    private static String explanationLine() {
        String message = "Explanation row text";
        StringBuilder sb = new StringBuilder();
        sb.append("HE8");
        sb.append("01");
        sb.append(message);
        sb.append(repeat(' ', 60 - sb.length()));
        return sb.toString();
    }

    private static String footerLine() {
        // Layout — substrings used: [3,10) header1Count, [10,17) header2Count,
        // [17,24) itemCount, [24,31) messageCount.
        StringBuilder sb = new StringBuilder();
        sb.append("HE9");                          // 0..3: HE marker + 9
        sb.append("0000001");                      // 3..10
        sb.append("0000001");                      // 10..17
        sb.append("0000001");                      // 17..24
        sb.append("0000005");                      // 24..31
        sb.append(repeat(' ', 79 - sb.length()));
        return sb.toString();
    }

    private static String repeat(char c, int n) {
        char[] buf = new char[n];
        java.util.Arrays.fill(buf, c);
        return new String(buf);
    }

    private FileInputStream writeAndOpen(String content) throws IOException {
        File f = tempDir.resolve("err-" + System.nanoTime() + ".txt").toFile();
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(content.getBytes());
        }
        return new FileInputStream(f);
    }

    @Test
    void shouldPersistAndDisplayHeaderOnlyRejection_whenFileEndsWithoutTransaction() throws IOException {
        var parsed = svc.importStream(writeAndOpen(headerLine("1") + "\n" + claimLine()), "header.err");
        var saved = ArgumentCaptor.forClass(BillingErrorReportDto.class);
        verify(erRepObj).addErrorReportRecord(saved.capture());
        assertThat(saved.getValue().getBilling_no()).isEqualTo("00012345");
        assertThat(saved.getValue().getClaim_error()).isEqualTo("E01 E02 E03 E04 E05");
        assertThat(saved.getValue().getCode_error()).isEmpty();
        assertThat(parsed.getClaimsErrorReportRecords()).hasSize(2);
        assertThat(parsed.getClaimsErrorReportRecords().getLast().getHeCode1()).isEqualTo("E01");
    }

    @Test
    void shouldKeepHeaderOnlyClaimsSeparate_whenTheyFollowMultipleItemsAndPrecedeTrailer() throws IOException {
        String content = String.join("\n", headerLine("1"), claimLine(), transactionLine(),
                transactionLine().replace("A001A", "A007A"), explanationLine(),
                claimLine("00012346"), claimLine("00012347"), footerLine());
        List<String> accounts = new ArrayList<>();
        doAnswer(call -> {
            BillingErrorReportDto row = call.getArgument(0);
            accounts.add(row.getBilling_no() + "|" + row.getCode());
            if (row.getCode() == null) {
                assertThat(row.getFeeMoney()).isNull();
                assertThat(row.getExp()).isNull();
                assertThat(row.getDx()).isNull();
                assertThat(row.getClaim_error()).contains("E01");
            }
            return 1;
        }).when(erRepObj).addErrorReportRecord(org.mockito.ArgumentMatchers.any(BillingErrorReportDto.class));

        var records = svc.importStream(writeAndOpen(content), "claims.err").getClaimsErrorReportRecords();
        assertThat(accounts).containsExactly("00012345|A001A", "00012345|A007A", "00012346|null", "00012347|null");
        assertThat(records).hasSize(7);
        assertThat(records.get(4).getAccount()).isEqualTo("00012346");
        assertThat(records.get(5).getAccount()).isEqualTo("00012347");
        assertThat(records.get(5).getServicecode()).isNull();
    }
}
