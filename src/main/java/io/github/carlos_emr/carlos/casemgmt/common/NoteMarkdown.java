/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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

import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.BulletList;
import org.commonmark.node.Code;
import org.commonmark.node.Emphasis;
import org.commonmark.node.Heading;
import org.commonmark.node.HtmlInline;
import org.commonmark.node.Image;
import org.commonmark.node.Link;
import org.commonmark.node.ListBlock;
import org.commonmark.node.ListItem;
import org.commonmark.node.Node;
import org.commonmark.node.Paragraph;
import org.commonmark.node.StrongEmphasis;
import org.commonmark.node.Text;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.NodeRenderer;
import org.commonmark.renderer.html.HtmlRenderer;
import org.commonmark.renderer.html.HtmlWriter;
import org.commonmark.renderer.html.UrlSanitizer;
import org.commonmark.renderer.text.LineBreakRendering;
import org.commonmark.renderer.text.TextContentRenderer;
import org.commonmark.renderer.text.TextContentWriter;

import io.github.carlos_emr.CarlosProperties;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Formatting in encounter notes (#4349): a note's text may carry a small set of Markdown marks,
 * as OSCAR 19.5's "Markdown eChart" does, and stays plain text in the database. The editor's
 * toolbar inserts them; this class shows them formatted, or takes them out again.
 *
 * <p>Allowed: bold ({@code **b**}), italic ({@code *i*}), headings ({@code ## Plan}), bullet and
 * numbered lists, inline code and links. Everything else in the text stays text: raw HTML is
 * escaped, block quotes, code blocks and rules are not recognised, an image shows as its
 * description, and a link goes only to an http, https or mailto address (any other is dropped)
 * and opens in a new window. A line break in the note is always a line break, as clinicians
 * type them.</p>
 *
 * <p>Clinical notation that reads as Markdown shows as typed, in both forms: a {@code *} or
 * {@code **} between two digits ({@code 2*5*7 mm}, {@code 2*5mg*bid}, {@code 10**9/L}) is not
 * emphasis, and a value in brackets after a word that is no address ({@code [INR](2.4)},
 * {@code [K](>5)}, {@code [ratio](PT:INR)}, {@code ![x](2.4)}) is not a link or an image. A
 * bullet list started with {@code +} or {@code -} shows its sign, so a finding noted as present
 * reads differently from one noted as absent.</p>
 *
 * <p>{@link #toHtml} is safe to write into a page as it is. {@link #toPlainText} is the note
 * without its marks, for text-only uses such as search snippets.</p>
 *
 * <p>As in OSCAR 19 it is opt-in: nothing is formatted unless the clinic sets
 * {@link #CLINIC_PROPERTY}, and each provider can then turn it off for themselves
 * ({@code EchartDisplayPreferenceResolver#isNoteFormattingShown}). Printouts and CDS exports
 * carry the note's text as typed, marks included, as OSCAR 19's do.</p>
 *
 * @since 2026-12-07
 */
public final class NoteMarkdown {

    private static final Parser PARSER = Parser.builder()
            // Only headings and lists as blocks: quotes, code blocks, HTML blocks and rules stay text.
            .enabledBlockTypes(Set.of(Heading.class, ListBlock.class))
            .build();

    private static final HtmlRenderer HTML = HtmlRenderer.builder()
            .escapeHtml(true)
            .sanitizeUrls(true)
            .urlSanitizer(new UrlSanitizer() {
                @Override
                public String sanitizeLinkUrl(String url) {
                    return safeUrl(url);
                }

                @Override
                public String sanitizeImageUrl(String url) {
                    return ""; // images are shown as their description (ImageAsText)
                }
            })
            .softbreak("<br>\n")
            .attributeProviderFactory(context -> (node, tag, attributes) -> {
                if (node instanceof BulletList list && !"*".equals(list.getMarker())) {
                    attributes.put("class", "note-signed-list");
                }
                if (node instanceof Link) {
                    attributes.put("target", "_blank");
                    attributes.put("rel", "noopener noreferrer nofollow");
                }
            })
            .nodeRendererFactory(context -> new ImageAsText(context.getWriter()))
            .build();

    private static final TextContentRenderer TEXT = TextContentRenderer.builder()
            .lineBreakRendering(LineBreakRendering.SEPARATE_BLOCKS)
            .nodeRendererFactory(context -> new LinkAsText(context.getWriter()))
            .build();

    // A bullet (-, *, +) or numbered (1. or 1)) list item, as Markdown starts one.
    private static final Pattern LIST_ITEM = Pattern.compile("\\s{0,3}(?:[-*+]|\\d{1,9}[.)])(?:\\s|$)");
    // A line indented under an item, which Markdown keeps in that item on purpose.
    private static final Pattern CONTINUATION = Pattern.compile("\\s{2,}\\S");
    // A line of hyphens or equals signs after a paragraph line, which CommonMark would read as a
    // setext heading underline instead of a clinical negative sign or divider ("-" / "---" / "===").
    // Any indentation counts: inside a list item CommonMark measures it from the item's own text, so
    // the depth at which a sign would be lost grows with the item's number and nesting. Where the
    // line is no underline the added escape shows nothing.
    private static final Pattern SETEXT_UNDERLINE = Pattern.compile("^(\\s*)(-+|=+)(\\s*)$");
    // The start of a link or image target that is an address: a scheme browsers act on ("https:",
    // and "javascript:", "data:" or "vbscript:", which safeUrl drops), any scheme followed by "//",
    // or a path, query or fragment. Anything else in "[label](...)" is a value, "PT:INR" included.
    private static final Pattern ADDRESS = Pattern.compile(
            "(?i)(?:https?|mailto|tel|sms|ftp|file|data|javascript|vbscript|blob|about):"
                    + "|[a-z][a-z0-9+.-]*+://|[/?#]");
    // A line (or list item, nested ones included: "- - [dose]: 5mg") starting "[label]:", which
    // Markdown reads as a link reference definition and then shows nothing of: "[dose]: 5mg" would
    // vanish from the note. The label is matched as CommonMark reads one: escaped characters
    // ("\\]") allowed, no bare bracket, at most 999 characters, and it may run onto the next line.
    // Its bracket is escaped for parsing, so the line shows as typed. Notes have no use for
    // reference links.
    private static final Pattern REFERENCE_DEFINITION = referenceDefinitionPattern();

    /**
     * The clinic property that turns note formatting on, under OSCAR 19's name: {@code true},
     * {@code yes} or {@code on} in {@code carlos.properties}. Off when absent, as in OSCAR 19, so a
     * clinic that never asked for it sees every note exactly as typed.
     */
    public static final String CLINIC_PROPERTY = "encounter.render_markdown";

    private NoteMarkdown() {
    }

    // Compiled in its own method so the REDOS suppression covers only this pattern (SpotBugs
    // reports it at the compile call, which would otherwise be the class initializer).
    // FindSecBugs REDOS: false positive -- every quantifier is possessive, so nothing is ever given
    // back: blanks are followed by a marker or "[", digits by "." or ")", and each repeated list
    // marker consumes at least one character. The label's two alternatives start differently (a
    // backslash or not) and the label is capped at CommonMark's 999 characters, so each line start
    // costs at most about a thousand steps and matching is linear in the note.
    @SuppressFBWarnings(value = "REDOS", justification = "false positive: possessive quantifiers over disjoint classes, every repetition consumes input, label bounded to 999 characters; matching is linear")
    private static Pattern referenceDefinitionPattern() {
        return Pattern.compile("(?m)^((?:[ \\t]*+(?:[-*+]|\\d{1,9}+[.)])(?=[ \\t]))*+[ \\t]*+)"
                + "\\[(?=(?:[^\\[\\]\\\\]|\\\\[\\s\\S]){1,999}+\\]:)");
    }

    /**
     * @return whether the clinic has note formatting on ({@link #CLINIC_PROPERTY}); a provider can
     *         still turn it off for themselves (eChart preference {@code markdown})
     */
    public static boolean isClinicEnabled() {
        return CarlosProperties.getInstance().isPropertyActive(CLINIC_PROPERTY);
    }

    /**
     * @param note a note's stored text; {@code null} is empty
     * @return the note as HTML, every text escaped
     */
    public static String toHtml(String note) {
        return note == null || note.isEmpty() ? "" : HTML.render(parse(note, true));
    }

    /**
     * @param note a note's stored text; {@code null} is empty
     * @return the note without its marks: plain text, line breaks kept, a link as "text (address)"
     */
    public static String toPlainText(String note) {
        return note == null || note.isEmpty() ? "" : TEXT.render(parse(note, false)).strip();
    }

    /**
     * Existing notes have no authoring-mode flag. Keep clinical notation visible in both
     * representations without rewriting code spans, link targets or the stored source.
     */
    private static Node parse(String note, boolean html) {
        Node document = PARSER.parse(prepare(note));
        document.accept(new AbstractVisitor() {
            @Override
            public void visit(Emphasis emphasis) {
                super.visit(emphasis);
                keepNumberMarks(emphasis, emphasis.getOpeningDelimiter(), emphasis.getClosingDelimiter());
            }

            @Override
            public void visit(StrongEmphasis strong) {
                super.visit(strong);
                keepNumberMarks(strong, strong.getOpeningDelimiter(), strong.getClosingDelimiter());
            }

            @Override
            public void visit(Link link) {
                super.visit(link);
                if (isValue(link.getDestination())) {
                    // "[INR](2.4)", "[K](>5)", "[Tylenol](q4h)": a value, not an address. As a link
                    // only the label would show (safeUrl empties the href) and the value would be
                    // lost, so the brackets and the value stay as typed and nothing is clickable.
                    showMarksAsText(link, "[", target(link.getDestination(), link.getTitle()));
                }
            }

            @Override
            public void visit(Image image) {
                super.visit(image);
                if (isValue(image.getDestination())) {
                    // "![x](2.4)": shown as its description alone, the value would be lost.
                    showMarksAsText(image, "![", target(image.getDestination(), image.getTitle()));
                }
            }

            @Override
            public void visit(ListItem item) {
                // TextContentRenderer already writes the source marker. HTML loses its polarity.
                if (html && item.getParent() instanceof BulletList list && !"*".equals(list.getMarker())) {
                    if (item.getFirstChild() instanceof Paragraph paragraph) {
                        paragraph.prependChild(new Text(list.getMarker() + " "));
                    } else {
                        item.prependChild(new Text(list.getMarker() + " "));
                    }
                }
                super.visit(item);
            }
        });
        return document;
    }

    /**
     * Puts back, as text, an emphasis Markdown read from numeric notation: one whose opening or
     * closing mark sits between two digits ("2*5*7 mm", "2*5mg*bid", "10**9/L", and the closing
     * mark of "*Lump 2*5*7 mm*"). Taking those marks as emphasis would join the numbers ("257 mm")
     * in the page and in the plain text that note search and summaries read.
     */
    private static void keepNumberMarks(Node emphasis, String opening, String closing) {
        if (endsWithDigit(emphasis.getPrevious()) && startsWithDigit(emphasis.getFirstChild())
                || endsWithDigit(emphasis.getLastChild()) && startsWithDigit(emphasis.getNext())) {
            showMarksAsText(emphasis, opening, closing);
        }
    }

    /**
     * Replaces an inline node by its marks as text around its content. The content is moved, not
     * flattened, so a line break or other mark inside it is kept.
     */
    private static void showMarksAsText(Node node, String opening, String closing) {
        node.insertBefore(new Text(opening));
        for (Node child = node.getFirstChild(); child != null; ) {
            Node next = child.getNext();
            node.insertBefore(child);
            child = next;
        }
        node.insertBefore(new Text(closing));
        node.unlink();
    }

    /**
     * Whether a link or image target is a value typed in brackets rather than an address. The
     * parser gives every link and image a target, {@code ""} when none was typed.
     */
    private static boolean isValue(String destination) {
        return !destination.isEmpty() && !ADDRESS.matcher(destination).lookingAt();
    }

    /** The closing marks of a link or image as typed: "](value)", with its title when it had one. */
    private static String target(String destination, String title) {
        return "](" + destination + (title == null ? "" : " \"" + title + "\"") + ")";
    }

    private static boolean startsWithDigit(Node node) {
        return node instanceof Text text && !text.getLiteral().isEmpty()
                && Character.isDigit(text.getLiteral().codePointAt(0));
    }

    private static boolean endsWithDigit(Node node) {
        return node instanceof Text text && !text.getLiteral().isEmpty()
                && Character.isDigit(text.getLiteral().codePointBefore(text.getLiteral().length()));
    }

    private static String prepare(String note) {
        return REFERENCE_DEFINITION.matcher(endListsAtPlainLines(note)).replaceAll("$1\\\\[");
    }

    /**
     * Ends a list at the first line that is not a list item. Markdown would carry such a line on as
     * part of the last item ("lazy continuation"), so the "[Signed on ...]" line the editor adds
     * below a note ending in a list, or a line typed straight after one, would join the list. A
     * blank line is put before it for parsing only; the stored note is not changed.
     */
    static String endListsAtPlainLines(String note) {
        String[] lines = note.split("\n", -1);
        StringBuilder out = new StringBuilder(note.length() + 16);
        boolean inList = false;
        boolean previousNonBlank = false;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            boolean blank = line.isBlank();
            boolean item = LIST_ITEM.matcher(line).lookingAt();
            if (inList && !item && !blank && !CONTINUATION.matcher(line).lookingAt()) {
                out.append('\n');
                inList = false;
                previousNonBlank = false;
            }
            if (previousNonBlank) {
                var setext = SETEXT_UNDERLINE.matcher(line);
                if (setext.matches()) {
                    line = setext.group(1) + "\\" + setext.group(2) + setext.group(3);
                    item = false;
                }
            }
            if (item) {
                inList = true;
            } else if (blank) {
                inList = false;
            }
            out.append(line);
            if (i < lines.length - 1) {
                out.append('\n');
            }
            previousNonBlank = !blank;
        }
        return out.toString();
    }

    /** Keeps an http, https or mailto address; any other becomes empty, so the link goes nowhere. */
    static String safeUrl(String url) {
        if (url == null) {
            return "";
        }
        String address = url.strip();
        String lower = address.toLowerCase(Locale.ROOT);
        return lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("mailto:")
                ? address : "";
    }

    /** The text inside a node, without marks. */
    private static String textOf(Node node) {
        StringBuilder out = new StringBuilder();
        node.accept(new AbstractVisitor() {
            @Override
            public void visit(Text text) {
                out.append(text.getLiteral());
            }

            @Override
            public void visit(Code code) {
                // Inline code inside a link's words or an image's description ("[take `5 mg`](...)").
                out.append(code.getLiteral());
            }

            @Override
            public void visit(HtmlInline html) {
                // Kept as text: the caller escapes it.
                out.append(html.getLiteral());
            }
        });
        return out.toString();
    }

    /** An image in a note shows as its description: notes never load pictures. */
    private record ImageAsText(HtmlWriter writer) implements NodeRenderer {
        @Override
        public Set<Class<? extends Node>> getNodeTypes() {
            return Set.of(Image.class);
        }

        @Override
        public void render(Node node) {
            writer.text(textOf(node));
        }
    }

    /** A link as plain text: its words, then its address in brackets when that adds anything. */
    private record LinkAsText(TextContentWriter writer) implements NodeRenderer {
        @Override
        public Set<Class<? extends Node>> getNodeTypes() {
            return Set.of(Link.class, Image.class);
        }

        @Override
        public void render(Node node) {
            String words = textOf(node);
            String address = node instanceof Link link ? link.getDestination() : "";
            writer.write(words);
            if (address != null && !address.isEmpty() && !address.equals(words)) {
                writer.write(" (" + address + ")");
            }
        }
    }
}
