/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.lab.ca.all.upload.handlers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedStatic;
import org.xml.sax.SAXParseException;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.ca.all.upload.RouteReportResults;
import io.github.carlos_emr.carlos.lab.ca.all.util.Utilities;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.InboundXmlLimits;

/**
 * Lab upload files that wrap HL7 v2 messages in XML, at and past the XML parser limits (#6494).
 *
 * <p>A batch whose messages are escaped text rather than CDATA has an {@code &amp;}, {@code &lt;}
 * or {@code &gt;} for every {@code &}, {@code <} and {@code >} in the results, and JDK 25 refused
 * a file with more than 100,000 of them. These files carry more than that and are read whole,
 * every message routed with its text intact. A file past a limit is refused whole: no message is
 * routed, the log names the limit and nothing from the file, and {@code DefaultHandler} no longer
 * falls back to reading the refused XML as pipe-delimited text. All messages are synthetic.
 */
@Tag("unit")
@Tag("lab")
@Tag("security")
@Isolated("Initializes legacy upload dependency caches")
@DisplayName("Lab upload XML limits")
class LabUploadXmlLimitsUnitTest extends CarlosUnitTestBase {

    private static final String PATIENT = "SYNTHETIC^PATIENT";
    private static final int FILE_ID = 64;

    @TempDir
    Path documentDir;

    private MockedStatic<CarlosProperties> propertiesMock;
    private MockedStatic<MessageUploader> uploader;

