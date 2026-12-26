/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
package io.github.carlos_emr.carlos.webserv;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import jakarta.activation.DataHandler;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.cxf.attachment.AttachmentDataSource;
import org.apache.cxf.attachment.LazyAttachmentCollection;
import org.apache.cxf.interceptor.AttachmentInInterceptor;
import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.interceptor.StaxInInterceptor;
import org.apache.cxf.io.DelegatingInputStream;
import org.apache.cxf.message.Attachment;
import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageUtils;
import org.apache.cxf.phase.AbstractPhaseInterceptor;
import org.apache.cxf.phase.Phase;
import org.apache.cxf.transport.common.gzip.GZIPInInterceptor;
import org.apache.cxf.transport.http.AbstractHTTPDestination;
import org.apache.logging.log4j.Logger;

import io.github.carlos_emr.carlos.utility.MiscUtils;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collection;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;

/**
 * Early inbound SOAP security guard running in {@link Phase#RECEIVE} ahead of decompression,
 * attachment deserialization, and StAX parsing on all CARLOS SOAP server endpoints
 * (issues #6592, #6676, #6854).
 *
 * <p>Enforces four pre-authentication resource bounds:</p>
 * <ol>
 *   <li>Rejects any inbound {@code Content-Type: multipart/*} request with HTTP {@code 415
 *       Unsupported Media Type} before {@link GZIPInInterceptor} or
 *       {@link AttachmentInInterceptor} can materialize MIME parts or spill temporary files
 *       (zero CARLOS inbound SOAP endpoints accept MTOM/SwA attachments; outbound MCEDT
 *       clients use their own client configuration and are unaffected).</li>
 *   <li>Rejects any compressed inbound {@code Content-Encoding} (any value other than absent
 *       or {@code identity}) with HTTP {@code 415 Unsupported Media Type}, blocking pre-auth
 *       decompression bombs.</li>
 *   <li>Enforces a strict byte ceiling ({@link #MAX_INBOUND_BODY_BYTES}, 64 MiB) on both
 *       declared {@code Content-Length} and chunked/streamed request bodies, returning HTTP
 *       {@code 413 Content Too Large} before XML/SAAJ DOM parsing can consume unbounded
 *       memory, and clears {@link DelegatingInputStream} with {@code Connection: close} on
 *       rejections so CXF's {@code AbstractHTTPDestination.cacheInput()} does not drain up to
 *       16 MiB of rejected payloads off the socket.</li>
 *   <li>Releases and closes any cached {@link AttachmentDataSource} streams immediately in
 *       {@link #handleFault(Message)} as defense in depth so fault paths never leak spill files
 *       or open file descriptors.</li>
 * </ol>
 *
 * @since 2026-12-06
 */
public final class SoapRequestGuardInInterceptor extends AbstractPhaseInterceptor<Message> {

    private static final Logger logger = MiscUtils.getLogger();

    /** The one type CXF's {@code AttachmentInInterceptor} hands to its MIME deserializer. */
    private static final String CXF_ATTACHMENT_TYPE = "multipart/related";

    private static final String STREAM_LIMIT_FAULT = SoapRequestGuardInInterceptor.class.getName() + ".streamLimitFault";

    /** Maximum inbound SOAP request body size (64 MiB), matching bus.io.CachedOutputStream.MaxSize. */
    public static final long MAX_INBOUND_BODY_BYTES = 64L * 1024L * 1024L;

    private final long maxInboundBodyBytes;

    /**
     * Creates an inbound SOAP guard using {@link #MAX_INBOUND_BODY_BYTES}.
     */
    public SoapRequestGuardInInterceptor() {
        this(MAX_INBOUND_BODY_BYTES);
    }

