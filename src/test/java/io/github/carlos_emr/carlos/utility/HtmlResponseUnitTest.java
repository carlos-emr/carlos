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
package io.github.carlos_emr.carlos.utility;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link HtmlResponse}.
 */
@DisplayName("HtmlResponse Unit Tests")
@Tag("unit")
class HtmlResponseUnitTest {

    @Test
    @DisplayName("should resolve declared charset when content type includes charset")
    void shouldResolveDeclaredCharset_whenContentTypeIncludesCharset() {
        assertThat(HtmlResponse.resolveCharset("text/html; charset=ISO-8859-1"))
                .isEqualTo(StandardCharsets.ISO_8859_1);
    }

    @Test
    @DisplayName("should resolve quoted charset when content type quotes charset")
    void shouldResolveQuotedCharset_whenContentTypeQuotesCharset() {
        assertThat(HtmlResponse.resolveCharset("text/html; charset=\"windows-1252\""))
                .isEqualTo(Charset.forName("windows-1252"));
    }

    @Test
    @DisplayName("should default to UTF-8 when content type omits charset")
    void shouldDefaultToUtf8_whenContentTypeOmitsCharset() {
        assertThat(HtmlResponse.resolveCharset("text/html"))
                .isEqualTo(StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("should ignore quoted semicolons when resolving charset")
    void shouldIgnoreQuotedSemicolons_whenResolvingCharset() {
        assertThat(HtmlResponse.resolveCharset("text/html; title=\"a;b\"; charset=ISO-8859-1"))
                .isEqualTo(StandardCharsets.ISO_8859_1);
    }

    @Nested
    @DisplayName("decodeStoredHtml")
    class DecodeStoredHtml {

        private static final Charset WINDOWS_1252 = Charset.forName("windows-1252");

        @Test
        @DisplayName("should decode as UTF-8 when a bare content type holds valid UTF-8")
        void shouldDecodeUtf8_whenBareContentTypeHoldsValidUtf8() {
            byte[] html = "<p>Ren\u00e9e \u2014 37\u00b0C</p>".getBytes(StandardCharsets.UTF_8);

            assertThat(HtmlResponse.decodeStoredHtml("text/html", html)).isEqualTo("<p>Ren\u00e9e \u2014 37\u00b0C</p>");
        }

        @Test
        @DisplayName("should fall back to windows-1252 when bytes are not valid UTF-8")
        void shouldFallBackToWindows1252_whenBytesAreNotValidUtf8() {
            byte[] html = "<p>Ren\u00e9e \u2014 37\u00b0C 5\u00b5g</p>".getBytes(WINDOWS_1252);

            assertThat(HtmlResponse.decodeStoredHtml(null, html)).isEqualTo("<p>Ren\u00e9e \u2014 37\u00b0C 5\u00b5g</p>");
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "<meta charset=\"iso-8859-1\">",
                "<META CHARSET=latin1>",
                "<meta http-equiv=\"Content-Type\" content=\"text/html; charset=windows-1252\">"})
        @DisplayName("should honour a meta charset when the content type declares none")
        void shouldHonourMetaCharset_whenContentTypeDeclaresNone(String meta) {
            // 0x80 is the euro sign in windows-1252, which browsers use for an ISO-8859-1 label.
            byte[] html = ("<html><head>" + meta + "</head><body>Ren\u00e9e \u20ac</body></html>").getBytes(WINDOWS_1252);

            assertThat(HtmlResponse.decodeStoredHtml("text/html", html)).endsWith("<body>Ren\u00e9e \u20ac</body></html>");
        }

        @Test
        @DisplayName("should prefer the content type charset to a meta charset")
        void shouldPreferContentTypeCharset_toMetaCharset() {
            byte[] html = "<meta charset=\"windows-1252\"><p>Ren\u00e9e</p>".getBytes(StandardCharsets.UTF_8);

            assertThat(HtmlResponse.decodeStoredHtml("text/html; charset=UTF-8", html)).endsWith("<p>Ren\u00e9e</p>");
        }

        @ParameterizedTest
        @ValueSource(strings = {"ISO-8859-1", "us-ascii"})
        @DisplayName("should read an ISO-8859-1 or US-ASCII content type charset as windows-1252")
        void shouldReadLatin1OrAsciiContentType_asWindows1252(String label) {
            byte[] html = "<p>\u20ac</p>".getBytes(WINDOWS_1252);

            assertThat(HtmlResponse.decodeStoredHtml("text/html; charset=" + label, html)).isEqualTo("<p>\u20ac</p>");
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "   "})
        @DisplayName("should sniff when the stored content type is blank")
        void shouldSniff_whenStoredContentTypeIsBlank(String contentType) {
            byte[] html = "<p>Ren\u00e9e</p>".getBytes(WINDOWS_1252);

            assertThat(HtmlResponse.decodeStoredHtml(contentType, html)).isEqualTo("<p>Ren\u00e9e</p>");
        }

        @Test
        @DisplayName("should decode a document shorter than any byte order mark")
        void shouldDecodeDocument_whenShorterThanAnyByteOrderMark() {
            assertThat(HtmlResponse.decodeStoredHtml("text/html", new byte[] {'a'})).isEqualTo("a");
        }

        @Test
        @DisplayName("should let a byte order mark win and drop it from the text")
        void shouldLetByteOrderMarkWin_andDropIt() {
            byte[] body = "<p>Ren\u00e9e</p>".getBytes(StandardCharsets.UTF_8);
            byte[] html = new byte[body.length + 3];
            html[0] = (byte) 0xEF;
            html[1] = (byte) 0xBB;
            html[2] = (byte) 0xBF;
            System.arraycopy(body, 0, html, 3, body.length);

            assertThat(HtmlResponse.decodeStoredHtml("text/html; charset=windows-1252", html)).isEqualTo("<p>Ren\u00e9e</p>");
        }

        @ParameterizedTest
        @ValueSource(strings = {"UTF-16BE", "UTF-16LE"})
        @DisplayName("should decode UTF-16 when the document starts with its byte order mark")
        void shouldDecodeUtf16_whenDocumentStartsWithItsByteOrderMark(String charsetName) {
            Charset charset = Charset.forName(charsetName);
            byte[] bom = "\uFEFF".getBytes(charset);
            byte[] body = "<p>Ren\u00e9e</p>".getBytes(charset);
            byte[] html = new byte[bom.length + body.length];
            System.arraycopy(bom, 0, html, 0, bom.length);
            System.arraycopy(body, 0, html, bom.length, body.length);

            assertThat(HtmlResponse.decodeStoredHtml("text/html", html)).isEqualTo("<p>Ren\u00e9e</p>");
        }

        @ParameterizedTest
        @ValueSource(strings = {"utf-16", "UTF-16BE", "utf-16le"})
        @DisplayName("should read a UTF-16 meta charset as UTF-8")
        void shouldReadUtf16MetaCharset_asUtf8(String label) {
            byte[] html = ("<meta charset=\"" + label + "\"><p>Ren\u00e9e</p>").getBytes(StandardCharsets.UTF_8);

            assertThat(HtmlResponse.decodeStoredHtml("text/html", html)).endsWith("<p>Ren\u00e9e</p>");
        }

        @ParameterizedTest
        @ValueSource(strings = {"text/html; charset=not-a-charset", "text/html; charset=bad charset", "text/html; charset=\"\""})
        @DisplayName("should sniff when the content type charset is unusable")
        void shouldSniff_whenContentTypeCharsetIsUnusable(String contentType) {
            byte[] html = "<p>Ren\u00e9e</p>".getBytes(WINDOWS_1252);

            assertThat(HtmlResponse.decodeStoredHtml(contentType, html)).isEqualTo("<p>Ren\u00e9e</p>");
        }

        @ParameterizedTest
        @ValueSource(strings = {"<meta charset=\"no-such-charset\">", "<meta charset=\"bad:name\">"})
        @DisplayName("should ignore a meta charset that names no known charset")
        void shouldIgnoreMetaCharset_whenItNamesNoKnownCharset(String meta) {
            byte[] html = (meta + "<p>Ren\u00e9e</p>").getBytes(WINDOWS_1252);

            assertThat(HtmlResponse.decodeStoredHtml("text/html", html)).endsWith("<p>Ren\u00e9e</p>");
        }

        @Test
        @DisplayName("should not look for a meta charset past the standard prescan window")
        void shouldNotLookForMetaCharset_pastPrescanWindow() {
            String late = "<!--" + "x".repeat(1100) + "--><meta charset=\"windows-1252\"><p>caf\u00e9</p>";
            byte[] html = late.getBytes(StandardCharsets.UTF_8);

            assertThat(HtmlResponse.decodeStoredHtml("text/html", html)).isEqualTo(late);
        }

        @Test
        @DisplayName("should return empty text when there are no bytes")
        void shouldReturnEmptyText_whenThereAreNoBytes() {
            assertThat(HtmlResponse.decodeStoredHtml("text/html", null)).isEmpty();
            assertThat(HtmlResponse.decodeStoredHtml("text/html", new byte[0])).isEmpty();
        }
    }

