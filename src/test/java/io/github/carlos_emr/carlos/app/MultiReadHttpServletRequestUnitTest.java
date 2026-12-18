/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.app;

import io.github.carlos_emr.carlos.app.MultiReadHttpServletRequest.ExposedByteArrayOutputStream;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import org.apache.logging.log4j.Level;
import org.apache.tomcat.util.http.fileupload.disk.DiskFileItemFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.Part;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.withSettings;

/**
 * Unit tests for {@link MultiReadHttpServletRequest}.
 *
 * <p>Tests the {@link ExposedByteArrayOutputStream} freeze semantics, the
 * {@code parseMultipartFormFields} parser with oversized buffers, and the
 * zero-copy {@code CachedServletInputStream} behavior.</p>
 *
 * @since 2026-04-02
 */
@Tag("unit")
@DisplayName("MultiReadHttpServletRequest")
class MultiReadHttpServletRequestUnitTest {

    // ------------------------------------------------------------------
    // ExposedByteArrayOutputStream
    // ------------------------------------------------------------------

    /**
     * Tests the freeze/read lifecycle of {@link ExposedByteArrayOutputStream}.
     *
     * <p>Verifies that all write methods are allowed before freeze and rejected after,
     * all read methods require frozen state, and copy-producing methods
     * ({@code toByteArray}, parameterized {@code toString} variants) are unconditionally
     * disabled, while the no-arg {@code toString()} returns a safe diagnostic descriptor
     * without exposing buffer contents.</p>
     */
    @Nested
    @DisplayName("ExposedByteArrayOutputStream")
    class ExposedByteArrayOutputStreamTest {

        @Test
        @DisplayName("should allow writes before freeze")
        void shouldAllowWrites_beforeFreeze() {
            ExposedByteArrayOutputStream stream = new ExposedByteArrayOutputStream();
            stream.write(65); // 'A'
            stream.write(new byte[]{66, 67}, 0, 2); // 'B', 'C'
            stream.writeBytes(new byte[]{68}); // 'D'

            stream.freeze();
            assertThat(stream.getCount()).isEqualTo(4);
            byte[] buf = stream.getBuffer();
            assertThat(buf[0]).isEqualTo((byte) 'A');
            assertThat(buf[1]).isEqualTo((byte) 'B');
            assertThat(buf[2]).isEqualTo((byte) 'C');
            assertThat(buf[3]).isEqualTo((byte) 'D');
        }

        @Test
        @DisplayName("should allow write(byte[]) before freeze and reject after")
        void shouldAllowWriteByteArray_beforeFreezeAndRejectAfter() throws IOException {
            ExposedByteArrayOutputStream stream = new ExposedByteArrayOutputStream();
            byte[] data = new byte[]{65, 66, 67}; // 'A', 'B', 'C'
            stream.write(data);

            stream.freeze();
            assertThat(stream.getCount()).isEqualTo(3);
            assertThat(stream.getBuffer()[0]).isEqualTo((byte) 'A');

            assertThatThrownBy(() -> stream.write(new byte[]{68}))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("frozen");
        }

        @Test
        @DisplayName("should return same buffer reference on repeated getBuffer() calls")
        void shouldReturnSameBufferReference_onRepeatedGetBufferCalls() {
            ExposedByteArrayOutputStream stream = new ExposedByteArrayOutputStream();
            stream.write(65);
            stream.freeze();

            byte[] first = stream.getBuffer();
            byte[] second = stream.getBuffer();
            assertThat(first).isSameAs(second);
        }

        @Test
        @DisplayName("should throw on write(int) after freeze")
        void shouldThrow_onWriteIntAfterFreeze() {
            ExposedByteArrayOutputStream stream = new ExposedByteArrayOutputStream();
            stream.freeze();

            assertThatThrownBy(() -> stream.write(65))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("frozen");
        }

        @Test
        @DisplayName("should throw on write(byte[],int,int) after freeze")
        void shouldThrow_onWriteArrayAfterFreeze() {
            ExposedByteArrayOutputStream stream = new ExposedByteArrayOutputStream();
            stream.freeze();

            assertThatThrownBy(() -> stream.write(new byte[]{1, 2}, 0, 2))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("frozen");
        }

        @Test
        @DisplayName("should throw on writeBytes(byte[]) after freeze")
        void shouldThrow_onWriteBytesAfterFreeze() {
            ExposedByteArrayOutputStream stream = new ExposedByteArrayOutputStream();
            stream.freeze();

            assertThatThrownBy(() -> stream.writeBytes(new byte[]{1}))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("frozen");
        }

        @Test
        @DisplayName("should throw on reset() after freeze")
        void shouldThrow_onResetAfterFreeze() {
            ExposedByteArrayOutputStream stream = new ExposedByteArrayOutputStream();
            stream.write(65);
            stream.freeze();

            assertThatThrownBy(() -> stream.reset())
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("frozen");
        }

        @Test
        @DisplayName("should throw on toByteArray()")
        void shouldThrow_onToByteArray() {
            ExposedByteArrayOutputStream stream = new ExposedByteArrayOutputStream();
            stream.write(65);

            assertThatThrownBy(() -> stream.toByteArray())
                    .isInstanceOf(UnsupportedOperationException.class)
                    .hasMessageContaining("getBuffer()");
        }

        @Test
        @DisplayName("should throw on getBuffer() before freeze")
        void shouldThrow_onGetBufferBeforeFreeze() {
            ExposedByteArrayOutputStream stream = new ExposedByteArrayOutputStream();
            stream.write(65);

            assertThatThrownBy(() -> stream.getBuffer())
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("frozen");
        }

