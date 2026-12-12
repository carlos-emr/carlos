/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.temporal;

import static io.github.carlos_emr.carlos.temporal.ClinicalMoment.Precision;
import static io.github.carlos_emr.carlos.temporal.ClinicalMoment.Status;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Month;
import java.time.Year;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@Tag("unit")
class EpsilonTimestampParserUnitTest {
    private static final ZoneId TORONTO = ZoneId.of("America/Toronto");
    private static final Optional<ZoneId> SENDER = Optional.of(TORONTO);
    private static final Optional<ZoneId> UNKNOWN = Optional.empty();

    private static void assertUnresolved(ClinicalMoment moment, Status status) {
        assertEquals(status, moment.status());
        assertTrue(moment.resolvedInstant().isEmpty());
        assertTrue(moment.calendarDateIn(TORONTO).isEmpty());
        assertTrue(moment.inZone(ZoneOffset.UTC).isEmpty());
    }

    // Fixture-specific field positions. Production framing and escaping remain the HL7 parser's job.
    @ParameterizedTest
    @CsvSource({"medhealth-general.hl7,5,32,MINUTE,PARTIAL", "medhealth-pap.hl7,7,76,YEAR,EMPTY"})
    void shouldKeepObservationDistinctFromReceipt_inEpsilonFixtures(String file, int orders, int readings,
            Precision message, Status service) throws IOException {
        int headers = 0;
        int reports = 0;
        int observations = 0;
        var path = Path.of("src/test/resources/labs/HL7-Epsilon", file);
        for (String line : Files.readAllLines(path, StandardCharsets.ISO_8859_1)) {
            String[] fields = line.split("[|]", -1);
            switch (fields[0]) {
                case "MSH" -> {
                    headers++;
                    assertEquals(message, EpsilonTimestampParser.parse(fields[6], SENDER).precision());
                }
                case "OBR" -> {
                    reports++;
                    assertUnresolved(EpsilonTimestampParser.parse(fields[6], SENDER), service);
                    assertUnresolved(EpsilonTimestampParser.parse(fields[7], SENDER), Status.EMPTY);
                    assertEquals(Precision.MINUTE, EpsilonTimestampParser.parse(fields[14], SENDER).precision());
                }
                case "OBX" -> {
                    observations++;
                    assertUnresolved(EpsilonTimestampParser.parse(fields[14], SENDER), Status.EMPTY);
                }
                default -> { /* Non-temporal fixture segments. */ }
            }
        }
        assertEquals(1, headers);
        assertEquals(orders, reports);
        assertEquals(readings, observations);
    }

    @Test
    void shouldDistinguishAbsenceEmptyAndExplicitNull_beforeNormalization() {
        var absent = EpsilonTimestampParser.parse(null, UNKNOWN);
        assertUnresolved(absent, Status.MISSING);
        assertTrue(absent.sourceDate().isEmpty());
        assertTrue(absent.suppliedOffset().isEmpty());
        assertEquals(Precision.UNKNOWN, absent.precision());
        assertUnresolved(EpsilonTimestampParser.parse("", SENDER), Status.EMPTY);
        assertUnresolved(EpsilonTimestampParser.parse("\"\"", SENDER), Status.EXPLICIT_NULL);
        assertThrows(NullPointerException.class, () -> EpsilonTimestampParser.parse(null, null));
        assertThrows(NullPointerException.class, () -> absent.inZone(null));
    }

    @Test
    void shouldRejectMalformedTokens_withoutTrimmingOrRollover() {
        for (String token : new String[]{" ", "2025 ", "20250", "2025\n", "20250102x", "0000",
                "00000101", "19000229", "20250229", "202513", "20250200", "2025010124",
                "202501011460", "20250101000060", "202501011231.1", "20250101120000.",
                "20250101120000.12345", "20250101120000-0460", "20250101120000+1900",
                "20250101120000-1401", "20250101120000+1500", "20250101120000Z", "20250101120000+04:00", "20250101120000^S", "１２３４"}) {
            ClinicalMoment value = EpsilonTimestampParser.parse(token, SENDER);
            assertUnresolved(value, Status.INVALID);
            assertEquals(Precision.UNKNOWN, value.precision());
            assertTrue(value.sourceDate().isEmpty());
        }
    }

