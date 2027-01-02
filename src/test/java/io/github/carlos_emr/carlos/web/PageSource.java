/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.web;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jsoup.parser.Parser;

/**
 * Counts in the source of a page or of a script file what a finished one no longer has.
 *
 * <p>A page is read as a browser reads it: markup, the inside of a script, and comments are told apart, so that a word
 * in a text or a {@code >} in an attribute is not taken for code. What the server fills in counts as a plain value, but
 * the fixed texts in it are read as well, because they can become part of the page.</p>
 *
 * @param java      scriptlets, declarations, expressions, imports, beans and forwards
 * @param access    places that ask for a right, a setting of the clinic, the session or the database
 * @param inline    scripts inside the page, also in a text that a script writes into it
 * @param handlers  event attributes such as {@code onclick}
 * @param addresses {@code javascript:} addresses
 * @param eval      text that is run as a program
 * @param unpinned  links to a script file or style sheet without an integrity value
 */
record PageSource(int java, int access, int inline, int handlers, int addresses, int eval, int unpinned) {

    static final PageSource FINISHED = new PageSource(0, 0, 0, 0, 0, 0, 0);

    static final Pattern JSP_COMMENT = Pattern.compile("<%--.*?--%>", Pattern.DOTALL);
    static final Pattern JAVA = Pattern.compile("<%(?!@).*?(?:%>|\\z)|<jsp:(?:scriptlet|declaration|expression|useBean|forward)\\b",
            Pattern.DOTALL);
    static final Pattern DIRECTIVE = Pattern.compile("<%@.*?%>", Pattern.DOTALL);
    static final Pattern EL = Pattern.compile("[#$]\\{(?:'(?:[^'\\\\]|\\\\.)*+'|\"(?:[^\"\\\\]|\\\\.)*+\"|[^'\"}])*+}");
    static final String ATTRIBUTES = "((?:\\s++[\\w:-]++\\s*+=\\s*+(?:\"[^\"]*+\"|'[^']*+'))*+)";
    /** A tag of the server. In an attribute it can have quotes of its own. */
    static final Pattern SERVER_TAG = Pattern.compile("</?([A-Za-z]\\w*+):(\\w++)" + ATTRIBUTES + "\\s*+/?>");
    static final Pattern TAG = Pattern.compile("<([A-Za-z][\\w-]*+)((?:[^<>\"']|\"[^\"]*+\"|'[^']*+')*+)>");
    static final Pattern ATTRIBUTE = Pattern.compile(
            "([^\\s\"'<>/=]+)(?:\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'>]+)))?");

    private static final Pattern IMPORT = Pattern.compile("^<%@\\s*(?:page|tag)\\b.*\\bimport\\s*=", Pattern.DOTALL);
    private static final Pattern TAGLIB = Pattern.compile("^<%@\\s*taglib\\b", Pattern.DOTALL);
    private static final Pattern PREFIXED = Pattern.compile("<([A-Za-z]\\w*):\\w+");
    /** The tags that only draw. Every other library asks for a right, a setting or the database. */
    private static final Set<String> DRAWING = Set.of("jakarta.tags.core", "jakarta.tags.fmt", "jakarta.tags.functions",
            "http://java.sun.com/jsp/jstl/core", "http://java.sun.com/jsp/jstl/fmt", "http://java.sun.com/jsp/jstl/functions",
            "carlos", "https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld");
    /** A part can use the names that the page around it has declared. */
    private static final Set<String> USUAL = Set.of("jsp", "c", "fmt", "fn", "carlos");
    private static final Pattern EL_TEXT = Pattern.compile("'((?:[^'\\\\]|\\\\.)*+)'|\"((?:[^\"\\\\]|\\\\.)*+)\"");
    /** The session, a setting, and a class: only a class has a name with a capital letter and a method behind it. */
    private static final Pattern ACCESS_EL = Pattern.compile("(?<![\\w.])(?:(?:sessionScope|applicationScope|initParam|cookie)\\b"
            + "|[A-Z]\\w*\\s*\\.\\s*\\w+\\s*\\("
            + "|pageContext\\b(?!\\s*(?:\\.\\s*(?:(?:request|servletContext)\\s*\\.\\s*contextPath|(?:request|response)\\s*\\.\\s*locale)\\b"
            + "|[,)])))|\\bgetBean\\b");