        @Test
        @DisplayName("should throw on getCount() before freeze")
        void shouldThrow_onGetCountBeforeFreeze() {
            ExposedByteArrayOutputStream stream = new ExposedByteArrayOutputStream();
            stream.write(65);

            assertThatThrownBy(() -> stream.getCount())
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("frozen");
        }

        @Test
        @DisplayName("should return buffer larger than count after freeze")
        void shouldReturnBufferLargerThanCount_afterFreeze() {
            ExposedByteArrayOutputStream stream = new ExposedByteArrayOutputStream();
            // Write enough to trigger at least one buffer growth
            byte[] data = "Hello".getBytes(StandardCharsets.UTF_8);
            stream.write(data, 0, data.length);
            stream.freeze();

            assertThat(stream.getCount()).isEqualTo(data.length);
            // Internal buffer is typically over-allocated (default initial size is 32)
            assertThat(stream.getBuffer().length).isGreaterThanOrEqualTo(stream.getCount());
        }

        @Test
        @DisplayName("should return correct data via ByteArrayInputStream after freeze")
        void shouldReturnCorrectData_viaByteArrayInputStreamAfterFreeze() throws Exception {
            ExposedByteArrayOutputStream stream = new ExposedByteArrayOutputStream();
            byte[] data = "test body content".getBytes(StandardCharsets.UTF_8);
            stream.write(data, 0, data.length);
            stream.freeze();

            // Simulate CachedServletInputStream's zero-copy read
            ByteArrayInputStream in = new ByteArrayInputStream(
                    stream.getBuffer(), 0, stream.getCount());

            byte[] result = in.readAllBytes();
            assertThat(result).isEqualTo(data);
        }

        // writeTo() tests

        @Test
        @DisplayName("should throw on writeTo() before freeze")
        void shouldThrow_onWriteToBeforeFreeze() {
            ExposedByteArrayOutputStream stream = new ExposedByteArrayOutputStream();
            stream.write(65);
            ByteArrayOutputStream target = new ByteArrayOutputStream();

            assertThatThrownBy(() -> stream.writeTo(target))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("frozen");
        }

        @Test
        @DisplayName("should write correct data via writeTo() after freeze")
        void shouldWriteCorrectData_viaWriteToAfterFreeze() throws Exception {
            ExposedByteArrayOutputStream stream = new ExposedByteArrayOutputStream();
            byte[] data = "writeTo test".getBytes(StandardCharsets.UTF_8);
            stream.write(data, 0, data.length);
            stream.freeze();

            ByteArrayOutputStream target = new ByteArrayOutputStream();
            stream.writeTo(target);

            assertThat(target.toByteArray()).isEqualTo(data);
        }

        // size() tests

        @Test
        @DisplayName("should throw on size() before freeze")
        void shouldThrow_onSizeBeforeFreeze() {
            ExposedByteArrayOutputStream stream = new ExposedByteArrayOutputStream();
            stream.write(65);

            assertThatThrownBy(() -> stream.size())
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("frozen");
        }

        @Test
        @DisplayName("should return count via size() after freeze")
        void shouldReturnCount_viaSizeAfterFreeze() {
            ExposedByteArrayOutputStream stream = new ExposedByteArrayOutputStream();
            byte[] data = "size test".getBytes(StandardCharsets.UTF_8);
            stream.write(data, 0, data.length);
            stream.freeze();

            assertThat(stream.size()).isEqualTo(data.length);
            assertThat(stream.size()).isEqualTo(stream.getCount());
        }

        // toString() tests

        @Test
        @DisplayName("should return safe descriptor from toString()")
        void shouldReturnSafeDescriptor_fromToString() {
            ExposedByteArrayOutputStream stream = new ExposedByteArrayOutputStream();
            assertThat(stream.toString()).contains("frozen=false", "count=?");

            stream.write(65);
            stream.freeze();
            assertThat(stream.toString()).contains("frozen=true", "count=1");
        }

        @Test
        @DisplayName("should throw on toString(String)")
        void shouldThrow_onToStringWithCharsetName() {
            ExposedByteArrayOutputStream stream = new ExposedByteArrayOutputStream();

            assertThatThrownBy(() -> stream.toString("UTF-8"))
                    .isInstanceOf(UnsupportedOperationException.class);
        }

        @Test
        @DisplayName("should throw on toString(Charset)")
        void shouldThrow_onToStringWithCharset() {
            ExposedByteArrayOutputStream stream = new ExposedByteArrayOutputStream();

            assertThatThrownBy(() -> stream.toString(StandardCharsets.UTF_8))
                    .isInstanceOf(UnsupportedOperationException.class);
        }

        @SuppressWarnings("deprecation")
        @Test
        @DisplayName("should throw on toString(int)")
        void shouldThrow_onToStringWithHiByte() {
            ExposedByteArrayOutputStream stream = new ExposedByteArrayOutputStream();

            assertThatThrownBy(() -> stream.toString(0))
                    .isInstanceOf(UnsupportedOperationException.class);
        }
    }

    // ------------------------------------------------------------------
    // parseMultipartFormFields
    // ------------------------------------------------------------------

    /**
     * Tests the {@code parseMultipartFormFields} parser for general correctness
     * and specifically the {@code bodyLength} parameter that limits parsing to
     * valid bytes within an over-allocated buffer (the zero-copy contract).
     */
    @Nested
    @DisplayName("parseMultipartFormFields")
    class ParseMultipartFormFieldsTest {

        private static final String BOUNDARY = "----WebKitFormBoundary7MA4YWxkTrZu0gW";
        private static final String CONTENT_TYPE = "multipart/form-data; boundary=" + BOUNDARY;

