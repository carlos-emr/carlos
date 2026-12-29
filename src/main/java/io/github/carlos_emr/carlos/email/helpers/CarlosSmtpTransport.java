/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.email.helpers;

import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import javax.security.auth.callback.NameCallback;
import javax.security.auth.callback.PasswordCallback;
import javax.security.auth.callback.UnsupportedCallbackException;
import javax.security.sasl.RealmCallback;
import javax.security.sasl.RealmChoiceCallback;
import javax.security.sasl.Sasl;
import javax.security.sasl.SaslClient;

import jakarta.mail.Address;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.URLName;
import jakarta.mail.event.TransportEvent;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;

import org.apache.commons.io.output.CloseShieldOutputStream;
import org.apache.commons.io.output.WriterOutputStream;
import org.apache.commons.net.smtp.AuthenticatingSMTPClient;
import org.apache.commons.net.smtp.AuthenticatingSMTPClient.AUTH_METHOD;

import com.google.common.base.Ascii;

import io.github.carlos_emr.carlos.utility.EmailSendingException.Reason;

/**
 * Jakarta Mail SMTP and SMTPS provider for CARLOS. Only the relay's complete
 * acceptance reply after the terminating dot confirms handover.
 *
 * @since 2026-12-29
 */
public final class CarlosSmtpTransport extends Transport {
    private final String prefix;
    private SmtpClient client;
    private boolean rejected;

    /**
     * Called by Jakarta Mail provider discovery for smtp and smtps.
     *
     * @param session Session providing mail configuration and credentials
     * @param url URLName specifying the protocol and optional connection defaults
     */
    public CarlosSmtpTransport(Session session, URLName url) {
        super(session, url);
        prefix = "mail." + url.getProtocol() + ".";
    }

    private int positive(String key, int fallback) {
        String value = session.getProperty(prefix + key);
        if (value == null) {
            return fallback;
        }
        int number = Integer.parseInt(value);
        if (number <= 0) {
            throw new IllegalArgumentException("Invalid SMTP setting");
        }
        return number;
    }

    private boolean enabled(String key) {
        return enabled(key, false);
    }

    private boolean enabled(String key, boolean fallback) {
        String name = prefix + key;
        // Spring callers can supply Boolean values, which Properties.getProperty ignores.
        if (session.getProperties().get(name) instanceof Boolean flag) {
            return flag;
        }
        String value = session.getProperty(name);
        return value == null ? fallback : Boolean.parseBoolean(value);
    }

    /**
     * Opens one connection, using verified TLS before authentication. An explicit
     * password takes precedence over credentials in the transport URL.
     *
     * @param host String relay host, or null to use the configured host
     * @param port int relay port, or -1 to use the configured or protocol default port
     * @param user String login name, or null to use the configured identity
     * @param password String explicit password, or null to use Jakarta Mail lookup
     * @throws MessagingException if connection, TLS or authentication fails
     */
    @Override
    public synchronized void connect(String host, int port, String user, String password) throws MessagingException {
        rejected = false;
        // Geronimo 1.2.0 overwrites an explicit password when the supplied user
        // matches the URL. Let it infer that same user to preserve the password.
        String login = user != null && user.equals(url.getUsername()) ? null : user;
        super.connect(host, port, login, password);
    }

