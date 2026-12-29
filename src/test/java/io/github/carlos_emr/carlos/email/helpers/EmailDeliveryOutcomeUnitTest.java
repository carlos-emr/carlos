/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.email.helpers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import org.apache.hc.client5.http.SystemDefaultDnsResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mail.javamail.JavaMailSender;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.EmailConfigDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.EmailLogDaoImpl;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EmailConfig;
import io.github.carlos_emr.carlos.commn.model.EmailLog;
import io.github.carlos_emr.carlos.commn.model.EmailLog.EmailStatus;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.email.core.EmailData;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.EmailComposeManager;
import io.github.carlos_emr.carlos.managers.EmailManager;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.ValidatedHttpEndpoint;

/**
 * What {@link EmailManager#sendEmail} records after each way an exchange with a mail service can
 * end. The services are sockets on this computer that speak just enough SMTP or HTTP.
 */
@Tag("unit")
@Tag("email")
@DisplayName("Email delivery outcome")
class EmailDeliveryOutcomeUnitTest extends CarlosUnitTestBase {

    private static final String PATIENT = "fake-patient@example.invalid";
    private static final String SERVER_WORDS = "FAKE server words";
    private static final String HANGS_UP = null;

    private final EmailConfigDaoImpl emailConfigDao = mock(EmailConfigDaoImpl.class);
    private final EmailLogDaoImpl emailLogDao = mock(EmailLogDaoImpl.class);
    private final EmailManager emailManager = new EmailManager();
    private final LoggedInInfo user = new LoggedInInfo();

