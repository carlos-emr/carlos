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
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import jakarta.mail.Address;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.URLName;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;

import org.apache.commons.io.output.CloseShieldOutputStream;
import org.apache.commons.io.output.WriterOutputStream;
import org.apache.commons.net.smtp.AuthenticatingSMTPClient;
import org.apache.commons.net.smtp.AuthenticatingSMTPClient.AUTH_METHOD;
import org.apache.commons.net.smtp.SMTPConnectionClosedException;

import com.google.common.base.Ascii;

import io.github.carlos_emr.carlos.utility.EmailSendingException.Reason;

/** Jakarta Mail provider for CARLOS. Only the reply after the terminating dot confirms delivery. */
public final class CarlosSmtpTransport extends Transport {
    private final String prefix;
    private SmtpClient client;
    private boolean rejected;

    /** Called by Jakarta Mail provider discovery for smtp and smtps. */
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
        return Boolean.parseBoolean(session.getProperty(prefix + key));
    }

    @Override
    public synchronized void connect(String host, int port, String user, String password) throws MessagingException {
        rejected = false;
        super.connect(host, port, user, password);
    }

    @Override
    protected boolean protocolConnect(String host, int port, String user, String password) throws MessagingException {
        // Geronimo Service.connect calls this twice on AuthenticationFailedException. Allow
        // prompting for missing credentials, but never resubmit a rejected login.
        if (rejected) {
            throw new AuthenticationFailedException("SMTP sign-in refused");
        }
        boolean implicit = prefix.equals("mail.smtps.") || enabled("ssl.enable");
        boolean authenticate = session.getProperty(prefix + "auth") == null ? password != null : enabled("auth");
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
            client.connect(host == null ? "localhost" : host, port < 0 ? positive("port", implicit ? 465 : 25) : port);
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
            if (authenticate && !login(user, password)) {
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

    private boolean login(String user, String password) throws IOException, GeneralSecurityException {
        Set<String> methods = Arrays.stream(client.getReplyStrings())
                .filter(line -> line.length() > 4)
                .map(line -> Ascii.toUpperCase(line.substring(4)))
                .filter(line -> line.startsWith("AUTH ") || line.startsWith("AUTH="))
                .flatMap(line -> Arrays.stream(line.substring(5).split("\\s+")))
                .collect(Collectors.toSet());
        for (AUTH_METHOD method : new AUTH_METHOD[]{AUTH_METHOD.LOGIN, AUTH_METHOD.PLAIN, AUTH_METHOD.CRAM_MD5}) {
            if (methods.contains(AUTH_METHOD.getAuthName(method))) {
                return client.auth(method, user, password) && client.getReplyCode() == 235;
            }
        }
        return false;
    }

    @Override
    public synchronized void sendMessage(Message message, Address[] addresses) throws MessagingException {
        if (!isConnected()) {
            throw new IllegalStateException("SMTP is not connected");
        }
        boolean accepted = false;
        Reason interrupted = Reason.OTHER;
        try {
            if (!(message instanceof MimeMessage mime) || addresses == null || addresses.length == 0) {
                throw new Failure(Reason.OTHER, 0);
            }
            if (!client.setSender(sender(mime))) {
                throw replyFailure(Reason.OTHER);
            }
            for (Address address : addresses) {
                if (!client.addRecipient(mailbox(address))) {
                    throw replyFailure(Reason.OTHER);
                }
            }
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
            data.close();
            int code = client.readDataReply();
            if (code >= 400) {
                throw new Failure(Reason.REFUSED, code);
            }
            if (code != 250) {
                throw new Failure(Reason.UNCONFIRMED, 0);
            }
            accepted = true;
        } catch (Failure failure) {
            throw failure;
        } catch (SMTPConnectionClosedException closed) {
            throw client.getReplyCode() == 421 ? replyFailure(interrupted) : new Failure(interrupted, 0);
        } catch (IOException | MessagingException | RuntimeException failure) {
            throw new Failure(interrupted, 0);
        } finally {
            if (!accepted) {
                disconnect();
                setConnected(false);
            }
        }
    }

    private static final class SmtpClient extends AuthenticatingSMTPClient {
        private static final int MAX_REPLY_LINE = 512; // RFC 5321 §4.5.3.1.5, including CRLF
        private static final Pattern REPLY_LINE = Pattern.compile("([2-5][0-9]{2})(?:([- ])[\\t\\x20-\\x7e]*)?\\r\\n");

        SmtpClient(boolean implicit) {
            super("TLS", implicit, StandardCharsets.ISO_8859_1.name());
        }

        /**
         * Commons Net's completePendingCommand() loses the distinction between CRLF and EOF
         * and waits for more text after a bare final code in a multiline reply. The relay
         * cannot reply to the dot until after the 354 has been consumed and DATA written,
         * so read this reply directly from the active (possibly TLS) stream.
         */
        int readDataReply() throws IOException, Failure {
            Matcher line = readReplyLine();
            String code = line.group(1);
            while ("-".equals(line.group(2))) {
                line = readReplyLine();
                if (!code.equals(line.group(1))) {
                    throw new Failure(Reason.UNCONFIRMED, 0);
                }
            }
            return Integer.parseInt(code);
        }

        private Matcher readReplyLine() throws IOException, Failure {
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
            throw new Failure(Reason.UNCONFIRMED, 0);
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

    private boolean validReply() {
        String code = Integer.toString(client.getReplyCode());
        String[] lines = client.getReplyStrings();
        for (int i = 0; i < lines.length; i++) {
            String separator = i == lines.length - 1 ? " " : "-";
            if (!lines[i].startsWith(code + separator) && !(i == lines.length - 1 && lines[i].equals(code))) {
                return false;
            }
        }
        return lines.length != 0;
    }

    private Failure replyFailure(Reason fallback) {
        int code = client.getReplyCode();
        return code >= 400 && code <= 599 && validReply() ? new Failure(Reason.REFUSED, code) : new Failure(fallback, 0);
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
