/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.demographic.cdsimport.service;

import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsTemporalDto;

/** Visible source precision for a prevention. The same text is verified on CDS re-export. */
public final class CdsPreventionDateNote {
    private CdsPreventionDateNote() {}

    /**
     * Appends a notice for a year or year-month date unless the text already contains
     * the complete notice. Other date precisions leave the text unchanged.
     *
     * @param text String containing the original comments or chart text, possibly null or empty
     * @param date CdsTemporalDto with the source precision and original date, never null
     * @return String with the notice on a new line, the notice alone for null or empty text,
     *         or the original text when no notice is needed
     */
    public static String append(String text, CdsTemporalDto date) {
        String note =
                switch (date.precision()) {
                    case YEAR -> "Imported date was year-only: " + date.original()
                            + ". January 1 is a placeholder; the exact date is unknown.";
                    case MONTH -> "Imported date was year and month only: " + date.original()
                            + ". The first day of the month is a placeholder; the exact date is unknown.";
                    default -> null;
                };
        if (note == null) return text;
        if (text == null || text.isEmpty()) return note;
        return text.contains(note) ? text : text + "\n" + note;
    }
}
