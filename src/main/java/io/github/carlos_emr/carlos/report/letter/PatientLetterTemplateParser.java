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

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateException.Problem;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateException.Reason;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.DataNode;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;

/**
 * Trust-boundary parser for patient letter templates.
 *
 * <p>Decodes UTF-8 HTML, rejects legacy JasperReports XML and binary inputs, walks the DOM
 * against the default-deny vocabulary in {@link PatientLetterTemplateVocabulary}, and produces a
 * fresh canonical HTML document.</p>
 *
 * @since 2026-12-04
 */
public final class PatientLetterTemplateParser {

    /** Maximum accepted uploaded template size in bytes (1 MiB). */
    public static final int MAX_TEMPLATE_BYTES = 1_048_576;

    private final Set<String> knownTokens;

    /**
     * Creates a parser recognizing the given set of valid placeholder token names.
     *
     * @param knownTokens Set&lt;String&gt; non-null set of allowed placeholder names
     */
    public PatientLetterTemplateParser(Set<String> knownTokens) {
        this.knownTokens = Set.copyOf(Objects.requireNonNull(knownTokens, "knownTokens"));
    }

    /**
     * Parses, validates, and canonicalizes template bytes.
     *
     * @param upload byte[] raw uploaded or stored bytes
     * @return PatientLetterTemplateDto canonical HTML and ordered distinct tokens
     * @throws PatientLetterTemplateException if any rule is violated
     */
    public PatientLetterTemplateDto parse(byte[] upload) throws PatientLetterTemplateException {
        String html = decodeAndPreflight(upload);
        Document inputDoc = Jsoup.parse(html);

        Document canonical = Document.createShell("");
        canonical.outputSettings()
                .syntax(Document.OutputSettings.Syntax.html)
                .charset(StandardCharsets.UTF_8)
                .prettyPrint(false);

        Element canonicalHtmlEl = canonical.selectFirst("html");
        Element canonicalHead = canonical.head();
        canonicalHead.appendElement("meta").attr("charset", "utf-8");

        WalkState state = new WalkState();
        Element htmlEl = inputDoc.selectFirst("html");
        if (htmlEl != null) {
            copyAttributes("html", htmlEl, canonicalHtmlEl, state);
        }

        Element headEl = inputDoc.head();
        if (headEl != null) {
            copyAttributes("head", headEl, canonicalHead, state);
            walkChildren(headEl, null, 0, true, state);
        }

        Element bodyEl = inputDoc.body();
        if (bodyEl != null) {
            Element canonicalBody = canonical.body();
            copyAttributes("body", bodyEl, canonicalBody, state);
            walkChildren(bodyEl, canonicalBody, 0, false, state);
        }

        if (!state.styleBlocks.isEmpty()) {
            String joinedCss = String.join("\n", state.styleBlocks);
            if (joinedCss.length() > PatientLetterCss.MAX_STYLESHEET_CHARS || state.styleRules > PatientLetterCss.MAX_RULES) {
                state.addProblem(Reason.UNSUPPORTED_STYLE, "style");
            } else {
                Element styleEl = canonicalHead.appendElement("style");
                styleEl.appendChild(new DataNode(joinedCss));
            }
        }

        if (!state.problems.isEmpty()) {
            throw new PatientLetterTemplateException(state.problems);
        }

        String canonicalHtml = "<!DOCTYPE html>" + canonicalHtmlEl.outerHtml();
        if (canonicalHtml.getBytes(StandardCharsets.UTF_8).length > MAX_TEMPLATE_BYTES) {
            throw singleProblem(Reason.TOO_LARGE, "");
        }
        return new PatientLetterTemplateDto(canonicalHtml, List.copyOf(state.tokens));
    }

    /**
     * Returns whether the given stored bytes pass {@link #parse(byte[])}.
     *
     * @param stored byte[] stored template bytes, may be {@code null}
     * @return boolean {@code true} if valid and accepted
     */
    public boolean accepts(byte[] stored) {
        if (stored == null) {
            return false;
        }
        try {
            parse(stored);
            return true;
        } catch (PatientLetterTemplateException _) {
            return false;
        }
    }

