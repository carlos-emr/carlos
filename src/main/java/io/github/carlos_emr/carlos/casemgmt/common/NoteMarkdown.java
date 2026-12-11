/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.casemgmt.common;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.Code;
import org.commonmark.node.Emphasis;
import org.commonmark.node.Heading;
import org.commonmark.node.Link;
import org.commonmark.node.Node;
import org.commonmark.node.SourceSpan;
import org.commonmark.node.StrongEmphasis;
import org.commonmark.parser.IncludeSourceSpans;
import org.commonmark.parser.Parser;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Formatting in encounter notes (#4349): a note's text may carry a few Markdown marks, as OSCAR
 * 19.5's "Markdown eChart" does, and stays plain text in the database. The editor's toolbar inserts
 * them; this class shows them formatted, or takes them out again.
 *
 * <p>Only the marks change; every other character of the note is shown, printed and exported
 * exactly as it was typed. Notes were plain text for twenty years, and their text is the clinical
 * record: a separator line of dashes, a backslash, an {@code &lt;} typed as such, a numbered plan,
 * blank lines and indentation all stay as they are. A note without marks is therefore shown as
 * before (escaped, each line break a {@code <br>}) and printed and exported unchanged.</p>
 *
 * <p>The marks: bold ({@code **b**} or {@code __b__}), italic ({@code *i*} or {@code _i_}), inline
 * code ({@code `c`}), a link ({@code [words](https://...)}) and a heading line starting with
 * {@code ##} to {@code ######} (a single {@code #} is not one: "# 1 Diabetes" is a problem list).
 * Bold and italic count only at word edges, so a dose such as {@code 2*3*4} stays as typed.
 * Bullet and numbered lines are kept as typed, never turned into lists. Raw HTML is escaped; a
 * link goes only to an http, https or mailto address and opens in a new window; an image mark
 * stays text.</p>
 *
 * <p>Marks are found with the CommonMark parser, then removed from the original text by their
 * source positions, so the parser's own rewriting of the text (entities, escapes, whitespace)
 * never reaches the result.</p>
 *
 * @since 2026-12-07
 */
public final class NoteMarkdown {

    private static final Parser PARSER = Parser.builder()
            // Headings only as blocks: lists, quotes, code blocks, HTML blocks and rules stay text.
            .enabledBlockTypes(Set.of(Heading.class))
            .includeSourceSpans(IncludeSourceSpans.BLOCKS_AND_INLINES)
            .build();

    /** The fewest #s that make a heading: one # is how problem lists are numbered. */
    private static final int MIN_HEADING_LEVEL = 2;

    private NoteMarkdown() {
    }

    /**
     * @param note a note's stored text; {@code null} is empty
     * @return the note as HTML, safe to write into a page as it is: its marks formatted, every other
     *         character escaped, each line break a {@code <br>}
     */
    public static String toHtml(String note) {
        return note == null || note.isEmpty() ? "" : render(note, marks(note), true);
    }

    /**
     * @param note a note's stored text; {@code null} is empty
     * @return the note without its marks, every other character as typed; a link as
     *         "words (address)". A note without marks is returned unchanged.
     */
    public static String toPlainText(String note) {
        if (note == null || note.isEmpty()) {
            return "";
        }
        List<Mark> marks = marks(note);
        return marks.isEmpty() ? note : render(note, marks, false);
    }

    /**
     * @param note a note's stored text; {@code null} is empty
     * @return whether the note carries any mark, so that its plain text differs from it
     */
    public static boolean hasFormatting(String note) {
        return note != null && !note.isEmpty() && !marks(note).isEmpty();
    }

    /**
     * Whether a note's text is the provider's own writing, which may carry marks. Documents, eForms
     * and emails are text CARLOS wrote, shown as they are. Each call asks the database for the
     * note's links, so it is for showing one note, not for lists.
     *
     * @param note an encounter note
     * @return whether its marks are formatted
     */
    public static boolean appliesTo(CaseManagementNote note) {
        return note != null && !note.isDocumentNote() && !note.isEformData() && !note.isEmailNote();
    }

    /**
     * The note's text for a printed chart: without its marks, every other character as stored, so a
     * note without marks prints exactly as before. The note's type is not asked: that is a database
     * query per note ({@link CaseManagementNote#isDocumentNote}), and text CARLOS generates carries
     * no marks at word edges.
     *
     * @param note an encounter note, as printed
     * @return its printed text; empty for none
     */
    public static String printText(CaseManagementNote note) {
        return note == null ? "" : toPlainText(note.getNote());
    }

    /** Keeps an http, https or mailto address; any other becomes empty, so the link goes nowhere. */
    static String safeUrl(String url) {
        String lower = url == null ? "" : url.strip().toLowerCase(Locale.ROOT);
        return lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("mailto:")
                ? url.strip() : "";
    }

    /**
     * One piece of the note's text to take out, replaced by an HTML tag (or, as plain text, by
     * {@code text}).
     *
     * @param at    where it starts in the note
     * @param end   where it ends in the note (exclusive); equal to {@code at} for nothing taken out
     * @param html  what the HTML has in its place
     * @param text  what the plain text has in its place
     */
    private record Mark(int at, int end, String html, String text) {
    }

    /** The marks in a note, in the order they appear; none overlap. */
    private static List<Mark> marks(String note) {
        List<Mark> marks = new ArrayList<>();
        Node document;
        try {
            document = PARSER.parse(note);
        } catch (RuntimeException e) {
            return marks; // never expected; the note is then simply shown as typed
        }
        document.accept(new AbstractVisitor() {
            @Override
            public void visit(Heading heading) {
                int[] span = span(heading);
                // An underlined ("setext") heading is a line of text above a line of dashes or
                // equals signs, as clinicians separate sections: it stays text.
                if (span != null && heading.getLevel() >= MIN_HEADING_LEVEL && isAtxHeading(note, span[0])) {
                    int start = span[0];
                    int afterHashes = start;
                    while (afterHashes < span[1] && note.charAt(afterHashes) == ' ') {
                        afterHashes++;
                    }
                    while (afterHashes < span[1] && note.charAt(afterHashes) == '#') {
                        afterHashes++;
                    }
                    int textStart = afterHashes;
                    while (textStart < span[1] && (note.charAt(textStart) == ' ' || note.charAt(textStart) == '\t')) {
                        textStart++;
                    }
                    int level = Math.min(heading.getLevel(), 6);
                    marks.add(new Mark(start, textStart, "<h" + level + ">", ""));
                    // The heading ends its line: its line break is the heading's own.
                    int lineEnd = span[1];
                    int after = lineEnd < note.length() && note.charAt(lineEnd) == '\r' ? lineEnd + 1 : lineEnd;
                    after = after < note.length() && note.charAt(after) == '\n' ? after + 1 : lineEnd;
                    marks.add(new Mark(lineEnd, after, "</h" + level + ">", after > lineEnd ? note.substring(lineEnd, after) : ""));
                }
                visitChildren(heading);
            }

            @Override
            public void visit(StrongEmphasis node) {
                delimited(node, node.getOpeningDelimiter().length(), "strong");
                visitChildren(node);
            }

            @Override
            public void visit(Emphasis node) {
                delimited(node, node.getOpeningDelimiter().length(), "em");
                visitChildren(node);
            }

            @Override
            public void visit(Code node) {
                int[] span = span(node);
                if (span == null) {
                    return;
                }
                int ticks = 0;
                while (span[0] + ticks < span[1] && note.charAt(span[0] + ticks) == '`') {
                    ticks++;
                }
                if (ticks == 0 || span[1] - span[0] < 2 * ticks) {
                    return;
                }
                marks.add(new Mark(span[0], span[0] + ticks, "<code>", ""));
                marks.add(new Mark(span[1] - ticks, span[1], "</code>", ""));
            }

            @Override
            public void visit(Link link) {
                int[] span = span(link);
                // An autolink (<https://...>) has no marks to take out; it stays text.
                if (span == null || note.charAt(span[0]) != '[') {
                    return;
                }
                int wordsEnd = wordsEnd(link, span[0] + 1);
                if (wordsEnd < 0 || wordsEnd >= span[1] || note.charAt(wordsEnd) != ']') {
                    return;
                }
                String address = safeUrl(link.getDestination());
                String words = note.substring(span[0] + 1, wordsEnd);
                String destination = link.getDestination() == null ? "" : link.getDestination();
                marks.add(new Mark(span[0], span[0] + 1, "<a href=\"" + escape(address)
                        + "\" target=\"_blank\" rel=\"noopener noreferrer nofollow\">", ""));
                marks.add(new Mark(wordsEnd, span[1], "</a>",
                        destination.isEmpty() || destination.equals(words) ? "" : " (" + destination + ")"));
                visitChildren(link);
            }

            /** Bold or italic: only at word edges, so 2*3*4 or snake_case stay as typed. */
            private void delimited(Node node, int length, String tag) {
                int[] span = span(node);
                if (span == null || span[1] - span[0] < 2 * length) {
                    return;
                }
                boolean wordBefore = span[0] > 0 && Character.isLetterOrDigit(note.charAt(span[0] - 1));
                boolean wordAfter = span[1] < note.length() && Character.isLetterOrDigit(note.charAt(span[1]));
                if (wordBefore || wordAfter) {
                    return;
                }
                marks.add(new Mark(span[0], span[0] + length, "<" + tag + ">", ""));
                marks.add(new Mark(span[1] - length, span[1], "</" + tag + ">", ""));
            }
        });
        // A mark inside one that was not kept (bold in an intraword italic) is still balanced on
        // its own, so the list needs only ordering. Two marks never start at the same place.
        marks.sort(Comparator.comparingInt(Mark::at));
        return marks;
    }

    /** Whether the line starting at a heading's first character is a "## heading" line. */
    private static boolean isAtxHeading(String note, int start) {
        int i = start;
        while (i < note.length() && note.charAt(i) == ' ') {
            i++;
        }
        return i < note.length() && note.charAt(i) == '#';
    }

    /** Where a link's words end: after its last child, or straight after the [ for no words. */
    private static int wordsEnd(Link link, int afterBracket) {
        int end = afterBracket;
        for (Node child = link.getFirstChild(); child != null; child = child.getNext()) {
            int[] span = span(child);
            if (span == null) {
                return -1;
            }
            end = Math.max(end, span[1]);
        }
        return end;
    }

    /** A node's start and end in the note, from its source spans; null when it has none. */
    private static int[] span(Node node) {
        List<SourceSpan> spans = node.getSourceSpans();
        if (spans == null || spans.isEmpty()) {
            return null;
        }
        SourceSpan first = spans.get(0);
        SourceSpan last = spans.get(spans.size() - 1);
        return new int[]{first.getInputIndex(), last.getInputIndex() + last.getLength()};
    }

    /** The note with its marks replaced: as HTML (every other character escaped) or as text. */
    private static String render(String note, List<Mark> marks, boolean html) {
        StringBuilder out = new StringBuilder(note.length() + 32);
        int at = 0;
        for (Mark mark : marks) {
            if (mark.at() < at) {
                continue; // overlapping marks are never produced; skip rather than repeat text
            }
            text(out, note, at, mark.at(), html);
            out.append(html ? mark.html() : mark.text());
            at = mark.end();
        }
        text(out, note, at, note.length(), html);
        return out.toString();
    }

    private static void text(StringBuilder out, String note, int from, int to, boolean html) {
        if (!html) {
            out.append(note, from, to);
            return;
        }
        for (int i = from; i < to; i++) {
            char c = note.charAt(i);
            switch (c) {
                case '\n' -> out.append("<br>");
                case '\r' -> {
                    // A CRLF line break is one <br>, from its \n.
                }
                default -> out.append(escape(String.valueOf(c)));
            }
        }
    }

    /** Escapes text for HTML content and attribute values. */
    private static String escape(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&#34;");
                case '\'' -> out.append("&#39;");
                default -> out.append(c);
            }
        }
        return out.toString();
    }
}
