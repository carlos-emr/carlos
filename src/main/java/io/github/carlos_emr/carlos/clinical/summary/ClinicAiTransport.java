/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

import static io.github.carlos_emr.carlos.clinical.summary.ClinicalSummaryAgentProtocol.JSON;
import static io.github.carlos_emr.carlos.clinical.summary.ClinicalSummaryAgentProtocol.MAX_RESPONSE_BYTES;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.cert.CertificateException;
import java.security.cert.CertificateParsingException;
import java.security.cert.X509Certificate;
import java.util.Collection;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.classic.methods.HttpUriRequestBase;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.client5.http.ssl.ClientTlsStrategyBuilder;
import org.apache.hc.client5.http.ssl.HostnameVerificationPolicy;
import org.apache.hc.client5.http.ssl.HttpsSupport;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.io.entity.ByteArrayEntity;
import org.apache.hc.core5.http.ssl.TLS;
import org.apache.hc.core5.util.Timeout;

/**
 * Mutual-TLS transport from CARLOS to the clinic AI machine's gateway (design v2, section 3).
 *
 * <p>Who answers is proved by the AI machine's public key: the SHA-256 of its certificate's SubjectPublicKeyInfo must
 * equal the pin recorded from the key file on that machine ({@code openssl pkey -in ai-machine.key -pubout -outform DER |
 * sha256sum}). No certificate authority is trusted; the certificate must also be in its validity period and name the
 * configured IP address, checked here and again by the hostname verifier. CARLOS proves itself with the client key in its
 * PKCS12 keystore, which the gateway pins in turn. TLS 1.3 only; no proxy (system properties are not read), no redirect,
 * no retry, no cookie: a request goes to the one configured address or nowhere.
 *
 * <p>What this cannot prove: where the machine is. A copied key elsewhere would pass; keeping the key on the clinic's
 * machine is an operator rule (the IT-person runbook).
 */
final class ClinicAiTransport implements AutoCloseable {
    static final int CONNECT_MILLIS = 3000;
    private static final Pattern PIN = Pattern.compile("[0-9a-f]{64}");
    private static final Pattern PATH = Pattern.compile("/[A-Za-z0-9/_-]+");

    private final InetAddress address;
    private final int port;
    private final byte[] serverKeySha256;
    private final CloseableHttpClient client;

    /**
     * @param address         the AI machine's address, from {@link ClinicAiEndpoint#privateAddress}
     * @param serverKeySha256 64 lower-case hex characters: the SHA-256 of the AI machine's public key (DER SubjectPublicKeyInfo)
     * @param clientKeys      CARLOS's client key and certificate, from {@link #loadKeystore}
     */
    ClinicAiTransport(InetAddress address, int port, String serverKeySha256, KeyStore clientKeys, char[] password) {
        if (!ClinicAiEndpoint.isPrivateOrLoopback(address) || port < 1 || port > 65535) {
            throw new IllegalArgumentException("Invalid clinic AI machine address or port");
        }
        if (serverKeySha256 == null || !PIN.matcher(serverKeySha256).matches()) {
            throw new IllegalArgumentException("The clinic AI machine key pin must be 64 lower-case hex characters");
        }
        this.address = address;
        this.port = port;
        this.serverKeySha256 = HexFormat.of().parseHex(serverKeySha256);
        SSLContext context;
        try {
            KeyManagerFactory keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            keys.init(clientKeys, password);
            context = SSLContext.getInstance("TLSv1.3");
            context.init(keys.getKeyManagers(), new TrustManager[] {new PinnedServerKey(address, this.serverKeySha256)}, null);
        } catch (GeneralSecurityException unusable) {
            throw new IllegalArgumentException("The clinic AI client keystore cannot be used (key or password)");
        }
        this.client = HttpClients.custom()
                .setConnectionManager(PoolingHttpClientConnectionManagerBuilder.create()
                        .setMaxConnTotal(2)
                        .setMaxConnPerRoute(2)
                        .setDefaultConnectionConfig(ConnectionConfig.custom()
                                .setConnectTimeout(Timeout.ofMilliseconds(CONNECT_MILLIS)).build())
                        .setTlsSocketStrategy(ClientTlsStrategyBuilder.create()
                                .setTlsVersions(TLS.V_1_3)
                                .setSslContext(context)
                                // The pinned trust manager is not an X509ExtendedTrustManager, so the name is checked by the
                                // verifier after the handshake (and by PinnedServerKey during it).
                                .setHostVerificationPolicy(HostnameVerificationPolicy.CLIENT)
                                .setHostnameVerifier(HttpsSupport.getDefaultHostnameVerifier())
                                .buildClassic())
                        .build())
                .disableRedirectHandling()
                .disableAutomaticRetries()
                .disableCookieManagement()
                .disableAuthCaching()
                .build();
    }

