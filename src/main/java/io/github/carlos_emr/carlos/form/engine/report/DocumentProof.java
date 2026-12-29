/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.report;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Finds out which answers of a document stand on its finished pages. An answer counts when it stands there complete, in order,
 * and with nothing else between the wording before and behind it. Finding the text of an answer somewhere proves nothing.
 *
 * <p>The renderer draws the head and the foot of a table again on every page that the table runs over. Those are not text
 * between two answers.
 */
final class DocumentProof {
    /** A shorter text can stand on a page by chance, so it only counts near the place where it is expected. */
    private static final int DISTINCTIVE = 6;
    private static final int NEAR = 80;
    /** Answers times characters between two pieces of wording. More than any page has; the answers are then listed instead. */
    private static final int MOST_WAYS = 5_000_000;
    private static final int[] ROMAN_VALUES = {1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1};
    private static final List<String> ROMAN = List.of("m", "cm", "d", "cd", "c", "xc", "l", "xl", "x", "ix", "v", "iv", "i");

    /**
     * Text of the document in its order, without white space.
     *
     * @param proven what the text proves when it is found in the finished pages, null for wording and empty boxes
     * @param table innermost table around it, null outside a table
     */
    private record Piece(String text, Runnable proven, Table table) { }

    /** A table with the pieces of its head and of its foot. */
    private static final class Table {
        final Table around;
        int head = -1;
        int body = -1;
        int foot = Integer.MAX_VALUE;
        List<Piece> last = List.of();
        /** Where the head begins on the paper. */
        int start = -1;
        /** The head as the paper shows it: a style can hide some of its words. */
        String headText = "";
        String footText = "";

        private Table(Table around) {
            this.around = around;
        }

        static Table nested(Table around) {
            return new Table(around);
        }

        /** Whether head and foot come again on a page that begins in front of this piece. */
        boolean isRepeatedAt(int piece) {
            return body >= 0 && piece >= body && piece < foot;
        }
    }

    private final List<Piece> pieces = new ArrayList<>();
    private Table table;
    /** Text of all pages, and the same in small letters, because a style can print wording in capitals. */
    private final StringBuilder paper = new StringBuilder();
    private final StringBuilder small = new StringBuilder();
    /** Where the pages after the first begin, as long as nothing was taken out in front of them. */
    private final Deque<Integer> breaks = new ArrayDeque<>();
    private int removed;
    private int from;
    private int expected;
    /** Numbers of the entries of numbered lists. */
    private final List<Integer> numbers = new ArrayList<>();

    /** An element begins. */
    void open(String tag) {
        if ("table".equals(tag)) table = Table.nested(table);
        else if (table != null && "thead".equals(tag)) table.head = pieces.size();
        else if (table != null && "tfoot".equals(tag)) table.foot = pieces.size();
    }

    void close(String tag) {
        if (table == null) return;
        switch (tag) {
            case "thead" -> table.body = pieces.size();
            // On paper the foot stands below the rows, wherever the package has it.
            case "tfoot" -> {
                var own = pieces.subList(table.foot, pieces.size());
                table.last = List.copyOf(own);
                own.clear();
                table.footText = small(table.last.stream().map(Piece::text).collect(Collectors.joining()));
            }
            case "table" -> {
                table.foot = pieces.size();
                pieces.addAll(table.last);
                table = table.around;
            }
            default -> { }
        }
    }

    /** The renderer writes a number in front of an entry of a list. */
    void number(int number) {
        numbers.add(number);
    }

    /** Wording, with null, or an answer. */
    void expect(String text, Runnable proven) {
        String compact = PrintedAnswers.compact(text);
        if (!compact.isEmpty()) pieces.add(new Piece(compact, proven, table));
    }

    /** @param pages characters of each finished page, without white space */
    void check(List<String> pages) {
        int number = 0;
        for (String page : pages) {
            if (!paper.isEmpty()) breaks.add(paper.length());
            // The numbers of all entries on a page are drawn before its text.
            String start = small(page);
            int pageFrom = 0;
            for (int length; number < numbers.size() && (length = numbered(start, pageFrom, numbers.get(number))) > 0; number++) pageFrom += length;
            paper.append(page, pageFrom, page.length());
        }
        small.append(small(paper));
        from = 0;
        expected = 0;
        var answers = new ArrayList<Piece>();
        for (int i = 0; i < pieces.size(); i++) {
            Piece piece = pieces.get(i);
            for (Table own = piece.table(); own != null; own = own.around) {
                if (i == own.head) own.start = expected;
                if (i == own.body) own.headText = own.start >= 0 && own.start < expected && expected <= small.length() ? small.substring(own.start, expected) : "";
            }
            skipBreaks(piece, i, expected + piece.text().length());
            if (piece.proven() != null) {
                answers.add(piece);
                expected += piece.text().length();
                continue;
            }
            int at = find(small(piece.text()), from, expected, answers);
            while (at >= 0 && skipBreaks(piece, i, at + piece.text().length())) at = find(small(piece.text()), from, expected, answers);
            // Wording that a style hides or changes is passed over; the answers around it still have to stand side by side.
            if (at < 0) continue;
            if (from <= at && at <= paper.length()) prove(paper.substring(from, at), answers);
            from = expected = Math.min(paper.length(), at + piece.text().length());
            answers.clear();
        }
        if (from >= 0 && from <= paper.length()) prove(paper.substring(from), answers);
    }

