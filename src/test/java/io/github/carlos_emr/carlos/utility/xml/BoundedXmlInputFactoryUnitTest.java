/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility.xml;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("security")
class BoundedXmlInputFactoryUnitTest {
    private static XmlLimits document(int units) {
        return new XmlLimits(10, 10, 10, 10, 4, 1024, units);
    }

    @Test
    void shouldPreserveAllSevenMaxima_inProduction() {
        var expected = new XmlLimits(100, 10_000, 50_000, 500, 65_536, 67_108_864, 67_108_864);
        var actual = XmlLimits.DEFAULT;
        assertThat(actual).isEqualTo(expected);
    }

    @Test
    void shouldCountSingleBulkAndSkippedCharacters_beforeNormalization() throws Exception {
        try (var reader = new BoundedXmlReader(new StringReader("a\r\n😃bc"), document(6))) {
            assertThat(reader.read(new char[0])).isZero();
            assertThat(reader.read()).isEqualTo('a');
            assertThat(reader.skip(2)).isEqualTo(2);
            assertThat(reader.read(new char[8])).isEqualTo(3);
            assertThatThrownBy(() -> reader.skip(1)).isInstanceOf(IOException.class)
                    .hasCauseInstanceOf(XmlLimitException.class);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"UTF-8", "UTF-16BE", "UTF-16LE", "UTF-32BE", "UTF-32LE"})
    void shouldCountXmlDeclarationAndMarkupOnce_whenReadingSplitBytes(String encoding) throws Exception {
        String xml = "<?xml version='1.0' encoding='" + encoding + "'?><r>😃</r> \r\n";
        for (String prefix : new String[]{"", "\ufeff"}) {
            byte[] bytes = (prefix + xml).getBytes(Charset.forName(encoding));
            for (String charset : new String[]{null, encoding, encoding.replaceAll("LE$|BE$", "")}) {
                try (var reader = BoundedXmlInputFactory.createReader(split(bytes), charset, document(xml.length()))) {
                    reader.nextTag();
                    assertThat(reader.getElementText()).isEqualTo("😃");
                    while (reader.hasNext()) reader.next();
                }
                assertThatThrownBy(() -> {
                    try (var reader = BoundedXmlInputFactory.createReader(split(bytes), charset, document(xml.length() - 1))) {
                        while (reader.hasNext()) reader.next();
                    }
                }).isInstanceOf(XmlLimitException.class);
            }
        }
    }

    private static ByteArrayInputStream split(byte[] bytes) {
        return new ByteArrayInputStream(bytes) {
            @Override public int read(byte[] buffer, int offset, int length) {
                return super.read(buffer, offset, Math.min(1, length));
            }
        };
    }

