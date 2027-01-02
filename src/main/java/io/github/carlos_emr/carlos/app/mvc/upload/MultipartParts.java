/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026.
 * The walk through the parts and its limits come from MultiReadHttpServletRequest.java.
 */
package io.github.carlos_emr.carlos.app.mvc.upload;

import java.io.IOException;
import java.io.InputStream;
import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.fileupload2.core.DiskFileItem;
import org.apache.commons.fileupload2.core.DiskFileItemFactory;
import org.apache.commons.fileupload2.core.FileItemHeaders;
import org.apache.commons.fileupload2.core.FileItemInput;
import org.apache.commons.fileupload2.core.FileItemInputIterator;
import org.apache.commons.fileupload2.core.FileUploadSizeException;
import org.apache.commons.fileupload2.core.RequestContext;
import org.apache.commons.fileupload2.jakarta.servlet6.JakartaServletFileUpload;

/**
 * Walks through the parts of a posted form with files.
 *
 * <p>The filters judge a request by its fields before a controller exists, and the controller then
 * works with them. Both see the form through this class. With a parser of their own the filters could
 * be shown another form than the controller, by one and the same body.</p>
 *
 * <p>A body that breaks a rule is refused as a whole, so that half a form is never taken for a whole
 * one.</p>
 *
 * @since 2026-12-29
 */
final class MultipartParts {

    /** 50 MiB for the whole body, the size at which the packaged web server stops as well. */
    static final long MAX_BODY_BYTES = 52_428_800;
    static final int MAX_FILES = 256;
    static final int MAX_FIELDS = 256;
    /** Room for a file name of 255 characters in any script, and none for megabytes of nothing. */
    static final int MAX_PART_HEADER_BYTES = 10 * 1024;

    private final Parser parser = new Parser();
    private final Taker taker;
    private int partCount;
    private int fieldCount;
    private int fileCount;

    private MultipartParts(Taker taker) {
        this.taker = taker;
    }

    /** Gets what was sent, part by part. */
    interface Taker {

        void text(String field, InputStream content) throws IOException;

        /** @param contentType as the browser sent it, or {@code null} */
        void file(String field, String name, String contentType, InputStream content);
    }

    /**
     * Shows the taker every field and every file, in the order they were sent.
     *
     * @throws RefusedBodyException if the body breaks a rule or cannot be read to its end; what the
     *                              taker has got by then must not be used
     */
    static void read(HttpServletRequest request, Taker taker) {
        new MultipartParts(taker).read(request);
    }

    private void read(HttpServletRequest request) {
        try {
            FileItemInputIterator parts = parser.getItemIterator(new Body(request));
            while (parts.hasNext()) {
                take(parts.next());
            }
            if (partCount == 0 && !isEmptyForm(request)) {
                throw new RefusedBodyException(null, UploadRefusal.UNREADABLE);
            }
        } catch (FileUploadSizeException tooLarge) {
            // The library throws the same for the headers of one part, which is no matter of size to a user.
            throw tooLarge.getPermitted() == MAX_BODY_BYTES
                    ? new RefusedBodyException(tooLarge, UploadRefusal.TOO_LARGE, MAX_BODY_BYTES / (1024 * 1024))
                    : new RefusedBodyException(tooLarge, UploadRefusal.UNREADABLE);
        } catch (IOException | IllegalArgumentException unreadable) {
            // The second is what the library throws for a name with a broken encoded word (RFC 2047).
            throw new RefusedBodyException(unreadable, UploadRefusal.UNREADABLE);
        }
    }

    /**
     * Whether the body says that the form has no fields. The library finds no part either in a body
     * without any boundary, which can be all that arrived of a form.
     */
    private static boolean isEmptyForm(HttpServletRequest request) throws IOException {
        byte[] end = MultipartBoundary.of(ContentType.of(request)).map(boundary -> "--" + boundary + "--")
                .orElseThrow().getBytes(StandardCharsets.ISO_8859_1);
        return Arrays.equals(end, request.getInputStream().readNBytes(end.length));
    }