    @Override
    protected boolean protocolConnect(String host, int port, String user, String password) throws MessagingException {
        // Geronimo Service.connect calls this twice on AuthenticationFailedException. Allow
        // prompting for missing credentials, but never resubmit a rejected login.
        if (rejected) {
            throw new AuthenticationFailedException("SMTP sign-in refused");
        }
        boolean implicit = prefix.equals("mail.smtps.") || enabled("ssl.enable");
        boolean authenticate = enabled("auth", password != null);
        if (authenticate && (user == null || password == null)) {
            return false;
        }

        client = new SmtpClient(implicit);
        boolean ready = false;
        try {
            client.setSocketFactory(new SmtpSocketFactory(positive("writetimeout", 30_000)));
            client.setConnectTimeout(positive("connectiontimeout", 30_000));
            client.setDefaultTimeout(positive("timeout", 30_000));
            client.setEndpointCheckingEnabled(true);
            client.setEnabledProtocols(new String[]{"TLSv1.3", "TLSv1.2"});
            // AUTH credentials are encoded separately from the byte-preserving MIME writer.
            client.setCharset(StandardCharsets.UTF_8);
            String relay = host == null ? "localhost" : host;
            client.connect(relay, port < 0 ? positive("port", implicit ? 465 : 25) : port);
            if (client.getReplyCode() != 220) {
                throw new Failure(Reason.UNREACHABLE, 0);
            }
            boolean requireTls = authenticate || enabled("starttls.required");
            String local = client.getLocalAddress().getHostAddress();
            String domain = local.contains(":") ? "[IPv6:" + local + "]" : "[" + local + "]";
            if (client.ehlo(domain) != 250) {
                if (requireTls || !client.login(domain)) {
                    throw new Failure(Reason.UNREACHABLE, 0);
                }
            } else if (!implicit && (requireTls || enabled("starttls.enable") && offers("STARTTLS"))) {
                if (!offers("STARTTLS") || !client.execTLS() || client.ehlo(domain) != 250) {
                    throw new Failure(Reason.UNREACHABLE, 0);
                }
            }
            if (authenticate && !login(relay, user, password)) {
                rejected = true;
                throw new AuthenticationFailedException("SMTP sign-in refused");
            }
            ready = true;
            return true;
        } catch (IOException | GeneralSecurityException | RuntimeException failure) {
            throw new Failure(Reason.UNREACHABLE, 0);
        } finally {
            if (!ready) {
                disconnect();
            }
        }
    }

    private boolean offers(String extension) {
        return Arrays.stream(client.getReplyStrings())
                .anyMatch(line -> line.length() > 4 && Ascii.equalsIgnoreCase(line.substring(4).trim(), extension));
    }

    private boolean login(String relay, String user, String password) throws IOException, GeneralSecurityException {
        Set<String> methods = Arrays.stream(client.getReplyStrings())
                .filter(line -> line.length() > 4)
                .map(line -> Ascii.toUpperCase(line.substring(4)))
                .filter(line -> line.startsWith("AUTH ") || line.startsWith("AUTH="))
                .flatMap(line -> Arrays.stream(line.substring(5).split("\\s+")))
                .collect(Collectors.toSet());
        // As in Angus, an explicit list replaces the defaults, including their disable flags.
        String configured = session.getProperty(prefix + "auth.mechanisms");
        String order = configured == null ? "LOGIN PLAIN CRAM-MD5 DIGEST-MD5 NTLM" : Ascii.toUpperCase(configured);
        for (String method : order.split("\\s+")) {
            if (!methods.contains(method)
                    || configured == null && enabled("auth." + Ascii.toLowerCase(method) + ".disable")) {
                continue;
            }
            // Only select a supported method. Never try a second login after a refusal.
            if (method.equals("DIGEST-MD5") || method.equals("NTLM")) {
                return loginSasl(method, relay, user, password);
            }
            AUTH_METHOD auth = switch (method) {
                case "LOGIN" -> AUTH_METHOD.LOGIN;
                case "PLAIN" -> AUTH_METHOD.PLAIN;
                case "CRAM-MD5" -> AUTH_METHOD.CRAM_MD5;
                default -> null;
            };
            if (auth != null) {
                return client.auth(auth, user, password) && client.getReplyCode() == 235;
            }
        }
        return false;
    }

