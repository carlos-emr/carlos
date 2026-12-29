/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.email.helpers;

import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.apache.commons.net.DefaultSocketFactory;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Commons Net layers JSSE over this socket for both STARTTLS and SMTPS. A blocked TLS writer
 * can hold the lock needed by SSLSocket.close(), so the deadline must close TCP directly.
 */
final class SmtpSocketFactory extends DefaultSocketFactory {
    private final int timeout;

    SmtpSocketFactory(int timeout) {
        this.timeout = timeout;
    }

    @Override
    public Socket createSocket() {
        return new DeadlineSocket(timeout);
    }

    private static final class DeadlineSocket extends Socket {
        private final ScheduledThreadPoolExecutor timer = new ScheduledThreadPoolExecutor(1,
                Thread.ofVirtual().name("CARLOS SMTP write deadline").factory());
        private final int timeout;

        @SuppressFBWarnings(value = "UNENCRYPTED_SOCKET",
                justification = "Commons Net layers verified TLS over this TCP socket before AUTH. "
                        + "The write watchdog must close TCP independently of the JSSE write lock.")
        DeadlineSocket(int timeout) {
            this.timeout = timeout;
            timer.setRemoveOnCancelPolicy(true);
        }

        @Override
        public OutputStream getOutputStream() throws IOException {
            return new FilterOutputStream(super.getOutputStream()) {
                @Override
                public void write(int value) throws IOException {
                    write(new byte[]{(byte) value}, 0, 1);
                }

                @Override
                public void write(byte[] bytes, int offset, int length) throws IOException {
                    // Bound each TCP write, not the total time to stream a large attachment.
                    AtomicBoolean pending = new AtomicBoolean(true);
                    var deadline = timer.schedule(() -> {
                        if (pending.compareAndSet(true, false)) {
                            try {
                                DeadlineSocket.this.close();
                            } catch (IOException ignored) {
                                // The sender also disconnects in its failure path.
                            }
                        }
                    }, timeout, TimeUnit.MILLISECONDS);
                    try {
                        out.write(bytes, offset, length);
                        if (!pending.compareAndSet(true, false)) {
                            throw new SocketTimeoutException("SMTP write deadline expired");
                        }
                    } finally {
                        pending.set(false);
                        deadline.cancel(false);
                    }
                }
            };
        }

        @Override
        public void close() throws IOException {
            try {
                super.close();
            } finally {
                timer.shutdownNow();
            }
        }
    }
}
