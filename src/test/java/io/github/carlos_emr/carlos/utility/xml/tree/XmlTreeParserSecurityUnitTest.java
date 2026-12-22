/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility.xml.tree;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;

import io.github.carlos_emr.carlos.test.hl7.HostileHl7Xml;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import java.io.StringReader;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Stream;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedStatic;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;

/**
 * Review Focus 4: hostile, malformed or oversized XML is refused before any entity is resolved,
 * the JDK limits still apply, and a parser keeps its protections across parses. Uses synthetic
 * XML only; the external references point at a loopback observer and a disposable marker file,
 * never at a public host.
 */
@Tag("unit")
@Tag("security")
@DisplayName("XML tree parser: security")
class XmlTreeParserSecurityUnitTest {

    private static HostileHl7Xml hostile;

    @BeforeAll
    static void startObserver() throws Exception {
        hostile = HostileHl7Xml.start();
    }

    @AfterAll
    static void stopObserver() throws Exception {
        hostile.close();
    }

    static Stream<String> doctypeDocuments() throws Exception {
        String observer = hostile.baseUrl();
        return Stream.of(
                "<!DOCTYPE root><root/>",
                "<!DOCTYPE root [<!ENTITY local SYSTEM 'file:///synthetic-jdom-marker'>]><root>&local;</root>",
                "<!DOCTYPE root [<!ENTITY remote SYSTEM '" + observer + "/xxe'>]><root>&remote;</root>",
                "<!DOCTYPE root [<!ENTITY % external SYSTEM '" + observer + "/parameter'>%external;]><root/>",
                "<!DOCTYPE root SYSTEM '" + observer + "/external.dtd'><root/>",
                "<!DOCTYPE root [<!ENTITY a 'expansion'><!ENTITY b '&a;&a;&a;'>]><root>&b;</root>",
                hostile.externalFileEntity(),
                hostile.externalHttpEntity(),
                hostile.externalParameterEntity(),
                hostile.externalFileParameterEntity(),
                hostile.externalDtd(),
                hostile.internalEntityExpansion(3));
    }

    @Test
    @DisplayName("should refuse to create a parser when a protection cannot be applied")
    void shouldFailCreation_whenAProtectionCannotBeApplied() throws Exception {
        ParserConfigurationException failure = new ParserConfigurationException("FAKE feature not supported");
        SAXParserFactory factory = mock(SAXParserFactory.class);
        doThrow(failure).when(factory).setFeature(anyString(), anyBoolean());
        try (MockedStatic<SAXParserFactory> factories = mockStatic(SAXParserFactory.class)) {
            factories.when(SAXParserFactory::newDefaultInstance).thenReturn(factory);

            assertThatThrownBy(XmlTreeParser::new).isInstanceOf(IllegalStateException.class)
                    .hasMessage("Failed to configure secure XML parsing").hasCause(failure);
            assertThatThrownBy(XmlUtils::createSecureXmlTreeParser).isInstanceOf(IllegalStateException.class)
                    .hasMessage("Failed to configure secure XML parsing");
        }
    }

    @ParameterizedTest(name = "[{index}]")
    @MethodSource("doctypeDocuments")
    @DisplayName("should refuse any DOCTYPE before resolving an entity")
    void shouldRejectDoctype_beforeResolvingAnyEntity(String xml) {
        XmlTreeParser parser = XmlUtils.createSecureXmlTreeParser();

        assertThatThrownBy(() -> parser.parse(new StringReader(xml))).isInstanceOf(SAXException.class)
                .hasMessageContaining("DOCTYPE");
        assertThat(hostile.requestCount()).isZero();
    }

    @Test
    @DisplayName("should leave XInclude references unexpanded")
    void shouldLeaveXIncludeUnexpanded_withExternalHref() throws Exception {
        XmlElement root = XmlUtils.createSecureXmlTreeParser().parse(new StringReader("""
                <root xmlns:xi="http://www.w3.org/2001/XInclude">
                    <xi:include href="file:///must-not-be-read" parse="text"/>
                </root>
                """)).getRootElement();

        assertThat(root.getChildren()).hasSize(1);
        assertThat(root.getChildren().getFirst().getName()).isEqualTo("include");
        assertThat(root.getChildren().getFirst().getAttributeValue("href")).isEqualTo("file:///must-not-be-read");
    }

    @Test
    @DisplayName("should keep every protection when one parser is reused after a success and a failure")
    void shouldKeepProtections_whenParserIsReusedAfterSuccessAndFailure() throws Exception {
        XmlTreeParser parser = XmlUtils.createSecureXmlTreeParser();
        assertThat(parser.parse(new StringReader("<root>first</root>")).getRootElement().getText()).isEqualTo("first");

        for (int attempt = 0; attempt < 2; attempt++) {
            assertThatThrownBy(() -> parser.parse(new StringReader("<!DOCTYPE root><root/>"))).isInstanceOf(SAXException.class)
                    .hasMessageContaining("DOCTYPE");
            assertThatThrownBy(() -> parser.parse(new StringReader("<a><b></a>"))).isInstanceOf(SAXParseException.class);
            assertThat(parser.parse(new StringReader("<root>safe</root>")).getRootElement().getText()).isEqualTo("safe");
        }
    }

