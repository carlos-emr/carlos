/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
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
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import javax.net.ssl.SSLException;
import javax.net.ssl.SSLHandshakeException;

import com.sun.net.httpserver.HttpServer;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanResponseLogDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanResponseLog;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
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
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doThrow;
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

    /** How long an unfinished reply lasts at most: past the ten seconds the deadline tests allow, short of a hang. */
    private static final Duration UNFINISHED_REPLY_LIMIT = Duration.ofSeconds(15);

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
        // The 503 body is written to a response file in DOCUMENT_DIR before it is found to carry no result: kept in
        // the test's own directory.
        String previousDocumentDir = useDocumentDir(dir);
        try {
            TeleplanAPI api = new TeleplanAPI();
            api.CONTACT_URL = "http://127.0.0.1:" + server.getAddress().getPort() + "/TeleplanBroker";

            api.putMSPFileForSend(claimFile(dir));

            assertThat(posts.get()).isEqualTo(1);
        } finally {
            server.stop(0);
            restoreDocumentDir(previousDocumentDir);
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
        // Were a redirect followed, /moved's reply would be written to DOCUMENT_DIR before it was found to carry no
        // result: kept in the test's own directory, so a regression leaves no file in the checkout.
        String previousDocumentDir = useDocumentDir(dir);
        try {
            TeleplanAPI api = new TeleplanAPI();
            api.CONTACT_URL = "http://127.0.0.1:" + server.getAddress().getPort() + "/TeleplanBroker";

            assertThat(api.putMSPFileForSend(claimFile(dir))).isNull();
            assertThat(posts.get()).isEqualTo(1);
            assertThat(moved.get()).isZero();
        } finally {
            server.stop(0);
            restoreDocumentDir(previousDocumentDir);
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
            verify(responseLog).persistInOwnTransaction(logged.capture());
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

    /**
     * A reply without a result (an empty reply, a trailer cut short before its {@code #TID}, a blank result) is
     * answered as no reply, so every caller takes its "Teleplan did not answer" path (CodeRabbit on #7019): a password
     * change had shown no message and kept the old password, a code-list download had looked for a file with no name,
     * and a half-read {@code Result=SUCCESS} had marked an upload's batch sent. The reply is still logged.
     */
    @ParameterizedTest(name = "claim upload: {0}, reply \"{1}\"")
    @CsvSource(delimiter = '|', value = {
            "true|",
            "true|Result=SUCCESS;Filename=;Msgs=;",
            "true|#TID=001;Result=;Filename=;Msgs=;",
            "false|",
            "false|Result=SUCCESS;Filename=;Msgs=;",
            "false|#TID=001;Result= ;Filename=;Msgs=;"})
    @DisplayName("should answer null, and log the reply, when Teleplan's reply carries no result")
    void shouldAnswerNullAndLogTheReply_whenTheReplyCarriesNoResult(boolean upload, String reply, @TempDir Path dir)
            throws Exception {
        String body = reply == null ? "" : reply + "\n";
        HttpServer server = answering(body);
        TeleplanResponseLogDao responseLog = mock(TeleplanResponseLogDao.class);
        String previousDocumentDir = useDocumentDir(dir);
        try (MockedStatic<SpringUtils> spring = mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(TeleplanResponseLogDao.class)).thenReturn(responseLog);
            TeleplanAPI api = new TeleplanAPI();
            api.CONTACT_URL = "http://127.0.0.1:" + server.getAddress().getPort() + "/TeleplanBroker";

            assertThat(upload ? api.putMSPFileForSend(claimFile(dir)) : api.logoff()).isNull();
            verify(responseLog).persistInOwnTransaction(any(TeleplanResponseLog.class));
        } finally {
            server.stop(0);
            restoreDocumentDir(previousDocumentDir);
        }
    }

    /** A reply whose log row cannot be written is still Teleplan's answer, as when the failure reached the caller. */
    @ParameterizedTest(name = "claim upload: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("should still answer with Teleplan's reply when it cannot be logged")
    void shouldAnswerWithTheReply_whenItCannotBeLogged(boolean upload, @TempDir Path dir) throws Exception {
        HttpServer server = answering("#TID=001;Result=SUCCESS;Filename=;Msgs=;\n");
        TeleplanResponseLogDao responseLog = mock(TeleplanResponseLogDao.class);
        doThrow(new IllegalStateException("synthetic log failure")).when(responseLog).persistInOwnTransaction(any());
        String previousDocumentDir = useDocumentDir(dir);
        try (MockedStatic<SpringUtils> spring = mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(TeleplanResponseLogDao.class)).thenReturn(responseLog);
            TeleplanAPI api = new TeleplanAPI();
            api.CONTACT_URL = "http://127.0.0.1:" + server.getAddress().getPort() + "/TeleplanBroker";

            TeleplanResponse response = upload ? api.putMSPFileForSend(claimFile(dir)) : api.logoff();

            assertThat(response).isNotNull();
            assertThat(response.isSuccess()).isTrue();
        } finally {
            server.stop(0);
            restoreDocumentDir(previousDocumentDir);
        }
    }

    /**
     * A Send's client cancels each request once its deadline has passed ({@link TeleplanAPI#SEND_EXCHANGE_DEADLINE} in
     * production). The client's own timeouts bound only each wait, so a reply that never comes, or one that trickles
     * in a byte at a time, could otherwise keep the upload running after its record is taken as over and Send again is
     * offered (CodeRabbit on #7019). A cancelled upload's outcome is unknown: no result, and never "not sent".
     */
    @ParameterizedTest(name = "a reply that is {0}")
    @ValueSource(strings = {"silent", "trickling"})
    @DisplayName("should cancel the upload at its deadline and leave the outcome unknown when the reply does not finish")
    void shouldCancelAndLeaveTheOutcomeUnknown_whenTheUploadsReplyRunsPastItsDeadline(String reply, @TempDir Path dir)
            throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        HttpServer server = unfinishedReplies(reply, release);
        String previousDocumentDir = useDocumentDir(dir);
        try (LogCapture logs = LogCapture.forLogger(TeleplanAPI.class)) {
            TeleplanAPI api = new TeleplanAPI(Duration.ofMillis(500));
            api.CONTACT_URL = "http://127.0.0.1:" + server.getAddress().getPort() + "/TeleplanBroker";

            long started = System.nanoTime();
            TeleplanResponse response = api.putMSPFileForSend(claimFile(dir));

            assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(10));
            assertThat(response == null ? null : response.getResult()).isNull();
            assertThat(logs.messages()).anyMatch(message -> message.contains("was cancelled"));
        } finally {
            release.countDown();
            server.stop(0);
            restoreDocumentDir(previousDocumentDir);
        }
    }

    /** The log on is a Send's first request, and its deadline is the same. */
    @Test
    @DisplayName("should cancel the log on at its deadline when its reply does not finish")
    void shouldCancelTheLogOn_whenItsReplyRunsPastItsDeadline(@TempDir Path dir) throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        HttpServer server = unfinishedReplies("trickling", release);
        String previousDocumentDir = useDocumentDir(dir);
        try {
            TeleplanAPI api = new TeleplanAPI(Duration.ofMillis(500));
            api.CONTACT_URL = "http://127.0.0.1:" + server.getAddress().getPort() + "/TeleplanBroker";

            long started = System.nanoTime();
            TeleplanResponse response = api.login("fake-user", "fake-pass");

            assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(10));
            assertThat(response == null ? null : response.getResult()).isNull();
        } finally {
            release.countDown();
            server.stop(0);
            restoreDocumentDir(previousDocumentDir);
        }
    }

    /** An exchange that ends in time is read as before, and nothing is cancelled once it has ended. */
    @Test
    @DisplayName("should read a reply that finishes before the deadline and cancel nothing afterwards")
    void shouldReadTheReplyAndCancelNothing_whenTheExchangeEndsBeforeItsDeadline(@TempDir Path dir) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/TeleplanBroker", exchange -> {
            exchange.getRequestBody().readAllBytes();
            byte[] body = "#TID=1;Result=SUCCESS;Filename=;Msgs=received;\n".getBytes(StandardCharsets.US_ASCII);
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
        String previousDocumentDir = useDocumentDir(dir);
        // Trigger the real cancellation task only after the loopback reply. A slow runner can
        // legitimately take longer than 300 ms. The unfinished-reply tests use real timeouts.
        var scheduled = new ArrayDeque<Runnable>();
        try (LogCapture logs = LogCapture.forLogger(TeleplanAPI.class);
             var futures = mockStatic(CompletableFuture.class, CALLS_REAL_METHODS)) {
            futures.<Executor>when(() -> CompletableFuture.delayedExecutor(300L, TimeUnit.MILLISECONDS))
                    .thenReturn(scheduled::add);
            TeleplanAPI api = new TeleplanAPI(Duration.ofMillis(300));
            api.CONTACT_URL = "http://127.0.0.1:" + server.getAddress().getPort() + "/TeleplanBroker";

            TeleplanResponse response = api.putMSPFileForSend(claimFile(dir));
            assertThat(scheduled).hasSize(1);
            scheduled.remove().run();

            assertThat(response.getResult()).isEqualTo("SUCCESS");
            assertThat(logs.messages()).noneMatch(message -> message.contains("was cancelled"));
        } finally {
            server.stop(0);
            restoreDocumentDir(previousDocumentDir);
        }
    }

    /**
     * A Send's log on that gets no result (no reply, or a cancelled one) is refused with a message, not a
     * NullPointerException, so the Send reports that nothing was sent.
     */
    @Test
    @DisplayName("should refuse a Send's log on with a message when the reply carries no result")
    void shouldRefuseTheSendsLogOn_whenTheReplyCarriesNoResult(@TempDir Path dir) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/TeleplanBroker", exchange -> {
            exchange.getRequestBody().readAllBytes();
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        String previousDocumentDir = useDocumentDir(dir);
        String previousUrl = CarlosProperties.getInstance().getProperty("TELEPLAN_URL");
        CarlosProperties.getInstance().setProperty("TELEPLAN_URL",
                "http://127.0.0.1:" + server.getAddress().getPort() + "/TeleplanBroker");
        try {
            assertThatThrownBy(() -> new TeleplanService().getTeleplanAPIForSend("fake-user", "fake-pass"))
                    .isExactlyInstanceOf(TeleplanLogOnException.class)
                    .hasMessage("Teleplan did not answer the log on");
        } finally {
            if (previousUrl == null) {
                CarlosProperties.getInstance().remove("TELEPLAN_URL");
            } else {
                CarlosProperties.getInstance().setProperty("TELEPLAN_URL", previousUrl);
            }
            server.stop(0);
            restoreDocumentDir(previousDocumentDir);
        }
    }

    /**
     * A broker whose reply does not finish until {@code release}: "silent" reads the request and sends nothing,
     * "trickling" sends its status and then one byte every 100 milliseconds, each within the client's 30 second wait.
     * Either gives up after {@link #UNFINISHED_REPLY_LIMIT}, so a client that never cancels fails the test's time
     * limit instead of hanging it.
     */
    private static HttpServer unfinishedReplies(String reply, CountDownLatch release) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/TeleplanBroker", exchange -> {
            exchange.getRequestBody().readAllBytes();
            long giveUp = System.nanoTime() + UNFINISHED_REPLY_LIMIT.toNanos();
            try {
                if ("silent".equals(reply)) {
                    release.await(UNFINISHED_REPLY_LIMIT.toMillis(), TimeUnit.MILLISECONDS);
                    return;
                }
                exchange.sendResponseHeaders(200, 0);
                OutputStream out = exchange.getResponseBody();
                while (!release.await(100, TimeUnit.MILLISECONDS) && System.nanoTime() < giveUp) {
                    out.write('#');
                    out.flush();
                }
            } catch (IOException _) {
                // The client cancelled and closed the connection.
            } catch (InterruptedException _) {
                Thread.currentThread().interrupt();
            } finally {
                exchange.close();
            }
        });
        server.start();
        return server;
    }

    /** A started broker that answers every request with HTTP 200 and {@code body}. */
    private static HttpServer answering(String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.US_ASCII);
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/TeleplanBroker", exchange -> {
            exchange.getRequestBody().readAllBytes();
            exchange.sendResponseHeaders(200, bytes.length == 0 ? -1 : bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        server.start();
        return server;
    }

    /** Points DOCUMENT_DIR, where TeleplanResponse writes each reply, at {@code dir}; returns the setting it replaced. */
    private static String useDocumentDir(Path dir) {
        String previous = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", dir.toString());
        return previous;
    }

    private static void restoreDocumentDir(String previous) {
        if (previous == null) {
            CarlosProperties.getInstance().remove("DOCUMENT_DIR");
        } else {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", previous);
        }
    }

    private static File claimFile(Path dir) throws IOException {
        Path file = dir.resolve("H1201231_120000_001");
        Files.writeString(file, "synthetic claim file");
        return file.toFile();
    }
}
