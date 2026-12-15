/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal.scan;

import java.io.InputStream;

/**
 * The scanner in place when none is configured. Every file is {@code scanner_unavailable}
 * ({@link VirusScanVerdict#REASON_NOT_CONFIGURED}) and waits in quarantine, as for a scanner that is
 * down; nothing is filed unscanned (Q5 as amended by Ben, 15 Dec 2026). The stream is not read.
 *
 * @since 2026-12-15
 */
public final class UnconfiguredVirusScanner implements VirusScanner {
    /** The one instance. */
    public static final UnconfiguredVirusScanner INSTANCE = new UnconfiguredVirusScanner();

    private UnconfiguredVirusScanner() {}

    @Override
    public VirusScanVerdict scan(InputStream content) {
        return VirusScanVerdict.unavailable(VirusScanVerdict.REASON_NOT_CONFIGURED);
    }

    @Override
    public boolean isConfigured() {
        return false;
    }
}
