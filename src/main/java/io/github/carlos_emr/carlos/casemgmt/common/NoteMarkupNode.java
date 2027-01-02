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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.casemgmt.common;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Immutable presentation node parsed from {@link NoteMarkdown#toHtml(String)} so JSP views can
 * render formatted encounter notes declaratively through {@code <carlos:encode>} without emitting
 * pre-built HTML strings.
 *
 * @param kind     String element kind ({@code text}, {@code br}, {@code p}, {@code h1}..{@code h6},
 *                 {@code ul}, {@code ol}, {@code li}, {@code strong}, {@code em}, {@code code}, or {@code a})
 * @param text     String unescaped text content for {@code text} nodes, or empty otherwise
 * @param href     String sanitized link URL for {@code a} nodes, or empty otherwise
 * @param cssClass String optional CSS class (such as {@code note-signed-list}), or empty otherwise
 * @param start    String optional starting ordinal for {@code ol} nodes, or empty otherwise
 * @param children List&lt;NoteMarkupNode&gt; immutable child nodes
 * @since 2027-01-01
 */
public record NoteMarkupNode(
        String kind,
        String text,
        String href,
        String cssClass,
        String start,
        List<NoteMarkupNode> children) {

    private static final int MAX_DEPTH = 16;
    private static final Set<String> ALLOWED_TAGS = Set.of(
            "br", "p", "h1", "h2", "h3", "h4", "h5", "h6",
            "ul", "ol", "li", "strong", "em", "code", "a");

    public NoteMarkupNode {
        children = children == null ? List.of() : List.copyOf(children);
    }

    /**
     * Parses a raw note through {@link NoteMarkdown#toHtml(String)} into immutable display nodes.
     *
     * @param rawNote String stored encounter note text; {@code null} yields an empty list
     * @return List&lt;NoteMarkupNode&gt; immutable top-level node list
     */
    public static List<NoteMarkupNode> fromMarkdown(String rawNote) {
        if (rawNote == null || rawNote.isEmpty()) {
            return List.of();
        }
        String html = NoteMarkdown.toHtml(rawNote);
        Document doc = Jsoup.parseBodyFragment(html);
        List<NoteMarkupNode> nodes = new ArrayList<>();
        for (Node child : doc.body().childNodes()) {
            convert(child, nodes, 0);
        }
        return List.copyOf(nodes);
    }

    private static void convert(Node node, List<NoteMarkupNode> out, int depth) {
        if (node instanceof TextNode textNode) {
            String value = textNode.getWholeText();
            if (!value.isEmpty()) {
                out.add(new NoteMarkupNode("text", value, "", "", "", List.of()));
            }
            return;
        }
        if (!(node instanceof Element element)) {
            return;
        }
        String tag = element.tagName();
        if (depth >= MAX_DEPTH || !ALLOWED_TAGS.contains(tag)) {
            for (Node child : element.childNodes()) {
                convert(child, out, depth + 1);
            }
            return;
        }
        if ("br".equals(tag)) {
            out.add(new NoteMarkupNode("br", "", "", "", "", List.of()));
            return;
        }
        List<NoteMarkupNode> children = new ArrayList<>();
        for (Node child : element.childNodes()) {
            convert(child, children, depth + 1);
        }
        String href = "";
        if ("a".equals(tag)) {
            href = NoteMarkdown.safeUrl(element.attr("href"));
            if (href.isEmpty()) {
                out.addAll(children);
                return;
            }
        }
        String cssClass = "ul".equals(tag) && element.hasClass("note-signed-list") ? "note-signed-list" : "";
        String start = "ol".equals(tag) ? sanitizeStart(element.attr("start")) : "";
        out.add(new NoteMarkupNode(tag, "", href, cssClass, start, children));
    }

    private static String sanitizeStart(String raw) {
        return raw != null && raw.matches("[0-9]{1,9}") ? raw : "";
    }
}
