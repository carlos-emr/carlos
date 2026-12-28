/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv;

import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** A bounded request can be read once by XML preflight and again by the SOAP handler. */
final class SoapRequestBody implements AutoCloseable {
    static final int MEMORY_LIMIT = 1024 * 1024;
    private final byte[] bytes;
    private final FileChannel spill;

    private SoapRequestBody(byte[] bytes, FileChannel spill) {
        this.bytes = bytes;
        this.spill = spill;
    }

    static SoapRequestBody capture(InputStream bounded, Path privateDirectory) throws IOException {
        byte[] prefix = bounded.readNBytes(MEMORY_LIMIT + 1);
        if (prefix.length <= MEMORY_LIMIT) return new SoapRequestBody(prefix, null);
        Path file = Files.createTempFile(privateDirectory, "request-", ".tmp");
        try {
            // DELETE_ON_CLOSE unlinks immediately on Unix. The owner always closes the
            // channel, including when preflight, validation or endpoint invocation fails.
            FileChannel channel = FileChannel.open(file, StandardOpenOption.READ, StandardOpenOption.WRITE,
                    StandardOpenOption.DELETE_ON_CLOSE);
            try {
                // Keep the channel open for both readers. Closing a stream adapter would unlink it.
                writeFully(channel, ByteBuffer.wrap(prefix));
                byte[] buffer = new byte[16384];
                for (int count; (count = bounded.read(buffer)) != -1;) {
                    writeFully(channel, ByteBuffer.wrap(buffer, 0, count));
                }
                return new SoapRequestBody(null, channel);
            } catch (Throwable failure) {
                channel.close();
                throw failure;
            }
        } catch (Throwable failure) {
            Files.deleteIfExists(file);
            throw failure;
        }
    }

    private static void writeFully(FileChannel target, ByteBuffer bytes) throws IOException {
        while (bytes.hasRemaining()) target.write(bytes);
    }

    InputStream open() throws IOException {
        if (spill == null) return new ByteArrayInputStream(bytes);
        spill.position(0);
        return new FilterInputStream(Channels.newInputStream(spill)) {
            @Override public void close() {
                // The two readers borrow the same channel. SoapRequestBody owns it.
            }
        };
    }

    @Override public void close() throws IOException {
        if (spill != null) spill.close();
    }
}