        private byte[] buildMultipartBody(String... nameValuePairs) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < nameValuePairs.length; i += 2) {
                sb.append("--").append(BOUNDARY).append("\r\n");
                sb.append("Content-Disposition: form-data; name=\"")
                  .append(nameValuePairs[i]).append("\"\r\n");
                sb.append("\r\n");
                sb.append(nameValuePairs[i + 1]).append("\r\n");
            }
            sb.append("--").append(BOUNDARY).append("--\r\n");
            return sb.toString().getBytes(StandardCharsets.ISO_8859_1);
        }

        @Test
        @DisplayName("should parse single text field")
        void shouldParseSingleTextField() {
            byte[] body = buildMultipartBody("OWASP-CSRFTOKEN", "abc123");

            Map<String, List<String>> result = MultiReadHttpServletRequest
                    .parseMultipartFormFields(body, body.length, CONTENT_TYPE);

            assertThat(result).containsKey("OWASP-CSRFTOKEN");
            assertThat(result.get("OWASP-CSRFTOKEN")).containsExactly("abc123");
        }

        @Test
        @DisplayName("should parse multiple text fields")
        void shouldParseMultipleTextFields() {
            byte[] body = buildMultipartBody(
                    "token", "csrf-value",
                    "name", "test-user");

            Map<String, List<String>> result = MultiReadHttpServletRequest
                    .parseMultipartFormFields(body, body.length, CONTENT_TYPE);

            assertThat(result).hasSize(2);
            assertThat(result.get("token")).containsExactly("csrf-value");
            assertThat(result.get("name")).containsExactly("test-user");
        }

        @Test
        @DisplayName("should ignore garbage bytes beyond bodyLength in oversized buffer")
        void shouldIgnoreGarbageBytes_beyondBodyLengthInOversizedBuffer() {
            byte[] validBody = buildMultipartBody("field1", "value1");
            int validLength = validBody.length;

            // Create an oversized buffer with a fake boundary and field after the valid data
            byte[] garbageField = buildMultipartBody("phantom", "should-not-appear");
            byte[] oversizedBuffer = new byte[validLength + garbageField.length + 100];
            System.arraycopy(validBody, 0, oversizedBuffer, 0, validLength);
            System.arraycopy(garbageField, 0, oversizedBuffer, validLength, garbageField.length);

            Map<String, List<String>> result = MultiReadHttpServletRequest
                    .parseMultipartFormFields(oversizedBuffer, validLength, CONTENT_TYPE);

            assertThat(result).containsOnlyKeys("field1");
            assertThat(result.get("field1")).containsExactly("value1");
            assertThat(result).doesNotContainKey("phantom");
        }

        @Test
        @DisplayName("should return empty map when bodyLength is zero")
        void shouldReturnEmptyMap_whenBodyLengthIsZero() {
            byte[] body = buildMultipartBody("field", "value");

            Map<String, List<String>> result = MultiReadHttpServletRequest
                    .parseMultipartFormFields(body, 0, CONTENT_TYPE);

            assertThat(result).isEmpty();
        }

        @Test
        @DisplayName("should return empty map for missing boundary")
        void shouldReturnEmptyMap_forMissingBoundary() {
            byte[] body = buildMultipartBody("field", "value");

            Map<String, List<String>> result = MultiReadHttpServletRequest
                    .parseMultipartFormFields(body, body.length, "multipart/form-data");

            assertThat(result).isEmpty();
        }

        @Test
        @DisplayName("should skip file upload parts")
        void shouldSkipFileUploadParts() {
            StringBuilder sb = new StringBuilder();
            // Text field
            sb.append("--").append(BOUNDARY).append("\r\n");
            sb.append("Content-Disposition: form-data; name=\"token\"\r\n");
            sb.append("\r\n");
            sb.append("csrf123\r\n");
            // File field
            sb.append("--").append(BOUNDARY).append("\r\n");
            sb.append("Content-Disposition: form-data; name=\"file\"; filename=\"test.pdf\"\r\n");
            sb.append("Content-Type: application/pdf\r\n");
            sb.append("\r\n");
            sb.append("fake-pdf-content\r\n");
            // Close
            sb.append("--").append(BOUNDARY).append("--\r\n");

            byte[] body = sb.toString().getBytes(StandardCharsets.ISO_8859_1);

            Map<String, List<String>> result = MultiReadHttpServletRequest
                    .parseMultipartFormFields(body, body.length, CONTENT_TYPE);

            assertThat(result).containsOnlyKeys("token");
            assertThat(result.get("token")).containsExactly("csrf123");
        }

        @Test
        @DisplayName("should not throw when bodyLength truncates mid-boundary")
        void shouldNotThrow_whenBodyLengthTruncatesMidBoundary() {
            byte[] body = buildMultipartBody("field1", "value1", "field2", "value2");

            // Truncate so the second boundary marker is incomplete — the parser
            // can't find the closing boundary for field1, so it returns empty.
            // The key assertion is that no ArrayIndexOutOfBoundsException is thrown.
            String bodyStr = new String(body, StandardCharsets.ISO_8859_1);
            int secondBoundaryPos = bodyStr.indexOf("--" + BOUNDARY, 1);
            int truncatedLength = secondBoundaryPos + 5;

            Map<String, List<String>> result = MultiReadHttpServletRequest
                    .parseMultipartFormFields(body, truncatedLength, CONTENT_TYPE);

            // Parser gracefully returns without crashing; field2 is never found
            assertThat(result).doesNotContainKey("field2");
        }

        @Test
        @DisplayName("should parse fields when the boundary is exactly the 70 characters RFC 2046 allows")
        void shouldParseFields_whenBoundaryIsAtRfcLimit() {
            // Every bchars punctuation mark, an inner space, and a last character from bcharsnospace.
            String boundary = "'()+_,-./:=? " + "a".repeat(57);
            assertThat(boundary).hasSize(MultiReadHttpServletRequest.MAX_BOUNDARY_LENGTH);
            byte[] body = bodyWithBoundary(boundary, "CSRF-TOKEN", "abc123");

            Map<String, List<String>> result = MultiReadHttpServletRequest
                    .parseMultipartFormFields(body, body.length, "multipart/form-data; boundary=\"" + boundary + "\"");

            assertThat(result.get("CSRF-TOKEN")).containsExactly("abc123");
        }

        @Test
        @DisplayName("should not parse a body whose boundary is longer than RFC 2046 allows")
        void shouldReturnEmptyMap_whenBoundaryExceedsRfcLength() {
            String boundary = "a".repeat(MultiReadHttpServletRequest.MAX_BOUNDARY_LENGTH + 1);
            byte[] body = bodyWithBoundary(boundary, "CSRF-TOKEN", "abc123");

            Map<String, List<String>> result = MultiReadHttpServletRequest
                    .parseMultipartFormFields(body, body.length, "multipart/form-data; boundary=" + boundary);

            assertThat(result).isEmpty();
        }

        @Test
        @DisplayName("should not parse a body whose boundary has a character RFC 2046 does not allow")
        void shouldReturnEmptyMap_whenBoundaryHasInvalidCharacter() {
            String boundary = "abc@def";
            byte[] body = bodyWithBoundary(boundary, "CSRF-TOKEN", "abc123");

            Map<String, List<String>> result = MultiReadHttpServletRequest
                    .parseMultipartFormFields(body, body.length, "multipart/form-data; boundary=" + boundary);

            assertThat(result).isEmpty();
        }

        @Test
        @DisplayName("should stop at a part whose header block is one byte longer than the part-header limit")
        void shouldStopParsing_whenPartHeadersExceedLimit() {
            String body = "--" + BOUNDARY + "\r\n"
                    + "Content-Disposition: form-data; name=\"first\"\r\n\r\n"
                    + "one\r\n"
                    + "--" + BOUNDARY + "\r\n"
                    + headerBlock("oversized", MultiReadHttpServletRequest.MAX_PART_HEADER_SIZE + 1) + "\r\n\r\n"
                    + "two\r\n"
                    + "--" + BOUNDARY + "\r\n"
                    + "Content-Disposition: form-data; name=\"after\"\r\n\r\n"
                    + "three\r\n"
                    + "--" + BOUNDARY + "--\r\n";
            byte[] bytes = body.getBytes(StandardCharsets.ISO_8859_1);

            Map<String, List<String>> result = MultiReadHttpServletRequest
                    .parseMultipartFormFields(bytes, bytes.length, CONTENT_TYPE);

            assertThat(result).containsOnlyKeys("first");
        }

        @Test
        @DisplayName("should parse a part whose header block is exactly at the part-header limit")
        void shouldParseField_whenPartHeadersAreAtLimit() {
            String body = "--" + BOUNDARY + "\r\n"
                    + headerBlock("edge", MultiReadHttpServletRequest.MAX_PART_HEADER_SIZE) + "\r\n\r\n"
                    + "value\r\n"
                    + "--" + BOUNDARY + "--\r\n";
            byte[] bytes = body.getBytes(StandardCharsets.ISO_8859_1);

            Map<String, List<String>> result = MultiReadHttpServletRequest
                    .parseMultipartFormFields(bytes, bytes.length, CONTENT_TYPE);

            assertThat(result.get("edge")).containsExactly("value");
        }

        /** The header lines of a text part, without the blank line, padded to {@code length} bytes. */
        private String headerBlock(String name, int length) {
            String prefix = "X-Padding: ";
            String disposition = "\r\nContent-Disposition: form-data; name=\"" + name + "\"";
            String block = prefix + "p".repeat(length - prefix.length() - disposition.length()) + disposition;
            assertThat(block).hasSize(length);
            return block;
        }

        @Test
        @DisplayName("should find fields after runs of near-boundary bytes and their partial matches")
        void shouldParseFields_afterNearBoundaryRuns() {
            String boundary = "-".repeat(MultiReadHttpServletRequest.MAX_BOUNDARY_LENGTH - 1) + "x";
            String marker = "--" + boundary;
            // Partial matches of every length, including ones that overlap the real boundary that follows.
            StringBuilder preamble = new StringBuilder();
            for (int i = 1; i < marker.length(); i++) {
                preamble.append(marker, 0, i).append('y');
            }
            preamble.append("-".repeat(500)).append("\r\n");
            String body = preamble
                    + marker + "\r\n"
                    + "Content-Disposition: form-data; name=\"CSRF-TOKEN\"\r\n\r\n"
                    + "--" + "-".repeat(40) + "\r\n"
                    + marker + "\r\n"
                    + "Content-Disposition: form-data; name=\"note\"\r\n\r\n"
                    + "\r\n\r\r\n\r\n\r\n\r\r\n"
                    + "\r\n" + marker + "--\r\n";
            byte[] bytes = body.getBytes(StandardCharsets.ISO_8859_1);

            Map<String, List<String>> result = MultiReadHttpServletRequest
                    .parseMultipartFormFields(bytes, bytes.length, "multipart/form-data; boundary=" + boundary);

            assertThat(result.get("CSRF-TOKEN")).containsExactly("--" + "-".repeat(40));
            assertThat(result.get("note")).containsExactly("\r\n\r\r\n\r\n\r\n\r\r\n");
        }

        /**
         * The scan is linear because a mismatch after a partial match resumes at the longest border of
         * what matched (KMP) instead of re-reading the body from the next byte; the body index never
         * moves back, so each byte is compared a bounded number of times. That bound rests entirely on
         * the fallback table, so the table is pinned here against its definition, deterministically, for
         * the worst-case boundary marker and for patterns with every kind of border. (A wall-clock
         * comparison of an adversarial body with an ordinary one used to stand here; it could fail on a
         * loaded CI runner without any change to the code.)
         */
        @ParameterizedTest
        @ValueSource(strings = {
                "--" + "------------------------------------------------------------------------x",
                "--abcabcabd", "--aaaa", "--abab--abab", "\r\n\r\n", "--x"})
        @DisplayName("should resume a broken partial match at its longest border, never back at the start")
        void shouldResumePartialMatch_atItsLongestBorder(String marker) {
            byte[] pattern = marker.getBytes(StandardCharsets.ISO_8859_1);

            int[] fallback = new MultiReadHttpServletRequest.BytePattern(pattern).fallback;

            assertThat(fallback).hasSize(pattern.length);
            for (int i = 0; i < pattern.length; i++) {
                assertThat(fallback[i]).as("fallback[%d] of %s", i, marker).isEqualTo(longestBorder(pattern, i + 1));
            }
        }

        @Test
        @DisplayName("should keep the worst-case boundary's partial matches one byte short of the restart")
        void shouldKeepPartialMatch_whenBoundaryIsMadeOfDashes() {
            String boundary = "-".repeat(MultiReadHttpServletRequest.MAX_BOUNDARY_LENGTH - 1) + "x";
            byte[] marker = ("--" + boundary).getBytes(StandardCharsets.ISO_8859_1);

            int[] fallback = new MultiReadHttpServletRequest.BytePattern(marker).fallback;

            // A run of dashes keeps all but one byte of its partial match: a naive restart would resume at 0
            // and compare up to the 72-byte marker again at every byte of a body made of dashes.
            for (int i = 0; i < marker.length - 1; i++) {
                assertThat(fallback[i]).isEqualTo(i);
            }
            assertThat(fallback[marker.length - 1]).isZero();
        }

        /** The length of the longest proper prefix of {@code pattern[0..length)} that is also its suffix. */
        private int longestBorder(byte[] pattern, int length) {
            for (int border = length - 1; border > 0; border--) {
                if (Arrays.equals(pattern, 0, border, pattern, length - border, length)) {
                    return border;
                }
            }
            return 0;
        }

        private byte[] bodyWithBoundary(String boundary, String name, String value) {
            return bodyWithBoundaryString(boundary, name, value).getBytes(StandardCharsets.ISO_8859_1);
        }

        private String bodyWithBoundaryString(String boundary, String name, String value) {
            return "--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n"
                    + value + "\r\n"
                    + "--" + boundary + "--\r\n";
        }
    }

    // ------------------------------------------------------------------
    // RFC 2046 boundary validation
    // ------------------------------------------------------------------

    /**
     * Tests {@code hasValidBoundary}, the check {@link CarlosCsrfGuardFilter} applies before it
     * buffers a protected multipart request.
     */
    @Nested
    @DisplayName("hasValidBoundary")
    class HasValidBoundaryTest {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "multipart/form-data; boundary=----WebKitFormBoundary7MA4YWxkTrZu0gW",
                "multipart/form-data; boundary=----geckoformboundary9f2b7c1e4d6a8b0c3e5f7a9b1c3d5e7f",
                "multipart/form-data; boundary=---------------------------974767299852498929531610575",
                "multipart/form-data; boundary=------------------------4e1f9c2b7a3d5e60",
                "multipart/form-data; boundary=\"5b0f7c3e-0a8d-4a7e-9b1c-2d3e4f5a6b7c\"",
                "multipart/related; type=\"application/xop+xml\"; boundary=\"uuid:7f1c0a52-3b6e-4bd5-9c2a\"",
                "Multipart/Form-Data; BOUNDARY=abc",
                "multipart/mixed; boundary=a"
        })
        @DisplayName("should accept boundaries that browsers and HTTP clients send")
        void shouldAcceptBoundary_forRealClients(String contentType) {
            assertThat(MultiReadHttpServletRequest.hasValidBoundary(contentType)).isTrue();
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "multipart/form-data",
                "multipart/form-data; charset=UTF-8",
                "multipart/form-data; boundary=",
                "multipart/form-data; boundary=\"\"",
                "multipart/form-data; boundary=\"",
                "multipart/form-data; boundary=abc@def",
                "multipart/form-data; boundary=abc\tdef",
                "multipart/form-data; boundary=abcé",
                "multipart/form-data; boundary=\"abc \"",
                "multipart/form-data; boundary=\"ab\"c\""
        })
        @DisplayName("should refuse missing, empty and malformed boundaries")
        void shouldRefuseBoundary_whenMissingOrMalformed(String contentType) {
            assertThat(MultiReadHttpServletRequest.hasValidBoundary(contentType)).isFalse();
        }

        @Test
        @DisplayName("should refuse a boundary one character longer than RFC 2046 allows")
        void shouldRefuseBoundary_whenLongerThanSeventyCharacters() {
            String atLimit = "b".repeat(MultiReadHttpServletRequest.MAX_BOUNDARY_LENGTH);

            assertThat(MultiReadHttpServletRequest.hasValidBoundary("multipart/form-data; boundary=" + atLimit))
                    .isTrue();
            assertThat(MultiReadHttpServletRequest.hasValidBoundary("multipart/form-data; boundary=" + atLimit + "b"))
                    .isFalse();
        }

        @Test
        @DisplayName("should refuse a null content type")
        void shouldRefuseBoundary_forNullContentType() {
            assertThat(MultiReadHttpServletRequest.hasValidBoundary(null)).isFalse();
        }
    }

    // ------------------------------------------------------------------
    // MultiReadHttpServletRequest — public API integration
    // ------------------------------------------------------------------

    /**
     * Tests the zero-copy path through the public {@code getInputStream()},
     * {@code getReader()}, and {@code getParameter()} APIs using a real
     * {@link MultiReadHttpServletRequest} wrapping a Spring {@link MockHttpServletRequest}.
     */
    @Nested
    @DisplayName("MultiReadHttpServletRequest public API")
    class PublicApiTest {

        @Test
        @DisplayName("should return correct body on first getInputStream() read")
        void shouldReturnCorrectBody_onFirstGetInputStream() throws IOException {
            byte[] body = "hello world".getBytes(StandardCharsets.UTF_8);
            MockHttpServletRequest mock = new MockHttpServletRequest();
            mock.setContent(body);

            MultiReadHttpServletRequest wrapper = new MultiReadHttpServletRequest(mock);
            byte[] result = wrapper.getInputStream().readAllBytes();

            assertThat(result).isEqualTo(body);
        }

        @Test
        @DisplayName("should return identical body on second getInputStream() read")
        void shouldReturnIdenticalBody_onSecondGetInputStream() throws IOException {
            byte[] body = "multi-read test body".getBytes(StandardCharsets.UTF_8);
            MockHttpServletRequest mock = new MockHttpServletRequest();
            mock.setContent(body);

            MultiReadHttpServletRequest wrapper = new MultiReadHttpServletRequest(mock);
            byte[] first = wrapper.getInputStream().readAllBytes();
            byte[] second = wrapper.getInputStream().readAllBytes();

            assertThat(first).isEqualTo(body);
            assertThat(second).isEqualTo(body);
        }

        @Test
        @DisplayName("should return correct text from getReader()")
        void shouldReturnCorrectText_fromGetReader() throws IOException {
            String text = "reader test content";
            MockHttpServletRequest mock = new MockHttpServletRequest();
            mock.setContent(text.getBytes(StandardCharsets.UTF_8));
            mock.setCharacterEncoding("UTF-8");

            MultiReadHttpServletRequest wrapper = new MultiReadHttpServletRequest(mock);
            StringBuilder sb = new StringBuilder();
            try (var reader = wrapper.getReader()) {
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line);
                }
            }

            assertThat(sb.toString()).isEqualTo(text);
        }

        @Test
        @DisplayName("should return empty body for zero-length content")
        void shouldReturnEmptyBody_forZeroLengthContent() throws IOException {
            MockHttpServletRequest mock = new MockHttpServletRequest();
            mock.setContent(new byte[0]);

            MultiReadHttpServletRequest wrapper = new MultiReadHttpServletRequest(mock);
            byte[] result = wrapper.getInputStream().readAllBytes();

            assertThat(result).isEmpty();
        }

        @Test
        @DisplayName("should return multipart limit when configured for fifty megabytes")
        void shouldReturnMultipartLimit_whenConfiguredForFiftyMegabytes() {
            assertThat(MultiReadHttpServletRequest.MAX_BODY_SIZE).isEqualTo(50L * 1024 * 1024);
        }

        @Test
        @DisplayName("should extract CSRF token via getParameter() from multipart body")
        void shouldExtractCsrfToken_viaGetParameterFromMultipartBody() throws IOException {
            String boundary = "----TestBoundary";
            String body = "--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"OWASP-CSRFTOKEN\"\r\n"
                    + "\r\n"
                    + "token-value-123\r\n"
                    + "--" + boundary + "--\r\n";

            MockHttpServletRequest mock = new MockHttpServletRequest();
            mock.setContentType("multipart/form-data; boundary=" + boundary);
            mock.setContent(body.getBytes(StandardCharsets.ISO_8859_1));

            MultiReadHttpServletRequest wrapper = new MultiReadHttpServletRequest(mock);
            String token = wrapper.getParameter("OWASP-CSRFTOKEN");

            assertThat(token).isEqualTo("token-value-123");
        }

        @Test
        @DisplayName("should allow getInputStream() after getParameter() on multipart request")
        void shouldAllowGetInputStream_afterGetParameterOnMultipartRequest() throws IOException {
            String boundary = "----TestBoundary";
            String body = "--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"field1\"\r\n"
                    + "\r\n"
                    + "value1\r\n"
                    + "--" + boundary + "--\r\n";
            byte[] bodyBytes = body.getBytes(StandardCharsets.ISO_8859_1);

            MockHttpServletRequest mock = new MockHttpServletRequest();
            mock.setContentType("multipart/form-data; boundary=" + boundary);
            mock.setContent(bodyBytes);

            MultiReadHttpServletRequest wrapper = new MultiReadHttpServletRequest(mock);

            // getParameter() triggers cacheInputStream() + multipart parsing
            assertThat(wrapper.getParameter("field1")).isEqualTo("value1");

            // getInputStream() should still return the full body
            byte[] result = wrapper.getInputStream().readAllBytes();
            assertThat(result).isEqualTo(bodyBytes);
        }

        @Test
        @DisplayName("should reject oversized multipart body when streaming exceeds configured limit")
        void shouldRejectOversizedMultipartBody_whenStreamingExceedsConfiguredLimit() {
            MockHttpServletRequest mock = new MockHttpServletRequest() {
                @Override
                public ServletInputStream getInputStream() {
                    return streamingInputStream(MultiReadHttpServletRequest.MAX_BODY_SIZE + 1);
                }
            };
            mock.setMethod("POST");
            mock.setContentType("multipart/form-data; boundary=----TestBoundary");

            MultiReadHttpServletRequest wrapper = new MultiReadHttpServletRequest(mock);
            String expectedLimitMb = (MultiReadHttpServletRequest.MAX_BODY_SIZE / (1024 * 1024)) + " MB";

            assertThatThrownBy(() -> {
                ServletInputStream inputStream = wrapper.getInputStream();
                byte[] buffer = new byte[8192];
                while (inputStream.read(buffer) != -1) {
                    // Keep reading in bounded chunks until the size limit is exceeded.
                }
            })
                    .isInstanceOf(IOException.class)
                    .hasMessageContaining(expectedLimitMb);
        }

        @Test
        @DisplayName("should propagate IOException when underlying stream fails during caching")
        void shouldPropagateIOException_whenUnderlyingStreamFailsDuringCaching() {
            MockHttpServletRequest mock = new MockHttpServletRequest() {
                @Override
                public ServletInputStream getInputStream() {
                    return new ServletInputStream() {
                        @Override
                        public int read() throws IOException {
                            throw new IOException("Simulated network failure");
                        }
                        @Override public boolean isFinished() { return false; }
                        @Override public boolean isReady() { return true; }
                        @Override public void setReadListener(ReadListener listener) { }
                    };
                }
            };

            MultiReadHttpServletRequest wrapper = new MultiReadHttpServletRequest(mock);
            assertThatThrownBy(() -> wrapper.getInputStream().readAllBytes())
                    .isInstanceOf(IOException.class);
        }

        @Test
        @DisplayName("should wrap UncheckedIOException as IOException during caching")
        void shouldWrapUncheckedIOException_asIOExceptionDuringCaching() {
            MockHttpServletRequest mock = new MockHttpServletRequest() {
                @Override
                public ServletInputStream getInputStream() {
                    return new ServletInputStream() {
                        @Override
                        public int read() {
                            throw new UncheckedIOException(
                                    new IOException("Simulated wrapped failure"));
                        }
                        @Override public boolean isFinished() { return false; }
                        @Override public boolean isReady() { return true; }
                        @Override public void setReadListener(ReadListener listener) { }
                    };
                }
            };

            MultiReadHttpServletRequest wrapper = new MultiReadHttpServletRequest(mock);
            assertThatThrownBy(() -> wrapper.getInputStream().readAllBytes())
                    .isInstanceOf(IOException.class)
                    .hasMessageContaining("Failed to cache request body")
                    .hasCauseInstanceOf(UncheckedIOException.class);
        }

        @Test
        @DisplayName("should leave cachedBytes null after caching failure so retry also fails")
        void shouldLeaveCachedBytesNull_afterCachingFailureSoRetryAlsoFails() {
            MockHttpServletRequest mock = new MockHttpServletRequest() {
                @Override
                public ServletInputStream getInputStream() {
                    return new ServletInputStream() {
                        @Override
                        public int read() throws IOException {
                            throw new IOException("Persistent stream failure");
                        }
                        @Override public boolean isFinished() { return false; }
                        @Override public boolean isReady() { return true; }
                        @Override public void setReadListener(ReadListener listener) { }
                    };
                }
            };

            MultiReadHttpServletRequest wrapper = new MultiReadHttpServletRequest(mock);

            // First call fails
            assertThatThrownBy(() -> wrapper.getInputStream().readAllBytes())
                    .isInstanceOf(IOException.class);

            // Second call also fails — cachedBytes was never assigned, so the wrapper
            // attempts to re-cache from the (still-failing) underlying stream.
            assertThatThrownBy(() -> wrapper.getInputStream().readAllBytes())
                    .isInstanceOf(IOException.class);
        }

        @Test
        @DisplayName("should return correct parts from getParts() on multipart request")
        void shouldReturnCorrectParts_fromGetPartsOnMultipartRequest() throws Exception {
            String boundary = "----TestBoundary";
            String body = "--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"token\"\r\n"
                    + "\r\n"
                    + "csrf-value\r\n"
                    + "--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"file\"; filename=\"test.txt\"\r\n"
                    + "Content-Type: text/plain\r\n"
                    + "\r\n"
                    + "file-content\r\n"
                    + "--" + boundary + "--\r\n";

            MockHttpServletRequest mock = new MockHttpServletRequest();
            mock.setMethod("POST");
            mock.setContentType("multipart/form-data; boundary=" + boundary);
            mock.setContent(body.getBytes(StandardCharsets.ISO_8859_1));

            MultiReadHttpServletRequest wrapper = new MultiReadHttpServletRequest(mock);
            Collection<Part> parts = wrapper.getParts();

            assertThat(parts).hasSize(2);
            assertThat(parts).extracting(Part::getName)
                    .containsExactlyInAnyOrder("token", "file");
        }
    }

    private static ServletInputStream streamingInputStream(long totalBytes) {
        return new ServletInputStream() {
            private long remaining = totalBytes;

            @Override
            public int read() {
                if (remaining <= 0) {
                    return -1;
                }
                remaining--;
                return 'a';
            }

            @Override
            public int read(byte[] b, int off, int len) {
                if (b == null) {
                    throw new NullPointerException();
                }
                if (off < 0 || len < 0 || len > b.length - off) {
                    throw new IndexOutOfBoundsException();
                }
                if (len == 0) {
                    return 0;
                }
                if (remaining <= 0) {
                    return -1;
                }

                int chunkSize = (int) Math.min(remaining, len);
                java.util.Arrays.fill(b, off, off + chunkSize, (byte) 'a');
                remaining -= chunkSize;
                return chunkSize;
            }

            @Override
            public boolean isFinished() {
                return remaining <= 0;
            }

            @Override
            public boolean isReady() {
                return true;
            }

            @Override
            public void setReadListener(ReadListener listener) {
            }
        };
    }

    // ------------------------------------------------------------------
    // deleteParts
    // ------------------------------------------------------------------

    /** Covers the end-of-request removal of multipart parts spooled to disk. */
    @Nested
    @DisplayName("deleteParts")
    class DeletePartsTest {

        private static final String BOUNDARY = "----DeletePartsBoundary";
        private static final int FIRST_SPOOLED_SIZE = 1_048_577;

        /** A part of 1 MB + 1 byte, one over the 1 MB threshold that sends a part to disk. */
        private MultiReadHttpServletRequest wrapperWithSpooledPart() throws IOException {
            return wrapperWithSpooledParts("file");
        }

        private MultiReadHttpServletRequest wrapperWithSpooledParts(String... fields) throws IOException {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            for (int i = 0; i < fields.length; i++) {
                out.write(("--" + BOUNDARY + "\r\n"
                        + "Content-Disposition: form-data; name=\"" + fields[i] + "\"; filename=\"big.bin\"\r\n"
                        + "Content-Type: application/octet-stream\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
                byte[] data = new byte[FIRST_SPOOLED_SIZE + i];
                Arrays.fill(data, (byte) 'a');
                out.write(data);
                out.write("\r\n".getBytes(StandardCharsets.ISO_8859_1));
            }
            out.write(("--" + BOUNDARY + "--\r\n").getBytes(StandardCharsets.ISO_8859_1));
            MockHttpServletRequest mock = new MockHttpServletRequest();
            mock.setContentType("multipart/form-data; boundary=" + BOUNDARY);
            mock.setContent(out.toByteArray());
            return new MultiReadHttpServletRequest(mock);
        }

        @Test
        @DisplayName("should delete a spooled part when deleteParts is called")
        void shouldDeleteSpooledPart_whenDeletePartsCalled() throws Exception {
            MultiReadHttpServletRequest wrapper = wrapperWithSpooledPart();
            Part big = wrapper.getPart("file");
            big.getInputStream().close();

            wrapper.deleteParts();

            assertThatThrownBy(big::getInputStream).isInstanceOf(IOException.class);
        }

        @Test
        @DisplayName("should do nothing when parts were never parsed or are already deleted")
        void shouldDoNothing_whenPartsWereNeverParsedOrAlreadyDeleted() throws Exception {
            MockHttpServletRequest mock = new MockHttpServletRequest();
            mock.setContentType("multipart/form-data; boundary=" + BOUNDARY);
            MultiReadHttpServletRequest neverParsed = new MultiReadHttpServletRequest(mock);
            assertThatCode(() -> {
                neverParsed.deleteParts();
                neverParsed.deleteParts();
            }).doesNotThrowAnyException();

            MultiReadHttpServletRequest parsed = wrapperWithSpooledPart();
            parsed.getParts();
            assertThatCode(() -> {
                parsed.deleteParts();
                parsed.deleteParts();
            }).doesNotThrowAnyException();
        }

        @Test
        void shouldDeleteTheRemainingParts_whenOneTemporaryFileCannotBeDeleted() throws Exception {
            var wrapper = new MultiReadHttpServletRequest(new MockHttpServletRequest());
            var unavailable = org.mockito.Mockito.mock(Part.class);
            var available = org.mockito.Mockito.mock(Part.class);
            org.mockito.Mockito.doThrow(new IOException("Temporary file unavailable")).when(unavailable).delete();
            org.springframework.test.util.ReflectionTestUtils.setField(wrapper, "cachedParts", List.of(unavailable, available));

            wrapper.deleteParts();

            org.mockito.Mockito.verify(unavailable).delete();
            org.mockito.Mockito.verify(available).delete();
        }

        @Test
        void shouldContinueDeletingOtherPartsAndLogOnlyTheCount_whenOneSpoolDeletionFails(@TempDir Path spool) throws Exception {
            DiskFileItemFactory factory = new DiskFileItemFactory();
            factory.setRepository(spool.toFile());
            MultiReadHttpServletRequest wrapper = wrapperWithSpooledParts("file", "other");
            List<Part> parts;
            try (var ignored = mockConstruction(DiskFileItemFactory.class, withSettings().defaultAnswer(delegatesTo(factory)))) {
                parts = List.copyOf(wrapper.getParts());
            }
            assertThat(parts).extracting(Part::getName).containsExactly("file", "other");
            List<Path> files;
            try (var paths = Files.list(spool)) {
                files = paths.toList();
            }
            assertThat(files).hasSize(2);
            Path blocked = Files.size(files.getFirst()) == FIRST_SPOOLED_SIZE ? files.getFirst() : files.getLast();
            Path removable = blocked.equals(files.getFirst()) ? files.getLast() : files.getFirst();
            assertThat(Files.size(blocked)).isEqualTo(FIRST_SPOOLED_SIZE);
            assertThat(Files.size(removable)).isEqualTo(FIRST_SPOOLED_SIZE + 1);
            Files.delete(blocked);
            Files.createDirectory(blocked);
            Path marker = Files.writeString(blocked.resolve("fixture-marker"), "FAKE cleanup sentinel");
            assertThatThrownBy(parts.getFirst()::delete).isInstanceOf(IOException.class);

            try (LogCapture logs = LogCapture.forLogger(MultiReadHttpServletRequest.class)) {
                wrapper.deleteParts();

                assertThat(Files.readString(marker)).isEqualTo("FAKE cleanup sentinel");
                assertThat(removable).doesNotExist();
                assertThat(logs.events()).singleElement().satisfies(event -> {
                    assertThat(event.getLevel()).isEqualTo(Level.WARN);
                    assertThat(event.getMessage().getFormattedMessage())
                            .isEqualTo("Could not delete 1 multipart temporary file(s) at the end of the request");
                    assertThat(event.getThrown()).isNull();
                });
            }
        }
    }
}
