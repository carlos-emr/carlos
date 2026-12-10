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
package io.github.carlos_emr.carlos.web;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guards every JSP script against a translation that ends the JavaScript string it is written into.
 *
 * <p>{@code <fmt:message key="..."/>} writes the bundle text as it is. Inside a JavaScript string
 * literal, a translation holding that literal's quote (French "Nom d'utilisateur" in
 * {@code alert('...')}, Polish {@code "szukaj"} in {@code alert("...")}), a line break or
 * {@code </script>} ends the string. The browser then refuses the whole script, so every check
 * and handler it defines is silently missing in that language while English keeps working. In
 * an event-handler attribute, the attribute's own quote ends the handler the same way.
 *
 * <p>This test reads every shipped {@code oscarResources*.properties} and every JSP. It finds each
 * message written raw inside an open string in an inline script, an event-handler attribute or a
 * {@code .js.jsp}, and fails when any locale's text would end it. Translations added later are
 * covered as well as new scripts. A message is safe once captured with
 * {@code <fmt:message key="..." var="..."/>} (which writes nothing) and written with
 * {@code ${carlos:forJavaScript(...)}} ({@code forJavaScriptAttribute} in a handler).
 *
 * <p>The string context is read from the message's own line, as a person reading the script would;
 * messages with {@code <fmt:param>} go through {@code MessageFormat} and are not checked here.
 *
 * @since 2026-12-08
 */
@DisplayName("Bundle messages written raw into JSP scripts")
@Tag("unit")
class JspScriptMessageQuotingUnitTest {
    private static final String BASEDIR_PROPERTY = "basedir";
    private static final Path WEBAPP_ROOT = resolveProjectPath(Path.of("src/main/webapp"));
    private static final Path RESOURCES_ROOT = resolveProjectPath(Path.of("src/main/resources"));
    private static final Pattern BUNDLE_FILE = Pattern.compile("oscarResources(?:_[A-Za-z_]+)?\\.properties");

    private static final String ATTRIBUTES = "(?:\\s+[\\w:.-]+\\s*=\\s*(?:\"[^\"]*\"|'[^']*'))*";
    /**
     * A self-closing {@code <fmt:message .../>} (group 1: its attributes, either quote style, any
     * order); then anything else the server replaces before the browser parses the script: a JSP
     * element (scriptlet, expression, directive, comment), an EL expression, or any other custom
     * tag such as {@code <c:out value="..."/>}, whose attribute quotes are not script quotes.
     */
    private static final Pattern MASKED = Pattern.compile("<fmt:message(" + ATTRIBUTES + ")\\s*/>"
            + "|<%.*?%>"
            + "|\\$\\{[^}]*}"
            + "|</?[A-Za-z][\\w-]*:[\\w.-]+" + ATTRIBUTES + "\\s*/?>",
            Pattern.DOTALL);
    private static final Pattern ATTRIBUTE = Pattern.compile("([\\w:.-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')");
    private static final Pattern SCRIPT = Pattern.compile("(?is)<script\\b([^>]*)>(.*?)</script\\s*>");
    private static final Pattern SCRIPT_TYPE = Pattern.compile("(?is)\\btype\\s*=\\s*[\"']?([^\"'\\s>]+)");
    private static final Set<String> JAVASCRIPT_TYPES = Set.of("text/javascript", "application/javascript",
            "module", "text/ecmascript", "application/ecmascript");
    private static final Pattern EVENT_HANDLER = Pattern.compile("(?is)\\son[a-z]+\\s*=\\s*([\"'])(.*?)\\1");
    private static final Pattern CLOSE_SCRIPT = Pattern.compile("(?i)</script");
    private static final Pattern CHARACTER_REFERENCE = Pattern.compile("&#(?:[xX]([0-9a-fA-F]+)|(\\d+));|&(quot|apos);");
    /** Stands for one raw message in the masked source; JSP elements and EL become {@code X}. */
    private static final char MESSAGE = '\u0001';

