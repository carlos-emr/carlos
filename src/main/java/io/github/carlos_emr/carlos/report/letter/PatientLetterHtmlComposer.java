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
package io.github.carlos_emr.carlos.report.letter;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;

/**
 * Evaluates conditional blocks and substitutes placeholder tokens strictly as DOM text nodes and
 * {@code <br>} elements inside canonical patient letter HTML.
 *
 * @since 2026-12-04
 */
public final class PatientLetterHtmlComposer {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{([A-Za-z_][A-Za-z0-9_-]{0,63})\\}");

    /**
     * Composes one patient's letter HTML by filtering conditional blocks and substituting token
     * values strictly as DOM text nodes (with line breaks turned into {@code <br>} elements).
     *
     * @param template PatientLetterTemplateDto validated canonical template
     * @param tokenValues Map&lt;String, String&gt; resolved values keyed by token name
     * @return String composed HTML document ready for printing
     */
    public String compose(PatientLetterTemplateDto template, Map<String, String> tokenValues) {
        Objects.requireNonNull(template, "template");
        Map<String, String> values = tokenValues == null ? Map.of() : tokenValues;
        Document doc = parseCanonical(template.canonicalHtml());
        Element body = doc.body();
        if (body != null) {
            applyConditions(body, values);
            substituteTextNodes(body, name -> {
                String value = values.get(name);
                return value == null ? "" : value;
            }, true);
        }
        return serialize(doc);
    }

    /**
     * Composes a preview HTML document keeping every conditional block and rendering each
     * placeholder as {@code [token]}.
     *
     * @param template PatientLetterTemplateDto validated canonical template
     * @return String preview HTML document ready for printing
     */
    public String composePreview(PatientLetterTemplateDto template) {
        Objects.requireNonNull(template, "template");
        Document doc = parseCanonical(template.canonicalHtml());
        Element body = doc.body();
        if (body != null) {
            stripConditions(body);
            substituteTextNodes(body, name -> "[" + name + "]", false);
        }
        return serialize(doc);
    }

    private static Document parseCanonical(String canonicalHtml) {
        Document doc = Jsoup.parse(canonicalHtml);
        doc.outputSettings()
                .syntax(Document.OutputSettings.Syntax.html)
                .charset(StandardCharsets.UTF_8)
                .prettyPrint(false);
        return doc;
    }

    private static String serialize(Document doc) {
        Element htmlEl = doc.selectFirst("html");
        return "<!DOCTYPE html>" + (htmlEl == null ? "" : htmlEl.outerHtml());
    }

    private static void applyConditions(Element parent, Map<String, String> values) {
        for (Element child : new ArrayList<>(parent.children())) {
            if (!conditionMatches(child, values)) {
                child.remove();
                continue;
            }
            child.removeAttr(PatientLetterTemplateVocabulary.ATTR_IF);
            child.removeAttr(PatientLetterTemplateVocabulary.ATTR_UNLESS);
            applyConditions(child, values);
        }
    }

    private static boolean conditionMatches(Element element, Map<String, String> values) {
        if (element.hasAttr(PatientLetterTemplateVocabulary.ATTR_IF)) {
            String value = values.get(element.attr(PatientLetterTemplateVocabulary.ATTR_IF));
            if (value == null || value.isBlank()) {
                return false;
            }
        }
        if (element.hasAttr(PatientLetterTemplateVocabulary.ATTR_UNLESS)) {
            String value = values.get(element.attr(PatientLetterTemplateVocabulary.ATTR_UNLESS));
            if (value != null && !value.isBlank()) {
                return false;
            }
        }
        return true;
    }

    private static void stripConditions(Element element) {
        element.removeAttr(PatientLetterTemplateVocabulary.ATTR_IF);
        element.removeAttr(PatientLetterTemplateVocabulary.ATTR_UNLESS);
        for (Element child : element.children()) {
            stripConditions(child);
        }
    }

    private static void substituteTextNodes(Element body, UnaryOperator<String> resolver, boolean splitLineBreaks) {
        List<TextNode> textNodes = new ArrayList<>();
        collectTextNodes(body, textNodes);
        for (TextNode textNode : textNodes) {
            String whole = textNode.getWholeText();
            if (!whole.contains("${")) {
                continue;
            }
            Matcher matcher = PLACEHOLDER.matcher(whole);
            if (!matcher.find()) {
                continue;
            }
            List<Node> replacement = new ArrayList<>();
            int cursor = 0;
            do {
                if (matcher.start() > cursor) {
                    replacement.add(new TextNode(whole.substring(cursor, matcher.start())));
                }
                String value = resolver.apply(matcher.group(1));
                if (splitLineBreaks) {
                    insertValueWithLineBreaks(replacement, value);
                } else {
                    replacement.add(new TextNode(value));
                }
                cursor = matcher.end();
            } while (matcher.find());
            if (cursor < whole.length()) {
                replacement.add(new TextNode(whole.substring(cursor)));
            }
            Node parent = textNode.parentNode();
            if (parent instanceof Element parentEl) {
                int index = textNode.siblingIndex();
                textNode.remove();
                if (!replacement.isEmpty()) {
                    parentEl.insertChildren(index, replacement);
                }
            }
        }
    }

    private static void collectTextNodes(Element element, List<TextNode> out) {
        for (Node child : element.childNodes()) {
            if (child instanceof TextNode textNode) {
                out.add(textNode);
            } else if (child instanceof Element childEl) {
                collectTextNodes(childEl, out);
            }
        }
    }

    private static void insertValueWithLineBreaks(List<Node> out, String value) {
        if (value == null || value.isEmpty()) {
            return;
        }
        int len = value.length();
        int segStart = 0;
        for (int i = 0; i < len; i++) {
            char ch = value.charAt(i);
            if (ch == '\r' || ch == '\n') {
                if (i > segStart) {
                    out.add(new TextNode(value.substring(segStart, i)));
                }
                out.add(new Element("br"));
                if (ch == '\r' && i + 1 < len && value.charAt(i + 1) == '\n') {
                    i++;
                }
                segStart = i + 1;
            }
        }
        if (segStart < len) {
            out.add(new TextNode(value.substring(segStart)));
        }
    }
}
