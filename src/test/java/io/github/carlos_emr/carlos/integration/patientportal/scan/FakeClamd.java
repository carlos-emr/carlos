/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal.scan;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A stand-in for ClamAV's daemon that speaks its {@code INSTREAM} and {@code VERSION} commands over
 * a Unix socket or a loopback port (no ClamAV in the devcontainer or CI). It answers by its
 * {@link Mode}, and records each stream it received and the chunk sizes, so tests check the framing
 * as well as the verdict.
 *
 * <p>No real malware test string is used: a stream containing {@link #FAKE_MARKER} is a finding
 * named {@link #FAKE_SIGNATURE}, the way the EICAR string is for a real clamd.
 */
final class FakeClamd implements AutoCloseable {
    /** A stream holding these bytes is reported as a finding. */
    static final byte[] FAKE_MARKER = "FAKE-CLAMD-TEST-FINDING".getBytes(StandardCharsets.US_ASCII);
    static final String FAKE_SIGNATURE = "FAKE.Test.Marker-1";
    static final String FAKE_VERSION = "ClamAV 1.0.7/27490/Mon Dec 14 08:20:00 2026";

    /** How the fake answers. */
    enum Mode {
        /** Reads the whole stream, then OK, or FOUND for the marker. */
        ANSWER,
        /** Accepts, then closes without reading or answering. */
        CLOSE_AT_ONCE,
        /** Accepts and reads, and never answers. */
        HANG,
        /** Reads {@link #sizeLimitBytes} of the stream, answers the size-limit error and closes. */
        SIZE_LIMIT,
        /** Reads the whole stream, then answers {@link #rawReply} verbatim. */
        RAW,
        /**
         * Reads {@link #sizeLimitBytes} of the stream, answers {@link #rawReply} verbatim and closes, before the
         * zero-length terminator; a shorter stream is read whole and answered as in {@link #ANSWER}.
         */
        EARLY_REPLY
    }

    private final ServerSocketChannel server;
    private final SocketAddress address;
    private final Thread acceptor;
    private final List<byte[]> streams = Collections.synchronizedList(new ArrayList<>());
    private final List<List<Integer>> chunkSizes = Collections.synchronizedList(new ArrayList<>());
    private volatile Mode mode = Mode.ANSWER;
    private volatile String rawReply = "";
    private volatile int sizeLimitBytes = 1024;
    private volatile boolean framingBroken;

    private FakeClamd(ServerSocketChannel server, SocketAddress address) {
        this.server = server;
        this.address = address;
        this.acceptor = new Thread(this::serve, "fake-clamd");
        this.acceptor.setDaemon(true);
        this.acceptor.start();
    }

    /** A fake on a Unix socket at {@code socket} (keep the path short: about 100 bytes at most). */
    static FakeClamd onUnixSocket(Path socket) throws IOException {
        ServerSocketChannel server = ServerSocketChannel.open(StandardProtocolFamily.UNIX);
        UnixDomainSocketAddress address = UnixDomainSocketAddress.of(socket);
        server.bind(address);
        return new FakeClamd(server, address);
    }

    /** A fake on a free loopback port. */
    static FakeClamd onLoopbackPort() throws IOException {
        ServerSocketChannel server = ServerSocketChannel.open();
        server.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0));
        return new FakeClamd(server, server.getLocalAddress());
    }

    SocketAddress address() {
        return address;
    }

    FakeClamd mode(Mode mode) {
        this.mode = mode;
        return this;
    }

    FakeClamd rawReply(String reply) {
        this.rawReply = reply;
        this.mode = Mode.RAW;
        return this;
    }

    FakeClamd sizeLimitBytes(int bytes) {
        this.sizeLimitBytes = bytes;
        this.mode = Mode.SIZE_LIMIT;
        return this;
    }

    FakeClamd earlyReply(int afterBytes, String reply) {
        this.sizeLimitBytes = afterBytes;
        this.rawReply = reply;
        this.mode = Mode.EARLY_REPLY;
        return this;
    }

    /** Every complete stream received, in order. */
    List<byte[]> streams() {
        return List.copyOf(streams);
    }

    /** The chunk sizes of each complete stream, in order. */
    List<List<Integer>> chunkSizes() {
        return List.copyOf(chunkSizes);
    }

    /** Whether any connection sent something that is not a well-formed command. */
    boolean framingBroken() {
        return framingBroken;
    }

    private void serve() {
        while (server.isOpen()) {
            try (SocketChannel client = server.accept()) {
                handle(client);
            } catch (IOException e) {
                // The client went away, or the fake is closing.
            }
        }
    }

    private void handle(SocketChannel client) throws IOException {
        if (mode == Mode.CLOSE_AT_ONCE) {
            return;
        }
        String command = readCommand(client);
        if ("zVERSION".equals(command)) {
            reply(client, FAKE_VERSION);
            return;
        }
        if (!"zINSTREAM".equals(command)) {
            framingBroken = true;
            return;
        }
        ByteArrayOutputStream stream = new ByteArrayOutputStream();
        List<Integer> sizes = new ArrayList<>();
        while (true) {
            ByteBuffer header = readExactly(client, 4);
            if (header == null) {
                framingBroken = true;
                return;
            }
            int length = header.getInt(0);
            if (length == 0) {
                break;
            }
            if (length < 0) {
                framingBroken = true;
                return;
            }
            sizes.add(length);
            if ((mode == Mode.SIZE_LIMIT || mode == Mode.EARLY_REPLY) && stream.size() + length > sizeLimitBytes) {
                reply(client, mode == Mode.SIZE_LIMIT ? "INSTREAM size limit exceeded. ERROR" : rawReply);
                return;
            }
            ByteBuffer body = readExactly(client, length);
            if (body == null) {
                framingBroken = true;
                return;
            }
            stream.write(body.array(), 0, length);
        }
        byte[] received = stream.toByteArray();
        streams.add(received);
        chunkSizes.add(List.copyOf(sizes));
        switch (mode) {
            case HANG -> hang();
            case RAW -> reply(client, rawReply);
            default -> reply(client, contains(received, FAKE_MARKER)
                    ? "stream: " + FAKE_SIGNATURE + " FOUND"
                    : "stream: OK");
        }
    }

    private void hang() {
        try {
            Thread.sleep(60_000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static String readCommand(SocketChannel client) throws IOException {
        ByteArrayOutputStream command = new ByteArrayOutputStream();
        ByteBuffer one = ByteBuffer.allocate(1);
        while (command.size() < 64) {
            one.clear();
            if (client.read(one) < 0) {
                break;
            }
            if (one.get(0) == 0) {
                return command.toString(StandardCharsets.US_ASCII);
            }
            command.write(one.get(0));
        }
        return "";
    }

    private static ByteBuffer readExactly(SocketChannel client, int length) throws IOException {
        ByteBuffer buffer = ByteBuffer.allocate(length);
        while (buffer.hasRemaining()) {
            if (client.read(buffer) < 0) {
                return null;
            }
        }
        return buffer;
    }

    private static void reply(SocketChannel client, String text) throws IOException {
        ByteBuffer out = ByteBuffer.wrap((text + "\0").getBytes(StandardCharsets.ISO_8859_1));
        while (out.hasRemaining()) {
            client.write(out);
        }
    }

    private static boolean contains(byte[] haystack, byte[] needle) {
        outer:
        for (int i = 0; i + needle.length <= haystack.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }

    @Override
    public void close() throws IOException {
        server.close();
        acceptor.interrupt();
    }
}