    @Test
    @DisplayName("should write byte content with declared charset")
    void shouldWriteByteContent_withDeclaredCharset() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        byte[] html = "<html><body>café</body></html>".getBytes(StandardCharsets.ISO_8859_1);

        HtmlResponse.writeStoredHtml(response, "text/html; charset=ISO-8859-1", html);

        assertThat(response.getCharacterEncoding()).isEqualTo(StandardCharsets.ISO_8859_1.name());
        assertThat(response.getContentAsString(StandardCharsets.ISO_8859_1))
                .isEqualTo("<html><body>café</body></html>");
    }

    @Test
    @DisplayName("should write stream content with declared charset")
    void shouldWriteStreamContent_withDeclaredCharset() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        byte[] html = "<html><body>déjà vu</body></html>".getBytes(StandardCharsets.ISO_8859_1);

        HtmlResponse.writeStoredHtml(
                response,
                "text/html; charset=ISO-8859-1",
                new ByteArrayInputStream(html));

        assertThat(response.getCharacterEncoding()).isEqualTo(StandardCharsets.ISO_8859_1.name());
        assertThat(response.getContentAsString(StandardCharsets.ISO_8859_1))
                .isEqualTo("<html><body>déjà vu</body></html>");
    }

    @Test
    @DisplayName("should leave stream open when writing stream content")
    void shouldLeaveStreamOpen_whenWritingStreamContent() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        CloseTrackingInputStream html = new CloseTrackingInputStream(
                "<html><body>owned by caller</body></html>".getBytes(StandardCharsets.UTF_8));

        HtmlResponse.writeStoredHtml(response, "text/html; charset=UTF-8", html);

        assertThat(html.isClosed()).isFalse();
        html.close();
        assertThat(html.isClosed()).isTrue();
    }

    @Test
    @DisplayName("should replace invalid charset header with fallback charset")
    void shouldReplaceInvalidCharsetHeader_withFallbackCharset() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        byte[] html = "<html><body>fallback</body></html>".getBytes(StandardCharsets.UTF_8);

        HtmlResponse.writeStoredHtml(response, "text/html; charset=not-a-charset", html);

        assertThat(response.getContentType()).isEqualTo("text/html;charset=UTF-8");
        assertThat(response.getCharacterEncoding()).isEqualTo(StandardCharsets.UTF_8.name());
        assertThat(response.getContentAsString()).isEqualTo("<html><body>fallback</body></html>");
    }

    @Test
    @DisplayName("should replace malformed charset header with fallback charset")
    void shouldReplaceMalformedCharsetHeader_withFallbackCharset() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        HtmlResponse.writeStoredHtml(response, "text/html; charset=bad charset", "<html></html>");

        assertThat(response.getContentType()).isEqualTo("text/html;charset=UTF-8");
        assertThat(response.getCharacterEncoding()).isEqualTo(StandardCharsets.UTF_8.name());
    }

    @Test
    @DisplayName("should default content type when content type is null")
    void shouldDefaultContentType_whenContentTypeIsNull() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        String result = HtmlResponse.of(null, "<html><body>default</body></html>").writeTo(response);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getContentType()).isEqualTo("text/html;charset=UTF-8");
        assertThat(response.getContentAsString()).isEqualTo("<html><body>default</body></html>");
    }

    @Test
    @DisplayName("should preserve writer-backed response when body is null")
    void shouldPreserveWriterBackedResponse_whenBodyIsNull() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        String result = HtmlResponse.of("text/html", (byte[]) null).writeTo(response);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getContentType()).isEqualTo("text/html;charset=UTF-8");
        assertThat(response.getContentAsString()).isEmpty();
    }

    private static final class CloseTrackingInputStream extends ByteArrayInputStream {
        private boolean closed;

        private CloseTrackingInputStream(byte[] buf) {
            super(buf);
        }

        private boolean isClosed() {
            return closed;
        }

        @Override
        public void close() throws IOException {
            closed = true;
            super.close();
        }
    }
}
