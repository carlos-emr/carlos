/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.bc.Teleplan;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * Reads the codes from MSP's explanatory code report, which Teleplan sends as printed text: a rule of dashes under the
 * column titles, then each two-character code with its text, one blank line after each. Teleplan's own trailer ends
 * the file.
 *
 * <p>The specification does not give the layout. The width comes from the list CARLOS ships
 * ({@code mspEditCodes.properties}), whose longer texts are cut after every {@value #TEXT_COLUMNS} columns, also
 * inside a word. A blank at the cut is therefore either the last column of a line, which the report need not print, or
 * the first column of the next line's text.</p>
 */
public final class TeleplanExplanatoryCodeParser {

    private static final int TEXT_COLUMNS = 40;
    private static final int CODE_LENGTH = 2;
    private static final String TRAILER = "#TID=";

    private final SortedMap<String, String> codes = new TreeMap<>();
    private final StringBuilder text = new StringBuilder();
    private String code;
    private int textColumn;
    private int columnsOnLastLine;

    private TeleplanExplanatoryCodeParser() {
    }

    /** Answers the text of each code in the report, or nothing when the file holds none. */
    public static SortedMap<String, String> parse(BufferedReader report) throws IOException {
        TeleplanExplanatoryCodeParser parser = new TeleplanExplanatoryCodeParser();
        boolean listStarted = false;
        String line;
        while ((line = report.readLine()) != null) {
            int trailer = line.indexOf(TRAILER);
            String printed = trailer < 0 ? line : line.substring(0, trailer);
            if (printed.trim().startsWith("--")) {
                listStarted = true;
                parser.endCode();
            } else if (listStarted) {
                parser.read(printed);
            }
        }
        parser.endCode();
        return parser.codes;
    }

    private void read(String line) {
        String printed = line.trim();
        if (printed.isEmpty()) {
            endCode();
        } else if (code != null) {
            continueText(line, printed);
        } else if (printed.length() > CODE_LENGTH) {
            code = printed.substring(0, CODE_LENGTH);
            text.append(printed.substring(CODE_LENGTH).stripLeading());
            columnsOnLastLine = text.length();
            textColumn = line.indexOf(printed) + printed.length() - text.length();
        }
    }

    private void continueText(String line, String printed) {
        // The blanks the line before ended in. A line of more than the known columns is taken as it stands.
        text.repeat(' ', Math.max(0, TEXT_COLUMNS - columnsOnLastLine));
        int lineStart = text.length();
        // One column further in than the text above it: the text's own blank.
        if (line.indexOf(printed) == textColumn + 1) {
            text.append(' ');
        }
        text.append(printed);
        columnsOnLastLine = text.length() - lineStart;
    }

    private void endCode() {
        if (code != null) {
            codes.put(code, text.toString());
        }
        code = null;
        text.setLength(0);
    }
}