    /** The first 12 hex characters of the pinned key, for the audit row and the admin page (a fingerprint, not a secret). */
    String serverKeyShort() {
        return HexFormat.of().formatHex(serverKeySha256).substring(0, 12);
    }

    /**
     * Opens CARLOS's PKCS12 client keystore: an absolute path to a regular file (not a link) holding at least one key.
     * Messages never carry the path or the password.
     */
    static KeyStore loadKeystore(String path, char[] password) {
        Path file;
        try {
            file = Path.of(path == null ? "" : path);
        } catch (RuntimeException invalid) {
            throw new IllegalArgumentException("The clinic AI client keystore path is invalid");
        }
        if (!file.isAbsolute() || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("The clinic AI client keystore must be an absolute path to a regular file");
        }
        try (InputStream input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            KeyStore store = KeyStore.getInstance("PKCS12");
            store.load(input, password);
            for (String alias : java.util.Collections.list(store.aliases())) {
                if (store.isKeyEntry(alias)) return store;
            }
            throw new IllegalArgumentException("The clinic AI client keystore holds no key");
        } catch (IOException | GeneralSecurityException unreadable) {
            throw new IllegalArgumentException("The clinic AI client keystore could not be opened (file or password)");
        }
    }

    JsonNode post(String path, byte[] body, int timeoutMs) throws IOException {
        return post(path, body, timeoutMs, null);
    }

    /**
     * A POST at {@code permit}'s place at the model gate (null: not gated). When the gate cancels a background call for a
     * clinician, the request is aborted: an open connection is closed, and a request not yet sent never connects (HttpClient
     * refuses to execute an aborted request), so the cancel cannot be lost between admission and the connection opening.
     */
    JsonNode post(String path, byte[] body, int timeoutMs, SummaryLaneGate.Permit permit) throws IOException {
        HttpPost post = new HttpPost(uri(path));
        post.setEntity(new ByteArrayEntity(body, ContentType.APPLICATION_JSON));
        if (permit != null) {
            // Runs at once if the permit was already cancelled (SummaryLaneGate.Permit#onCancel).
            permit.onCancel(post::cancel);
            if (permit.cancelled()) throw new SummaryLaneGate.ModelCallCancelledException();
        }
        return exchange(post, timeoutMs);
    }

    JsonNode get(String path, int timeoutMs) throws IOException {
        return exchange(new HttpGet(uri(path)), timeoutMs);
    }

    private String uri(String path) {
        if (path == null || !PATH.matcher(path).matches()) throw new IllegalArgumentException("Invalid clinic AI path");
        return "https://" + ClinicAiEndpoint.uriHost(address) + ":" + port + path;
    }

