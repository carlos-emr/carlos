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

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.sun.net.httpserver.HttpServer;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanResponseLogDao;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Logging on to Teleplan, the first request of every Teleplan operation, for a Send's client
 * ({@link TeleplanService#getTeleplanAPIForSend}) and every other one ({@link TeleplanService#getTeleplanAPI}). A log
 * on Teleplan accepts returns the client. One it refuses fails with Teleplan's own message, and one that gets no answer
 * at all (here a redirect, which the client never follows) fails with a message of its own rather than a
 * NullPointerException, so the page can report that nothing was sent. Teleplan is a loopback HTTP server; every
 * credential and message is synthetic.
 *
 * @since 2026-12-09
 */
@DisplayName("TeleplanService log on")
@Tag("unit")
@Tag("billing")
class TeleplanServiceUnitTest extends CarlosUnitTestBase {

    private static final String USERNAME = "fake-user";
    private static final String PASSWORD = "fake-pass";

    @TempDir
    Path dir;

    /** The form body of each log on request the broker received, in order. */
    private final List<String> requests = new CopyOnWriteArrayList<>();
    private final TeleplanResponseLogDao responseLog = mock(TeleplanResponseLogDao.class);
    private HttpServer server;
    // Read when JUnit creates the test, before any @BeforeEach, so tearDown (which JUnit runs even when a setup
    // method, this class's or CarlosUnitTestBase's, throws) puts back the values that were there, never nothing.
    private final String previousUrl = CarlosProperties.getInstance().getProperty("TELEPLAN_URL");
    private final String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");

    @BeforeEach
    void setUp() throws IOException {
        // Each answer is logged through SpringUtils, mocked by CarlosUnitTestBase, which also closes the mock.
        registerMock(TeleplanResponseLogDao.class, responseLog);
        // Each answer is copied to a file in DOCUMENT_DIR as it is read.
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR",
                Files.createDirectories(dir.resolve("documents")).toString());
    }

    @AfterEach
    void tearDown() {
        // The settings are restored whether or not the broker stops cleanly.
        try {
            if (server != null) {
                server.stop(0);
            }
        } finally {
            restore("TELEPLAN_URL", previousUrl);
            restore("DOCUMENT_DIR", previousDocumentDir);
        }
    }

    @ParameterizedTest(name = "a Send's client: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("should return the logged on client when Teleplan accepts the log on")
    void shouldReturnTheLoggedOnClient_whenTeleplanAcceptsTheLogOn(boolean forSend) throws Exception {
        brokerAnswers(200, "#TID=001;Result=SUCCESS;Filename=;Msgs=;\n");

        TeleplanAPI client = logOn(forSend);

        assertThat(client).isNotNull();
        assertThat(requests).singleElement().satisfies(form -> assertThat(form)
                .contains("username=" + USERNAME, "password=" + PASSWORD,
                        "ExternalAction=" + TeleplanAPI.ExternalActionLogon));
        verify(responseLog).persistInOwnTransaction(any());
    }

    @ParameterizedTest(name = "a Send's client: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("should refuse the log on with Teleplan's message when Teleplan does not accept it")
    void shouldRefuseTheLogOnWithTeleplansMessage_whenTeleplanDoesNotAcceptIt(boolean forSend) throws Exception {
        brokerAnswers(200, "#TID=002;Result=FAILURE;Filename=;Msgs=Synthetic log on refusal;\n");

        assertThatThrownBy(() -> logOn(forSend))
                .isExactlyInstanceOf(TeleplanLogOnException.class)
                .hasMessage("Synthetic log on refusal");
        assertThat(requests).hasSize(1);
    }

    /**
     * A redirect leaves the log on without a reply at all, the case that used to fail with a NullPointerException
     * reading the reply's message.
     */
    @ParameterizedTest(name = "a Send's client: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("should refuse the log on with a message of its own when Teleplan does not answer it")
    void shouldRefuseTheLogOnWithItsOwnMessage_whenTeleplanDoesNotAnswerIt(boolean forSend) throws Exception {
        brokerAnswers(302, null);

        assertThatThrownBy(() -> logOn(forSend))
                .isExactlyInstanceOf(TeleplanLogOnException.class)
                .hasMessage("Teleplan did not answer the log on");
        assertThat(requests).hasSize(1);
    }

    private TeleplanAPI logOn(boolean forSend) throws Exception {
        TeleplanService service = new TeleplanService();
        return forSend ? service.getTeleplanAPIForSend(USERNAME, PASSWORD) : service.getTeleplanAPI(USERNAME, PASSWORD);
    }

    /**
     * Starts a broker that answers every request with {@code status} and {@code body}, or with a redirect to
     * {@code /moved} when there is no body. Points TELEPLAN_URL, read as each client is made, at it.
     */
    private void brokerAnswers(int status, String body) throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/TeleplanBroker", exchange -> {
            requests.add(URLDecoder.decode(new String(exchange.getRequestBody().readAllBytes(),
                    StandardCharsets.US_ASCII), StandardCharsets.US_ASCII));
            if (body == null) {
                exchange.getResponseHeaders().add("Location", "/moved");
                exchange.sendResponseHeaders(status, -1);
                exchange.close();
                return;
            }
            byte[] bytes = body.getBytes(StandardCharsets.US_ASCII);
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        server.start();
        CarlosProperties.getInstance().setProperty("TELEPLAN_URL",
                "http://127.0.0.1:" + server.getAddress().getPort() + "/TeleplanBroker");
    }

    private static void restore(String key, String previous) {
        if (previous == null) {
            CarlosProperties.getInstance().remove(key);
        } else {
            CarlosProperties.getInstance().setProperty(key, previous);
        }
    }
}