    /**
     * Returns whether stored bytes represent an HTML document rather than a legacy JasperReports
     * XML design, even if a placeholder token in the HTML has since been retired.
     *
     * @param stored byte[] stored template bytes, may be {@code null}
     * @return boolean {@code true} if valid UTF-8 starting with {@code <!DOCTYPE html} or {@code <html}
     */
    public static boolean looksLikeHtml(byte[] stored) {
        String decoded;
        try {
            decoded = decodeUtf8Text(stored);
        } catch (PatientLetterTemplateException _) {
            return false;
        }
        String lower = PatientLetterTemplateVocabulary.asciiLowerCase(decoded.stripLeading());
        if (lower.startsWith("<?xml")
                || lower.startsWith("<!doctype jasperreport")
                || lower.startsWith("<jasperreport")) {
            return false;
        }
        return lower.startsWith("<!doctype html") || lower.startsWith("<html");
    }

    private static String decodeAndPreflight(byte[] upload) throws PatientLetterTemplateException {
        String decoded = decodeUtf8Text(upload);

        String trimmed = decoded.stripLeading();
        String lower = PatientLetterTemplateVocabulary.asciiLowerCase(trimmed);
        if (lower.startsWith("<?xml")
                || lower.startsWith("<!doctype jasperreport")
                || lower.startsWith("<jasperreport")) {
            throw singleProblem(Reason.LEGACY_FORMAT, "");
        }
        if (!decoded.contains("<")) {
            throw singleProblem(Reason.NOT_HTML, "");
        }
        return decoded;
    }

    private static String decodeUtf8Text(byte[] upload) throws PatientLetterTemplateException {
        if (upload == null || upload.length == 0) {
            throw singleProblem(Reason.NOT_HTML, "");
        }
        if (upload.length > MAX_TEMPLATE_BYTES) {
            throw singleProblem(Reason.TOO_LARGE, "");
        }
        int offset = 0;
        if (upload.length >= 3
                && (upload[0] & 0xFF) == 0xEF
                && (upload[1] & 0xFF) == 0xBB
                && (upload[2] & 0xFF) == 0xBF) {
            offset = 3;
        }
        if (offset == upload.length) {
            throw singleProblem(Reason.NOT_HTML, "");
        }

        String decoded;
        try {
            decoded = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(upload, offset, upload.length - offset))
                    .toString();
        } catch (CharacterCodingException _) {
            throw singleProblem(Reason.NOT_HTML, "");
        }

