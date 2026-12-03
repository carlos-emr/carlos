/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.hospitalReportManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.InboundXmlLimits;

/**
 * Stored HRM reports at and past each XML parser limit (#6494).
 *
 * <p>JDK 25 refuses a document with more than 100,000 predefined references ({@code &amp;},
 * {@code &lt;} and the like). An HRM narrative is unbounded and keeps its white space, so a long
 * report of escaped text reached that limit and the chart showed "HRM report not found". The
 * reports here are the shipped synthetic demo fixture with its narrative or root element changed.
 * A refused report is never half read: {@link HRMReportParser#parseReport} returns {@code null}
 * with the failure in its error list, and the log names the limit and nothing from the report.
 */
@Tag("unit")
@Tag("fast")
@Tag("security")
@DisplayName("HRMReportParser XML limits")
class HRMReportParserXmlLimitsUnitTest {

    private static final Path FIXTURE = Path.of(".devcontainer/db/db_data/hrm/demo-hrm-diagnostic-imaging.xml");
    private static final String ROOT = "<OmdCds xmlns=\"cds\" xmlns:cdsd=\"cds_dt\"";
    private static final String TEXT_OPEN = "<cdsd:TextContent>";
    private static final String TEXT_CLOSE = "</cdsd:TextContent>";
    /** Text from the fixture's demographics, standing in for patient data that must not be logged. */
    private static final String PATIENT_NAME = "FAKE-Jones";

    @TempDir
    Path documentDir;

    private String fixture;
    private MockedStatic<CarlosProperties> propertiesMock;

