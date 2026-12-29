/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.parsers;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.apache.commons.codec.binary.Base64;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The laboratory readers write no value of a report to the server log, also when they cannot read it.
 * Every value of the reports here is marked: with FAKE, or with a year of birth that occurs nowhere else.
 *
 * @since 2026-12-25
 */
@Tag("unit")
@Tag("lab")
@Tag("security")
@DisplayName("What the laboratory readers write to the server log")
class LabReaderLogUnitTest extends CarlosUnitTestBase {
    private static final String YEAR = "1937";

    @BeforeEach
    void storeNoEarlierReport() {
        // BioTest looks up earlier versions of the report; with none stored it parses this one.
        createAndRegisterMock(Hl7TextInfoDao.class);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"ALPHA", "BIOTEST", "CDL", "CLS", "CML", "EPSILON", "ExcellerisON", "GDML", "HHSEMR", "HL7",
            "IHA", "IHAPOI", "MDS", "MEDITECH", "OLIS_HL7", "PATHL7", "Spire", "TRUENORTH"})
    void shouldLogNoValueOfTheReport_whenADateCannotBeRead(String feed) {
        try (LogCapture log = LogCapture.forLogger("io.github.carlos_emr.carlos")) {
            for (String date : List.of("FAKE date", YEAR, YEAR + "05", YEAR + "051", YEAR + "0510", YEAR + "-05-10",
                    YEAR + "05100930", "10/05/" + YEAR, YEAR + "0510 09:", "")) {
                readEverything(Factory.getHandler(feed, String.join("\r",
                        "MSH|^~\\&|SYNTHETIC|QALAB|CARLOS|TEST|" + date + "||ORU^R01|FAKE-1-1|P|2.3|||ER|AL",
                        "PID|1|FAKE-ID|FAKE-ID||FAKE^RESULT||" + date + "|F",
                        "ORC|RE||FAKE-1||||||||||||" + date,
                        "OBR|1|FAKE-1|FAKE-1|FAKE^FAKE panel||" + date + "|" + date + "|||||||" + date
                                + "||FAKE-9^FAKE-DOCTOR||||||" + date + "||LAB|F",
                        "OBX|1|NM|FAKE^FAKE test||FAKE result|FAKE unit|FAKE range|HH|||F|||" + date,
                        "NTE|1||FAKE comment") + "\r"));
            }

            assertThat(written(log)).noneMatch(text -> text.contains("FAKE") || text.contains(YEAR));
        }
    }

    @Test
    void shouldLogNoValueOfTheReport_whenTheTextIsNoHl7Message() {
        String text = "PID|1|FAKE-ID|FAKE-ID||FAKE^RESULT||" + YEAR + "0510|F\r";
        Hl7TextMessage stored = new Hl7TextMessage();
        stored.setType("HL7");
        stored.setBase64EncodedeMessage(new String(Base64.encodeBase64(text.getBytes())));
        try (LogCapture log = LogCapture.forLogger("io.github.carlos_emr.carlos")) {
            for (String feed : List.of("HL7", "CML", "PATHL7", "ExcellerisON")) {
                assertThat(Factory.getHandler(feed, text)).as(feed).isNull();
            }
            assertThat(Factory.getHandler(stored)).isNull();

            assertThat(written(log)).isNotEmpty().noneMatch(line -> line.contains("FAKE") || line.contains(YEAR));
        }
    }

    /** Calls what the pages and the upload call: everything that needs at most the numbers of an order, a result and a comment. */
    private static void readEverything(MessageHandler report) {
        if (report == null) return;
        for (Method method : report.getClass().getMethods()) {
            if (method.getDeclaringClass() == Object.class
                    || !Arrays.stream(method.getParameterTypes()).allMatch(type -> type == int.class)) {
                continue;
            }
            try {
                method.invoke(report, Arrays.stream(method.getParameterTypes()).map(type -> 0).toArray());
            } catch (InvocationTargetException | IllegalAccessException unanswered) {
                // What a reader answers is not the subject here, only what it writes to the log.
            }
        }
    }

    private static List<String> written(LogCapture log) {
        return log.events().stream().map(event -> {
            StringBuilder text = new StringBuilder(event.getLoggerName()).append(": ")
                    .append(event.getMessage().getFormattedMessage());
            for (Throwable thrown = event.getThrown(); thrown != null; thrown = thrown.getCause()) {
                text.append(" / ").append(thrown.getClass().getSimpleName()).append(": ").append(thrown.getMessage());
            }
            return text.toString();
        }).distinct().toList();
    }
}