    @BeforeEach
    void setUp() {
        SecurityInfoManager securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        when(securityInfoManager.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        createAndRegisterMock(JavaMailSender.class);
        DemographicManager demographicManager = mock(DemographicManager.class);
        when(demographicManager.getDemographic(user, 7311)).thenReturn(new Demographic(7311));
        ProviderManager2 providerManager = mock(ProviderManager2.class);
        when(providerManager.getProvider(user, "999998")).thenReturn(new Provider("999998"));
        injectDependency(emailManager, "securityInfoManager", securityInfoManager);
        injectDependency(emailManager, "emailConfigDao", emailConfigDao);
        injectDependency(emailManager, "emailLogDao", emailLogDao);
        injectDependency(emailManager, "emailComposeManager", mock(EmailComposeManager.class));
        injectDependency(emailManager, "demographicManager", demographicManager);
        injectDependency(emailManager, "providerManager", providerManager);
        user.setLocale(Locale.ENGLISH);
    }

    private EmailLog send(EmailConfig.EmailType type, EmailConfig.EmailProvider provider, String settings) {
        EmailConfig config = new EmailConfig(type, provider, "clinic@example.invalid");
        config.setSenderFirstName("FAKE");
        config.setSenderLastName("Clinic");
        config.setConfigDetailsJson(settings);
        when(emailConfigDao.findActiveEmailConfigById(1)).thenReturn(config);

        EmailData data = new EmailData();
        data.setSenderConfigId(1);
        data.setDemographicNo(7311);
        data.setProviderNo("999998");
        data.setRecipients(new String[]{PATIENT});
        data.setSubject("FAKE subject");
        data.setBody("FAKE body");
        data.setEncryptedMessage("");
        data.setInternalComment("");
        data.setAttachments(List.of());
        data.setChartDisplayOption(EmailLog.ChartDisplayOption.WITHOUT_NOTE);
        EmailLog log = emailManager.sendEmail(user, data);
        verify(emailLogDao).updateEmailStatus(any(), eq(log.getStatus()), eq(log.getErrorMessage()), any());
        return log;
    }

    private EmailLog sendBySmtp(int port) {
        return send(EmailConfig.EmailType.SMTP, EmailConfig.EmailProvider.LOCAL,
                "{\"host\":\"127.0.0.1\",\"port\":" + port + "}");
    }

    private EmailLog sendBySendGrid(int port) {
        return sendBySendGrid(port, "FAKE-key");
    }

    private EmailLog sendBySendGrid(int port, String storedKey) {
        ValidatedHttpEndpoint endpoint = mock(ValidatedHttpEndpoint.class);
        when(endpoint.uri()).thenReturn(URI.create("http://127.0.0.1:" + port + "/v3/mail/send"));
        when(endpoint.pinnedDnsResolver()).thenReturn(SystemDefaultDnsResolver.INSTANCE);
        try (var sender = mockStatic(APISendGridEmailSender.class, CALLS_REAL_METHODS)) {
            sender.when(() -> APISendGridEmailSender.validateEndpoint(any())).thenReturn(endpoint);
            return send(EmailConfig.EmailType.API, EmailConfig.EmailProvider.SENDGRID, "{\"api_key\":\"" + storedKey + "\"}");
        }
    }

    private static void assertAsksToCheckFirst(EmailLog log) {
        assertThat(log.getStatus()).isEqualTo(EmailStatus.UNCONFIRMED);
        assertThat(log.getErrorMessage()).contains("may already have received", "before you send it again")
                .doesNotContain(SERVER_WORDS, PATIENT, "Exception", "127.0.0.1");
    }

    private static void assertFailedInPlainWords(EmailLog log) {
        assertThat(log.getStatus()).isEqualTo(EmailStatus.FAILED);
        assertThat(log.getErrorMessage()).isNotBlank()
                .doesNotContain(SERVER_WORDS, PATIENT, "Exception", "exception", "127.0.0.1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"250 queued", "250", "250-queued\r\n250", "250-queued\r\n250 done"})
    @DisplayName("should record a sent email when the mail server accepts the message")
    void shouldRecordSuccess_whenMailServerAcceptsTheMessage(String reply) throws Exception {
        try (var server = FakeService.smtp("250 OK", reply)) {
            assertThat(sendBySmtp(server.port()).getStatus()).isEqualTo(EmailStatus.SUCCESS);
            assertThat(server.messages()).isOne();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"250", "250 que", "250 queued\r", "250 queued\n", "550 bad", "421 closing",
            "250-queued\r\n250", "250-queued\r\n", "550-bad\r\n550 refused\r"})
    void shouldAskToCheckFirst_whenFinalReplyIsTruncated(String bytes) throws Exception {
        try (var server = FakeService.smtpThenDisconnect(bytes, false)) {
            assertAsksToCheckFirst(sendBySmtp(server.port()));
            assertThat(server.messages()).isOne();
        }
    }

    @ParameterizedTest
    @CsvSource({"512, SUCCESS", "513, UNCONFIRMED"})
    void shouldCountCrlfInReplyLineLimit_whenCheckingFinalAcceptance(int octets, EmailStatus expected) throws Exception {
        String reply = "250 " + "x".repeat(octets - "250 \r\n".length());
        try (var server = FakeService.smtp("250 OK", reply)) {
            assertThat(sendBySmtp(server.port()).getStatus()).isEqualTo(expected);
            assertThat(server.messages()).isOne();
        }
    }

    @Test
    void shouldRecordRefusal_whenMultilineReplyEndsWithBareCode() throws Exception {
        try (var server = FakeService.smtp("250 OK", "550-" + SERVER_WORDS + "\r\n550")) {
            EmailLog log = sendBySmtp(server.port());
            assertFailedInPlainWords(log);
            assertThat(log.getErrorMessage()).contains("550");
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("should ask to check first when the mail server hangs up after it got the message")
    void shouldRecordUnconfirmed_whenMailServerHangsUpAfterTheMessage(boolean size) throws Exception {
        try (var server = FakeService.smtpThenDisconnect("", size)) {
            assertAsksToCheckFirst(sendBySmtp(server.port()));
            assertThat(server.messages()).isEqualTo(1);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"221 closing", "250invalid", "250-queued\r\n550 failed", "invalid",
            "550-failed\r\n250 queued", "250 queued\n550 failed", "250 queued\rtext"})
    void shouldAskToCheckFirst_whenFinalReplyIsNotAcceptance(String reply) throws Exception {
        try (var server = FakeService.smtp("250 OK", reply)) {
            assertAsksToCheckFirst(sendBySmtp(server.port()));
            assertThat(server.messages()).isOne();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"550invalid", "550-rejected\r\n250 OK", "550-rejected\r\n451 unavailable"})
    void shouldFailWithoutRefusalCode_whenRecipientReplyIsMalformed(String reply) throws Exception {
        try (var server = FakeService.smtp(reply, "250 queued")) {
            EmailLog log = sendBySmtp(server.port());
            assertFailedInPlainWords(log);
            assertThat(log.getErrorMessage()).doesNotContain("550", "451");
            assertThat(server.messages()).isZero();
        }
    }

    @ParameterizedTest(name = "recipient: {0}; message: {1}")
    @CsvSource({
            "550, 250 queued, 550",
            "550 5.1.1 <" + PATIENT + ">: " + SERVER_WORDS + ", 250 queued, 550",
            "421 closing, 250 queued, 421",
            "250 OK, 554 5.7.1 " + SERVER_WORDS + " for <" + PATIENT + ">, 554",
            "250 OK, 421 " + SERVER_WORDS + ", 421",
            "250 OK, 451 4.3.0 " + SERVER_WORDS + ", 451"})
    @DisplayName("should record a failure with the code only when the mail server refuses")
    void shouldRecordFailureWithTheCodeOnly_whenMailServerRefuses(String recipientReply, String messageReply,
            String code) throws Exception {
        try (var server = FakeService.smtp(recipientReply, messageReply)) {
            EmailLog log = sendBySmtp(server.port());
            assertFailedInPlainWords(log);
            assertThat(log.getErrorMessage()).contains(code);
        }
    }

    @Test
    @DisplayName("should record a failure when no mail server answers")
    void shouldRecordFailure_whenMailServerCannotBeReached() throws Exception {
        assertFailedInPlainWords(sendBySmtp(closedPort()));
    }

    @Test
    @DisplayName("should keep CARLOS's own advice when the account's settings are incomplete")
    void shouldNameTheMissingSetting_whenAccountIsIncomplete() {
        EmailLog log = send(EmailConfig.EmailType.SMTP, EmailConfig.EmailProvider.LOCAL, "{\"port\":25}");

        assertThat(log.getStatus()).isEqualTo(EmailStatus.FAILED);
        assertThat(log.getErrorMessage()).isEqualTo("Missing or invalid email transport setting: host");
    }

    @Test
    @DisplayName("should keep the mail server's words and the patient's address out of the server log")
    void shouldLogNoServerWords_whenMailServerRefuses() throws Exception {
        try (var server = FakeService.smtp("550 5.1.1 <" + PATIENT + ">: " + SERVER_WORDS, "250 queued");
                var log = LogCapture.forLogger(EmailManager.class)) {
            sendBySmtp(server.port());

            assertThat(log.events()).isNotEmpty().allSatisfy(event -> {
                assertThat(event.getMessage().getFormattedMessage()).doesNotContain(SERVER_WORDS, PATIENT);
                assertThat(event.getThrown()).as("a logged exception repeats the reply").isNull();
            });
        }
    }

    @Test
    @DisplayName("should record a sent email when SendGrid accepts the request")
    void shouldRecordSuccess_whenSendGridAcceptsTheRequest() throws Exception {
        try (var server = FakeService.http("202 Accepted")) {
            assertThat(sendBySendGrid(server.port()).getStatus()).isEqualTo(EmailStatus.SUCCESS);
        }
    }

    @Test
    @DisplayName("should send the API key itself to SendGrid when it is stored encrypted")
    void shouldSendTheApiKeyItself_whenItIsStoredEncrypted() throws Exception {
        CarlosProperties.getInstance().setProperty(EncryptionUtils.SECRET_KEY_ENV_VAR, EncryptionUtils.generateSecretKey());
        EncryptionUtils.prepareSecretKeySpec();
        try (var server = FakeService.http("202 Accepted")) {
            sendBySendGrid(server.port(), EncryptionUtils.encrypt("FAKE-key"));
            assertThat(server.headers()).contains("Authorization: Bearer FAKE-key");
        }
    }

    @Test
    @DisplayName("should ask to check first when SendGrid got the request and does not answer")
    void shouldRecordUnconfirmed_whenSendGridDoesNotAnswer() throws Exception {
        try (var server = FakeService.http(HANGS_UP)) {
            assertAsksToCheckFirst(sendBySendGrid(server.port()));
            assertThat(server.messages()).as("a send is never repeated").isEqualTo(1);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"502 Bad Gateway", "504 Gateway Timeout"})
    @DisplayName("should ask to check first when a gateway lost SendGrid's answer")
    void shouldRecordUnconfirmed_whenGatewayLosesTheAnswer(String status) throws Exception {
        try (var server = FakeService.http(status)) {
            assertAsksToCheckFirst(sendBySendGrid(server.port()));
        }
    }

    @Test
    @DisplayName("should record a failure with the code when SendGrid refuses the request")
    void shouldRecordFailureWithTheCode_whenSendGridRefuses() throws Exception {
        try (var server = FakeService.http("401 Unauthorized")) {
            EmailLog log = sendBySendGrid(server.port());
            assertFailedInPlainWords(log);
            assertThat(log.getErrorMessage()).contains("401");
        }
    }

    @Test
    @DisplayName("should record a failure when SendGrid cannot be reached")
    void shouldRecordFailure_whenSendGridCannotBeReached() throws Exception {
        assertFailedInPlainWords(sendBySendGrid(closedPort()));
    }

    private static int closedPort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            return socket.getLocalPort();
        }
    }

    /** One mail service on this computer that ends every exchange the same way. */
    private static final class FakeService implements AutoCloseable {
        private interface Conversation {
            void hold(BufferedReader in, OutputStream out, AtomicInteger messages) throws IOException;
        }

        private final ServerSocket socket = new ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"));
        private final AtomicInteger messages = new AtomicInteger();

        private final List<String> headers;

        private FakeService(List<String> headers, Conversation conversation) throws IOException {
            this.headers = headers;
            Thread.ofVirtual().start(() -> {
                while (!socket.isClosed()) {
                    try (Socket client = socket.accept()) {
                        client.setSoTimeout(20_000);
                        conversation.hold(new BufferedReader(new InputStreamReader(
                                client.getInputStream(), StandardCharsets.ISO_8859_1)), client.getOutputStream(), messages);
                    } catch (IOException _) {
                        // The client or the test hung up.
                    }
                }
            });
        }

        static FakeService smtp(String recipientReply, String messageReply) throws IOException {
            return smtp(recipientReply, messageReply + "\r\n", false, false);
        }

        static FakeService smtpThenDisconnect(String bytes, boolean size) throws IOException {
            return smtp("250 OK", bytes, size, true);
        }

        private static FakeService smtp(String recipientReply, String finalBytes, boolean size, boolean disconnect)
                throws IOException {
            return new FakeService(List.of(), (in, out, messages) -> {
                reply(out, "220 FAKE ready");
                for (String line = in.readLine(); line != null; line = in.readLine()) {
                    String command = line.toUpperCase(Locale.ROOT);
                    if (size && command.startsWith("EHLO")) {
                        reply(out, "250-FAKE ready");
                        reply(out, "250 SIZE 50000000");
                    } else if (command.startsWith("RCPT")) {
                        reply(out, recipientReply);
                    } else if (command.startsWith("DATA")) {
                        reply(out, "354 go ahead");
                        while (!".".equals(line)) {
                            line = in.readLine();
                            if (line == null) {
                                return;
                            }
                        }
                        messages.incrementAndGet();
                        out.write(finalBytes.getBytes(StandardCharsets.ISO_8859_1));
                        out.flush();
                        if (disconnect) {
                            return;
                        }
                    } else if (command.startsWith("QUIT")) {
                        reply(out, "221 bye");
                        return;
                    } else {
                        reply(out, "250 OK");
                    }
                }
            });
        }

        static FakeService http(String status) throws IOException {
            List<String> headers = new CopyOnWriteArrayList<>();
            return new FakeService(headers, (in, out, messages) -> {
                int length = 0;
                for (String line = in.readLine(); line != null && !line.isEmpty(); line = in.readLine()) {
                    headers.add(line);
                    if (line.toLowerCase(Locale.ROOT).startsWith("content-length:")) {
                        length = Integer.parseInt(line.substring("content-length:".length()).trim());
                    }
                }
                while (length > 0 && in.read() >= 0) {
                    length--;
                }
                messages.incrementAndGet();
                if (status != HANGS_UP) {
                    reply(out, "HTTP/1.1 " + status + "\r\nContent-Length: 0\r\nConnection: close\r\n");
                }
            });
        }

        private static void reply(OutputStream out, String line) throws IOException {
            out.write((line + "\r\n").getBytes(StandardCharsets.ISO_8859_1));
            out.flush();
        }

        int port() {
            return socket.getLocalPort();
        }

        List<String> headers() {
            return headers;
        }

        int messages() {
            return messages.get();
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }
}
