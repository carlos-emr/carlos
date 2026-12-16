/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import io.github.carlos_emr.carlos.integration.patientportal.scan.VirusScanVerdict;
import io.github.carlos_emr.carlos.integration.patientportal.scan.VirusScanner;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * The virus scan of a message a patient sent through myCarlos (issue #282; the contract's "Virus
 * scanning", Q5 as amended 15 Dec 2026): required, and failing closed.
 *
 * <p>A message is {@link State#PENDING_SCAN} once it is opened and checked; one scan of all its files
 * makes it {@link State#CLEAN} (every file passed), {@link State#REJECTED} (a finding in any file) or
 * {@link State#SCANNER_UNAVAILABLE} (the scanner did not answer for some file, or none is configured).
 * An unavailable message goes back to pending when the scanner answers again; clean and rejected are
 * final. Nothing but {@code CLEAN} lets a message out of quarantine, and nothing here can make a
 * message clean without a clean verdict for every one of its files.
 *
 * @since 2026-12-15
 */
final class PortalMyCarlosSendScan {
    /** The scan states, with their wire names. */
    enum State {
        PENDING_SCAN("pending_scan", false),
        SCANNER_UNAVAILABLE("scanner_unavailable", false),
        CLEAN("clean", true),
        REJECTED("rejected", true);

        private final String wire;
        private final boolean finalState;

        State(String wire, boolean finalState) {
            this.wire = wire;
            this.finalState = finalState;
        }

        String wire() {
            return wire;
        }

        boolean isFinal() {
            return finalState;
        }
    }

    /** The only moves between states. */
    static final Map<State, Set<State>> TRANSITIONS = Map.of(
            State.PENDING_SCAN, Set.of(State.CLEAN, State.REJECTED, State.SCANNER_UNAVAILABLE),
            State.SCANNER_UNAVAILABLE, Set.of(State.PENDING_SCAN),
            State.CLEAN, Set.of(),
            State.REJECTED, Set.of());

    /** Opens one quarantined file for the scanner. */
    @FunctionalInterface
    interface FileSource {
        InputStream open(String token) throws IOException;
    }

    /**
     * What one scan of a message found.
     *
     * @param state {@code CLEAN}, {@code REJECTED} or {@code SCANNER_UNAVAILABLE}
     * @param finding the scanner's (sanitised) signature name when rejected, for the audit row only
     * @param unavailableReason why the scanner did not answer, when unavailable
     */
    record Outcome(State state, String finding, String unavailableReason) {}

    private PortalMyCarlosSendScan() {}

    /** Whether {@code from} may become {@code to}. */
    static boolean canMove(State from, State to) {
        return TRANSITIONS.get(Objects.requireNonNull(from, "from")).contains(Objects.requireNonNull(to, "to"));
    }

    /**
     * Scans every file of one pending message. A finding in any file rejects the message at once (the
     * rest need not be read); otherwise one file the scanner could not answer for leaves the whole
     * message unavailable. Only a clean verdict for every file, and at least one file, makes it clean.
     *
     * @param tokens the quarantine tokens of the message's files, in order
     */
    static Outcome scan(List<String> tokens, VirusScanner scanner, FileSource files) {
        Objects.requireNonNull(scanner, "scanner");
        if (tokens == null || tokens.isEmpty()) {
            throw new IllegalArgumentException("a scan has files to scan");
        }
        String unavailable = null;
        for (String token : tokens) {
            VirusScanVerdict verdict;
            try (InputStream in = files.open(token)) {
                verdict = scanner.scan(in);
            } catch (IOException e) {
                verdict = VirusScanVerdict.unavailable(VirusScanVerdict.REASON_SOURCE_UNREADABLE);
            }
            if (verdict == null) {
                verdict = VirusScanVerdict.unavailable(VirusScanVerdict.REASON_UNEXPECTED_REPLY);
            }
            switch (verdict.outcome()) {
                case FOUND -> {
                    return new Outcome(State.REJECTED, verdict.detail(), null);
                }
                case UNAVAILABLE -> {
                    if (unavailable == null) {
                        unavailable = verdict.detail();
                    }
                }
                case CLEAN -> {
                    // This file is clean; the send is clean only if every other file scans clean too.
                }
                default -> unavailable = VirusScanVerdict.REASON_UNEXPECTED_REPLY;
            }
        }
        return unavailable == null
                ? new Outcome(State.CLEAN, null, null)
                : new Outcome(State.SCANNER_UNAVAILABLE, null, unavailable);
    }

    /**
     * The refusal owed to a message whose {@code expires_at} has passed before it was scanned clean:
     * {@code scan_unavailable} for one still waiting for the scanner, nothing for one already final.
     *
     * @param nowSeconds Unix seconds
     */
    static Optional<String> refusalAtExpiry(State state, long expiresAt, long nowSeconds) {
        if (state.isFinal() || nowSeconds < expiresAt) {
            return Optional.empty();
        }
        return Optional.of("scan_unavailable");
    }
}