    /** Package-private for the test that an aborted request is never sent. */
    JsonNode exchange(HttpUriRequestBase request, int timeoutMs) throws IOException {
        ClinicalSummaryAgentProtocol.validateConnection(port, timeoutMs);
        // Under a generation deadline the call never outlives it (#3630 F3), as on the loopback transport.
        request.setConfig(RequestConfig.custom()
                .setConnectionRequestTimeout(Timeout.ofMilliseconds(CONNECT_MILLIS))
                .setResponseTimeout(Timeout.ofMilliseconds(GenerationDeadline.clamp(timeoutMs)))
                .setRedirectsEnabled(false)
                .build());
        try {
            return client.execute(request, ClinicAiTransport::read);
        } catch (IllegalStateException aborted) {
            // A request the gate cancelled before its connection was taken is refused by HttpClient as an unchecked
            // "Endpoint not acquired / already released", not an IOException (measured, 4 Dec 2026): report it as the
            // cancellation it is, so it never escapes the gate's mapping as an unexpected error.
            if (request.isCancelled()) throw new SummaryLaneGate.ModelCallCancelledException();
            throw aborted;
        }
    }

    private static JsonNode read(ClassicHttpResponse response) throws IOException {
        HttpEntity entity = response.getEntity();
        int status = response.getCode();
        if (status != 200) {
            if ((status == 422 || status == 504) && entity != null) {
                try (InputStream error = entity.getContent()) {
                    byte[] bytes = error.readNBytes(1025);
                    if (bytes.length <= 1024) {
                        ClinicalSummaryAgentRefusedException refused =
                                ClinicalSummaryAgentRefusedException.fromGatewayAnswer(status, JSON.readTree(bytes));
                        if (refused != null) throw refused;
                    }
                } catch (ClinicalSummaryAgentRefusedException refused) {
                    throw refused;
                } catch (IOException | RuntimeException unreadable) {
                    // An unreadable error body is just a rejection.
                }
            }
            throw new IOException("Agent request rejected");
        }
        if (entity == null) throw new IOException("Empty agent response");
        try (InputStream input = entity.getContent()) {
            ByteArrayOutputStream collected = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int read;
            while ((read = input.read(chunk, 0, (int) Math.min(chunk.length, MAX_RESPONSE_BYTES + 1L - collected.size()))) > 0) {
                collected.write(chunk, 0, read);
                if (collected.size() > MAX_RESPONSE_BYTES) throw new IOException("Agent response too large");
                GenerationDeadline.check();
            }
            return JSON.readTree(collected.toByteArray());
        }
    }

    @Override
    public void close() throws IOException {
        client.close();
    }

    /** Trusts exactly one public key, in a certificate that is current and names the configured address. */
    static final class PinnedServerKey implements X509TrustManager {
        private final InetAddress address;
        private final byte[] pin;

        PinnedServerKey(InetAddress address, byte[] pin) {
            this.address = address;
            this.pin = pin.clone();
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            if (chain == null || chain.length == 0) throw new CertificateException("No clinic AI machine certificate");
            X509Certificate leaf = chain[0];
            leaf.checkValidity();
            if (!MessageDigest.isEqual(sha256(leaf.getPublicKey().getEncoded()), pin)) {
                throw new CertificateException("The clinic AI machine's key is not the pinned key");
            }
            if (!namesAddress(leaf)) {
                throw new CertificateException("The clinic AI machine's certificate does not name its configured address");
            }
        }

        private boolean namesAddress(X509Certificate leaf) throws CertificateParsingException {
            Collection<List<?>> names = leaf.getSubjectAlternativeNames();
            if (names == null) return false;
            for (List<?> name : names) {
                if (name.size() == 2 && Integer.valueOf(7).equals(name.get(0)) && name.get(1) instanceof String literal) {
                    try {
                        if (literal.matches("[0-9A-Fa-f:.]+") && InetAddress.getByName(literal).equals(address)) return true;
                    } catch (IOException notAnAddress) {
                        // not this one
                    }
                }
            }
            return false;
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            throw new CertificateException("CARLOS does not accept client certificates here");
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            return new X509Certificate[0];
        }

        private static byte[] sha256(byte[] value) throws CertificateException {
            try {
                return MessageDigest.getInstance("SHA-256").digest(value);
            } catch (NoSuchAlgorithmException missing) {
                throw new CertificateException("SHA-256 unavailable");
            }
        }
    }
}
