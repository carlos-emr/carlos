/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanAmount;

/**
 * Synthetic MSP replies in Teleplan 4.8 field order (§§3.4, 3.7–3.13). Use the parsers
 * that GenTaController uses, with the CR/LF already removed by BufferedReader.readLine().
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

        C12 refusal = new C12(line);

        assertThat(refusal.getT_c12type()).isEqualTo("C12");
        assertThat(refusal.getT_datacenter()).isEqualTo("A1234");
        assertThat(refusal.getT_dataseq()).isEqualTo("0000042");
        assertThat(refusal.getT_payeeno()).isEqualTo("81234");
        assertThat(refusal.getT_practitionerno()).isEqualTo(PRACTITIONER);
        assertThat(refusal.getT_exp1()).isEqualTo("HA");
        assertThat(refusal.getT_exp2()).isEqualTo("DR");
        assertThat(refusal.getT_exp3()).isEqualTo("FX");
        assertThat(refusal.getT_exp4()).isEqualTo("  ");
        assertThat(refusal.getT_exp5()).isEqualTo("  ");
        assertThat(refusal.getT_exp6()).isEqualTo("  ");
        assertThat(refusal.getT_exp7()).isEqualTo("  ");
        assertThat(refusal.getT_officefolioclaimno()).isEqualTo(FOLIO);
        assertThat(refusal.getBillingMasterNo()).isEqualTo("123");
        assertThat(refusal.getT_filler()).isEqualTo(" ".repeat(24));
    }

    @Test
    void shouldKeepAdjustmentsSeparateFromThePaidAmount_forS01() {
        String line = "S01" + CLAIM + "P" + PAYEE + PRACTITIONER + ADJUSTMENTS
                + FOLIO + "0023467" + "20260422" + "  " + "L1005213" + "IP" + " ".repeat(29);
        assertThat(line).hasSize(166);

        S01 paid = new S01(line);

        assertThat(paid.t_dataseq).isEqualTo("0000042");
        assertThat(paid.t_payment).isEqualTo("20260515");
        assertThat(paid.t_practitionerno).isEqualTo(PRACTITIONER);
        assertThat(paid.t_ajc1).isEqualTo("01");
        assertThat(paid.t_aja1).isEqualTo("0000111");
        assertThat(paid.t_ajc7).isEqualTo("07");
        assertThat(TeleplanAmount.decode(paid.t_aja7)).isEqualTo("-15.09");
        assertThat(paid.getBillingMasterNo()).isEqualTo("123");
        assertThat(TeleplanAmount.decode(paid.t_paidamt)).isEqualTo("234.67");
        assertThat(paid.t_msprcddate).isEqualTo("20260422");
        assertThat(paid.t_icbcwcb).isEqualTo("L1005213");
        assertThat(paid.t_insurercode).isEqualTo("IP");
        assertThat(paid.t_filler).hasSize(29);
        String[] columns = paid.getParam("batch", "41");
        assertThat(columns).hasSize(54).startsWith("41", "batch", "S01", "A1234", "0000042", "20260515",
                "P", "81234", "654321", PRACTITIONER, "20260422");
        assertThat(java.util.Arrays.copyOfRange(columns, 11, 24)).containsOnly("");
        assertThat(columns[24]).isEqualTo("0023467");
        assertThat(columns[25]).isEqualTo(FOLIO);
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

        S02 detail = new S02(line); // §3.8 shares this layout across S00/S02/S03.

        assertThat(detail.t_s00type).isEqualTo(type);
        assertThat(detail.t_linecode).isEqualTo(code);
        assertThat(detail.t_mspctlno).isEqualTo("654321");
        assertThat(detail.t_phn).isEqualTo("9012372173");
        assertThat(detail.t_servicedate).isEqualTo("20260421");
        assertThat(detail.t_billnoservices).isEqualTo("002");
        assertThat(detail.t_billfeeschedule).isEqualTo("00100");
        assertThat(TeleplanAmount.decode(detail.t_billamt)).isEqualTo("234.67");
        assertThat(detail.t_paidnoservices).isEqualTo("001");
        assertThat(detail.t_paidfeeschedule).isEqualTo("00101");
        assertThat(TeleplanAmount.decode(detail.t_paidamt)).isEqualTo(dollars);
        assertThat(detail.getBillingMasterNo()).isEqualTo("123");
        assertThat(detail.t_exp1).isEqualTo("HA");
        assertThat(detail.t_exp3).isEqualTo("FX");
        assertThat(detail.t_ajc1).isEqualTo("01");
        assertThat(detail.t_aja7).isEqualTo("000150R");
        assertThat(detail.t_planrefno).isEqualTo("1234567890");
        assertThat(detail.t_claimsource).isEqualTo(source);
        assertThat(detail.t_previouspaiddate).isEqualTo("20260430");
        assertThat(detail.t_insurercode).isEqualTo("IP");
        assertThat(detail.t_icbcwcb).isEqualTo("L1005213");
        assertThat(detail.t_filler).hasSize(31);
        // Verify the legacy storage projection independently of the parser's field getters.
        assertThat(detail.getParam("batch", "41")).containsExactly("41", "batch", type, "A1234",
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

        S04 hold = new S04(line);

        assertThat(hold.t_s00type).isEqualTo("S04");
        assertThat(hold.t_datacenter).isEqualTo("A1234");
        assertThat(hold.t_dataseq).isEqualTo("0000042");
        assertThat(hold.t_payment).isEqualTo("20260515");
        assertThat(hold.t_payeeno).isEqualTo("81234");
        assertThat(hold.t_mspctlno).isEqualTo("654321");
        assertThat(hold.t_practitionerno).isEqualTo(PRACTITIONER);
        assertThat(hold.t_officeno).isEqualTo(FOLIO);
        assertThat(hold.t_linecode).isEqualTo("H");
        assertThat(hold.t_msprcddate).isEqualTo("20260422");
        assertThat(hold.getBillingMasterNo()).isEqualTo("123");
        assertThat(hold.t_exp1).isEqualTo("HA");
        assertThat(hold.t_exp2).isEqualTo("DR");
        assertThat(hold.t_exp3).isEqualTo("FX");
        assertThat(hold.t_exp4).isEqualTo("  ");
        assertThat(hold.t_exp5).isEqualTo("  ");
        assertThat(hold.t_exp6).isEqualTo("  ");
        assertThat(hold.t_exp7).isEqualTo("  ");
        assertThat(hold.t_icbcwcb).isEqualTo("L1005213");
        assertThat(hold.t_insurercode).isEqualTo("IP");
        assertThat(hold.t_filler).isEqualTo(" ".repeat(87));
    }

    @Test
    void shouldReadAllFiveNineDigitAmounts_forS21PayeeTotals() {
        String line = "S21" + SUMMARY + "Z" + PAYEE + "TEST PAYEE" + " ".repeat(15)
                + "999999999" + "123456789" + "00000150}" + "123455239" + "000000050" + " ".repeat(61);
        assertThat(line).hasSize(166);

        S21 totals = new S21();
        totals.parse(line);

        assertThat(totals.getT_payeeno()).isEqualTo("81234");
        assertThat(totals.getT_payeename().stripTrailing()).isEqualTo("TEST PAYEE");
        assertThat(TeleplanAmount.decode(totals.getT_amtbilled())).isEqualTo("9999999.99");
        assertThat(TeleplanAmount.decode(totals.getT_amtpaid())).isEqualTo("1234567.89");
        assertThat(TeleplanAmount.decode(totals.getT_balancefwd())).isEqualTo("-15.00");
        assertThat(TeleplanAmount.decode(totals.getT_cheque())).isEqualTo("1234552.39");
        assertThat(TeleplanAmount.decode(totals.getT_newbalance())).isEqualTo("0.50");
        assertThat(totals.getT_filler()).hasSize(61);
        assertThat(totals.getParam("batch")).containsExactly("batch", "A1234", "0000000", "20260515",
                "Z", "81234", "654321", "TEST PAYEE" + " ".repeat(15), "999999999", "123456789",
                "00000150}", "123455239", "000000050", " ".repeat(61), "N");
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
        assertThat(new S01(partial).t_insurercode).isEqualTo("IP");
        assertThat(new S02(full).t_icbcwcb).isEqualTo("L1005213");
    }

    @Test
    void shouldReadPractitionerAmounts_afterTheS22Name() {
        String line = "S22" + SUMMARY + "Y" + PAYEE + PRACTITIONER + "TEST NAME" + " ".repeat(16)
                + "000023467" + "000012345" + " ".repeat(83);
        assertThat(line).hasSize(166);

        S22 totals = new S22(line);

        assertThat(totals.t_s22type).isEqualTo("S22");
        assertThat(totals.t_datacenter).isEqualTo("A1234");
        assertThat(totals.t_dataseq).isEqualTo("0000000");
        assertThat(totals.t_payment).isEqualTo("20260515");
        assertThat(totals.t_linecode).isEqualTo("Y");
        assertThat(totals.t_payeeno).isEqualTo("81234");
        assertThat(totals.t_mspctlno).isEqualTo("654321");
        assertThat(totals.t_practitionerno).isEqualTo(PRACTITIONER);
        assertThat(totals.t_practitionername.stripTrailing()).isEqualTo("TEST NAME");
        assertThat(totals.t_practitionername).isEqualTo("TEST NAME" + " ".repeat(16));
        assertThat(totals.t_amtbilled).isEqualTo("000023467");
        assertThat(totals.t_amtpaid).isEqualTo("000012345");
        assertThat(totals.t_filler).isEqualTo(" ".repeat(83));
    }

    @ParameterizedTest
    @CsvSource({"S23,A,123456789012", "S24,S,999999999999"})
    void shouldSeparatePercentagesAndBalances_forAdjustmentRecords(String type, String code, String identifier) {
        String line = type + SUMMARY + code + PAYEE + "05" + identifier + "MSP DEDUCTION" + " ".repeat(7)
                + "G" + "01000" + "00500" + "000010000" + "000001000" + "000000500"
                + "000000100" + "00000150}" + "000000200" + " ".repeat(32);
        assertThat(line).hasSize(166);

        S23 adjustment = new S23(line);

        assertThat(adjustment.t_s23type).isEqualTo(type);
        assertThat(adjustment.t_linecode).isEqualTo(code);
        assertThat(adjustment.t_datacenter).isEqualTo("A1234");
        assertThat(adjustment.t_dataseq).isEqualTo("0000000");
        assertThat(adjustment.t_payment).isEqualTo("20260515");
        assertThat(adjustment.t_payeeno).isEqualTo("81234");
        assertThat(adjustment.t_mspctlno).isEqualTo("654321");
        assertThat(adjustment.t_ajc).isEqualTo("05");
        assertThat(adjustment.t_ajm).isEqualTo("MSP DEDUCTION" + " ".repeat(7));
        assertThat(adjustment.t_aji).isEqualTo(identifier);
        assertThat(adjustment.t_calcmethod).isEqualTo("G");
        assertThat(adjustment.t_rpercent).isEqualTo("01000");
        assertThat(adjustment.t_opercent).isEqualTo("00500");
        assertThat(adjustment.t_gamount).isEqualTo("000010000");
        assertThat(adjustment.t_ramount).isEqualTo("000001000");
        assertThat(adjustment.t_oamount).isEqualTo("000000500");
        assertThat(adjustment.t_balancefwd).isEqualTo("000000100");
        assertThat(adjustment.t_adjmade).isEqualTo("00000150}");
        assertThat(TeleplanAmount.decode(adjustment.t_adjmade)).isEqualTo("-15.00");
        assertThat(adjustment.t_adjoutstanding).isEqualTo("000000200");
        assertThat(adjustment.t_filler).isEqualTo(" ".repeat(32));
    }

    @Test
    void shouldKeepAllEightyMessageCharacters_forS25Broadcasts() {
        String message = "TEST" + " ".repeat(75) + "Z";
        String line = "S25" + SUMMARY + "B" + PAYEE + PRACTITIONER + message + " ".repeat(46);
        assertThat(line).hasSize(166);

        S25 broadcast = new S25(line);

        assertThat(broadcast.t_s25type).isEqualTo("S25");
        assertThat(broadcast.t_datacenter).isEqualTo("A1234");
        assertThat(broadcast.t_dataseq).isEqualTo("0000000");
        assertThat(broadcast.t_payment).isEqualTo("20260515");
        assertThat(broadcast.t_linecode).isEqualTo("B");
        assertThat(broadcast.t_payeeno).isEqualTo("81234");
        assertThat(broadcast.t_mspctlno).isEqualTo("654321");
        assertThat(broadcast.t_practitionerno).isEqualTo(PRACTITIONER);
        assertThat(broadcast.t_message).isEqualTo(message);
        assertThat(broadcast.t_filler).isEqualTo(" ".repeat(46));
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
