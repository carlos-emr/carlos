/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.report.letter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateException.Problem;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateException.Reason;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Structure, limits, and canonicalization unit tests for {@link PatientLetterTemplateParser}.
 *
 * @since 2026-12-04
 */
@DisplayName("PatientLetterTemplateParser structure")
@Tag("unit")
@Tag("report")
class PatientLetterTemplateParserStructureUnitTest {

    private final PatientLetterTemplateParser parser = new PatientLetterTemplateParser(Set.of("today"));

    private static byte[] fixture(String relativePath) throws IOException {
        try (var stream = PatientLetterTemplateParserStructureUnitTest.class
                .getResourceAsStream("/patient-letter-templates/" + relativePath)) {
            assertThat(stream).as("fixture %s", relativePath).isNotNull();
            return stream.readAllBytes();
        }
    }

    static Stream<Arguments> refusedCases() {
        return Stream.of(
                Arguments.of("refused/script.html", Reason.UNSUPPORTED_ELEMENT, "script"),
                Arguments.of("refused/iframe.html", Reason.UNSUPPORTED_ELEMENT, "iframe"),
                Arguments.of("refused/object.html", Reason.UNSUPPORTED_ELEMENT, "object"),
                Arguments.of("refused/embed.html", Reason.UNSUPPORTED_ELEMENT, "embed"),
                Arguments.of("refused/link-stylesheet.html", Reason.UNSUPPORTED_ELEMENT, "link"),
                Arguments.of("refused/base.html", Reason.UNSUPPORTED_ELEMENT, "base"),
                Arguments.of("refused/form.html", Reason.UNSUPPORTED_ELEMENT, "form"),
                Arguments.of("refused/input.html", Reason.UNSUPPORTED_ELEMENT, "input"),
                Arguments.of("refused/svg.html", Reason.UNSUPPORTED_ELEMENT, "svg"),
                Arguments.of("refused/math.html", Reason.UNSUPPORTED_ELEMENT, "math"),
                Arguments.of("refused/anchor.html", Reason.UNSUPPORTED_ELEMENT, "a"),
                Arguments.of("refused/template.html", Reason.UNSUPPORTED_ELEMENT, "template"),
                Arguments.of("refused/noscript.html", Reason.UNSUPPORTED_ELEMENT, "noscript"),
                Arguments.of("refused/onclick.html", Reason.UNSUPPORTED_ATTRIBUTE, "p:onclick"),
                Arguments.of("refused/background-attribute.html", Reason.UNSUPPORTED_ATTRIBUTE, "body:background"),
                Arguments.of("refused/hidden-attribute.html", Reason.UNSUPPORTED_ATTRIBUTE, "div:hidden"),
                Arguments.of("refused/data-attribute.html", Reason.UNSUPPORTED_ATTRIBUTE, "div:data-carlos-image-unavailable"),
                Arguments.of("refused/reserved-class.html", Reason.UNSUPPORTED_VALUE, "div:class"),
                Arguments.of("refused/colspan-huge.html", Reason.UNSUPPORTED_VALUE, "td:colspan"),
                Arguments.of("legacy/java-expression.jrxml", Reason.LEGACY_FORMAT, ""),
                Arguments.of("legacy/pre-jr7-dtd.jrxml", Reason.LEGACY_FORMAT, "")
        );
    }

    @ParameterizedTest
    @MethodSource("refusedCases")
    void shouldRefuseTemplate_whenItUsesUnsupportedContent(String file, Reason reason, String detail) throws Exception {
        byte[] bytes = fixture(file);
        assertThat(parser.accepts(bytes)).isFalse();
        assertThatThrownBy(() -> parser.parse(bytes))
                .isInstanceOfSatisfying(PatientLetterTemplateException.class, ex -> {
                    assertThat(ex.problems()).isNotEmpty();
                    assertThat(ex.problems().get(0)).isEqualTo(new Problem(reason, detail));
                });
    }

    @ParameterizedTest
    @ValueSource(strings = {"plain-letter.html", "export-noise.html", "every-name.html"})
    void shouldAcceptTemplate_whenItUsesOnlyTheVocabulary(String file) throws Exception {
        byte[] bytes = fixture("accepted/" + file);
        assertThat(parser.accepts(bytes)).isTrue();
        PatientLetterTemplateDto dto = parser.parse(bytes);
        assertThat(dto.canonicalHtml())
                .startsWith("<!DOCTYPE html>")
                .doesNotContain("<!--")
                .doesNotContain("<title")
                .doesNotContain("<script");
    }

