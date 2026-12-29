/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.email.helpers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.security.auth.callback.NameCallback;
import javax.security.auth.callback.PasswordCallback;
import javax.security.auth.callback.UnsupportedCallbackException;
import javax.security.sasl.AuthorizeCallback;
import javax.security.sasl.RealmCallback;
import javax.security.sasl.Sasl;
import javax.security.sasl.SaslServer;

import jakarta.mail.Address;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.Message;
import jakarta.mail.Multipart;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.URLName;
import jakarta.mail.event.TransportAdapter;
import jakarta.mail.event.TransportEvent;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeUtility;

import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralNames;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.MailException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.carlos.integration.oneid.service.OneIdCleanupScheduler;
import io.github.carlos_emr.carlos.utility.EmailSendingException;
import io.github.carlos_emr.carlos.utility.EmailSendingException.Reason;
import io.github.carlos_emr.carlos.service.AsyncMailSender;
import net.bull.javamelody.internal.common.Mailer;

/** Synthetic loopback peer with disposable identities. Never use a configured relay. */
@Tag("unit")
@Tag("email")
@Isolated
class CarlosSmtpTransportUnitTest {
    private static final String HOST = "127.0.0.1";
    private static final String RECIPIENT = "patient@example.invalid";
    private static final String SECRET = "synthetic-password";
    private static final Properties SAVED = new Properties();
    private static SSLContext trusted;
    private static SSLContext wrongHost;
    private static SSLContext untrusted;

    @BeforeAll
    static void identities(@TempDir Path directory) throws Exception {
        KeyStore trust = KeyStore.getInstance("PKCS12");
        trust.load(null, null);
        trusted = identity(HOST, trust);
        wrongHost = identity("127.0.0.2", trust);
        untrusted = identity(HOST, null);
        Path path = directory.resolve("smtp.p12");
        try (OutputStream out = Files.newOutputStream(path)) {
            trust.store(out, SECRET.toCharArray());
        }
        for (String key : List.of("javax.net.ssl.trustStore", "javax.net.ssl.trustStorePassword")) {
            if (System.getProperty(key) != null) {
                SAVED.setProperty(key, System.getProperty(key));
            }
        }
        System.setProperty("javax.net.ssl.trustStore", path.toString());
        System.setProperty("javax.net.ssl.trustStorePassword", SECRET);
    }

    @AfterAll
    static void restoreTrust() {
        System.clearProperty("javax.net.ssl.trustStore");
        System.clearProperty("javax.net.ssl.trustStorePassword");
        System.getProperties().putAll(SAVED);
    }

