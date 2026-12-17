/*
 * Copyright (c) 2026 CARLOS EMR Project. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.utility;

import java.io.IOException;
import java.io.StringWriter;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.owasp.encoder.Encode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link SafeEncode}.
 *
 * <p>Verifies two invariants for every delegated method:
 * <ol>
 *   <li>{@code null} input → empty string (scalar) or nothing written (writer).</li>
 *   <li>Non-null input produces output bit-identical to the corresponding
 *       {@link Encode} method.</li>
 * </ol>
 *
 * <p>These tests exist because {@code Encode.forXxx(null)} returns the literal
 * string {@code "null"} — a silent regression source after the mass migration
 * from {@code <c:out>} (which renders null as empty).
 *
 * @since 2026-04-18
 */
@Tag("unit")
@Tag("encoding")
@DisplayName("SafeEncode null-safe wrapper")
class SafeEncodeUnitTest {

    private static final String[] NON_NULL_INPUTS = {
            "",
            "plain text",
            "<script>alert('xss')</script>",
            "O'Brien & Smith",
            "A \"quoted\" value",
            "line1\nline2\r\ntab\tend",
            "japanese 日本語 chars",
            "path/to/file?id=123&flag=true"
    };

    /** Prove the OWASP baseline: Encode.* returns the literal String "null" for null input. */
    @Nested
    @DisplayName("Baseline — OWASP Encode returns literal 'null' for null input")
    class Baseline {

        @Test
        @DisplayName("Encode.forHtmlContent(null) returns literal \"null\"")
        void owasp_forHtmlContent_null_returnsLiteralNull() {
            assertThat(Encode.forHtmlContent(null)).isEqualTo("null");
        }

        @Test
        @DisplayName("Encode.forHtmlAttribute(null) returns literal \"null\"")
        void owasp_forHtmlAttribute_null_returnsLiteralNull() {
            assertThat(Encode.forHtmlAttribute(null)).isEqualTo("null");
        }

        @Test
        @DisplayName("Encode.forUriComponent(null) returns literal \"null\"")
        void owasp_forUriComponent_null_returnsLiteralNull() {
            assertThat(Encode.forUriComponent(null)).isEqualTo("null");
        }
    }

    /** SafeEncode scalar methods: null → "". */
    @Nested
    @DisplayName("Null input renders as empty string (scalar overloads)")
    class NullScalar {

        @Test
        void shouldReturnEmpty_forHtml_whenValueIsNull() {
            assertThat(SafeEncode.forHtml(null)).isEmpty();
        }

        @Test
        void shouldReturnEmpty_forHtmlContent_whenValueIsNull() {
            assertThat(SafeEncode.forHtmlContent(null)).isEmpty();
        }

        @Test
        void shouldReturnEmpty_forHtmlContentWithBreaks_whenValueIsNull() {
            assertThat(SafeEncode.forHtmlContentWithBreaks(null)).isEmpty();
        }

        @Test
        void shouldReturnEmpty_whenBreakMarkerValueIsNull() {
            assertThat(SafeEncode.forHtmlContentWithBreakMarkers(null)).isEmpty();
        }

        @Test
        void shouldReturnEmpty_forHtmlAttribute_whenValueIsNull() {
            assertThat(SafeEncode.forHtmlAttribute(null)).isEmpty();
        }

        @Test
        void shouldReturnEmpty_forHtmlUnquotedAttribute_whenValueIsNull() {
            assertThat(SafeEncode.forHtmlUnquotedAttribute(null)).isEmpty();
        }

        @Test
        void shouldReturnEmpty_forCssString_whenValueIsNull() {
            assertThat(SafeEncode.forCssString(null)).isEmpty();
        }

        @Test
        void shouldReturnEmpty_forCssUrl_whenValueIsNull() {
            assertThat(SafeEncode.forCssUrl(null)).isEmpty();
        }

        @Test
        void shouldReturnEmpty_forUri_whenValueIsNull() {
            assertThat(SafeEncode.forUri(null)).isEmpty();
        }

