/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.web;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds what a page writes into its HTML without an encoder.
 *
 * <p>Every value in a text or an attribute needs one of the encoders {@code carlos:for…}. Without one stand only a choice
 * between fixed texts, a number that the page counts itself, and what CARLOS makes: the start of its addresses, the
 * language, the word {@code checked}. Nobody can see in the page whether a value of its model is harmless, so all of them
 * are encoded.</p>
 */
final class PageValues {

    private static final Pattern MESSAGE = Pattern.compile("<fmt:message\\b([^>]*[^/>])>(.*?)</fmt:message>", Pattern.DOTALL);
    private static final Pattern PARAMETER = Pattern.compile("<fmt:param\\b[^>]*?\\bvalue\\s*=\\s*[\"']([^\"']*)[\"']");
    private static final Pattern SET = Pattern.compile("<c:set\\b([^>]*)>");
    private static final Pattern LOOP = Pattern.compile("\\bvarStatus\\s*=\\s*[\"'](\\w+)[\"']");
    private static final Pattern TEXT = Pattern.compile("'(?:[^'\\\\]|\\\\.)*+'|\"(?:[^\"\\\\]|\\\\.)*+\"");
    private static final Pattern MARK = Pattern.compile("\u0001(\\d+)\u0002");

    private static final Pattern ENCODED = Pattern.compile("carlos\\.(for\\w+)\\(_*\\)");
    private static final Pattern MADE_HERE = Pattern.compile("'_*'|-?\\d+(?:\\.\\d+)?|true|false|null"
            + "|pageContext\\.(?:request|servletContext)\\.contextPath|pageContext\\.(?:request|response)\\.locale\\.language"
            + "|(?:page\\.checked|fn\\.length|carlos\\.(?:fileAddress|fileIntegrity|assetVersion|tableSortType))\\(_*\\)");
    private static final Pattern CONDITION = Pattern.compile("^(?:!|not\\b|empty\\b)|[=!<>]=|[<>]|&&|\\|\\||\\b(?:eq|ne|lt|gt|le|ge|and|or)\\b");
    private static final Set<String> FOR_ATTRIBUTES = Set.of("forHtmlAttribute", "forHtml", "forXmlAttribute", "forXml", "forJsonAttribute",
            "forUri", "forUriComponent", "forCssString", "forCssUrl");
    private static final Set<String> FOR_TEXTS = Set.of("forHtmlContent", "forHtml", "forHtmlContentWithBreaks", "forHtmlContentWithBreakMarkers",
            "forHtmlAttribute", "forXmlContent", "forXml", "forUriComponent", "forCssString", "forCssUrl");
    /** These fit everywhere, so a value can have one of them before the page knows its place. */
    private static final Set<String> FOR_ALL = Set.of("forHtmlAttribute", "forUriComponent");
    private static final Pattern COUNTER = Pattern.compile("(\\w+)\\.(?:index|count)(?:\\s*[+-]\\s*\\d+)?");

    private final List<String> values = new ArrayList<>();
    private final Set<String> loops = new HashSet<>();
    /** The names that the page gives to a text or value of its own. */
    private final Set<String> ownNames = new HashSet<>();
    private final List<String> found = new ArrayList<>();

    private PageValues() {
    }

    /** The values without an encoder that fits their place. */
    static List<String> unencoded(String jsp) {
        PageValues page = new PageValues();
        page.read(PageSource.DIRECTIVE.matcher(PageSource.JSP_COMMENT.matcher(jsp).replaceAll("")).replaceAll(""));
        return page.found;
    }

