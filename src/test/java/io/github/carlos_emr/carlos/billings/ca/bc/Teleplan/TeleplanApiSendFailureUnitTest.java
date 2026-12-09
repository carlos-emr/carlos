/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.billings.ca.bc.Teleplan;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NoRouteToHostException;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import javax.net.ssl.SSLException;
import javax.net.ssl.SSLHandshakeException;

import com.sun.net.httpserver.HttpServer;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanResponseLogDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanResponseLog;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.apache.hc.client5.http.ConnectTimeoutException;
import org.apache.hc.client5.http.HttpHostConnectException;
import org.apache.hc.client5.http.UnsupportedSchemeException;
import org.apache.hc.core5.http.ConnectionRequestTimeoutException;
import org.apache.hc.core5.http.NoHttpResponseException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;

/**
 * A claim upload that never reached Teleplan is reported as such, so the Send page can say nothing was sent instead
 * of asking the user to check with MSP. Only failures before the request is written count: anything after it may
 * have reached Teleplan. A redirect is never followed, for the upload or any other request, and leaves the outcome
 * unknown; an ordinary answer is still read and logged.
 *
 * @since 2026-12-08
 */
@DisplayName("TeleplanAPI claim upload failures")
@Tag("unit")
@Tag("billing")
class TeleplanApiSendFailureUnitTest {

    /** Failures raised while connecting: the request was never written, so nothing reached Teleplan. */
    static Stream<Exception> connectionPhaseFailures() {
        return Stream.of(
                new UnknownHostException("synthetic.invalid"),
                new ConnectException("refused"),
                new HttpHostConnectException("refused"),
                new ConnectTimeoutException("connect timed out"),
                new SSLHandshakeException("bad certificate"),
                new NoRouteToHostException("no route"),
                new UnsupportedSchemeException("ftp not supported"),
                new ConnectionRequestTimeoutException("no pooled connection"));
    }

    /** Failures that may come after the request was written, or whose phase is unknown: it may have arrived. */
    static Stream<Exception> laterOrUnknownFailures() {
        return Stream.of(
                new SocketTimeoutException("read timed out"),
                new NoHttpResponseException("no reply"),
                new SocketException("Connection reset"),
                new SSLException("closed mid-stream"),
                new IOException("unknown"),
                new IllegalStateException("unknown"));
    }

    @ParameterizedTest
    @MethodSource("connectionPhaseFailures")
    @DisplayName("should count a connection-phase failure as nothing sent")
    void shouldCountAsNothingSent_forConnectionPhaseFailure(Exception failure) {
        assertThat(TeleplanAPI.failedBeforeSending(failure)).isTrue();
    }

    @ParameterizedTest
    @MethodSource("laterOrUnknownFailures")
    @DisplayName("should not count a failure that may follow the request as nothing sent")
    void shouldNotCountAsNothingSent_forLaterOrUnknownFailure(Exception failure) {
        assertThat(TeleplanAPI.failedBeforeSending(failure)).isFalse();
    }

    @Test
    @DisplayName("should throw not-sent when the connection is refused")
    void shouldThrowNotSent_whenTheConnectionIsRefused(@TempDir Path dir) throws Exception {
        int closedPort;
        try (ServerSocket probe = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            closedPort = probe.getLocalPort();
        }
        TeleplanAPI api = new TeleplanAPI();
        api.CONTACT_URL = "http://127.0.0.1:" + closedPort + "/TeleplanBroker";

        assertThatThrownBy(() -> api.putMSPFileForSend(claimFile(dir)))
                .isInstanceOf(TeleplanNotSentException.class)
                .hasCauseInstanceOf(ConnectException.class);
    }

    /**
     * The other uploads (remittance and eligibility files) keep their old contract: any failure, including one
     * before the request was written, is logged and answered with {@code null}, never thrown.
     */
    @Test
    @DisplayName("should answer null for a remittance upload when the connection is refused")
    void shouldReturnNull_whenARemittanceUploadCannotConnect(@TempDir Path dir) throws Exception {
        int closedPort;
        try (ServerSocket probe = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            closedPort = probe.getLocalPort();
        }
        TeleplanAPI api = new TeleplanAPI();
        api.CONTACT_URL = "http://127.0.0.1:" + closedPort + "/TeleplanBroker";

        assertThat(api.putMSPFile(claimFile(dir))).isNull();
    }