    @ParameterizedTest
    @CsvSource({"UTF-8, UTF-16", "UTF-16BE, UTF-8", "UTF-16LE, UTF-16BE",
            "UTF-32BE, UTF-32LE", "UTF-32LE, UTF-16", "UTF-32BE, unknown"})
    void shouldRejectConflictingDeclarationsBeforeReturningAReader_unlessHttpSpecifiesTheEncoding(
            String physical, String declared) throws Exception {
        var encoding = Charset.forName(physical);
        String xml = "<?xml version='1.0' encoding='" + declared + "'?><r>é</r>";
        for (String mark : new String[]{"", "\ufeff"}) {
            byte[] bytes = (mark + xml).getBytes(encoding);
            var input = split(bytes);
            assertThatThrownBy(() -> BoundedXmlInputFactory.createReader(input, null))
                    .isExactlyInstanceOf(XMLStreamException.class);
            try (var reader = BoundedXmlInputFactory.createReader(split(bytes), physical)) {
                reader.nextTag();
                assertThat(reader.getElementText()).isEqualTo("é");
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"UTF-16BE, UTF-16", "UTF-16LE, UCS-2", "UTF-32BE, UCS-4", "UTF-32LE, UTF-32"})
    void shouldPreserveDetectedByteOrder_whenDeclarationOmitsIt(String physical, String declared) throws Exception {
        var encoding = Charset.forName(physical);
        for (String attribute : new String[]{"", " encoding='" + declared + "'"}) {
            String xml = "<?xml version='1.0'" + attribute + "?><r encoding='UTF8'>é</r>";
            try (var reader = BoundedXmlInputFactory.createReader(
                    new ByteArrayInputStream(xml.getBytes(encoding)), null, document(xml.length()))) {
                reader.nextTag();
                assertThat(reader.getElementText()).isEqualTo("é");
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"UTF-16BE", "UTF-16LE"})
    void shouldRequireAnEncodingSignal_whenUtf16HasNoHttpCharset(String physical) {
        var input = split("<r/>".getBytes(Charset.forName(physical)));
        assertThatThrownBy(() -> readDocument(input)).isExactlyInstanceOf(XMLStreamException.class);
    }

    @Test
    void shouldRetainEbcdicDetection_whenFollowingTheDeclaration() throws Exception {
        String xml = "<?xml version='1.0' encoding='CP037'?><r>café</r>";
        try (var reader = BoundedXmlInputFactory.createReader(split(xml.getBytes(Charset.forName("CP037"))), null)) {
            reader.nextTag();
            assertThat(reader.getElementText()).isEqualTo("café");
        }
    }

    @Test
    void shouldKeepProcessingInstructionsSeparateFromTheDeclaration_afterUtf8Bom() throws Exception {
        String xml = "\ufeff<?xml-stylesheet encoding='UTF-16'?><r>é</r>";
        try (var reader = BoundedXmlInputFactory.createReader(split(xml.getBytes(StandardCharsets.UTF_8)), null)) {
            reader.nextTag();
            assertThat(reader.getElementText()).isEqualTo("é");
        }
    }

    @Test
    void shouldChargeLongDeclarationsOnlyToTheDocumentBudget_withOrWithoutHttpCharset() throws Exception {
        String xml = "<?xml version='1.0' " + " ".repeat(65_536) + "encoding='UTF-8'?>"
                + "<r>é</r>";
        byte[] bytes = xml.getBytes(StandardCharsets.UTF_8);
        for (String charset : new String[]{null, "UTF-8"}) {
            try (var reader = BoundedXmlInputFactory.createReader(new ByteArrayInputStream(bytes), charset,
                    document(xml.length()))) {
                reader.nextTag();
                assertThat(reader.getElementText()).isEqualTo("é");
            }
            assertThatThrownBy(() -> {
                try (var reader = BoundedXmlInputFactory.createReader(new ByteArrayInputStream(bytes), charset,
                        document(1024))) {
                    reader.nextTag();
                }
            }).isInstanceOf(XmlLimitException.class);
        }
    }

    @Test
    void shouldHonorTheDeclaredEncoding_whenTheDeclarationIsLong() throws Exception {
        String padding = " ".repeat(65_536);
        for (String declaration : new String[]{"encoding='ISO-8859-1'",
                padding + "encoding \t=\n\"ISO-8859-1\" standalone='yes'"}) {
            String xml = "<?xml version='1.0' " + declaration + "?><r>é</r>";
            var input = split(xml.getBytes(StandardCharsets.ISO_8859_1));
            try (var reader = BoundedXmlInputFactory.createReader(input, null, document(xml.length()))) {
                reader.nextTag();
                assertThat(reader.getElementText()).isEqualTo("é");
                assertThat(reader.next()).isEqualTo(javax.xml.stream.XMLStreamConstants.END_DOCUMENT);
            }
        }
    }

    @Test
    void shouldDefaultToUtf8_whenOnlyStandaloneIsDeclared() throws Exception {
        String xml = "<?xml version='1.0' standalone='no'?><r>é</r>";
        try (var reader = BoundedXmlInputFactory.createReader(split(xml.getBytes(StandardCharsets.UTF_8)), null)) {
            reader.nextTag();
            assertThat(reader.getElementText()).isEqualTo("é");
        }
    }

    @Test
    void shouldPreferHttpCharset_andOtherwiseUseTheDeclaration() throws Exception {
        var xml = "<?xml version='1.0' encoding='ISO-8859-1'?><r>café</r>";
        for (String charset : new String[]{null, "UTF-8"}) {
            byte[] bytes = xml.getBytes(charset == null ? StandardCharsets.ISO_8859_1 : StandardCharsets.UTF_8);
            try (var reader = BoundedXmlInputFactory.createReader(split(bytes), charset)) {
                reader.nextTag();
                assertThat(reader.getElementText()).isEqualTo("café");
            }
        }
    }

    @Test
    void shouldAcceptOnlyAsciiAliases_whenDecodingHttpCharsets() throws Exception {
        for (String alias : new String[]{"UtF_8", "iso-8859_1"}) {
            var encoding = alias.startsWith("U") ? StandardCharsets.UTF_8 : StandardCharsets.ISO_8859_1;
            try (var reader = BoundedXmlInputFactory.createReader(split("<r>é</r>".getBytes(encoding)), alias)) {
                reader.nextTag();
                assertThat(reader.getElementText()).isEqualTo("é");
            }
        }
        // Unicode case folding would equate a dotless i with the ASCII I in ISO.
        assertThatThrownBy(() -> BoundedXmlInputFactory.createReader(
                split("<r/>".getBytes(StandardCharsets.UTF_8)), "\u0131SO-8859_1"))
                .isExactlyInstanceOf(XMLStreamException.class);
    }

    @Test
    void shouldDenyDoctypesBeforeTheRoot_whenReadingAnExternalSubset() throws XMLStreamException {
        String xml = "<!DOCTYPE r SYSTEM 'urn:example:unused'><r/>";
        try (var reader = BoundedXmlInputFactory.createReader(new StringReader(xml))) {
            assertThatThrownBy(reader::nextTag).isExactlyInstanceOf(XMLStreamException.class)
                    .hasMessageContaining("JAXP00010008");
        }
    }

    @Test
    void shouldReportMalformedInput_andReleaseSourceEvenOnCreationFailure() {
        for (byte[] bytes : new byte[][]{
                new byte[0],
                "<?xml version='1.0' encoding='windows-1252'?><r>𝄞</r>".getBytes(StandardCharsets.UTF_8),
                "<?xml version='1.0' encoding='unknown'?><r/>".getBytes(StandardCharsets.UTF_8),
                ("<?xml version='1.0' encoding='" + "x".repeat(512) + "'?><r/>").getBytes(StandardCharsets.UTF_8),
                "<?xml version='1.0' encoding='UTF-16'?><r/>".getBytes(StandardCharsets.UTF_8),
                "<!DOCTYPE r><r/>".getBytes(StandardCharsets.UTF_8),
                {'<', 'r', '>', (byte) 0xc3, '<', '/', 'r', '>'}}) {
            var input = new ByteArrayInputStream(bytes) {
                private boolean closed;
                @Override public void close() { closed = true; }
            };
            assertThatThrownBy(() -> readDocument(input)).isExactlyInstanceOf(XMLStreamException.class);
            assertThat(input.closed).isTrue();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"<r/>", "<r><![CDATA[a[0]]]></r>", "<r><![CDATA[]]]><?]]><z q='%s'/></r>"})
    void shouldRefuseXml11_beforeReadingItsContent(String body) throws Exception {
        String content = body.formatted("x".repeat(1_000_000));
        for (String charset : new String[]{null, "UTF-8"}) {
            var input = split(("<?xml version='1.1' encoding='UTF-8'?>" + content).getBytes(StandardCharsets.UTF_8));
            assertThatThrownBy(() -> BoundedXmlInputFactory.createReader(input, charset))
                    .isExactlyInstanceOf(BoundedXmlInputFactory.UnsupportedVersionException.class)
                    .hasMessage("Unsupported XML version");
            assertThat(content.length() - input.available()).isLessThan(16_384);
        }
        // The same text is ordinary XML 1.0.
        try (var reader = BoundedXmlInputFactory.createReader(new StringReader("<r><![CDATA[a[0]]]></r>"))) {
            reader.nextTag();
            assertThat(reader.getElementText()).isEqualTo("a[0]");
        }
    }

    @Test
    void shouldCloseBothParserAndInput_whenRejectingTheXmlVersion() throws Exception {
        var input = new StringReader("<?xml version='1.1'?><r/>");
        var parser = mock(XMLStreamReader.class);
        when(parser.getVersion()).thenReturn("1.1");
        var factory = mock(XMLInputFactory.class, delegatesTo(XMLInputFactory.newDefaultFactory()));
        doReturn(parser).when(factory).createXMLStreamReader(any(Reader.class));
        try (var factories = mockStatic(XMLInputFactory.class)) {
            factories.when(XMLInputFactory::newDefaultFactory).thenReturn(factory);
            assertThatThrownBy(() -> BoundedXmlInputFactory.createReader(input))
                    .isExactlyInstanceOf(BoundedXmlInputFactory.UnsupportedVersionException.class)
                    .hasMessage("Unsupported XML version");
        }
        verify(parser).close();
        assertThatThrownBy(input::read).isInstanceOf(IOException.class);
    }

    private static void readDocument(ByteArrayInputStream input) throws XMLStreamException {
        try (var reader = BoundedXmlInputFactory.createReader(input, null)) {
            while (reader.hasNext()) reader.next();
        }
    }

    @Test
    void shouldFailClosed_whenARequiredPropertyIsIgnoredAndCleanupFails() {
        var input = new ByteArrayInputStream("<r/>".getBytes(StandardCharsets.UTF_8)) {
            @Override public void close() throws IOException { throw new IOException("close failed"); }
        };
        XMLInputFactory ignoring = mock(XMLInputFactory.class);
        try (var factories = mockStatic(XMLInputFactory.class)) {
            factories.when(XMLInputFactory::newDefaultFactory).thenReturn(ignoring);
            assertThatThrownBy(() -> BoundedXmlInputFactory.createReader(input, null))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("jdk.xml.dtd.support")
                    .satisfies(failure -> assertThat(failure.getSuppressed())
                            .singleElement().isInstanceOf(IOException.class));
        }
    }

    @Test
    void shouldAllowLargeEscapedText_whenNoDoctypeIsPresent() throws Exception {
        String xml = "<r>" + "&amp;&lt;&gt;&apos;&quot;".repeat(100_001) + "</r>";
        try (var reader = BoundedXmlInputFactory.createReader(new StringReader(xml))) {
            reader.nextTag();
            assertThat(reader.getElementText()).isEqualTo("&<>'\"".repeat(100_001));
        }
    }

    @Test
    void shouldIgnoreQuotesOutsideTags_andCheckNormalizedAttributeValues() throws Exception {
        String xml = "<?pi a='12345'?><!-- <r a='12345'/> --><r a='&amp;&#x1F603;\r\n' b='a\rbc'>"
                + "<![CDATA[<r a='12345'/>]]><child a='1234'/></r>";
        try (var reader = BoundedXmlInputFactory.createReader(new StringReader(xml), document(xml.length()))) {
            reader.nextTag();
            assertThat(reader.getAttributeValue(0)).isEqualTo("&😃 ");
            assertThat(reader.getAttributeValue(1)).isEqualTo("a bc");
            while (reader.hasNext()) reader.next();
        }
    }

    @Test
    void shouldStopOversizedValues_beforeAllocatingTheWholeToken() {
        byte[] bytes = ("<r x='" + "a".repeat(1_000_000) + "'/>").getBytes(StandardCharsets.UTF_8);
        var input = new ByteArrayInputStream(bytes);
        assertThatThrownBy(() -> {
            try (var reader = BoundedXmlInputFactory.createReader(input, null)) {
                reader.nextTag();
            }
        }).isInstanceOf(XmlLimitException.class);
        assertThat(bytes.length - input.available()).isLessThan(100_000);
    }

    @ParameterizedTest
    @ValueSource(strings = {"<!--><? -->", "<!---><? -->", "<!--><![CDATA[ -->", "<!---><![CDATA[ -->", "<!---->"})
    void shouldStopOversizedValues_afterACommentThatResemblesItsOwnEnd(String comment) {
        byte[] bytes = ("<r>" + comment + "<a x='" + "a".repeat(1_000_000) + "'/></r>").getBytes(StandardCharsets.UTF_8);
        var input = new ByteArrayInputStream(bytes);
        assertThatThrownBy(() -> readDocument(input)).isInstanceOf(XmlLimitException.class);
        assertThat(bytes.length - input.available()).isLessThan(100_000);
    }

    @ParameterizedTest
    @ValueSource(strings = {"<!-->", "<!--->"})
    void shouldIgnoreMarkupInsideAComment_whenItStartsWithAClosingBracket(String opening) throws Exception {
        String comment = opening + "<a x='" + "a".repeat(XmlLimits.DEFAULT.attributeSize() + 1) + "'/>-->";
        try (var reader = BoundedXmlInputFactory.createReader(new StringReader("<r>" + comment + "ok</r>"))) {
            reader.nextTag();
            assertThat(reader.getElementText()).isEqualTo("ok");
        }
    }
}
