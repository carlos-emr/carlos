/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanC12;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS00;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS21;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS22;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS23;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS25;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanAmount;

/**
 * Synthetic MSP replies in Teleplan 4.8 field order (§§3.4, 3.7–3.13). Use the parsers
 * that an import uses, with the CR/LF already removed by BufferedReader.readLine().
 */
@Tag("unit")
@Tag("billing")
@DisplayName("Teleplan 4.8 outbound records from MSP")
class TeleplanOutboundSpecUnitTest {
    private static final String CLAIM = "A1234" + "0000042" + "20260515";
    private static final String SUMMARY = "A1234" + "0000000" + "20260515";
    private static final String PAYEE = "81234" + "654321";
    private static final String PRACTITIONER = "91234";
    private static final String FOLIO = "0000123";
    private static final String EXPLANATIONS = "HA" + "DR" + "FX" + " ".repeat(8);
    private static final String ADJUSTMENTS = "010000111" + "020000222" + "030000333" + "040000444"
            + "050000555" + "060000666" + "07000150R";

    @Test
    void shouldLinkPreEditRefusalToTheOriginalClaim_forC12() {
        String line = "C12" + "A1234" + "0000042" + "81234" + PRACTITIONER
                + EXPLANATIONS + FOLIO + " ".repeat(24);
        assertThat(line).hasSize(70);

        TeleplanC12 refusal = TeleplanRemittanceParser.refusal(line);

        assertThat(refusal.getDataCentre()).isEqualTo("A1234");
        assertThat(refusal.getDataSeq()).isEqualTo("0000042");
        assertThat(refusal.getPayeeNo()).isEqualTo("81234");
        assertThat(refusal.getPractitionerNo()).isEqualTo(PRACTITIONER);
        assertThat(refusal.getExp1()).isEqualTo("HA");
        assertThat(refusal.getExp2()).isEqualTo("DR");
        assertThat(refusal.getExp3()).isEqualTo("FX");
        assertThat(refusal.getExp4()).isEqualTo("  ");
        assertThat(refusal.getExp5()).isEqualTo("  ");
        assertThat(refusal.getExp6()).isEqualTo("  ");
        assertThat(refusal.getExp7()).isEqualTo("  ");
        assertThat(refusal.getOfficeFolioClaimNo()).isEqualTo(FOLIO);
        assertThat(refusal.getFiller()).isEqualTo(" ".repeat(24));
    }

    /** What the clinic keeps of a claim, in the order of the columns. */
    private static List<String> columns(TeleplanS00 row) {
        return List.of(row.getS00Type(), row.getDataCentre(), row.getDataSeq(), row.getPayment(), row.getLineCode().toString(),
                row.getPayeeNo(), row.getMspCtlNo(), row.getPractitionerNo(), row.getMspRcdDate(),
                row.getInitial(), row.getSurname(), row.getPhn(), row.getPhnDepNo(), row.getServiceDate(),
                row.getToday(), row.getBillNoServices(), row.getBillClafCode(), row.getBillFeeSchedule(), row.getBillAmount(),
                row.getPaidNoServices(), row.getPaidClafCode(), row.getPaidFeeSchedule(), row.getPaidAmount(), row.getOfficeNo(),
                row.getExp1(), row.getExp2(), row.getExp3(), row.getExp4(), row.getExp5(),
                row.getExp6(), row.getExp7(),
                row.getAjc1(), row.getAja1(), row.getAjc2(), row.getAja2(), row.getAjc3(),
                row.getAja3(), row.getAjc4(), row.getAja4(), row.getAjc5(), row.getAja5(),
                row.getAjc6(), row.getAja6(), row.getAjc7(), row.getAja7(),
                row.getPaidRate(), row.getPlanRefNo(), row.getClaimSource(), row.getPreviousPaidDate(), row.getIcBcWcb(),
                row.getInsurerCode(), row.getFiller());
    }

