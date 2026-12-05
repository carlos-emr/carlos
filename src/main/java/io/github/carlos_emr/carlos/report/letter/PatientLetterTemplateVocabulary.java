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
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Default-deny allowlists and complexity bounds for HTML patient letter templates.
 *
 * @since 2026-12-04
 */
final class PatientLetterTemplateVocabulary {

    static final int MAX_ELEMENTS = 5_000;
    static final int MAX_DEPTH = 60;
    static final int MAX_TEXT_CHARS = 200_000;
    static final int MAX_ATTRIBUTE_CHARS = 1_024;
    static final int MAX_CLASS_NAMES = 8;
    static final int MAX_IMAGES = 8;
    static final int MAX_ALT_CHARS = 200;
    static final int MAX_PLACEHOLDERS = 500;
    static final int MAX_CONDITIONS = 100;

    static final String ATTR_IF = "data-carlos-if";
    static final String ATTR_UNLESS = "data-carlos-unless";

    static final List<String> GLOBAL_ATTRIBUTES = List.of("class", "id", "lang", "dir", "style");
    static final List<String> CONDITION_ATTRIBUTES = List.of(ATTR_IF, ATTR_UNLESS);
    static final Set<String> INLINE_ELEMENTS = Set.of(
            "span", "strong", "b", "em", "i", "u", "s", "sub", "sup", "small");