        @Test
        void shouldReturnEmpty_forUriComponent_whenValueIsNull() {
            assertThat(SafeEncode.forUriComponent(null)).isEmpty();
        }

        @Test
        void shouldReturnEmpty_forXml_whenValueIsNull() {
            assertThat(SafeEncode.forXml(null)).isEmpty();
        }

        @Test
        void shouldReturnEmpty_forXmlContent_whenValueIsNull() {
            assertThat(SafeEncode.forXmlContent(null)).isEmpty();
        }

        @Test
        void shouldReturnEmpty_forXmlAttribute_whenValueIsNull() {
            assertThat(SafeEncode.forXmlAttribute(null)).isEmpty();
        }

        @Test
        void shouldReturnEmpty_forXmlComment_whenValueIsNull() {
            assertThat(SafeEncode.forXmlComment(null)).isEmpty();
        }

        @Test
        void shouldReturnEmpty_forXml11_whenValueIsNull() {
            assertThat(SafeEncode.forXml11(null)).isEmpty();
        }

        @Test
        void shouldReturnEmpty_forXml11Content_whenValueIsNull() {
            assertThat(SafeEncode.forXml11Content(null)).isEmpty();
        }

        @Test
        void shouldReturnEmpty_forXml11Attribute_whenValueIsNull() {
            assertThat(SafeEncode.forXml11Attribute(null)).isEmpty();
        }

        @Test
        void shouldReturnEmpty_forCDATA_whenValueIsNull() {
            assertThat(SafeEncode.forCDATA(null)).isEmpty();
        }

        @Test
        void shouldReturnEmpty_forJava_whenValueIsNull() {
            assertThat(SafeEncode.forJava(null)).isEmpty();
        }

        @Test
        void shouldReturnEmpty_forJavaScript_whenValueIsNull() {
            assertThat(SafeEncode.forJavaScript(null)).isEmpty();
        }

        @Test
        void shouldReturnEmpty_forJavaScriptAttribute_whenValueIsNull() {
            assertThat(SafeEncode.forJavaScriptAttribute(null)).isEmpty();
        }

        @Test
        void shouldReturnEmpty_forJavaScriptBlock_whenValueIsNull() {
            assertThat(SafeEncode.forJavaScriptBlock(null)).isEmpty();
        }

        @Test
        void shouldReturnEmpty_forJavaScriptSource_whenValueIsNull() {
            assertThat(SafeEncode.forJavaScriptSource(null)).isEmpty();
        }
    }

    /** SafeEncode writer methods: null → nothing written. */
    @Nested
    @DisplayName("Null input writes nothing (writer overloads)")
    class NullWriter {

        @Test
        void shouldWriteEmpty_forHtmlContent_whenValueIsNull() throws IOException {
            StringWriter sw = new StringWriter();
            SafeEncode.forHtmlContent(sw, null);
            assertThat(sw.toString()).isEmpty();
        }

        @Test
        void shouldWriteEmpty_forHtmlAttribute_whenValueIsNull() throws IOException {
            StringWriter sw = new StringWriter();
            SafeEncode.forHtmlAttribute(sw, null);
            assertThat(sw.toString()).isEmpty();
        }

        @Test
        void shouldWriteEmpty_forJavaScript_whenValueIsNull() throws IOException {
            StringWriter sw = new StringWriter();
            SafeEncode.forJavaScript(sw, null);
            assertThat(sw.toString()).isEmpty();
        }

        @Test
        void shouldWriteEmpty_forUriComponent_whenValueIsNull() throws IOException {
            StringWriter sw = new StringWriter();
            SafeEncode.forUriComponent(sw, null);
            assertThat(sw.toString()).isEmpty();
        }
    }

    /** Non-null inputs must match Encode.* output exactly. */
    @Nested
    @DisplayName("Non-null input matches OWASP Encode output character-for-character")
    class NonNullParity {

        @Test
        void shouldMatchEncode_forHtmlContent_forAllInputs() {
            for (String input : NON_NULL_INPUTS) {
                assertThat(SafeEncode.forHtmlContent(input))
                        .as("forHtmlContent(%s)", input)
                        .isEqualTo(Encode.forHtmlContent(input));
            }
        }

