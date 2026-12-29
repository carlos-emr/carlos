/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.parsers;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import ca.uhn.hl7v2.HL7Exception;

/**
 * Unit tests for {@link IHAHandler}, {@link MEDITECHHandler}, and {@link HHSEmrDownloadHandler}
 * timestamp guards, timezone offset conversion, header deduplication, and strict DOB parsing.
 *
 * @since 2026-12-26
 */
@Tag("unit")
@Tag("lab")
@DisplayName("IHAHandler, MEDITECHHandler, and HHSEmrDownloadHandler unit tests")
class IHAAndHhsEmrHandlerUnitTest {

    @Test
    void shouldGuardMalformedTimestampsAndConvertOffsets_inMeditechHandler() {
        assertThat(MEDITECHHandler.formatDateTime(null)).isEmpty();
        assertThat(MEDITECHHandler.formatDateTime("")).isEmpty();
        assertThat(MEDITECHHandler.formatDateTime("   ")).isEmpty();
        assertThat(MEDITECHHandler.formatDateTime("2026031021300012345")).isEmpty();
        assertThat(MEDITECHHandler.formatDateTime("-0400")).isEmpty();

        LocalDateTime localTarget = LocalDateTime.of(2026, 3, 10, 21, 30, 0);
        String sentWithOffset = localTarget.atZone(ZoneId.systemDefault())
                .withZoneSameInstant(ZoneOffset.of("-0700"))
                .format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss")) + "-0700";
        assertThat(MEDITECHHandler.formatDateTime(sentWithOffset)).isEqualTo("2026-03-10 21:30:00");
        assertThat(MEDITECHHandler.formatDateTime("20260310213000.25")).isEqualTo("2026-03-10 21:30:00");
    }

    @Test
    @SuppressWarnings("deprecation")
    void shouldGuardMalformedTimestampsAndConvertOffsets_inIhaHandler() throws HL7Exception {
        LocalDateTime localTarget = LocalDateTime.of(2026, 3, 10, 21, 30, 0);
        String sentWithOffset = localTarget.atZone(ZoneId.systemDefault())
                .withZoneSameInstant(ZoneOffset.of("-0700"))
                .format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss")) + "-0700";

        String validMsg = String.join("\r",
                "MSH|^~\\&|IHA|FAKELAB|CARLOS|CLINIC|" + sentWithOffset + "||ORU^R01|FAKE-IHA-1|P|2.3",
                "PID|1||9999999999||FAKE^Patient||19800102|F",
                "OBR|1|PL1|FAKEACC|CHEM^Chemistry|||" + sentWithOffset + "|||||||" + sentWithOffset,
                "OBX|1|NM|K^Potassium||4.1|mmol/L|3.5-5.0|N|||F") + "\r";
        IHAHandler valid = new IHAHandler();
        valid.init(validMsg);
        assertThat(valid.getMsgDate()).isEqualTo("2026-03-10 21:30:00");
        assertThat(valid.getTimeStamp(0, 0)).isEqualTo("2026-03-10 21:30:00");
        assertThat(valid.getRequestDate(0)).isEqualTo("2026-03-10 21:30:00");

        String badTimeMsg = String.join("\r",
                "MSH|^~\\&|IHA|FAKELAB|CARLOS|CLINIC|2026031021300099999||ORU^R01|FAKE-IHA-2|P|2.3",
                "PID|1||9999999999||FAKE^Patient||19800102|F",
                "OBR|1|PL1|FAKEACC|CHEM^Chemistry||||||||||",
                "OBX|1|NM|K^Potassium||4.1|mmol/L|3.5-5.0|N|||F") + "\r";
        IHAHandler bad = new IHAHandler();
        bad.init(badTimeMsg);
        assertThat(bad.getMsgDate()).isEmpty();
        assertThat(bad.getTimeStamp(0, 0)).isEmpty();
        assertThat(bad.getRequestDate(0)).isEmpty();
    }

    @Test
    void shouldDeduplicateHeadersAndResolveObservationHeaderWithoutInitOrderNpe_inHhsEmrHandler() throws HL7Exception {
        String hl7 = String.join("\r",
                "MSH|^~\\&|HHSEMR|FAKELAB|CARLOS|CLINIC|20260310120000||ORU^R01|FAKE-HHS-1|P|2.3",
                "PID|1||9999999999||FAKE^Patient||02/03/1980|F",
                "OBR|1||ACC1|CHEM^Chemistry|||20260310080000",
                "OBX|1|NM|NA^Sodium||140|mmol/L|135-145|N|||F",
                "OBR|2||ACC1|CHEM^Chemistry|||20260310080000",
                "OBX|1|NM|K^Potassium||4.2|mmol/L|3.5-5.0|N|||F",
                "OBR|3||ACC1|HAEM^Hematology|||20260310080000",
                "OBX|1|NM|HGB^Hemoglobin||140|g/L|120-160|N|||F") + "\r";

        HHSEmrDownloadHandler handler = new HHSEmrDownloadHandler();
        handler.init(hl7);

        // Calling getObservationHeader BEFORE getHeaders must not throw NPE.
        assertThat(handler.getObservationHeader(0, 0)).isEqualTo("Chemistry");
        assertThat(handler.getObservationHeader(1, 0)).isEqualTo("Chemistry");
        assertThat(handler.getObservationHeader(2, 0)).isEqualTo("Hematology");
        assertThat(handler.getObservationHeader(-1, 0)).isEmpty();
        assertThat(handler.getObservationHeader(9, 0)).isEmpty();

        // getHeaders must deduplicate repeated OBR names while preserving order.
        assertThat(handler.getHeaders()).containsExactly("Chemistry", "Hematology");
        // Calling getObservationHeader AFTER deduplicated getHeaders must still resolve index 2 safely.
        assertThat(handler.getObservationHeader(2, 0)).isEqualTo("Hematology");
    }

    @Test
    void shouldParseHhsBirthDatesStrictly_withoutCalendarRollover() throws HL7Exception {
        String template = String.join("\r",
                "MSH|^~\\&|HHSEMR|FAKELAB|CARLOS|CLINIC|20260310120000||ORU^R01|FAKE-HHS-DOB|P|2.3",
                "PID|1||9999999999||FAKE^Patient||%s|F",
                "OBR|1||ACC1|CHEM^Chemistry|||20260310080000",
                "OBX|1|NM|NA^Sodium||140|mmol/L|135-145|N|||F") + "\r";

        HHSEmrDownloadHandler slash = new HHSEmrDownloadHandler();
        slash.init(String.format(template, "01/02/1980"));
        assertThat(slash.getDOB()).isEqualTo("1980-01-02");

        HHSEmrDownloadHandler named = new HHSEmrDownloadHandler();
        named.init(String.format(template, "2 Jan 1980"));
        assertThat(named.getDOB()).isEqualTo("1980-01-02");

        HHSEmrDownloadHandler invalidSlash = new HHSEmrDownloadHandler();
        invalidSlash.init(String.format(template, "02/30/1980"));
        assertThat(invalidSlash.getDOB()).isEqualTo("02/30/1980");
        assertThat(invalidSlash.getAge()).isEqualTo("N/A");

        HHSEmrDownloadHandler invalidNamed = new HHSEmrDownloadHandler();
        invalidNamed.init(String.format(template, "30 Feb 1980"));
        assertThat(invalidNamed.getDOB()).isEqualTo("30 Feb 1980");
        assertThat(invalidNamed.getAge()).isEqualTo("N/A");
    }
}
