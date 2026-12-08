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

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Default-deny validator and canonicalizer for CSS 2.1 declarations and rule sets in HTML patient
 * letter templates.
 *
 * @since 2026-12-04
 */
public final class PatientLetterCss {

    /** Maximum number of rules permitted in a template's stylesheets. */
    public static final int MAX_RULES = 500;

    /** Maximum raw character length permitted for a stylesheet block. */
    public static final int MAX_STYLESHEET_CHARS = 50_000;

    /** Maximum character length of a single declaration value. */
    public static final int MAX_VALUE_CHARS = 200;

    private static final int MAX_COMPOUND_SELECTORS = 6;
    private static final int MAX_QUALIFIERS = 4;

    private static final Set<String> ALLOWED_PROPERTIES = Set.of(
            "color", "background-color",
            "font", "font-family", "font-size", "font-style", "font-weight", "font-variant",
            "line-height", "letter-spacing", "word-spacing",
            "text-align", "text-decoration", "text-indent", "text-transform",
            "vertical-align", "white-space", "direction",
            "margin", "margin-top", "margin-right", "margin-bottom", "margin-left",
            "padding", "padding-top", "padding-right", "padding-bottom", "padding-left",
            "border", "border-top", "border-right", "border-bottom", "border-left",
            "border-width", "border-style", "border-color",
            "border-top-width", "border-right-width", "border-bottom-width", "border-left-width",
            "border-top-style", "border-right-style", "border-bottom-style", "border-left-style",
            "border-top-color", "border-right-color", "border-bottom-color", "border-left-color",
            "border-collapse", "border-spacing",
            "width", "height", "min-width", "max-width", "min-height", "max-height",
            "display", "float", "clear", "position", "top", "right", "bottom", "left",
            "page-break-before", "page-break-after", "page-break-inside",
            "list-style-type", "list-style-position",
            "table-layout", "caption-side", "empty-cells", "orphans", "widows"
    );

    private static final Set<String> POSITION_VALUES = Set.of("static", "relative", "absolute");
    private static final Set<String> DISPLAY_VALUES = Set.of(
            "block", "inline", "inline-block", "table", "table-row", "table-cell", "list-item");