        @Test
        void shouldEncodeHtmlAndPreserveLineBreaks_forHtmlContentWithBreaks() {
            String input = "line1\r\n<script>alert('xss')</script>\rline3\n";
            String expected = Encode.forHtmlContent(input)
                    .replace("\r\n", "\n")
                    .replace("\r", "\n")
                    .replace("\n", "<br/>");

            assertThat(SafeEncode.forHtmlContentWithBreaks(input))
                    .isEqualTo(expected);
        }

        @Test
        void shouldRenderBreakMarkersAsLineBreaks_forHtmlContentWithBreakMarkers() {
            // The three spellings HL7 lab handlers emit for the \.br\ escape, plus casing.
            assertThat(SafeEncode.forHtmlContentWithBreakMarkers("a<br />b<br/>c<br>d<BR>e"))
                    .isEqualTo("a<br/>b<br/>c<br/>d<br/>e");
        }

        @Test
        void shouldRenderRawNewlinesAsLineBreaks_forHtmlContentWithBreakMarkers() {
            assertThat(SafeEncode.forHtmlContentWithBreakMarkers("a\r\nb\nc<br />d"))
                    .isEqualTo("a<br/>b<br/>c<br/>d");
        }

        @Test
        void shouldKeepOtherMarkupEscaped_forHtmlContentWithBreakMarkers() {
            String input = "5.2<br /><script>alert('x')</script><img src=x onerror=alert(1)>&amp;";
            String rendered = SafeEncode.forHtmlContentWithBreakMarkers(input);

            assertThat(rendered)
                    .isEqualTo("5.2<br/>" + Encode.forHtmlContent(
                            "<script>alert('x')</script><img src=x onerror=alert(1)>&amp;"))
                    .doesNotContain("<script", "<img");
        }

        @Test
        void shouldEscapeBreakTagWithAttributes_forHtmlContentWithBreakMarkers() {
            // Only the bare marker is a line break; a <br> carrying attributes is data.
            assertThat(SafeEncode.forHtmlContentWithBreakMarkers("<br onclick=alert(1)>"))
                    .isEqualTo(Encode.forHtmlContent("<br onclick=alert(1)>"));
        }

        @Test
        void shouldNotTreatEncodedMarkerAsBreak_forHtmlContentWithBreakMarkers() {
            // Text that already spells an escaped marker stays visible text, double-escaped.
            assertThat(SafeEncode.forHtmlContentWithBreakMarkers("&lt;br /&gt;"))
                    .isEqualTo(Encode.forHtmlContent("&lt;br /&gt;"));
        }

        @Test
        void shouldMatchHtmlContentEncoding_withoutBreakMarkers() {
            for (String input : NON_NULL_INPUTS) {
                if (input.contains("\n") || input.contains("\r") || input.contains("<br")) {
                    continue;
                }
                assertThat(SafeEncode.forHtmlContentWithBreakMarkers(input))
                        .as("forHtmlContentWithBreakMarkers(%s)", input)
                        .isEqualTo(Encode.forHtmlContent(input));
            }
        }

        @Test
        void shouldMatchEncode_forHtmlAttribute_forAllInputs() {
            for (String input : NON_NULL_INPUTS) {
                assertThat(SafeEncode.forHtmlAttribute(input))
                        .as("forHtmlAttribute(%s)", input)
                        .isEqualTo(Encode.forHtmlAttribute(input));
            }
        }

        @Test
        void shouldMatchEncode_forJavaScript_forAllInputs() {
            for (String input : NON_NULL_INPUTS) {
                assertThat(SafeEncode.forJavaScript(input))
                        .as("forJavaScript(%s)", input)
                        .isEqualTo(Encode.forJavaScript(input));
            }
        }

        @Test
        void shouldMatchEncode_forUriComponent_forAllInputs() {
            for (String input : NON_NULL_INPUTS) {
                assertThat(SafeEncode.forUriComponent(input))
                        .as("forUriComponent(%s)", input)
                        .isEqualTo(Encode.forUriComponent(input));
            }
        }

