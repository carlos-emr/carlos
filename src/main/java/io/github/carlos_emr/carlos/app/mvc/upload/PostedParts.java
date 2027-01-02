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
 * The parts it hands out come from MultiReadHttpServletRequest.java.
 */
package io.github.carlos_emr.carlos.app.mvc.upload;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.Part;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * The parts of a posted form for a servlet beside the page servlet, which asks the request for them. They are
 * the ones the filters and the pages see, in the order they were sent.
 *
 * @since 2026-12-31
 */
public final class PostedParts implements MultipartParts.Taker {

    private static final Logger LOGGER = LogManager.getLogger(PostedParts.class);

    private final Path directory;
    private final List<Part> parts = new ArrayList<>();

    private PostedParts(Path directory) {
        this.directory = directory;
    }

    /**
     * Stores the files of a form whose text fields have been read. Each lies in the temporary directory of the
     * application until {@link Part#delete()} is called for its part.
     *
     * @throws IOException if a file cannot be written; nothing is left behind then
     */
    public static List<Part> of(HttpServletRequest request) throws IOException {
        File directory = (File) request.getServletContext().getAttribute(ServletContext.TEMPDIR);
        PostedParts form = new PostedParts(directory.toPath());
        boolean complete = false;
        try {
            MultipartParts.read(request, form);
            complete = true;
        } catch (UncheckedIOException disk) {
            throw disk.getCause();
        } finally {
            if (!complete) {
                form.parts.forEach(PostedParts::delete);
            }
        }
        return Collections.unmodifiableList(form.parts);
    }

    @Override
    public void text(String field, InputStream content) throws IOException {
        parts.add(new PostedPart(field, null, null, content.readAllBytes(), null));
    }

    @Override
    public void file(String field, String name, String contentType, InputStream content) {
        try {
            // Readable by the application alone where the file system can express that.
            Path stored = Files.createTempFile(directory, "upload_", ".tmp");
            // Noted before the first byte, so that a failure leaves nothing behind.
            parts.add(new PostedPart(field, name, contentType, null, stored));
            try (OutputStream out = Files.newOutputStream(stored)) {
                content.transferTo(out);
            }
        } catch (IOException disk) {
            throw new UncheckedIOException("An uploaded file could not be stored", disk);
        }
    }

    private static void delete(Part part) {
        try {
            part.delete();
        } catch (IOException stillInUse) {
            LOGGER.warn("A temporary file could not be deleted ({})", stillInUse.getClass().getName());
        }
    }

    /** A text, which stays in memory, or a file on the disk. */
    private static final class PostedPart implements Part {

        private static final String UNSUPPORTED = "The servlets need only the content of a part and what it is called";

        private final String name;
        private final String fileName;
        private final String type;
        private final byte[] text;
        private final Path stored;

        PostedPart(String name, String fileName, String type, byte[] text, Path stored) {
            this.name = name;
            this.fileName = fileName;
            this.type = type;
            this.text = text;
            this.stored = stored;
        }

        @Override
        public InputStream getInputStream() throws IOException {
            return stored == null ? new ByteArrayInputStream(text) : Files.newInputStream(stored);
        }

        @Override
        public String getContentType() {
            return type;
        }

        /** The name of the form field. */
        @Override
        public String getName() {
            return name;
        }

        /** The name of the file as the browser sent it; {@code null} for a text. */
        @Override
        public String getSubmittedFileName() {
            return fileName;
        }

        @Override
        public long getSize() {
            return stored == null ? text.length : stored.toFile().length();
        }

        @Override
        public void delete() throws IOException {
            if (stored != null) {
                Files.deleteIfExists(stored);
            }
        }

        /** Not supported: whoever keeps a file has to validate its path with {@code PathValidationUtils} first. */
        @Override
        public void write(String fileName) {
            throw new UnsupportedOperationException(UNSUPPORTED);
        }

        @Override
        public String getHeader(String header) {
            throw new UnsupportedOperationException(UNSUPPORTED);
        }

        @Override
        public Collection<String> getHeaders(String header) {
            throw new UnsupportedOperationException(UNSUPPORTED);
        }

        @Override
        public Collection<String> getHeaderNames() {
            throw new UnsupportedOperationException(UNSUPPORTED);
        }
    }
}