    @Test
    @DisplayName("should keep every translation inside the JavaScript string it is written into")
    void shouldKeepEveryTranslationInsideItsString_forRawScriptMessages() throws IOException {
        Map<String, Properties> bundles = loadBundles();
        assertThat(bundles).as("shipped bundles").containsKey("oscarResources_en.properties").hasSizeGreaterThan(1);

        List<String> broken = new ArrayList<>();
        int examined = 0;
        try (Stream<Path> files = Files.walk(WEBAPP_ROOT)) {
            for (Path jsp : files.filter(JspScriptMessageQuotingUnitTest::isJsp).sorted().toList()) {
                // Markup is ASCII: ISO-8859-1 reads every file whatever its encoding, and a
                // multi-byte character can never decode to a quote, a backslash or a line break.
                String source = new String(Files.readAllBytes(jsp), StandardCharsets.ISO_8859_1);
                Scan scan = scan(WEBAPP_ROOT.relativize(jsp).toString().replace('\\', '/'), source, bundles);
                broken.addAll(scan.broken());
                examined += scan.examined();
            }
        }

        // Not vacuous: 1,456 messages were written raw into script strings when this guard was
        // added. A parser that stopped finding them would pass everything, so a floor stays;
        // capturing messages over time lowers the count without coming near it.
        assertThat(examined).as("raw messages examined inside script strings").isGreaterThan(100);
        assertThat(broken)
                .as("A translation ends the JavaScript string it is written into, so the browser refuses the "
                        + "whole script in that language. Capture the message with <fmt:message key=\"...\" "
                        + "var=\"...\"/> and write ${carlos:forJavaScript(...)} instead")
                .isEmpty();
    }

    @Nested
    @DisplayName("detector")
    class Detector {
        private final Map<String, Properties> french = Map.of("oscarResources_fr.properties",
                bundle("apostrophe", "Nom d'utilisateur", "quoted", "cliquez \"Rechercher\"",
                        "plain", "Rechercher", "escaped", "l\\'adresse", "multiline", "ligne\nsuivante",
                        "closing", "</SCRIPT>"));

        @Test
        void shouldReport_forApostropheInSingleQuotedAlert() {
            assertThat(scan("page.jsp", "<p>\n<script>\nalert('<fmt:message key=\"apostrophe\"/>');\n</script>", french)
                    .broken()).containsExactly("page.jsp:3 apostrophe [oscarResources_fr.properties]");
        }

        @Test
        void shouldReportOnlyTheMatchingQuote_forDoubleQuotedAlert() {
            String page = "<script>alert(\"<fmt:message key=\"quoted\"/>\"); alert(\"<fmt:message key=\"apostrophe\"/>\");</script>";
            assertThat(scan("page.jsp", page, french).broken())
                    .containsExactly("page.jsp:1 quoted [oscarResources_fr.properties]");
        }

        @Test
        void shouldReport_forLineBreakAndClosingScriptTag() {
            String page = "<script>var a = `<fmt:message key=\"multiline\"/>`;\nvar b = \"<fmt:message key=\"closing\"/>\";</script>";
            assertThat(scan("page.jsp", page, french).broken()).containsExactly(
                    "page.jsp:1 multiline [oscarResources_fr.properties]",
                    "page.jsp:2 closing [oscarResources_fr.properties]");
        }

        @Test
        void shouldNotReport_forCapturedEscapedCommentedOrOutsideStringMessages() {
            String page = "<fmt:message key=\"apostrophe\" var=\"userName\"/>\n<script>\n"
                    + "alert('${carlos:forJavaScript(userName)}');\n"
                    + "alert('<fmt:message key=\"escaped\"/>');\n"
                    + "// alert('<fmt:message key=\"apostrophe\"/>');\n"
                    + "var url = 'http://example.invalid/' + x; alert('<fmt:message key=\"plain\"/>');\n"
                    + "</script>\n<p title=\"<fmt:message key=\"quoted\"/>\">'<fmt:message key=\"apostrophe\"/>'</p>";
            Scan scan = scan("page.jsp", page, french);
            assertThat(scan.broken()).isEmpty();
            assertThat(scan.examined()).isEqualTo(2);
        }

        @Test
        void shouldReportAttributeQuote_forEventHandler() {
            String page = "<a onclick=\"return confirm('<fmt:message key=\"quoted\"/>')\">x</a>\n"
                    + "<a onclick=\"return confirm('<fmt:message key=\"apostrophe\"/>')\">y</a>";
            assertThat(scan("page.jsp", page, french).broken()).containsExactly(
                    "page.jsp:1 quoted [oscarResources_fr.properties] (ends the event-handler attribute)",
                    "page.jsp:2 apostrophe [oscarResources_fr.properties]");
        }

        @Test
        void shouldReport_forCharacterReferenceDecodedInEventHandler() {
            Map<String, Properties> encoded = Map.of("oscarResources_fr.properties", bundle("ref", "l&#39;adresse"));
            assertThat(scan("page.jsp", "<a onclick=\"alert('<fmt:message key=\"ref\"/>')\">x</a>", encoded).broken())
                    .containsExactly("page.jsp:1 ref [oscarResources_fr.properties]");
            assertThat(scan("page.jsp", "<script>alert('<fmt:message key=\"ref\"/>')</script>", encoded).broken())
                    .isEmpty();
        }

