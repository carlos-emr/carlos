/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.upload;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

import jakarta.servlet.ServletInputStream;

import org.springframework.mock.web.DelegatingServletInputStream;
import org.springframework.mock.web.MockHttpServletRequest;

/** Builds the bytes a browser sends for a form with files. */
public final class PostedForm {

    public static final String BOUNDARY = "----FAKE";
    public static final String TYPE = "multipart/form-data; boundary=" + BOUNDARY;

    private PostedForm() {
    }

    public static byte[] body(byte[]... parts) {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            body.writeBytes(("--" + BOUNDARY + "\r\n").getBytes(StandardCharsets.US_ASCII));
            body.writeBytes(part);
        }
        body.writeBytes(("--" + BOUNDARY + "--\r\n").getBytes(StandardCharsets.US_ASCII));
        return body.toByteArray();
    }

    public static byte[] text(String field, String value) {
        return part("Content-Disposition: form-data; name=\"" + field + "\"", value);
    }

    /** @param type the content type of the file, or {@code null} to state none */
    public static byte[] file(String field, String name, String type, String content) {
        String disposition = "Content-Disposition: form-data; name=\"" + field + "\"; filename=\"" + name + "\"";
        return part(type == null ? disposition : disposition + "\r\nContent-Type: " + type, content);
    }

    public static byte[] part(String headers, String content) {
        return (headers + "\r\n\r\n" + content + "\r\n").getBytes(StandardCharsets.UTF_8);
    }

    public static MockHttpServletRequest request(byte[]... parts) {
        return withBody(body(parts));
    }

    public static MockHttpServletRequest withBody(byte[] body) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/upload");
        request.setContentType(TYPE);
        request.setContent(body);
        return request;
    }

    /** A request that does not announce the length of its body, as a browser may send it in chunks. */
    public static MockHttpServletRequest inChunks(InputStream body) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/upload") {
            @Override
            public ServletInputStream getInputStream() {
                return new DelegatingServletInputStream(body);
            }
        };
        request.setContentType(TYPE);
        return request;
    }

    /** The first bytes of a form, after which the connection breaks. */
    public static MockHttpServletRequest brokenAfter(int length, byte[]... parts) {
        return inChunks(new SequenceInputStream(new java.io.ByteArrayInputStream(body(parts), 0, length), new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("FAKE-connection reset");
            }
        }));
    }

    /** Every file of {@code directory}, by name. */
    static String[] filesIn(java.nio.file.Path directory) {
        try (var files = java.nio.file.Files.list(directory)) {
            return files.map(file -> file.getFileName().toString()).toArray(String[]::new);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
