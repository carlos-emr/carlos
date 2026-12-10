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

import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.BulletList;
import org.commonmark.node.Code;
import org.commonmark.node.Emphasis;
import org.commonmark.node.OrderedList;
import org.commonmark.node.StrongEmphasis;
import org.commonmark.node.Heading;
import org.commonmark.node.HtmlInline;
import org.commonmark.node.Image;
import org.commonmark.node.Link;
import org.commonmark.node.ListBlock;
import org.commonmark.node.Node;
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

    /**
     * The clinic property that turns note formatting on, under OSCAR 19's name: {@code true},
     * {@code yes} or {@code on} in {@code carlos.properties}. Off when absent, as in OSCAR 19, so a
     * clinic that never asked for it sees every note exactly as typed.
     */
    public static final String CLINIC_PROPERTY = "encounter.render_markdown";

    private NoteMarkdown() {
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
        return note == null || note.isEmpty() ? "" : HTML.render(PARSER.parse(endListsAtPlainLines(note)));
    }

    /**
     * @param note a note's stored text; {@code null} is empty
     * @return the note without its marks: plain text, line breaks kept, a link as "text (address)"
     */
    public static String toPlainText(String note) {
        return note == null || note.isEmpty() ? "" : TEXT.render(PARSER.parse(endListsAtPlainLines(note))).strip();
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
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            boolean item = LIST_ITEM.matcher(line).lookingAt();
            if (inList && !item && !line.isBlank() && !CONTINUATION.matcher(line).lookingAt()) {
                out.append('\n');
                inList = false;
            }
            if (item) {
                inList = true;
            } else if (line.isBlank()) {
                inList = false;
            }
            out.append(line);
            if (i < lines.length - 1) {
                out.append('\n');
            }
        }
        return out.toString();
    }

    /**
     * @param note a note's stored text; {@code null} is empty
     * @return whether the note uses any formatting (bold, italic, a heading, a list, inline code, a
     *         link or an image), so that its plain text differs in more than spacing
     */
    public static boolean hasFormatting(String note) {
        if (note == null || note.isEmpty()) {
            return false;
        }
        boolean[] found = {false};
        PARSER.parse(endListsAtPlainLines(note)).accept(new AbstractVisitor() {
            @Override
            public void visit(Emphasis node) {
                found[0] = true;
            }

            @Override
            public void visit(StrongEmphasis node) {
                found[0] = true;
            }

            @Override
            public void visit(Heading node) {
                found[0] = true;
            }

            @Override
            public void visit(BulletList node) {
                found[0] = true;
            }

            @Override
            public void visit(OrderedList node) {
                found[0] = true;
            }

            @Override
            public void visit(Code node) {
                found[0] = true;
            }

            @Override
            public void visit(Link node) {
                found[0] = true;
            }

            @Override
            public void visit(Image node) {
                found[0] = true;
            }
        });
        return found[0];
    }

    /** Keeps an http, https or mailto address; any other becomes empty, so the link goes nowhere. */
    static String safeUrl(String url) {
        String lower = url == null ? "" : url.strip().toLowerCase(Locale.ROOT);
        return lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("mailto:")
                ? url.strip() : "";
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