    @Test
    void shouldPreserveKnownCalendarParts_evenWhenAnOffsetIsPresent() {
        assertEquals(Precision.YEAR, EpsilonTimestampParser.parse("0001", UNKNOWN).precision());
        var month = EpsilonTimestampParser.parse("202402", SENDER);
        assertUnresolved(month, Status.PARTIAL);
        assertEquals(Precision.MONTH, month.precision());
        assertEquals(LocalDate.of(2024, Month.FEBRUARY, 29), month.sourceDate().orElseThrow().possibleDays().latest());
        var day = EpsilonTimestampParser.parse("20240229", UNKNOWN);
        assertEquals(Precision.DAY, day.precision());
        assertUnresolved(day, Status.PARTIAL);
        var hour = assertInstanceOf(ClinicalMoment.Partial.class, EpsilonTimestampParser.parse("2025051214", SENDER));
        assertEquals(Precision.HOUR, hour.precision());
        assertEquals(14, hour.hour().orElseThrow());
        assertTrue(hour.minute().isEmpty());
        var minute = assertInstanceOf(ClinicalMoment.Partial.class,
                EpsilonTimestampParser.parse("202505121409-0400", UNKNOWN));
        assertUnresolved(minute, Status.PARTIAL);
        assertEquals(Precision.MINUTE, minute.precision());
        assertEquals(9, minute.minute().orElseThrow());
        assertEquals(ZoneOffset.ofHours(-4), minute.suppliedOffset().orElseThrow());
        assertEquals("ClinicalMoment[MINUTE]", minute.toString());
    }

    @ParameterizedTest
    @CsvSource({
            "2025070112-0500, HOUR, CONFLICT",
            "202507011230-0500, MINUTE, CONFLICT",
            "2025030902-0500, HOUR, CONFLICT",
            "202503090159-0500, MINUTE, PARTIAL",
            "202511020130-0400, MINUTE, PARTIAL",
            "202511020130-0500, MINUTE, PARTIAL",
            "202511020130-0600, MINUTE, CONFLICT",
            "20250701-0500, DAY, CONFLICT",
            "202503-0400, MONTH, PARTIAL",
            "2025-0400, YEAR, PARTIAL",
            "2025+0000, YEAR, CONFLICT"
    })
    void shouldCheckOffsetAcrossTheWholePartialInterval_withoutChoosingAnInstant(
            String token, Precision precision, Status status) {
        var value = assertInstanceOf(ClinicalMoment.Partial.class, EpsilonTimestampParser.parse(token, SENDER));
        assertUnresolved(value, status);
        assertEquals(precision, value.precision());
        assertEquals(SENDER, value.senderZone());
        assertEquals(ZoneOffset.of(token.substring(token.length() - 5)), value.suppliedOffset().orElseThrow());
        assertTrue(value.sourceDate().isPresent());
    }

    @Test
    void shouldAcceptPartOfAnHour_whenTheGapEndsAtHalfPast() {
        var sender = Optional.of(ZoneId.of("Australia/Lord_Howe"));
        assertUnresolved(EpsilonTimestampParser.parse("2025100502+1100", sender), Status.PARTIAL);
        assertUnresolved(EpsilonTimestampParser.parse("202510050229+1100", sender), Status.CONFLICT);
        assertUnresolved(EpsilonTimestampParser.parse("202510050230+1100", sender), Status.PARTIAL);
        assertUnresolved(EpsilonTimestampParser.parse("202501011200-0500", Optional.of(ZoneId.of("UTC"))),
                Status.CONFLICT);
    }