    @Test
    void shouldUseEveryVocabularyName_forEveryNameFixture() throws Exception {
        String raw = new String(fixture("accepted/every-name.html"), StandardCharsets.UTF_8);
        Document doc = Jsoup.parse(raw);
        Set<String> seenElements = new LinkedHashSet<>();
        Set<String> seenAttributes = new LinkedHashSet<>();
        for (Element el : doc.getAllElements()) {
            if ("#root".equals(el.tagName())) {
                continue;
            }
            seenElements.add(el.normalName());
            for (Attribute attr : el.attributes()) {
                seenAttributes.add(attr.getKey());
            }
        }
        assertThat(seenElements).isEqualTo(PatientLetterTemplateVocabulary.elementNames());
        assertThat(seenAttributes).isEqualTo(PatientLetterTemplateVocabulary.attributeNames());
    }

    @ParameterizedTest
    @ValueSource(strings = {"plain-letter.html", "export-noise.html", "every-name.html"})
    void shouldReturnTheSameBytes_whenParsingCanonicalOutput(String file) throws Exception {
        PatientLetterTemplateDto first = parser.parse(fixture("accepted/" + file));
        byte[] canonicalBytes = first.canonicalHtml().getBytes(StandardCharsets.UTF_8);
        PatientLetterTemplateDto second = parser.parse(canonicalBytes);
        assertThat(second.canonicalHtml().getBytes(StandardCharsets.UTF_8)).isEqualTo(canonicalBytes);
    }

    @Test
    void shouldReportEveryProblem_upToTheLimit() throws Exception {
        byte[] bytes = fixture("refused/many-problems.html");
        assertThatThrownBy(() -> parser.parse(bytes))
                .isInstanceOfSatisfying(PatientLetterTemplateException.class, ex -> {
                    assertThat(ex.problems()).hasSize(PatientLetterTemplateException.MAX_REPORTED_PROBLEMS);
                    assertThat(ex.problems().get(0).reason()).isEqualTo(Reason.UNSUPPORTED_ELEMENT);
                    assertThat(ex.problems().get(0).detail()).isEqualTo("script");
                });
    }

    @Test
    void shouldRefuseTemplate_whenItExceedsALimit() {
        byte[] tooBig = ("<!DOCTYPE html><html><body><p>" + "a".repeat(PatientLetterTemplateParser.MAX_TEMPLATE_BYTES) + "</p></body></html>")
                .getBytes(StandardCharsets.UTF_8);
        assertThat(tooBig.length).isGreaterThan(PatientLetterTemplateParser.MAX_TEMPLATE_BYTES);
        assertThatThrownBy(() -> parser.parse(tooBig))
                .isInstanceOfSatisfying(PatientLetterTemplateException.class,
                        ex -> assertThat(ex.problems()).containsExactly(new Problem(Reason.TOO_LARGE, "")));

        byte[] tooManyElements = ("<!DOCTYPE html><html><body>" + "<p>x</p>".repeat(5_001) + "</body></html>")
                .getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> parser.parse(tooManyElements))
                .isInstanceOfSatisfying(PatientLetterTemplateException.class,
                        ex -> assertThat(ex.problems().get(0).reason()).isEqualTo(Reason.TOO_COMPLEX));