    private static final Pattern IDENTIFIER_NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_-]{0,63}");
    private static final Pattern LANG_VALUE = Pattern.compile("[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8}){0,2}");
    private static final Pattern DIMENSION_VALUE = Pattern.compile("[0-9]{1,4}%?");
    private static final Pattern DIGITS_ONLY = Pattern.compile("[0-9]+");

    private static final Set<String> DIR_VALUES = Set.of("ltr", "rtl");
    private static final Set<String> ALIGN_VALUES = Set.of("left", "center", "right", "justify");
    private static final Set<String> VALIGN_VALUES = Set.of("top", "middle", "bottom", "baseline");
    private static final Set<String> OL_TYPE_VALUES = Set.of("1", "a", "A", "i", "I");

    static final Set<String> DROPPED_HEAD_ELEMENTS = Set.of("title", "meta");
    private static final Set<String> NON_BODY_CONTENT_ELEMENTS = Set.of("html", "head", "title", "meta", "style", "body");
    static final Map<String, List<String>> ELEMENT_ATTRIBUTES = buildElementAttributes();

    private PatientLetterTemplateVocabulary() {
    }

    private static Map<String, List<String>> buildElementAttributes() {
        Map<String, List<String>> map = new LinkedHashMap<>();
        map.put("html", List.of());
        map.put("head", List.of());
        map.put("title", List.of());
        map.put("meta", List.of());
        map.put("style", List.of());
        map.put("body", List.of());
        for (String block : List.of("div", "p", "h1", "h2", "h3", "h4", "h5", "h6")) {
            map.put(block, List.of("align"));
        }
        for (String plain : List.of("span", "br", "hr", "strong", "b", "em", "i", "u", "s",
                "sub", "sup", "small", "blockquote", "pre", "address", "ul", "li",
                "caption", "thead", "tbody", "tfoot")) {
            map.put(plain, List.of());
        }
        map.put("ol", List.of("start", "type"));
        map.put("table", List.of("border", "cellpadding", "cellspacing", "width", "align"));
        map.put("colgroup", List.of("span", "width"));
        map.put("col", List.of("span", "width"));
        map.put("tr", List.of("align", "valign"));
        map.put("th", List.of("colspan", "rowspan", "width", "height", "align", "valign"));
        map.put("td", List.of("colspan", "rowspan", "width", "height", "align", "valign"));
        map.put("img", List.of("src", "alt", "width", "height"));
        return Collections.unmodifiableMap(map);
    }

    static Set<String> elementNames() {
        return ELEMENT_ATTRIBUTES.keySet();
    }

    static Set<String> attributeNames() {
        Set<String> names = new LinkedHashSet<>(GLOBAL_ATTRIBUTES);
        for (List<String> elementAttrs : ELEMENT_ATTRIBUTES.values()) {
            names.addAll(elementAttrs);
        }
        names.addAll(CONDITION_ATTRIBUTES);
        return Collections.unmodifiableSet(names);
    }

    static boolean isAllowedElement(String tagName) {
        return ELEMENT_ATTRIBUTES.containsKey(tagName);
    }

    static boolean isBodyContentElement(String tagName) {
        return ELEMENT_ATTRIBUTES.containsKey(tagName) && !NON_BODY_CONTENT_ELEMENTS.contains(tagName);
    }

    static boolean isAllowedSelectorElement(String tagName) {
        return ELEMENT_ATTRIBUTES.containsKey(tagName)
                && !DROPPED_HEAD_ELEMENTS.contains(tagName)
                && !"style".equals(tagName);
    }

    static boolean isAllowedAttribute(String elementName, String attrName) {
        if (GLOBAL_ATTRIBUTES.contains(attrName)) {
            return true;
        }
        if (CONDITION_ATTRIBUTES.contains(attrName)) {
            return isBodyContentElement(elementName);
        }
        List<String> specific = ELEMENT_ATTRIBUTES.get(elementName);
        return specific != null && specific.contains(attrName);
    }

    static List<String> canonicalAttributeOrder(String elementName) {
        List<String> specific = ELEMENT_ATTRIBUTES.get(elementName);
        List<String> order = new ArrayList<>(GLOBAL_ATTRIBUTES.size()
                + (specific == null ? 0 : specific.size())
                + CONDITION_ATTRIBUTES.size());
        order.addAll(GLOBAL_ATTRIBUTES);
        if (specific != null) {
            order.addAll(specific);
        }
        if (isBodyContentElement(elementName)) {
            order.addAll(CONDITION_ATTRIBUTES);
        }
        return order;
    }

    /**
     * Validates and canonicalizes an attribute value, returning {@code null} if invalid.
     */
    static String canonicalizeAttributeValue(String attrName, String rawValue) {
        if (rawValue == null) {
            return null;
        }
        if ("alt".equals(attrName)) {
            return rawValue.length() <= MAX_ALT_CHARS ? rawValue : null;
        }
        String trimmed = rawValue.strip();
        return switch (attrName) {
            case "class" -> canonicalClassList(trimmed);
            case "id" -> isValidIdentifier(trimmed) ? trimmed : null;
            case "lang" -> LANG_VALUE.matcher(trimmed).matches() ? trimmed : null;
            case "dir" -> matchLowercase(trimmed, DIR_VALUES);
            case "align" -> matchLowercase(trimmed, ALIGN_VALUES);
            case "valign" -> matchLowercase(trimmed, VALIGN_VALUES);
            case "type" -> OL_TYPE_VALUES.contains(trimmed) ? trimmed : null;
            case "width", "height" -> DIMENSION_VALUE.matcher(trimmed).matches() ? trimmed : null;
            case "border", "cellpadding", "cellspacing" -> integerInRange(trimmed, 0, 99);
            case "colspan", "rowspan", "span" -> integerInRange(trimmed, 1, 100);
            case "start" -> integerInRange(trimmed, 1, 9999);
            default -> null;
        };
    }

    static String asciiLowerCase(String value) {
        int len = value.length();
        for (int i = 0; i < len; i++) {
            char ch = value.charAt(i);
            if (ch >= 'A' && ch <= 'Z') {
                StringBuilder out = new StringBuilder(len);
                out.append(value, 0, i);
                for (int j = i; j < len; j++) {
                    char c = value.charAt(j);
                    out.append(c >= 'A' && c <= 'Z' ? (char) (c + 32) : c);
                }
                return out.toString();
            }
        }
        return value;
    }

    static boolean isValidIdentifier(String name) {
        return IDENTIFIER_NAME.matcher(name).matches()
                && !asciiLowerCase(name).startsWith("carlos-");
    }

    static boolean isValidPlaceholderName(String name) {
        return name != null && IDENTIFIER_NAME.matcher(name).matches();
    }

    private static String canonicalClassList(String trimmed) {
        if (trimmed.isEmpty()) {
            return null;
        }
        String[] parts = trimmed.split("\\s+");
        if (parts.length > MAX_CLASS_NAMES) {
            return null;
        }
        for (String part : parts) {
            if (!isValidIdentifier(part)) {
                return null;
            }
        }
        return String.join(" ", parts);
    }

    private static String matchLowercase(String value, Set<String> allowed) {
        String lower = asciiLowerCase(value);
        return allowed.contains(lower) ? lower : null;
    }

    private static String integerInRange(String value, int min, int max) {
        if (!DIGITS_ONLY.matcher(value).matches() || value.length() > 6) {
            return null;
        }
        int parsed;
        try {
            parsed = Integer.parseInt(value);
        } catch (NumberFormatException _) {
            return null;
        }
        if (parsed < min || parsed > max) {
            return null;
        }
        return Integer.toString(parsed);
    }
}
