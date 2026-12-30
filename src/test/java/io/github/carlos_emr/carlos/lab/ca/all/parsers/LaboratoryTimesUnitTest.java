/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.parsers;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.lab.ca.all.util.ObservationTime;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * A time with an offset or a fraction of a second is read like the same time without them, on the clock of the server.
 *
 * <p>The expected times follow the time zone of the JVM. A test that set another one would leave it behind in the
 * formatters that {@code CachedDateFormats} keeps for the life of the thread, and so change later test classes.
 */
@Tag("unit")
@Tag("lab")
@DisplayName("Times with an offset or a fraction in laboratory reports")
class LaboratoryTimesUnitTest extends CarlosUnitTestBase {
    /** A clinic's own LAB_TYPES file can still name it for IHA; the file that comes with CARLOS names the IHAPOI reader. */
    private static final String OLDER_IHA_READER = "IHAHandler";

    @BeforeEach
    void storeNoEarlierReport() {
        // BioTest looks up earlier versions of the report; with none stored it parses this one.
        createAndRegisterMock(Hl7TextInfoDao.class);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"ALPHA", "BIOTEST", "CDL", "CLS", "CML", "HHSEMR", "HL7", "IHAPOI", "MDS", "MEDITECH", "PATHL7", "Spire", "TRUENORTH"})
    void shouldShowTheMomentOnTheServersClock_whenAnOffsetIsSent(String feed) {
        // Half past nine in the evening here. A laboratory with the first offset writes the next day.
        LocalDateTime shown = LocalDateTime.of(2026, 3, 10, 21, 30);
        for (String offset : List.of("+1400", "+0000", "-0400", "-0700", "-1200")) {
            var there = shown.atZone(ZoneId.systemDefault()).withZoneSameInstant(ZoneOffset.of(offset));
            for (String form : List.of("yyyyMMddHHmmss", "yyyyMMddHHmmss'.25'")) {
                String sent = there.format(DateTimeFormatter.ofPattern(form)) + offset;
                assertThat(times(report(feed, sent, "19800102"))).as(sent)
                        .isEqualTo(times(report(feed, "20260310213000", "19800102"))).contains("2026-03-10 21:30:00");
            }
            String minutes = there.format(DateTimeFormatter.ofPattern("yyyyMMddHHmm")) + offset;
            assertThat(times(report(feed, minutes, "19800102"))).as(minutes)
                    .isEqualTo(times(report(feed, "202603102130", "19800102")));
            // A date stays the date that was sent.
            assertThat(times(report(feed, "20260310" + offset, "19800102"))).as(offset)
                    .isEqualTo(times(report(feed, "20260310", "19800102")));
        }
        assertThat(times(report(feed, "20260310213000.5", "19800102")))
                .isEqualTo(times(report(feed, "20260310213000", "19800102")));
    }

    @Test
    void shouldReadTheLaboratorysClock_whenEpsilonPassesOverTheOffset() {
        for (String sent : List.of("20260310213000-0400", "20260310213000.5", "20260310213000.123-0400",
                "202603102130-0400", "202603102130+0000")) {
            assertThat(ObservationTime.parse(report("EPSILON", sent, "19800102").getTimeStamp(0, 0))).as(sent)
                    .isEqualTo(ObservationTime.parse("2026-03-10 21:30:00"));
        }
    }

    /** HL7 shows how precise a time is by the number of its digits. */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"ALPHA", "CDL"})
    void shouldShowATimeAsPreciselyAsItWasSent_whenConvertingTheOffset(String feed) {
        Map.of("2026", "2026", "202603", "2026-03", "20260310", "2026-03-10", "2026031021", "2026-03-10 21",
                "202603102130", "2026-03-10 21:30", "20260310213045", "2026-03-10 21:30:45").forEach((sent, shown) -> {
            for (String suffix : List.of("", "-0400", "+0530")) {
                MessageHandler report = report(feed, sent + suffix, "19800102");
                String expected = shown;
                if (!suffix.isEmpty() && sent.length() > 8) {
                    String full = sent + "0".repeat(14 - sent.length());
                    expected = LocalDateTime.parse(full, DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))
                            .atOffset(ZoneOffset.of(suffix)).atZoneSameInstant(ZoneId.systemDefault())
                            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss".substring(0, shown.length())));
                }
                assertThat(List.of(report.getTimeStamp(0, 0), report.getRequestDate(0), report.getServiceDate()))
                        .as(sent + suffix).containsOnly(expected);
            }
        });
        // An unknown month (00), a half-sent digit, or end-of-day 24:00 is normalized without rolling invalid dates.
        Map.of("20260310213", "2026-03-10 21", "202600", "2026", "2026031024", "2026-03-11 00").forEach((sent, shown) ->
                assertThat(report(feed, sent, "19800102").getTimeStamp(0, 0)).as(sent).isEqualTo(shown));
        // Text that is not a valid calendar HL7 time (including impossible dates, months 13-99, invalid hours, or garbage tails) is not shown.
        for (String sent : List.of("", "202", "0000", "000000", "2026-03-10", "10/03/2026", "unknown",
                "202613-0400", "202603102130+1960", "2026031099", "20260230", "20260600", "20260310XYZ")) {
            assertThat(report(feed, sent, "19800102").getTimeStamp(0, 0)).as(sent).isEmpty();
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"ALPHA", "BIOTEST", "CDL", "CLS", "CML", "EPSILON", "HL7", "IHAPOI", "MDS", "MEDITECH", "PATHL7", "Spire", "TRUENORTH"})
    void shouldKeepTheBirthDate_whateverOffsetIsSentWithIt(String feed) {
        // On the clock of the server the first three are the day before and the last one is the day after.
        for (String sent : List.of("19800102000000+1400", "19800102000000.000+1400", "198001020000+1400", "19800102235959-1200")) {
            assertThat(report(feed, "20260310213000", sent).getDOB()).as(sent).startsWith("1980-01-02");
        }
    }

    /** The patient search compares what a reader returns here; left blank, it would not compare the birth date at all. */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"ALPHA", "BIOTEST", "CDL", "CLS", "CML", "EPSILON", "GDML", "HL7", "IHA", "IHAPOI", "MDS", "MEDITECH",
            "PATHL7", "Spire", "TRUENORTH", OLDER_IHA_READER})
    void shouldShowTheBirthDate_asFarAsItWasSent(String feed) {
        for (String whole : List.of("19800102", "1980010224", "19800102240000", "1980-01-02")) {
            MessageHandler report = report(feed, "20260310213000", whole);
            assertThat(report.getDOB()).as(whole).isEqualTo("1980-01-02");
            assertThat(report.getAge()).as(whole).isNotBlank().isNotEqualTo("N/A");
        }
        Map<String, String> shown = new HashMap<>(Map.of("1980", "1980", "1980-0500", "1980", "198000", "1980",
                "198001", "1980-01", "", "", "\"\"", ""));
        // Text that is no date is shown as it was sent, and so is a day or month that cannot exist or has garbage tails.
        for (String unreadable : List.of("1980-01", "02/01/1980", "02-01-1980", "19801", "0000", "unknown", "19801301",
                "19800230", "19800000", "198013", "198099", "19800600", "19800615XYZ")) {
            shown.put(unreadable, unreadable);
        }
        shown.forEach((sent, expected) -> {
            MessageHandler report = report(feed, "20260310213000", sent);
            assertThat(report.getDOB()).as(sent).isEqualTo(expected);
            assertThat(report.getAge()).as(sent).isEqualTo("N/A");
        });
    }

    /** This feed writes the month, the day and the year. Text in another form was left out, and so was not compared. */
    @Test
    void shouldShowTheBirthDate_inEveryFormThatHhsemrCanSend() {
        for (String whole : List.of("01/02/1980", "2 Jan 1980", "19800102", "19800102000000+1400", "1980-01-02")) {
            MessageHandler report = report("HHSEMR", "20260310213000", whole);
            assertThat(report.getDOB()).as(whole).isEqualTo("1980-01-02");
            assertThat(report.getAge()).as(whole).isNotBlank().isNotEqualTo("N/A");
        }
        Map.of("1980", "1980", "198001", "1980-01", "19800230", "19800230", "02/30/1980", "02/30/1980",
                        "30 Feb 1980", "30 Feb 1980", "02-01-1980", "02-01-1980", "", "", "\"\"", "")
                .forEach((sent, expected) -> {
                    MessageHandler report = report("HHSEMR", "20260310213000", sent);
                    assertThat(report.getDOB()).as(sent).isEqualTo(expected);
                    assertThat(report.getAge()).as(sent).isEqualTo("N/A");
                });
    }

    @Test
    void shouldReadTheHour_whenCmlSendsNoMinutes() {
        for (String sent : List.of("2026031021", "2026031021" + ZoneId.systemDefault().getRules()
                .getOffset(LocalDateTime.of(2026, 3, 10, 21, 0)).getId().replace("Z", "+0000").replace(":", ""))) {
            assertThat(times(report("CML", sent, "19800102"))).as(sent).containsOnly("2026-03-10 21");
        }
        // An hour that no day has is not a time.
        assertThat(times(report("CML", "2026031025", "19800102"))).containsOnly("");
    }

    /** What the lab page, the chart's list of reports and the filed measurements take from a report. */
    private static List<String> times(MessageHandler report) {
        return List.of(report.getTimeStamp(0, 0), report.getServiceDate(), report.getMsgDate(), report.getRequestDate(0));
    }

    private static MessageHandler report(String feed, String time, String born) {
        String message = String.join("\r",
                "MSH|^~\\&|SYNTHETIC|QALAB|CARLOS|TEST|" + time + "||ORU^R01|TIMES-1-1|P|2.3|||ER|AL",
                "PID|1|9999999999|9999999999||FAKE^RESULT||" + born + "|F",
                "ORC|RE||TEST1||||||||||||" + time,
                "OBR|1|TEST1|TEST1|CHEM^Synthetic panel||" + time + "|" + time + "|||||||" + time
                        + "||99999^FAKE-DOCTOR||||||" + time + "||LAB|F",
                "OBX|1|NM|K^Potassium||6.9|mmol/L|3.5-5.0|HH|||F|||" + time) + "\r";
        if (feed.equals(OLDER_IHA_READER)) {
            IHAHandler older = new IHAHandler();
            assertThatCode(() -> older.init(message)).doesNotThrowAnyException();
            return older;
        }
        MessageHandler report = Factory.getHandler(feed, message);
        assertThat(report).as(feed).isNotNull();
        return report;
    }
}
