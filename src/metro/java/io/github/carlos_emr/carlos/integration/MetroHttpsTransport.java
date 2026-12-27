/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration;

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
import jakarta.xml.ws.Service;
import jakarta.xml.ws.WebServiceException;
import org.apache.cxf.io.CacheSizeExceededException;
import org.apache.cxf.io.CachedOutputStream;

import javax.net.ssl.HttpsURLConnection;
import javax.xml.namespace.QName;

import java.io.IOException;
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
        if (!"https".equalsIgnoreCase(endpoint.getScheme()) || cap < 1) {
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
            @Override public HttpTransportPipe copy(TubeCloner cloner) {
                var copy = pipe(context, codec.copy());
                cloner.add(this, copy);
                return copy;
            }
            @Override protected HttpClientTransport getTransport(Packet packet, Map<String, List<String>> headers) {
                return new HttpClientTransport(packet, headers) {
                    private HttpsURLConnection connection;

                    @Override protected HttpsURLConnection openConnection(Packet request) {
                        try {
                            connection = (HttpsURLConnection) endpoint.toURL().openConnection(Proxy.NO_PROXY);
                            connection.setInstanceFollowRedirects(false);
                            return connection;
                        } catch (IOException e) {
                            throw new WebServiceException(e);
                        }
                    }

                    @Override protected void readResponseCodeAndMessage() {
                        try {
                            super.readResponseCodeAndMessage();
                        } catch (RuntimeException failure) {
                            connection.disconnect();
                            throw failure;
                        }
                    }

                    @Override protected InputStream readResponse() {
                        return boundedResponse(packet, connection);
                    }
                };
            }
        };
    }

    /** The OLIS cap is small enough to avoid spilling sensitive responses to disk. */
    protected long configureCache(Packet request, CachedOutputStream cache) throws IOException {
        cache.setThreshold(cap);
        return cap;
    }

    /** Check both HTTP paths before handing any XML to Metro or SAAJ. */
    private InputStream boundedResponse(Packet request, HttpsURLConnection connection) {
        try (var cache = new CachedOutputStream()) {
            long limit = configureCache(request, cache);
            cache.setMaxSize(limit);
            long length = connection.getContentLengthLong();
            if (length > limit) throw exceeded();
            String encoding = connection.getContentEncoding();
            if (encoding != null && !"identity".equalsIgnoreCase(encoding)) {
                throw new WebServiceException("Unexpected SOAP response encoding");
            }
            try (var input = connection.getResponseCode() >= 400
                    ? connection.getErrorStream() : connection.getInputStream()) {
                if (input == null) throw new WebServiceException("Missing SOAP response");
                input.transferTo(cache);
            }
            cache.flush();
            if (length >= 0 && cache.size() != length) throw new WebServiceException("Truncated SOAP response");
            // CXF core keeps a spilled file until the final replay reader closes.
            return cache.getInputStream();
        } catch (CacheSizeExceededException e) {
            throw exceeded();
        } catch (IOException e) {
            throw new WebServiceException(e);
        } finally {
            connection.disconnect();
        }
    }

    private WebServiceException exceeded() {
        overLimit = true;
        return new WebServiceException("SOAP response exceeds configured limit");
    }
}
