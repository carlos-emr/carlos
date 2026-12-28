/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration;

import io.github.carlos_emr.carlos.utility.AsciiStrings;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import jakarta.xml.soap.SOAPException;
import jakarta.xml.ws.WebServiceException;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocketFactory;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Proxy;
import java.net.URI;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * A single Ontario SOAP 1.1 HTTPS exchange. Keep status even if the body cannot be read
 * so OLIS can distinguish a lost response from a connection that was never established.
 */
public class SoapHttpsTransport {
    private final URI endpoint;
    private final ResponseCache cache;
    private boolean overLimit;
    private Integer status;
    private String contentType;

    public SoapHttpsTransport(URI endpoint, ResponseCache cache) {
        this.endpoint = requireHttps(endpoint);
        this.cache = cache;
    }

    /** Validate before caching a port, as well as for directly constructed exchanges. */
    public static URI requireHttps(URI endpoint) {
        if (!AsciiStrings.equalsIgnoreCase("https", endpoint.getScheme())) {
            throw new IllegalArgumentException("Expected a bounded HTTPS service");
        }
        return endpoint;
    }

    public boolean overLimit() { return overLimit; }
    public Integer status() { return status; }
    public String contentType() { return contentType; }

    /** OLIS connects directly to its previously validated destination addresses. */
    protected HttpsURLConnection openHttpsConnection(URL url) throws IOException {
        return (HttpsURLConnection) url.openConnection(Proxy.NO_PROXY);
    }

    @FunctionalInterface
    public interface Body {
        void writeTo(OutputStream output) throws IOException, SOAPException;
    }

    public record Request(SSLSocketFactory tls, int connectTimeout, int readTimeout,
                          String contentType, String soapAction, Body body) { }

    /** Stream once, without redirects or automatic retries. The caller owns the bounded replay. */
    public InputStream post(Request request) {
        try {
            var connection = openHttpsConnection(endpoint.toURL());
            try {
                connection.setInstanceFollowRedirects(false);
                connection.setUseCaches(false);
                connection.setSSLSocketFactory(request.tls());
                connection.setConnectTimeout(request.connectTimeout());
                connection.setReadTimeout(request.readTimeout());
                connection.setRequestMethod("POST");
                connection.setDoOutput(true);
                connection.setChunkedStreamingMode(8192);
                connection.setRequestProperty("Content-Type", request.contentType());
                connection.setRequestProperty("SOAPAction", '"' + request.soapAction() + '"');
                try (var output = connection.getOutputStream()) {
                    request.body().writeTo(output);
                }
                status = connection.getResponseCode();
                contentType = connection.getContentType();
                if (status != 200 && status != 500) {
                    throw new WebServiceException("Unexpected SOAP HTTP status " + status);
                }
                String encoding = connection.getContentEncoding();
                if (encoding != null && !AsciiStrings.equalsIgnoreCase("identity", encoding)) {
                    throw new WebServiceException("Unexpected SOAP response encoding");
                }
                long length = connection.getContentLengthLong();
                var input = status == 500 ? connection.getErrorStream() : connection.getInputStream();
                if (input == null) throw new WebServiceException("Missing SOAP response");
                return cache.read(input, length);
            } finally {
                connection.disconnect();
            }
        } catch (LimitExceeded e) {
            overLimit = true;
            throw new WebServiceException("SOAP response exceeds configured limit");
        } catch (IOException | SOAPException e) {
            throw new WebServiceException(e);
        }
    }

    private static final class LimitExceeded extends IOException {
        private static final long serialVersionUID = 1L;
    }

    /**
     * One replay per response. Large replies use a unique temporary file deleted on close.
     * Partial files are removed immediately on failure, including a timeout or truncated reply.
     */
    public record ResponseCache(long limit, long threshold, Path directory) {
        public ResponseCache {
            if (limit <= 0 || threshold < 0) throw new IllegalArgumentException("Invalid SOAP cache bounds");
        }

        public InputStream read(InputStream input, long length) throws IOException {
            Path spill = null;
            try {
                byte[] prefix;
                try (input) {
                    if (length > limit) throw new LimitExceeded();
                    int bufferSize = (int) Math.min(Math.min(limit, threshold), Integer.MAX_VALUE - 9L);
                    prefix = input.readNBytes(bufferSize + 1);
                    long size = prefix.length;
                    if (size > limit) throw new LimitExceeded();
                    if (size > bufferSize) {
                        spill = directory == null ? PathValidationUtils.createSecureTempFile("ebs-", ".tmp").toPath()
                                : Files.createTempFile(directory, "ebs-", ".tmp");
                        try (var file = Files.newOutputStream(spill)) {
                            file.write(prefix);
                            byte[] buffer = new byte[16384];
                            for (int n; (n = input.read(buffer)) != -1;) {
                                if (n > limit - size) throw new LimitExceeded();
                                file.write(buffer, 0, n);
                                size += n;
                            }
                        }
                    }
                    if (length >= 0 && size != length) throw new IOException("Truncated SOAP response");
                }
                if (spill == null) return new ByteArrayInputStream(prefix);
                var replay = Files.newInputStream(spill, StandardOpenOption.DELETE_ON_CLOSE);
                spill = null;
                return replay;
            } finally {
                if (spill != null) Files.deleteIfExists(spill);
            }
        }
    }
}