    @Test
    void shouldKeepAdjustmentsSeparateFromThePaidAmount_forS01() {
        String line = "S01" + CLAIM + "P" + PAYEE + PRACTITIONER + ADJUSTMENTS
                + FOLIO + "0023467" + "20260422" + "  " + "L1005213" + "IP" + " ".repeat(29);
        assertThat(line).hasSize(166);

        TeleplanS00 paid = TeleplanRemittanceParser.paid(line);

        assertThat(paid.getDataSeq()).isEqualTo("0000042");
        assertThat(paid.getPayment()).isEqualTo("20260515");
        assertThat(paid.getPractitionerNo()).isEqualTo(PRACTITIONER);
        assertThat(paid.getAjc1()).isEqualTo("01");
        assertThat(paid.getAja1()).isEqualTo("0000111");
        assertThat(paid.getAjc7()).isEqualTo("07");
        assertThat(TeleplanAmount.decode(paid.getAja7())).isEqualTo("-15.09");
        assertThat(TeleplanAmount.decode(paid.getPaidAmount())).isEqualTo("234.67");
        assertThat(paid.getMspRcdDate()).isEqualTo("20260422");
        assertThat(paid.getIcBcWcb()).isEqualTo("L1005213");
        assertThat(paid.getInsurerCode()).isEqualTo("IP");
        assertThat(paid.getFiller()).hasSize(29);
        List<String> columns = columns(paid);
        assertThat(columns).hasSize(52).startsWith("S01", "A1234", "0000042", "20260515",
                "P", "81234", "654321", PRACTITIONER, "20260422");
        assertThat(columns.subList(9, 22)).containsOnly("");
        assertThat(columns.get(22)).isEqualTo("0023467");
        assertThat(columns.get(23)).isEqualTo(FOLIO);
        assertThat(columns).endsWith("07", "000150R", "  ", "", "", "", "L1005213", "IP", " ".repeat(29));
    }

    @ParameterizedTest
    @CsvSource({"S00,P,A,0010000,100.00", "S02,P,O,0012345,123.45", "S03,R,O,0000000,0.00"})
    void shouldDistinguishBilledAndPaidFields_forFullDetailReplies(String type, String code, String source,
                                                                    String amount, String dollars) {
        String line = type + CLAIM + code + PAYEE + PRACTITIONER + "20260422"
                + "AB" + "TEST" + " ".repeat(14) + "9012372173" + "00" + "20260421" + "00"
                + "002" + "01" + "00100" + "0023467" // P30–P36 billed
                + "001" + "02" + "00101" + amount    // P38–P44 paid
                + FOLIO + EXPLANATIONS + ADJUSTMENTS
                + "1234567890" + source + "20260430" + "IP" + "L1005213" + " ".repeat(31);
        assertThat(line).hasSize(268);

        TeleplanS00 detail = TeleplanRemittanceParser.explained(line); // §3.8 shares this layout across S00/S02/S03.

        assertThat(detail.getS00Type()).isEqualTo(type);
        assertThat(detail.getLineCode()).hasToString(code);
        assertThat(detail.getMspCtlNo()).isEqualTo("654321");
        assertThat(detail.getPhn()).isEqualTo("9012372173");
        assertThat(detail.getServiceDate()).isEqualTo("20260421");
        assertThat(detail.getBillNoServices()).isEqualTo("002");
        assertThat(detail.getBillFeeSchedule()).isEqualTo("00100");
        assertThat(TeleplanAmount.decode(detail.getBillAmount())).isEqualTo("234.67");
        assertThat(detail.getPaidNoServices()).isEqualTo("001");
        assertThat(detail.getPaidFeeSchedule()).isEqualTo("00101");
        assertThat(TeleplanAmount.decode(detail.getPaidAmount())).isEqualTo(dollars);
        assertThat(detail.getExp1()).isEqualTo("HA");
        assertThat(detail.getExp3()).isEqualTo("FX");
        assertThat(detail.getAjc1()).isEqualTo("01");
        assertThat(detail.getAja7()).isEqualTo("000150R");
        assertThat(detail.getPlanRefNo()).isEqualTo("1234567890");
        assertThat(detail.getClaimSource()).isEqualTo(source);
        assertThat(detail.getPreviousPaidDate()).isEqualTo("20260430");
        assertThat(detail.getInsurerCode()).isEqualTo("IP");
        assertThat(detail.getIcBcWcb()).isEqualTo("L1005213");
        assertThat(detail.getFiller()).hasSize(31);
        assertThat(columns(detail)).containsExactly(type, "A1234",
                "0000042", "20260515", code, "81234", "654321", PRACTITIONER, "20260422",
                "AB", "TEST" + " ".repeat(14), "9012372173", "00", "20260421", "00",
                "002", "01", "00100", "0023467", "001", "02", "00101", amount, FOLIO,
                "HA", "DR", "FX", "  ", "  ", "  ", "  ",
                "01", "0000111", "02", "0000222", "03", "0000333", "04", "0000444",
                "05", "0000555", "06", "0000666", "07", "000150R", "", "1234567890", source,
                "20260430", "L1005213", "IP", " ".repeat(31));
    }

