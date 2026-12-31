/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.parsers;

import ca.uhn.hl7v2.HL7Exception;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.TimeZone;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Every time form HL7 allows is read from an Excelleris Ontario report, and nothing else is taken for a time. */
@Tag("unit")
@Tag("lab")
@Isolated("Sets the default time zone")
@DisplayName("Times in Excelleris Ontario reports")
class ExcellerisOntarioTimesUnitTest {

    private TimeZone systemZone;

    @BeforeEach
    void useTheClinicsTimeZone() {
        systemZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("America/Toronto"));
    }

    @AfterEach
    void restoreTimeZone() {
        TimeZone.setDefault(systemZone);
    }

    @ParameterizedTest(name = "[{index}] {0} is {1}")
    @CsvSource({
            // Whole seconds, minutes and dates, with and without an offset.
            "20260610,                 2026-06-10",
            "20260610111213,           2026-06-10 11:12:13",
            "20260610111213-0400,      2026-06-10 11:12:13",
            "20260610111213-0700,      2026-06-10 14:12:13",
            "202606101112,             2026-06-10 11:12",
            "202606101112-0400,        2026-06-10 11:12",
            "202606101112-0700,        2026-06-10 14:12",
            // Fractions of a second are legal and carry no more than the display shows.
            "20260610111213.1,         2026-06-10 11:12:13",
            "20260610111213.123,       2026-06-10 11:12:13",
            "20260610111213.1234,      2026-06-10 11:12:13",
            "20260610111213.123-0400,  2026-06-10 11:12:13",
            "20260610111213.123-0700,  2026-06-10 14:12:13",
            // An offset can move a time over midnight, but never a value that is only a date.
            "20260610233000-0700,      2026-06-11 02:30:00",
            "20260610-0700,            2026-06-10",
            // Less than a day of precision stays as short as it was sent.
            "2026061011,               2026-06-10 11",
            "202606,                   2026-06",
            "2026,                     2026",
            // Midnight at the end of a day.
            "20260610240000,           2026-06-11 00:00:00",
            "202606302400-0400,        2026-07-01 00:00",
            // A time that the clocks skipped is the hour after, as a lenient calendar reads it.
            "20260308023000,           2026-03-08 03:30:00",
    })
    void shouldReadTheTime_forEveryFormHl7Allows(String sent, String shown) throws HL7Exception {
        assertThat(report(sent, sent).getServiceDate()).isEqualTo(shown);
        assertThat(report("20260101", sent).getTimeStamp(0, 0)).isEqualTo(shown);
        assertThat(report(sent, "").getObservationDate(0)).isEqualTo(shown);
        assertThatCode(report(sent, "")::requireUploadableReport).doesNotThrowAnyException();
    }

    @ParameterizedTest(name = "[{index}] OBX-14 {0}")
    @ValueSource(strings = {"", "garbage", "20261345", "20260230101500", "20260610250000", "20260610240001", "2026061011121",
            "20260610111213.12345", "20260610111213.123 EST", "202606101112-9900", "20260610111213-040"})
    void shouldTakeTheTimeOfTheOrder_whenTheResultHasNoReadableTime(String sent) throws HL7Exception {
        assertThat(report("20260610111213.123-0400", sent).getTimeStamp(0, 0)).isEqualTo("2026-06-10 11:12:13");
        assertThat(report("", sent).getTimeStamp(0, 0)).isEmpty();
    }

    @ParameterizedTest(name = "[{index}] OBR-7 {0}")
    @ValueSource(strings = {"garbage", "20261345", "20260610111213.12345", "202606101112-9900", "20260610 at eleven"})
    void shouldRefuseTheUpload_whenTheReportTimeIsNotATime(String sent) throws HL7Exception {
        // A stored report still opens; a new one would be listed under the time of its envelope instead.
        assertThat(report(sent, "").getServiceDate()).isEmpty();
        assertThatThrownBy(report(sent, "")::requireUploadableReport)
                .isInstanceOf(HL7Exception.class).hasMessageContaining("OBR-7").hasMessageNotContaining(sent);
    }

    @Test
    void shouldReadNoTime_forTheHl7NullValue() throws HL7Exception {
        // Two double quotes in a field say that it has no value, as an empty field does.
        assertThat(report("\"\"", "\"\"").getServiceDate()).isEmpty();
        assertThatCode(report("\"\"", "")::requireUploadableReport).doesNotThrowAnyException();
        assertThat(report("20260610111213", "\"\"").getTimeStamp(0, 0)).isEqualTo("2026-06-10 11:12:13");
    }

    @ParameterizedTest(name = "[{index}] orders of {0} and {1}")
    @CsvSource({"20260610111213, '', 2026-06-10 11:12:13", "'', 20260610111213, 2026-06-10 11:12:13",
            "20260610111213, garbage, 2026-06-10 11:12:13", "20260611, 20260610111213, 2026-06-10 11:12:13",
            // 23:00 at one place is earlier than 22:30 at another.
            "20260610223000-0700, 20260610230000-0400, 2026-06-10 23:00:00", "'', '', ''"})
    void shouldDateTheReport_byTheEarliestTimeThatCanBeRead(String first, String second, String shown) throws HL7Exception {
        var handler = new ExcellerisOntarioHandler();
        String body = message(first, "");
        handler.init(body + message(second, "").substring(body.indexOf("ORC|")));
        assertThat(handler.getOBRCount()).isEqualTo(2);
        assertThat(handler.getServiceDate()).isEqualTo(shown);
        assertThatCode(handler::requireUploadableReport).doesNotThrowAnyException();
    }

    @ParameterizedTest(name = "[{index}] OBR-22 of the orders {0} and {1}")
    @CsvSource({"20260610120000.123-0400, '', 2026-06-10 12:00:00", "202606110800-0400, '', 2026-06-11 08:00",
            // 22:30 at one place is later than 23:00 at another.
            "20260610223000-0700, 20260610230000-0400, 2026-06-11 01:30:00",
            "20260610120000, not a time, 2026-06-10 12:00:00", "not a time, 20260610120000, 2026-06-10 12:00:00",
            // What the laboratory sent is worth more to the reader than an empty field.
            "not a time, '', not a time", "20260610120000.12345, '', 20260610120000.12345",
            "\"\", '', ''", "'', '', ''"})
    void shouldShowWhenTheReportChanged_forEveryTextThatWasSent(String first, String second, String shown) throws HL7Exception {
        var handler = new ExcellerisOntarioHandler();
        String body = message("20260610111213", "").replace("||CHEMISTRY|", first + "||CHEMISTRY|");
        String next = message("20260610111213", "").replace("||CHEMISTRY|", second + "||CHEMISTRY|");
        handler.init(body + next.substring(next.indexOf("ORC|")));
        assertThat(handler.getOBRCount()).isEqualTo(2);
        assertThat(handler.getReportStatusChangeDate()).isEqualTo(shown);
    }

    @ParameterizedTest(name = "[{index}] PID-7 {0} is {1}")
    @CsvSource({"19800102, 1980-01-02", "19800102000000-0400, 1980-01-02", "198001020000+0000, 1980-01-02",
            "19800102000000.000+0000, 1980-01-02", "19800102000000+1400, 1980-01-02", "19800102240000, 1980-01-02",
            "1980-01-02, 1980-01-02"})
    void shouldKeepTheBirthDate_whateverOffsetIsSentWithIt(String sent, String shown) throws HL7Exception {
        var handler = reportOfAPersonBorn(sent);
        assertThat(handler.getDOB()).isEqualTo(shown);
        assertThat(handler.getAge()).isEqualTo("46 years");
    }

    /** The patient search takes UNKNOWN for a birth date that was not sent, and would not compare it. */
    @ParameterizedTest(name = "[{index}] PID-7 {0} is {1}")
    @CsvSource({"1980, 1980", "198001, 1980-01", "19801302, 19801302", "19800230, 19800230", "1980-01, 1980-01",
            "02/01/1980, 02/01/1980", "02-01-1980, 02-01-1980", "'', UNKNOWN", "\"\", UNKNOWN"})
    void shouldShowTheBirthDate_asFarAsItWasSent(String sent, String shown) throws HL7Exception {
        var handler = reportOfAPersonBorn(sent);
        assertThat(handler.getDOB()).isEqualTo(shown);
        assertThat(handler.getAge()).isEqualTo("UNKNOWN");
    }

    private static ExcellerisOntarioHandler reportOfAPersonBorn(String sent) throws HL7Exception {
        var handler = new ExcellerisOntarioHandler();
        handler.init(message("20260610111213", "").replace("|19800102|", "|" + sent + "|"));
        return handler;
    }

    private static ExcellerisOntarioHandler report(String orderTime, String resultTime) throws HL7Exception {
        var handler = new ExcellerisOntarioHandler();
        handler.init(message(orderTime, resultTime));
        return handler;
    }

    private static String message(String orderTime, String resultTime) {
        return "MSH|^~\\&|SYNTHETIC|QALAB^QAFACILITY^ISO|EMR||20260612130000||ORU^R01|FAKE-MSG|P|2.3.1\r"
                + "PID|1||||FAKE^Patient||19800102|F\r"
                + "ORC|RE||FAKEACCN||F\r"
                + "OBR|1||FAKEACCN|P1^Synthetic panel|||" + orderTime + "|||||||||||||||||CHEMISTRY|F\r"
                + "OBX|1|NM|2823-3^Potassium||4.1|mmol/L|||||F|||" + resultTime + "\r";
    }

    @Test
    void shouldRankCorrectionsAboveLongerCompletedReports_whenScoringOntarioVersions() throws HL7Exception {
        String report = message("20260612120000", "");
        String extraResult = "OBX|2|NM|FAKE^Synthetic||5.0|mmol/L|||||F\r";
        var partial = new ExcellerisOntarioHandler();
        partial.init(report.replace("CHEMISTRY|F", "CHEMISTRY|A") + extraResult);
        var complete = new ExcellerisOntarioHandler();
        complete.init(report + extraResult);
        var correction = new ExcellerisOntarioHandler();
        correction.init(report.replace("CHEMISTRY|F", "CHEMISTRY|C"));
        var dual = new ExcellerisOntarioHandler();
        dual.init(report + report.substring(report.indexOf("ORC|")).replace("CHEMISTRY|F", "CHEMISTRY|C"));

        assertThat(partial.getOBXFinalResultCount()).isEqualTo(2);
        assertThat(complete.getOBXFinalResultCount()).isEqualTo(102);
        assertThat(correction.getOBXFinalResultCount()).isEqualTo(151);
        assertThat(dual.getOrderStatus()).isEqualTo("Completed/Corrected");
        assertThat(dual.getOBXFinalResultCount()).isEqualTo(152);
    }
}
