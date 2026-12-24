/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.sig;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Reads the tables of directions under {@code src/test/resources/prescript/sig} and writes an answer the way they do.
 *
 * <p>The tables are tab-separated with a heading line, so that a code-hosting page shows them as tables. Their README
 * describes the columns.
 *
 * @since 2026-12-22
 */
final class SigAnswerTable {

    static final Path ROOT = Path.of("src/test/resources/prescript/sig");

    /** The columns of an answer, in the order in which {@link #answer} writes them. */
    static final List<String> ANSWER = List.of("quantity", "reason", "dose", "frequency", "length", "question");

    static final String NONE = "none";

    private SigAnswerTable() {
    }

    /**
     * A line of a table.
     *
     * @param place  String file and line number
     * @param names  List of String the headings
     * @param values List of String the cells, as many as there are headings
     */
    record Row(String place, List<String> names, List<String> values) {

        String get(String name) {
            int column = names.indexOf(name);
            return column < 0 ? "" : values.get(column);
        }

        String directions() {
            return get("directions").replace("\\n", "\n");
        }

        /** A product has several names, one on each line, as {@code RxUtil} passes them. */
        ProductContext product() {
            return new ProductContext(get("form"), get("strength"), "", "", false, get("name").replace("\\n", "\n"));
        }

        /** The expected answer, written as {@link #answer} writes the real one. */
        String answer() {
            return ANSWER.stream().map(this::get).collect(Collectors.joining("\t"));
        }
    }

    static List<Path> files(String folder) throws IOException {
        try (Stream<Path> files = Files.list(ROOT.resolve(folder))) {
            return files.filter(file -> file.toString().endsWith(".tsv")).sorted().toList();
        }
    }

    static List<Row> rows(Path file) throws IOException {
        List<String> lines = Files.readAllLines(file);
        List<String> names = cells(lines.getFirst());
        List<Row> rows = new ArrayList<>();
        for (int n = 1; n < lines.size(); n++) {
            String place = file.getFileName() + ":" + (n + 1);
            List<String> values = cells(lines.get(n));
            if (values.size() != names.size()) {
                throw new IllegalStateException(place + " has " + values.size() + " cells, not " + names.size());
            }
            rows.add(new Row(place, names, values));
        }
        return rows;
    }

    private static List<String> cells(String line) {
        return Arrays.asList(line.split("\t", -1));
    }

    /**
     * Structured answer values for semantic comparison independent of verbatim unread-text spans (D10).
     *
     * @param quantity   String suggested quantity text or {@link #NONE}
     * @param reasonCode String {@link NoQuantityReason} name without trailing unread-text excerpt, or empty
     * @param dose       String formatted dose or dose range, or empty
     * @param frequency  String frequency code, or empty
     * @param length     String formatted duration and unit, or empty
     * @param question   String clarification summary, or empty
     */
    record Answer(String quantity, String reasonCode, String dose, String frequency, String length, String question) {

        static Answer of(ParsedSig sig) {
            String quantity = SigAnswerTable.quantityText(sig);
            String reasonCode = sig.noQuantityReason() == null ? "" : sig.noQuantityReason().name();
            String length = "0".equals(sig.duration()) ? "" : sig.duration() + " " + sig.durationUnit();
            return new Answer(quantity, reasonCode, SigAnswerTable.dose(sig), sig.frequencyCode(), length,
                    SigAnswerTable.question(sig));
        }

        static Answer expected(Row row) {
            return new Answer(row.get("quantity"), SigAnswerTable.reasonCode(row.get("reason")), row.get("dose"),
                    row.get("frequency"), row.get("length"), row.get("question"));
        }

        String summary() {
            return String.join(" | ", quantity, reasonCode, dose, frequency, length, question);
        }
    }

    /** The answer in the columns of {@link #ANSWER}, separated by tabs. */
    static String answer(ParsedSig sig) {
        String quantity = quantityText(sig);
        String length = "0".equals(sig.duration()) ? "" : sig.duration() + " " + sig.durationUnit();
        return String.join("\t", quantity, reason(sig), dose(sig), sig.frequencyCode(), length, question(sig));
    }

    /** The quantity text the parser produced, or {@link #NONE}. */
    static String quantityText(ParsedSig sig) {
        return sig.suggestedQuantity() > 0 ? String.valueOf(sig.suggestedQuantity()) : NONE;
    }

    /** The {@link NoQuantityReason} code without any trailing unread-text excerpt. */
    static String reasonCode(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        int colon = text.indexOf(':');
        return (colon < 0 ? text : text.substring(0, colon)).strip();
    }

    private static String reason(ParsedSig sig) {
        if (sig.noQuantityReason() == null) {
            return "";
        }
        String unread = sig.unreadText().replace("\n", "\\n");
        return sig.noQuantityReason() + (unread.isEmpty() ? "" : ": " + unread);
    }

    private static String dose(ParsedSig sig) {
        if (sig.maxDose().isZero()) {
            return "";
        }
        boolean fixed = sig.minDose().sameValue(sig.maxDose());
        return (fixed ? "" : plain(sig.minDose()) + "-") + plain(sig.maxDose());
    }

    /** {@code 1.5} for 750 mg of a 500 mg tablet; a fraction such as {@code 1/3} only when it has no end as a decimal. */
    static String plain(ExactAmount amount) {
        try {
            BigDecimal value = amount.numerator().divide(amount.denominator()).stripTrailingZeros();
            return value.toPlainString();
        } catch (ArithmeticException endless) {
            return amount.toString();
        }
    }

    /** A question in brackets is shown on the card but does not stop the save. */
    private static String question(ParsedSig sig) {
        return sig.clarifications().stream().map(asked -> asked == sig.saveBlocker() ? asked.name() : "(" + asked + ")")
                .collect(Collectors.joining(", "));
    }

    /**
     * Works out plain arithmetic such as {@code 1*2*7+0.5*4}.
     *
     * @param text String numbers with {@code + * / ( )}
     * @return ExactAmount the result
     */
    static ExactAmount evaluate(String text) {
        Arithmetic arithmetic = new Arithmetic(text.replace(" ", ""));
        ExactAmount result = arithmetic.sum();
        if (arithmetic.at < arithmetic.text.length()) {
            throw new IllegalArgumentException("not arithmetic: " + text);
        }
        return result;
    }

    private static final class Arithmetic {
        private final String text;
        private int at;

        private Arithmetic(String text) {
            this.text = text;
        }

        private ExactAmount sum() {
            ExactAmount total = product();
            while (take('+')) {
                total = total.plus(product());
            }
            return total;
        }

        private ExactAmount product() {
            ExactAmount total = number();
            while (true) {
                if (take('*')) {
                    total = total.times(number());
                } else if (take('/')) {
                    total = total.dividedBy(number());
                } else {
                    return total;
                }
            }
        }

        private ExactAmount number() {
            if (take('(')) {
                ExactAmount inside = sum();
                if (!take(')')) {
                    throw new IllegalArgumentException("a bracket is not closed: " + text);
                }
                return inside;
            }
            int start = at;
            while (at < text.length() && (Character.isDigit(text.charAt(at)) || text.charAt(at) == '.')) {
                at++;
            }
            if (start == at) {
                throw new IllegalArgumentException("not arithmetic: " + text);
            }
            return ExactAmount.parse(text.substring(start, at));
        }

        private boolean take(char symbol) {
            boolean there = at < text.length() && text.charAt(at) == symbol;
            at += there ? 1 : 0;
            return there;
        }
    }
}
