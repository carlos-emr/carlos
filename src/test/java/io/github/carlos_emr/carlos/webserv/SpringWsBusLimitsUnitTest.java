/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.webserv;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.StringReader;
import java.util.Map;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import org.apache.cxf.Bus;
import org.apache.cxf.BusFactory;
import org.apache.cxf.io.CacheSizeExceededException;
import org.apache.cxf.io.CachedOutputStream;
import org.apache.cxf.message.Exchange;
import org.apache.cxf.message.ExchangeImpl;
import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageImpl;
import org.apache.cxf.staxutils.StaxUtils;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.context.support.GenericApplicationContext;
import java.util.ArrayList;
import java.util.List;
import org.apache.cxf.attachment.AttachmentDeserializer;
import org.apache.cxf.io.CachedConstants;
import org.apache.cxf.io.CachedOutputStreamCleaner;
import org.apache.cxf.io.DelayedCachedOutputStreamCleaner;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Pins the resource limits {@code spring_ws.xml} sets on the CXF bus that serves {@code /ws/*}, by
 * booting that bus from the file's own {@code <cxf:bus>} element and driving CXF's real reader and cache
 * classes with it.
 *
 * <p>Anonymous SOAP callers have their whole envelope parsed (and, for WS-Security, built into a DOM) before
 * their credentials are checked, and the session REST surface unmarshals a body before
 * {@code AuthenticationInInterceptor} runs. The bus-wide {@code org.apache.cxf.stax.*} limits therefore bound
 * unauthenticated work; {@code bus.io.CachedOutputStream.MaxSize} bounds any one message CXF caches. The size
 * limits sit above the 50 MB request body the front door admits ({@code client_max_body_size},
 * {@code SecRequestBodyLimit}, Tomcat {@code maxPostSize}) and below CXF's own defaults (128 MiB text node,
 * 256 MiB document, an unbounded cache); the element-count limit is tightened from five million to one
 * million, and the other shape limits restate CXF's defaults so an upgrade cannot loosen them.
 *
 * <p>Only the literal property entries are under test, so the bean-valued entries and interceptor lists of
 * {@code <cxf:bus>} are dropped before the context starts.
 */
@DisplayName("spring_ws.xml CXF bus resource limits")
@Tag("unit")
@Tag("security")
class SpringWsBusLimitsUnitTest {

    private static final String CXF_CORE_NS = "http://cxf.apache.org/core";
    private static final int LIMIT_BYTES = 64 * 1024 * 1024;
    private static final int FRONT_DOOR_BODY_BYTES = 50 * 1024 * 1024;

    private static GenericApplicationContext context;
    private static Bus bus;

    @BeforeAll
    static void bootSpringWsBus() throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newDefaultInstance();
        factory.setNamespaceAware(true);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        Document document;
        try (InputStream input = SpringWsBusLimitsUnitTest.class.getResourceAsStream("/spring_ws.xml")) {
            assertThat(input).isNotNull();
            document = factory.newDocumentBuilder().parse(input);
        }
        Element root = document.getDocumentElement();
        Element busElement = null;
        for (Node child = root.getFirstChild(); child != null;) {
            Node next = child.getNextSibling();
            if (child instanceof Element element && isCxfBus(element)) {
                busElement = element;
            } else if (!(child instanceof Element element && (isCxfBusImport(element)
                    || "ebsOutboundBus".equals(element.getAttribute("id"))))) {
                root.removeChild(child);
            }
            child = next;
        }
        assertThat(busElement).as("spring_ws.xml declares <cxf:bus>").isNotNull();
        keepLiteralProperties(busElement);

        context = new GenericApplicationContext();
        new XmlBeanDefinitionReader(context).registerBeanDefinitions(document, null);
        context.refresh();
        bus = context.getBean("cxf", Bus.class);
    }

    @AfterAll
    static void closeContext() {
        if (context != null) {
            context.close();
        }
    }

    @Test
    void shouldApplyTheShortSpillCleanerDelayOnlyToTheInboundBus() {
        Bus outbound = context.getBean("ebsOutboundBus", Bus.class);
        String delay = "bus.io.CachedOutputStreamCleaner.Delay";

        assertThat(bus.getProperty(delay)).isEqualTo(60_000L);
        assertThat(outbound.getProperty(delay)).isNull();
        assertThat(outbound.getExtension(CachedOutputStreamCleaner.class))
                .isNotSameAs(bus.getExtension(CachedOutputStreamCleaner.class));
    }

    private static boolean isCxfBus(Element element) {
        return CXF_CORE_NS.equals(element.getNamespaceURI()) && "bus".equals(element.getLocalName());
    }

    private static boolean isCxfBusImport(Element element) {
        return "import".equals(element.getLocalName())
                && "classpath:META-INF/cxf/cxf.xml".equals(element.getAttribute("resource"));
    }

    /** Leaves only {@code <cxf:properties>} entries that carry a literal value or child {@code <value>}. */
    private static void keepLiteralProperties(Element busElement) {
        for (Node child = busElement.getFirstChild(); child != null;) {
            Node next = child.getNextSibling();
            if (child instanceof Element element && "properties".equals(element.getLocalName())) {
                for (Node entry = element.getFirstChild(); entry != null;) {
                    Node following = entry.getNextSibling();
                    if (entry instanceof Element entryElement
                            && !entryElement.hasAttribute("value")
                            && !hasChildValueElement(entryElement)) {
                        element.removeChild(entry);
                    }
                    entry = following;
                }
            } else {
                busElement.removeChild(child);
            }
            child = next;
        }
    }

    private static boolean hasChildValueElement(Element entryElement) {
        for (Node child = entryElement.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof Element el && "value".equals(el.getLocalName())) {
                return true;
            }
        }
        return false;
    }

    /** A message on the configured bus, so its contextual properties resolve to the bus properties. */
    private static Message messageOnBus() {
        Message message = new MessageImpl();
        Exchange exchange = new ExchangeImpl();
        exchange.put(Bus.class, bus);
        message.setExchange(exchange);
        return message;
    }

    /** Reads every event of {@code xml} through a CXF reader restricted the way CXF restricts message bodies. */
    private static void readThroughCxf(Reader xml) throws XMLStreamException {
        XMLStreamReader reader = StaxUtils.configureReader(StaxUtils.createXMLStreamReader(xml), messageOnBus());
        try {
            while (reader.hasNext()) {
                reader.next();
            }
        } finally {
            StaxUtils.close(reader);
        }
    }

    private static Reader nested(int depth) {
        StringBuilder xml = new StringBuilder(depth * 8);
        xml.append("<e>".repeat(depth));
        xml.append("</e>".repeat(depth));
        return new StringReader(xml.toString());
    }

    /** A root holding {@code groups} elements of {@code perGroup} empty children each. */
    private static Reader grouped(int groups, int perGroup) {
        StringBuilder xml = new StringBuilder(groups * (perGroup * 4 + 8) + 8);
        xml.append("<r>");
        String children = "<a/>".repeat(perGroup);
        for (int i = 0; i < groups; i++) {
            xml.append("<g>").append(children).append("</g>");
        }
        xml.append("</r>");
        return new StringReader(xml.toString());
    }

    /** Streams {@code <r>xxx...</r>} with {@code textChars} characters of text, without holding it in memory. */
    private static Reader textDocument(long textChars) {
        String head = "<r>";
        String tail = "</r>";
        long total = head.length() + textChars + tail.length();
        return new Reader() {
            private long position;

            @Override
            public int read(char[] buffer, int offset, int length) {
                if (position >= total) {
                    return -1;
                }
                int count = 0;
                while (count < length && position < total) {
                    char next;
                    if (position < head.length()) {
                        next = head.charAt((int) position);
                    } else if (position < head.length() + textChars) {
                        next = 'x';
                    } else {
                        next = tail.charAt((int) (position - head.length() - textChars));
                    }
                    buffer[offset + count++] = next;
                    position++;
                }
                return count;
            }

            @Override
            public void close() {
                // nothing to release
            }
        };
    }

    @Test
    @DisplayName("should set explicit StAX, attachment, and cache limits on the /ws bus")
    void shouldConfigureExplicitLimits_onSpringWsBus() {
        Map<String, Object> properties = bus.getProperties();

        assertThat(properties)
                .containsEntry(StaxUtils.MAX_ELEMENT_DEPTH, "100")
                .containsEntry(StaxUtils.MAX_CHILD_ELEMENTS, "10000")
                .containsEntry(StaxUtils.MAX_ELEMENT_COUNT, "50000")
                .containsEntry(StaxUtils.MAX_ATTRIBUTE_COUNT, "500")
                .containsEntry(StaxUtils.MAX_ATTRIBUTE_SIZE, "65536")
                .containsEntry(StaxUtils.MAX_TEXT_LENGTH, Integer.toString(LIMIT_BYTES))
                .containsEntry(StaxUtils.MAX_XML_CHARACTERS, Integer.toString(LIMIT_BYTES))
                .containsEntry(CachedConstants.MAX_SIZE_BUS_PROP, Integer.toString(LIMIT_BYTES))
                .containsEntry(CachedConstants.CLEANER_DELAY_BUS_PROP, 60_000L)
                .containsEntry(AttachmentDeserializer.ATTACHMENT_MAX_COUNT, "0")
                .containsEntry(AttachmentDeserializer.ATTACHMENT_MAX_SIZE, "1048576")
                .containsEntry(AttachmentDeserializer.ATTACHMENT_MEMORY_THRESHOLD, "65536");
        assertThat(bus.getExtension(CachedOutputStreamCleaner.class))
                .isInstanceOf(DelayedCachedOutputStreamCleaner.class);
    }

    @Test
    @DisplayName("should wire soapRequestGuardInInterceptor on every SOAP endpoint and configure dedicated attachment directory")
    void shouldWireSoapRequestGuardAndAttachmentDirectory_inSpringWsXml() throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newDefaultInstance();
        factory.setNamespaceAware(true);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        Document document;
        try (InputStream input = SpringWsBusLimitsUnitTest.class.getResourceAsStream("/spring_ws.xml")) {
            assertThat(input).isNotNull();
            document = factory.newDocumentBuilder().parse(input);
        }

        boolean foundAttachmentDirRef = false;
        NodeList entries = document.getElementsByTagNameNS("*", "entry");
        for (int i = 0; i < entries.getLength(); i++) {
            Element entry = (Element) entries.item(i);
            if (AttachmentDeserializer.ATTACHMENT_DIRECTORY.equals(entry.getAttribute("key"))
                    && "cxfAttachmentDirectory".equals(entry.getAttribute("value-ref"))) {
                foundAttachmentDirRef = true;
            }
        }
        assertThat(foundAttachmentDirRef)
                .as("spring_ws.xml <cxf:bus> must configure dedicated attachment-directory bean")
                .isTrue();

        NodeList endpoints = document.getElementsByTagNameNS("http://cxf.apache.org/jaxws", "endpoint");
        assertThat(endpoints.getLength()).isEqualTo(14);
        for (int i = 0; i < endpoints.getLength(); i++) {
            Element endpoint = (Element) endpoints.item(i);
            String address = endpoint.getAttribute("address");
            List<String> refs = new ArrayList<>();
            NodeList refNodes = endpoint.getElementsByTagNameNS("*", "ref");
            for (int r = 0; r < refNodes.getLength(); r++) {
                refs.add(((Element) refNodes.item(r)).getAttribute("bean"));
            }
            assertThat(refs)
                    .as("SOAP endpoint %s must wire soapRequestGuardInInterceptor", address)
                    .contains("soapRequestGuardInInterceptor");
        }
    }

    @Test
    @DisplayName("should remove @GZIP annotation from all 14 CARLOS SOAP service endpoints")
    void shouldNotAnnotateSoapEndpoints_withPreAuthGzip() {
        List<Class<?>> soapServices = List.of(
                AllergyWs.class, BookingWs.class, DemographicWs.class, DocumentWs.class,
                FacilityWs.class, LabUploadWs.class, LoginWs.class, MeasurementWs.class,
                PrescriptionWs.class, PreventionWs.class, ProgramWs.class, ProviderWs.class,
                ScheduleWs.class, SystemInfoWs.class);
        for (Class<?> service : soapServices) {
            assertThat(service.isAnnotationPresent(org.apache.cxf.annotations.GZIP.class))
                    .as("%s must not enable pre-auth @GZIP decompression", service.getSimpleName())
                    .isFalse();
        }
    }

    @Test
    @DisplayName("should reject a document nested deeper than 100 elements and accept one at 100")
    void shouldRejectDocument_whenNestedBeyondDepthLimit() {
        assertThatCode(() -> readThroughCxf(nested(100))).doesNotThrowAnyException();
        assertThatThrownBy(() -> readThroughCxf(nested(101))).isInstanceOf(XMLStreamException.class);
    }

    @Test
    @DisplayName("should reject an element with more than 10000 children and accept one with 10000")
    void shouldRejectDocument_whenChildrenExceedLimit() {
        assertThatCode(() -> readThroughCxf(grouped(1, 10_000))).doesNotThrowAnyException();
        assertThatThrownBy(() -> readThroughCxf(grouped(1, 10_001))).isInstanceOf(XMLStreamException.class);
    }

    @Test
    @DisplayName("should reject a document of more than 50000 elements and accept one just under")
    void shouldRejectDocument_whenElementCountExceedsLimit() {
        // 5 x 9,000 + 6 = 45,006 elements; 6 x 9,000 + 7 = 54,007 elements.
        assertThatCode(() -> readThroughCxf(grouped(5, 9_000))).doesNotThrowAnyException();
        assertThatThrownBy(() -> readThroughCxf(grouped(6, 9_000))).isInstanceOf(XMLStreamException.class);
    }

    @Test
    @DisplayName("should accept a document as large as the front door admits")
    void shouldAcceptDocument_atFrontDoorBodyLimit() {
        assertThatCode(() -> readThroughCxf(textDocument(FRONT_DOOR_BODY_BYTES))).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("should reject a document longer than 64 MiB of characters")
    void shouldRejectDocument_whenLargerThanCharacterLimit() {
        assertThatThrownBy(() -> readThroughCxf(textDocument(LIMIT_BYTES + 1L)))
                .isInstanceOf(XMLStreamException.class);
    }

    @Test
    @DisplayName("should cap any one CXF cached stream at 64 MiB")
    void shouldRefuseCachedStream_beyondMaxSize() throws IOException {
        Bus previous = BusFactory.getThreadDefaultBus(false);
        BusFactory.setThreadDefaultBus(bus);
        try (CachedOutputStream cache = new CachedOutputStream()) {
            byte[] chunk = new byte[1024 * 1024];
            for (int written = 0; written < LIMIT_BYTES; written += chunk.length) {
                cache.write(chunk);
            }
            assertThat(cache.size()).isEqualTo(LIMIT_BYTES);
            assertThatThrownBy(() -> cache.write(1)).isInstanceOf(CacheSizeExceededException.class);
        } finally {
            BusFactory.setThreadDefaultBus(previous);
        }
    }
}
