/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility.xml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.util.StreamReaderDelegate;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Exercise event limits independently of the transport and decoded input bounds. */
@Tag("unit")
@Tag("security")
class BoundedXmlStreamReaderUnitTest {
    private static final XmlLimits SMALL = new XmlLimits(3, 3, 7, 3, 4, 4, 1024);
    private static final String SEVEN = "<r><a><b/><b/></a><a><b/><b/></a></r>";

    private static BoundedXmlStreamReader reader(String xml, int chunkSize) throws XMLStreamException {
        var input = new StringReader(xml) {
            @Override
            public int read(char[] buffer, int offset, int length) throws IOException {
                return super.read(buffer, offset, Math.min(length, chunkSize));
            }
        };
        var factory = XMLInputFactory.newDefaultFactory();
        factory.setProperty("jdk.xml.dtd.support", "deny");
        return new BoundedXmlStreamReader(factory.createXMLStreamReader(input), SMALL, input);
    }

    private static int read(String xml) throws XMLStreamException {
        try (var reader = reader(xml, 512)) {
            while (reader.hasNext()) {
                reader.next();
            }
            return reader.getEventType();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "<a><b/></a>", "<a><b><c/></b></a>",
            "<a><b/><c/></a>", "<a><b/><c/><d/></a>",
            "<r><a><b/><b/></a><a><b/></a></r>", SEVEN,
            "<a xmlns='' b='1'/>", "<a xmlns:p='ns' p:b='1' c='2'/>",
            "<a b='123' xmlns:p='123'/>", "<a b='a&#x1F600;&amp;' xmlns:p='1234'/>",
            "<a>123</a>", "<a>1234<b>1234</b>1234<c/>1234</a>"
    })
    void shouldAcceptEachEventCount_belowAndAtItsLimit(String xml) throws Exception {
        assertThat(read(xml)).isEqualTo(XMLStreamConstants.END_DOCUMENT);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "<a><b><c><d/></c></b></a>",
            "<a><b/><c><d/></c><d/><e/></a>",
            "<r><a><b/><b/></a><a><b/><b/><b/></a></r>",
            "<a xmlns:p='ns' p:b='1' c='2' d='3'/>",
            "<a b='aa&#x1F600;&amp;'/>", "<a xmlns:p='12345'/>",
            "<a>12345</a>", "<a>1<!--a--><?x y?>2<![CDATA[34]]>5</a>"
    })
    void shouldRejectEachEventCount_oneUnitAboveItsLimit(String xml) {
        assertThatThrownBy(() -> read(xml)).isInstanceOf(XmlLimitException.class);
    }

    @Test
    void shouldCheckEveryStartOnce_whenAlternatingAdvanceMethods() throws Exception {
        try (var xml = reader(SEVEN, 1)) {
            assertThat(xml.nextTag()).isEqualTo(XMLStreamConstants.START_ELEMENT);
            for (int group = 0; group < 2; group++) {
                assertThat(xml.next()).isEqualTo(XMLStreamConstants.START_ELEMENT);
                for (int child = 0; child < 2; child++) {
                    assertThat(xml.nextTag()).isEqualTo(XMLStreamConstants.START_ELEMENT);
                    assertThat(xml.getElementText()).isEmpty();
                }
                assertThat(xml.nextTag()).isEqualTo(XMLStreamConstants.END_ELEMENT);
            }
            assertThat(xml.nextTag()).isEqualTo(XMLStreamConstants.END_ELEMENT);
            assertThat(xml.next()).isEqualTo(XMLStreamConstants.END_DOCUMENT);
        }
    }

    @Test
    void shouldRejectExcessChildren_beforeReturningFromNextTag() throws Exception {
        try (var xml = reader("<r><a/><b/><c/><d/></r>", 8)) {
            xml.nextTag();
            for (int i = 0; i < 3; i++) {
                xml.nextTag();
                xml.getElementText();
            }
            assertThatThrownBy(xml::nextTag).isInstanceOf(XmlLimitException.class);
            assertThatThrownBy(xml::next).isInstanceOf(XmlLimitException.class);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 512})
    void shouldCheckSkippedWhitespace_whenCallingNextTag(int chunk) throws Exception {
        try (var xml = reader("<r> <?p?> <![CDATA[  ]]><a/>\n<!--x-->    </r>", chunk)) {
            xml.nextTag();
            assertThat(xml.nextTag()).isEqualTo(XMLStreamConstants.START_ELEMENT);
            assertThat(xml.nextTag()).isEqualTo(XMLStreamConstants.END_ELEMENT);
            assertThatThrownBy(xml::nextTag).isInstanceOf(XmlLimitException.class);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 512})
    void shouldCountUtf16UnitsAcrossChunks_whenReadingElementText(int chunk) throws Exception {
        try (var xml = reader("<r><a>😃<!--x--><![CDATA[a]]>&amp;</a><b>😃<![CDATA[ab]]> </b></r>", chunk)) {
            xml.nextTag();
            xml.nextTag();
            assertThat(xml.getElementText()).isEqualTo("😃a&");
            assertThat(xml.isEndElement()).isTrue();
            xml.nextTag();
            assertThatThrownBy(xml::getElementText).isInstanceOf(XmlLimitException.class);
        }
    }

    @Test
    void shouldPreserveStaxContract_whenConvenienceMethodsEncounterUnexpectedContent() throws Exception {
        try (var xml = reader("<r><a/></r>", 8)) {
            assertThatThrownBy(xml::getElementText).isExactlyInstanceOf(XMLStreamException.class);
            xml.nextTag();
            assertThatThrownBy(xml::getElementText).isExactlyInstanceOf(XMLStreamException.class);
        }
        try (var xml = reader("<r>x</r>", 8)) {
            xml.nextTag();
            assertThatThrownBy(xml::nextTag).isExactlyInstanceOf(XMLStreamException.class);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"<r><x/></r>", "<r a='1' b='2'/>", "<r xmlns='123456789'/>"})
    void shouldIdentifyNativeLimits_beforeApplicationCountersRejectTheEvent(String xml) throws Exception {
        var factory = XMLInputFactory.newDefaultFactory();
        factory.setProperty("jdk.xml.maxElementDepth", "1");
        factory.setProperty("jdk.xml.elementAttributeLimit", "1");
        factory.setProperty("jdk.xml.maxXMLNameLimit", "8");
        try (var reader = new BoundedXmlStreamReader(
                factory.createXMLStreamReader(new StringReader(xml)), XmlLimits.DEFAULT)) {
            assertThatThrownBy(() -> {
                while (reader.hasNext()) {
                    reader.next();
                }
            }).isInstanceOf(XmlLimitException.class).hasCauseInstanceOf(XMLStreamException.class);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"<JAXP00010006></x>", "<!DOCTYPE r><r/>"})
    void shouldKeepSyntaxErrorsAndDeniedDtdDistinct_fromLimitFailures(String xml) {
        assertThatThrownBy(() -> read(xml)).isExactlyInstanceOf(XMLStreamException.class);
    }

    @Test
    void shouldUnwrapTypedLimit_whenDecoderFails() {
        var limit = new XmlLimitException("Document too large");
        var wrapped = new XMLStreamException(new IOException(limit));
        assertThat(BoundedXmlStreamReader.classify(wrapped)).isSameAs(limit);
    }

    @Test
    void shouldCloseInput_evenWhenStaxCloseFails() throws Exception {
        var input = new StringReader("<r/>");
        var parser = new StreamReaderDelegate(XMLInputFactory.newDefaultFactory().createXMLStreamReader(input)) {
            @Override
            public void close() throws XMLStreamException {
                super.close();
                throw new XMLStreamException("Close failed");
            }
        };
        var reader = new BoundedXmlStreamReader(parser, SMALL, input);
        assertThatThrownBy(reader::close).isInstanceOf(XMLStreamException.class).hasMessage("Close failed");
        assertThatThrownBy(input::read).isInstanceOf(IOException.class);
    }

    @Test
    void shouldKeepCountersIndependent_acrossConcurrentDocuments() throws Exception {
        try (var executor = Executors.newFixedThreadPool(4)) {
            var results = new ArrayList<Future<?>>();
            for (int i = 0; i < 16; i++) {
                results.add(executor.submit(() -> {
                    read(SEVEN);
                    assertThatThrownBy(() -> read("<r>12345</r>")).isInstanceOf(XmlLimitException.class);
                    return null;
                }));
            }
            for (var result : results) {
                result.get();
            }
        }
    }
}