    private void read(String source) {
        // With a mark for each value, the markup can be read by its quotes.
        String marked = PageSource.EL.matcher(source).replaceAll(value -> {
            values.add(value.group());
            return "\u0001" + (values.size() - 1) + "\u0002";
        });
        LOOP.matcher(marked).results().forEach(loop -> loops.add(loop.group(1)));
        collectOwnNames(marked);
        MESSAGE.matcher(marked).results().filter(message -> !PageSource.attributes(message.group(1)).containsKey("var"))
                .flatMap(message -> PARAMETER.matcher(message.group(2)).results())
                .forEach(parameter -> checkText(parameter.group(1)));
        String plain = PageSource.SERVER_TAG.matcher(marked).replaceAll(tag -> {
            if ("c".equals(tag.group(1)) && "out".equals(tag.group(2)) && !tag.group().startsWith("</")) {
                found.add(MARK.matcher(tag.group()).replaceAll(mark -> Matcher.quoteReplacement(value(mark.group(1)))));
            }
            return "";
        });
        Matcher tags = PageSource.TAG.matcher(plain);
        int at = 0;
        while (tags.find()) {
            checkText(plain.substring(at, tags.start()));
            checkAttributes(tags.group());
            at = tags.end();
        }
        checkText(plain.substring(at));
    }

    private void collectOwnNames(String marked) {
        Set<String> others = new HashSet<>();
        SET.matcher(marked).results().map(set -> PageSource.attributes(set.group(1))).forEach(set -> {
            // A tag without a value takes its content.
            boolean isOwn = set.containsKey("value") && MARK.matcher(set.get("value")).results()
                    .allMatch(mark -> isSafe(value(mark.group(1)), FOR_ALL::contains));
            (isOwn ? ownNames : others).add(set.get("var"));
        });
        ownNames.removeAll(others);
    }

    private String value(String mark) {
        return values.get(Integer.parseInt(mark));
    }

    private void checkText(String text) {
        MARK.matcher(text).results().forEach(mark -> check(mark.group(1), FOR_TEXTS::contains));
    }

    private void checkAttributes(String tag) {
        MARK.matcher(tag).results().forEach(mark -> {
            // A value in an address, between ?a= and &b=.
            boolean isParameter = tag.substring(0, mark.start()).matches("(?s).*[?&;][\\w.-]+=");
            check(mark.group(1), isParameter ? "forUriComponent"::equals : FOR_ATTRIBUTES::contains);
        });
    }

    private void check(String mark, Predicate<String> fits) {
        if (!isSafe(value(mark), fits)) {
            found.add(value(mark));
        }
    }

    private boolean isSafe(String value, Predicate<String> fits) {
        return isSafeExpression(value.substring(2, value.length() - 1).strip(), fits);
    }

    private boolean isSafeExpression(String expression, Predicate<String> fits) {
        String flat = flat(expression);
        if (flat.matches("\\(_*\\)")) {
            return isSafeExpression(expression.substring(1, expression.length() - 1).strip(), fits);
        }
        int question = flat.indexOf('?');
        if (question >= 0) {
            int colon = colon(flat, question);
            return colon > 0 && isSafeExpression(expression.substring(question + 1, colon).strip(), fits)
                    && isSafeExpression(expression.substring(colon + 1).strip(), fits);
        }
        Matcher encoded = ENCODED.matcher(flat);
        if (encoded.matches()) {
            return fits.test(encoded.group(1));
        }
        Matcher counter = COUNTER.matcher(flat);
        return MADE_HERE.matcher(flat).matches() || CONDITION.matcher(flat).find() || ownNames.contains(flat)
                || counter.matches() && loops.contains(counter.group(1));
    }

    /** The expression in its length, but without its texts, what stands in brackets, and the colon of a function. */
    private static String flat(String expression) {
        StringBuilder flat = new StringBuilder(TEXT.matcher(expression)
                .replaceAll(text -> "'" + "_".repeat(text.group().length() - 2) + "'").replaceAll("\\b(carlos|fn):", "$1."));
        int depth = 0;
        for (int at = 0; at < flat.length(); at++) {
            char character = flat.charAt(at);
            if (")]".indexOf(character) >= 0) {
                depth--;
            }
            if (depth > 0) {
                flat.setCharAt(at, '_');
            }
            if ("([".indexOf(character) >= 0) {
                depth++;
            }
        }
        return flat.toString();
    }

    /** The colon that belongs to this question mark. */
    private static int colon(String flat, int question) {
        int open = 0;
        for (int at = question + 1; at < flat.length(); at++) {
            if (flat.charAt(at) == '?') {
                open++;
            } else if (flat.charAt(at) == ':' && open-- == 0) {
                return at;
            }
        }
        return -1;
    }
}