    private static SSLContext identity(String host, KeyStore trust) throws Exception {
        var pair = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        var name = new X500Name("CN=synthetic");
        Instant now = Instant.now();
        var builder = new JcaX509v3CertificateBuilder(name, BigInteger.ONE, Date.from(now.minusSeconds(60)),
                Date.from(now.plusSeconds(3600)), name, pair.getPublic());
        builder.addExtension(Extension.subjectAlternativeName, false, new GeneralNames(new GeneralName(GeneralName.iPAddress, host)));
        var cert = new JcaX509CertificateConverter().getCertificate(
                builder.build(new JcaContentSignerBuilder("SHA256withRSA").build(pair.getPrivate())));
        if (trust != null) {
            trust.setCertificateEntry(host, cert);
        }
        KeyStore store = KeyStore.getInstance("PKCS12");
        store.load(null, null);
        store.setKeyEntry("peer", pair.getPrivate(), SECRET.toCharArray(), new java.security.cert.Certificate[]{cert});
        KeyManagerFactory keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keys.init(store, SECRET.toCharArray());
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(keys.getKeyManagers(), null, null);
        return context;
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldSeparateEnvelopeAndHeaders_whenSendingMime(boolean implicit) throws Exception {
        try (Peer peer = new Peer(implicit, trusted)) {
            peer.method = implicit ? "PLAIN" : "LOGIN";
            JavaMailSenderImpl sender = peer.sender();
            MimeMessage message = sender.createMimeMessage();
            var helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom("clinic@example.invalid", "Clínica");
            helper.setTo(RECIPIENT);
            helper.setBcc("hidden@example.invalid");
            helper.setSubject("Résumé 📨");
            helper.setText("hello\n.\n.end");
            byte[] bytes = new byte[8193];
            for (int i = 0; i < bytes.length; i++) {
                bytes[i] = (byte) i;
            }
            helper.addAttachment("test.bin", new ByteArrayResource(bytes));
            sender.send(message);
            assertThat(peer.commands).contains("RCPT TO:<hidden@example.invalid>", "AUTH " + peer.method);
            assertThat(peer.commands.stream().filter(line -> line.startsWith("EHLO")).count()).isEqualTo(implicit ? 1 : 2);
            String data = peer.data.toString();
            assertThat(data).doesNotContain("hidden@", "Bcc:").contains("\r\n..\r\n..end");
            var received = new MimeMessage(sender.getSession(),
                    new ByteArrayInputStream(data.getBytes(StandardCharsets.ISO_8859_1)));
            assertThat(received.getSubject()).isEqualTo("Résumé 📨");
            assertThat(MimeUtility.decodeText(((InternetAddress) received.getFrom()[0]).getPersonal())).isEqualTo("Clínica");
            Multipart parts = (Multipart) received.getContent();
            assertThat(parts.getBodyPart(1).getInputStream().readAllBytes()).isEqualTo(bytes);
        }
    }

    @Test
    void shouldDiscoverSmtp_forDirectAddressSend() throws Exception {
        try (Peer peer = new Peer(false, null)) {
            Properties properties = new Properties();
            properties.setProperty("mail.smtp.host", HOST);
            properties.setProperty("mail.smtp.port", String.valueOf(peer.server.getLocalPort()));
            Session session = Session.getInstance(properties);
            assertThat(session.getTransport(new InternetAddress(RECIPIENT))).isInstanceOf(CarlosSmtpTransport.class);
            MimeMessage message = new MimeMessage(session);
            message.setFrom("clinic@example.invalid");
            message.setRecipients(Message.RecipientType.TO, RECIPIENT);
            message.setText("notice");
            Transport.send(message);
            assertThat(peer.messages.get()).isOne();
        }
    }

    @Test
    @SuppressWarnings("deprecation")
    void shouldUseSameProvider_forAsyncAndMonitoringMail() throws Exception {
        try (Peer peer = new Peer(false, null)) {
            JavaMailSenderImpl sender = peer.sender();
            sender.setPassword(null);
            sender.setUsername(null);
            sender.getJavaMailProperties().setProperty("mail.smtp.auth", "false");
            sender.getJavaMailProperties().setProperty("mail.smtp.host", HOST);
            sender.getJavaMailProperties().setProperty("mail.smtp.port", String.valueOf(sender.getPort()));
            var async = new AsyncMailSender();
            ReflectionTestUtils.setField(async, "mailSender", sender);
            async.setTaskExecutor(new SyncTaskExecutor());
            var message = new SimpleMailMessage();
            message.setTo(RECIPIENT);
            message.setText("notice");
            async.send(message);
            var monitor = new Mailer("synthetic");
            ReflectionTestUtils.invokeMethod(monitor, "setSession", sender.getSession());
            monitor.send(RECIPIENT, "monitoring", "notice", List.of(), false);
            assertThat(peer.messages.get()).isEqualTo(2);
        }
    }

    @Test
    void shouldUseDefaultEnvelope_forConfiguredOneIdHost() throws Exception {
        assertThat(OneIdCleanupScheduler.adaptJavaMailSender(new JavaMailSenderImpl())).isNull();
        try (Peer peer = new Peer(false, trusted)) {
            OneIdCleanupScheduler.adaptJavaMailSender(peer.sender()).send(RECIPIENT, "LOGIN", "notice");
            assertThat(peer.messages.get()).isOne();
        }
    }

    @Test
    void shouldPreserveUncertainty_whenOneIdRelayDropsAcknowledgment() throws Exception {
        try (Peer peer = new Peer(false, trusted)) {
            peer.finalReply = "";
            var adapter = OneIdCleanupScheduler.adaptJavaMailSender(peer.sender());
            var failure = assertThrows(EmailSendingException.class, () -> adapter.send(RECIPIENT, "LOGIN", "notice"));
            assertThat(failure.getReason()).isEqualTo(Reason.UNCONFIRMED);
            assertThat(peer.messages.get()).isOne();
        }
    }

    @ParameterizedTest
    @CsvSource({"false, login.disable, true", "true, login.disable, true",
            "false, mechanisms, PLAIN", "true, mechanisms, plain LOGIN", "false, mechanisms, SYNTHETIC PLAIN"})
    void shouldSelectPermittedMechanism_whenLoginIsNotPreferred(boolean implicit, String setting, String value)
            throws Exception {
        try (Peer peer = new Peer(implicit, trusted)) {
            peer.method = "LOGIN PLAIN SYNTHETIC";
            var sender = peer.sender();
            sender.getJavaMailProperties().setProperty("mail." + sender.getProtocol() + ".auth." + setting, value);
            sender.testConnection();
            assertThat(peer.commands).filteredOn(line -> line.startsWith("AUTH ")).containsExactly("AUTH PLAIN");
        }
    }

    @ParameterizedTest
    @CsvSource({"false, plain.disable, true", "true, plain.disable, true",
            "false, mechanisms, LOGIN", "true, mechanisms, LOGIN"})
    void shouldWithholdLogin_whenOfferedMechanismIsNotPermitted(boolean implicit, String setting, String value)
            throws Exception {
        try (Peer peer = new Peer(implicit, trusted)) {
            peer.method = "PLAIN";
            var sender = peer.sender();
            sender.getJavaMailProperties().setProperty("mail." + sender.getProtocol() + ".auth." + setting, value);
            assertThrows(AuthenticationFailedException.class, sender::testConnection);
            assertThat(peer.commands).noneMatch(line -> line.startsWith("AUTH "));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldSelectPlain_whenSpringDisablesLoginWithBoolean(boolean implicit) throws Exception {
        try (Peer peer = new Peer(implicit, trusted)) {
            peer.method = "LOGIN PLAIN";
            var sender = peer.sender();
            String prefix = "mail." + sender.getProtocol() + ".auth.";
            sender.getJavaMailProperties().put(prefix + "login.disable", Boolean.TRUE);
            sender.getJavaMailProperties().put(prefix + "plain.disable", Boolean.FALSE);
            sender.testConnection();
            assertThat(peer.commands).filteredOn(line -> line.startsWith("AUTH ")).containsExactly("AUTH PLAIN");
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldWithholdLogin_whenSpringDisablesTheOnlyMechanismWithBoolean(boolean implicit) throws Exception {
        try (Peer peer = new Peer(implicit, trusted)) {
            peer.method = "PLAIN";
            var sender = peer.sender();
            sender.getJavaMailProperties().put("mail." + sender.getProtocol() + ".auth.plain.disable", Boolean.TRUE);
            assertThrows(AuthenticationFailedException.class, sender::testConnection);
            assertThat(peer.commands).noneMatch(line -> line.startsWith("AUTH "));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldSkipAuthentication_whenDisabledByBooleanDespiteConfiguredPassword(boolean implicit) throws Exception {
        try (Peer peer = new Peer(implicit, trusted)) {
            var sender = peer.sender();
            sender.getJavaMailProperties().put("mail." + sender.getProtocol() + ".auth", Boolean.FALSE);
            sender.testConnection();
            assertThat(peer.commands).noneMatch(line -> line.startsWith("AUTH "));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"CRAM-MD5", "DIGEST-MD5", "NTLM"})
    void shouldAuthenticate_whenRelayOffersOnlyLegacySasl(String method) throws Exception {
        try (Peer peer = new Peer(method.equals("NTLM"), trusted)) {
            peer.method = method;
            var sender = peer.sender();
            if (method.equals("NTLM")) {
                sender.setUsername("CLINIC\\clinic");
            }
            sender.getJavaMailProperties().setProperty("mail." + sender.getProtocol() + ".from", "bounce@example.invalid");
            OneIdCleanupScheduler.adaptJavaMailSender(sender).send(RECIPIENT, "LOGIN", "notice");
            assertThat(peer.commands).filteredOn(line -> line.startsWith("AUTH ")).containsExactly("AUTH " + method);
            assertThat(peer.commands).contains("MAIL FROM:<bounce@example.invalid>");
            assertThat(peer.messages.get()).isOne();
        }
    }

    @Test
    void shouldRequirePassword_whenRelayRequiresAuthentication() throws Exception {
        try (Peer peer = new Peer(false, trusted)) {
            var sender = peer.sender();
            sender.setPassword(null);
            assertThrows(AuthenticationFailedException.class, sender::testConnection);
            assertThat(peer.commands).isEmpty();
        }
    }

    @Test
    void shouldRespectDisabledMechanisms_whenRelayOffersLegacySasl() throws Exception {
        try (Peer peer = new Peer(false, trusted)) {
            peer.method = "DIGEST-MD5 NTLM";
            var sender = peer.sender();
            sender.getJavaMailProperties().setProperty("mail.smtp.auth.digest-md5.disable", "true");
            sender.getJavaMailProperties().setProperty("mail.smtp.auth.ntlm.disable", "true");
            assertThrows(AuthenticationFailedException.class, sender::testConnection);
            assertThat(peer.commands).noneMatch(line -> line.startsWith("AUTH"));
        }
    }

    @Test
    void shouldStopAfterOneAttempt_whenSaslLoginIsRejected() throws Exception {
        try (Peer peer = new Peer(false, trusted)) {
            peer.method = "DIGEST-MD5 NTLM";
            peer.reject = true;
            assertThrows(AuthenticationFailedException.class, () -> peer.sender().testConnection());
            assertThat(peer.commands).filteredOn(line -> line.startsWith("AUTH ")).containsExactly("AUTH DIGEST-MD5");
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldAbortBeforeAuth_whenTlsIsUnavailableOrUntrusted(boolean implicit) throws Exception {
        for (SSLContext identity : new SSLContext[]{wrongHost, untrusted, null}) {
            try (Peer peer = new Peer(implicit, identity)) {
                var failure = assertThrows(jakarta.mail.MessagingException.class, () -> peer.sender().testConnection());
                assertThat(SMTPEmailSender.deliveryFailure(failure).getReason()).isEqualTo(Reason.UNREACHABLE);
                assertThat(peer.commands).noneMatch(line -> line.startsWith("AUTH"));
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldTimeOut_whenGreetingOrImplicitHandshakeIsSilent(boolean implicit) throws Exception {
        // TCP connects but no peer sends the greeting or TLS ServerHello.
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName(HOST))) {
            var sender = new JavaMailSenderImpl();
            sender.setHost(HOST);
            sender.setPort(server.getLocalPort());
            sender.setProtocol(implicit ? "smtps" : "smtp");
            sender.getJavaMailProperties().setProperty("mail." + sender.getProtocol() + ".timeout", "300");
            var failure = assertTimeoutPreemptively(Duration.ofSeconds(5),
                    () -> assertThrows(jakarta.mail.MessagingException.class, sender::testConnection));
            assertThat(SMTPEmailSender.deliveryFailure(failure).getReason()).isEqualTo(Reason.UNREACHABLE);
        }
    }

    @Test
    void shouldMapConnectionFailure_withoutPerMessageExceptions() {
        var cause = new CarlosSmtpTransport.Failure(Reason.UNREACHABLE, 0);
        var failure = new MailSendException("Connection failed", cause);
        assertThat(SMTPEmailSender.deliveryFailure(failure).getReason()).isEqualTo(Reason.UNREACHABLE);
    }

    @Test
    void shouldWithholdCredentials_whenAuthenticationIsUnsupported() throws Exception {
        try (Peer peer = new Peer(false, trusted)) {
            peer.method = "XOAUTH2";
            assertThrows(AuthenticationFailedException.class, () -> peer.sender().testConnection());
            assertThat(peer.commands).contains("STARTTLS").noneMatch(line -> line.startsWith("AUTH"));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldPreferExplicitPassword_whenUrlContainsSameLogin(boolean stale) throws Exception {
        try (Peer peer = new Peer(false, trusted)) {
            var url = new URLName("smtp", HOST, peer.server.getLocalPort(), null, "clinic", stale ? "old" : null);
            try (Transport transport = Session.getInstance(new Properties()).getTransport(url)) {
                transport.connect("clinic", SECRET);
                assertThat(transport.isConnected()).isTrue();
                assertThat(peer.commands).containsSubsequence("STARTTLS", "AUTH LOGIN");
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"250 accepted", "550 refused", "250 truncated"})
    void shouldNotifyListenersOnce_forEachSubmissionOutcome(String reply) throws Exception {
        try (Peer peer = new Peer(false, trusted)) {
            peer.finalReply = reply;
            var sender = peer.sender();
            var events = new LinkedBlockingQueue<TransportEvent>();
            try (Transport transport = sender.getSession().getTransport("smtp")) {
                transport.addTransportListener(new TransportAdapter() {
                    @Override
                    public void messageDelivered(TransportEvent event) {
                        events.add(event);
                    }

                    @Override
                    public void messageNotDelivered(TransportEvent event) {
                        events.add(event);
                    }

                    @Override
                    public void messagePartiallyDelivered(TransportEvent event) {
                        events.add(event);
                    }
                });
                transport.connect(HOST, sender.getPort(), "clinic", SECRET);
                MimeMessage message = sender.createMimeMessage();
                message.setFrom("clinic@example.invalid");
                message.setText("notice");
                message.saveChanges();
                Address[] recipients = {new InternetAddress(RECIPIENT)};
                if (reply.equals("250 accepted")) {
                    transport.sendMessage(message, recipients);
                } else {
                    var failure = assertThrows(CarlosSmtpTransport.Failure.class,
                            () -> transport.sendMessage(message, recipients));
                    assertThat(failure.reason).isEqualTo(reply.equals("550 refused") ? Reason.REFUSED : Reason.UNCONFIRMED);
                }
                TransportEvent event = events.poll(3, TimeUnit.SECONDS);
                assertThat(event).isNotNull();
                assertThat(event.getMessage()).isSameAs(message);
                if (reply.equals("250 accepted")) {
                    assertThat(event.getType()).isEqualTo(TransportEvent.MESSAGE_DELIVERED);
                    assertThat(event.getValidSentAddresses()).containsExactly(recipients);
                    assertThat(event.getValidUnsentAddresses()).isNull();
                } else {
                    assertThat(event.getType()).isEqualTo(TransportEvent.MESSAGE_NOT_DELIVERED);
                    assertThat(event.getValidSentAddresses()).isNull();
                    if (reply.equals("550 refused")) {
                        assertThat(event.getValidUnsentAddresses()).containsExactly(recipients);
                    } else {
                        assertThat(event.getValidUnsentAddresses()).isNull();
                    }
                }
                assertThat(events).isEmpty();
            }
        }
    }

    @Test
    void shouldAttemptLoginOnce_whenCredentialsAreRejected() throws Exception {
        try (Peer peer = new Peer(false, trusted)) {
            peer.reject = true;
            JavaMailSenderImpl sender = peer.sender();
            MimeMessage message = sender.createMimeMessage();
            message.setRecipients(Message.RecipientType.TO, RECIPIENT);
            message.setText("notice");
            MailException failure = assertThrows(MailException.class, () -> sender.send(message));
            assertThat(SMTPEmailSender.deliveryFailure(failure).getReason()).isEqualTo(Reason.SIGN_IN_REFUSED);
            assertThat(org.apache.commons.lang3.exception.ExceptionUtils.getStackTrace(failure)).doesNotContain(SECRET, "private reply");
            try (Transport transport = sender.getSession().getTransport("smtp")) {
                assertThrows(AuthenticationFailedException.class,
                        () -> transport.connect(HOST, sender.getPort(), "clinic", SECRET));
                peer.reject = false;
                transport.connect(HOST, sender.getPort(), "clinic", SECRET);
            }
            assertThat(peer.commands.stream().filter(line -> line.startsWith("AUTH")).count()).isEqualTo(3);
        }
    }

    @Test
    void shouldAbortBeforeData_withMixedRecipients() throws Exception {
        try (Peer peer = new Peer(false, trusted)) {
            peer.rejectSecond = true;
            var sender = peer.sender();
            MimeMessage message = sender.createMimeMessage();
            message.setRecipients(Message.RecipientType.TO, RECIPIENT + ",other@example.invalid");
            message.setText("notice");
            var failure = SMTPEmailSender.deliveryFailure(assertThrows(MailException.class, () -> sender.send(message)));
            assertThat(failure.getReason()).isEqualTo(Reason.REFUSED);
            assertThat(failure.getReplyCode()).isEqualTo(550);
            assertThat(peer.commands).doesNotContain("DATA");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"MAIL FROM:", "RCPT TO:", "DATA"})
    void shouldReportBareMultilineRefusal_whenRelayKeepsConnectionOpen(String command) throws Exception {
        try (Peer peer = new Peer(false, trusted)) {
            peer.refuseCommand = command;
            var sender = peer.sender();
            sender.getJavaMailProperties().setProperty("mail.smtp.timeout", "1200");
            var failure = SMTPEmailSender.deliveryFailure(assertThrows(MailException.class,
                    () -> sender.send(notice("refused"))));
            assertThat(failure.getReason()).isEqualTo(Reason.REFUSED);
            assertThat(failure.getReplyCode()).isEqualTo(550);
            assertThat(peer.messages.get()).isZero();
            assertThat(peer.commands.getLast()).startsWith(command);
        }
    }

    @ParameterizedTest
    @CsvSource({"false, false", "true, false", "true, true"})
    void shouldSendEachNoticeOnce_whenSpringChecksForConnectionReuse(boolean tls, boolean keepOpen) throws Exception {
        try (Peer peer = new Peer(false, tls ? trusted : null)) {
            peer.keepOpen = keepOpen;
            var sender = peer.sender();
            sender.getJavaMailProperties().setProperty("mail.smtp.auth", Boolean.toString(tls));
            sender.send(notice("first"), notice("second"));
            assertThat(peer.messages.get()).isEqualTo(2);
            assertThat(peer.data.toString()).containsOnlyOnce("Subject: first").containsOnlyOnce("Subject: second");
            assertThat(peer.commands).filteredOn("NOOP"::equals).hasSize(keepOpen ? 1 : 0);
        }
    }

    private static SimpleMailMessage notice(String subject) {
        var message = new SimpleMailMessage();
        message.setFrom("clinic@example.invalid");
        message.setTo(RECIPIENT);
        message.setSubject(subject);
        message.setText("notice");
        return message;
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldReportUnconfirmed_whenAcknowledgmentIsLate(boolean implicit) throws Exception {
        try (Peer peer = new Peer(implicit, trusted)) {
            peer.silent = true;
            var sender = peer.sender();
            sender.getJavaMailProperties().setProperty("mail." + sender.getProtocol() + ".timeout", "500");
            var message = sender.createMimeMessage();
            message.setRecipients(Message.RecipientType.TO, RECIPIENT);
            message.setText("notice");
            var failure = assertTimeoutPreemptively(Duration.ofSeconds(6),
                    () -> assertThrows(MailException.class, () -> sender.send(message)));
            assertThat(SMTPEmailSender.deliveryFailure(failure).getReason()).isEqualTo(Reason.UNCONFIRMED);
            assertThat(peer.messages.get()).isOne();
        }
    }

    @Test
    void shouldLeaveDataUnterminated_whenSerializationFails() throws Exception {
        try (Peer peer = new Peer(false, trusted)) {
            var sender = peer.sender();
            MimeMessage message = new MimeMessage(sender.getSession()) {
                @Override
                public void writeTo(OutputStream out, String[] ignored) throws IOException {
                    out.write("truncated".getBytes(StandardCharsets.US_ASCII));
                    out.flush();
                    out.close();
                    throw new IOException(RECIPIENT);
                }
            };
            message.setRecipients(Message.RecipientType.TO, RECIPIENT);
            message.setText("notice");
            var failure = assertThrows(MailException.class, () -> sender.send(message));
            assertThat(SMTPEmailSender.deliveryFailure(failure).getReason()).isEqualTo(Reason.OTHER);
            assertThat(org.apache.commons.lang3.exception.ExceptionUtils.getStackTrace(failure)).doesNotContain(RECIPIENT);
            assertThat(peer.finished.await(3, TimeUnit.SECONDS)).isTrue();
            assertThat(peer.commands).contains("DATA").doesNotContain("QUIT");
            assertThat(peer.messages.get()).isZero();
        }
    }

    @Test
    void shouldCancelDeadlinesAndStopTimer_onDisconnect() throws Exception {
        ScheduledThreadPoolExecutor timer;
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName(HOST));
             Socket socket = new SmtpSocketFactory(1000).createSocket()) {
            socket.connect(server.getLocalSocketAddress());
            timer = (ScheduledThreadPoolExecutor) ReflectionTestUtils.getField(socket, "timer");
            try (Socket reader = server.accept()) {
                reader.setSoTimeout(2000);
                OutputStream out = socket.getOutputStream();
                out.write(42);
                assertThat(reader.getInputStream().read()).isEqualTo(42);
                assertThat(timer.getQueue()).isEmpty();
                assertThat(timer.isShutdown()).isFalse();
            }
        }
        assertThat(timer.awaitTermination(2, TimeUnit.SECONDS)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldAbortWrite_whenTlsPeerStopsReading(boolean implicit) throws Exception {
        try (Peer peer = new Peer(implicit, trusted)) {
            peer.stall = true;
            var sender = peer.sender();
            sender.getJavaMailProperties().setProperty("mail." + sender.getProtocol() + ".writetimeout", "250");
            AtomicInteger blocks = new AtomicInteger();
            MimeMessage message = new MimeMessage(sender.getSession()) {
                @Override
                public void writeTo(OutputStream out, String[] ignored) throws IOException {
                    byte[] block = new byte[16384];
                    for (int i = 0; i < 4096; i++) {
                        out.write(block);
                        blocks.incrementAndGet();
                    }
                }
            };
            message.setRecipients(Message.RecipientType.TO, RECIPIENT);
            message.setText("notice");
            var failure = assertTimeoutPreemptively(Duration.ofSeconds(10),
                    () -> assertThrows(MailException.class, () -> sender.send(message)));
            assertThat(blocks.get()).isBetween(1, 4095);
            assertThat(SMTPEmailSender.deliveryFailure(failure).getReason()).isEqualTo(Reason.OTHER);
        }
    }

    private static final class Peer implements AutoCloseable {
        private final ServerSocket server = new ServerSocket(0, 5, InetAddress.getByName(HOST));
        private final List<String> commands = new CopyOnWriteArrayList<>();
        private final StringBuffer data = new StringBuffer();
        private final AtomicInteger messages = new AtomicInteger();
        private final CountDownLatch release = new CountDownLatch(1);
        private final CountDownLatch finished = new CountDownLatch(1);
        private final boolean implicit;
        private final SSLContext context;
        private final Thread worker;
        private volatile String method = "LOGIN";
        private volatile String finalReply = "250 accepted";
        private volatile boolean reject;
        private volatile boolean rejectSecond;
        private volatile String refuseCommand;
        private volatile boolean keepOpen;
        private volatile boolean silent;
        private volatile boolean stall;

        Peer(boolean implicit, SSLContext context) throws IOException {
            this.implicit = implicit;
            this.context = context;
            worker = Thread.ofVirtual().start(this::listen);
        }

        JavaMailSenderImpl sender() {
            var sender = new JavaMailSenderImpl();
            sender.setHost(HOST);
            sender.setPort(server.getLocalPort());
            sender.setProtocol(implicit ? "smtps" : "smtp");
            sender.setUsername("clinic");
            sender.setPassword(SECRET);
            var properties = sender.getJavaMailProperties();
            String prefix = "mail." + sender.getProtocol() + ".";
            properties.setProperty(prefix + "auth", "true");
            properties.setProperty(prefix + "timeout", "3000");
            return sender;
        }

        private void listen() {
            while (!server.isClosed()) {
                try (Socket socket = server.accept()) {
                    socket.setSoTimeout(5000);
                    if (implicit && context != null) {
                        try (Socket tls = upgrade(socket)) {
                            exchange(tls, true);
                        }
                    } else {
                        exchange(socket, true);
                    }
                } catch (IOException ignored) {
                    // Includes intentional disconnects and failed TLS handshakes.
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return;
                } finally {
                    finished.countDown();
                }
            }
        }

        private SSLSocket upgrade(Socket socket) throws IOException {
            SSLSocket tls = (SSLSocket) context.getSocketFactory().createSocket(socket, HOST, socket.getPort(), true);
            tls.setUseClientMode(false);
            tls.setEnabledProtocols(new String[]{implicit ? "TLSv1.3" : "TLSv1.2"});
            tls.startHandshake();
            return tls;
        }

        private void exchange(Socket socket, boolean greet) throws IOException, InterruptedException {
            var in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.ISO_8859_1));
            OutputStream out = socket.getOutputStream();
            if (greet) {
                reply(out, "220 synthetic");
            }
            for (String line; (line = in.readLine()) != null;) {
                if (line.startsWith("AUTH DIGEST-MD5") || line.startsWith("AUTH NTLM") || line.equals("AUTH CRAM-MD5")) {
                    String[] parts = line.split(" ", 3);
                    commands.add("AUTH " + parts[1]);
                    if (reject) {
                        reply(out, "535 private reply");
                    } else {
                        authenticate(in, out, parts);
                    }
                    continue;
                }
                commands.add(line);
                if (line.startsWith("EHLO")) {
                    reply(out, "250-synthetic");
                    reply(out, "250-SIZE 100000000");
                    reply(out, socket instanceof SSLSocket ? "250 aUtH " + method.toLowerCase(java.util.Locale.ROOT)
                            : context == null ? "250 OK" : "250 StArTtLs");
                } else if (line.equals("STARTTLS") && context != null) {
                    reply(out, "220 ready");
                    try (Socket tls = upgrade(socket)) {
                        exchange(tls, false);
                    }
                    return;
                } else if (line.startsWith("AUTH ")) {
                    reply(out, "334 ");
                    in.readLine();
                    boolean wrongPassword = false;
                    if (line.equals("AUTH LOGIN")) {
                        reply(out, "334 ");
                        String expected = Base64.getEncoder().encodeToString(SECRET.getBytes(StandardCharsets.UTF_8));
                        wrongPassword = !expected.equals(in.readLine());
                    }
                    reply(out, reject || wrongPassword ? "535 private reply" : "235 OK");
                } else if (refuseCommand != null && line.startsWith(refuseCommand)) {
                    reply(out, "550-synthetic\r\n550");
                } else if (rejectSecond && line.startsWith("RCPT TO:<other")) {
                    reply(out, "550 private reply");
                } else if (line.equals("DATA")) {
                    reply(out, "354 send");
                    if (stall) {
                        release.await();
                        return;
                    }
                    while ((line = in.readLine()) != null && !line.equals(".")) {
                        data.append(line).append("\r\n");
                    }
                    if (line != null) {
                        messages.incrementAndGet();
                        if (silent) {
                            release.await();
                        }
                        if (finalReply.isEmpty() || finalReply.equals("250 truncated")) {
                            out.write(finalReply.getBytes(StandardCharsets.US_ASCII));
                            out.flush();
                        } else {
                            reply(out, finalReply);
                        }
                        if (keepOpen) {
                            continue;
                        }
                    }
                    return; // Deliberately do not wait for QUIT.
                } else {
                    reply(out, "250 OK");
                }
            }
        }

        private static void authenticate(BufferedReader in, OutputStream out, String[] parts) throws IOException {
            String realm = parts[1].equals("NTLM") ? "CLINIC" : HOST;
            SaslServer server = Sasl.createSaslServer(parts[1], "smtp", realm, Map.of(), callbacks -> {
                for (var callback : callbacks) {
                    switch (callback) {
                        case RealmCallback r -> r.setText(r.getDefaultText());
                        case NameCallback n -> n.setName(n.getDefaultName());
                        case PasswordCallback p -> p.setPassword(SECRET.toCharArray());
                        case AuthorizeCallback a -> a.setAuthorized(a.getAuthenticationID().equals(a.getAuthorizationID()));
                        default -> throw new UnsupportedCallbackException(callback);
                    }
                }
            });
            try {
                byte[] response = parts.length == 3 ? Base64.getDecoder().decode(parts[2]) : new byte[0];
                while (!server.isComplete()) {
                    byte[] challenge = server.evaluateResponse(response);
                    if (challenge != null) {
                        reply(out, "334 " + Base64.getEncoder().encodeToString(challenge));
                        response = Base64.getDecoder().decode(in.readLine());
                    }
                }
                reply(out, "clinic".equals(server.getAuthorizationID()) ? "235 OK" : "535 wrong user");
            } finally {
                server.dispose();
            }
        }

        private static void reply(OutputStream out, String line) throws IOException {
            out.write((line + "\r\n").getBytes(StandardCharsets.US_ASCII));
            out.flush();
        }

        @Override
        public void close() throws Exception {
            server.close();
            release.countDown();
            worker.interrupt();
            worker.join(Duration.ofSeconds(5));
            assertThat(worker.isAlive()).isFalse();
        }
    }
}