        byte[] tooDeep = ("<!DOCTYPE html><html><body>" + "<div>".repeat(61) + "x" + "</div>".repeat(61) + "</body></html>")
                .getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> parser.parse(tooDeep))
                .isInstanceOfSatisfying(PatientLetterTemplateException.class,
                        ex -> assertThat(ex.problems().get(0).reason()).isEqualTo(Reason.TOO_COMPLEX));

        byte[] longAttr = ("<!DOCTYPE html><html><body><p class=\"" + "a".repeat(1_025) + "\">x</p></body></html>")
                .getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> parser.parse(longAttr))
                .isInstanceOfSatisfying(PatientLetterTemplateException.class,
                        ex -> assertThat(ex.problems().get(0).reason()).isEqualTo(Reason.TOO_COMPLEX));
    }

    @Test
    void shouldRefuseTemplate_whenInputIsNotUtf8Html() {
        List<byte[]> invalidInputs = List.of(
                new byte[0],
                new byte[]{'%', 'P', 'D', 'F', '-', '1', '.', '7', (byte) 0xE2, (byte) 0xE3, (byte) 0xCF, (byte) 0xD3},
                "<!DOCTYPE html><html><body><p>Chère</p></body></html>".getBytes(StandardCharsets.ISO_8859_1),
                "<!DOCTYPE html><html><body><p>a\u0000b</p></body></html>".getBytes(StandardCharsets.UTF_8)
        );
        assertThat(parser.accepts(null)).isFalse();
        assertThatThrownBy(() -> parser.parse(null))
                .isInstanceOfSatisfying(PatientLetterTemplateException.class,
                        ex -> assertThat(ex.problems()).containsExactly(new Problem(Reason.NOT_HTML, "")));
        for (byte[] bad : invalidInputs) {
            assertThat(parser.accepts(bad)).isFalse();
            assertThatThrownBy(() -> parser.parse(bad))
                    .isInstanceOfSatisfying(PatientLetterTemplateException.class,
                            ex -> assertThat(ex.problems()).containsExactly(new Problem(Reason.NOT_HTML, "")));
        }
    }

    @Test
    void shouldNeverEchoTemplateText_inAProblemDetail() {
        String longAttr = "x".repeat(200);
        byte[] bytes = ("<!DOCTYPE html><html><body><p " + longAttr + "=\"1\">text</p><x\u00e9>text</x\u00e9></body></html>")
                .getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> parser.parse(bytes))
                .isInstanceOfSatisfying(PatientLetterTemplateException.class, ex -> {
                    assertThat(ex.problems()).hasSize(2);
                    assertThat(ex.problems().get(0)).isEqualTo(new Problem(Reason.UNSUPPORTED_ATTRIBUTE, ""));
                    assertThat(ex.problems().get(1)).isEqualTo(new Problem(Reason.UNSUPPORTED_ELEMENT, ""));
                });
    }

    @Test
    void shouldRefuseTemplate_whenCanonicalEntityExpansionExceedsMaxBytes() {
        byte[] raw = ("<!DOCTYPE html><html><body><p>" + "\u00A0".repeat(190_000) + "</p></body></html>")
                .getBytes(StandardCharsets.UTF_8);
        assertThat(raw.length).isLessThan(PatientLetterTemplateParser.MAX_TEMPLATE_BYTES);
        assertThatThrownBy(() -> parser.parse(raw))
                .isInstanceOfSatisfying(PatientLetterTemplateException.class,
                        ex -> assertThat(ex.problems()).containsExactly(new Problem(Reason.TOO_LARGE, "")));
    }

    @Test
    void shouldDetectHtmlFormat_forValidAndStaleHtmlTemplates() {
        byte[] staleHtml = "<!DOCTYPE html><html><body><p>${retired_token}</p></body></html>"
                .getBytes(StandardCharsets.UTF_8);
        byte[] bareHtmlTag = "  <html><body><p>Hi</p></body></html>".getBytes(StandardCharsets.UTF_8);
        byte[] jrxml = "<jasperReport name=\"FAKE\"/>".getBytes(StandardCharsets.UTF_8);
        byte[] xmlJrxml = "<?xml version=\"1.0\"?><jasperReport name=\"FAKE\"/>".getBytes(StandardCharsets.UTF_8);

        assertThat(PatientLetterTemplateParser.looksLikeHtml(staleHtml)).isTrue();
        assertThat(PatientLetterTemplateParser.looksLikeHtml(bareHtmlTag)).isTrue();
        assertThat(PatientLetterTemplateParser.looksLikeHtml(jrxml)).isFalse();
        assertThat(PatientLetterTemplateParser.looksLikeHtml(xmlJrxml)).isFalse();
        assertThat(PatientLetterTemplateParser.looksLikeHtml(null)).isFalse();
        assertThat(PatientLetterTemplateParser.looksLikeHtml(new byte[0])).isFalse();
        assertThat(PatientLetterTemplateParser.looksLikeHtml(new byte[]{(byte) 0xFF, 0x00})).isFalse();
    }

    @Test
    void shouldRejectNonAsciiKelvinSign_inAttributeAndStyleNames() {
        assertThat(PatientLetterTemplateVocabulary.asciiLowerCase("\u212AColor"))
                .isEqualTo("\u212Acolor");

        byte[] kelvinStyle = "<!DOCTYPE html><html><body><p style=\"\u212Aolor:red\">Hi</p></body></html>"
                .getBytes(StandardCharsets.UTF_8);
        assertThat(parser.accepts(kelvinStyle)).isFalse();
        assertThatThrownBy(() -> parser.parse(kelvinStyle))
                .isInstanceOfSatisfying(PatientLetterTemplateException.class,
                        ex -> assertThat(ex.problems()).extracting(Problem::reason).contains(Reason.UNSUPPORTED_STYLE));

        byte[] kelvinAttr = "<!DOCTYPE html><html><body><p class=\"\u212Acarlos-x\">Hi</p></body></html>"
                .getBytes(StandardCharsets.UTF_8);
        assertThat(parser.accepts(kelvinAttr)).isFalse();
        assertThatThrownBy(() -> parser.parse(kelvinAttr))
                .isInstanceOfSatisfying(PatientLetterTemplateException.class,
                        ex -> assertThat(ex.problems()).extracting(Problem::reason).contains(Reason.UNSUPPORTED_VALUE));
    }
}