    /** @return where the wording stands, or -1 */
    private int find(String wording, int from, int expected, List<Piece> answers) {
        if (from >= 0 && from <= expected && expected <= paper.length()
                && stands(wording, expected) && isRow(paper.substring(from, expected), answers)) return expected;
        int at = from >= 0 && from <= small.length() ? small.indexOf(wording, from) : -1;
        return wording.length() < DISTINCTIVE && at > expected + NEAR ? -1 : at;
    }

    /**
     * Takes out what the renderer repeats where a page ends in or before a piece.
     *
     * @param reach end of the piece when nothing stands in between
     */
    private boolean skipBreaks(Piece piece, int index, int reach) {
        boolean found = false;
        while (!breaks.isEmpty()) {
            int at = breaks.getFirst() - removed;
            int first = at;
            var tables = new ArrayDeque<Table>();
            for (Table own = piece.table(); own != null; own = own.around) {
                if (!own.isRepeatedAt(index)) continue;
                tables.addFirst(own);
                if (stands(own.footText, first - own.footText.length())) first -= own.footText.length();
            }
            if (first >= reach) return found;
            breaks.removeFirst();
            int last = at;
            for (Table own : tables) if (stands(own.headText, last)) last += own.headText.length();
            int deleteFrom = Math.max(0, Math.min(first, paper.length()));
            int deleteTo = Math.max(deleteFrom, Math.min(last, paper.length()));
            if (deleteTo > deleteFrom) {
                paper.delete(deleteFrom, deleteTo);
                small.delete(deleteFrom, deleteTo);
                int deleted = deleteTo - deleteFrom;
                removed += deleted;
                from = shiftOffset(from, deleteFrom, deleteTo);
                expected = shiftOffset(expected, deleteFrom, deleteTo);
                reach = shiftOffset(reach, deleteFrom, deleteTo);
                for (Table own = piece.table(); own != null; own = own.around) {
                    if (own.start >= 0) own.start = shiftOffset(own.start, deleteFrom, deleteTo);
                }
            }
            found = true;
        }
        return found;
    }

    private static int shiftOffset(int offset, int deleteFrom, int deleteTo) {
        if (offset <= deleteFrom) return offset;
        if (offset < deleteTo) return deleteFrom;
        return offset - (deleteTo - deleteFrom);
    }

    private boolean stands(String text, int at) {
        if (at < 0 || at + text.length() > small.length()) return false;
        for (int i = 0; i < text.length(); i++) if (small.charAt(at + i) != text.charAt(i)) return false;
        return true;
    }

    /** @return length of the number at the beginning of an entry, in any of the ways to write it, or 0 */
    private static int numbered(String page, int from, int number) {
        return number < 1 ? 0 : Stream.of(String.valueOf(number), Continuation.letters(number - 1), roman(number)).map(text -> text + ".").filter(text -> page.startsWith(text, from)).findFirst().map(String::length).orElse(0);
    }

    private static String roman(int number) {
        var text = new StringBuilder();
        int rest = number;
        for (int i = 0; i < ROMAN_VALUES.length; i++) for (; rest >= ROMAN_VALUES[i]; rest -= ROMAN_VALUES[i]) text.append(ROMAN.get(i));
        return text.toString();
    }

    /** Of the same length, unlike the small letters of a whole text. */
    private static String small(CharSequence text) {
        var small = new StringBuilder(text);
        for (int i = 0; i < small.length(); i++) small.setCharAt(i, Character.toLowerCase(small.charAt(i)));
        return small.toString();
    }

    private static boolean isRow(String text, List<Piece> answers) {
        return text.equals(answers.stream().map(Piece::text).collect(Collectors.joining()));
    }

    /** Counts the answers that make up a text. When a style hides some of them, the others count only if no other choice gives the same text. */
    private static void prove(String text, List<Piece> answers) {
        if (isRow(text, answers)) {
            answers.forEach(answer -> answer.proven().run());
            return;
        }
        if ((long) answers.size() * text.length() > MOST_WAYS) return;
        // ways[i][at]: how many choices from answer i on give the text from at on; more than one is as good as none
        var ways = new int[answers.size() + 1][text.length() + 1];
        ways[answers.size()][text.length()] = 1;
        for (int i = answers.size() - 1; i >= 0; i--) {
            String own = answers.get(i).text();
            for (int at = 0; at <= text.length(); at++) {
                ways[i][at] = Math.min(2, ways[i + 1][at] + (text.startsWith(own, at) ? ways[i + 1][at + own.length()] : 0));
            }
        }
        if (ways[0][0] != 1) return;
        for (int i = 0, at = 0; i < answers.size(); i++) {
            if (ways[i + 1][at] == 1) continue;
            answers.get(i).proven().run();
            at += answers.get(i).text().length();
        }
    }
}
