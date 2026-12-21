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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.documentManager;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link DocumentLink}, the Add Link URL allowlist and stored-HTML builder.
 *
 * <p>Regression coverage for GitHub issue #3949: {@code https://} links were rewritten to
 * {@code http://https://...}, and the raw URL was concatenated into an inline
 * {@code window.location='...'} script with no scheme check or quote escaping.</p>
 *
 * @since 2026-09-26
 */
@DisplayName("DocumentLink")
@Tag("unit")
@Tag("document")
class DocumentLinkUnitTest {

    @Nested
    @DisplayName("normalizeUrl")
    class NormalizeUrl {

        @Test
        void shouldKeepHttpsUrl_withoutPrependingHttp() {
            assertThat(DocumentLink.normalizeUrl("https://example.org/path?q=1#frag"))
                    .hasValue("https://example.org/path?q=1#frag");
        }

        @Test
        void shouldKeepHttpUrl_asEntered() {
            assertThat(DocumentLink.normalizeUrl("http://example.org")).hasValue("http://example.org");
        }

        @Test
        void shouldPrependHttps_forSchemelessHost() {
            assertThat(DocumentLink.normalizeUrl("www.example.org/a")).hasValue("https://www.example.org/a");
        }

        @Test
        void shouldPrependHttps_forSchemelessHostWithPort() {
            assertThat(DocumentLink.normalizeUrl("localhost:8080/carlos"))
                    .hasValue("https://localhost:8080/carlos");
        }

        @Test
        void shouldPrependHttpsScheme_forProtocolRelativeUrl() {
            assertThat(DocumentLink.normalizeUrl("//example.org/x")).hasValue("https://example.org/x");
        }

        @Test
        void shouldTrimWhitespace_aroundUrl() {
            assertThat(DocumentLink.normalizeUrl("  https://example.org  \n")).hasValue("https://example.org");
        }

        @Test
        void shouldLowercaseScheme_whenEnteredInUppercase() {
            assertThat(DocumentLink.normalizeUrl("HTTPS://Example.org/Path")).hasValue("https://Example.org/Path");
        }

        @Test
        void shouldPercentEncodeNonAscii_inPath() {
            assertThat(DocumentLink.normalizeUrl("https://example.org/café"))
                    .hasValue("https://example.org/caf%C3%A9");
        }

        @Test
        void shouldPreserveUnicodeSequence_inDecomposedPathAndQuery() {
            assertThat(DocumentLink.normalizeUrl("https://example.org/cafe\u0301?q=e\u0301"))
                    .hasValue("https://example.org/cafe%CC%81?q=e%CC%81");
        }

        @Test
        void shouldKeepExistingEscapes_withoutDoubleEncoding() {
            assertThat(DocumentLink.normalizeUrl("https://example.org/%2F?q=café#résumé"))
                    .hasValue("https://example.org/%2F?q=caf%C3%A9#r%C3%A9sum%C3%A9");
        }

        @ParameterizedTest
        @ValueSource(strings = {"example.org:8443/path", "localhost:8080/carlos", "LoCaLhOsT:8443/Path", "127.0.0.1:443/", "[::1]:443/"})
        void shouldAcceptSchemelessPort_forUnambiguousHost(String url) {
            assertThat(DocumentLink.normalizeUrl(url)).hasValue("https://" + url);
        }

        @Test
        void shouldNormalizeWithoutStackOverflow_whenShorthandHasManyHostLabels() {
            String candidate = "a.".repeat(20_000) + "example.org:8443/path?q=1#fragment";
            assertThat(DocumentLink.normalizeUrl(candidate)).hasValue("https://" + candidate);
        }

        @Test
        void shouldRejectWithoutStackOverflow_whenLongShorthandHasInvalidPort() {
            String candidate = "a.".repeat(20_000) + "example.org:8443x/path";
            assertThat(DocumentLink.normalizeUrl(candidate)).isEmpty();
        }

        @ParameterizedTest
        @ValueSource(strings = {"localhost:443@evil.example", "example.org:443@evil.example", "example.org:",
                "example.org:/path", "example.org:443x/path", "example.org:\u0663/path"})
        void shouldRejectShorthand_whenPortIsMissingOrNotAsciiNumeric(String candidate) {
            assertThat(DocumentLink.normalizeUrl(candidate)).isEmpty();
        }

        @Test
        void shouldAcceptSingleQuote_asLegalUriCharacter() {
            // A single quote is legal in a URI; it is kept here and HTML-encoded on output.
            assertThat(DocumentLink.normalizeUrl("https://example.org/it's")).hasValue("https://example.org/it's");
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "javascript:alert(1)",
                "JavaScript:alert(document.cookie)",
                " javascript:alert(1)",
                "data:text/html,<script>alert(1)</script>",
                "file:///etc/passwd",
                "mailto:someone@example.org",
                "ftp://example.org/file",
                "vbscript:msgbox(1)", "javascript:1", "data:1", "ftp:1", "custom:123", "HTTPS:443"
        })
        void shouldRejectUrl_forNonWebScheme(String url) {
            assertThat(DocumentLink.normalizeUrl(url)).isEmpty();
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "https://example.org/\"onmouseover=\"alert(1)",
                "https://example.org/<script>",
                "https://exa mple.org",
                "Enter Link URL",
                "https://",
                "http:example.org",
                "https:///path-only", "https://:443", "https://user@", "https://user@:80/path",
                "https://example.org:bad/path", "https://example.org:65536/path",
                "https://example.org:-1/path", "https://[::1]:99999/", "https://example.org/\uD800",
                "localho\u017Ft:8443/path", "LOCALHO\u017FT:8443/path", "https://localho\u017Ft/path"
        })
        void shouldRejectUrl_forMalformedOrUnsafeCharacters(String url) {
            assertThat(DocumentLink.normalizeUrl(url)).isEmpty();
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "\t\n"})
        void shouldRejectUrl_forBlankInput(String url) {
            assertThat(DocumentLink.normalizeUrl(url)).isEmpty();
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            "<script type=\"text/javascript\" language=\"Javascript\">\nwindow.location='https://example.org/",
            "<script type=\"text/javascript\" language=\"Javascript\">\nwindow.location='https://example.org/it's'\n</script>"
    })
    void shouldUpgradeLegacyLinkDocument_onlyWhenTheWholeLegacyFormatMatches(String html) {
        assertThat(DocumentLink.upgradeLegacyRedirectHtml(html)).isEmpty();
    }

    /**
     * Add Link once stored {@code window.location='<address>'} with {@code http://} put in front
     * of any address that did not contain it. The browser decoded the string literal and encoded
     * what a URI cannot hold, so those pages must open the same address now, and a page whose
     * address still cannot be opened must say so instead of showing a blank viewer.
     */
    @Nested
    @DisplayName("former Add Link pages")
    class FormerLinkPages {

        private static String formerPage(String literal) {
            return "<script type=\"text/javascript\" language=\"Javascript\">\nwindow.location='" + literal
                    + "'\n</script>";
        }

        static Stream<Arguments> repairableFormerAddresses() {
            return Stream.of(
                    Arguments.of("http://example.org/report?id=1&ready=1", "http://example.org/report?id=1&ready=1"),
                    // The former action put http:// in front of every https:// address (issue #3949).
                    Arguments.of("http://https://example.org/x", "https://example.org/x"),
                    Arguments.of("http://HTTPS://example.org/x", "https://example.org/x"),
                    Arguments.of("http:// https://example.org/x", "https://example.org/x"),
                    Arguments.of("http://https:\\\\example.org\\\\x", "https://example.org/x"),
                    Arguments.of("http://example.org/Shared Documents/Policy 2019.pdf",
                            "http://example.org/Shared%20Documents/Policy%202019.pdf"),
                    Arguments.of("http://example.org/p?q=a b&r=\"x\"<y>|{z}^`",
                            "http://example.org/p?q=a%20b&r=%22x%22%3Cy%3E%7C%7Bz%7D%5E%60"),
                    Arguments.of("http://example.org/50%off/a%20b", "http://example.org/50%25off/a%20b"),
                    Arguments.of("http://example.org/a#b#c", "http://example.org/a#b%23c"),
                    Arguments.of("http://example.org/a[1]?b=[2]", "http://example.org/a%5B1%5D?b=[2]"),
                    Arguments.of("http://example.org/a\u00a0b\u00e9", "http://example.org/a%C2%A0b%C3%A9"),
                    Arguments.of("  http://example.org/x  ", "http://example.org/x"),
                    // The stored text is the body of a JavaScript string: the browser decoded its escapes.
                    Arguments.of("http://example.org\\\\docs\\\\a.pdf", "http://example.org/docs/a.pdf"),
                    Arguments.of("http://example.org/it\\'s", "http://example.org/it's"),
                    Arguments.of("http://example.org/caf\\u00e9\\x21\\u{1F600}", "http://example.org/caf%C3%A9!%F0%9F%98%80"),
                    Arguments.of("http://exa\\tmple.org/\\p", "http://example.org/p"),
                    Arguments.of("www.example.org/?u=http://other.example", "https://www.example.org/?u=http://other.example"));
        }

        @ParameterizedTest
        @MethodSource("repairableFormerAddresses")
        void shouldRedirectToTheAddressTheBrowserOpened_forAFormerLinkPage(String literal, String expected) {
            String upgraded = DocumentLink.upgradeLegacyRedirectHtml(formerPage(literal)).orElseThrow();

            assertThat(upgraded).isEqualTo(DocumentLink.toRedirectHtml(expected));
            assertThat(DocumentLink.isGeneratedRedirectHtml(upgraded)).isTrue();
        }

        /** Every escape the former script's string literal could hold, read as the browser read it. */
        static Stream<Arguments> escapedFormerAddresses() {
            return Stream.of(
                    // Control characters the browser kept in the path it percent-encoded...
                    Arguments.of("http://example.org/a\\bb\\fc\\vd", "http://example.org/a%08b%0Cc%0Bd"),
                    Arguments.of("http://example.org/a\\0b\\0/c", "http://example.org/a%00b%00/c"),
                    // ...tabs and line breaks it dropped, and a trailing control it trimmed.
                    Arguments.of("http://example.org/a\\nb\\rc\\td", "http://example.org/abcd"),
                    Arguments.of("http://example.org/a\\0", "http://example.org/a"),
                    // A backslash before a line break continued the literal on the next line.
                    Arguments.of("http://example.org/a\\\nb", "http://example.org/ab"),
                    Arguments.of("http://example.org/a\\\r\nb", "http://example.org/ab"),
                    Arguments.of("http://example.org/a\\\rb", "http://example.org/ab"),
                    Arguments.of("http://example.org/a\\\r", "http://example.org/a"),
                    Arguments.of("http://example.org/a\\" + " " + "b\\" + " " + "c", "http://example.org/abc"),
                    // After the path, a question mark is query text and a backslash is not a slash.
                    Arguments.of("http://example.org/p?a=1?b=\\\\c", "http://example.org/p?a=1?b=%5Cc"),
                    // A scheme-relative address keeps its host.
                    Arguments.of("//example.org/a b", "https://example.org/a%20b"));
        }

        @ParameterizedTest
        @MethodSource("escapedFormerAddresses")
        void shouldDecodeEveryStringEscape_asTheFormerScriptDid(String literal, String expected) {
            assertThat(DocumentLink.upgradeLegacyRedirectHtml(formerPage(literal)))
                    .contains(DocumentLink.toRedirectHtml(expected));
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "http://exa mple.org/x", "http://javascript:alert(1)", "javascript:alert(1)", "mailto:a@example.org",
                // No address at all.
                "", "   ",
                // An unescaped quote, line break or a dangling backslash: the former script never ran.
                "http://example.org/it's", "http://example.org/\\", "http://example.org/a\nb", "http://example.org/a\rb",
                // Escapes that are not decoded here or name no character.
                "http://example.org/\\101", "http://example.org/\\01", "http://example.org/\\x4",
                "http://example.org/\\x٤١", "http://example.org/\\uD800", "http://example.org/\\u",
                "http://example.org/\\u12G4", "http://example.org/\\u{41", "http://example.org/\\u{110000}",
                "http://example.org/\\u{}",
                // Longer than any code point, including one a 32-bit wraparound would read as "A".
                "http://example.org/\\u{FFFFFFFFFFFFFFFFFFFF}", "http://example.org/\\u{100000041}"
        })
        void shouldGiveNoRedirect_whenTheFormerAddressIsNotAnAcceptableWebLink(String literal) {
            assertThat(DocumentLink.upgradeLegacyRedirectHtml(formerPage(literal))).isEmpty();
        }

        @Test
        void shouldGiveNothing_whenThePageIsShorterThanTheFormerFormat() {
            // The prefix's closing quote doubles as the suffix's opening quote.
            String overlapping = "<script type=\"text/javascript\" language=\"Javascript\">\nwindow.location='\n</script>";

            assertThat(DocumentLink.upgradeLegacyRedirectHtml(overlapping)).isEmpty();
            assertThat(DocumentLink.legacyLinkNoticeHtml(overlapping, "message")).isEmpty();
        }

        @Test
        void shouldShowTheSavedAddressAsText_whenTheFormerAddressCannotBeOpened() {
            String page = DocumentLink.legacyLinkNoticeHtml(formerPage("http://exa mple.org/<b>\\u0026"),
                    "Cannot open <this> link:").orElseThrow();

            assertThat(page)
                    .contains("<p>Cannot open &lt;this&gt; link:</p>")
                    .contains("<code>http://exa mple.org/&lt;b&gt;&amp;</code>")
                    .doesNotContainIgnoringCase("<script")
                    .doesNotContain("href=", "http-equiv");
        }

        @Test
        void shouldShowTheStoredText_whenTheFormerScriptCouldNotHaveRun() {
            assertThat(DocumentLink.legacyLinkNoticeHtml(formerPage("https://example.org/it's\\"), "message"))
                    .hasValueSatisfying(page -> assertThat(page).contains("<code>https://example.org/it's\\</code>"));
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"<p>Clinic hours</p>",
                "<html><body><script>window.location='https://example.org/'</script></body></html>"})
        void shouldGiveNoNotice_forAnythingButAFormerLinkPage(String html) {
            assertThat(DocumentLink.legacyLinkNoticeHtml(html, "message")).isEmpty();
        }
    }

    @Nested
    @DisplayName("toRedirectHtml")
    class ToRedirectHtml {

        @Test
        void shouldEmitMetaRefreshAndAnchor_withoutInlineScript() {
            String html = DocumentLink.toRedirectHtml("https://example.org/a?b=1&c=2");

            assertThat(html)
                    .contains("<meta http-equiv=\"refresh\" content=\"0; url=https://example.org/a?b=1&amp;c=2\">")
                    .contains("<a href=\"https://example.org/a?b=1&amp;c=2\" rel=\"noopener noreferrer\">")
                    .contains("<meta name=\"referrer\" content=\"no-referrer\">")
                    .doesNotContainIgnoringCase("<script")
                    .doesNotContain("window.location");
        }

        @Test
        void shouldEncodeQuotes_whenUrlContainsSingleQuote() {
            String html = DocumentLink.toRedirectHtml(DocumentLink.normalizeUrl("https://example.org/it's").orElseThrow());

            // Both attribute contexts are encoded; a quote in the anchor's text content is inert.
            assertThat(html)
                    .contains("url=https://example.org/it&#39;s\"")
                    .contains("href=\"https://example.org/it&#39;s\"")
                    .doesNotContain("url=https://example.org/it's")
                    .doesNotContain("href=\"https://example.org/it's");
        }

        @Test
        void shouldRecognizeOnlyUnmodifiedRedirectHtml_whenVerifyingStoredDocxml() {
            String withQuery = DocumentLink.toRedirectHtml("https://example.org/a?b=1&c=2");
            String withQuote = DocumentLink.toRedirectHtml("https://example.org/it's");
            String truncated = withQuery.substring(0, withQuery.indexOf("\">\n</head>"));
            String jsScheme = withQuery.replace("https://example.org/a?b=1&amp;c=2", "javascript:alert(1)");

            assertThat(DocumentLink.isGeneratedRedirectHtml(withQuery)).isTrue();
            assertThat(DocumentLink.isGeneratedRedirectHtml(withQuote)).isTrue();
            assertThat(DocumentLink.isGeneratedRedirectHtml(withQuery + "<script>alert(1)</script>")).isFalse();
            assertThat(DocumentLink.isGeneratedRedirectHtml(truncated)).isFalse();
            assertThat(DocumentLink.isGeneratedRedirectHtml(jsScheme)).isFalse();
            assertThat(DocumentLink.isGeneratedRedirectHtml("<html><body><script>alert(1)</script></body></html>")).isFalse();
            assertThat(DocumentLink.isGeneratedRedirectHtml(null)).isFalse();
        }
    }

    @Nested
    @DisplayName("isStoredLinkFileName")
    class IsStoredLinkFileName {

        @ParameterizedTest
        @ValueSource(strings = {"link", "20261207161206link", "19991231235959link"})
        void shouldRecognizeAddLinkName_withOrWithoutTheSaveTimestamp(String filename) {
            assertThat(DocumentLink.isStoredLinkFileName(filename)).isTrue();
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"html", "20261207161206html", "20261207161206link.html", "x20261207161206link",
                "2026120716link", "202612071612060link", "20261207161206LINK", "link\n", " link"})
        void shouldRefuseOtherNames_forEveryNameAddLinkDoesNotStore(String filename) {
            assertThat(DocumentLink.isStoredLinkFileName(filename)).isFalse();
        }
    }
}