    @BeforeEach
    void setUp() {
        for (var field : MessageUploader.class.getDeclaredFields()) {
            if (java.lang.reflect.Modifier.isStatic(field.getModifiers())
                    && !java.lang.reflect.Modifier.isFinal(field.getModifiers())
                    && (field.getName().endsWith("Dao") || field.getName().endsWith("Manager"))) {
                createAndRegisterMock(field.getType());
            }
        }
        propertiesMock = mockStatic(CarlosProperties.class);
        CarlosProperties properties = mock(CarlosProperties.class);
        propertiesMock.when(CarlosProperties::getInstance).thenReturn(properties);
        when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documentDir.toString());
        when(properties.getDocumentDirectory()).thenReturn(documentDir.toString());
        uploader = mockStatic(MessageUploader.class);
        uploader.when(() -> MessageUploader.routeReport(any(), any(), anyString(), anyString(), anyInt())).thenReturn("success");
        uploader.when(() -> MessageUploader.routeReport(any(), any(), anyString(), anyString(), anyInt(), any()))
                .thenReturn("success");
    }

    @AfterEach
    void tearDown() {
        uploader.close();
        propertiesMock.close();
    }

    /** One synthetic result whose text has {@code references} characters that XML must escape. */
    static String labMessage(int index, int references) {
        return "MSH|^~\\&|LAB|FACILITY|CARLOS|CLINIC|20260101120000||ORU^R01|MSG" + index + "|P|2.3\n"
                + "PID|1||FAKE-" + index + "^^^TEST^MR||" + PATIENT + "||19800101|M\n"
                + "OBR|1|ORD" + index + "|FIL" + index + "|CBC^Complete blood count\n"
                + "OBX|1|TX|NOTE^Note||" + "<>".repeat(references / 2) + "||||||F\n";
    }

    static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /** The PathNet / PATHL7 / Excelleris batch layout: one root, one element per message, no white space. */
    static String batch(List<String> messages) {
        StringBuilder xml = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
                .append("<HL7Messages MessageFormat=\"ORUR01\" MessageCount=\"").append(messages.size())
                .append("\" Version=\"2.3\">");
        for (String message : messages) {
            xml.append("<Message>").append(escape(message)).append("</Message>");
        }
        return xml.append("</HL7Messages>").toString();
    }

    /** Messages that together carry more than the JDK 25 default of 100,000 references. */
    static List<String> messagesAboveJdkDefault() {
        List<String> messages = new ArrayList<>();
        for (int i = 1; i <= 11; i++) {
            messages.add(labMessage(i, 10_000));
        }
        return messages;
    }

    /** A batch whose one message nests past depth 100, with patient text at the bottom. */
    static String batchNestedPastLimit() {
        return "<HL7Messages MessageCount=\"1\"><Message>" + "<n>".repeat(InboundXmlLimits.MAX_ELEMENT_DEPTH)
                + escape(labMessage(1, 2)) + "</n>".repeat(InboundXmlLimits.MAX_ELEMENT_DEPTH) + "</Message></HL7Messages>";
    }

    private String store(String xml) throws Exception {
        Path file = documentDir.resolve("lab-upload.xml");
        Files.writeString(file, xml, StandardCharsets.UTF_8);
        return file.toString();
    }

    @FunctionalInterface
    interface FileHandler {
        String parse(String fileName) throws Exception;
    }

    static Stream<Arguments> batchHandlers() {
        return Stream.of(
                Arguments.of("PATHL7", (Supplier<FileHandler>) () -> file -> new PATHL7Handler().parse(null, "", file, FILE_ID, ""),
                        PATHL7Handler.class, "PATHL7 lab file refused"),
                Arguments.of("ExcellerisON", (Supplier<FileHandler>) () -> file -> new ExcellerisOntarioHandler().parse(null, "", file, FILE_ID, ""),
                        ExcellerisOntarioHandler.class, "Excelleris ON lab file refused"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("batchHandlers")
    @DisplayName("should route every message of a batch past 100,000 escaped characters, with its text intact")
    void shouldRouteEveryMessage_whenBatchIsAboveJdkDefault(String type, Supplier<FileHandler> handler, Class<?> logger,
            String refusal) throws Exception {
        List<String> messages = messagesAboveJdkDefault();
        List<String> routed = new ArrayList<>();
        uploader.when(() -> MessageUploader.routeReport(isNull(), eq(""), eq(type), anyString(), eq(FILE_ID), any(RouteReportResults.class)))
                .thenAnswer(call -> {
                    routed.add(call.getArgument(3));
                    return "success";
                });

        assertThat(handler.get().parse(store(batch(messages)))).isEqualTo("success");

        assertThat(routed).containsExactlyElementsOf(messages);
        uploader.verify(() -> MessageUploader.clean(anyInt()), never());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("batchHandlers")
    @DisplayName("should refuse a batch nested past depth 100 whole, naming the limit and nothing from the file")
    void shouldRefuseBatch_whenNestedPastLimit(String type, Supplier<FileHandler> handler, Class<?> logger,
            String refusal) throws Exception {
        String file = store(batchNestedPastLimit());

        try (LogCapture log = LogCapture.forLogger(logger)) {
            assertThat(handler.get().parse(file)).isNull();

            assertThat(log.messages()).contains(refusal + ": it exceeds "
                    + InboundXmlLimits.describe(InboundXmlLimits.ELEMENT_DEPTH));
            assertThat(log.messages()).noneSatisfy(line -> assertThat(line).contains("SYNTHETIC"));
        }
        uploader.verify(() -> MessageUploader.routeReport(any(), any(), anyString(), anyString(), anyInt(), any()), never());
    }

    @Test
    @DisplayName("DefaultHandler should route every message of a batch past 100,000 escaped characters as XML")
    void shouldRouteEveryMessageAsXml_whenDefaultHandlerBatchIsAboveJdkDefault() throws Exception {
        List<String> messages = messagesAboveJdkDefault();
        List<String> routed = new ArrayList<>();
        uploader.when(() -> MessageUploader.routeReport(isNull(), eq(""), isNull(), anyString(), eq(FILE_ID)))
                .thenAnswer(call -> {
                    routed.add(call.getArgument(3));
                    return "success";
                });

        try (MockedStatic<Utilities> text = mockStatic(Utilities.class)) {
            assertThat(new DefaultHandler().parse(null, "", store(batch(messages)), FILE_ID, "")).isEqualTo("success");

            // Read as XML: the pipe-delimited fallback is not reached.
            text.verify(() -> Utilities.separateMessages(anyString()), never());
        }
        assertThat(routed).containsExactlyElementsOf(messages);
    }

    @Test
    @DisplayName("DefaultHandler should refuse a batch past a limit whole, without reading it again as pipe-delimited text")
    void shouldRefuseBatchWhole_whenDefaultHandlerFileIsPastLimit() throws Exception {
        String file = store(batchNestedPastLimit());

        try (MockedStatic<Utilities> text = mockStatic(Utilities.class);
                LogCapture log = LogCapture.forLogger(DefaultHandler.class)) {
            assertThat(new DefaultHandler().parse(null, "", file, FILE_ID, "")).isNull();

            text.verify(() -> Utilities.separateMessages(anyString()), never());
            assertThat(log.messages()).anySatisfy(line -> assertThat(line).startsWith(
                    "Lab file refused: it exceeds " + InboundXmlLimits.describe(InboundXmlLimits.ELEMENT_DEPTH)));
            assertThat(log.messages()).noneSatisfy(line -> assertThat(line).contains("SYNTHETIC"));
        }
        uploader.verify(() -> MessageUploader.clean(FILE_ID));
        uploader.verify(() -> MessageUploader.routeReport(any(), any(), any(), anyString(), anyInt()), never());
    }

    @Test
    @DisplayName("DefaultHandler should still read a pipe-delimited file as text")
    void shouldReadPipeDelimitedFile_withDefaultHandler() throws Exception {
        String message = labMessage(1, 2);
        String file = store(message);

        try (MockedStatic<Utilities> text = mockStatic(Utilities.class)) {
            text.when(() -> Utilities.separateMessages(file)).thenReturn(new ArrayList<>(List.of(message)));

            assertThat(new DefaultHandler().parse(null, "", file, FILE_ID, "")).isEqualTo("success");
        }
        uploader.verify(() -> MessageUploader.routeReport(isNull(), eq(""), eq(""), eq(message), eq(FILE_ID)));
        uploader.verify(() -> MessageUploader.clean(anyInt()), never());
    }

    @Test
    @DisplayName("IHAHandler should refuse a file past a limit, naming the limit, without routing any message")
    void shouldRefuseFile_whenIhaFileIsPastLimit() throws Exception {
        String file = store(batchNestedPastLimit());

        try (LogCapture log = LogCapture.forLogger(IHAHandler.class)) {
            assertThat(new IHAHandler().parse(null, "", file, FILE_ID, "")).isNull();

            assertThat(log.messages()).contains("IHA lab file refused: it exceeds "
                    + InboundXmlLimits.describe(InboundXmlLimits.ELEMENT_DEPTH));
            assertThat(log.messages()).noneSatisfy(line -> assertThat(line).contains("SYNTHETIC"));
        }
        uploader.verify(() -> MessageUploader.routeReport(any(), any(), anyString(), anyString(), anyInt()), never());
    }

    @Test
    @DisplayName("MEDITECHHandler should read an XML batch past 100,000 escaped characters, where it used to read none")
    void shouldReadMeditechXml_whenAboveJdkDefault() throws Exception {
        // MEDITECH files have no XML declaration: the handler tells XML from text by the outer element.
        List<String> messages = List.of(labMessage(1, 50_002), labMessage(2, 50_002));
        StringBuilder xml = new StringBuilder("<Messages>");
        messages.forEach(message -> xml.append("<Message>").append(escape(message)).append("</Message>"));
        xml.append("</Messages>");

        List<String> parsed = new MEDITECHHandler().parse(new ByteArrayInputStream(xml.toString().getBytes(StandardCharsets.UTF_8)));

        assertThat(parsed).containsExactlyElementsOf(messages);
    }

    @Test
    @DisplayName("MEDITECHHandler should refuse an XML batch past a limit with the limit in the failure")
    void shouldRefuseMeditechXml_whenPastLimit() {
        String xml = batchNestedPastLimit();

        assertThatThrownBy(() -> new MEDITECHHandler().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))))
                .isInstanceOf(SAXParseException.class)
                .satisfies(e -> assertThat(InboundXmlLimits.exceededLimit(e)).contains(InboundXmlLimits.ELEMENT_DEPTH));
    }

    @Test
    @DisplayName("IHAPOIHandler should read a namespaced batch past 100,000 escaped characters, keyed by message id")
    void shouldReadIhapoiXml_whenAboveJdkDefault() throws Exception {
        List<String> messages = messagesAboveJdkDefault();
        StringBuilder xml = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?><Upload xmlns=\"urn:synthetic:ihapoi\"><Messages>");
        for (int i = 0; i < messages.size(); i++) {
            xml.append("<Message msgId=\"").append(i).append("\">").append(escape(messages.get(i))).append("</Message>");
        }
        xml.append("</Messages></Upload>");

        Map<String, String> parsed = new IHAPOIHandler().parse(new ByteArrayInputStream(xml.toString().getBytes(StandardCharsets.UTF_8)));

        assertThat(parsed).hasSize(messages.size());
        for (int i = 0; i < messages.size(); i++) {
            assertThat(parsed.get(String.valueOf(i))).isEqualTo(messages.get(i));
        }
    }

    @Test
    @DisplayName("IHAPOIHandler should refuse an upload past a limit, naming it, and clean up without routing")
    void shouldRefuseIhapoiUpload_whenPastLimit() throws Exception {
        String file = store(batchNestedPastLimit());

        try (LogCapture log = LogCapture.forLogger(IHAPOIHandler.class)) {
            assertThat(new IHAPOIHandler().parse(null, "", file, FILE_ID, "")).startsWith("fail:");

            assertThat(log.messages()).contains("IHAPOI lab file refused: it exceeds "
                    + InboundXmlLimits.describe(InboundXmlLimits.ELEMENT_DEPTH));
            assertThat(log.messages()).noneSatisfy(line -> assertThat(line).contains("SYNTHETIC"));
        }
        uploader.verify(() -> MessageUploader.clean(FILE_ID));
        uploader.verify(() -> MessageUploader.routeReport(any(), any(), anyString(), anyString(), anyInt()), never());
    }
}