        @Test
        void shouldReadEveryTagForm_forSingleQuotedKeysAndOtherAttributes() {
            String page = "<script>\nalert('<fmt:message key='apostrophe'/>');\n"
                    + "alert('<fmt:message key=\"apostrophe\" />');\n"
                    + "alert('<fmt:message var=\"x\" key=\"apostrophe\"/>');\n"
                    + "alert('<fmt:message bundle=\"${other}\" key=\"apostrophe\"/>');\n"
                    + "alert('<fmt:message key=\"${dynamic}\"/>');\n"
                    + "alert('<fmt:message key=\"apostrophe\"><fmt:param value=\"1\"/></fmt:message>');\n</script>";
            Scan scan = scan("page.jsp", page, french);
            assertThat(scan.broken()).containsExactly(
                    "page.jsp:2 apostrophe [oscarResources_fr.properties]",
                    "page.jsp:3 apostrophe [oscarResources_fr.properties]");
            assertThat(scan.examined()).isEqualTo(2);
        }

        @Test
        void shouldReadWholeFile_forJavaScriptJspAndSkipTemplates() {
            assertThat(scan("js/x.js.jsp", "var m = '<fmt:message key=\"apostrophe\"/>';", french).broken())
                    .containsExactly("js/x.js.jsp:1 apostrophe [oscarResources_fr.properties]");
            assertThat(scan("page.jsp", "<script type=\"text/template\">'<fmt:message key=\"apostrophe\"/>'</script>",
                    french).examined()).isZero();
        }
    }

    /** What one file holds: each broken site ({@code file:line key [bundles]}) and how many messages were in strings. */
    record Scan(List<String> broken, int examined) { }

    /** Finds every raw message inside an open JavaScript string in {@code source} and checks each bundle's text. */
    static Scan scan(String name, String source, Map<String, Properties> bundles) {
        // Mask first, so quotes inside JSP elements, EL or a message's own key attribute cannot be
        // mistaken for script quotes, and so a handler attribute holding a message parses whole.
        StringBuilder masked = new StringBuilder();
        Map<Integer, String> keys = new TreeMap<>();
        Map<Integer, Integer> lines = new TreeMap<>();
        Matcher element = MASKED.matcher(source);
        int copied = 0;
        while (element.find()) {
            masked.append(source, copied, element.start());
            String key = element.group(1) == null ? null : rawMessageKey(element.group(1));
            if (key != null) {
                keys.put(masked.length(), key);
                lines.put(masked.length(), lineOf(source, element.start()));
                masked.append(MESSAGE);
            } else {
                masked.append('X');
            }
            copied = element.end();
        }
        masked.append(source.substring(copied));
        String text = masked.toString();

        Set<String> broken = new LinkedHashSet<>();
        Set<Integer> examined = new LinkedHashSet<>();
        if (name.endsWith(".js.jsp")) {
            check(text, 0, text.length(), (char) 0, keys, lines, bundles, name, broken, examined);
        }
        Matcher script = SCRIPT.matcher(text);
        while (script.find()) {
            Matcher type = SCRIPT_TYPE.matcher(script.group(1));
            if (!type.find() || JAVASCRIPT_TYPES.contains(type.group(1).toLowerCase(java.util.Locale.ROOT))) {
                check(text, script.start(2), script.end(2), (char) 0, keys, lines, bundles, name, broken, examined);
            }
        }
        Matcher handler = EVENT_HANDLER.matcher(text);
        while (handler.find()) {
            check(text, handler.start(2), handler.end(2), handler.group(1).charAt(0), keys, lines, bundles, name,
                    broken, examined);
        }
        return new Scan(new ArrayList<>(broken), examined.size());
    }

    private static void check(String text, int start, int end, char attributeQuote, Map<Integer, String> keys,
            Map<Integer, Integer> lines, Map<String, Properties> bundles, String name, Set<String> broken,
            Set<Integer> examined) {
        for (int at = text.indexOf(MESSAGE, start); at >= 0 && at < end; at = text.indexOf(MESSAGE, at + 1)) {
            int lineStart = Math.max(start, text.lastIndexOf('\n', at - 1) + 1);
            char quote = openQuote(text.substring(lineStart, at));
            if (quote == 0) {
                continue;
            }
            examined.add(at);
            String key = keys.get(at);
            List<String> endsString = new ArrayList<>();
            List<String> endsAttribute = new ArrayList<>();
            for (Map.Entry<String, Properties> bundle : bundles.entrySet()) {
                String value = bundle.getValue().getProperty(key);
                if (value == null) {
                    continue;
                }
                if (attributeQuote != 0) {
                    // HTML has no escapes: the attribute's quote ends it, and a character reference
                    // is decoded before the handler's JavaScript is parsed.
                    if (value.indexOf(attributeQuote) >= 0) {
                        endsAttribute.add(bundle.getKey());
                        continue;
                    }
                    value = decodeCharacterReferences(value);
                }
                if (endsJavaScriptString(value, quote)) {
                    endsString.add(bundle.getKey());
                }
            }
            String site = name + ":" + lines.get(at) + " " + key;
            if (!endsString.isEmpty()) {
                broken.add(site + " " + endsString);
            }
            if (!endsAttribute.isEmpty()) {
                broken.add(site + " " + endsAttribute + " (ends the event-handler attribute)");
            }
        }
    }

