/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** A bounded request can be read once by XML preflight and again by Metro. */
final class SoapRequestBody implements AutoCloseable {
    static final int MEMORY_LIMIT = 1024 * 1024;
    private final byte[] bytes;
    private final FileChannel spill;

    private SoapRequestBody(byte[] bytes, FileChannel spill) {
        this.bytes = bytes;
        this.spill = spill;
    }

    // Channels.newOutputStream has no independent resources. Closing the adapter here would
    // close the channel before preflight. Capture failures and SoapRequestBody.close own it.
    @SuppressWarnings("java:S2095")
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
                var output = Channels.newOutputStream(channel);
                output.write(prefix);
                bounded.transferTo(output);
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