    private boolean loginSasl(String method, String relay, String user, String password) throws IOException {
        int separator = method.equals("NTLM") ? user.indexOf('\\') : -1;
        String name = user.substring(separator + 1);
        String domain = separator < 0 ? session.getProperties().getProperty(prefix + "auth.ntlm.domain", "")
                : user.substring(0, separator);
        SaslClient sasl = Sasl.createSaslClient(new String[]{method}, null, "smtp", relay,
                Map.of(Sasl.QOP, "auth"), callbacks -> {
                    for (var callback : callbacks) {
                        switch (callback) {
                            case NameCallback n -> n.setName(name);
                            case PasswordCallback p -> p.setPassword(password.toCharArray());
                            case RealmCallback r -> r.setText(method.equals("NTLM") ? domain : r.getDefaultText());
                            case RealmChoiceCallback choice -> choice.setSelectedIndex(choice.getDefaultChoice());
                            default -> throw new UnsupportedCallbackException(callback);
                        }
                    }
                });
        if (sasl == null) {
            return false;
        }
        try {
            String argument = method;
            if (sasl.hasInitialResponse()) {
                argument += " " + Base64.getEncoder().encodeToString(sasl.evaluateChallenge(new byte[0]));
            }
            int code = client.sendCommand("AUTH", argument);
            // Both mechanisms finish within two challenges, including DIGEST-MD5's server proof.
            for (int round = 0; round < 2 && code == 334 && !sasl.isComplete(); round++) {
                String challenge = client.getReplyString().substring(4).trim();
                byte[] response = sasl.evaluateChallenge(Base64.getDecoder().decode(challenge));
                code = client.sendCommand(response == null ? "" : Base64.getEncoder().encodeToString(response));
            }
            return code == 235 && sasl.isComplete();
        } finally {
            sasl.dispose();
        }
    }

    /**
     * Spring checks this before reusing the transport in a batch. A relay may
     * disconnect after accepting a message, so probe before the next envelope.
     *
     * @return boolean indicating whether the connection is available for another submission
     */
    @Override
    public synchronized boolean isConnected() {
        if (!super.isConnected()) {
            return false;
        }
        try {
            if (!client.submitting || client.noop() == 250) {
                return true;
            }
        } catch (IOException ignored) {
            // A failed probe can only affect the next message.
        }
        disconnect();
        setConnected(false);
        return false;
    }

    /**
     * Submits a MIME message to the entire envelope or aborts the transaction.
     * An UNCONFIRMED message may already have arrived. Ask the recipient or
     * check the account's sent messages before resending. Jakarta Mail has no
     * event for uncertainty, so a failure event then leaves both recipient lists unset.
     *
     * @param message Message containing the MIME content to stream to the relay
     * @param addresses Address[] envelope recipients, including any blind copies
     * @throws IllegalStateException if the transport is disconnected
     * @throws MessagingException if handover fails or cannot be confirmed
     */
    @Override
    public synchronized void sendMessage(Message message, Address[] addresses) throws MessagingException {
        if (!super.isConnected()) {
            throw new IllegalStateException("SMTP is not connected");
        }
        boolean accepted = false;
        Address[] unsent = null;
        Reason interrupted = Reason.OTHER;
        try {
            if (!(message instanceof MimeMessage mime) || addresses == null || addresses.length == 0) {
                throw new Failure(Reason.OTHER, 0);
            }
            client.submitting = true;
            if (!client.setSender(sender(mime))) {
                throw replyFailure(Reason.OTHER);
            }
            for (Address address : addresses) {
                if (!client.addRecipient(mailbox(address))) {
                    throw replyFailure(Reason.OTHER);
                }
            }
            // The relay has validated every recipient. A refusal at DATA now
            // means these addresses are valid but unsent.
            unsent = addresses;
            Writer data = client.sendMessageData();
            if (data == null || client.getReplyCode() != 354) {
                throw replyFailure(Reason.OTHER);
            }
            // Commons Net writes ISO-8859-1. Map each MIME octet to the same code point.
            // Never close the DATA writer on a serialization failure: close emits the dot.
            var output = WriterOutputStream.builder().setWriter(data).setCharset(StandardCharsets.ISO_8859_1).get();
            mime.writeTo(CloseShieldOutputStream.wrap(output), new String[]{"Bcc", "Content-Length"});
            output.flush();
            interrupted = Reason.UNCONFIRMED;
            unsent = null;
            data.close();
            if (!client.completePendingCommand() || client.getReplyCode() != 250) {
                if (client.getReplyCode() >= 400) {
                    unsent = addresses;
                }
                throw replyFailure(Reason.UNCONFIRMED);
            }
            accepted = true;
        } catch (Failure failure) {
            throw failure;
        } catch (IOException | MessagingException | RuntimeException failure) {
            throw new Failure(interrupted, 0);
        } finally {
            if (accepted) {
                notifyTransportListeners(TransportEvent.MESSAGE_DELIVERED, addresses.clone(), null, null, message);
            } else {
                disconnect();
                setConnected(false);
                notifyTransportListeners(TransportEvent.MESSAGE_NOT_DELIVERED, null,
                        unsent == null ? null : unsent.clone(), null, message);
            }
        }
    }

