/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal.scan;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * ClamAV's daemon, {@code clamd}, as a {@link VirusScanner}: the first backend (issue #282; decision
 * 5, ClamAV on the CARLOS host over a local socket).
 *
 * <p>Each file is streamed with clamd's {@code INSTREAM} command over a Unix domain socket or a
 * loopback TCP port, never another host: {@code zINSTREAM\0}, then chunks of a 4-byte big-endian
 * length and that many bytes, then a zero length. clamd answers {@code stream: OK},
 * {@code stream: <signature> FOUND} or {@code <message> ERROR}, ended by a NUL.
 *
 * <p>Fails closed: only the exact answer {@code stream: OK} is clean. A finding is a finding. Any
 * other answer, a connection that fails or closes early, and a scan that runs past its deadline are
 * {@link VirusScanVerdict.Outcome#UNAVAILABLE}, so the file stays in quarantine. The deadline covers
 * the whole exchange, connecting included: a daemon that accepts and never answers cannot hold the
 * caller. Nothing here logs; the verdict's detail is safe to log.
 *
 * @since 2026-12-15
 */
public final class ClamdScanClient implements VirusScanner {
    /** The default chunk size; clamd's own default stream limit is far larger. */
    static final int DEFAULT_CHUNK_BYTES = 64 * 1024;
    /** clamd's answers are one short line; anything longer is not an answer this client knows. */
    static final int MAX_REPLY_BYTES = 4096;
    private static final int MAX_CHUNK_BYTES = 1024 * 1024;
    private static final int MAX_VERSION_CHARS = 128;
    private static final byte[] INSTREAM = "zINSTREAM\0".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] VERSION = "zVERSION\0".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] END_OF_STREAM = new byte[4];

    /** Closes an exchange at its deadline, which ends any blocked connect, read or write. */
    private static final ScheduledExecutorService DEADLINES =
            Executors.newSingleThreadScheduledExecutor(task -> {
                Thread thread = new Thread(task, "clamd-scan-deadline");
                thread.setDaemon(true);
                return thread;
            });

    private final SocketAddress address;
    private final Duration timeout;
    private final int chunkBytes;

    /**
     * @param address a {@link UnixDomainSocketAddress}, or a resolved loopback
     *     {@link InetSocketAddress}
     * @param timeout the most one scan may take, connecting included
     * @throws IllegalArgumentException if the address is another host's, or the timeout is not
     *     positive
     */
    public ClamdScanClient(SocketAddress address, Duration timeout) {
        this(address, timeout, DEFAULT_CHUNK_BYTES);
    }

    ClamdScanClient(SocketAddress address, Duration timeout, int chunkBytes) {
        this.address = requireLocal(address);
        Objects.requireNonNull(timeout, "timeout");
        if (timeout.isNegative() || timeout.isZero()) {
            throw new IllegalArgumentException("clamd timeout must be positive");
        }
        if (chunkBytes < 1 || chunkBytes > MAX_CHUNK_BYTES) {
            throw new IllegalArgumentException("clamd chunk size out of range");
        }
        this.timeout = timeout;
        this.chunkBytes = chunkBytes;
    }

    private static SocketAddress requireLocal(SocketAddress address) {
        Objects.requireNonNull(address, "address");
        if (address instanceof UnixDomainSocketAddress) {
            return address;
        }
        if (address instanceof InetSocketAddress inet
                && inet.getAddress() != null
                && inet.getAddress().isLoopbackAddress()) {
            return address;
        }
        // The files are the patient's plain documents: they never leave this host to be scanned.
        throw new IllegalArgumentException("clamd must be reached over a local socket");
    }

    @Override
    public VirusScanVerdict scan(InputStream content) {
        Objects.requireNonNull(content, "content");
        Exchange exchange;
        try {
            exchange = new Exchange(address, timeout);
        } catch (IOException e) {
            return VirusScanVerdict.unavailable(VirusScanVerdict.REASON_CONNECT_FAILED);
        }
        try (exchange) {
            try {
                exchange.connect();
            } catch (IOException e) {
                return VirusScanVerdict.unavailable(exchange.timedOut()
                        ? VirusScanVerdict.REASON_TIMED_OUT
                        : VirusScanVerdict.REASON_CONNECT_FAILED);
            }
            return stream(exchange, content);
        }
    }

    private VirusScanVerdict stream(Exchange exchange, InputStream content) {
        try {
            exchange.write(INSTREAM);
            byte[] buffer = new byte[chunkBytes];
            while (true) {
                int read;
                try {
                    read = content.readNBytes(buffer, 0, buffer.length);
                } catch (IOException e) {
                    return VirusScanVerdict.unavailable(VirusScanVerdict.REASON_SOURCE_UNREADABLE);
                }
                if (read == 0) {
                    break;
                }
                exchange.writeChunk(buffer, read);
                if (read < buffer.length) {
                    // readNBytes fills the buffer unless the stream has ended.
                    break;
                }
            }
            exchange.write(END_OF_STREAM);
        } catch (IOException e) {
            if (exchange.timedOut()) {
                return VirusScanVerdict.unavailable(VirusScanVerdict.REASON_TIMED_OUT);
            }
            // clamd stops reading and answers at once when a stream passes its size limit: read
            // what it said rather than calling every early close an I/O error.
            String early = exchange.readReplyQuietly();
            return early == null
                    ? VirusScanVerdict.unavailable(VirusScanVerdict.REASON_IO_ERROR)
                    : parseEarly(early);
        }
        try {
            String reply = exchange.readReply();
            return reply == null ? VirusScanVerdict.unavailable(VirusScanVerdict.REASON_IO_ERROR) : parse(reply);
        } catch (IOException e) {
            return VirusScanVerdict.unavailable(exchange.timedOut()
                    ? VirusScanVerdict.REASON_TIMED_OUT
                    : VirusScanVerdict.REASON_IO_ERROR);
        }
    }

    /**
     * Reads one clamd answer to {@code INSTREAM}. Package-private for the tests of each answer.
     *
     * @param reply the answer, with or without its closing NUL
     * @return clean only for exactly {@code stream: OK}
     */
    static VirusScanVerdict parse(String reply) {
        String answer = stripEnd(reply);
        if ("stream: OK".equals(answer)) {
            return VirusScanVerdict.clean();
        }
        if (answer.startsWith("stream: ") && answer.endsWith(" FOUND")) {
            int start = "stream: ".length();
            int end = answer.length() - " FOUND".length();
            // "stream: FOUND" (no name) shares its space between the two: a finding without a name.
            return VirusScanVerdict.found(end > start ? answer.substring(start, end).strip() : "");
        }
        if (answer.endsWith(" ERROR")) {
            return VirusScanVerdict.unavailable(answer.contains("size limit")
                    ? VirusScanVerdict.REASON_SIZE_LIMIT
                    : VirusScanVerdict.REASON_SCANNER_ERROR);
        }
        return VirusScanVerdict.unavailable(VirusScanVerdict.REASON_UNEXPECTED_REPLY);
    }

    /**
     * Reads an answer clamd gave before the whole stream and its zero-length terminator were sent.
     * clamd scans nothing it has not been sent, so such an answer can never make the file clean: a
     * finding still rejects it and an error (the size limit) is still unavailable, but an early
     * {@code stream: OK}, or anything else, is an answer that cannot be relied on. Package-private for
     * the tests.
     *
     * @param reply the answer, with or without its closing NUL
     * @return never clean
     */
    static VirusScanVerdict parseEarly(String reply) {
        VirusScanVerdict verdict = parse(reply);
        return verdict.isClean() ? VirusScanVerdict.unavailable(VirusScanVerdict.REASON_UNEXPECTED_REPLY) : verdict;
    }

    private static String stripEnd(String reply) {
        int end = reply.length();
        while (end > 0 && (reply.charAt(end - 1) == '\0' || Character.isWhitespace(reply.charAt(end - 1)))) {
            end--;
        }
        return reply.substring(0, end);
    }

    /**
     * clamd's {@code VERSION} answer, such as {@code ClamAV 1.0.7/27490/Mon Dec 14 08:20:00 2026}:
     * the engine, the signature database version and its date. Printable ASCII only, at most 128
     * characters; empty if clamd does not answer in time.
     */
    @Override
    public Optional<String> signatureVersion() {
        try (Exchange exchange = new Exchange(address, timeout)) {
            exchange.connect();
            exchange.write(VERSION);
            String reply = exchange.readReply();
            if (reply == null) {
                return Optional.empty();
            }
            StringBuilder safe = new StringBuilder();
            for (char c : stripEnd(reply).toCharArray()) {
                if (c >= 0x20 && c < 0x7f && safe.length() < MAX_VERSION_CHARS) {
                    safe.append(c);
                }
            }
            return safe.isEmpty() ? Optional.empty() : Optional.of(safe.toString());
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    /** One connection to clamd, closed by its deadline if it is still open then. */
    private static final class Exchange implements AutoCloseable {
        private final SocketChannel channel;
        private final SocketAddress address;
        private final AtomicBoolean timedOut = new AtomicBoolean();
        private final ScheduledFuture<?> deadline;

        Exchange(SocketAddress address, Duration timeout) throws IOException {
            this.address = address;
            this.channel = address instanceof UnixDomainSocketAddress
                    ? SocketChannel.open(StandardProtocolFamily.UNIX)
                    : SocketChannel.open();
            this.deadline = DEADLINES.schedule(() -> {
                timedOut.set(true);
                closeQuietly();
            }, timeout.toMillis(), TimeUnit.MILLISECONDS);
        }

        void connect() throws IOException {
            channel.connect(address);
        }

        boolean timedOut() {
            return timedOut.get();
        }

        void write(byte[] bytes) throws IOException {
            ByteBuffer buffer = ByteBuffer.wrap(bytes);
            while (buffer.hasRemaining()) {
                channel.write(buffer);
            }
        }

        void writeChunk(byte[] bytes, int length) throws IOException {
            ByteBuffer header = ByteBuffer.allocate(4).putInt(0, length);
            while (header.hasRemaining()) {
                channel.write(header);
            }
            ByteBuffer body = ByteBuffer.wrap(bytes, 0, length);
            while (body.hasRemaining()) {
                channel.write(body);
            }
        }

        /** One answer, up to its NUL or the end of the connection; null if nothing came. */
        String readReply() throws IOException {
            ByteArrayOutputStream reply = new ByteArrayOutputStream();
            ByteBuffer one = ByteBuffer.allocate(256);
            while (reply.size() <= MAX_REPLY_BYTES) {
                one.clear();
                int read = channel.read(one);
                if (read < 0) {
                    break;
                }
                for (int i = 0; i < read; i++) {
                    byte b = one.get(i);
                    if (b == 0) {
                        return reply.toString(StandardCharsets.ISO_8859_1);
                    }
                    reply.write(b);
                }
            }
            return reply.size() == 0 ? null : reply.toString(StandardCharsets.ISO_8859_1);
        }

        String readReplyQuietly() {
            try {
                return readReply();
            } catch (IOException e) {
                return null;
            }
        }

        private void closeQuietly() {
            try {
                channel.close();
            } catch (IOException ignored) {
                // Closing is the end of the exchange either way.
            }
        }

        @Override
        public void close() {
            deadline.cancel(false);
            closeQuietly();
        }
    }
}