        @Test
        void shouldMatchEncode_forCssString_forAllInputs() {
            for (String input : NON_NULL_INPUTS) {
                assertThat(SafeEncode.forCssString(input))
                        .as("forCssString(%s)", input)
                        .isEqualTo(Encode.forCssString(input));
            }
        }

        @Test
        void shouldMatchEncode_forXml_forAllInputs() {
            for (String input : NON_NULL_INPUTS) {
                assertThat(SafeEncode.forXml(input))
                        .as("forXml(%s)", input)
                        .isEqualTo(Encode.forXml(input));
            }
        }

        @Test
        void shouldMatchEncode_forJava_forAllInputs() {
            for (String input : NON_NULL_INPUTS) {
                assertThat(SafeEncode.forJava(input))
                        .as("forJava(%s)", input)
                        .isEqualTo(Encode.forJava(input));
            }
        }

        @Test
        void shouldEncodeScriptPayload_forHtmlContent_producingSafeOutput() {
            // Spot-check that XSS vectors are still neutralized.
            String payload = "<script>alert('xss')</script>";
            String encoded = SafeEncode.forHtmlContent(payload);
            assertThat(encoded).doesNotContain("<script>");
            assertThat(encoded).contains("&lt;").contains("&gt;");
        }
    }

    /** Writer-variant matches scalar-variant output for non-null inputs. */
    @Nested
    @DisplayName("Writer overloads match scalar overloads for non-null input")
    class WriterParity {

        @Test
        void shouldWriteSameAsScalar_forHtmlContent_forAllInputs() throws IOException {
            for (String input : NON_NULL_INPUTS) {
                StringWriter sw = new StringWriter();
                SafeEncode.forHtmlContent(sw, input);
                assertThat(sw.toString())
                        .as("writer forHtmlContent(%s)", input)
                        .isEqualTo(SafeEncode.forHtmlContent(input));
            }
        }

        @Test
        void shouldWriteSameAsScalar_forJavaScript_forAllInputs() throws IOException {
            for (String input : NON_NULL_INPUTS) {
                StringWriter sw = new StringWriter();
                SafeEncode.forJavaScript(sw, input);
                assertThat(sw.toString())
                        .as("writer forJavaScript(%s)", input)
                        .isEqualTo(SafeEncode.forJavaScript(input));
            }
        }
    }

    /** Context dispatch shared by {@code <carlos:encode>} and {@code <oscar:nameage>}. */
    @Nested
    @DisplayName("Context dispatch")
    class ContextDispatch {

        @Test
        void shouldEncodeAsHtmlContent_whenContextIsNullOrBlank() throws IOException {
            for (String context : new String[]{null, "", "   "}) {
                StringWriter sw = new StringWriter();
                SafeEncode.forContext(sw, context, "<b>a & b</b>");
                assertThat(sw)
                        .as("default context for %s", context)
                        .hasToString(SafeEncode.forHtmlContent("<b>a & b</b>"));
            }
        }

