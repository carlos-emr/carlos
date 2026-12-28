/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.upload;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;

import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequestWrapper;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.DelegatingServletInputStream;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.test.logging.LogCapture;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Sends the bytes a browser sends. When this reader replaced the Struts parser, both also read
 * 6,000 random bodies, with the same result apart from the documented differences.
 */
@Tag("unit")
@DisplayName("Posted form with files")
class MultipartRequestUnitTest {

    private static final String TYPE = "multipart/form-data; boundary=----FAKE";

    @TempDir
    private Path directory;

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "NULL", value = {
            "POST|multipart/form-data; boundary=x|true", "POST|Multipart/Form-Data;boundary=x|true",
            "POST|multipart/form-data|true", "PUT|multipart/form-data; boundary=x|false",
            "POST|multipart/mixed; boundary=x|false", "POST|application/x-www-form-urlencoded|false",
            "POST|text/plain; a=multipart/form-data|false", "POST|NULL|false"})
    @DisplayName("should be read only for a posted form with files")
    void shouldBeNeeded_forPostedForm(String method, String type, boolean needed) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/upload");
        request.setContentType(type);

        assertThat(MultipartRequest.isNeededFor(request)).isEqualTo(needed);
    }

    @Test
    @DisplayName("should be read once, also below other wrappers")
    void shouldNotBeNeeded_whenAlreadyRead() {
        MultipartRequest form = read(text("a", "1"));

        HttpServletRequestWrapper later = new HttpServletRequestWrapper(form);

        assertThat(MultipartRequest.isNeededFor(later)).isFalse();
        assertThat(MultipartRequest.of(later)).isSameAs(form);
        assertThat(MultipartRequest.of(new MockHttpServletRequest())).isNull();
    }

    @Test
    @DisplayName("should read texts and files as they were sent")
    void shouldReadParts_inTheirOrder() throws IOException {
        MultipartRequest form = read(text("note", "caf\u00e9 \u6f22 "), text("note", ""),
                file("scan", "C:\\FAKE\\r\u00e9sum\u00e9.pdf", "Application/PDF", "%PDF"), file("other", "b.txt", null, "b"));

        assertThat(form.refusals()).isEmpty();
        assertThat(form.getParameterValues("note")).containsExactly("caf\u00e9 \u6f22 ", "");
        assertThat(form.getParameter("note")).isEqualTo("caf\u00e9 \u6f22 ");
        assertThat(form.getParameter("scan")).isNull();
        assertThat(form.files()).extracting(UploadedFile::getInputName).containsExactly("scan", "other");
        UploadedFile scan = form.files().get(0);
        assertThat(scan.getOriginalName()).isEqualTo("C:\\FAKE\\r\u00e9sum\u00e9.pdf");
        assertThat(scan.getContentType()).isEqualTo("Application/PDF");
        assertThat(scan.isFile()).isTrue();
        assertThat(scan.getAbsolutePath()).isEqualTo(scan.getContent().getAbsolutePath());
        assertThat(scan.getContent()).hasContent("%PDF").hasParent(directory.toFile());
        assertThat(form.files().get(1).getContentType()).isNull();
    }

    @Test
    @DisplayName("should keep the file private and delete it at the end")
    void shouldDeleteFiles_whenClosed() throws IOException {
        MultipartRequest form = read(file("a", "a.txt", null, "a"), file("b", "b.txt", null, "b"));
        File first = form.files().get(0).getContent();

        assertThat(first.getName()).matches("upload_.*\\.tmp");
        assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(first.toPath()))).isEqualTo("rw-------");
        assertThat(first.delete()).as("moved away by a controller").isTrue();
        form.close();

        assertThat(directory).isEmptyDirectory();
    }

    @Test
    @DisplayName("should let the form replace the address, and see what a forward adds later")
    void shouldCombineParameters_fromAddressAndForm() {
        MockHttpServletRequest request = request(body(text("a", "form")));
        request.addParameter("a", "address", "address 2");
        request.addParameter("b", "address");
        MultipartRequest form = MultipartRequest.read(request, directory);
        request.addParameter("c", "forward");

        assertThat(form.getParameterValues("a")).containsExactly("form");
        assertThat(form.getParameter("b")).isEqualTo("address");
        assertThat(form.getParameter("c")).isEqualTo("forward");
        assertThat(form.getParameter("d")).isNull();
        assertThat(form.getParameterValues("d")).isNull();
        assertThat(Collections.list(form.getParameterNames())).containsExactlyInAnyOrder("a", "b", "c");
        assertThat(form.getParameterMap()).containsOnlyKeys("a", "b", "c")
                .containsEntry("a", new String[] {"form"}).containsEntry("b", new String[] {"address"});
    }

    @Test
    @DisplayName("should skip an empty file input and a part without a name")
    void shouldSkipPart_withoutContentForAnybody() {
        MultipartRequest form = read(file("scan", "", "application/octet-stream", ""), file("scan", "  ", null, "x"),
                part("form-data", "x"), part("form-data; filename=\"a.txt\"", "x"), text("t", "1"));

        assertThat(form.refusals()).isEmpty();
        assertThat(form.files()).isEmpty();
        assertThat(form.getParameterMap()).containsOnlyKeys("t");
    }

    @Test
    @DisplayName("should refuse only the empty file and the long text")
    void shouldKeepOtherParts_whenOneIsRefused() {
        MultipartRequest form = read(file("a", "FAKE.txt", null, ""), file("a", "FAKE.txt", null, ""),
                file("b", "b.txt", null, "b"), text("long", "\u00e9".repeat(4097)), text("fits", "\u00e9".repeat(4096)));

        assertThat(form.refusals()).containsExactly(
                new UploadRefusal("upload.refused.emptyFile", List.of("FAKE.txt")),
                new UploadRefusal("upload.refused.textTooLong", List.of("long", 4096)));
        assertThat(form.files()).extracting(UploadedFile::getInputName).containsExactly("b");
        assertThat(form.getParameterMap()).containsOnlyKeys("fits");
        assertThat(directory.toFile().list()).hasSize(1);
    }

    @Test
    @DisplayName("should use nothing of a form with too many parts")
    void shouldRefuseForm_withTooManyParts() {
        MultipartRequest fields = read(IntStream.range(0, 257).mapToObj(i -> text("t" + i, "1")).toArray(byte[][]::new));
        MultipartRequest files = read(IntStream.range(0, 258)
                .mapToObj(i -> i == 0 ? text("t", "1") : file("f", i + ".txt", null, "1")).toArray(byte[][]::new));
        MultipartRequest most = read(IntStream.range(0, 256).mapToObj(i -> text("t" + i, "1")).toArray(byte[][]::new));

        assertRefused(fields, new UploadRefusal("upload.refused.tooManyFields", List.of(256)));
        assertRefused(files, new UploadRefusal("upload.refused.tooManyFiles", List.of(256)));
        assertThat(most.refusals()).isEmpty();
        assertThat(most.getParameterMap()).hasSize(256);
        assertThat(directory).isEmptyDirectory();
    }

    @Test
    @DisplayName("should use nothing of a body above 50 MiB")
    void shouldRefuseForm_whenBodyIsTooLarge() {
        byte[] start = body(text("t", "1"), file("f", "a.txt", null, "1"));
        MockHttpServletRequest declared = request(start);
        MockHttpServletRequest announced = new MockHttpServletRequest("POST", "/upload") {
            @Override
            public long getContentLengthLong() {
                return 52_428_801;
            }

            @Override
            public int getContentLength() {
                return 52_428_801;
            }
        };
        announced.setContentType(TYPE);
        announced.setContent(start);

        assertRefused(MultipartRequest.read(announced, directory), new UploadRefusal("upload.refused.tooLarge", List.of(50L)));
        assertThat(MultipartRequest.read(declared, directory).refusals()).isEmpty();
    }

    @Test
    @DisplayName("should notice a body above 50 MiB that does not announce its size")
    void shouldRefuseForm_whenUnannouncedBodyIsTooLarge() {
        byte[] head = "------FAKE\r\nContent-Disposition: form-data; name=\"f\"; filename=\"big\"\r\n\r\n"
                .getBytes(StandardCharsets.UTF_8);
        InputStream endless = new InputStream() {
            private long sent;

            @Override
            public int read() {
                return sent++ < head.length ? head[(int) sent - 1] : 'x';
            }
        };
        MockHttpServletRequest request = streamed(endless);

        assertRefused(MultipartRequest.read(request, directory), new UploadRefusal("upload.refused.tooLarge", List.of(50L)));
        assertThat(directory).isEmptyDirectory();
    }

    @Test
    @DisplayName("should refuse a form that does not say how its parts are separated")
    void shouldRefuseForm_withoutBoundary() {
        MockHttpServletRequest request = request(body(text("t", "1")));
        request.setContentType("multipart/form-data");

        assertRefused(MultipartRequest.read(request, directory), new UploadRefusal("upload.refused.unreadable", List.of()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "not a form"})
    @DisplayName("should find nothing in a body without parts")
    void shouldFindNothing_whenBodyHasNoParts(String body) {
        MultipartRequest form = MultipartRequest.read(request(body.getBytes(StandardCharsets.UTF_8)), directory);

        assertThat(form.refusals()).isEmpty();
        assertThat(form.files()).isEmpty();
        assertThat(form.getParameterMap()).isEmpty();
    }

    @Test
    @DisplayName("should refuse a file name with a NUL character")
    void shouldRefuseForm_whenFileNameHasNul() {
        assertRefused(read(text("t", "1"), file("a", "a.txt", null, "1"), file("b", "b\0.txt", null, "1")),
                new UploadRefusal("upload.refused.unreadable", List.of()));
        assertThat(directory).isEmptyDirectory();
    }

    @Test
    @DisplayName("should delete the half-received file when the connection breaks")
    void shouldDeleteFiles_whenConnectionBreaks() {
        byte[] whole = body(text("t", "1"), file("f", "FAKE-name.txt", null, "x".repeat(20_000)));
        InputStream broken = new ByteArrayInputStream(whole, 0, 12_000) {
            @Override
            public synchronized int read(byte[] target, int offset, int length) {
                int count = super.read(target, offset, length);
                if (count < 0) {
                    throw new java.io.UncheckedIOException(new IOException("FAKE-name.txt"));
                }
                return count;
            }
        };
        InputStream failing = new java.io.FilterInputStream(broken) {
            @Override
            public int read(byte[] target, int offset, int length) throws IOException {
                try {
                    return super.read(target, offset, length);
                } catch (java.io.UncheckedIOException failure) {
                    throw failure.getCause();
                }
            }
        };

        try (LogCapture log = LogCapture.forLogger(MultipartReader.class)) {
            MultipartRequest form = MultipartRequest.read(streamed(failing), directory);
            form.close();

            assertThat(form.refusals()).containsExactly(new UploadRefusal("upload.refused.unreadable", List.of()));
            assertThat(form.files()).isEmpty();
            assertThat(directory).isEmptyDirectory();
            assertThat(log.messages()).singleElement().asString().doesNotContain("FAKE-name");
        }
    }

    @Test
    @DisplayName("should write into the container's directory for the application")
    void shouldUseServletTempDirectory_forFiles() {
        MockHttpServletRequest request = request(body(file("a", "a.txt", null, "a")));
        request.getServletContext().setAttribute(ServletContext.TEMPDIR, directory.toFile());

        assertThat(MultipartRequest.read(request).files().get(0).getContent()).hasParent(directory.toFile());
    }

    private static void assertRefused(MultipartRequest form, UploadRefusal reason) {
        assertThat(form.refusals()).containsExactly(reason);
        assertThat(form.files()).isEmpty();
        assertThat(form.getParameterMap()).isEmpty();
    }

    private MultipartRequest read(byte[]... parts) {
        return MultipartRequest.read(request(body(parts)), directory);
    }

    private static MockHttpServletRequest request(byte[] body) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/upload");
        request.setContentType(TYPE);
        request.setContent(body);
        return request;
    }

    /** A request that does not announce its length, as with a chunked body. */
    private static MockHttpServletRequest streamed(InputStream content) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/upload") {
            @Override
            public jakarta.servlet.ServletInputStream getInputStream() {
                return new DelegatingServletInputStream(content);
            }
        };
        request.setContentType(TYPE);
        return request;
    }

    private static byte[] body(byte[]... parts) {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            body.writeBytes("------FAKE\r\n".getBytes(StandardCharsets.UTF_8));
            body.writeBytes(part);
        }
        body.writeBytes("------FAKE--\r\n".getBytes(StandardCharsets.UTF_8));
        return body.toByteArray();
    }

    private static byte[] text(String name, String value) {
        return part("form-data; name=\"" + name + "\"", value);
    }

    private static byte[] file(String name, String fileName, String type, String content) {
        String disposition = "form-data; name=\"" + name + "\"; filename=\"" + fileName + "\"";
        return part(type == null ? disposition : disposition + "\r\nContent-Type: " + type, content);
    }

    private static byte[] part(String disposition, String content) {
        return ("Content-Disposition: " + disposition + "\r\n\r\n" + content + "\r\n").getBytes(StandardCharsets.UTF_8);
    }
}
