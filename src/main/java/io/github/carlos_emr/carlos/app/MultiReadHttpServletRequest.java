/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 * Now maintained by the CARLOS EMR Project.
 * https://github.com/carlos-emr/carlos
 *
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.app;

import org.apache.commons.fileupload2.core.FileUploadSizeException;
import org.apache.commons.io.IOUtils;
import org.apache.tomcat.util.http.fileupload.FileItem;
import org.apache.tomcat.util.http.fileupload.FileUpload;
import org.apache.tomcat.util.http.fileupload.FileUploadException;
import org.apache.tomcat.util.http.fileupload.UploadContext;
import org.apache.tomcat.util.http.fileupload.disk.DiskFileItemFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.Part;

import io.github.carlos_emr.carlos.app.mvc.upload.ContentType;
import io.github.carlos_emr.carlos.app.mvc.upload.FormTexts;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusal;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * HttpServletRequestWrapper that allows for multiple reads of multipart/form-data.
 *
 * <p>Also reads the multipart text form fields so that {@link #getParameter(String)} works
 * at the filter level. Without this, Tomcat 11 returns {@code null} for
 * {@code getParameter()} on multipart requests processed outside a
 * {@code @MultipartConfig}-annotated servlet — which breaks CSRFGuard token extraction.
 * The pages get their parameters from here too, so that a filter and a page never see two
 * different forms. A form that breaks a rule has no fields; {@link #texts()} says why.</p>
 *
 * <p>Overrides {@link #getParts()} and {@link #getPart(String)} so that servlet-based
 * upload endpoints (which call {@code request.getParts()} directly) receive properly
 * parsed parts from the cached body. Without this override, {@code getParts()} delegates
 * to the original Tomcat {@code Request} which tries to read the already-consumed
 * stream and returns an empty collection or fails.</p>
 */
public class MultiReadHttpServletRequest extends HttpServletRequestWrapper {

    private static final Logger LOGGER = LoggerFactory.getLogger(MultiReadHttpServletRequest.class);

    private ExposedByteArrayOutputStream cachedBytes;

    /** Maximum request body size (50 MB) to match servlet multipart and page upload limits. */
    static final long MAX_BODY_SIZE = 50L * 1024 * 1024;

    /** Maximum number of parts for {@link #getParts()}. */
    private static final int MAX_PARTS = 256;

    /** The text fields of the form; {@code null} means not yet read. */
    private FormTexts texts;

    /** Why the body could not be received; {@code null} if it was, or if nobody has asked for it. */
    private IOException receiveFailure;

    /** Lazily parsed multipart parts for {@link #getParts()}. {@code null} means not yet parsed. */
    private Collection<Part> cachedParts;

    /**
     * Wraps the given request to allow multiple reads of the body.
     *
     * @param request the original HTTP servlet request
     */
    public MultiReadHttpServletRequest(HttpServletRequest request) {
        super(request);
    }

    /**
     * Reads the whole body now. Only that shows the size of a body whose length was not announced.
     *
     * @throws BodyTooLargeException if the body exceeds {@link #MAX_BODY_SIZE}
     * @throws IOException if the body cannot be read
     */
    void readBody() throws IOException {
        if (receiveFailure != null) {
            // A second attempt would go on where the first one stopped, and take the rest for the whole.
            throw receiveFailure;
        }
        if (cachedBytes == null) {
            try {
                cacheInputStream();
            } catch (IOException e) {
                receiveFailure = e;
                throw e;
            }
        }
    }

    /**
     * The text fields of the posted form, or the reason why nothing of it may be used. Receives the
     * body if nobody has asked for it before.
     *
     * @return no fields for a request that is not a form with files, whatever other parts it has
     */
    public FormTexts texts() {
        if (texts == null) {
            texts = isForm() ? FormTexts.read(this) : FormTexts.NONE;
        }
        return texts;
    }

    /**
     * Why nothing of the posted form may be used, as far as somebody has looked. Never receives the
     * body, unlike {@link #texts()}.
     */
    Optional<UploadRefusal> refusalIfRead() {
        return texts == null ? Optional.empty() : texts.refusal();
    }

    private boolean isForm() {
        return ContentType.isFormWithFiles(getContentType());
    }

    /**
     * Returns a new {@link ServletInputStream} over the cached request body, allowing
     * the body to be read multiple times.
     *
     * @return a {@link ServletInputStream} backed by the cached request body
     * @throws IOException if caching the request body fails or the body exceeds {@link #MAX_BODY_SIZE}
     */
    @Override
    public ServletInputStream getInputStream() throws IOException {
        readBody();
        return new CachedServletInputStream(cachedBytes);
    }

    /**
     * Returns a {@link BufferedReader} over the cached request body using the request's
     * declared character encoding, or {@code ISO-8859-1} if no encoding is specified.
     *
     * @return a {@link BufferedReader} for reading the cached request body
     * @throws IOException if caching the request body fails or the body exceeds {@link #MAX_BODY_SIZE}
     */
    @Override
    public BufferedReader getReader() throws IOException {
        String encoding = getCharacterEncoding();
        if (encoding == null) {
            encoding = "ISO-8859-1";
        }
        return new BufferedReader(new InputStreamReader(getInputStream(), encoding));
    }

    /**
     * Returns the value of a request parameter. For multipart/form-data requests, this
     * takes the text form fields from the cached body since Tomcat 11 does not make them
     * available via {@code getParameter()} at the filter level. A field of the form replaces a
     * parameter of the same name in the address; every other name is asked from the wrapped
     * request each time, because a forward can add parameters later.
     *
     * @param name the parameter name
     * @return the first value, or {@code null} if not found
     */
    @Override
    public String getParameter(String name) {
        // Check multipart-parsed params first (these are invisible to the wrapped request)
        List<String> values = texts().values().get(name);
        return values != null ? values.get(0) : super.getParameter(name);
    }

    @Override
    public Map<String, String[]> getParameterMap() {
        Map<String, List<String>> parsed = texts().values();
        if (parsed.isEmpty()) {
            return super.getParameterMap();
        }
        // Multipart params first (consistent with getParameter() priority), then wrapped request
        Map<String, String[]> merged = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> entry : parsed.entrySet()) {
            merged.put(entry.getKey(), entry.getValue().toArray(new String[0]));
        }
        for (Map.Entry<String, String[]> entry : super.getParameterMap().entrySet()) {
            merged.putIfAbsent(entry.getKey(), entry.getValue());
        }
        return Collections.unmodifiableMap(merged);
    }

    @Override
    public Enumeration<String> getParameterNames() {
        // The same order as in getParameterMap(): the form first.
        Set<String> names = new LinkedHashSet<>(texts().values().keySet());
        names.addAll(Collections.list(super.getParameterNames()));
        return Collections.enumeration(names);
    }

    @Override
    public String[] getParameterValues(String name) {
        List<String> values = texts().values().get(name);
        return values != null ? values.toArray(new String[0]) : super.getParameterValues(name);
    }

    // ------------------------------------------------------------------
    // getParts() / getPart() — multipart Part parsing from cached body
    // ------------------------------------------------------------------

    /**
     * Returns all parts of the posted form, parsed from the cached body.
     *
     * <p>Uses Tomcat's bundled {@code FileUpload} parser (the same parser Tomcat uses
     * internally for {@code @MultipartConfig} servlets) to parse parts from the cached
     * bytes, then wraps each {@code FileItem} in a {@link FileItemPart} adapter. Whether anything
     * of the form may be used is decided by {@link #texts()} for the files as well: they would
     * otherwise be stored without the fields that belong to them.</p>
     *
     * @return an unmodifiable collection of all parts
     * @throws IOException never; the servlet API declares it
     * @throws ServletException if the request is no form with files or cannot be parsed, or if the
     *                          form was refused; its root cause is an {@link UploadRefusedException} then
     */
    @Override
    public Collection<Part> getParts() throws IOException, ServletException {
        if (cachedParts != null) {
            return cachedParts;
        }

        if (!isForm()) {
            throw new ServletException("Only a form with files has parts");
        }
        Optional<UploadRefusal> refusal = texts().refusal();
        if (refusal.isPresent()) {
            throw new ServletException("The form was refused",
                    new UploadRefusedException(List.of(refusal.get())));
        }

        // The body has arrived whole, or it would have been refused.
        try {
            DiskFileItemFactory factory = new DiskFileItemFactory();
            factory.setSizeThreshold(1024 * 1024); // 1 MB — matches web.xml file-size-threshold

            FileUpload upload = new FileUpload();
            upload.setFileItemFactory(factory);
            // Enforce the same 50 MB ceiling used by servlet multipart-config and by the
            // pages so multipart uploads fail consistently.
            upload.setFileSizeMax(MAX_BODY_SIZE);
            upload.setSizeMax(MAX_BODY_SIZE);
            upload.setFileCountMax(MAX_PARTS);

            // Use the internal buffer directly (no copy). The buffer contents are stable
            // after cacheInputStream() completes — freeze() blocks all further writes.
            final byte[] buf = cachedBytes.getBuffer();
            final int count = cachedBytes.getCount();

            UploadContext ctx = new UploadContext() {
                @Override
                public String getCharacterEncoding() {
                    return MultiReadHttpServletRequest.this.getCharacterEncoding();
                }

                @Override
                public String getContentType() {
                    return MultiReadHttpServletRequest.this.getContentType();
                }

                @Override
                public InputStream getInputStream() {
                    return new ByteArrayInputStream(buf, 0, count);
                }

                @Override
                public long contentLength() {
                    return count;
                }
            };

            List<FileItem> fileItems = upload.parseRequest(ctx);
            List<Part> parts = new ArrayList<>(fileItems.size());
            for (FileItem item : fileItems) {
                parts.add(new FileItemPart(item));
            }
            cachedParts = Collections.unmodifiableList(parts);
        } catch (FileUploadException e) {
            int bodySize;
            try {
                bodySize = cachedBytes.getCount();
            } catch (RuntimeException ex) {
                bodySize = -1;
                e.addSuppressed(ex);
            }
            LOGGER.error("Failed to parse multipart parts from cached bytes (URI: {}, bodySize: {} bytes)",
                    getRequestURI(), bodySize, e);
            throw new ServletException("Failed to parse multipart request from cached bytes", e);
        }

        return cachedParts;
    }

    /**
     * Returns the named part of the multipart request.
     *
     * @param name the part name (form field name)
     * @return the part, or {@code null} if not found
     * @throws IOException never; the servlet API declares it
     * @throws ServletException as {@link #getParts()}
     */
    @Override
    public Part getPart(String name) throws IOException, ServletException {
        for (Part part : getParts()) {
            if (Objects.equals(part.getName(), name)) {
                return part;
            }
        }
        return null;
    }

    /**
     * Deletes the temporary files behind every part {@link #getParts()} parsed, so an upload
     * spooled to disk does not outlive its request. Does nothing when parts were never parsed and
     * may be called twice. A part that cannot be deleted is counted, not named: only the count is
     * logged.
     */
    void deleteParts() {
        Collection<Part> parts = cachedParts;
        if (parts == null) {
            return;
        }
        int failed = 0;
        for (Part part : parts) {
            try {
                part.delete();
            } catch (IOException | RuntimeException e) {
                failed++;
            }
        }
        if (failed > 0) {
            LOGGER.warn("Could not delete {} multipart temporary file(s) at the end of the request", failed);
        }
    }

    /** The client sent more than {@link #MAX_BODY_SIZE}. */
    static final class BodyTooLargeException extends FileUploadSizeException {

        private static final long serialVersionUID = 1L;

        BodyTooLargeException(long size) {
            super("Request body exceeds maximum allowed size of " + (MAX_BODY_SIZE / (1024 * 1024)) + " MB",
                    MAX_BODY_SIZE, size);
        }
    }

    private void cacheInputStream() throws IOException {
        if (getContentLengthLong() > MAX_BODY_SIZE) {
            throw new BodyTooLargeException(getContentLengthLong());
        }
        ExposedByteArrayOutputStream buffer = new ExposedByteArrayOutputStream();
        try {
            ServletInputStream input = super.getInputStream();
            long copied = IOUtils.copyLarge(input, buffer, 0, MAX_BODY_SIZE);
            if (copied >= MAX_BODY_SIZE && input.read() != -1) {
                throw new BodyTooLargeException(MAX_BODY_SIZE + 1);
            }
            buffer.freeze();
            cachedBytes = buffer; // Only assign after successful freeze
        } catch (UncheckedIOException e) {
            throw new IOException("Failed to cache request body", e);
        }
        // IOException propagates naturally — readBody() remembers it. RuntimeException is
        // not caught: it indicates a programming bug and must propagate to make the failure
        // visible.
    }

    /**
     * A {@link ByteArrayOutputStream} subclass that exposes its internal buffer and byte
     * count without copying. This allows zero-copy reads after the stream has been fully
     * written.
     *
     * <p>The buffer is shared — callers must not modify it. After {@link #freeze()} is
     * called, all mutating methods ({@code write}, {@code reset}) throw
     * {@link IllegalStateException}, enforcing the immutability contract at runtime.</p>
     *
     * <p>{@code cacheInputStream()} calls {@code freeze()} once writing is complete.
     * After that point, the buffer and count are stable for subsequent reads within
     * the same request-processing thread. This class is intended for single-thread-per-request
     * use as guaranteed by the servlet container's dispatch model. The {@code synchronized}
     * modifiers are retained as a defensive measure; this class adds synchronization to
     * methods like {@code writeBytes()} and {@code writeTo()} that the parent does not
     * synchronize, ensuring uniform locking across all entry points. They do not indicate
     * a design for concurrent use.</p>
     */
    static final class ExposedByteArrayOutputStream extends ByteArrayOutputStream {

        private volatile boolean frozen;

        /** Freezes this stream, preventing any further writes or resets. */
        synchronized void freeze() {
            this.frozen = true;
        }

        /**
         * Returns the internal byte buffer (may be larger than {@link #getCount()}).
         *
         * @throws IllegalStateException if the stream has not been frozen yet
         */
        synchronized byte[] getBuffer() {
            if (!frozen) {
                throw new IllegalStateException("Buffer must be frozen before reading");
            }
            return buf;
        }

        /**
         * Returns the number of valid bytes in {@link #getBuffer()}.
         *
         * @throws IllegalStateException if the stream has not been frozen yet
         */
        synchronized int getCount() {
            if (!frozen) {
                throw new IllegalStateException("Buffer must be frozen before reading");
            }
            return count;
        }

        @Override
        public synchronized void write(int b) {
            if (frozen) {
                throw new IllegalStateException("Buffer is frozen after cacheInputStream()");
            }
            super.write(b);
        }

        @Override
        public synchronized void write(byte[] b, int off, int len) {
            if (frozen) {
                throw new IllegalStateException("Buffer is frozen after cacheInputStream()");
            }
            super.write(b, off, len);
        }

        @Override
        public synchronized void write(byte[] b) throws IOException {
            if (frozen) {
                throw new IllegalStateException("Buffer is frozen after cacheInputStream()");
            }
            super.write(b);
        }

        @Override
        public synchronized void writeBytes(byte[] b) {
            if (frozen) {
                throw new IllegalStateException("Buffer is frozen after cacheInputStream()");
            }
            super.writeBytes(b);
        }

        /**
         * Disabled to prevent accidental memory copies. Use {@link #getBuffer()} and
         * {@link #getCount()} for zero-copy access.
         *
         * @throws UnsupportedOperationException always
         */
        @Override
        public synchronized byte[] toByteArray() {
            throw new UnsupportedOperationException(
                    "Use getBuffer()/getCount() for zero-copy access. "
                    + "toByteArray() is disabled to prevent accidental memory copies.");
        }

        @Override
        public synchronized void writeTo(OutputStream out) throws IOException {
            if (!frozen) {
                throw new IllegalStateException("Buffer must be frozen before reading");
            }
            out.write(buf, 0, count);
        }

        @Override
        public synchronized int size() {
            if (!frozen) {
                throw new IllegalStateException("Buffer must be frozen before reading");
            }
            return count;
        }

        @Override
        public synchronized String toString() {
            return "ExposedByteArrayOutputStream[frozen=" + frozen + ", count=" + (frozen ? count : "?") + "]";
        }

        @SuppressWarnings("deprecation")
        @Override
        public synchronized String toString(int hibyte) {
            throw new UnsupportedOperationException(
                    "toString(int) disabled to prevent accidental memory copies.");
        }

        @Override
        public synchronized String toString(String charsetName) {
            throw new UnsupportedOperationException(
                    "toString(String) disabled to prevent accidental memory copies.");
        }

        @Override
        public synchronized String toString(Charset charset) {
            throw new UnsupportedOperationException(
                    "toString(Charset) disabled to prevent accidental memory copies.");
        }

        @Override
        public synchronized void reset() {
            if (frozen) {
                throw new IllegalStateException("Buffer is frozen after cacheInputStream()");
            }
            super.reset();
        }
    }

    /* An inputstream which reads the cached request body */
    private static class CachedServletInputStream extends ServletInputStream {
        private final ByteArrayInputStream input;

        public CachedServletInputStream(ExposedByteArrayOutputStream cachedBytes) {
            // Use the internal buffer directly (no copy). The offset+length form of
            // ByteArrayInputStream limits readable bytes to exactly count, preventing
            // reads of uninitialized data beyond the valid region of the over-allocated buffer.
            input = new ByteArrayInputStream(cachedBytes.getBuffer(), 0, cachedBytes.getCount());
        }

        @Override
        public int read() throws IOException {
            return input.read();
        }

        // Delegate bulk reads to ByteArrayInputStream.read(byte[], int, int) which does
        // an arraycopy rather than the InputStream default which calls read() byte-by-byte.
        // Without this, the stream-based multipart parser reads large PDFs one byte at a
        // time, which is several orders of magnitude slower.
        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            return input.read(b, off, len);
        }

        @Override
        public boolean isFinished() {
            return input.available() == 0;
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public void setReadListener(ReadListener readListener) {

        }
    }

    /**
     * Adapts a Tomcat {@link FileItem} to the {@link Part} interface.
     *
     * <p>Used by {@link #getParts()} to wrap multipart parts parsed from the cached
     * request body. Methods delegate to the underlying {@code FileItem}, with minor
     * adaptations for API signature differences and null safety.</p>
     *
     * <p><strong>Naming inversion warning:</strong> {@code FileItem.getName()} returns
     * the submitted filename, while {@code Part.getName()} returns the form field name.
     * This adapter maps them correctly but the crossed naming is a maintenance hazard.</p>
     */
    private static class FileItemPart implements Part {

        private final FileItem fileItem;

        FileItemPart(FileItem fileItem) {
            this.fileItem = Objects.requireNonNull(fileItem, "fileItem must not be null");
        }

        @Override
        public InputStream getInputStream() throws IOException {
            return fileItem.getInputStream();
        }

        @Override
        public String getContentType() {
            return fileItem.getContentType();
        }

        /** Returns the form field name ({@code FileItem} calls this {@code getFieldName()}). */
        @Override
        public String getName() {
            return fileItem.getFieldName();
        }

        /** Returns the original client filename ({@code FileItem} calls this {@code getName()}). */
        @Override
        public String getSubmittedFileName() {
            return fileItem.getName();
        }

        @Override
        public long getSize() {
            return fileItem.getSize();
        }

        /**
         * Not supported. Callers should use {@link #getInputStream()} with
         * {@code PathValidationUtils.validatePath()} instead.
         *
         * @throws UnsupportedOperationException always
         */
        @Override
        public void write(String fileName) throws IOException {
            throw new UnsupportedOperationException(
                    "FileItemPart.write() is not supported. "
                    + "Use Part.getInputStream() with PathValidationUtils.validatePath() instead.");
        }

        @Override
        public void delete() throws IOException {
            try {
                fileItem.delete();
            } catch (UncheckedIOException e) {
                throw e.getCause();
            }
        }

        @Override
        public String getHeader(String name) {
            if (fileItem.getHeaders() == null) {
                return null;
            }
            return fileItem.getHeaders().getHeader(name);
        }

        @Override
        public Collection<String> getHeaders(String name) {
            if (fileItem.getHeaders() == null) {
                return Collections.emptyList();
            }
            List<String> result = new ArrayList<>();
            Iterator<String> it = fileItem.getHeaders().getHeaders(name);
            while (it.hasNext()) {
                result.add(it.next());
            }
            return result;
        }

        @Override
        public Collection<String> getHeaderNames() {
            if (fileItem.getHeaders() == null) {
                return Collections.emptyList();
            }
            List<String> result = new ArrayList<>();
            Iterator<String> it = fileItem.getHeaders().getHeaderNames();
            while (it.hasNext()) {
                result.add(it.next());
            }
            return result;
        }
    }
}