    /**
     * Creates an inbound SOAP guard with a custom body size ceiling (primarily for unit tests).
     *
     * @param maxInboundBodyBytes long positive maximum number of inbound bytes permitted
     */
    SoapRequestGuardInInterceptor(long maxInboundBodyBytes) {
        super(Phase.RECEIVE);
        if (maxInboundBodyBytes <= 0) {
            throw new IllegalArgumentException("maxInboundBodyBytes must be positive");
        }
        this.maxInboundBodyBytes = maxInboundBodyBytes;
        addBefore(GZIPInInterceptor.class.getName());
        addBefore(AttachmentInInterceptor.class.getName());
        addBefore(StaxInInterceptor.class.getName());
    }

    /**
     * Validates inbound SOAP transport media type, content encoding, and body size ceiling before
     * any decompression, attachment parsing, or XML parsing occurs.
     *
     * @param message Message the incoming CXF message
     * @throws Fault with HTTP 415 for multipart or compressed requests, or HTTP 413 when the
     *               declared body length exceeds the configured ceiling
     */
    @Override
    public void handleMessage(Message message) throws Fault {
        if (MessageUtils.isRequestor(message)) {
            return;
        }
        HttpServletRequest request = (HttpServletRequest) message.get(AbstractHTTPDestination.HTTP_REQUEST);

        if (isMultipartRequest(message, request)) {
            throw earlyClientFault(message, HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE,
                    "Multipart SOAP requests are not supported");
        }

        if (hasCompressedContentEncoding(message, request)) {
            throw earlyClientFault(message, HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE,
                    "Compressed SOAP requests are not supported");
        }

        long declaredLength = resolveDeclaredContentLength(message, request);
        if (declaredLength > maxInboundBodyBytes) {
            throw bodyTooLargeFault(message);
        }

        InputStream input = message.getContent(InputStream.class);
        if (input != null) {
            wrapMessageInputStream(message, input, maxInboundBodyBytes);
        }
    }

    /**
     * Preserves the streamed body limit rejection and promptly releases cached attachment streams.
     *
     * @param message Message the faulted CXF message
     */
    @Override
    public void handleFault(Message message) {
        // CXF's WireTapIn wraps a fault raised during a read in a generic server fault.
        // Restore only this guard's rejection before CXF selects the SOAP code and HTTP status.
        if (message != null && message.remove(STREAM_LIMIT_FAULT) instanceof Fault fault) {
            message.setContent(Exception.class, fault);
        }
        closeLoadedAttachmentCaches(message);
    }

    /**
     * Releases and closes cached {@link AttachmentDataSource} streams on any already-loaded
     * attachments of {@code message} without triggering lazy deserialization of unread MIME parts.
     *
     * @param message Message the CXF message to clean up
     */
    static void closeLoadedAttachmentCaches(Message message) {
        if (message == null) {
            return;
        }
        Collection<Attachment> attachments = message.getAttachments();
        if (attachments == null) {
            return;
        }
        Collection<Attachment> loaded = attachments instanceof LazyAttachmentCollection lazy
                ? lazy.getLoadedAttachments()
                : attachments;
        for (Attachment attachment : loaded) {
            if (attachment == null) {
                continue;
            }
            try {
                DataHandler handler = attachment.getDataHandler();
                if (handler != null
                        && handler.getDataSource() instanceof AttachmentDataSource cache
                        && cache.isCached()) {
                    // Release any temp-file hold before closing the stream so CachedOutputStream
                    // deletes the spill file immediately when the last reader closes.
                    cache.release();
                    InputStream reader = cache.getInputStream();
                    if (reader != null) {
                        reader.close();
                    }
                }
            } catch (IOException | RuntimeException e) {
                logger.debug("Ignoring failure to close cached SOAP attachment stream: {}", e.getClass().getName());
            }
        }
    }

    private static void wrapMessageInputStream(Message message, InputStream input, long limit) {
        DelegatingInputStream delegating = message.getContent(DelegatingInputStream.class);
        if (delegating != null && input == delegating) {
            InputStream underlying = delegating.getInputStream();
            if (underlying != null) {
                delegating.setInputStream(new BoundedSoapInputStream(underlying, limit, message));
            }
            return;
        }
        InputStream bounded = new BoundedSoapInputStream(input, limit, message);
        message.setContent(InputStream.class, bounded);
        if (delegating != null) {
            delegating.setInputStream(bounded);
        }
    }