    @Test
    void shouldLocateTheFolioBeforeExplanations_forHeldS04Claims() {
        String line = "S04" + CLAIM + "H" + PAYEE + PRACTITIONER + "20260422"
                + FOLIO + EXPLANATIONS + "L1005213" + "IP" + " ".repeat(87);
        assertThat(line).hasSize(166);

        TeleplanS00 hold = TeleplanRemittanceParser.held(line);

        assertThat(hold.getS00Type()).isEqualTo("S04");
        assertThat(hold.getDataCentre()).isEqualTo("A1234");
        assertThat(hold.getDataSeq()).isEqualTo("0000042");
        assertThat(hold.getPayment()).isEqualTo("20260515");
        assertThat(hold.getPayeeNo()).isEqualTo("81234");
        assertThat(hold.getMspCtlNo()).isEqualTo("654321");
        assertThat(hold.getPractitionerNo()).isEqualTo(PRACTITIONER);
        assertThat(hold.getOfficeNo()).isEqualTo(FOLIO);
        assertThat(hold.getLineCode()).hasToString("H");
        assertThat(hold.getMspRcdDate()).isEqualTo("20260422");
        assertThat(hold.getExp1()).isEqualTo("HA");
        assertThat(hold.getExp2()).isEqualTo("DR");
        assertThat(hold.getExp3()).isEqualTo("FX");
        assertThat(hold.getExp4()).isEqualTo("  ");
        assertThat(hold.getExp5()).isEqualTo("  ");
        assertThat(hold.getExp6()).isEqualTo("  ");
        assertThat(hold.getExp7()).isEqualTo("  ");
        assertThat(hold.getIcBcWcb()).isEqualTo("L1005213");
        assertThat(hold.getInsurerCode()).isEqualTo("IP");
        assertThat(hold.getFiller()).isEqualTo(" ".repeat(87));
    }

    @Test
    void shouldReadAllFiveNineDigitAmounts_forS21PayeeTotals() {
        String line = "S21" + SUMMARY + "Z" + PAYEE + "TEST PAYEE" + " ".repeat(15)
                + "999999999" + "123456789" + "00000150}" + "123455239" + "000000050" + " ".repeat(61);
        assertThat(line).hasSize(166);

        TeleplanS21 totals = TeleplanRemittanceParser.summary(line);

        assertThat(totals.getPayeeNo()).isEqualTo("81234");
        assertThat(totals.getPayeeName().stripTrailing()).isEqualTo("TEST PAYEE");
        assertThat(TeleplanAmount.decode(totals.getAmountBilled())).isEqualTo("9999999.99");
        assertThat(TeleplanAmount.decode(totals.getAmountPaid())).isEqualTo("1234567.89");
        assertThat(TeleplanAmount.decode(totals.getBalanceForward())).isEqualTo("-15.00");
        assertThat(TeleplanAmount.decode(totals.getCheque())).isEqualTo("1234552.39");
        assertThat(TeleplanAmount.decode(totals.getNewBalance())).isEqualTo("0.50");
        assertThat(totals.getFiller()).hasSize(61);
        assertThat(totals.getDataCentre()).isEqualTo("A1234");
        assertThat(totals.getDataSeq()).isEqualTo("0000000");
        assertThat(totals.getPayment()).isEqualTo("20260515");
        assertThat(totals.getLineCode()).hasToString("Z");
        assertThat(totals.getMspCtlNo()).isEqualTo("654321");
    }