    private static final class SmtpClient extends AuthenticatingSMTPClient {
        private static final int MAX_REPLY_LINE = 512; // RFC 5321 §4.5.3.1.5, including CRLF
        private static final Pattern REPLY_LINE = Pattern.compile("([2-5][0-9]{2})(?:([- ])[\\t\\x20-\\x7e]*)?\\r\\n");

        private boolean submitting;
        private int submissionCode;

        SmtpClient(boolean implicit) {
            super("TLS", implicit, StandardCharsets.ISO_8859_1.name());
        }

        /**
         * Commons Net accepts partial lines at EOF and waits for more text after
         * a bare final code in a multiline reply. Use its normal capability and
         * AUTH handling, then switch to strict framing for every reply starting
         * with MAIL FROM, including the one read by completePendingCommand().
         */
        @Override
        public int getReply() throws IOException {
            if (!submitting) {
                return super.getReply();
            }
            Matcher line = readReplyLine();
            String code = line.group(1);
            while ("-".equals(line.group(2))) {
                line = readReplyLine();
                if (!code.equals(line.group(1))) {
                    throw new IOException("Inconsistent SMTP reply codes");
                }
            }
            submissionCode = Integer.parseInt(code);
            return submissionCode;
        }

        @Override
        public int getReplyCode() {
            return submitting ? submissionCode : super.getReplyCode();
        }

        private Matcher readReplyLine() throws IOException {
            var line = new StringBuilder();
            while (line.length() < MAX_REPLY_LINE) {
                int next = _input_.read();
                if (next == -1) {
                    break;
                }
                line.append((char) next);
                if (next == '\n') {
                    Matcher reply = REPLY_LINE.matcher(line);
                    if (reply.matches()) {
                        return reply;
                    }
                    break;
                }
            }
            throw new IOException("Incomplete or malformed SMTP reply");
        }
    }

    private String sender(MimeMessage message) throws MessagingException {
        String override = session.getProperty(prefix + "from");
        if (override != null && !override.isBlank()) {
            return mailbox(new InternetAddress(override));
        }
        Address[] from = message.getFrom();
        return mailbox(from == null || from.length == 0 ? InternetAddress.getLocalAddress(session) : from[0]);
    }

    private static String mailbox(Address address) throws MessagingException {
        if (!(address instanceof InternetAddress internet) || internet.isGroup()) {
            throw new Failure(Reason.OTHER, 0);
        }
        String value = internet.getAddress();
        if (value == null || value.isBlank() || value.chars().anyMatch(c -> c < 32 || c >= 127 || c == '<' || c == '>')) {
            throw new Failure(Reason.OTHER, 0);
        }
        return value;
    }

    private Failure replyFailure(Reason fallback) {
        int code = client.getReplyCode();
        return code >= 400 ? new Failure(Reason.REFUSED, code) : new Failure(fallback, 0);
    }

    private void disconnect() {
        try {
            client.disconnect();
        } catch (IOException ignored) {
            // The exchange already has a definitive outcome.
        } finally {
            client = null;
        }
    }

    /**
     * Releases the connection even when QUIT fails. A failed QUIT cannot
     * revoke an already accepted message.
     *
     * @throws MessagingException if Jakarta Mail cannot finish closing the service
     */
    @Override
    public synchronized void close() throws MessagingException {
        if (client != null) {
            try {
                client.logout();
            } catch (IOException ignored) {
                // A lost QUIT reply cannot revoke acceptance.
            } finally {
                disconnect();
            }
        }
        super.close();
    }

    /** No raw reply text or addresses may cross the transport boundary. */
    static final class Failure extends MessagingException {
        final Reason reason;
        final int code;

        Failure(Reason reason, int code) {
            super("SMTP exchange failed: " + reason);
            this.reason = reason;
            this.code = code;
        }
    }
}
