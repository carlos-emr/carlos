/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.web;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Counts in the source of a page or of a script file what a finished one no longer has.
 *
 * <p>A page is read as a browser reads it: markup, the inside of a script, and comments are told apart, so that a word
 * in a text or a {@code >} in an attribute is not taken for code. What the server fills in counts as a plain value.</p>
 *
 * @param java      scriptlets, declarations, expressions and beans
 * @param access    places that ask for a right, a setting of the clinic, the session or the database
 * @param inline    scripts inside the page
 * @param handlers  event attributes such as {@code onclick}
 * @param addresses {@code javascript:} addresses
 * @param eval      text that is run as a program
 * @param unpinned  links to a script file without an integrity value
 */
record PageSource(int java, int access, int inline, int handlers, int addresses, int eval, int unpinned) {

    static final PageSource FINISHED = new PageSource(0, 0, 0, 0, 0, 0, 0);

    private static final Pattern JSP_COMMENT = Pattern.compile("<%--.*?--%>", Pattern.DOTALL);
    private static final Pattern JAVA = Pattern.compile("<%(?!@).*?(?:%>|\\z)|<jsp:(?:scriptlet|declaration|expression|useBean)\\b",
            Pattern.DOTALL);
    private static final Pattern DIRECTIVE = Pattern.compile("<%@.*?%>", Pattern.DOTALL);
    private static final Pattern EL = Pattern.compile("[#$]\\{(?:'(?:[^'\\\\]|\\\\.)*+'|\"(?:[^\"\\\\]|\\\\.)*+\"|[^'\"}])*+}");
    /** Tags that decide about a right or fetch something by themselves. */
    private static final Pattern ACCESS_TAG = Pattern.compile("<(?:security|oscar|oscarProp|caisi|caisirole|special|rewrite|sql|x):\\w+");
    private static final Pattern ACCESS_EL = Pattern.compile("\\b(?:sessionScope|applicationScope|cookie|pageContext\\.session)\\b");
    /** A tag of the server. In an attribute it can have quotes of its own. */
    private static final Pattern SERVER_TAG = Pattern.compile(
            "</?[A-Za-z]\\w*+:\\w++(?:\\s++[\\w:-]++\\s*+=\\s*+(?:\"[^\"]*+\"|'[^']*+'))*+\\s*+/?>");
    private static final Pattern TAG = Pattern.compile("<([A-Za-z][\\w-]*+)((?:[^<>\"']|\"[^\"]*+\"|'[^']*+')*+)>");
    private static final Pattern ATTRIBUTE = Pattern.compile(
            "([^\\s\"'<>/=]+)(?:\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'>]+)))?");
    private static final Pattern SCRIPT_COMMENT = Pattern.compile("(?m)/\\*.*?\\*/|^\\s*//[^\\n]*", Pattern.DOTALL);
    private static final Pattern EVAL = Pattern.compile(
            "(?<![\\w.$])(?:window\\.)?(?:eval\\s*\\(|set(?:Timeout|Interval)\\s*\\(\\s*[\"'])|\\bnew\\s+Function\\s*\\(");
    /** Markup in a string of a script: an event attribute, or one that the script sets by name. */
    private static final Pattern HANDLER_TEXT = Pattern.compile(
            "[\\s\"'`]on(?:click|dblclick|change|input|submit|reset|load|error|focus|blur|key\\w+|mouse\\w+)\\s*=\\s*(?:\\\\?[\"'`])"
                    + "|setAttribute\\s*\\(\\s*[\"']on\\w+");
    private static final Pattern ADDRESS_TEXT = Pattern.compile("[\"'`]\\s*javascript:", Pattern.CASE_INSENSITIVE);

    static PageSource ofPage(String jsp) {
        String source = JSP_COMMENT.matcher(jsp).replaceAll("");
        int java = count(JAVA, source);
        int access = count(ACCESS_TAG, source);
        Matcher values = EL.matcher(source);
        while (values.find()) {
            access += count(ACCESS_EL, values.group());
        }
        String plain = JAVA.matcher(DIRECTIVE.matcher(source).replaceAll("")).replaceAll("_");
        plain = EL.matcher(plain).replaceAll("_");
        // From the inside to the outside: a tag can be the value of another tag's attribute.
        plain = SERVER_TAG.matcher(plain).replaceAll("_");

        int inline = 0;
        int handlers = 0;
        int addresses = 0;
        int eval = 0;
        int unpinned = 0;
        int at = 0;
        Matcher tags = TAG.matcher(plain);
        while (at < plain.length()) {
            int open = plain.indexOf('<', at);
            if (open < 0) {
                break;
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
            String type = "";
            boolean linked = false;
            boolean pinned = false;
            Matcher attributes = ATTRIBUTE.matcher(tags.group(2));
            while (attributes.find()) {
                String attribute = attributes.group(1).toLowerCase(Locale.ROOT);
                String value = attributes.group(2) != null ? attributes.group(2)
                        : attributes.group(3) != null ? attributes.group(3)
                        : attributes.group(4) != null ? attributes.group(4) : "";
                if (attribute.matches("on[a-z]+")) {
                    handlers++;
                } else if (value.strip().toLowerCase(Locale.ROOT).startsWith("javascript:")) {
                    addresses++;
                }
                switch (attribute) {
                    case "type" -> type = value.strip().toLowerCase(Locale.ROOT);
                    // CSRFGuard answers with another program for each session, so no value can be known.
                    case "src" -> {
                        linked = true;
                        pinned |= value.endsWith("/csrfguard") || value.endsWith("_csrfguard");
                    }
                    case "integrity" -> pinned = true;
                    default -> {
                        // Says nothing about the scripts.
                    }
                }
            }
            if ("script".equals(name) || "style".equals(name)) {
                Matcher end = Pattern.compile("</" + name + "\\b", Pattern.CASE_INSENSITIVE).matcher(plain);
                int close = end.find(at) ? end.start() : plain.length();
                String body = plain.substring(at, close);
                at = close;
                if ("script".equals(name) && linked) {
                    unpinned += pinned ? 0 : 1;
                } else if ("script".equals(name) && (type.isEmpty() || type.contains("script") || "module".equals(type)
                        || "importmap".equals(type) || "speculationrules".equals(type))) {
                    inline++;
                    eval += count(EVAL, SCRIPT_COMMENT.matcher(body).replaceAll(""));
                }
            }
        }
        return new PageSource(java, access, inline, handlers, addresses, eval, unpinned);
    }

    static PageSource ofScript(String script) {
        String source = SCRIPT_COMMENT.matcher(script).replaceAll("");
        return new PageSource(0, 0, 0, count(HANDLER_TEXT, source), count(ADDRESS_TEXT, source), count(EVAL, source), 0);
    }

    private static int count(Pattern pattern, String source) {
        return (int) pattern.matcher(source).results().count();
    }

    int scripts() {
        return inline + handlers + addresses + eval + unpinned;
    }

    @Override
    public String toString() {
        return java + "\t" + access + "\t" + inline + "\t" + handlers + "\t" + addresses + "\t" + eval + "\t" + unpinned;
    }
}
