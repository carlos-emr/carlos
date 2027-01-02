/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** Fields shared by the upload page and the page that takes in the remittance. */
public final class TeleplanRemittanceFields {
    private TeleplanRemittanceFields() {
    }

    /**
     * §3.2.4 allows several S21 summaries for one payment and payee when the total overflows.
     * Count occurrences within one input file so a replay skips each previously stored summary.
     */
    public static final class Summaries {
        private final Map<String, List<Integer>> previous = new HashMap<>();
        private final Map<String, Integer> occurrences = new HashMap<>();

        /**
         * Return the corresponding stored ID, or null for a fresh group. Snapshot each
         * group before its first insert so this transaction's own headers never look
         * like a partial replay. Payment and payee have fixed widths of eight and five.
         */
        public Integer nextHeader(String payment, String payee, Supplier<List<Integer>> lookup) {
            String key = payment + payee;
            List<Integer> ids = previous.computeIfAbsent(key, ignored -> lookup.get());
            if (ids.isEmpty()) return null;

            int index = occurrences.merge(key, 1, Integer::sum) - 1;
            // Earlier versions could attach every split's adjustments to the first
            // header. A missing header on replay does not prove its details are new.
            if (index >= ids.size()) throw new IncompleteSplitException();
            return ids.get(index);
        }
    }

    /** An existing remittance has fewer S21 records than this payment group. */
    public static final class IncompleteSplitException extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    /**
     * Returns the trailing filler from a Teleplan 4.8 remittance (§§3.7–3.13).
     *
     * @param line a single remittance record without CR/LF
     * @return the reserved columns, including the final blank when supplied
     */
    public static String filler(String line) {
        return switch (line.substring(0, 3)) {
            case "S01" -> filler(line, 137, 166);
            case "S00", "S02", "S03" -> filler(line, 237, 268);
            case "S04" -> filler(line, 79, 166);
            case "S21" -> filler(line, 105, 166);
            case "S22" -> filler(line, 83, 166);
            case "S23", "S24" -> filler(line, 134, 166);
            case "S25" -> filler(line, 120, 166);
            default -> throw new IllegalArgumentException("Unknown Teleplan remittance record");
        };
    }

    private static String filler(String line, int start, int width) {
        // Keep accepting legacy records missing only the final filler space.
        int end = line.length() == width - 1 ? width - 1 : width;
        return line.substring(start, end);
    }
}