    /** The events of HTML that a program can be written for. */
    private static final String EVENT = "on(?:click|dblclick|auxclick|contextmenu|change|input|select\\w*|submit|reset|invalid|load\\w*"
            + "|unload|before\\w+|after\\w+|error|abort|focus\\w*|blur|key\\w+|mouse\\w+|pointer\\w+|touch\\w+|wheel|scroll\\w*|resize"
            + "|drag\\w*|drop|copy|cut|paste|toggle|close|cancel|search|show|hashchange|popstate|page(?:hide|show)|storage|message|print"
            + "|play\\w*|pause|ended|animation\\w+|transition\\w+)";
    /** Markup in a text: an event attribute, or one that a script sets by its name. */
    private static final Pattern HANDLER_TEXT = Pattern.compile(
            "(?:^|[\\s\"'`])" + EVENT + "\\s*=(?!=)(?:\\s*\\\\?[\"'`]|\\s*\\$\\{|(?<=<[a-z][^<>\\n]{0,300}))"
                    + "|\\.(?:setAttribute|attr)\\s*\\(\\s*[\"'`]on[a-z]+[\"'`]\\s*,"
                    + "|[{,\\s][\"']?" + EVENT + "[\"']?\\s*:\\s*[\"'`]", Pattern.CASE_INSENSITIVE);
    private static final Pattern ADDRESS_TEXT = Pattern.compile("[\"'`]\\s*javascript:", Pattern.CASE_INSENSITIVE);
    private static final Pattern SCRIPT_TEXT = Pattern.compile("[\"'`][^\"'`\\n]*<scr(?:[\"'`]\\s*\\+\\s*[\"'`])?ipt\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern EVAL = Pattern.compile("(?<![\\w.$])(?:(?:window|self|top|parent|globalThis)\\s*\\.\\s*)?"
            + "(?:eval\\s*\\(|set(?:Timeout|Interval)\\s*\\(\\s*[\"'`]|(?:new\\s+)?Function\\s*\\()|\\.globalEval\\s*\\(");
    /** The first group is a text, which stays. */
    private static final Pattern SCRIPT_COMMENT = Pattern.compile("(\"[^\"\\\\\\n]*+(?:\\\\.[^\"\\\\\\n]*+)*+\"|'[^'\\\\\\n]*+(?:\\\\.[^'\\\\\\n]*+)*+'"
            + "|`[^`\\\\]*+(?:\\\\.[^`\\\\]*+)*+`)|/\\*.*?\\*/|(?<![\\\\:/])//[^\\n]*", Pattern.DOTALL);

    static PageSource ofPage(String jsp) {
        return new Reader().page(jsp);
    }

    /** A program that the server writes: a script inside a page, although no tag for a script stands around it. */
    static PageSource ofProgram(String jsp) {
        PageSource page = ofPage(jsp);
        PageSource script = ofScript(JSP_COMMENT.matcher(jsp).replaceAll(""));
        return new PageSource(page.java, page.access, script.inline + 1, script.handlers, script.addresses, script.eval, script.unpinned);
    }

    static PageSource ofScript(String script) {
        Reader reader = new Reader();
        reader.script(script);
        return reader.found();
    }

    /** What a browser does not run in a page with the script policy. */
    int refused() {
        return inline + handlers + addresses + eval;
    }

    int[] counts() {
        return new int[] {java, access, inline, handlers, addresses, eval, unpinned};
    }

    static String withoutComments(String script) {
        return SCRIPT_COMMENT.matcher(script)
                .replaceAll(found -> found.group(1) == null ? "" : Matcher.quoteReplacement(found.group(1)));
    }

    /** The attributes of a tag of the server or of a directive. */
    static Map<String, String> attributes(String tag) {
        Map<String, String> attributes = new HashMap<>();
        ATTRIBUTE.matcher(tag).results().forEach(attribute -> attributes.put(attribute.group(1), value(attribute)));
        return attributes;
    }

    /** The value of an attribute, which has quotes or not. */
    private static String value(MatchResult attribute) {
        for (int group = 2; group <= 4; group++) {
            if (attribute.group(group) != null) {
                return attribute.group(group);
            }
        }
        return "";
    }

    private static final class Reader {

        private int java;
        private int access;
        private int inline;
        private int handlers;
        private int addresses;
        private int eval;
        private int unpinned;

        PageSource found() {
            return new PageSource(java, access, inline, handlers, addresses, eval, unpinned);
        }

        PageSource page(String jsp) {
            String source = JSP_COMMENT.matcher(jsp).replaceAll("");
            java += count(JAVA, source);
            libraries(source);
            String plain = JAVA.matcher(DIRECTIVE.matcher(source).replaceAll("")).replaceAll("_");
            plain = EL.matcher(plain).replaceAll(value -> {
                access += count(ACCESS_EL, EL_TEXT.matcher(value.group()).replaceAll("''"));
                EL_TEXT.matcher(value.group()).results().forEach(text -> fixed(text.group(text.group(1) == null ? 2 : 1)));
                return "_";
            });
            // From the inside to the outside: a tag can be the value of another tag's attribute.
            plain = SERVER_TAG.matcher(plain).replaceAll(tag -> {
                attributes(tag.group(3)).values().forEach(this::fixed);
                return "_";
            });
            markup(plain);
            return found();
        }

