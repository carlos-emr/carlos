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
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * HttpServletRequestWrapper that allows for multiple reads of multipart/form-data.
 *
 * <p>Also parses multipart text form fields so that {@link #getParameter(String)} works
 * at the filter level. Without this, Tomcat 11 returns {@code null} for
 * {@code getParameter()} on multipart requests processed outside a
 * {@code @MultipartConfig}-annotated servlet — which breaks CSRFGuard token extraction.</p>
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

    /** Maximum request body size (50 MB) to match servlet multipart and Struts upload limits. */
    static final long MAX_BODY_SIZE = 50L * 1024 * 1024;

    /** Maximum multipart part count to avoid excessive form-field allocation during CSRF extraction. */
    static final int MAX_MULTIPART_PART_COUNT = 256;

    /**
     * Longest boundary RFC 2046 section 5.1.1 allows: {@code boundary := 0*69<bchars> bcharsnospace}.
     * A longer or malformed boundary is refused, not searched for.
     */
    static final int MAX_BOUNDARY_LENGTH = 70;

    /**
     * Longest header block of one part that the field parser reads (10 KiB, the part-header limit
     * commons-fileupload has long applied). Parsing stops at a part whose blank line is further
     * away, so a body without one cannot make the parser copy and match megabytes of "headers".
     */
    static final int MAX_PART_HEADER_SIZE = 10 * 1024;

    /** The RFC 2046 {@code bchars}: letters, digits, {@code '()+_,-./:=?} and space. */
    private static final String BOUNDARY_CHARACTERS =
            "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz'()+_,-./:=? ";

    /** Lazily parsed multipart text form field parameters. {@code null} means not yet parsed. */
    private Map<String, List<String>> multipartParams;

    /** Lazily parsed multipart parts for {@link #getParts()}. {@code null} means not yet parsed. */
    private Collection<Part> cachedParts;

    private static final Pattern FIELD_NAME_PATTERN =
            Pattern.compile("\\bname=\"([^\"]+)\"", Pattern.CASE_INSENSITIVE);

    private static final BytePattern HEADER_BODY_SEPARATOR =
            new BytePattern("\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1));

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
        if (cachedBytes == null) {
            cacheInputStream();
        }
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
        if (cachedBytes == null) {
            cacheInputStream();
        }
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
     * parses text form fields from the cached body since Tomcat 11 does not make them
     * available via {@code getParameter()} at the filter level.
     *
     * @param name the parameter name
     * @return the first value, or {@code null} if not found
     */
    @Override
    public String getParameter(String name) {
        // Check multipart-parsed params first (these are invisible to the wrapped request)
        Map<String, List<String>> parsed = getParsedMultipartParams();
        List<String> values = parsed.get(name);
        if (values != null && !values.isEmpty()) {
            return values.get(0);
        }
        return super.getParameter(name);
    }

    @Override
    public Map<String, String[]> getParameterMap() {
        Map<String, List<String>> parsed = getParsedMultipartParams();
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
        Map<String, List<String>> parsed = getParsedMultipartParams();
        if (parsed.isEmpty()) {
            return super.getParameterNames();
        }
        Set<String> names = new LinkedHashSet<>();
        Enumeration<String> origNames = super.getParameterNames();
        while (origNames.hasMoreElements()) {
            names.add(origNames.nextElement());
        }
        names.addAll(parsed.keySet());
        return Collections.enumeration(names);
    }

    @Override
    public String[] getParameterValues(String name) {
        Map<String, List<String>> parsed = getParsedMultipartParams();
        List<String> values = parsed.get(name);
        if (values != null) {
            return values.toArray(new String[0]);
        }
        return super.getParameterValues(name);
    }

    // ------------------------------------------------------------------
    // getParts() / getPart() — multipart Part parsing from cached body
    // ------------------------------------------------------------------

    /**
     * Returns all parts of the multipart request, parsed from the cached body.
     *
     * <p>Uses Tomcat's bundled {@code FileUpload} parser (the same parser Tomcat uses
     * internally for {@code @MultipartConfig} servlets) to parse parts from the cached
     * bytes, then wraps each {@code FileItem} in a {@link FileItemPart} adapter.</p>
     *
     * @return an unmodifiable collection of all parts
     * @throws IOException if caching or parsing the request body fails
     * @throws ServletException if the multipart parsing fails
     */
    @Override
    public Collection<Part> getParts() throws IOException, ServletException {
        if (cachedParts != null) {
            return cachedParts;
        }

        String contentType = getContentType();
        if (contentType == null || !contentType.toLowerCase(Locale.ROOT).startsWith("multipart/")) {
            return super.getParts();
        }

        if (cachedBytes == null) {
            try {
                cacheInputStream();
            } catch (IOException e) {
                LOGGER.error("Failed to cache multipart input stream for getParts() "
                        + "(URI: {}). File upload will fail for this request.",
                        getRequestURI(), e);
                throw e;
            }
        }

        try {
            DiskFileItemFactory factory = new DiskFileItemFactory();
            factory.setSizeThreshold(1024 * 1024); // 1 MB — matches web.xml file-size-threshold

            FileUpload upload = new FileUpload();
            upload.setFileItemFactory(factory);
            // Enforce the same 50 MB ceiling used by servlet multipart-config and
            // struts.multipart.maxSize so multipart uploads fail consistently.
            upload.setFileSizeMax(MAX_BODY_SIZE);
            upload.setSizeMax(MAX_BODY_SIZE);
            upload.setFileCountMax(MAX_MULTIPART_PART_COUNT);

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
     * @throws IOException if caching or parsing the request body fails
     * @throws ServletException if the multipart parsing fails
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

    /**
     * Lazily parses multipart text form fields from the cached body.
     * Triggers input stream caching if not already done (CSRFGuard calls
     * {@code getParameter()} before any stream reads).
     *
     * @return parsed parameters (never {@code null}; empty map for non-multipart requests)
     */
    private Map<String, List<String>> getParsedMultipartParams() {
        if (multipartParams != null) {
            return multipartParams;
        }

        String contentType = getContentType();
        if (contentType == null || !contentType.toLowerCase(Locale.ROOT).startsWith("multipart/")) {
            multipartParams = Collections.emptyMap();
            return multipartParams;
        }

        // Ensure the input stream has been cached -- getParameter() may be called before
        // getInputStream(), e.g. by CSRFGuard's CsrfValidator at the filter level.
        if (cachedBytes == null) {
            try {
                cacheInputStream();
            } catch (IOException e) {
                LOGGER.error("Failed to cache multipart input stream for parameter extraction "
                        + "(URI: {}). CSRF token extraction will fail for this request.",
                        getRequestURI(), e);
                multipartParams = Collections.emptyMap();
                return multipartParams;
            }
        }

        try {
            multipartParams = parseMultipartFormFields(cachedBytes.getBuffer(), cachedBytes.getCount(), contentType);
        } catch (IllegalStateException e) {
            LOGGER.error("Buffer not in expected frozen state during multipart param extraction "
                    + "(URI: {}). CSRF token extraction will fail for this request.",
                    getRequestURI(), e);
            multipartParams = Collections.emptyMap();
        } catch (RuntimeException e) {
            LOGGER.error("Failed to parse multipart form fields (URI: {}). "
                    + "CSRF token extraction will fail for this request.",
                    getRequestURI(), e);
            multipartParams = Collections.emptyMap();
        }
        return multipartParams;
    }

    /** The client sent more than {@link #MAX_BODY_SIZE}. */
    static final class BodyTooLargeException extends IOException {

        private static final long serialVersionUID = 1L;

        BodyTooLargeException(String message) {
            super(message);
        }
    }

    private void cacheInputStream() throws IOException {
        ExposedByteArrayOutputStream buffer = new ExposedByteArrayOutputStream();
        try {
            ServletInputStream input = super.getInputStream();
            long copied = IOUtils.copyLarge(input, buffer, 0, MAX_BODY_SIZE);
            if (copied >= MAX_BODY_SIZE && input.read() != -1) {
                throw new BodyTooLargeException("Request body exceeds maximum allowed size of "
                        + (MAX_BODY_SIZE / (1024 * 1024)) + " MB");
            }
            buffer.freeze();
            cachedBytes = buffer; // Only assign after successful freeze
        } catch (UncheckedIOException e) {
            throw new IOException("Failed to cache request body", e);
        }
        // IOException propagates naturally — cachedBytes remains null so callers
        // will see uncached state. RuntimeException is not caught: it indicates a
        // programming bug and must propagate to make the failure visible.
    }

    // ------------------------------------------------------------------
    // Multipart form field parser
    // ------------------------------------------------------------------

    /**
     * Parses text form fields (fields without a {@code filename} attribute) from a
     * multipart/form-data body. File upload parts are skipped.
     *
     * <p>This exists because Tomcat 11 does not expose multipart form fields via
     * {@code getParameter()} at the filter level (requires {@code @MultipartConfig}
     * on the target servlet). CSRFGuard calls {@code getParameter(tokenName)} to
     * validate tokens, so the CSRF token embedded in the multipart body must be
     * extractable.</p>
     *
     * <p>The body is attacker-shaped, so the work is bounded: a boundary that is not a valid
     * RFC 2046 boundary yields no fields, both searches run in linear time, a part's header
     * block may not exceed {@link #MAX_PART_HEADER_SIZE}, and at most
     * {@link #MAX_MULTIPART_PART_COUNT} parts are read.</p>
     *
     * @param body        the raw request body bytes (may be larger than {@code bodyLength})
     * @param bodyLength  the number of valid bytes in {@code body}
     * @param contentType the Content-Type header value (must start with "multipart/")
     * @return a map of field name to list of values (text fields only)
     */
    static Map<String, List<String>> parseMultipartFormFields(byte[] body, int bodyLength, String contentType) {
        String boundary = extractBoundary(contentType);
        if (boundary == null) {
            return Collections.emptyMap();
        }

        Map<String, List<String>> params = new LinkedHashMap<>();
        BytePattern boundaryMarker = new BytePattern(("--" + boundary).getBytes(StandardCharsets.ISO_8859_1));

        int pos = boundaryMarker.indexIn(body, bodyLength, 0);
        if (pos < 0) {
            return Collections.emptyMap();
        }

        int partCount = 0;
        while (pos >= 0) {
            pos += boundaryMarker.length();
            if (pos + 2 > bodyLength) {
                break;
            }

            // Final boundary ends with "--"
            if (body[pos] == '-' && body[pos + 1] == '-') {
                break;
            }

            partCount++;
            if (partCount > MAX_MULTIPART_PART_COUNT) {
                throw new IllegalArgumentException("Multipart part count exceeds maximum allowed "
                        + MAX_MULTIPART_PART_COUNT);
            }

            // Skip CRLF after boundary marker
            if (pos + 1 < bodyLength && body[pos] == '\r' && body[pos + 1] == '\n') {
                pos += 2;
            }

            // Find the blank line separating headers from body. It must start within
            // MAX_PART_HEADER_SIZE bytes of the part; a part without one there ends the parse.
            int headerSearchEnd = (int) Math.min(bodyLength,
                    (long) pos + MAX_PART_HEADER_SIZE + HEADER_BODY_SEPARATOR.length());
            int headerEnd = HEADER_BODY_SEPARATOR.indexIn(body, headerSearchEnd, pos);
            if (headerEnd < 0) {
                break;
            }

            String headers = new String(body, pos, headerEnd - pos, StandardCharsets.ISO_8859_1);
            int bodyStart = headerEnd + HEADER_BODY_SEPARATOR.length();

            // Find the next boundary
            int nextBoundary = boundaryMarker.indexIn(body, bodyLength, bodyStart);
            if (nextBoundary < 0) {
                break;
            }

            // Part body ends before the CRLF that precedes the next boundary
            int bodyEnd = nextBoundary - 2;
            if (bodyEnd < bodyStart) {
                bodyEnd = bodyStart;
            }

            // Only extract text fields (parts WITHOUT a filename attribute)
            String name = extractFieldName(headers);
            if (name != null && !hasFilename(headers)) {
                String value = new String(body, bodyStart, bodyEnd - bodyStart, StandardCharsets.UTF_8);
                params.computeIfAbsent(name, k -> new ArrayList<>()).add(value);
            }

            pos = nextBoundary;
        }

        return params;
    }

    /**
     * Reports whether a multipart Content-Type carries a boundary this class will parse: present,
     * and a valid RFC 2046 boundary (1 to {@link #MAX_BOUNDARY_LENGTH} characters from
     * {@code bchars}, not ending in a space).
     *
     * <p>{@link CarlosCsrfGuardFilter} refuses a protected multipart request that fails this
     * before buffering its body.</p>
     *
     * @param contentType the Content-Type header value, may be {@code null}
     * @return {@code true} if the boundary parameter is present and valid
     */
    static boolean hasValidBoundary(String contentType) {
        return contentType != null && extractBoundary(contentType) != null;
    }

    /**
     * Extracts the boundary parameter from a multipart Content-Type header.
     *
     * @param contentType e.g. {@code "multipart/form-data; boundary=----WebKit..."}
     * @return the boundary string, or {@code null} if absent or not a valid RFC 2046 boundary
     */
    private static String extractBoundary(String contentType) {
        for (String part : contentType.split(";")) {
            String trimmed = part.trim();
            if (trimmed.toLowerCase(Locale.ROOT).startsWith("boundary=")) {
                String boundary = trimmed.substring("boundary=".length()).trim();
                if (boundary.startsWith("\"") && boundary.endsWith("\"") && boundary.length() >= 2) {
                    boundary = boundary.substring(1, boundary.length() - 1);
                }
                return isRfc2046Boundary(boundary) ? boundary : null;
            }
        }
        return null;
    }

    /**
     * Checks a boundary against RFC 2046 section 5.1.1: 1 to 70 {@code bchars}, the last of
     * which is not a space.
     */
    private static boolean isRfc2046Boundary(String boundary) {
        int length = boundary.length();
        if (length == 0 || length > MAX_BOUNDARY_LENGTH || boundary.charAt(length - 1) == ' ') {
            return false;
        }
        for (int i = 0; i < length; i++) {
            if (BOUNDARY_CHARACTERS.indexOf(boundary.charAt(i)) < 0) {
                return false;
            }
        }
        return true;
    }

    /**
     * Extracts the {@code name} attribute from a Content-Disposition header.
     *
     * @param headers the raw part headers
     * @return the field name, or {@code null} if not found
     */
    private static String extractFieldName(String headers) {
        Matcher matcher = FIELD_NAME_PATTERN.matcher(headers);
        return matcher.find() ? matcher.group(1) : null;
    }

    /**
     * Checks whether the part headers contain a {@code filename} attribute,
     * indicating a file upload rather than a text form field.
     */
    private static boolean hasFilename(String headers) {
        return headers.toLowerCase(Locale.ROOT).contains("filename=");
    }

    /**
     * A byte sequence searched for in linear time (Knuth-Morris-Pratt).
     *
     * <p>The naive search this replaces compared up to the whole pattern at every position, so a
     * body made of near-copies of the boundary cost body length times boundary length. Here every
     * byte of the body is compared a bounded number of times, whatever the body holds.</p>
     *
     * <p>Package-private so a unit test can pin {@link #fallback}, the table that bound rests on,
     * without timing the scan.</p>
     */
    static final class BytePattern {

        private final byte[] pattern;

        /**
         * {@code fallback[i]} is the length of the longest proper prefix of
         * {@code pattern[0..i]} that is also a suffix of it: where a partial match resumes after
         * a mismatch, without re-reading the body.
         */
        final int[] fallback;

        BytePattern(byte[] pattern) {
            this.pattern = pattern;
            this.fallback = new int[pattern.length];
            int matched = 0;
            for (int i = 1; i < pattern.length; i++) {
                while (matched > 0 && pattern[i] != pattern[matched]) {
                    matched = fallback[matched - 1];
                }
                if (pattern[i] == pattern[matched]) {
                    matched++;
                }
                fallback[i] = matched;
            }
        }

        int length() {
            return pattern.length;
        }

        /**
         * Finds the first occurrence at or after {@code fromIndex} that lies wholly within the
         * first {@code sourceLength} bytes of {@code source}.
         *
         * @param source       the bytes to search
         * @param sourceLength the number of valid bytes in {@code source}
         * @param fromIndex    the index to start searching from
         * @return the index of the first match, or {@code -1} if there is none
         */
        int indexIn(byte[] source, int sourceLength, int fromIndex) {
            int matched = 0;
            for (int i = fromIndex; i < sourceLength; i++) {
                while (matched > 0 && source[i] != pattern[matched]) {
                    matched = fallback[matched - 1];
                }
                if (source[i] == pattern[matched]) {
                    matched++;
                    if (matched == pattern.length) {
                        return i - pattern.length + 1;
                    }
                }
            }
            return -1;
        }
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
        // Without this, the Struts2 stream-based multipart parser reads large PDFs one
        // byte at a time, which is several orders of magnitude slower.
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
