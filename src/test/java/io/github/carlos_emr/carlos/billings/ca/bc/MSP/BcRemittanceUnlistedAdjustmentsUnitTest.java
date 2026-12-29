/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.UUID;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperReport;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * MSP identifies an adjustment by a practitioner, a clinic or a subscriber (Teleplan S23, field P16).
 * The cheque is what remains after all of them, so the printed remittance summary has to list each one.
 */
@Tag("unit")
@Tag("billing")
@DisplayName("BC remittance summary PDF: adjustments without a listed practitioner")
class BcRemittanceUnlistedAdjustmentsUnitTest {
    private static final String UNLISTED = "Adjustments for identifiers not listed above";

    private Connection database;

    @BeforeEach
    void storeARemittance() throws SQLException {
        database = DriverManager.getConnection("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL");
        run("create table teleplanS21 (s21_id int, status char(1), t_payment varchar(8), t_payeeno varchar(5), "
                + "t_payeename varchar(25), t_amtbilled varchar(9), t_amtpaid varchar(9), t_cheque varchar(9))");
        run("create table teleplanS22 (s22_id int, s21_id int, t_s22type char(3), t_payment varchar(8), t_payeeno varchar(5), "
                + "t_practitionerno varchar(5), t_practitionername varchar(25), t_amtbilled varchar(9), t_amtpaid varchar(9))");
        run("create table teleplanS23 (s23_id int, s21_id int, t_s23type char(3), t_ajc char(2), t_aji varchar(12), "
                + "t_adjmade varchar(9), t_calcmethod char(1) default 'P', t_rpercent varchar(5) default '0', "
                + "t_opercent varchar(5) default '0', t_gamount varchar(9) default '', t_ramount varchar(9) default '', "
                + "t_oamount varchar(9) default '', t_balancefwd varchar(9) default '', t_adjoutstanding varchar(9) default '')");
        run("create table teleplan_adj_codes (adj_code varchar(2), adj_desc varchar(50))");
        run("create table teleplanS25 (s25_id int, s21_id int, t_s25type char(3), t_practitionerno varchar(5), "
                + "t_linecode char(1), t_message varchar(80))");
        run("insert into teleplanS21 values (7, 'N', '20261016', '81234', 'FAKE PAYEE', '000150000', '000140000', '000139000')");
    }

    @AfterEach
    void discardTheRemittance() throws SQLException {
        database.close();
    }

    @Test
    void shouldPrintEveryAdjustmentOnce_whenSomeNameNoPrintedPractitioner() throws Exception {
        practitioner("S22", "91234");
        practitioner("D", "95555");
        adjustment(7, "S23", "91234", "00070K");
        adjustment(7, "S23", "VBTCLINIC", "00033L");
        adjustment(7, "S23", "95555", "000125");
        adjustment(7, "S23", null, "000219");
        // The S24 records add up the S23 records, and remittance 8 is another cheque.
        adjustment(7, "S24", "VBTCLINIC", "000999");
        adjustment(8, "S23", "VBTCLINIC", "000888");

        String text = remittanceSummary();

        assertThat(text).containsOnlyOnce(UNLISTED);
        assertThat(text.substring(0, text.indexOf(UNLISTED))).contains("-7.02").doesNotContain("3.33", "1.25", "2.19");
        assertThat(text.substring(text.indexOf(UNLISTED)))
                .contains("Identifier: VBTCLINIC", "-3.33", "Identifier: 95555", "1.25", "Identifier: not given", "2.19")
                .doesNotContain("7.02");
        assertThat(text).doesNotContain("9.99", "8.88");
    }

    @Test
    void shouldPrintTheAdjustments_whenTheRemittanceHasNoPractitionerLine() throws Exception {
        adjustment(7, "S23", "VBTCLINIC", "00033L");

        assertThat(remittanceSummary()).contains(UNLISTED, "Identifier: VBTCLINIC", "-3.33");
    }

    @Test
    void shouldPrintNoExtraSection_whenEveryAdjustmentNamesAPrintedPractitioner() throws Exception {
        practitioner("S22", "91234");
        adjustment(7, "S23", "91234", "00070K");

        assertThat(remittanceSummary()).contains("Adjustments", "-7.02").doesNotContain(UNLISTED, "Identifier:");
    }

    private void practitioner(String type, String number) throws SQLException {
        run("insert into teleplanS22 values (1, 7, '" + type + "', '20261016', '81234', '" + number
                + "', 'FAKE PRACTITIONER', '000150000', '000140000')");
    }

    private void adjustment(int remittance, String type, String identifier, String made) throws SQLException {
        run("insert into teleplanS23 (s23_id, s21_id, t_s23type, t_ajc, t_aji, t_adjmade) values (1, " + remittance
                + ", '" + type + "', '05', " + (identifier == null ? "null" : "'" + identifier + "'") + ", '" + made + "')");
    }

    private void run(String sql) throws SQLException {
        try (var statement = database.createStatement()) {
            statement.execute(sql);
        }
    }

    private String remittanceSummary() throws Exception {
        var parameters = new HashMap<String, Object>();
        parameters.put("s21id", "7");
        parameters.put("practSum", compile("msppremsum.practsum.jrxml"));
        parameters.put("adj", compile("msppremsum.s23.jrxml"));
        parameters.put("msgs", compile("broadcastmessages.jrxml"));
        var print = JasperFillManager.fillReport(compile("pdf_rep_mspremsum.jrxml"), parameters, database);
        try (var pdf = Loader.loadPDF(JasperExportManager.exportReportToPdf(print))) {
            return new PDFTextStripper().getText(pdf).replaceAll("\\s+", " ");
        }
    }

    private static JasperReport compile(String template) throws Exception {
        try (var source = BcRemittanceUnlistedAdjustmentsUnitTest.class
                .getResourceAsStream("/oscar/oscarBilling/ca/bc/reports/" + template)) {
            return JasperCompileManager.compileReport(source);
        }
    }
}