        private void libraries(String source) {
            Map<String, Boolean> draws = new HashMap<>();
            USUAL.forEach(prefix -> draws.put(prefix, true));
            Matcher directives = DIRECTIVE.matcher(source);
            while (directives.find()) {
                String directive = directives.group();
                if (IMPORT.matcher(directive).find()) {
                    java++;
                } else if (TAGLIB.matcher(directive).find()) {
                    Map<String, String> library = attributes(directive);
                    draws.put(library.get("prefix"), library.getOrDefault("tagdir", "").startsWith("/WEB-INF/tags")
                            || DRAWING.contains(library.getOrDefault("uri", "")));
                }
            }
            Matcher tags = PREFIXED.matcher(source);
            while (tags.find()) {
                if (!draws.getOrDefault(tags.group(1), false)) {
                    access++;
                }
            }
        }

        /** A fixed text in what the server fills in. */
        private void fixed(String text) {
            handlers += count(HANDLER_TEXT, text);
            if (isAddress(text)) {
                addresses++;
            }
            if (text.toLowerCase(Locale.ROOT).contains("<script")) {
                inline++;
            }
        }

        private static boolean isAddress(String value) {
            // A browser reads over a tab or a line break in an address.
            return Parser.unescapeEntities(value, true).replaceAll("[\\t\\r\\n]", "").toLowerCase(Locale.ROOT).contains("javascript:");
        }

        private void markup(String plain) {
            int at = 0;
            Matcher tags = TAG.matcher(plain);
            while (at < plain.length()) {
                int open = plain.indexOf('<', at);
                handlers += count(HANDLER_TEXT, plain.substring(at, open < 0 ? plain.length() : open));
                if (open < 0) {
                    return;
                }
                if (plain.startsWith("<!--", open)) {
                    int end = plain.indexOf("-->", open + 4);
                    at = end < 0 ? plain.length() : end + 3;
                    continue;
                }
                tags.region(open, plain.length());
                if (!tags.lookingAt()) {
                    at = open + 1;
                    continue;
                }
                at = tags.end();
                String name = tags.group(1).toLowerCase(Locale.ROOT);
                Map<String, String> attributes = read(tags.group(2));
                if ("link".equals(name) && attributes.getOrDefault("rel", "").toLowerCase(Locale.ROOT).contains("stylesheet")
                        && !isPinned(attributes)) {
                    unpinned++;
                } else if ("script".equals(name) || "style".equals(name)) {
                    Matcher end = Pattern.compile("</" + name + "\\b", Pattern.CASE_INSENSITIVE).matcher(plain);
                    int close = end.find(at) ? end.start() : plain.length();
                    if ("script".equals(name)) {
                        block(attributes, plain.substring(at, close));
                    }
                    at = close;
                }
            }
        }

        private Map<String, String> read(String text) {
            Map<String, String> found = new HashMap<>();
            Matcher attributes = ATTRIBUTE.matcher(text);
            while (attributes.find()) {
                String name = attributes.group(1).toLowerCase(Locale.ROOT);
                String value = value(attributes);
                found.putIfAbsent(name, value.strip());
                if (name.matches("on[a-z]+")) {
                    handlers++;
                } else if ("srcdoc".equals(name)) {
                    markup(Parser.unescapeEntities(value, true));
                } else if (isAddress(value)) {
                    addresses++;
                }
            }
            return found;
        }

        private static boolean isPinned(Map<String, String> attributes) {
            return !attributes.getOrDefault("integrity", "").isEmpty();
        }

        private void block(Map<String, String> attributes, String body) {
            String source = attributes.get("src");
            String type = attributes.getOrDefault("type", "").toLowerCase(Locale.ROOT);
            if (source != null) {
                // CSRFGuard answers with another program for each session, so no value can be known.
                boolean changes = source.endsWith("/csrfguard") || source.endsWith("_csrfguard");
                unpinned += changes || isPinned(attributes) ? 0 : 1;
            } else if (type.isEmpty() || type.contains("script") || Set.of("module", "importmap", "speculationrules").contains(type)) {
                inline++;
                script(body);
            }
        }

        void script(String script) {
            String source = withoutComments(script);
            inline += count(SCRIPT_TEXT, source);
            handlers += count(HANDLER_TEXT, source);
            addresses += count(ADDRESS_TEXT, source);
            eval += count(EVAL, source);
        }

        private static int count(Pattern pattern, String source) {
            return (int) pattern.matcher(source).results().count();
        }
    }
}
