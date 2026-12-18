/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal.scan;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * What a virus scanner said about one file (myCarlos send, issue #282; the contract's "Virus
 * scanning").
 *
 * <p>Only {@link Outcome#CLEAN} lets a file out of quarantine. {@link Outcome#FOUND} refuses the
 * whole message ({@code scan_rejected}); {@link Outcome#UNAVAILABLE} keeps it in quarantine as
 * {@code scanner_unavailable} until a scanner answers. Anything a scanner says that is not a clear
 * "clean" or a clear finding is {@code UNAVAILABLE}: the scan fails closed.
 *
 * <p>{@link #detail()} is safe to log and audit: for a finding it is the scanner's signature name,
 * reduced to {@code [A-Za-z0-9._:-]}, at most 128 characters; for an unavailable scanner it is one of
 * the {@code REASON_*} codes. It never carries a file name or file content.
 *
 * @since 2026-12-15
 */
public record VirusScanVerdict(Outcome outcome, String detail) {
    /** The three answers a scan can give. */
    public enum Outcome {
        /** The scanner read every byte and found nothing. */
        CLEAN,
        /** The scanner reported a finding; {@link #detail()} is its signature name. */
        FOUND,
        /** No answer that can be relied on; {@link #detail()} is a {@code REASON_*} code. */
        UNAVAILABLE
    }

    /** No scanner is configured: files wait in quarantine (Ben, 15 Dec 2026). */
    public static final String REASON_NOT_CONFIGURED = "not_configured";
    /** The scanner could not be reached. */
    public static final String REASON_CONNECT_FAILED = "connect_failed";
    /** The scanner did not finish within the time allowed. */
    public static final String REASON_TIMED_OUT = "timed_out";
    /** The connection failed during the scan. */
    public static final String REASON_IO_ERROR = "io_error";
    /**
     * The file was larger than the scanner accepts (clamd's {@code StreamMaxLength}). clamd's default is
     * 100 MiB (25 MiB on older packages), below the largest file myCarlos may send: such a file gets this
     * answer at every try, waits as {@code scanner_unavailable} and is refused {@code scan_unavailable} when
     * its time runs out. That fails closed; an operator who wants large files raises
     * {@code StreamMaxLength} in clamd's own configuration.
     */
    public static final String REASON_SIZE_LIMIT = "size_limit";
    /** The scanner answered with an error of its own. */
    public static final String REASON_SCANNER_ERROR = "scanner_error";
    /** The scanner's answer was not one this client understands. */
    public static final String REASON_UNEXPECTED_REPLY = "unexpected_reply";
    /** The file could not be read from quarantine to be scanned. */
    public static final String REASON_SOURCE_UNREADABLE = "source_unreadable";

    /** Used when a scanner reports a finding whose name has no safe characters. */
    public static final String UNNAMED_FINDING = "unnamed_finding";

    private static final Pattern UNSAFE = Pattern.compile("[^A-Za-z0-9._:-]");
    private static final int MAX_SIGNATURE_CHARS = 128;

    /**
     * @throws NullPointerException if either part is null
     */
    public VirusScanVerdict {
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(detail, "detail");
    }

    /** The file is clean. */
    public static VirusScanVerdict clean() {
        return new VirusScanVerdict(Outcome.CLEAN, "");
    }

    /**
     * A finding, under the scanner's signature name, kept only to its safe characters.
     *
     * @param signature the name the scanner gave; may be null or empty
     */
    public static VirusScanVerdict found(String signature) {
        String safe = signature == null ? "" : UNSAFE.matcher(signature).replaceAll("");
        if (safe.length() > MAX_SIGNATURE_CHARS) {
            safe = safe.substring(0, MAX_SIGNATURE_CHARS);
        }
        return new VirusScanVerdict(Outcome.FOUND, safe.isEmpty() ? UNNAMED_FINDING : safe);
    }

    /**
     * The scan gave no answer that can be relied on.
     *
     * @param reason one of the {@code REASON_*} codes
     */
    public static VirusScanVerdict unavailable(String reason) {
        return new VirusScanVerdict(Outcome.UNAVAILABLE, Objects.requireNonNull(reason, "reason"));
    }

    /** Whether the file may leave quarantine. */
    public boolean isClean() {
        return outcome == Outcome.CLEAN;
    }
}