    private static final Pattern PROPERTY_NAME = Pattern.compile("[A-Za-z-]+");
    private static final Pattern IDENTIFIER_TOKEN = Pattern.compile("[A-Za-z-]+");
    private static final Pattern NUMBER_TOKEN = Pattern.compile(
            "[+-]?(?:[0-9]+(?:\\.[0-9]+)?|\\.[0-9]+)(?:px|pt|em|ex|cm|mm|in|pc|%)?",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern HEX_COLOR_TOKEN = Pattern.compile("#(?:[0-9A-Fa-f]{6}|[0-9A-Fa-f]{3})");
    private static final Pattern RGB_TOKEN = Pattern.compile(
            "rgb\\s*\\(\\s*([0-9]{1,3})\\s*,\\s*([0-9]{1,3})\\s*,\\s*([0-9]{1,3})\\s*\\)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern QUOTED_NAME_TOKEN = Pattern.compile("'[A-Za-z0-9 ]+'|\"[A-Za-z0-9 ]+\"");

    private PatientLetterCss() {
    }

    /**
     * Validates and canonicalizes a {@code style} attribute declaration list.
     *
     * @param styleAttribute String raw {@code style} attribute text
     * @return String canonical semicolon-separated declarations (e.g. {@code "color:red;margin:0"})
     * @throws IllegalArgumentException if any syntax, property, or value violates the allowlist
     */
    public static String canonicalDeclarations(String styleAttribute) {
        if (styleAttribute == null) {
            throw new IllegalArgumentException("style");
        }
        String stripped = stripCommentsAndCheckForbiddenChars(styleAttribute);
        return parseDeclarations(stripped);
    }

    /**
     * Validates and canonicalizes a CSS rule-set stylesheet.
     *
     * @param styleElementText String raw text inside a {@code <style>} element
     * @return String canonical rules separated by {@code '\n'}, one rule per line
     * @throws IllegalArgumentException if comments, at-rules, selectors, properties, values, or limits are violated
     */
    public static String canonicalStyleSheet(String styleElementText) {
        if (styleElementText == null) {
            throw new IllegalArgumentException("style");
        }
        if (styleElementText.length() > MAX_STYLESHEET_CHARS) {
            throw new IllegalArgumentException("style");
        }
        String stripped = stripCommentsAndCheckForbiddenChars(styleElementText);
        List<String> canonicalRules = new ArrayList<>();
        int index = 0;
        int len = stripped.length();
        while (index < len) {
            while (index < len && Character.isWhitespace(stripped.charAt(index))) {
                index++;
            }
            if (index >= len) {
                break;
            }
            int openBrace = stripped.indexOf('{', index);
            int nextClose = stripped.indexOf('}', index);
            if (openBrace < 0 || (nextClose >= 0 && nextClose < openBrace)) {
                throw new IllegalArgumentException("style");
            }
            String rawSelectors = stripped.substring(index, openBrace).strip();
            if (rawSelectors.isEmpty()) {
                throw new IllegalArgumentException("style");
            }
            String canonicalSelectors = canonicalSelectorList(rawSelectors);

            int closeBrace = stripped.indexOf('}', openBrace + 1);
            if (closeBrace < 0) {
                throw new IllegalArgumentException("style");
            }
            int nestedBrace = stripped.indexOf('{', openBrace + 1);
            if (nestedBrace >= 0 && nestedBrace < closeBrace) {
                throw new IllegalArgumentException("style");
            }
            if (canonicalRules.size() >= MAX_RULES) {
                throw new IllegalArgumentException("style");
            }
            String rawDeclarations = stripped.substring(openBrace + 1, closeBrace);
            String canonicalDecls = parseDeclarations(rawDeclarations);
            canonicalRules.add(canonicalSelectors + "{" + canonicalDecls + "}");
            index = closeBrace + 1;
        }
        return String.join("\n", canonicalRules);
    }

    private static String stripCommentsAndCheckForbiddenChars(String raw) {
        StringBuilder out = new StringBuilder(raw.length());
        int i = 0;
        int len = raw.length();
        while (i < len) {
            if (i + 1 < len && raw.charAt(i) == '/' && raw.charAt(i + 1) == '*') {
                int end = raw.indexOf("*/", i + 2);
                if (end < 0) {
                    throw new IllegalArgumentException("style");
                }
                out.append(' ');
                i = end + 2;
            } else {
                char ch = raw.charAt(i);
                if (ch == '\\' || ch == '@' || ch == '<' || ch == '$') {
                    throw new IllegalArgumentException("style");
                }
                out.append(ch);
                i++;
            }
        }
        return out.toString();
    }

    private static String parseDeclarations(String rawDeclarations) {
        if (rawDeclarations.indexOf('{') >= 0 || rawDeclarations.indexOf('}') >= 0) {
            throw new IllegalArgumentException("style");
        }
        List<String> canonical = new ArrayList<>();
        String[] parts = rawDeclarations.split(";", -1);
        for (String part : parts) {
            String decl = part.strip();
            if (decl.isEmpty()) {
                continue;
            }
            int colon = decl.indexOf(':');
            if (colon <= 0) {
                throw new IllegalArgumentException("style");
            }
            String rawProp = decl.substring(0, colon).strip();
            String rawVal = decl.substring(colon + 1).strip();
            if (!PROPERTY_NAME.matcher(rawProp).matches()) {
                throw new IllegalArgumentException("style");
            }
            String prop = PatientLetterTemplateVocabulary.asciiLowerCase(rawProp);
            if (!ALLOWED_PROPERTIES.contains(prop)) {
                throw new IllegalArgumentException(prop);
            }
            String canonicalValue = canonicalDeclarationValue(prop, rawVal);
            canonical.add(prop + ":" + canonicalValue);
        }
        return String.join(";", canonical);
    }

    private static String canonicalDeclarationValue(String property, String rawValue) {
        if (rawValue.isEmpty() || rawValue.length() > MAX_VALUE_CHARS) {
            throw new IllegalArgumentException(property);
        }
        List<String> tokens = tokenizeValue(property, rawValue);
        if (tokens.isEmpty()) {
            throw new IllegalArgumentException(property);
        }
        if ("position".equals(property)) {
            if (tokens.size() != 1 || !POSITION_VALUES.contains(tokens.get(0))) {
                throw new IllegalArgumentException(property);
            }
        } else if ("display".equals(property)) {
            if (tokens.size() != 1 || !DISPLAY_VALUES.contains(tokens.get(0))) {
                throw new IllegalArgumentException(property);
            }
        }
        StringBuilder out = new StringBuilder();
        String prev = null;
        for (String tok : tokens) {
            if (prev != null && !",".equals(tok) && !"/".equals(tok) && !"/".equals(prev) && !",".equals(prev)) {
                out.append(' ');
            }
            out.append(tok);
            prev = tok;
        }
        return out.toString();
    }

    private static List<String> tokenizeValue(String property, String raw) {
        List<String> tokens = new ArrayList<>();
        int i = 0;
        int len = raw.length();
        while (i < len) {
            char ch = raw.charAt(i);
            if (Character.isWhitespace(ch)) {
                i++;
                continue;
            }
            if (ch == ',' || ch == '/') {
                if (tokens.isEmpty()) {
                    throw new IllegalArgumentException(property);
                }
                String prev = tokens.get(tokens.size() - 1);
                if (",".equals(prev) || "/".equals(prev)) {
                    throw new IllegalArgumentException(property);
                }
                tokens.add(String.valueOf(ch));
                i++;
                continue;
            }
            if (ch == '\'' || ch == '"') {
                Matcher quoted = QUOTED_NAME_TOKEN.matcher(raw).region(i, len);
                if (!quoted.lookingAt()) {
                    throw new IllegalArgumentException(property);
                }
                String matched = quoted.group();
                tokens.add("'" + matched.substring(1, matched.length() - 1) + "'");
                i = quoted.end();
                continue;
            }
            if (ch == '#') {
                Matcher hex = HEX_COLOR_TOKEN.matcher(raw).region(i, len);
                if (!hex.lookingAt() || !isDelimiterAt(raw, hex.end())) {
                    throw new IllegalArgumentException(property);
                }
                tokens.add(PatientLetterTemplateVocabulary.asciiLowerCase(hex.group()));
                i = hex.end();
                continue;
            }
            if (ch == 'r' || ch == 'R') {
                Matcher rgb = RGB_TOKEN.matcher(raw).region(i, len);
                if (rgb.lookingAt()) {
                    if (!isDelimiterAt(raw, rgb.end())) {
                        throw new IllegalArgumentException(property);
                    }
                    int r = parseChannel(property, rgb.group(1));
                    int g = parseChannel(property, rgb.group(2));
                    int b = parseChannel(property, rgb.group(3));
                    tokens.add("rgb(" + r + "," + g + "," + b + ")");
                    i = rgb.end();
                    continue;
                }
            }
            if ((ch >= '0' && ch <= '9') || ch == '.'
                    || ((ch == '+' || ch == '-') && i + 1 < len
                    && ((raw.charAt(i + 1) >= '0' && raw.charAt(i + 1) <= '9') || raw.charAt(i + 1) == '.'))) {
                Matcher num = NUMBER_TOKEN.matcher(raw).region(i, len);
                if (!num.lookingAt() || !isDelimiterAt(raw, num.end())) {
                    throw new IllegalArgumentException(property);
                }
                tokens.add(PatientLetterTemplateVocabulary.asciiLowerCase(num.group()));
                i = num.end();
                continue;
            }
            if ((ch >= 'A' && ch <= 'Z') || (ch >= 'a' && ch <= 'z') || ch == '-') {
                Matcher ident = IDENTIFIER_TOKEN.matcher(raw).region(i, len);
                if (!ident.lookingAt() || !isDelimiterAt(raw, ident.end())) {
                    throw new IllegalArgumentException(property);
                }
                tokens.add(PatientLetterTemplateVocabulary.asciiLowerCase(ident.group()));
                i = ident.end();
                continue;
            }
            throw new IllegalArgumentException(property);
        }
        if (!tokens.isEmpty()) {
            String last = tokens.get(tokens.size() - 1);
            if (",".equals(last) || "/".equals(last)) {
                throw new IllegalArgumentException(property);
            }
        }
        return tokens;
    }

    private static boolean isDelimiterAt(String raw, int pos) {
        if (pos >= raw.length()) {
            return true;
        }
        char next = raw.charAt(pos);
        return Character.isWhitespace(next) || next == ',' || next == '/';
    }

    private static int parseChannel(String property, String digits) {
        int val;
        try {
            val = Integer.parseInt(digits);
        } catch (NumberFormatException _) {
            throw new IllegalArgumentException(property);
        }
        if (val < 0 || val > 255) {
            throw new IllegalArgumentException(property);
        }
        return val;
    }

    private static String canonicalSelectorList(String rawList) {
        String[] parts = rawList.split(",", -1);
        List<String> canonical = new ArrayList<>(parts.length);
        for (String part : parts) {
            String selector = part.strip();
            if (selector.isEmpty()) {
                throw new IllegalArgumentException("style");
            }
            canonical.add(canonicalSelector(selector));
        }
        return String.join(",", canonical);
    }

    private static String canonicalSelector(String selector) {
        StringBuilder out = new StringBuilder();
        int compoundCount = 0;
        boolean expectingCompound = true;
        int i = 0;
        int len = selector.length();
        while (i < len) {
            char ch = selector.charAt(i);
            if (Character.isWhitespace(ch)) {
                i++;
                continue;
            }
            if (ch == '>') {
                if (expectingCompound) {
                    throw new IllegalArgumentException(selector);
                }
                out.append('>');
                expectingCompound = true;
                i++;
                continue;
            }
            if (!expectingCompound) {
                out.append(' ');
            }
            int start = i;
            while (i < len && !Character.isWhitespace(selector.charAt(i)) && selector.charAt(i) != '>') {
                i++;
            }
            String compound = selector.substring(start, i);
            compoundCount++;
            if (compoundCount > MAX_COMPOUND_SELECTORS) {
                throw new IllegalArgumentException("style");
            }
            out.append(canonicalCompoundSelector(compound));
            expectingCompound = false;
        }
        if (expectingCompound || compoundCount == 0) {
            throw new IllegalArgumentException(selector);
        }
        return out.toString();
    }

    private static String canonicalCompoundSelector(String compound) {
        int pos = 0;
        int len = compound.length();
        StringBuilder out = new StringBuilder(len);
        boolean hasPart = false;

        if (pos < len && compound.charAt(pos) == '*') {
            out.append('*');
            pos++;
            hasPart = true;
        } else if (pos < len && compound.charAt(pos) != '.' && compound.charAt(pos) != '#') {
            int tagStart = pos;
            while (pos < len && compound.charAt(pos) != '.' && compound.charAt(pos) != '#') {
                char c = compound.charAt(pos);
                if (!((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9'))) {
                    throw new IllegalArgumentException(compound);
                }
                pos++;
            }
            String tag = PatientLetterTemplateVocabulary.asciiLowerCase(compound.substring(tagStart, pos));
            if (!PatientLetterTemplateVocabulary.isAllowedSelectorElement(tag)) {
                throw new IllegalArgumentException(compound);
            }
            out.append(tag);
            hasPart = true;
        }

        int qualifiers = 0;
        while (pos < len) {
            char marker = compound.charAt(pos);
            if (marker != '.' && marker != '#') {
                throw new IllegalArgumentException(compound);
            }
            qualifiers++;
            if (qualifiers > MAX_QUALIFIERS) {
                throw new IllegalArgumentException(compound);
            }
            pos++;
            int nameStart = pos;
            while (pos < len && compound.charAt(pos) != '.' && compound.charAt(pos) != '#') {
                pos++;
            }
            String name = compound.substring(nameStart, pos);
            if (!PatientLetterTemplateVocabulary.isValidIdentifier(name)) {
                throw new IllegalArgumentException(compound);
            }
            out.append(marker).append(name);
            hasPart = true;
        }
        if (!hasPart) {
            throw new IllegalArgumentException(compound);
        }
        return out.toString();
    }
}