        for (int i = 0; i < decoded.length(); i++) {
            char ch = decoded.charAt(i);
            if (ch != '\t' && ch != '\n' && ch != '\r' && Character.isISOControl(ch)) {
                throw singleProblem(Reason.NOT_HTML, "");
            }
        }
        if (decoded.isBlank()) {
            throw singleProblem(Reason.NOT_HTML, "");
        }
        return decoded;
    }

    private void walkChildren(Element sourceParent, Element targetParent, int parentDepth, boolean inHead,
                              WalkState state) {
        for (Node child : sourceParent.childNodes()) {
            if (state.isFull()) {
                return;
            }
            if (child instanceof TextNode textNode) {
                if (!inHead && targetParent != null) {
                    String text = textNode.getWholeText();
                    state.textChars += text.length();
                    if (state.textChars > PatientLetterTemplateVocabulary.MAX_TEXT_CHARS) {
                        state.addComplexityProblem("");
                        return;
                    }
                    validateBodyTextPlaceholders(text, state);
                    targetParent.appendChild(new TextNode(text));
                }
            } else if (child instanceof Element el) {
                walkElement(el, targetParent, parentDepth + 1, inHead, state);
            }
            // Comments, DocumentType, XmlDeclaration and other non-text/element nodes are dropped silently.
        }
    }

    private void validateBodyTextPlaceholders(String text, WalkState state) {
        if (text.isEmpty()) {
            return;
        }
        if (state.trailingDollar && text.startsWith("{")) {
            state.addProblem(Reason.MALFORMED_PLACEHOLDER, "");
        }
        int cursor = 0;
        int len = text.length();
        while (cursor < len && !state.isFull()) {
            int open = text.indexOf("${", cursor);
            if (open < 0) {
                break;
            }
            int nextOpen = text.indexOf("${", open + 2);
            int close = text.indexOf('}', open + 2);
            if (close < 0) {
                state.addProblem(Reason.MALFORMED_PLACEHOLDER, "");
                break;
            }
            if (nextOpen >= 0 && nextOpen < close) {
                state.addProblem(Reason.MALFORMED_PLACEHOLDER, "");
                cursor = nextOpen;
                continue;
            }
            String candidate = text.substring(open + 2, close);
            if (!PatientLetterTemplateVocabulary.isValidPlaceholderName(candidate)) {
                state.addProblem(Reason.MALFORMED_PLACEHOLDER, "");
            } else {
                state.placeholders++;
                if (state.placeholders > PatientLetterTemplateVocabulary.MAX_PLACEHOLDERS) {
                    state.addComplexityProblem("");
                    return;
                }
                if (!knownTokens.contains(candidate)) {
                    state.addProblem(Reason.UNKNOWN_PLACEHOLDER, placeholderDetail(candidate));
                } else {
                    state.tokens.add(candidate);
                }
            }
            cursor = close + 1;
        }
        state.trailingDollar = text.endsWith("$");
    }

    private void walkElement(Element el, Element targetParent, int depth, boolean inHead, WalkState state) {
        if (state.isFull()) {
            return;
        }
        state.elements++;
        if (state.elements > PatientLetterTemplateVocabulary.MAX_ELEMENTS) {
            state.addComplexityProblem("");
            return;
        }
        if (depth > PatientLetterTemplateVocabulary.MAX_DEPTH) {
            state.addComplexityProblem("");
            return;
        }

        String tagName = el.normalName();
        if (PatientLetterTemplateVocabulary.DROPPED_HEAD_ELEMENTS.contains(tagName)) {
            return;
        }
        if ("style".equals(tagName)) {
            copyAttributes("style", el, null, state);
            try {
                String canonicalCss = PatientLetterCss.canonicalStyleSheet(el.data());
                if (!canonicalCss.isEmpty()) {
                    state.styleRules += canonicalCss.split("\n", -1).length;
                    state.styleBlocks.add(canonicalCss);
                }
            } catch (IllegalArgumentException ex) {
                state.addProblem(Reason.UNSUPPORTED_STYLE, ex.getMessage());
            }
            return;
        }
        boolean inline = PatientLetterTemplateVocabulary.INLINE_ELEMENTS.contains(tagName);
        if (!inline) {
            state.trailingDollar = false;
        }
        if (!PatientLetterTemplateVocabulary.isAllowedElement(tagName)
                || "html".equals(tagName) || "head".equals(tagName) || "body".equals(tagName)
                || inHead) {
            state.addProblem(Reason.UNSUPPORTED_ELEMENT, tagName);
            return;
        }

        if ("img".equals(tagName)) {
            state.images++;
            if (state.images > PatientLetterTemplateVocabulary.MAX_IMAGES) {
                state.addComplexityProblem("img");
                return;
            }
        }

        Element canonicalEl = new Element(tagName);
        boolean srcPresent = copyAttributes(tagName, el, canonicalEl, state);
        if ("img".equals(tagName) && !srcPresent) {
            state.addProblem(Reason.UNSUPPORTED_IMAGE, "img:src");
        }
        if (targetParent != null) {
            targetParent.appendChild(canonicalEl);
        }
        if (!"img".equals(tagName)) {
            walkChildren(el, canonicalEl, depth, false, state);
        }
        if (!inline) {
            state.trailingDollar = false;
        }
    }

    private boolean copyAttributes(String elementName, Element source, Element target, WalkState state) {
        Map<String, String> accepted = new LinkedHashMap<>();
        boolean sawSrc = false;
        for (Attribute attr : source.attributes()) {
            if (state.isFull()) {
                return sawSrc;
            }
            String attrKey = PatientLetterTemplateVocabulary.asciiLowerCase(attr.getKey());
            String rawValue = attr.getValue();
            boolean isImgSrc = "img".equals(elementName) && "src".equals(attrKey);
            if (!isImgSrc && rawValue.length() > PatientLetterTemplateVocabulary.MAX_ATTRIBUTE_CHARS) {
                state.addProblem(Reason.TOO_COMPLEX, elementName + ":" + attrKey);
                continue;
            }
            if (!PatientLetterTemplateVocabulary.isAllowedAttribute(elementName, attrKey)) {
                state.addProblem(Reason.UNSUPPORTED_ATTRIBUTE, elementName + ":" + attrKey);
                continue;
            }
            if ("style".equals(attrKey)) {
                try {
                    String canonicalStyle = PatientLetterCss.canonicalDeclarations(rawValue);
                    if (!canonicalStyle.isEmpty()) {
                        accepted.put(attrKey, canonicalStyle);
                    }
                } catch (IllegalArgumentException ex) {
                    state.addProblem(Reason.UNSUPPORTED_STYLE, ex.getMessage());
                }
                continue;
            }
            if (rawValue.contains("${")) {
                state.addProblem(Reason.MALFORMED_PLACEHOLDER, elementName + ":" + attrKey);
                continue;
            }
            if (PatientLetterTemplateVocabulary.CONDITION_ATTRIBUTES.contains(attrKey)) {
                state.conditions++;
                if (state.conditions > PatientLetterTemplateVocabulary.MAX_CONDITIONS) {
                    state.addProblem(Reason.TOO_COMPLEX, elementName + ":" + attrKey);
                    continue;
                }
                String tokenName = rawValue.strip();
                if (!PatientLetterTemplateVocabulary.isValidPlaceholderName(tokenName)) {
                    state.addProblem(Reason.UNKNOWN_PLACEHOLDER, elementName + ":" + attrKey);
                } else if (!knownTokens.contains(tokenName)) {
                    state.addProblem(Reason.UNKNOWN_PLACEHOLDER, placeholderDetail(tokenName));
                } else {
                    state.tokens.add(tokenName);
                    accepted.put(attrKey, tokenName);
                }
                continue;
            }
            if (isImgSrc) {
                sawSrc = true;
                try {
                    accepted.put(attrKey, PatientLetterImage.canonicalDataUri(rawValue));
                } catch (IllegalArgumentException ex) {
                    state.addProblem(Reason.UNSUPPORTED_IMAGE, "img:src");
                }
                continue;
            }
            String canonicalValue = PatientLetterTemplateVocabulary.canonicalizeAttributeValue(attrKey, rawValue);
            if (canonicalValue == null) {
                state.addProblem(Reason.UNSUPPORTED_VALUE, elementName + ":" + attrKey);
                continue;
            }
            accepted.put(attrKey, canonicalValue);
        }
        if (target != null) {
            for (String orderedKey : PatientLetterTemplateVocabulary.canonicalAttributeOrder(elementName)) {
                String value = accepted.get(orderedKey);
                if (value != null) {
                    target.attr(orderedKey, value);
                }
            }
        }
        return sawSrc;
    }

    private static String placeholderDetail(String tokenName) {
        return tokenName.length() <= 62 ? "${" + tokenName + "}" : tokenName;
    }

    private static PatientLetterTemplateException singleProblem(Reason reason, String detail) {
        return new PatientLetterTemplateException(List.of(new Problem(reason, detail)));
    }

    private static final class WalkState {
        final List<Problem> problems = new ArrayList<>();
        final List<String> styleBlocks = new ArrayList<>();
        final Set<String> tokens = new LinkedHashSet<>();
        int elements;
        int textChars;
        int images;
        int styleRules;
        int placeholders;
        int conditions;
        boolean trailingDollar;

        boolean isFull() {
            return problems.size() >= PatientLetterTemplateException.MAX_REPORTED_PROBLEMS;
        }

        void addProblem(Reason reason, String detail) {
            if (!isFull()) {
                problems.add(new Problem(reason, detail));
            }
        }

        void addComplexityProblem(String detail) {
            addProblem(Reason.TOO_COMPLEX, detail);
        }
    }
}
