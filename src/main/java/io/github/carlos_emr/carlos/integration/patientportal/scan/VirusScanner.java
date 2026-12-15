/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal.scan;

import java.io.InputStream;
import java.util.Optional;

/**
 * A virus scanner for the files patients send through myCarlos (issue #282; the contract's "Virus
 * scanning", Q5 as amended by Ben on 15 Dec 2026: required, pluggable, ClamAV first).
 *
 * <p>Implementations fail closed: {@link #scan} answers {@link VirusScanVerdict#clean()} only when
 * the scanner read the whole file and found nothing. Every failure (no scanner, unreachable, slow,
 * an error, an answer not understood) is {@link VirusScanVerdict.Outcome#UNAVAILABLE}, never clean,
 * and is reported as a verdict rather than thrown, so a caller cannot release a file by not
 * catching an exception. With no scanner configured the adapter still collects, and every file
 * waits in quarantine ({@link UnconfiguredVirusScanner}).
 *
 * @see ClamdScanClient
 * @since 2026-12-15
 */
public interface VirusScanner {
    /**
     * Scans one file. The stream is read to its end or until the scan gives up; the caller closes
     * it.
     *
     * @param content the file's plain bytes, read from quarantine
     * @return the verdict; never null
     */
    VirusScanVerdict scan(InputStream content);

    /**
     * The scanner's own description of the signatures it is using, for the administrator screen
     * (decision 5: old signatures still answer "clean", so the date is shown). Empty when the
     * scanner cannot say, or none is configured.
     */
    default Optional<String> signatureVersion() {
        return Optional.empty();
    }

    /** Whether a real scanner is configured; false only for {@link UnconfiguredVirusScanner}. */
    default boolean isConfigured() {
        return true;
    }
}