    /**
     * The key of a message the tag writes as it is, or {@code null}: a {@code var=} capture writes
     * nothing, another {@code bundle=} cannot be resolved here, and a computed key is not a literal.
     */
    private static String rawMessageKey(String attributes) {
        Map<String, String> values = new TreeMap<>();
        Matcher attribute = ATTRIBUTE.matcher(attributes);
        while (attribute.find()) {
            values.put(attribute.group(1), attribute.group(2) != null ? attribute.group(2) : attribute.group(3));
        }
        String key = values.get("key");
        if (key == null || values.containsKey("var") || values.containsKey("bundle")
                || key.contains("${") || key.contains("#{") || key.contains("<%")) {
            return null;
        }
        return key;
    }

    /** The quote of the JavaScript string open at the end of {@code line}, or 0 when none is. */
    static char openQuote(String line) {
        char quote = 0;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quote != 0) {
                if (c == '\\') {
                    i++;
                } else if (c == quote) {
                    quote = 0;
                }
            } else if (c == '\'' || c == '"' || c == '`') {
                quote = c;
            } else if (c == '/' && i + 1 < line.length() && line.charAt(i + 1) == '/') {
                return 0;   // the rest of the line is a comment
            }
        }
        return quote;
    }

    /**
     * Whether {@code value} ends a JavaScript string delimited by {@code quote}: an unescaped quote,
     * a line break, or a closing script tag. A backslash in a bundle is a deliberate JavaScript escape.
     */
    static boolean endsJavaScriptString(String value, char quote) {
        if (value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0 || CLOSE_SCRIPT.matcher(value).find()) {
            return true;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\\') {
                i++;
            } else if (c == quote) {
                return true;
            }
        }
        return false;
    }

    private static String decodeCharacterReferences(String value) {
        Matcher reference = CHARACTER_REFERENCE.matcher(value);
        StringBuilder decoded = new StringBuilder();
        while (reference.find()) {
            String replacement;
            if (reference.group(3) != null) {
                replacement = "quot".equals(reference.group(3)) ? "\"" : "'";
            } else {
                int codePoint = reference.group(1) != null ? Integer.parseInt(reference.group(1), 16)
                        : Integer.parseInt(reference.group(2));
                replacement = Character.isValidCodePoint(codePoint) ? Character.toString(codePoint) : reference.group();
            }
            reference.appendReplacement(decoded, Matcher.quoteReplacement(replacement));
        }
        reference.appendTail(decoded);
        return decoded.toString();
    }

    private static int lineOf(String source, int offset) {
        int line = 1;
        for (int i = source.indexOf('\n'); i >= 0 && i < offset; i = source.indexOf('\n', i + 1)) {
            line++;
        }
        return line;
    }

    private static boolean isJsp(Path path) {
        String file = path.getFileName().toString();
        return Files.isRegularFile(path) && (file.endsWith(".jsp") || file.endsWith(".jspf"));
    }

    private static Map<String, Properties> loadBundles() throws IOException {
        Map<String, Properties> bundles = new TreeMap<>();
        try (Stream<Path> files = Files.list(RESOURCES_ROOT)) {
            for (Path file : files.filter(f -> BUNDLE_FILE.matcher(f.getFileName().toString()).matches())
                    .sorted().toList()) {
                Properties properties = new Properties();
                // Properties' own parser (escapes, \\uXXXX, continuations); quotes, backslashes and
                // line breaks are ASCII, so the byte encoding it assumes cannot change the verdict.
                try (InputStream in = Files.newInputStream(file)) {
                    properties.load(in);
                }
                bundles.put(file.getFileName().toString(), properties);
            }
        }
        return bundles;
    }

    private static Properties bundle(String... keysAndValues) {
        Properties properties = new Properties();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            properties.setProperty(keysAndValues[i], keysAndValues[i + 1]);
        }
        return properties;
    }

    private static Path resolveProjectPath(Path relativePath) {
        Path current = Path.of(System.getProperty(BASEDIR_PROPERTY, System.getProperty("user.dir")))
                .toAbsolutePath()
                .normalize();
        for (int checkedParents = 0; current != null && checkedParents < 6; checkedParents++) {
            Path candidate = current.resolve(relativePath).normalize();
            if (Files.isDirectory(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Unable to locate " + relativePath + " from "
                + System.getProperty(BASEDIR_PROPERTY, System.getProperty("user.dir")));
    }
}
