/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.parsers;

import java.util.function.UnaryOperator;

import org.apache.commons.lang3.StringUtils;

import ca.uhn.hl7v2.HL7Exception;
import ca.uhn.hl7v2.model.Segment;
import ca.uhn.hl7v2.util.Terser;

/**
 * Reads OBX-5 for {@link MessageHandler#getOBXResult(int, int)}.
 *
 * <p>HL7 v2 lets OBX-5 repeat, and in a text value every repetition is a further line to be
 * displayed. Nothing on a report shows that a line is missing, so a text value is returned with
 * all its lines, joined by the {@code <br />} marker the lab views and the PDF turn into line
 * breaks. Repetitions of any other type are separate answers, not lines: joining two numbers
 * would put a third one on the chart, and embedded documents are decoded from this value. For
 * those the first repetition is returned.</p>
 *
 * @since 2026-12-24
 */
final class TextObservationValue {

    private static final int VALUE_TYPE = 2;
    private static final int VALUE = 5;
    private static final String LINE_BREAK = "<br />";

    /** The part of one repetition that a parser shows, before its own clean-up; may be {@code null}. */
    @FunctionalInterface
    interface RepetitionReader {
        String read(int repetition) throws HL7Exception;
    }

    private TextObservationValue() {
    }

    /**
     * @param obx the OBX segment
     * @param cleaned the parser's own clean-up of one value (trimming, {@code \.br\} escapes);
     *                must accept {@code null}
     * @return component 1 of OBX-5, with every line when the value is text; never {@code null}
     *         as long as {@code cleaned} does not return it
     */
    static String read(Segment obx, UnaryOperator<String> cleaned) throws HL7Exception {
        return read(obx, repetition -> Terser.get(obx, VALUE, repetition, 1, 1), cleaned);
    }

    /** As {@link #read(Segment, UnaryOperator)}, for a parser that reads more than component 1. */
    static String read(Segment obx, RepetitionReader reader, UnaryOperator<String> cleaned) throws HL7Exception {
        String first = cleaned.apply(reader.read(0));
        // Counted after the read above, and never read beyond: HAPI adds a repetition that is asked for.
        int repetitions = isText(obx) ? obx.getField(VALUE).length : 1;
        if (repetitions < 2) {
            return first;
        }
        StringBuilder lines = new StringBuilder(first.strip());
        int blankLines = 0;
        for (int repetition = 1; repetition < repetitions; repetition++) {
            String line = cleaned.apply(reader.read(repetition)).strip();
            if (line.isEmpty()) {
                blankLines++;
                continue;
            }
            // An empty repetition between two lines is a blank line of the report.
            if (!lines.isEmpty()) {
                lines.repeat(LINE_BREAK, blankLines + 1);
            }
            blankLines = 0;
            lines.append(line);
        }
        return lines.toString();
    }

    private static boolean isText(Segment obx) throws HL7Exception {
        return switch (StringUtils.trimToEmpty(Terser.get(obx, VALUE_TYPE, 0, 1, 1))) {
            case "TX", "FT", "ST" -> true;
            default -> false;
        };
    }
}
