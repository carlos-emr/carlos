/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.lab.ca.all.parsers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.XmlUtils;

@Tag("unit")
@Tag("lab")
class FactoryUnitTest extends CarlosUnitTestBase {
    private Hl7TextMessageDao dao;

    @BeforeEach
    void setUpDao() {
        dao = createAndRegisterMock(Hl7TextMessageDao.class);
    }

    @Test
    void shouldReturnNoHandlerWithoutParserErrors_whenMessageIsMissing() {
        try (LogCapture log = LogCapture.forLogger(Factory.class)) {
            assertThat(Factory.getHandler("42")).isNull();
            assertThat(log.messages()).anyMatch(message -> message.contains("HL7 message was not found"));
            assertThat(log.events()).allMatch(event -> event.getThrown() == null);
            assertThat(log.messages()).noneMatch(message -> message.contains("Could not create message handler"));
        }
    }

    @Test
    void shouldReturnNoHandlerWithoutThrowing_whenMessageObjectIsNull() {
        try (LogCapture log = LogCapture.forLogger(Factory.class)) {
            assertThat(Factory.getHandler((Hl7TextMessage) null)).isNull();
            assertThat(log.events()).allMatch(event -> event.getThrown() == null);
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    void shouldReturnNoHandlerWithoutParserErrors_whenStoredBodyIsMissing(String body) {
        Hl7TextMessage message = new Hl7TextMessage();
        message.setType("PATHL7");
        message.setBase64EncodedeMessage(body);
        when(dao.find(42)).thenReturn(message);
        try (LogCapture log = LogCapture.forLogger(Factory.class)) {
            assertThat(Factory.getHandler("42")).isNull();
            assertThat(Factory.getHandler(message)).isNull();
            assertThat(log.events()).allMatch(event -> event.getThrown() == null);
            assertThat(log.messages()).noneMatch(text -> text.contains("Could not create message handler"));
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = " \r\n\t")
    void shouldReturnNoHandlerWithoutParserErrors_whenRawBodyIsMissing(String body) {
        try (LogCapture log = LogCapture.forLogger(Factory.class)) {
            assertThat(Factory.getHandler("PATHL7", body)).isNull();
            assertThat(log.events()).allMatch(event -> event.getThrown() == null);
        }
    }

    @Test
    void shouldNotParseAnEmptyFallback_whenLookupFails() {
        when(dao.find(42)).thenThrow(new IllegalStateException("Synthetic database failure"));
        try (LogCapture log = LogCapture.forLogger(Factory.class)) {
            assertThat(Factory.getHandler("42")).isNull();
            assertThat(log.events()).hasSize(1);
            assertThat(log.events().getFirst().getThrown()).isInstanceOf(IllegalStateException.class);
        }
    }

    @Test
    void shouldReturnNoBodyWithoutNullPointer_whenMessageIsMissing() {
        try (LogCapture log = LogCapture.forLogger(Factory.class)) {
            assertThat(Factory.getHL7Body("42")).isNull();
            assertThat(log.events()).allMatch(event -> event.getThrown() == null);
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "UNREGISTERED-SYNTHETIC-TYPE")
    void shouldKeepGenericFallback_whenMessageHasNoRegisteredType(String type) {
        MessageHandler handler = Factory.getHandler(type, PathL7EmbeddedDocumentMessage.message());
        assertThat(handler).isInstanceOf(DefaultGenericHandler.class);
        assertThat(handler.getOBRCount()).isPositive();
    }

    @Test
    void shouldDecodeStoredSyntheticMessage_whenRecordExists() {
        Hl7TextMessage message = new Hl7TextMessage();
        message.setType("PATHL7");
        message.setBase64EncodedeMessage(Base64.getEncoder().encodeToString(
                PathL7EmbeddedDocumentMessage.message().getBytes(StandardCharsets.UTF_8)));
        when(dao.find(42)).thenReturn(message);
        assertThat(Factory.getHandler("42")).isInstanceOf(PATHL7Handler.class);
        assertThat(Factory.getHandler(message).getOBRCount()).isEqualTo(2);
    }

    private static final Path MESSAGE_CONFIG =
            Path.of("src/main/resources/io/github/carlos_emr/carlos/lab/ca/all/parsers/message_config.xml");

    private static List<Element> configuredHandlers() throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newDefaultInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        Document document;
        try (InputStream in = Files.newInputStream(MESSAGE_CONFIG)) {
            document = factory.newDocumentBuilder().parse(in);
        }
        NodeList nodes = document.getElementsByTagName("handler");
        List<Element> handlers = new ArrayList<>();
        for (int i = 0; i < nodes.getLength(); i++) {
            handlers.add((Element) nodes.item(i));
        }
        return handlers;
    }

    /**
     * #5479 (#6336 gap test): the PDFDOC and FHIR_COMMUNICATION_REQUEST entries named parser classes that no
     * longer exist. Every remaining display handler must resolve to a class on the classpath, and those that
     * serve the display factory must implement this package's {@link MessageHandler}.
     */
    @Test
    void shouldResolveEveryConfiguredHandler_toAClassOnTheClasspath() throws Exception {
        // PHS names the upload-side PhsStarHandler, which implements upload.handlers.MessageHandler instead;
        // Factory catches the resulting ClassCastException and falls back to DefaultGenericHandler.
        Set<String> uploadInterfaceTypes = Set.of("PHS");
        List<Element> handlers = configuredHandlers();
        assertThat(handlers).isNotEmpty();
        Set<String> names = new HashSet<>();
        for (Element handler : handlers) {
            String name = handler.getAttribute("name");
            String className = handler.getAttribute("className");
            if (className.indexOf('.') == -1) {
                className = "io.github.carlos_emr.carlos.lab.ca.all.parsers." + className;
            }
            names.add(name);
            Class<?> type = Class.forName(className, false, Factory.class.getClassLoader());
            if (!uploadInterfaceTypes.contains(name)) {
                assertThat(MessageHandler.class).as(name).isAssignableFrom(type);
                assertThat(type.getConstructor()).as(name).isNotNull();
            }
            assertThat(className).as(name).doesNotStartWith("io.github.carlos_emr.carlos.lab.ca.all.upload.");
        }
        assertThat(names).doesNotContain("PDFDOC", "FHIR_COMMUNICATION_REQUEST").contains("PATHL7");
    }

    @ParameterizedTest
    @ValueSource(strings = {"PDFDOC", "FHIR_COMMUNICATION_REQUEST"})
    void shouldUseDefaultGenericHandler_forTypesWithoutDisplayParser(String type) {
        try (LogCapture log = LogCapture.forLogger(Factory.class)) {
            MessageHandler handler = Factory.getHandler(type, PathL7EmbeddedDocumentMessage.message());
            assertThat(handler).isInstanceOf(DefaultGenericHandler.class);
            assertThat(log.messages()).anyMatch(message -> message.contains("No message handler specified for type: " + type));
            assertThat(log.messages()).noneMatch(message -> message.contains("Could not find message handler"));
        }
    }

    @Test
    void shouldKeepPathl7Resolving_toItsDisplayHandler() {
        assertThat(Factory.getHandler("PATHL7", PathL7EmbeddedDocumentMessage.message()))
                .isInstanceOf(PATHL7Handler.class);
    }

    @Test
    void shouldParseOnlySuccessfulBundledMappings_whenContentChangesOrLoadFails() throws Exception {
        String xml = "<handlers><handler name='First' className='a.B'/><handler name='FIRST' className='c.D'/>"
                + "<handler name=' First ' className='c.E'/></handlers>";
        var builder = spy(XmlUtils.createSecureXmlTreeParser());
        try (var parser = mockStatic(XmlUtils.class, CALLS_REAL_METHODS)) {
            parser.when(XmlUtils::createSecureXmlTreeParser).thenReturn(builder);
            Factory.BundledMappings mappings = new Factory.BundledMappings();
            for (int i = 0; i < 50; i++) {
                assertThat(mappings.resolve(xmlStream(xml), "first")).isEqualTo("c.D");
            }
            assertThat(mappings.resolve(xmlStream(xml), " First ")).isEqualTo("c.E");
            verify(builder).parse(any(InputStream.class));
            assertThatThrownBy(() -> mappings.resolve(xmlStream("<broken>"), "First")).isInstanceOf(org.xml.sax.SAXException.class);
            assertThatThrownBy(() -> mappings.resolve(xmlStream("<broken>"), "First")).isInstanceOf(org.xml.sax.SAXException.class);
            assertThat(mappings.resolve(xmlStream(xml.replace("c.D", "c.Z")), "First")).isEqualTo("c.Z");
            verify(builder, times(4)).parse(any(InputStream.class));
        }
    }

    private static ByteArrayInputStream xmlStream(String xml) {
        return new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void shouldResolveTheBundledConfiguration_whenTheResourceIsAFile(@TempDir Path directory) throws Exception {
        Path root = Files.createDirectory(directory.resolve("test deployment"));
        String name = "io/github/carlos_emr/carlos/lab/ca/all/parsers/message_config.xml";
        Path mapping = root.resolve(name);
        try (URLClassLoader loader = new URLClassLoader(new URL[]{root.toUri().toURL()}, null)) {
            assertThat(Factory.bundledPath(loader)).isNull();
            Files.createDirectories(mapping.getParent());
            Files.writeString(mapping, "<handlers/>");
            assertThat(Factory.bundledPath(loader)).isEqualTo(mapping);
        }
        URL remote = URI.create("https://example.invalid/config.xml").toURL();
        ClassLoader nonFileLoader = new ClassLoader(null) {
            @Override
            public URL getResource(String requestedName) {
                assertThat(requestedName).isEqualTo(name);
                return remote;
            }
        };
        assertThat(Factory.bundledPath(nonFileLoader)).isNull();
    }

    @Test
    void shouldLogOnlyTheHandlerType_whenInitializingAClinicalMessage() {
        String body = PathL7EmbeddedDocumentMessage.message().replace("PLAYWRIGHT^EXPORTLAB", "SYNTHETIC^LOGMARKER");
        try (LogCapture log = LogCapture.forLogger(Factory.class)) {
            assertThat(Factory.getHandler("PATHL7", body)).isInstanceOf(PATHL7Handler.class);
            assertThat(log.messages()).anyMatch(message -> message.contains("PATHL7Handler") && message.contains("created"));
            assertThat(log.messages()).noneMatch(message -> message.contains("SYNTHETIC^LOGMARKER")
                    || message.contains("PID|") || message.contains("OBX|"));
        }
    }

    @Test
    void shouldPreserveUnicodeCaseComparison_forCachedAndLiveMappings() throws Exception {
        Factory.BundledMappings mappings = new Factory.BundledMappings();
        String handlers = "<handler name='Σ' className='a.Sigma'/><handler name='é' className='a.Accent'/>";
        for (String padding : List.of("", "x".repeat(70_000))) {
            String xml = "<handlers><!--" + padding + "-->" + handlers + "</handlers>";
            assertThat(mappings.resolve(xmlStream(xml), "ς")).isEqualTo("a.Sigma");
            assertThat(mappings.resolve(xmlStream(xml), "e\u0301")).isNull();
        }
    }

    @Test
    void shouldReadLargeLocalMappingsInFull_withoutRetainingThem() throws Exception {
        String xml = "<handlers><!--" + "x".repeat(70_000) + "--><handler name='X' className='a.B'/></handlers>";
        var builder = spy(XmlUtils.createSecureXmlTreeParser());
        try (var parser = mockStatic(XmlUtils.class, CALLS_REAL_METHODS)) {
            parser.when(XmlUtils::createSecureXmlTreeParser).thenReturn(builder);
            Factory.BundledMappings mappings = new Factory.BundledMappings();
            assertThat(mappings.resolve(xmlStream(xml), "X")).isEqualTo("a.B");
            assertThat(mappings.resolve(xmlStream(xml), "X")).isEqualTo("a.B");
            verify(builder, times(2)).parse(any(InputStream.class));
        }
    }

    @Test
    void shouldInitializeFiftyDistinctHandlers_whenBundledMappingIsReused() throws Exception {
        Set<MessageHandler> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        var builder = spy(XmlUtils.createSecureXmlTreeParser());
        try (var parser = mockStatic(XmlUtils.class, CALLS_REAL_METHODS)) {
            parser.when(XmlUtils::createSecureXmlTreeParser).thenReturn(builder);
            Factory.BundledMappings cold = new Factory.BundledMappings();
            for (int i = 0; i < 50; i++) {
                MessageHandler handler = Factory.getHandler("  pAtHl7  ", PathL7EmbeddedDocumentMessage.message(), cold);
                assertThat(handler).isInstanceOf(PATHL7Handler.class);
                assertThat(handler.getOBXResult(0, 0)).isEqualTo("5.2");
                assertThat(seen.add(handler)).isTrue();
            }
            verify(builder).parse(any(InputStream.class));
        }
    }

    @Test
    void shouldUseTheBundledParserOrGenericFallback_whenResolvingNonDynacareServiceDates() {
        var message = new Hl7TextMessage();
        message.setBase64EncodedeMessage(Base64.getEncoder().encodeToString(
                PathL7EmbeddedDocumentMessage.message().getBytes(StandardCharsets.UTF_8)));
        var properties = mock(CarlosProperties.class);
        try (var settings = mockStatic(CarlosProperties.class, CALLS_REAL_METHODS)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            var snapshot = Factory.bundledSnapshot();
            assertThat(snapshot).isNotNull();
            message.setType(null);
            assertThat(snapshot.serviceDate(message)).as("generic handler").isEmpty();
            message.setType("PATHL7");
            assertThat(snapshot.serviceDate(message)).isEqualTo("2026-09-01 10:00:00");
            message.setBase64EncodedeMessage(null);
            assertThat(snapshot.serviceDate(message)).as("no handler without a body").isNull();
        }
    }

    @Test
    void shouldRespectTheConfiguredServiceDate_whenGdmlMapsToAnotherHandler(@TempDir Path directory) throws Exception {
        var message = new Hl7TextMessage();
        message.setType("GDML");
        message.setBase64EncodedeMessage(Base64.getEncoder().encodeToString(
                PathL7EmbeddedDocumentMessage.message().getBytes(StandardCharsets.UTF_8)));
        Path file = Files.writeString(directory.resolve("handlers.xml"),
                "<handlers><handler name='GDML' className='DefaultGenericHandler'/></handlers>");
        var properties = mock(CarlosProperties.class);
        try (var settings = mockStatic(CarlosProperties.class, CALLS_REAL_METHODS);
             var factory = mockStatic(Factory.class, CALLS_REAL_METHODS)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            factory.when(() -> Factory.bundledPath(Factory.class.getClassLoader())).thenReturn(file);
            var snapshot = Factory.bundledSnapshot();
            assertThat(snapshot).isNotNull();
            assertThat(snapshot.serviceDate(message)).as("generic handler ignores OBR-7").isEmpty();
        }
    }

    @Test
    void shouldUseOneMappingPerPageAndBypassUnavailableOrLiveConfiguration(@TempDir Path directory) throws Exception {
        var message = new Hl7TextMessage();
        message.setType("CUSTOM");
        message.setBase64EncodedeMessage(Base64.getEncoder().encodeToString(
                PathL7EmbeddedDocumentMessage.message().getBytes(StandardCharsets.UTF_8)));
        when(dao.find(42)).thenReturn(message);
        Path file = directory.resolve("handlers.xml");
        var properties = mock(CarlosProperties.class);
        try (var settings = mockStatic(CarlosProperties.class, CALLS_REAL_METHODS);
             var factory = mockStatic(Factory.class, CALLS_REAL_METHODS)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            factory.when(() -> Factory.bundledPath(Factory.class.getClassLoader())).thenReturn(file);
            assertThat(Factory.bundledSnapshot()).isNull();
            String xml = "<handlers><handler name='CUSTOM' className='PATHL7Handler'/></handlers>";
            Files.writeString(file, xml);
            var first = Factory.bundledSnapshot();
            assertThat(first).isNotNull().isSameAs(Factory.bundledSnapshot());
            Files.writeString(file, xml.replace("PATHL7Handler", "DefaultGenericHandler"));
            var next = Factory.bundledSnapshot();
            assertThat(next).isNotNull().isNotSameAs(first);
            assertThat(first.getHandler("42")).isInstanceOf(PATHL7Handler.class);
            assertThat(next.getHandler("42")).isInstanceOf(DefaultGenericHandler.class);
            Files.writeString(file, "<broken>");
            assertThat(Factory.bundledSnapshot()).isNull();
            Files.writeString(file, xml);
            when(properties.getProperty("LAB_TYPES")).thenReturn(file.toString());
            assertThat(Factory.bundledSnapshot()).isNull();
            assertThat(Factory.getHandler(message)).isInstanceOf(PATHL7Handler.class);
            assertThat(first.getHandler(message)).isInstanceOf(PATHL7Handler.class);
            assertThat(next.getHandler(message)).isExactlyInstanceOf(DefaultGenericHandler.class);
            assertThat(next.getHandler("42")).isExactlyInstanceOf(DefaultGenericHandler.class);
        }
    }

    @Test
    void shouldUseTheCurrentOverride_whenItIsAddedEditedBrokenAndRemoved(@TempDir Path directory) throws Exception {
        String body = PathL7EmbeddedDocumentMessage.message();
        Path override = directory.resolve("handlers.xml");
        CarlosProperties properties = mock(CarlosProperties.class);
        try (var settings = mockStatic(CarlosProperties.class, CALLS_REAL_METHODS)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(Factory.bundledSnapshot()).isNotNull();
            assertThat(Factory.getHandler("PATHL7", body)).isInstanceOf(PATHL7Handler.class);
            when(properties.getProperty("LAB_TYPES")).thenReturn(override.toString());
            assertThat(Factory.bundledSnapshot()).isNull();
            String xml = "<handlers><handler name='CUSTOM' className='PATHL7Handler'/></handlers>";
            Files.writeString(override, xml);
            assertThat(Factory.getHandler(" custom ", body)).isInstanceOf(PATHL7Handler.class);
            assertThat(Factory.getHandler("PATHL7", body)).isInstanceOf(DefaultGenericHandler.class);
            Files.writeString(override, xml.replace("PATHL7Handler", "MissingHandler"));
            assertThat(Factory.getHandler("CUSTOM", body)).isInstanceOf(DefaultGenericHandler.class);
            Files.writeString(override, xml.replace("PATHL7Handler", FailingHandler.class.getName()));
            assertThat(Factory.getHandler("CUSTOM", body)).isExactlyInstanceOf(DefaultGenericHandler.class);
            assertThat(Factory.getHandler(null, body)).isExactlyInstanceOf(DefaultGenericHandler.class);
            Files.writeString(override, "<broken>");
            assertThat(Factory.getHandler("PATHL7", body)).isNull();
            Files.writeString(override, xml);
            assertThat(Factory.getHandler("CUSTOM", body)).isInstanceOf(PATHL7Handler.class);
            Files.delete(override);
            assertThat(Factory.getHandler("PATHL7", body)).isInstanceOf(PATHL7Handler.class);
        }
    }

    @Test
    void shouldExplainEveryOntarioRefusal_whenAnOverrideNamesAnotherParser(@TempDir Path directory) throws Exception {
        String body = PathL7EmbeddedDocumentMessage.message();
        Path override = directory.resolve("handlers.xml");
        Files.writeString(override, "<handlers><handler name='ExcellerisON' className='PATHL7Handler'/></handlers>");
        CarlosProperties properties = mock(CarlosProperties.class);
        try (var settings = mockStatic(CarlosProperties.class, CALLS_REAL_METHODS);
             LogCapture log = LogCapture.forLogger(Factory.class)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            when(properties.getProperty("LAB_TYPES")).thenReturn(override.toString());

            // Only the Ontario parser may read these reports, so none is returned; the reason is
            // logged rather than every Ontario report failing without a word.
            assertThat(Factory.getHandler("ExcellerisON", body)).isNull();
            assertThat(log.messages()).anyMatch(message -> message.contains("maps ExcellerisON to")
                    && message.contains("ExcellerisOntarioHandler"));
        }
    }

    public static class FailingHandler extends DefaultGenericHandler {
        @Override
        public void init(String body) throws ca.uhn.hl7v2.HL7Exception {
            throw new ca.uhn.hl7v2.HL7Exception("Synthetic handler initialization failed");
        }
    }

    public static class ConfiguredDynacareHandler extends GDMLHandler {
        private boolean initialized;

        @Override
        public void init(String body) throws ca.uhn.hl7v2.HL7Exception {
            if (body.contains("|LOCAL-UNSUPPORTED|")) {
                throw new ca.uhn.hl7v2.HL7Exception("Report unsupported by this configured parser");
            }
            try {
                super.init(body);
            } catch (ca.uhn.hl7v2.HL7Exception failure) {
                throw new ca.uhn.hl7v2.HL7Exception("Configured parser could not read its report", failure);
            }
            initialized = true;
        }
    }

    @Test
    void shouldCallConfiguredDynacareInitializer_andUseOnlyTheCurrentStoredReportId(@TempDir Path directory) throws Exception {
        String body = String.join("\r",
                "MSH|^~\\&|GDML|CARLOSTEST|EMR|CARLOS|20261001101500||ORU^R01|EXT42|P|2.3",
                "PID||9999999999|ACC42||FAKE^PATIENT||19800102|F",
                "OBR|1||ACC42|CHEM^Chemistry||20261001100000|20261001100000",
                "OBX|1|NM|GLU^Glucose||5.2|mmol/L|3.3-7.7|N|||F", "");
        var history = createAndRegisterMock(Hl7TextInfoDao.class);
        Hl7TextMessage stored = mock(Hl7TextMessage.class);
        when(stored.getType()).thenReturn("GDML");
        when(stored.getId()).thenReturn(42);
        when(stored.getBase64EncodedeMessage()).thenReturn(
                Base64.getEncoder().encodeToString(body.getBytes(StandardCharsets.UTF_8)));
        Path override = directory.resolve("handlers.xml");
        Files.writeString(override, "<handlers><handler name='GDML' className='"
                + ConfiguredDynacareHandler.class.getName() + "'/></handlers>");
        CarlosProperties properties = mock(CarlosProperties.class);
        try (var settings = mockStatic(CarlosProperties.class, CALLS_REAL_METHODS)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            when(properties.getProperty("LAB_TYPES")).thenReturn(override.toString());

            var incoming = (ConfiguredDynacareHandler) Factory.getHandler("GDML", body);
            var selected = (ConfiguredDynacareHandler) Factory.getHandler(stored);
            assertThat(incoming.initialized).as("incoming report").isTrue();
            assertThat(selected.initialized).as("stored report").isTrue();
            verify(history).findGdmlHistory("ACC42", "CARLOSTEST", "9999999999", 42);
            selected.init(body);
            verify(history, times(2)).findGdmlHistory("ACC42", "CARLOSTEST", "9999999999", null);

            assertThat(Factory.getHandler("GDML", body.replace("|EXT42|", "|LOCAL-UNSUPPORTED|")))
                    .isExactlyInstanceOf(DefaultGenericHandler.class);
            var unreadable = new Hl7TextInfoDao.GdmlDelivery(
                    Base64.getEncoder().encodeToString("unreadable synthetic report".getBytes(StandardCharsets.UTF_8)),
                    "2026-10-01 10:00:00");
            when(history.findGdmlHistory("ACC42", "CARLOSTEST", "9999999999", 42))
                    .thenReturn(List.of(unreadable))
                    .thenThrow(new IllegalStateException("Synthetic history lookup failure"));
            assertThat(Factory.getHandler(stored)).as("unreadable historical delivery").isNull();
            assertThat(Factory.getHandler(stored)).as("unavailable correction history").isNull();
        }
    }

    @Test
    void shouldMatchSequentialResults_whenFiftyDifferentMessagesShareAColdMapping() throws Exception {
        Factory.BundledMappings cold = new Factory.BundledMappings();
        CyclicBarrier startTogether = new CyclicBarrier(5);
        List<String> expected = new ArrayList<>();
        List<Callable<MessageHandler>> requests = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            String value = (1 + i / 10) + "." + (i % 10);
            String body = PathL7EmbeddedDocumentMessage.message().replace("|5.2|", "|" + value + "|");
            String sequential = Factory.getHandler("PATHL7", body).getOBXResult(0, 0);
            assertThat(sequential).isEqualTo(value);
            expected.add(sequential);
            requests.add(() -> {
                startTogether.await(30, TimeUnit.SECONDS);
                return Factory.getHandler("PATHL7", body, cold);
            });
        }
        try (var pool = Executors.newFixedThreadPool(startTogether.getParties())) {
            Set<MessageHandler> instances = Collections.newSetFromMap(new IdentityHashMap<>());
            List<String> values = new ArrayList<>();
            for (Future<MessageHandler> parsed : pool.invokeAll(requests)) {
                MessageHandler handler = parsed.get();
                assertThat(instances.add(handler)).isTrue();
                values.add(handler.getOBXResult(0, 0));
            }
            assertThat(values).containsExactlyElementsOf(expected);
        }
    }
}
