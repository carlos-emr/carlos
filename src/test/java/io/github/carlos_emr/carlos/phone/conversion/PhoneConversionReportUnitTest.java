/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.conversion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.phone.PhoneFields;
import io.github.carlos_emr.carlos.phone.conversion.PhoneNumberConversion.Mode;
import io.github.carlos_emr.carlos.phone.conversion.PhoneNumberConversion.Options;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class PhoneConversionReportUnitTest {
    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void invalidArgumentsAndMissingEnvironmentNeverOpenAConnectionOrEchoArguments() {
        var output = new ByteArrayOutputStream();
        var diagnostic = new ByteArrayOutputStream();
        for (String command : List.of("run", "convert --route unknown", "convert --route migration",
                "convert --route import --local-area-code 911", "dry-run --route demo-data --local-area-code 104",
                "dry-run --route operator-command --local-area-code 60", "check --route import --clinic-prefix 604",
                "convert --route import --schema staged", "convert --route import --stale-archive-tables other",
                "convert --route import --route import", "convert --route demo-data --stale-archive-tables site",
                "convert --route operator-command --unknown sensitive")) {
            String[] args = command.split(" ");
            assertThatThrownBy(() -> PhoneNumberConversionCli.parse(args)).isInstanceOf(IllegalArgumentException.class);
            assertThat(PhoneNumberConversionCli.execute(args, Map.of(), new PrintStream(output),
                    new PrintStream(diagnostic))).isEqualTo(2);
        }
        assertThat(PhoneNumberConversionCli.execute("check --route import".split(" "), Map.of(),
                new PrintStream(output), new PrintStream(diagnostic))).isEqualTo(2);
        assertThat(output.size()).isZero();
        assertThat(diagnostic.toString()).doesNotContain("sensitive", "604");
    }

    @Test
    void separateCommandCountsFromProtectedFindings() throws Exception {
        var report = new PhoneConversionReport(new Options(Mode.CONVERT, "import", "604", null, List.of()), 7L);
        report.archived("demographic", "phone", "text-moved", true);
        report.increment("clinicSql", 1);
        var archive = report.archive(List.of(new ClinicSqlScan.Finding("report", "17", "private", "demographic.phone")));
        assertThat(archive).contains("private");
        assertThat(report.toJson()).doesNotContain("private", "clinicSqlFindings");
        var result = JSON.readTree(report.toJson());
        assertThat(result.path("changed").asLong()).isOne();
        assertThat(result.at("/emptied/text-moved").asLong()).isOne();
        assertThat(result.path("byFix").fieldNames()).toIterable().containsExactlyInAnyOrder("A", "B", "C", "D", "E", "G", "I", "J", "K");
        assertThat(JSON.readTree(new PhoneConversionReport(new Options(Mode.CHECK, "import", null, null,
                List.of()), null).toJson()).fieldNames()).toIterable().containsExactlyInAnyOrder(
                "mode", "route", "byField", "skipped", "notStored");
    }

    @Test
    void matchContactColumnsAndExactDottedKeysInStoredSql() {
        assertThat(ClinicSqlScan.matches("SELECT d.phone FROM DEMOGRAPHIC d")).containsExactly("demographic.phone");
        assertThat(ClinicSqlScan.matches("select value from property where name='pref.fax'")).contains("property.pref.fax");
        assertThat(ClinicSqlScan.matches("select value from property where name='otherpref.fax'")).isEmpty();
        assertThat(ClinicSqlScan.matches("select phonebook from demographic")).isEmpty();
    }

    @Test
    void countryMustBeExplicitAndNotesMustFitBothTheCharsetAndByteLimit() {
        assertThat(ConversionRegion.of("United Kingdom", null)).isEqualTo("GB");
        assertThat(ConversionRegion.of(null, "Suite 2, Hong Kong")).isEqualTo("HK");
        assertThat(ConversionRegion.of(null, "Israel Street, ON")).isNull();
        assertThat(new ConversionSchema.Column("notes", 5, 5, "latin1").fits("𝄞")).isFalse();
        assertThat(new ConversionSchema.Column("notes", 5, 5, "utf8mb3").fits("𝄞")).isFalse();
        assertThat(new ConversionSchema.Column("notes", 5, 5, "utf8mb4").fits("𝄞")).isTrue();
        assertThat(new ConversionSchema.Column("notes", 5, 5, "utf8mb4").fits("ééé")).isFalse();
    }

    @Test
    void archivedListKeepsPositionsAndRefusedStoredValues() {
        var report = new PhoneConversionReport(new Options(Mode.DRY_RUN, "import", null, null, List.of()), null);
        var value = new PhoneConversionValue(PhoneFields.find("clinic", "clinic_delim_phone").orElseThrow(),
                "4", "|604=555-0123||+2505551234|");
        value.compound(List.of(), null, report);
        assertThat(value.after).isEqualTo("|+16045550123||+2505551234|");
        assertThat(value.detail.toString()).contains("entry=2", "entry=4", "fix=A", "kind=left");
    }
}
