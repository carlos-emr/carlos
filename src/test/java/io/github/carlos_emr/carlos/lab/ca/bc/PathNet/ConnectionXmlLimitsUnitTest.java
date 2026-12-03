/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.lab.ca.bc.PathNet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.InboundXmlLimits;

/**
 * A PathNet batch at and past the XML parser limits (#6494). Results travel as escaped text in one
 * {@code <Message>} element each, so a batch with more than 100,000 {@code &amp;}, {@code &lt;} or
 * {@code &gt;} was refused on JDK 25 and the upload rejected. A batch past a limit is still refused
 * whole ({@code Retrieve} answers {@code null}, which rejects the upload), and the log names the
 * limit and nothing from the batch. All messages are synthetic.
 */
@Tag("unit")
@Tag("lab")
@Tag("security")
@DisplayName("PathNet Connection XML limits")
class ConnectionXmlLimitsUnitTest {

    private static final String PATIENT = "SYNTHETIC^PATIENT";

    private MockedStatic<CarlosProperties> propertiesMock;

    @BeforeEach
    void setUp() {
        // The constructor reads pathnet_url; nothing here makes a request.
        propertiesMock = mockStatic(CarlosProperties.class);
        propertiesMock.when(CarlosProperties::getInstance).thenReturn(mock(CarlosProperties.class));
    }

    @AfterEach
    void tearDown() {
        propertiesMock.close();
    }

    private static String message(int index, int references) {
        return "MSH|^~\\&|PATHNET|LAB|CARLOS|CLINIC|20260101120000||ORU^R01|MSG" + index + "|P|2.3\n"
                + "PID|1||FAKE-" + index + "||" + PATIENT + "||19800101|M\n"
                + "OBX|1|TX|NOTE^Note||" + "<>".repeat(references / 2) + "||||||F\n";
    }

    private static String batch(List<String> messages) {
        StringBuilder xml = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?><HL7Messages MessageFormat=\"ORUR01\" MessageCount=\"")
                .append(messages.size()).append("\" Version=\"2.3\">");
        for (String message : messages) {
            xml.append("<Message>")
                    .append(message.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"))
                    .append("</Message>");
        }
        return xml.append("</HL7Messages>").toString();
    }

    private static ByteArrayInputStream bytes(String xml) {
        return new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("should return every message of a batch past 100,000 escaped characters, with its text intact")
    void shouldReturnEveryMessage_whenBatchIsAboveJdkDefault() {
        List<String> messages = new ArrayList<>();
        for (int i = 1; i <= 11; i++) {
            messages.add(message(i, 10_000));
        }

        assertThat(new Connection().Retrieve(bytes(batch(messages)))).containsExactlyElementsOf(messages);
    }

    @Test
    @DisplayName("should refuse a batch past a limit whole, logging the limit and nothing from the batch")
    void shouldRefuseBatch_whenPastLimit() {
        String deep = "<HL7Messages MessageFormat=\"ORUR01\" MessageCount=\"1\" Version=\"2.3\"><Message>"
                + "<n>".repeat(InboundXmlLimits.MAX_ELEMENT_DEPTH) + PATIENT
                + "</n>".repeat(InboundXmlLimits.MAX_ELEMENT_DEPTH) + "</Message></HL7Messages>";

        try (LogCapture log = LogCapture.forLogger(Connection.class)) {
            assertThat(new Connection().Retrieve(bytes(deep))).isNull();

            assertThat(log.messages()).anySatisfy(line -> assertThat(line).startsWith(
                    "PathNet batch refused: it exceeds " + InboundXmlLimits.describe(InboundXmlLimits.ELEMENT_DEPTH)));
            assertThat(log.messages()).noneSatisfy(line -> assertThat(line).contains("SYNTHETIC"));
            assertThat(log.events()).allSatisfy(event -> assertThat(event.getThrown()).isNull());
        }
    }

    @Test
    @DisplayName("should log a batch that is not well-formed without quoting it")
    void shouldLogMalformedBatch_withoutQuotingIt() {
        String malformed = "<HL7Messages><Message>" + PATIENT + "</Mesage></HL7Messages>";

        try (LogCapture log = LogCapture.forLogger(Connection.class)) {
            assertThat(new Connection().Retrieve(bytes(malformed))).isNull();

            assertThat(log.messages()).anySatisfy(line -> assertThat(line).startsWith("PathNet batch could not be read"));
            assertThat(log.messages()).noneSatisfy(line -> assertThat(line).contains("SYNTHETIC"));
            // The parser's own message quotes the markup ("must be terminated by the matching end-tag").
            assertThat(log.messages()).noneSatisfy(line -> assertThat(line).contains("end-tag"));
            assertThat(log.events()).allSatisfy(event -> assertThat(event.getThrown()).isNull());
        }
    }
}