    @Test
    @DisplayName("should answer null, never not-sent, when the connection drops after the request was written")
    void shouldReturnNull_whenTheExchangeFailsAfterTheRequestWasWritten(@TempDir Path dir) throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            CompletableFuture<String> received = CompletableFuture.supplyAsync(() -> {
                try (Socket socket = server.accept()) {
                    // Read the request line, so the request has demonstrably started to arrive, then hang up.
                    InputStream in = socket.getInputStream();
                    byte[] line = new byte[32];
                    int read = in.readNBytes(line, 0, line.length);
                    return new String(line, 0, read, StandardCharsets.US_ASCII);
                } catch (IOException e) {
                    return "server failure: " + e.getMessage();
                }
            });
            TeleplanAPI api = new TeleplanAPI();
            api.CONTACT_URL = "http://127.0.0.1:" + server.getLocalPort() + "/TeleplanBroker";

            assertThat(api.putMSPFileForSend(claimFile(dir))).isNull();
            assertThat(received.get(10, TimeUnit.SECONDS)).startsWith("POST /TeleplanBroker");
        }
    }

    /**
     * HttpClient 5's default retry strategy sends a request again on a 503 or 429 reply, POST included when the body
     * can be replayed, as a file upload can. One Send must post the claim file once, whatever Teleplan answers.
     */
    @Test
    @DisplayName("should post the claim file once when Teleplan answers service unavailable")
    void shouldPostTheClaimFileOnce_whenTeleplanAnswersServiceUnavailable(@TempDir Path dir) throws Exception {
        AtomicInteger posts = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/TeleplanBroker", exchange -> {
            posts.incrementAndGet();
            exchange.getRequestBody().readAllBytes();
            byte[] body = "Service Unavailable".getBytes(StandardCharsets.US_ASCII);
            exchange.sendResponseHeaders(503, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
        try {
            TeleplanAPI api = new TeleplanAPI();
            api.CONTACT_URL = "http://127.0.0.1:" + server.getAddress().getPort() + "/TeleplanBroker";

            api.putMSPFileForSend(claimFile(dir));

            assertThat(posts.get()).isEqualTo(1);
        } finally {
            server.stop(0);
        }
    }

    /**
     * HttpClient 5 follows redirects by default: a 307 or 308 would post the claim file to the new address as well,
     * and a 302 whose target refuses the connection would read as "nothing sent" although the claim file reached
     * Teleplan. The client follows none, as OSCAR 19's did not, and a redirect leaves the outcome unknown.
     */
    @ParameterizedTest
    @ValueSource(ints = {301, 302, 303, 307, 308})
    @DisplayName("should post the claim file once and leave the outcome unknown when Teleplan answers a redirect")
    void shouldPostOnceAndAnswerNull_whenTeleplanAnswersARedirect(int status, @TempDir Path dir) throws Exception {
        int closedPort;
        try (ServerSocket probe = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            closedPort = probe.getLocalPort();
        }
        AtomicInteger posts = new AtomicInteger();
        AtomicInteger moved = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/TeleplanBroker", exchange -> {
            posts.incrementAndGet();
            exchange.getRequestBody().readAllBytes();
            // 307 and 308 point back at this server, where a replayed POST would be counted; the others at a port
            // nothing listens on, where following them would fail to connect.
            String location = status >= 307
                    ? "http://127.0.0.1:" + exchange.getLocalAddress().getPort() + "/moved"
                    : "http://127.0.0.1:" + closedPort + "/moved";
            exchange.getResponseHeaders().add("Location", location);
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
        });
        server.createContext("/moved", exchange -> {
            moved.incrementAndGet();
            exchange.getRequestBody().readAllBytes();
            byte[] body = "#TID00001\n#RESULT=SUCCESS\n".getBytes(StandardCharsets.US_ASCII);
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
        try {
            TeleplanAPI api = new TeleplanAPI();
            api.CONTACT_URL = "http://127.0.0.1:" + server.getAddress().getPort() + "/TeleplanBroker";

            assertThat(api.putMSPFileForSend(claimFile(dir))).isNull();
            assertThat(posts.get()).isEqualTo(1);
            assertThat(moved.get()).isZero();
        } finally {
            server.stop(0);
        }
    }

    /**
     * The other Teleplan requests (log on and off, logs, remittance, eligibility) go through the same client: a
     * redirect is not followed for them either, and is answered like a reply without a result.
     */
    @ParameterizedTest
    @ValueSource(ints = {302, 307})
    @DisplayName("should not follow a redirect and answer null when Teleplan redirects any other request")
    void shouldAnswerNullWithoutFollowing_whenTeleplanRedirectsAnotherRequest(int status) throws Exception {
        AtomicInteger posts = new AtomicInteger();
        AtomicInteger moved = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/TeleplanBroker", exchange -> {
            posts.incrementAndGet();
            exchange.getRequestBody().readAllBytes();
            exchange.getResponseHeaders().add("Location",
                    "http://127.0.0.1:" + exchange.getLocalAddress().getPort() + "/moved");
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
        });
        server.createContext("/moved", exchange -> {
            moved.incrementAndGet();
            exchange.getRequestBody().readAllBytes();
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        try {
            TeleplanAPI api = new TeleplanAPI();
            api.CONTACT_URL = "http://127.0.0.1:" + server.getAddress().getPort() + "/TeleplanBroker";

            assertThat(api.logoff()).isNull();
            assertThat(posts.get()).isEqualTo(1);
            assertThat(moved.get()).isZero();
        } finally {
            server.stop(0);
        }
    }

    /**
     * Not following redirects leaves Teleplan's ordinary answer alone, for the claim upload (an accepted claim file)
     * and for any other request (a log off): each is posted once, and the answer is read and logged as before.
     */
    @ParameterizedTest(name = "claim upload: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("should read and log Teleplan's ordinary answer to the claim upload and to any other request")
    void shouldReadAndLogTheAnswer_whenTeleplanAnswersWithoutRedirect(boolean upload, @TempDir Path dir)
            throws Exception {
        Path documents = Files.createDirectories(dir.resolve("documents"));
        AtomicInteger posts = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/TeleplanBroker", exchange -> {
            posts.incrementAndGet();
            exchange.getRequestBody().readAllBytes();
            byte[] body = "#TID=001;Result=SUCCESS;Filename=;Msgs=;\n".getBytes(StandardCharsets.US_ASCII);
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        TeleplanResponseLogDao responseLog = mock(TeleplanResponseLogDao.class);
        String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        server.start();
        try (MockedStatic<SpringUtils> spring = mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(TeleplanResponseLogDao.class)).thenReturn(responseLog);
            // The answer is copied to a file in DOCUMENT_DIR as it is read.
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documents.toString());
            TeleplanAPI api = new TeleplanAPI();
            api.CONTACT_URL = "http://127.0.0.1:" + server.getAddress().getPort() + "/TeleplanBroker";

            TeleplanResponse response = upload ? api.putMSPFileForSend(claimFile(dir)) : api.logoff();

            assertThat(response).isNotNull();
            assertThat(response.getTransactionNo()).isEqualTo("001");
            assertThat(response.getResult()).isEqualTo("SUCCESS");
            assertThat(posts.get()).isEqualTo(1);
            ArgumentCaptor<TeleplanResponseLog> logged = ArgumentCaptor.forClass(TeleplanResponseLog.class);
            verify(responseLog).persist(logged.capture());
            assertThat(logged.getValue().getResult()).isEqualTo("SUCCESS");
        } finally {
            if (previousDocumentDir == null) {
                CarlosProperties.getInstance().remove("DOCUMENT_DIR");
            } else {
                CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", previousDocumentDir);
            }
            server.stop(0);
        }
    }

    private static File claimFile(Path dir) throws IOException {
        Path file = dir.resolve("H1201231_120000_001");
        Files.writeString(file, "synthetic claim file");
        return file.toFile();
    }
}
