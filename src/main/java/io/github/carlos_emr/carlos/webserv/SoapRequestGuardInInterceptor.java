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
package io.github.carlos_emr.carlos.webserv;

import com.google.common.base.Ascii;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.List;
import java.util.function.LongSupplier;

/** Reject unsupported transport encodings and bound both fixed and chunked bodies before XML parsing. */
public final class SoapRequestGuardInInterceptor {
    public static final long MAX_INBOUND_BODY_BYTES = 64L * 1024L * 1024L;
    static final long LOGIN_MAX_INBOUND_BODY_BYTES = 16L * 1024L;
    static final long DEFAULT_MAX_INBOUND_BODY_BYTES = 256L * 1024L;
    static final Duration LAB_RECEIVE_TIMEOUT = Duration.ofMinutes(5);
    static final Duration DEFAULT_RECEIVE_TIMEOUT = Duration.ofSeconds(30);
    private final long maxInboundBodyBytes;
    private final LongSupplier nanoTime;

    public SoapRequestGuardInInterceptor() { this(MAX_INBOUND_BODY_BYTES); }

    SoapRequestGuardInInterceptor(long limit) { this(limit, System::nanoTime); }

    SoapRequestGuardInInterceptor(long limit, LongSupplier nanoTime) {
        if (limit <= 0) throw new IllegalArgumentException("maxInboundBodyBytes must be positive");
        maxInboundBodyBytes = limit;
        this.nanoTime = nanoTime;
    }

    static long bodyLimitForService(String serviceName) {
        if (serviceName != null && Ascii.equalsIgnoreCase("LabUploadService", serviceName)) {
            return MAX_INBOUND_BODY_BYTES;
        }
        if (serviceName != null && Ascii.equalsIgnoreCase("LoginService", serviceName)) {
            return LOGIN_MAX_INBOUND_BODY_BYTES;
        }
        return DEFAULT_MAX_INBOUND_BODY_BYTES;
    }

    static Duration receiveTimeoutForService(String serviceName) {
        return serviceName != null && Ascii.equalsIgnoreCase("LabUploadService", serviceName)
                ? LAB_RECEIVE_TIMEOUT
                : DEFAULT_RECEIVE_TIMEOUT;
    }

    @SuppressFBWarnings(value = "SERVLET_CONTENT_TYPE",
            justification = "Reject unsupported multipart SOAP bodies before the XML parser reads them")
    InputStream open(SoapRequestContext context) throws IOException {
        HttpServletRequest request = context.request();
        var headers = context.headers();
        if (isMultipartMediaType(request.getContentType())
                || headers.getOrDefault("Content-Type", List.of()).stream().anyMatch(SoapRequestGuardInInterceptor::isMultipartMediaType)) {
            throw reject(context, HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE, "Multipart SOAP requests are not supported");
        }
        if (headers.getOrDefault("Content-Encoding", List.of()).stream().anyMatch(SoapRequestGuardInInterceptor::isNonIdentityEncoding)) {
            throw reject(context, HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE, "Compressed SOAP requests are not supported");
        }
        String serviceName = SoapEndpointSwitchInInterceptor.extractServiceNameFromPath(ContainerRequestPath.of(request));
        long effectiveLimit = Math.min(maxInboundBodyBytes, bodyLimitForService(serviceName));
        long declared = request.getContentLengthLong();
        for (String length : headers.getOrDefault("Content-Length", List.of())) {
            try {
                declared = Math.max(declared, Long.parseLong(length.trim()));
            } catch (NumberFormatException ignored) {
                // The container handles malformed transport headers. The stream cap applies independently.
            }
        }
        if (declared > effectiveLimit) throw tooLarge(context);
        return new BoundedSoapInputStream(request.getInputStream(), context, effectiveLimit,
                receiveTimeoutForService(serviceName).toNanos());
    }

    private static boolean isMultipartMediaType(String contentType) {
        if (contentType == null) return false;
        String lower = Ascii.toLowerCase(contentType);
        return lower.trim().startsWith("multipart/") || lower.contains("multipart/related");
    }

    private static boolean isNonIdentityEncoding(String headerValue) {
        if (headerValue == null || headerValue.isBlank()) {
            return false;
        }
        for (String token : headerValue.split(",")) {
            String trimmed = token.trim();
            if (!trimmed.isEmpty() && !Ascii.equalsIgnoreCase(trimmed, "identity")) {
                return true;
            }
        }
        return false;
    }

    private static SoapRequestRejection reject(SoapRequestContext context, int status, String text) {
        if (!context.response().isCommitted()) context.response().setHeader("Connection", "close");
        return new SoapRequestRejection(status, "Client", text);
    }

    private static SoapRequestRejection tooLarge(SoapRequestContext context) {
        return reject(context, HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, "SOAP request body exceeds maximum permitted size");
    }

    private final class BoundedSoapInputStream extends FilterInputStream {
        private final SoapRequestContext context;
        private final long bodyLimitBytes;
        private final long receiveTimeoutNanos;
        private final long started;
        private long bytesRead;

        private BoundedSoapInputStream(InputStream in, SoapRequestContext context,
                                       long bodyLimitBytes, long receiveTimeoutNanos) {
            super(in);
            this.context = context;
            this.bodyLimitBytes = bodyLimitBytes;
            this.receiveTimeoutNanos = receiveTimeoutNanos;
            started = nanoTime.getAsLong();
        }

        // The connector controls blocking socket reads. Check the receive budget between reads,
        // before XML conversion and operation dispatch.
        private void checkTime() {
            if (nanoTime.getAsLong() - started >= receiveTimeoutNanos) {
                throw reject(context, HttpServletResponse.SC_REQUEST_TIMEOUT, "SOAP request body receive timeout");
            }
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
            checkTime();
            int value = super.read();
            checkTime();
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
            long remaining = bodyLimitBytes - bytesRead;
            // Include the final byte or EOF probe at the limit in the receive budget.
            long limit = remaining == Long.MAX_VALUE ? Long.MAX_VALUE : remaining + 1L;
            int toRead = (int) Math.min(len, limit);
            checkTime();
            int n = super.read(b, off, toRead);
            checkTime();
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
            long remaining = bodyLimitBytes - bytesRead;
            long limit = remaining == Long.MAX_VALUE ? Long.MAX_VALUE : remaining + 1L;
            long toSkip = Math.min(n, limit);
            checkTime();
            long skipped = super.skip(toSkip);
            checkTime();
            if (skipped > 0) {
                recordBytes(skipped);
            }
            return skipped;
        }

        private void recordBytes(long count) {
            bytesRead += count;
            if (bytesRead > bodyLimitBytes) {
                throw tooLarge(context);
            }
        }
    }
}