    @Test
    void shouldRefuseUnknownRecordTypes_whenSelectingTheFillerLayout() {
        String unknownRecord = "S99" + " ".repeat(163);
        assertThatThrownBy(() -> TeleplanRemittanceFields.filler(unknownRecord))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldStillReadLegacyRecords_whenOnlyTheLastFillerSpaceIsMissing() {
        // Historical imports include 165- and 267-column lines. No business field is missing.
        String partial = "S01" + CLAIM + "P" + PAYEE + PRACTITIONER + ADJUSTMENTS
                + FOLIO + "0023467" + "20260422" + "  " + "L1005213" + "IP" + " ".repeat(28);
        String full = "S02" + CLAIM + "P" + PAYEE + PRACTITIONER + " ".repeat(84)
                + FOLIO + " ".repeat(96) + "IP" + "L1005213" + " ".repeat(30);
        assertThat(partial).hasSize(165);
        assertThat(full).hasSize(267);
        assertThat(TeleplanRemittanceParser.paid(partial).getInsurerCode()).isEqualTo("IP");
        assertThat(TeleplanRemittanceParser.explained(full).getIcBcWcb()).isEqualTo("L1005213");
    }

    @Test
    void shouldReadPractitionerAmounts_afterTheS22Name() {
        String line = "S22" + SUMMARY + "Y" + PAYEE + PRACTITIONER + "TEST NAME" + " ".repeat(16)
                + "000023467" + "000012345" + " ".repeat(83);
        assertThat(line).hasSize(166);

        TeleplanS22 totals = TeleplanRemittanceParser.practitioner(line);

        assertThat(totals.getS22Type()).isEqualTo("S22");
        assertThat(totals.getDataCentre()).isEqualTo("A1234");
        assertThat(totals.getDataSeq()).isEqualTo("0000000");
        assertThat(totals.getPayment()).isEqualTo("20260515");
        assertThat(totals.getLineCode()).hasToString("Y");
        assertThat(totals.getPayeeNo()).isEqualTo("81234");
        assertThat(totals.getMspCtlNo()).isEqualTo("654321");
        assertThat(totals.getPractitionerNo()).isEqualTo(PRACTITIONER);
        assertThat(totals.getPractitionerName().stripTrailing()).isEqualTo("TEST NAME");
        assertThat(totals.getPractitionerName()).isEqualTo("TEST NAME" + " ".repeat(16));
        assertThat(totals.getAmountBilled()).isEqualTo("000023467");
        assertThat(totals.getAmountPaid()).isEqualTo("000012345");
        assertThat(totals.getFiller()).isEqualTo(" ".repeat(83));
    }

    @ParameterizedTest
    @CsvSource({"S23,A,123456789012", "S24,S,999999999999"})
    void shouldSeparatePercentagesAndBalances_forAdjustmentRecords(String type, String code, String identifier) {
        String line = type + SUMMARY + code + PAYEE + "05" + identifier + "MSP DEDUCTION" + " ".repeat(7)
                + "G" + "01000" + "00500" + "000010000" + "000001000" + "000000500"
                + "000000100" + "00000150}" + "000000200" + " ".repeat(32);
        assertThat(line).hasSize(166);

        TeleplanS23 adjustment = TeleplanRemittanceParser.adjustment(line);

        assertThat(adjustment.getS23Type()).isEqualTo(type);
        assertThat(adjustment.getLineCode()).hasToString(code);
        assertThat(adjustment.getDataCentre()).isEqualTo("A1234");
        assertThat(adjustment.getDataSeq()).isEqualTo("0000000");
        assertThat(adjustment.getPayment()).isEqualTo("20260515");
        assertThat(adjustment.getPayeeNo()).isEqualTo("81234");
        assertThat(adjustment.getMspCtlNo()).isEqualTo("654321");
        assertThat(adjustment.getAjc()).isEqualTo("05");
        assertThat(adjustment.getAjm()).isEqualTo("MSP DEDUCTION" + " ".repeat(7));
        assertThat(adjustment.getAji()).isEqualTo(identifier);
        assertThat(adjustment.getCalcMethod()).isEqualTo("G");
        assertThat(adjustment.getrPercent()).isEqualTo("01000");
        assertThat(adjustment.getoPercent()).isEqualTo("00500");
        assertThat(adjustment.getgAmount()).isEqualTo("000010000");
        assertThat(adjustment.getrAmount()).isEqualTo("000001000");
        assertThat(adjustment.getoAmount()).isEqualTo("000000500");
        assertThat(adjustment.getBalanceForward()).isEqualTo("000000100");
        assertThat(adjustment.getAdjMade()).isEqualTo("00000150}");
        assertThat(TeleplanAmount.decode(adjustment.getAdjMade())).isEqualTo("-15.00");
        assertThat(adjustment.getAdjOutstanding()).isEqualTo("000000200");
        assertThat(adjustment.getFiller()).isEqualTo(" ".repeat(32));
    }

    @Test
    void shouldKeepAllEightyMessageCharacters_forS25Broadcasts() {
        String message = "TEST" + " ".repeat(75) + "Z";
        String line = "S25" + SUMMARY + "B" + PAYEE + PRACTITIONER + message + " ".repeat(46);
        assertThat(line).hasSize(166);

        TeleplanS25 broadcast = TeleplanRemittanceParser.message(line);

        assertThat(broadcast.getS25Type()).isEqualTo("S25");
        assertThat(broadcast.getDataCentre()).isEqualTo("A1234");
        assertThat(broadcast.getDataSeq()).isEqualTo("0000000");
        assertThat(broadcast.getPayment()).isEqualTo("20260515");
        assertThat(broadcast.getLineCode()).hasToString("B");
        assertThat(broadcast.getPayeeNo()).isEqualTo("81234");
        assertThat(broadcast.getMspCtlNo()).isEqualTo("654321");
        assertThat(broadcast.getPractitionerNo()).isEqualTo(PRACTITIONER);
        assertThat(broadcast.getMessage()).isEqualTo(message);
        assertThat(broadcast.getFiller()).isEqualTo(" ".repeat(46));
    }

    @ParameterizedTest
    @CsvSource({"S01,166,137", "S00,268,237", "S02,268,237", "S03,268,237", "S04,166,79",
            "S21,166,105", "S22,166,83", "S23,166,134", "S24,166,134", "S25,166,120"})
    void shouldPreserveReservedColumnsAndRejectTruncation_forEveryRemittanceLayout(
            String type, int width, int start) {
        String line = type + " ".repeat(start - 3);
        int size = width - start;
        assertThat(TeleplanRemittanceFields.filler(line + " ".repeat(size))).hasSize(size);
        assertThat(TeleplanRemittanceFields.filler(line + " ".repeat(size - 1))).hasSize(size - 1);
        String truncated = line + " ".repeat(size - 2);
        assertThatThrownBy(() -> TeleplanRemittanceFields.filler(truncated))
                .isInstanceOf(IndexOutOfBoundsException.class);
    }
}
