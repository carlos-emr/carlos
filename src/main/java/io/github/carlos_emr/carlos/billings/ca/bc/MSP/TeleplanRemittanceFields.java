/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

/** Fields shared by the upload page and the remittance action. */
public final class TeleplanRemittanceFields {
    private TeleplanRemittanceFields() {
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