    @Test
    void shouldRequireAUniqueInterpretation_inTheTrustedZone() {
        Optional<ZoneId> fixed = Optional.of(ZoneOffset.ofHours(-4));
        assertThrows(IllegalArgumentException.class, () -> EpsilonTimestampParser.parse("20251102013000", fixed));
        assertEquals(Status.RESOLVED, EpsilonTimestampParser.parse("20250701120000+1400", UNKNOWN).status());
        assertUnresolved(EpsilonTimestampParser.parse("20251102013000", SENDER), Status.AMBIGUOUS);
        assertUnresolved(EpsilonTimestampParser.parse("20250309023000", SENDER), Status.GAP);
        assertUnresolved(EpsilonTimestampParser.parse("20250309023000-0500", SENDER), Status.CONFLICT);
        assertUnresolved(EpsilonTimestampParser.parse("20250701120000-0500", SENDER), Status.CONFLICT);
        assertUnresolved(EpsilonTimestampParser.parse("20250701120000", UNKNOWN), Status.ZONE_UNKNOWN);

        var summer = assertInstanceOf(ClinicalMoment.Timed.class, EpsilonTimestampParser.parse("20250701120000", SENDER));
        assertEquals(SENDER, summer.senderZone());
        assertTrue(summer.suppliedOffset().isEmpty());
        assertEquals(Instant.parse("2025-07-01T16:00:00Z"), summer.resolvedInstant().orElseThrow());
        var early = EpsilonTimestampParser.parse("20251102013000-0400", SENDER);
        var late = EpsilonTimestampParser.parse("20251102013000-0500", SENDER);
        assertEquals(Instant.parse("2025-11-02T05:30:00Z"), early.resolvedInstant().orElseThrow());
        assertEquals(Instant.parse("2025-11-02T06:30:00Z"), late.resolvedInstant().orElseThrow());
        assertEquals(ZoneOffset.ofHours(-5), late.inZone(TORONTO).orElseThrow().getOffset());
        assertEquals("ClinicalMoment[RESOLVED, SECOND]", early.toString());
    }

    @Test
    void shouldKeepTrailingZerosAndSourceDay_whenTheClinicDayDiffers() {
        for (int length = 1; length <= 4; length++) {
            String token = "20250102010000." + "1000".substring(0, length) + "+0000";
            var moment = assertInstanceOf(ClinicalMoment.Timed.class, EpsilonTimestampParser.parse(token, UNKNOWN));
            assertEquals(Status.RESOLVED, moment.status());
            assertEquals(Precision.valueOf("FRACTION_" + length), moment.precision());
            assertEquals(ZoneOffset.UTC, moment.suppliedOffset().orElseThrow());
            assertEquals(Instant.parse("2025-01-02T01:00:00.100Z"), moment.resolvedInstant().orElseThrow());
            assertEquals(100_000_000, moment.local().getNano());
            assertEquals(LocalDate.of(2025, Month.JANUARY, 2), moment.sourceDate().orElseThrow().exactDate().orElseThrow());
            assertEquals(LocalDate.of(2025, Month.JANUARY, 1), moment.calendarDateIn(TORONTO).orElseThrow());
        }
    }

    @Test
    void shouldRejectImpossibleCombinations_whenConstructingValuesDirectly() {
        var year = ClinicalDate.of(Year.of(2025));
        var none = OptionalInt.empty();
        var partial = new ClinicalMoment.Partial(year, none, none, Optional.empty());
        assertEquals(Optional.empty(), partial.senderZone());
        assertUnresolved(partial, Status.PARTIAL);
        var one = OptionalInt.of(1);
        assertThrows(IllegalArgumentException.class, () -> new ClinicalMoment.Partial(year, one, none, Optional.empty()));
        assertThrows(IllegalArgumentException.class, () -> new ClinicalMoment.Partial(year, none, one, Optional.empty()));
        var clock = LocalDateTime.of(2025, Month.JANUARY, 1, 1, 1, 1, 1);
        for (int digits : new int[]{0, 4, 5}) {
            assertThrows(IllegalArgumentException.class,
                    () -> new ClinicalMoment.Timed(clock, digits, Optional.empty(), UNKNOWN));
        }
        for (int badYear : new int[]{0, 10000}) {
            var invalidYear = clock.withNano(0).withYear(badYear);
            assertThrows(IllegalArgumentException.class,
                    () -> new ClinicalMoment.Timed(invalidYear, 0, Optional.empty(), UNKNOWN));
        }
    }

    @Test
    void shouldCheckUtcStorageCapacity_afterOffsetConversion() {
        var early = EpsilonTimestampParser.parse("09991231235959+0000", UNKNOWN);
        assertUnresolved(early, Status.UNREPRESENTABLE);
        assertEquals(999, early.sourceDate().orElseThrow().exactDate().orElseThrow().getYear());
        assertUnresolved(EpsilonTimestampParser.parse("10000101000000+0100", UNKNOWN), Status.UNREPRESENTABLE);
        assertUnresolved(EpsilonTimestampParser.parse("99991231235959-0100", UNKNOWN), Status.UNREPRESENTABLE);
        assertEquals(Status.RESOLVED, EpsilonTimestampParser.parse("09991231230000-0100", UNKNOWN).status());
    }
}