    private void take(FileItemInput part) throws IOException {
        String field = part.getFieldName();
        if (field == null || field.isBlank()) {
            return;
        }
        if (part.isFormField()) {
            if (++fieldCount > MAX_FIELDS) {
                throw new RefusedBodyException(null, UploadRefusal.TOO_MANY_FIELDS, MAX_FIELDS);
            }
            taker.text(field, part.getInputStream());
            return;
        }
        // Not part.getName(): it fails for "résumé.pdf" on a server without a UTF-8 locale.
        String name = parser.getFileName(part.getHeaders());
        if (name == null || name.isBlank()) {
            // The browser sends such a part for a file input the user left empty.
            return;
        }
        if (++fileCount > MAX_FILES) {
            throw new RefusedBodyException(null, UploadRefusal.TOO_MANY_FILES, MAX_FILES);
        }
        taker.file(field, name, part.getContentType(), part.getInputStream());
    }

    /** The library's parser, with the rules of CARLOS where its own are looser. */
    private final class Parser extends JakartaServletFileUpload<DiskFileItem, DiskFileItemFactory> {

        Parser() {
            setMaxSize(MAX_BODY_BYTES);
            setMaxPartHeaderSize(MAX_PART_HEADER_BYTES);
            setHeaderCharset(StandardCharsets.UTF_8);
        }

        @Override
        public byte[] getBoundary(String contentType) {
            return MultipartBoundary.of(contentType)
                    .map(boundary -> boundary.getBytes(StandardCharsets.ISO_8859_1)).orElse(null);
        }

        /** Called for every part, also for those the library then passes over without showing them. */
        @Override
        public FileItemHeaders getParsedHeaders(String headers) {
            if (++partCount > MAX_FIELDS + MAX_FILES) {
                throw new RefusedBodyException(null, UploadRefusal.TOO_MANY_FIELDS, MAX_FIELDS);
            }
            if (headers.indexOf('\0') >= 0) {
                throw new RefusedBodyException(null, UploadRefusal.UNREADABLE);
            }
            FileItemHeaders parsed = super.getParsedHeaders(headers);
            String type = parsed.getHeader(CONTENT_TYPE);
            if (type != null && type.regionMatches(true, 0, MULTIPART_MIXED, 0, MULTIPART_MIXED.length())) {
                // A form within the form: no browser sends one (RFC 7578, 4.3), the packaged firewall does
                // not look inside, and the library loses all fields behind one that has no end.
                throw new RefusedBodyException(null, UploadRefusal.UNREADABLE);
            }
            return parsed;
        }

        @Override
        public String getFieldName(FileItemHeaders headers) {
            return PartNames.of(headers).field();
        }

        @Override
        public String getFileName(FileItemHeaders headers) {
            return PartNames.of(headers).file();
        }
    }

    /** What the library asks about a request. A form is in UTF-8, whatever its content type says. */
    private record Body(HttpServletRequest request) implements RequestContext {

        @Override
        public String getCharacterEncoding() {
            return StandardCharsets.UTF_8.name();
        }

        @Override
        public long getContentLength() {
            return request.getContentLengthLong();
        }

        @Override
        public String getContentType() {
            return ContentType.of(request);
        }

        @Override
        public InputStream getInputStream() throws IOException {
            return request.getInputStream();
        }

        @Override
        public boolean isMultipartRelated() {
            return false;
        }
    }

    /** Nothing of the body may be used. */
    static final class RefusedBodyException extends RuntimeException {

        private static final long serialVersionUID = 1L;

        private final UploadRefusal refusal;

        RefusedBodyException(Exception cause, String key, Serializable... arguments) {
            super(key, cause);
            this.refusal = UploadRefusal.of(key, arguments);
        }

        UploadRefusal refusal() {
            return refusal;
        }

        /** Why, for the log. The library's own words can hold a field or file name. */
        String reason() {
            return getCause() == null ? getMessage() : getMessage() + ", " + getCause().getClass().getName();
        }
    }
}