    @BeforeEach
    void setUp() throws Exception {
        fixture = Files.readString(FIXTURE);
        propertiesMock = mockStatic(CarlosProperties.class);
        CarlosProperties properties = mock(CarlosProperties.class);
        propertiesMock.when(CarlosProperties::getInstance).thenReturn(properties);
        when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documentDir.toString());
    }

    @AfterEach
    void tearDown() {
        propertiesMock.close();
    }

    /** A narrative of {@code count} predefined references, in lines as a typed report has them. */
    private static String escapedNarrative(int count) {
        StringBuilder text = new StringBuilder(count * 6);
        String[] references = {"&amp;", "&lt;", "&gt;", "&quot;", "&apos;"};
        for (int i = 0; i < count; i++) {
            text.append(references[i % references.length]);
            if (i % 80 == 79) {
                text.append('\n');
            }
        }
        return text.toString();
    }

    private String withNarrative(String narrative) {
        int start = fixture.indexOf(TEXT_OPEN) + TEXT_OPEN.length();
        int end = fixture.indexOf(TEXT_CLOSE);
        return fixture.substring(0, start) + narrative + fixture.substring(end);
    }

    /** The fixture with namespace declarations added to the root until it has {@code total} attributes. */
    private String withRootAttributes(int total) {
        StringBuilder declarations = new StringBuilder();
        // The root already declares the default namespace and cdsd; both count.
        for (int i = 0; i < total - 2; i++) {
            declarations.append(" xmlns:p").append(i).append("=\"urn:synthetic:").append(i).append('"');
        }
        return fixture.replaceFirst(ROOT, ROOT + declarations);
    }

    private String withRootPrefixOfLength(int length) {
        return fixture.replaceFirst(ROOT, ROOT + " xmlns:" + "p".repeat(length) + "=\"urn:synthetic\"");
    }

    private String store(String name, String report) throws Exception {
        Files.writeString(documentDir.resolve(name), report, StandardCharsets.UTF_8);
        return name;
    }

    private static void unmarshal(String report) throws Exception {
        HRMReportParser.unmarshal(new ByteArrayInputStream(report.getBytes(StandardCharsets.UTF_8)));
    }

    @ParameterizedTest(name = "{0} references")
    @ValueSource(ints = {100_000, 100_001, 1_000_000})
    @DisplayName("should read a narrative of escaped text at and far above the JDK 25 default, keeping every character")
    void shouldReadEscapedNarrative_atAndAboveJdkDefault(int count) throws Exception {
        String file = store("escaped.xml", withNarrative(escapedNarrative(count)));
        List<Throwable> errors = new ArrayList<>();

        HRMReport report = HRMReportParser.parseReport(null, file, errors);

        assertThat(errors).isEmpty();
        assertThat(report).isNotNull();
        String text = report.getFirstReportTextContent();
        assertThat(text.replace("\n", "")).hasSize(count);
        assertThat(text).startsWith("&<>\"'&");
        assertThat(report.getFirstReportClass()).isEqualTo("Diagnostic Imaging Report");
    }

    @Test
    @DisplayName("should accept 200 attributes on the root and refuse 201, naming jdk.xml.elementAttributeLimit")
    void shouldRefuseReport_whenRootHasMoreThan200Attributes() throws Exception {
        assertThatCode(() -> unmarshal(withRootAttributes(InboundXmlLimits.MAX_ATTRIBUTES_PER_ELEMENT)))
                .doesNotThrowAnyException();

        assertRefusedAndLogged(withRootAttributes(InboundXmlLimits.MAX_ATTRIBUTES_PER_ELEMENT + 1),
                InboundXmlLimits.ATTRIBUTES_PER_ELEMENT);
    }

    @Test
    @DisplayName("should accept a 1,000-character name and refuse 1,001, naming jdk.xml.maxXMLNameLimit")
    void shouldRefuseReport_whenNameIsLongerThan1000Characters() throws Exception {
        assertThatCode(() -> unmarshal(withRootPrefixOfLength(InboundXmlLimits.MAX_XML_NAME_LENGTH)))
                .doesNotThrowAnyException();

        assertRefusedAndLogged(withRootPrefixOfLength(InboundXmlLimits.MAX_XML_NAME_LENGTH + 1),
                InboundXmlLimits.XML_NAME_LENGTH);
    }

    @Test
    @DisplayName("should refuse nesting past depth 100 before the schema sees it, naming jdk.xml.maxElementDepth")
    void shouldRefuseReport_whenNestedDeeperThan100() throws Exception {
        String deep = withNarrative("<nested>".repeat(InboundXmlLimits.MAX_ELEMENT_DEPTH)
                + PATIENT_NAME + "</nested>".repeat(InboundXmlLimits.MAX_ELEMENT_DEPTH));

        assertRefusedAndLogged(deep, InboundXmlLimits.ELEMENT_DEPTH);
    }

    @Test
    @DisplayName("should log a schema failure as such, without the value the schema refused or a limit name")
    void shouldLogSchemaFailure_withoutReportText() throws Exception {
        String invalid = fixture.replace("<Class>Diagnostic Imaging Report</Class>", "<Class>" + PATIENT_NAME + "</Class>");
        String file = store("invalid.xml", invalid);
        List<Throwable> errors = new ArrayList<>();

        try (LogCapture log = LogCapture.forLogger(HRMReportParser.class)) {
            assertThat(HRMReportParser.parseReport(null, file, errors)).isNull();

            assertThat(errors).hasSize(1);
            assertThat(InboundXmlLimits.exceededLimit(errors.get(0))).isEmpty();
            assertThat(log.messages()).anySatisfy(message ->
                    assertThat(message).contains("does not validate against the HRM 1.1.2 schema"));
            assertThat(log.messages()).noneSatisfy(message -> assertThat(message).contains(PATIENT_NAME));
            assertThat(log.messages()).noneSatisfy(message -> assertThat(message).contains("jdk.xml."));
        }
    }

    @Test
    @DisplayName("should still refuse a DOCTYPE in a stored report")
    void shouldRefuseReport_withDocumentType() throws Exception {
        String withDoctype = fixture.replaceFirst("<OmdCds", "<!DOCTYPE OmdCds [<!ENTITY n \"" + PATIENT_NAME + "\">]><OmdCds")
                .replace("SEED-HRM-ATTACHMENT-MARKER", "&n;");
        String file = store("doctype.xml", withDoctype);
        List<Throwable> errors = new ArrayList<>();

        try (LogCapture log = LogCapture.forLogger(HRMReportParser.class)) {
            assertThat(HRMReportParser.parseReport(null, file, errors)).isNull();

            assertThat(errors).hasSize(1);
            assertThat(log.messages()).noneSatisfy(message -> assertThat(message).contains(PATIENT_NAME));
        }
    }

    private void assertRefusedAndLogged(String report, String limit) throws Exception {
        String file = store("refused.xml", report);
        List<Throwable> errors = new ArrayList<>();

        try (LogCapture log = LogCapture.forLogger(HRMReportParser.class)) {
            HRMReport parsed = HRMReportParser.parseReport(null, file, errors);

            assertThat(parsed).as("a refused report is not returned in part").isNull();
            assertThat(errors).hasSize(1);
            assertThat(InboundXmlLimits.exceededLimit(errors.get(0))).contains(limit);
            assertThat(log.messages()).anySatisfy(message ->
                    assertThat(message).contains("HRM report refused: it exceeds " + InboundXmlLimits.describe(limit)));
            assertThat(log.messages()).noneSatisfy(message -> assertThat(message).contains(PATIENT_NAME));
            assertThat(log.messages()).noneSatisfy(message -> assertThat(message).contains(file));
        }
    }
}
