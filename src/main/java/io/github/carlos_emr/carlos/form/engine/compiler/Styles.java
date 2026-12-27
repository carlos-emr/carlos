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
package io.github.carlos_emr.carlos.form.engine.compiler;

import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException.Code;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Appearance that a package brings. Selectors follow a small grammar, so the browser can confine them to the sheet, and
 * properties come from a closed list. A value cannot end its declaration and a size has its unit, which the schema checked.
 */
final class Styles {
    private static final Set<String> TAGS = Set.of("table", "thead", "tbody", "tfoot", "tr", "th", "td", "colgroup", "col", "caption", "div",
            "span", "p", "br", "hr", "b", "strong", "i", "em", "small", "big", "sup", "sub", "u", "ul", "ol", "li", "dl", "dt", "dd", "label",
            "legend", "fieldset", "pre", "center", "font", "h1", "h2", "h3", "h4", "h5", "h6",
            "input", "select", "option", "textarea", "button", "img", "nav", "section", "svg");
    private static final Set<String> STATES = Set.of("first-child", "last-child", "checked", "disabled", "focus", "hover");
    /** Names without a prefix, and families in which every member is harmless. */
    private static final Set<String> PROPERTIES = Set.of("accent-color", "appearance", "box-shadow", "box-sizing", "bottom", "caption-side",
            "clear", "color", "cursor", "direction", "display", "empty-cells", "float", "gap", "height", "hyphens", "left", "letter-spacing",
            "line-height", "max-height", "max-width", "min-height", "min-width", "object-fit", "opacity", "order", "orphans", "position",
            "print-color-adjust", "quotes", "resize", "right", "row-gap", "tab-size", "table-layout", "top", "transform", "transform-origin",
            "unicode-bidi", "vertical-align", "visibility", "white-space", "widows", "width", "word-break", "word-spacing", "word-wrap",
            "writing-mode", "z-index", "zoom");
    private static final Pattern FAMILIES = Pattern.compile("(align|background|border|break|column|flex|font|grid|justify|list-style|margin|"
            + "outline|overflow|padding|page-break|place|text)(-[a-z-]+)?|columns");
    private static final Pattern TOKEN = Pattern.compile("(?<tag>[a-z][a-z0-9]*)|[.](?<name>[a-z][a-z0-9-]{0,63})|\\[type=(?<quote>\"?)[a-z]+\\k<quote>]"
            + "|:nth-child[(](odd|even|[+-]?[0-9]{1,4}|[+-]?[0-9]{0,4}n([ ]*[+-][ ]*[0-9]{1,4})?)[)]|:(?<function>is|not|has)[(]|:(?<state>[a-z-]+)");
    private static final Pattern COMBINATOR = Pattern.compile("[ ]*[>+~][ ]*|[ ]+(?![ ,)])");
    private static final Pattern COMMA = Pattern.compile("[ ]*,[ ]*");
    private static final Pattern CLOSING = Pattern.compile("[ ]*[)]");
    private static final int MAX_NESTING = 4;
    private static final String ZERO = "(0+([.]0*)?|[.]0+)";
    private static final Pattern TRANSPARENT = Pattern.compile(ZERO + "%?");
    private static final Pattern SCALED_AWAY = Pattern.compile("scale[a-z0-9]*[(]([^)]*,)? *" + ZERO + " *[,)]");
    private static final Pattern NO_SIZE = Pattern.compile(ZERO + "[a-z%]*");
    private static final String HIDES = "Use \"when\" or a collapsed region to hide something";
    private static final Set<String> SIZES = Set.of("width", "height", "max-width", "max-height", "font-size");

    private final Cursor source;
    private final String text;
    private int position;

    private Styles(Cursor source) {
        this.source = source;
        // A line break in a long selector is only layout of the author's file.
        this.text = source.text().strip().replaceAll("\\s+", " ");
    }

    /** Checks every rule of a {@code styles} list. */
    static void rules(Cursor rules) throws SpecException {
        for (var rule : rules.entries()) {
            selector(rule.at("select"));
            declarations(rule.at("set"), "print".equals(rule.text("media", "all")));
        }
    }

    static void declarations(Cursor style) throws SpecException {
        declarations(style, false);
    }

    private static void declarations(Cursor style, boolean onlyOnPaper) throws SpecException {
        for (var declaration : style.entries()) {
            if (!PROPERTIES.contains(declaration.key()) && !FAMILIES.matcher(declaration.key()).matches()) {
                throw declaration.error(Code.REFERENCE, "\"" + declaration.key() + "\" is not an allowed style property");
            }
            String value = declaration.text().strip().toLowerCase(Locale.ROOT);
            switch (declaration.key()) {
                // Such a box would leave the sheet and could cover the rest of the page.
                case "position" -> refuse(declaration, value.startsWith("fixed") || value.startsWith("sticky"), "A fixed position is not allowed");
                // A recorded answer that nobody can see has to be announced, which only a condition or a region does.
                case "display" -> refuse(declaration, value.startsWith("none") && !onlyOnPaper, HIDES);
                case "visibility" -> refuse(declaration, !value.startsWith("visible") && !onlyOnPaper, HIDES);
                case "opacity" -> refuse(declaration, TRANSPARENT.matcher(value).matches(), HIDES);
                case "transform" -> refuse(declaration, SCALED_AWAY.matcher(value).find(), HIDES);
                default -> { }
            }
        }
    }

    /** The control of a question keeps its kind and stays visible, so nobody can overlook an answer. An empty box of the layout can be as small as its author wants. */
    static void question(Cursor field) throws SpecException {
        var type = field.at("attributes").at("type");
        if (type.exists()) throw type.error(Code.REFERENCE, "The question and its control decide the type");
        for (var declaration : field.at("style").entries()) {
            refuse(declaration, SIZES.contains(declaration.key()) && NO_SIZE.matcher(declaration.text().strip().toLowerCase(Locale.ROOT)).matches(), HIDES);
        }
    }

    private static void refuse(Cursor at, boolean condition, String message) throws SpecException {
        if (condition) throw at.error(Code.SCHEMA, message);
    }

    static void selector(Cursor source) throws SpecException {
        var styles = new Styles(source);
        styles.list(false, 0);
        if (styles.position < styles.text.length()) throw styles.refused();
    }

    private void list(boolean relative, int depth) throws SpecException {
        if (depth > MAX_NESTING) throw refused();
        do {
            if (relative) next(COMBINATOR);
            do compound(depth); while (next(COMBINATOR) != null);
        } while (next(COMMA) != null);
    }

    /** One element: an optional name, then classes, attributes and states. */
    private void compound(int depth) throws SpecException {
        int start = position;
        for (var token = next(TOKEN); token != null; token = next(TOKEN)) {
            String tag = token.group("tag");
            String state = token.group("state");
            if (tag != null && (token.start() > start || !TAGS.contains(tag)) || state != null && !STATES.contains(state)) {
                position = token.start();
                throw refused();
            }
            if (token.group("function") != null) {
                list(token.group("function").equals("has"), depth + 1);
                if (next(CLOSING) == null) throw refused();
            }
        }
        if (position == start) throw refused();
    }

    private Matcher next(Pattern pattern) {
        var match = pattern.matcher(text).region(position, text.length());
        if (!match.lookingAt()) return null;
        position = match.end();
        return match;
    }

    private SpecException refused() {
        return source.error(Code.SCHEMA, "is not a selector of the specification at character " + (position + 1));
    }
}