    private static void prepareEarlyRejection(Message message) {
        if (message == null) {
            return;
        }
        message.setContent(DelegatingInputStream.class, null);
        Object rawResponse = message.get(AbstractHTTPDestination.HTTP_RESPONSE);
        if (rawResponse instanceof HttpServletResponse response && !response.isCommitted()) {
            response.setHeader("Connection", "close");
        }
    }

    private static boolean isMultipartRequest(Message message, HttpServletRequest request) {
        Object msgContentType = message.get(Message.CONTENT_TYPE);
        if (msgContentType instanceof String ct && isMultipartMediaType(ct)) {
            return true;
        }
        if (request != null && isMultipartMediaType(requestContentType(request))) {
            return true;
        }
        Map<String, List<String>> headers = protocolHeaders(message);
        if (headers != null) {
            for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
                if (asciiEqualsIgnoreCase(entry.getKey(), "content-type") && entry.getValue() != null) {
                    for (String value : entry.getValue()) {
                        if (isMultipartMediaType(value)) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    // FindSecBugs SERVLET_CONTENT_TYPE: client Content-Type is inspected only to refuse multipart/*
    // SOAP requests with HTTP 415; it is never trusted to bypass validation or echoed back.
    @SuppressFBWarnings(value = "SERVLET_CONTENT_TYPE",
            justification = "client Content-Type is inspected only to refuse multipart/* SOAP requests with HTTP 415; never trusted to bypass validation or echoed")
    private static String requestContentType(HttpServletRequest request) {
        return request.getContentType();
    }

    /**
     * Refuses a {@code multipart/*} media type, and also any value that contains
     * {@code multipart/related} elsewhere (for example in a parameter): CXF's
     * {@code AttachmentInInterceptor} parses the body as MIME whenever that string appears
     * anywhere in the Content-Type ({@code AttachmentUtil.isTypeSupported}), so the guard must
     * refuse at least everything CXF would parse.
     */
    private static boolean isMultipartMediaType(String contentType) {
        return contentType != null && (asciiStartsWithIgnoreCase(contentType.trim(), "multipart/")
                || asciiContainsIgnoreCase(contentType, CXF_ATTACHMENT_TYPE));
    }

    private static boolean hasCompressedContentEncoding(Message message, HttpServletRequest request) {
        Map<String, List<String>> headers = protocolHeaders(message);
        if (headers != null) {
            for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
                if (asciiEqualsIgnoreCase(entry.getKey(), "content-encoding") && entry.getValue() != null) {
                    for (String value : entry.getValue()) {
                        if (isNonIdentityEncoding(value)) {
                            return true;
                        }
                    }
                }
            }
        }
        if (request != null) {
            Enumeration<String> encodings = request.getHeaders("Content-Encoding");
            if (encodings != null) {
                while (encodings.hasMoreElements()) {
                    if (isNonIdentityEncoding(encodings.nextElement())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean isNonIdentityEncoding(String headerValue) {
        if (headerValue == null || headerValue.isBlank()) {
            return false;
        }
        for (String token : headerValue.split(",")) {
            String trimmed = token.trim();
            if (!trimmed.isEmpty() && !asciiEqualsIgnoreCase(trimmed, "identity")) {
                return true;
            }
        }
        return false;
    }

    private static long resolveDeclaredContentLength(Message message, HttpServletRequest request) {
        long maxDeclared = -1L;
        if (request != null) {
            maxDeclared = Math.max(maxDeclared, request.getContentLengthLong());
        }
        Map<String, List<String>> headers = protocolHeaders(message);
        if (headers != null) {
            for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
                if (asciiEqualsIgnoreCase(entry.getKey(), "content-length") && entry.getValue() != null) {
                    for (String value : entry.getValue()) {
                        if (value == null || value.isBlank()) {
                            continue;
                        }
                        try {
                            maxDeclared = Math.max(maxDeclared, Long.parseLong(value.trim()));
                        } catch (NumberFormatException ignored) {
                            // Leave malformed headers to the servlet container; stream cap still applies.
                        }
                    }
                }
            }
        }
        return maxDeclared;
    }

    private static boolean asciiEqualsIgnoreCase(String actual, String expected) {
        if (actual == null || actual.length() != expected.length()) {
            return false;
        }
        for (int i = 0; i < actual.length(); i++) {
            if (toAsciiLower(actual.charAt(i)) != toAsciiLower(expected.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static boolean asciiStartsWithIgnoreCase(String value, String prefix) {
        if (value == null || value.length() < prefix.length()) {
            return false;
        }
        for (int i = 0; i < prefix.length(); i++) {
            if (toAsciiLower(value.charAt(i)) != toAsciiLower(prefix.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static boolean asciiContainsIgnoreCase(String value, String needle) {
        for (int start = 0; start <= value.length() - needle.length(); start++) {
            int i = 0;
            while (i < needle.length()
                    && toAsciiLower(value.charAt(start + i)) == toAsciiLower(needle.charAt(i))) {
                i++;
            }
            if (i == needle.length()) {
                return true;
            }
        }
        return false;
    }

    private static char toAsciiLower(char c) {
        return c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, List<String>> protocolHeaders(Message message) {
        return (Map<String, List<String>>) message.get(Message.PROTOCOL_HEADERS);
    }

    private static Fault bodyTooLargeFault(Message message) {
        return earlyClientFault(message, HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE,
                "SOAP request body exceeds maximum permitted size");
    }

    private static Fault earlyClientFault(Message message, int statusCode, String text) {
        prepareEarlyRejection(message);
        Fault fault = new Fault(new IllegalArgumentException(text), Fault.FAULT_CODE_CLIENT);
        fault.setStatusCode(statusCode);
        return fault;
    }

    /**
     * InputStream decorator that aborts inbound SOAP parsing with an HTTP 413 {@link Fault}
     * immediately upon reading past the configured byte limit.
     */
    private static final class BoundedSoapInputStream extends FilterInputStream {
        private final long maxBytes;
        private final Message message;
        private long bytesRead;

        private BoundedSoapInputStream(InputStream in, long maxBytes, Message message) {
            super(in);
            this.maxBytes = maxBytes;
            this.message = message;
        }

        @Override
        public boolean markSupported() {
            return false;
        }

        @Override
        public synchronized void mark(int readlimit) {
            // Mark/reset disabled so downstream callers cannot desync bytesRead.
        }

        @Override
        public synchronized void reset() throws IOException {
            throw new IOException("mark/reset not supported");
        }

        @Override
        public int read() throws IOException {
            int value = super.read();
            if (value != -1) {
                recordBytes(1);
            }
            return value;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (len == 0) {
                return 0;
            }
            long remaining = maxBytes - bytesRead;
            if (remaining <= 0) {
                if (super.read() != -1) {
                    throw tooLargeFault();
                }
                return -1;
            }
            // Read at most remaining + 1 bytes so we detect overflow without allocating extra buffers.
            long limit = remaining == Long.MAX_VALUE ? Long.MAX_VALUE : remaining + 1L;
            int toRead = (int) Math.min(len, limit);
            int n = super.read(b, off, toRead);
            if (n > 0) {
                recordBytes(n);
            }
            return n;
        }

        @Override
        public long skip(long n) throws IOException {
            if (n <= 0) {
                return 0;
            }
            long remaining = maxBytes - bytesRead;
            long limit = remaining == Long.MAX_VALUE ? Long.MAX_VALUE : remaining + 1L;
            long toSkip = Math.min(n, limit);
            long skipped = super.skip(toSkip);
            if (skipped > 0) {
                recordBytes(skipped);
            }
            return skipped;
        }

        private void recordBytes(long count) {
            bytesRead += count;
            if (bytesRead > maxBytes) {
                throw tooLargeFault();
            }
        }

        private Fault tooLargeFault() {
            Fault fault = bodyTooLargeFault(message);
            message.put(STREAM_LIMIT_FAULT, fault);
            return fault;
        }
    }
}
