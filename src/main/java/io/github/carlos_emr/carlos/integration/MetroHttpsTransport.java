/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration;

import com.google.common.io.Closer;
import com.sun.xml.ws.api.WSService;
import com.sun.xml.ws.api.message.Packet;
import com.sun.xml.ws.api.pipe.ClientTubeAssemblerContext;
import com.sun.xml.ws.api.pipe.Codec;
import com.sun.xml.ws.api.pipe.TransportTubeFactory;
import com.sun.xml.ws.api.pipe.Tube;
import com.sun.xml.ws.api.pipe.TubeCloner;
import com.sun.xml.ws.api.server.Container;
import com.sun.xml.ws.transport.http.client.HttpClientTransport;
import com.sun.xml.ws.transport.http.client.HttpTransportPipe;
import io.github.carlos_emr.carlos.utility.AsciiStrings;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import jakarta.xml.ws.Service;
import jakarta.xml.ws.WebServiceException;

import javax.net.ssl.HttpsURLConnection;
import javax.xml.namespace.QName;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.io.InputStream;
import java.net.Proxy;
import java.net.URI;
import java.net.URL;
import java.util.List;
import java.util.Map;

/** Per-dispatch Metro transport extension. No global transport or TLS settings change. */
public class MetroHttpsTransport extends Container {
    private final URI endpoint;
    protected final long cap;
    private boolean overLimit;

    public MetroHttpsTransport(URI endpoint, long cap) {
        if (!AsciiStrings.equalsIgnoreCase("https", endpoint.getScheme()) || cap < 1) {
            throw new IllegalArgumentException("Expected a bounded HTTPS service");
        }
        this.endpoint = endpoint;
        this.cap = cap;
    }

    public Service create(URL wsdl, QName name) {
        var settings = new WSService.InitParams();
        settings.setContainer(this);
        return WSService.create(wsdl, name, settings);
    }

    public boolean overLimit() {
        return overLimit;
    }

    protected Codec codec(Codec original) {
        return original;
    }

    /** OLIS connects directly to its previously validated destination addresses. */
    protected HttpsURLConnection openHttpsConnection(URL url) throws IOException {
        return (HttpsURLConnection) url.openConnection(Proxy.NO_PROXY);
    }

    @Override public <S> S getSPI(Class<S> type) {
        if (type != TransportTubeFactory.class) return super.getSPI(type);
        return type.cast(new TransportTubeFactory() {
            @Override public Tube doCreate(ClientTubeAssemblerContext context) {
                return pipe(context, codec(context.getCodec()));
            }
        });
    }

    private HttpTransportPipe pipe(ClientTubeAssemblerContext context, Codec codec) {
        return new HttpTransportPipe(codec, context.getBinding()) {
            // Metro gives each concurrent call a separate pipe. Own the replay here because
            // HttpTransportPipe can reject a response (e.g. HTML) before calling the codec.
            private Closer resources;

            @Override public Packet process(Packet request) {
                try (var scope = Closer.create()) {
                    resources = scope;
                    return super.process(request);
                } catch (IOException e) {
                    throw new WebServiceException(e);
                } finally {
                    resources = null;
                }
            }

            @Override public HttpTransportPipe copy(TubeCloner cloner) {
                var copy = pipe(context, codec.copy());
                cloner.add(this, copy);
                return copy;
            }
            @Override protected HttpClientTransport getTransport(Packet packet, Map<String, List<String>> headers) {
                return new HttpClientTransport(packet, headers) {
                    private HttpsURLConnection connection;

                    @Override protected HttpsURLConnection openConnection(Packet request) {
                        if (!endpoint.equals(request.endpointAddress.getURI())) {
                            throw new WebServiceException("Cannot override the configured HTTPS service URL");
                        }
                        try {
                            connection = openHttpsConnection(endpoint.toURL());
                            resources.register(connection::disconnect);
                            connection.setInstanceFollowRedirects(false);
                            return connection;
                        } catch (IOException e) {
                            throw new WebServiceException(e);
                        }
                    }

                    @Override protected InputStream readResponse() {
                        return resources.register(boundedResponse(packet, connection));
                    }
                };
            }
        };
    }

    /** OLIS responses always stay in memory. EBS permits a separate disk spill threshold. */
    protected ResponseCache cache(Packet request) throws IOException {
        return new ResponseCache(cap, cap, null);
    }

    /** Read and bound successful responses and HTTP faults before SAAJ parses them. */
    private InputStream boundedResponse(Packet request, HttpsURLConnection connection) {
        try {
            ResponseCache cache = cache(request);
            long length = connection.getContentLengthLong();
            if (length > cache.limit()) throw new LimitExceeded();
            String encoding = connection.getContentEncoding();
            if (encoding != null && !AsciiStrings.equalsIgnoreCase("identity", encoding)) {
                throw new WebServiceException("Unexpected SOAP response encoding");
            }
            var input = connection.getResponseCode() >= 400
                    ? connection.getErrorStream() : connection.getInputStream();
            return readBody(cache, input, length);
        } catch (LimitExceeded e) {
            overLimit = true;
            throw new WebServiceException("SOAP response exceeds configured limit");
        } catch (IOException e) {
            throw new WebServiceException(e);
        }
    }

    /** Called only after the peer has sent HTTP response headers. */
    protected InputStream readBody(ResponseCache cache, InputStream input, long length) throws IOException {
        if (input == null) throw new WebServiceException("Missing SOAP response");
        return cache.read(input, length);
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