        @Test
        void shouldDispatchToTheNamedEncoder_forEveryContext() throws IOException {
            String hostile = "\"><script>alert('x')</script>&";

            assertThat(encode("htmlAttribute", hostile)).isEqualTo(SafeEncode.forHtmlAttribute(hostile));
            assertThat(encode("htmlUnquotedAttribute", hostile)).isEqualTo(SafeEncode.forHtmlUnquotedAttribute(hostile));
            assertThat(encode("htmlWithBreakMarkers", hostile + "<br />x"))
                    .isEqualTo(SafeEncode.forHtmlContentWithBreakMarkers(hostile + "<br />x"));
            assertThat(encode("forHtml", hostile)).isEqualTo(SafeEncode.forHtml(hostile));
            assertThat(encode("javaScript", hostile)).isEqualTo(SafeEncode.forJavaScript(hostile));
            assertThat(encode("js", hostile)).isEqualTo(SafeEncode.forJavaScript(hostile));
            assertThat(encode("javaScriptAttribute", hostile)).isEqualTo(SafeEncode.forJavaScriptAttribute(hostile));
            assertThat(encode("javaScriptBlock", hostile)).isEqualTo(SafeEncode.forJavaScriptBlock(hostile));
            assertThat(encode("javaScriptSource", hostile)).isEqualTo(SafeEncode.forJavaScriptSource(hostile));
            assertThat(encode("uri", hostile)).isEqualTo(SafeEncode.forUri(hostile));
            assertThat(encode("uriComponent", hostile)).isEqualTo(SafeEncode.forUriComponent(hostile));
            assertThat(encode("css", hostile)).isEqualTo(SafeEncode.forCssString(hostile));
            assertThat(encode("cssString", hostile)).isEqualTo(SafeEncode.forCssString(hostile));
            assertThat(encode("cssUrl", hostile)).isEqualTo(SafeEncode.forCssUrl(hostile));
            assertThat(encode("xml", hostile)).isEqualTo(SafeEncode.forXml(hostile));
            assertThat(encode("xmlAttribute", hostile)).isEqualTo(SafeEncode.forXmlAttribute(hostile));
            assertThat(encode("xmlContent", hostile)).isEqualTo(SafeEncode.forXmlContent(hostile));
            assertThat(encode("xmlComment", hostile)).isEqualTo(SafeEncode.forXmlComment(hostile));
            assertThat(encode("cdata", hostile)).isEqualTo(SafeEncode.forCDATA(hostile));
            assertThat(encode("java", hostile)).isEqualTo(SafeEncode.forJava(hostile));
        }

        @Test
        void shouldMatchContextNames_forMixedCase() throws IOException {
            String hostile = "a\"b";

            assertThat(encode("HTMLATTRIBUTE", hostile)).isEqualTo(SafeEncode.forHtmlAttribute(hostile));
            assertThat(encode("JavaScript", hostile)).isEqualTo(SafeEncode.forJavaScript(hostile));
        }

        @Test
        void shouldWriteNothing_whenValueIsNull() throws IOException {
            assertThat(encode("javaScript", null)).isEmpty();
        }

        @Test
        void shouldReject_whenContextIsUnknown() {
            StringWriter sw = new StringWriter();

            assertThatThrownBy(() -> SafeEncode.forContext(sw, "bogusContext", "value"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("bogusContext");
            assertThat(sw.toString()).isEmpty();
        }

        private String encode(String context, String value) throws IOException {
            StringWriter sw = new StringWriter();
            SafeEncode.forContext(sw, context, value);
            return sw.toString();
        }
    }

    @Nested
    @DisplayName("forTooltipText (boxover payload)")
    class TooltipText {

        @Test
        @DisplayName("should return empty string when value is null")
        void shouldReturnEmptyString_whenValueIsNull() {
            assertThat(SafeEncode.forTooltipText(null)).isEmpty();
        }

        @Test
        void shouldProtectEveryDelimiter_whenTooltipContainsBrackets() {
            assertThat(htmlAttributeDecode(SafeEncode.forTooltipText("A [B] [C]")))
                    .isEqualTo("A &#91;B&#93; &#91;C&#93;");
        }

        @Test
        @DisplayName("should leave stored markup inert after the attribute is decoded")
        void shouldLeaveMarkupInert_afterAttributeDecoding() {
            String payload = "<img src=x onerror=alert(1)>\"'&";
            String encoded = SafeEncode.forTooltipText(payload);

            // The attribute layer must hide every delimiter from the HTML parser...
            assertThat(encoded).doesNotContain("<", ">", "\"", "'");
            // ...and one decode (what the browser does to the attribute) must still be HTML-encoded text.
            assertThat(org.owasp.encoder.Encode.forHtmlContent(payload))
                    .isEqualTo(htmlAttributeDecode(encoded));
            assertThat(htmlAttributeDecode(encoded)).doesNotContain("<", ">");
        }

        private String htmlAttributeDecode(String s) {
            return s.replace("&#34;", "\"").replace("&#39;", "'").replace("&lt;", "<")
                    .replace("&gt;", ">").replace("&#43;", "+").replace("&#61;", "=")
                    .replace("&#96;", "`").replace("&amp;", "&");
        }
    }
}
