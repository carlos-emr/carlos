/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
import io.github.carlos_emr.carlos.app.mvc.upload.PostedForm;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import org.apache.logging.log4j.Level;
import org.apache.tomcat.util.http.fileupload.disk.DiskFileItemFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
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
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.withSettings;

/**
 * Unit tests for {@link MultiReadHttpServletRequest}.
 *
 * <p>Tests the {@link ExposedByteArrayOutputStream} freeze semantics and the
 * zero-copy {@code CachedServletInputStream} behavior. How the form is read is
 * tested with {@link io.github.carlos_emr.carlos.app.mvc.upload.FormTexts}.</p>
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

    /** The upload servlets take their files from here, the token filter and the pages take the fields. */
    @Nested
    @DisplayName("a form of which nothing may be used")
    class RefusedFormTest {

        static Stream<Arguments> refusedForms() {
            byte[] file = PostedForm.file("file", "a.txt", "text/plain", "FAKE");
            byte[][] manyFields = new byte[258][];
            Arrays.fill(manyFields, PostedForm.text("t", "1"));
            manyFields[0] = file;
            byte[] whole = PostedForm.body(file, PostedForm.text("t", "1"));
            return Stream.of(
                    Arguments.of("has a form inside", PostedForm.request(file,
                            PostedForm.file("inner", "b.txt", "multipart/mixed; boundary=in", "x"))),
                    Arguments.of("has too much text", PostedForm.request(file, PostedForm.text("t", "x".repeat(16 << 20)),
                            PostedForm.text("u", "x"))),
                    Arguments.of("has too many fields", PostedForm.request(manyFields)),
                    Arguments.of("has a NUL character in a file name",
                            PostedForm.request(file, PostedForm.file("other", "b\0.txt", null, "x"))),
                    Arguments.of("has a name that cannot be decoded",
                            PostedForm.request(file, PostedForm.text("=?UTF-8?B?a?=", "x"))),
                    Arguments.of("did not arrive whole", PostedForm.withBody(Arrays.copyOf(whole, whole.length - 6))));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("refusedForms")
        @DisplayName("should give an upload servlet no part of it either")
        void shouldGiveNoParts_ofRefusedForm(String why, MockHttpServletRequest request) {
            request.addParameter("id", "7");
            MultiReadHttpServletRequest form = new MultiReadHttpServletRequest(request);

            // Not even what stands in the address: without its fields it would ask for something else.
            assertThat(form.getParameterMap()).isEmpty();
            assertThat(form.getParameter("id")).isNull();
            assertThatThrownBy(form::getParts).isInstanceOf(ServletException.class)
                    .hasRootCauseInstanceOf(UploadRefusedException.class);
            assertThatThrownBy(() -> form.getPart("file")).isInstanceOf(ServletException.class);
        }

        @Test
        @DisplayName("should say what is known about it without receiving it")
        void shouldKnowRefusal_onlyOnceItWasRead() {
            MockHttpServletRequest request = spy(PostedForm.withBody(new byte[0]));
            MultiReadHttpServletRequest form = new MultiReadHttpServletRequest(request);

            assertThat(form.refusalIfRead()).isEmpty();
            verify(request, never()).getInputStream();
            assertThat(form.texts().refusal()).isPresent();
            assertThat(form.refusalIfRead()).isEqualTo(form.texts().refusal());
        }

        /** The contract of the servlet API. */
        @ParameterizedTest
        @ValueSource(strings = {"multipart/mixed; boundary=----FAKE", "application/x-www-form-urlencoded", "text/plain"})
        @DisplayName("should have no parts when the request is no form with files")
        void shouldGiveNoParts_ofOtherBody(String type) {
            MockHttpServletRequest request = PostedForm.request(PostedForm.file("file", "a.txt", null, "FAKE"));
            request.setContentType(type);

            assertThatThrownBy(new MultiReadHttpServletRequest(request)::getParts).isInstanceOf(ServletException.class);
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