    @Test
    @DisplayName("C3: the JDK limits of 200 attributes per element and depth 100 still apply")
    void shouldEnforceJdkLimits_forAttributeCountAndDepth() throws Exception {
        XmlTreeParser parser = XmlUtils.createSecureXmlTreeParser();

        assertThat(parser.parse(new StringReader(withAttributes(200))).getRootElement().getAttributes()).hasSize(200);
        assertThatThrownBy(() -> parser.parse(new StringReader(withAttributes(201)))).isInstanceOf(SAXParseException.class)
                .hasMessageContaining("JAXP00010002");
        assertThat(parser.parse(new StringReader(nested(100))).getRootElement().getName()).isEqualTo("e");
        assertThatThrownBy(() -> parser.parse(new StringReader(nested(101)))).isInstanceOf(SAXParseException.class)
                .hasMessageContaining("JAXP00010006");
    }

    @Test
    @DisplayName("C4: the JDK limit of 100,000 entity references per document still applies")
    void shouldEnforceJdkLimits_forEntityReferences() throws Exception {
        XmlTreeParser parser = XmlUtils.createSecureXmlTreeParser();

        assertThat(parser.parse(new StringReader(ampersands(100_000))).getRootElement().getText()).hasSize(100_000);
        assertThatThrownBy(() -> parser.parse(new StringReader(ampersands(100_001))))
                .isInstanceOfSatisfying(SAXParseException.class, e -> {
                    assertThat(e.getMessage()).contains("JAXP00010003");
                    assertThat(e.getLineNumber()).isEqualTo(1);
                    assertThat(e.getColumnNumber()).isEqualTo(500_009);
                });
    }

    @Test
    @DisplayName("should accept large text and many character references, as the old reader did")
    void shouldAcceptLargeText_asTheOldReaderDid() throws Exception {
        XmlTreeParser parser = XmlUtils.createSecureXmlTreeParser();
        String tenMegabytes = "x".repeat(10 * 1024 * 1024);

        assertThat(parser.parse(new StringReader("<a>" + tenMegabytes + "</a>")).getRootElement().getText())
                .hasSize(tenMegabytes.length());
        assertThat(parser.parse(new StringReader("<a>" + "&#65;".repeat(100_001) + "</a>")).getRootElement().getText())
                .hasSize(100_001);
    }

    @Test
    @DisplayName("should keep namespaces, CDATA, Unicode and escapes through a write and a re-read")
    void shouldPreserveNamespacesCdataUnicodeAndEscapes_whenXmlIsRoundTripped() throws Exception {
        String xml = """
                <report xmlns="urn:carlos:test" id="A&amp;B">
                    <item>café &amp; Ω &lt; 5</item>
                    <note><![CDATA[a < b && c > d]]></note>
                </report>
                """;
        XmlDocument document = XmlUtils.createSecureXmlTreeParser().parse(new StringReader(xml));
        String serialized = document.toXml(XmlFormat.raw());
        XmlElement root = XmlUtils.createSecureXmlTreeParser().parse(new StringReader(serialized)).getRootElement();
        XmlNamespace namespace = XmlNamespace.of("urn:carlos:test");

        assertThat(root.getNamespaceURI()).isEqualTo("urn:carlos:test");
        assertThat(root.getAttributeValue("id")).isEqualTo("A&B");
        assertThat(root.getChild("item", namespace).getText()).isEqualTo("café & Ω < 5");
        assertThat(root.getChild("note", namespace).getText()).isEqualTo("a < b && c > d");
        assertThat(serialized).contains("<![CDATA[a < b && c > d]]>");
    }

    @Test
    @DisplayName("should take its parser from the JDK, never from a provider found on the class path")
    void shouldUseTheJdkParser_notADiscoveredProvider() throws Exception {
        List<Object> created = new CopyOnWriteArrayList<>();
        try (MockedStatic<SAXParserFactory> factories = mockStatic(SAXParserFactory.class, invocation -> {
            Object result = invocation.callRealMethod();
            created.add(result);
            return result;
        })) {
            XmlTreeParser parser = XmlUtils.createSecureXmlTreeParser();
            assertThat(parser.parse(new StringReader("<root/>")).getRootElement().getName()).isEqualTo("root");

            factories.verify(SAXParserFactory::newDefaultInstance);
            factories.verify(SAXParserFactory::newInstance, never());
        }
        assertThat(created).isNotEmpty().allSatisfy(factory -> assertThat(factory.getClass().getModule().getName())
                .isEqualTo("java.xml"));
    }

    @Test
    @DisplayName("should fail closed if a lexical startDTD event ever reaches the handler")
    void shouldFailClosed_whenStartDtdEventReachesHandler() throws Exception {
        Class<?> builderClass = Class.forName(XmlTreeParser.class.getName() + "$TreeBuilder");
        var ctor = builderClass.getDeclaredConstructor();
        ctor.setAccessible(true);
        org.xml.sax.ext.LexicalHandler handler = (org.xml.sax.ext.LexicalHandler) ctor.newInstance();

        assertThatThrownBy(() -> handler.startDTD("root", null, null))
                .isInstanceOf(SAXException.class)
                .hasMessage("DOCTYPE declarations are not permitted");
    }

    private static String withAttributes(int count) {
        StringBuilder xml = new StringBuilder("<a");
        for (int i = 0; i < count; i++) {
            xml.append(" a").append(i).append("='v'");
        }
        return xml.append("/>").toString();
    }

    private static String nested(int depth) {
        return "<e>".repeat(depth) + "</e>".repeat(depth);
    }

    private static String ampersands(int count) {
        return "<a>" + "&amp;".repeat(count) + "</a>";
    }
}
