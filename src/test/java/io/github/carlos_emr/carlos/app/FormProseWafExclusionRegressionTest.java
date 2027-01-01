/**
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301, USA.
 *
 * CARLOS EMR
 */
package io.github.carlos_emr.carlos.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;


import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Pins the generated per-form WAF exclusions for clinician prose on the encounter forms.
 *
 * <p>{@code REQUEST-901-FORM-PROSE-EXCLUSIONS-BEFORE-CRS.conf} is generated from the form JSPs by
 * {@code scripts/waf/generate-form-prose-exclusions.py}. A hand-maintained list of that size
 * silently sends a newly added form cell back to the front-door 403, so this test re-derives the
 * table from the JSPs with the same rules the generator applies and fails when the committed file
 * and the JSPs disagree. Regenerate, do not hand-edit.
 *
 * <p>The derivation is deliberately duplicated here rather than executed: the build must not
 * depend on a Python interpreter, and a second implementation of the same simple rules is what
 * catches a generator change that quietly widens the exemption.
 *
 * @since 2026-09-11
 */
@Tag("unit")
@Tag("security")
class FormProseWafExclusionRegressionTest {

    private static final Path WEBAPP = resolveProjectPath(Path.of("src", "main", "webapp"));
    private static final Path FORM_DIR = WEBAPP.resolve(Path.of("WEB-INF", "jsp", "form"));
    private static final Path GENERATED = resolveProjectPath(
            Path.of("debian", "assets", "modsecurity", "REQUEST-901-FORM-PROSE-EXCLUSIONS-BEFORE-CRS.conf"));
    private static final Path MAIN_CONF = resolveProjectPath(Path.of("debian", "assets", "modsecurity", "main.conf"));
    private static final Path DEBIAN_RULES = resolveProjectPath(Path.of("debian", "rules"));

    private static final int FIRST_RULE_ID = 1200;
    private static final int LAST_ALLOWED_RULE_ID = 1399;
    /** The six tag families that misread prose; attack-xss stays inspected on every cell. */
    private static final String[] CONTENT_ATTACK_TAGS = {
            "attack-sqli", "attack-rce", "attack-injection-php",
            "attack-protocol", "attack-lfi", "attack-rfi"};

    // Mirrors of the generator's patterns and its tag scanner. Keep them identical.
    private static final Pattern TAG_START = Pattern.compile("<(textarea|input|form)\\b", Pattern.CASE_INSENSITIVE);
    // A field only inside a comment is not submittable, so it must not be exempted: a JSP
    // <%-- --%> is stripped before render and a control in an HTML <!-- --> is never sent.
    // JSP comments go first, so a stray "<!--" inside one is not read as an HTML opener.
    private static final Pattern JSP_COMMENT = Pattern.compile("<%--.*?--%>", Pattern.DOTALL);
    private static final Pattern HTML_COMMENT = Pattern.compile("<!--.*?-->", Pattern.DOTALL);
    private static final Pattern SCRIPT_LINE_COMMENT = Pattern.compile("^\\s*//.*$", Pattern.MULTILINE);
    /** A script that sends the form to another address than that of its tag, as "Print" does. */
    private static final Pattern ACTION_ASSIGN = Pattern.compile("\\.action[ \\t]*=(?!=)[ \\t]*([^;\\n]*)");
    private static final Pattern ACTION_ROUTE = Pattern.compile(
            "([\"'])(?:[^\"'\\n]*/)?(form/[A-Za-z0-9_]+)(?:\\?|\\1\\s*(?:$|[\"}]))");
    /** The other ways to give a form or a button an address. None of the forms needs one. */
    private static final Pattern OTHER_ACTION = Pattern.compile(
            "(?:(?:setAttribute|attr|prop)\\(\\s*[\"']action[\"']\\s*,|\\[\\s*[\"']action[\"']\\s*\\]\\s*=(?!=)|"
                    + "\\.formAction\\s*=(?!=)|\\sformaction\\s*=\\s*[\"'])[^\\n]*", Pattern.CASE_INSENSITIVE);
    private static final Pattern VARIABLE = Pattern.compile("[A-Za-z_$][\\w$]*");
    private static final Pattern OWN_ACTION = Pattern.compile("[\\w.$\\[\\]()\"']+\\.action");
    // Matches src attributes without overlapping quantifiers; scriptPath() extracts the .js path linearly.
    private static final Pattern SCRIPT_SRC = Pattern.compile(
            "\\bsrc\\s*=\\s*(?:\"([^\"\\n]*)\"|'([^'\\n]*)')");
    /**
     * Addresses that a script puts together or that stand on a button, read by hand. Each is the address that saves the
     * form. {@code formselect.jsp} is no form of a patient: it sends the names of the forms that are ticked, and no text.
     */
    private static final Map<String, Map<String, String>> SAVE_ADDRESSES = Map.of(
            "WEB-INF/jsp/form/formselect.jsp", Map.of(
                    "formaction=\"${pageContext.request.contextPath}/form/ShowForms\"", "",
                    "formaction=\"${pageContext.request.contextPath}/form/HideForms\"", "",
                    "formaction=\"${pageContext.request.contextPath}/form/MoveFormsUp\"", "",
                    "formaction=\"${pageContext.request.contextPath}/form/MoveFormsDown\"", "",
                    "button.formAction", ""),
            "WEB-INF/jsp/form/pharmaForms/formBPMH.jsp", Map.of(
                    "formaction=\"${pageContext.request.contextPath}/formBPMHPrint\"><fmt:message key=\"colcamex.formBPMH.print\"/></button>", "",
                    "formaction=\"${pageContext.request.contextPath}/formBPMHSave\"><fmt:message key=\"colcamex.formBPMH.save\"/></button>", "",
                    "formaction=\"${pageContext.request.contextPath}/formBPMHReview\" formnovalidate><fmt:message key=\"colcamex.formBPMH.review.retry\"/></button>", ""),
            "WEB-INF/jsp/form/formlabreq07.jsp", Map.of("\"${formAction}\"", "/carlos/form/SaveFormAndPrint"),
            "js/formBCAR2020Record.js", Map.of(
                    "bcarFormAction()", "",
                    "bcarFormAction().replace(/BCAR2020Save$/, 'BCAR2020SaveAndExit')", "/carlos/form/BCAR2020SaveAndExit",
                    "bcarFormAction().replace(/BCAR2020Save$/, 'BCAR2020Print')", "/carlos/form/BCAR2020Print"));
    private static final String[] EMBEDDED_TAGS = {"<carlos:encode", "<fmt:message"};
    // An attribute name starts only after a non-name character (the tag's attribute text
    // begins with whitespace), so each name character is scanned once even when no "=" follows.
    private static final Pattern ATTR = Pattern.compile(
            "(?:^|[^a-zA-Z_:-])([a-zA-Z_:-]++)\\s*=\\s*(\"([^\"]*)\"|'([^']*)')", Pattern.DOTALL);
    private static final Pattern DYNAMIC = Pattern.compile("<%|\\$\\{");
    private static final Pattern LITERAL_TARGET = Pattern.compile("^[A-Za-z0-9_.\\-]+$");
    private static final Pattern FORM_CLASS_ASSIGN = Pattern.compile(
            "^\\s*String\\s+formClass\\s*=\\s*\"([^\"]+)\"", Pattern.MULTILINE);
    private static final Pattern INCLUDE = Pattern.compile(
            "<jsp:include\\s+page\\s*=\\s*[\"']([^\"']+)[\"']|<%@\\s*include\\s+file\\s*=\\s*[\"']([^\"']+)[\"']",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern ROUTE = Pattern.compile("/form/[A-Za-z0-9_]+");
    private static final Pattern PROSE_INPUT_NAME = Pattern.compile(
            "comment|note|observ|remark|plan|reason|detail|finding|history|hx|(?:^|[^a-z])other|(?-i:Other)|desc|explain|"
                    + "concern|summary|text|assess|impression|recommend|complaint|diagnos|problem|allerg|"
                    + "medic|social|family|advice|counsel|consider", Pattern.CASE_INSENSITIVE);
    private static final Pattern NOT_PROSE_INPUT_NAME = Pattern.compile(
            "date|time|dob|phone|fax|postal|hin\\b|_no$|no$|id$|num$|code|weight|height|\\bbp\\b|"
                    + "dose|units?$|qty|quantity|score|total|count", Pattern.CASE_INSENSITIVE);

    @Test
    @DisplayName("should retain WAF inspection for mother identity and measurement fields")
    void shouldBoundOtherToken_whenClassifyingNarrativeFields() {
        for (String field : List.of("motherSurname", "motherFirstname", "motherVC", "motherAddress",
                "motherCity", "motherProvince", "motherStature", "brotherName")) {
            assertThat(PROSE_INPUT_NAME.matcher(field).find()).as(field).isFalse();
        }
        for (String field : List.of("other", "otherSymptoms", "p1_other", "symptomOther", "p1OtherText")) {
            assertThat(PROSE_INPUT_NAME.matcher(field).find()).as(field).isTrue();
        }
    }

    @Test
    @DisplayName("should preserve field names after embedded fmt:message attributes in start tags")
    void shouldPreserveFieldName_whenEmbeddedFmtMessagePrecedesNameAttribute() {
        String jsp = "<textarea id=\"p1_pConcern2w\" aria-label=\"<fmt:message key='form.parentalConcerns'/> 2w\" "
                + "name=\"p1_pConcern2w\"></textarea>\n"
                + "<input type=\"text\" placeholder=\"<fmt:message key='form.placeholder'/>\" name=\"t_obHistoryPresentHealth1\"/>";
        List<String[]> tags = findTags(jsp);
        assertThat(tags).hasSize(2);
        assertThat(attrs(tags.get(0)[1])).containsEntry("name", "p1_pConcern2w");
        assertThat(attrs(tags.get(1)[1])).containsEntry("name", "t_obHistoryPresentHealth1");
    }

    /** What one JSP contributes: its save route, the routes its scripts set, form_class, prose cell names, and includes. */
    private static final class PageInfo {
        String route;
        String formClass;
        boolean hasForm;
        final Set<String> scripted = new LinkedHashSet<>();
        final List<String> names = new ArrayList<>();
        final List<String> includes = new ArrayList<>();
    }

    /** Where the cells of a page are posted: the route that saves them, and the others that a script of the page sets. */
    private record Posting(String route, String formClass, List<String> others) { }

    @ParameterizedTest
    @ValueSource(strings = {
            "form.action = target;",
            "var target = '/form/createpdf'; form.action = target;",
            "var target = form.action; target = '/form/createpdf'; form.action = target;",
            "form.action = '/form/' + kind;",
            "form.action = '/form/form' + kind;",
            "form.action = printAddress();",
            "form.action = '/other/address';",
            "form.setAttribute('action', '/form/createpdf');",
            "form['action'] = '/form/createpdf';",
            "$('#form').attr('action', '/form/createpdf');",
            "button.formAction = '/form/createpdf';",
            "<button type=\"submit\" formaction=\"/form/createpdf\">"})
    @DisplayName("should name the page when a script sends the form to an address that cannot be read")
    void shouldNameThePage_forAnAddressThatCannotBeRead(String script) {
        assertThatIllegalStateException().isThrownBy(() -> scriptedRoutes("<script>\n" + script + "\n</script>", "pages/formX.jsp"))
                .withMessageContaining("pages/formX.jsp");
    }

    @Test
    @DisplayName("should follow a print button to the route its script sets, also inside an HTML comment")
    void shouldFindOtherRoutes_forActionsThatAScriptSets() {
        assertThat(scriptedRoutes("""
                <%-- document.forms[0].action = "<%= request.getContextPath() %>/form/removed"; --%>
                <script><!--
                document.forms[0].action = "<%= request.getContextPath() %>/form/createpdf?__title=A&__template=b";
                document.forms[0].action = '/<%=project_home%>/form/formname';
                form.action="form/formname?__title=B";
                // form.action = "/form/unused";
                var mainAction = "";
                mainAction = document.forms[0].action;
                if (mainAction != "") { form.action = mainAction; }
                if (form.action == other) { stay(); }
                // --></script>
                <input type="button" onclick="this.form.action='/form/onclick'">
                """, "form.jsp")).containsExactly("/carlos/form/createpdf", "/carlos/form/formname", "/carlos/form/onclick");
    }

    @Test
    @DisplayName("should read the script files that a page loads")
    void shouldFindScriptFiles_forTheSourcesOfAPage() {
        assertThat(scriptFiles("""
                <script src="<%= request.getContextPath() %>/form/formScripts.js"></script>
                <script type="text/javascript" src='${pageContext.request.contextPath}/js/global.js?v=2'></script>
                <%-- <script src="/js/formTicks.js"></script> --%>
                <script src="https://example.org/js/elsewhere.js"></script>
                """)).containsExactly("form/formScripts.js", "js/global.js");
    }

    @Test
    @DisplayName("the generated form exclusions should match what the form JSPs contain")
    void shouldMatchFormJsps_forGeneratedExclusions() throws IOException {
        Map<String, PageInfo> infos = analyseAll();
        Map<List<String>, List<String>> groups = group(infos);

        String expected = render(groups);
        String actual = Files.readAllLines(GENERATED, StandardCharsets.UTF_8).stream()
                .filter(line -> !line.isBlank() && !line.startsWith("#"))
                .collect(Collectors.joining("\n"));

        assertThat(groups).as("at least the well-known forms are covered")
                .containsKeys(List.of("/carlos/form/SaveForm", "PalliativeCare"),
                        List.of("/carlos/form/SaveForm", "DischargeSummary"),
                        List.of("/carlos/form/SaveFormAndClose", "DischargeSummary"),
                        List.of("/carlos/form/SaveFormAndPrint", "LabReq07"),
                        List.of("/carlos/form/BCAR2020Save", ""),
                        List.of("/carlos/form/BCAR2020SaveAndExit", ""),
                        List.of("/carlos/form/BCAR2020Print", ""),
                        List.of("/carlos/form/createpdf", "BCAR"),
                        List.of("/carlos/form/formmhreferralprint", "MentalHealth"));
        assertThat(groups).as("a form that prints in the browser sends its text to no print address")
                .doesNotContainKey(List.of("/carlos/form/createpdf", "DischargeSummary"));
        assertThat(actual)
                .as("REQUEST-901-FORM-PROSE-EXCLUSIONS-BEFORE-CRS.conf is stale: run "
                        + "python3 scripts/waf/generate-form-prose-exclusions.py")
                .isEqualTo(expected);
    }

    @Test
    @DisplayName("the generated file should say it is generated and stay within its id range")
    void shouldStayGeneratedAndBounded_forFormExclusions() throws IOException {
        String file = Files.readString(GENERATED, StandardCharsets.UTF_8);
        assertThat(file).contains("GENERATED FILE").contains("generate-form-prose-exclusions.py");
        Matcher ids = Pattern.compile("\"id:(\\d+),phase:[12],pass,nolog,chain\"").matcher(file);
        int count = 0;
        while (ids.find()) {
            int id = Integer.parseInt(ids.group(1));
            assertThat(id).isBetween(FIRST_RULE_ID, LAST_ALLOWED_RULE_ID);
            count++;
        }
        assertThat(count).isGreaterThan(30);
        // Per-argument literal ctl targets only (regex selectors are reserved for exact case-sensitive gate rules).
        assertThat(file)
                .doesNotContain("ctl:ruleRemoveById=")
                .doesNotContain("ctl:ruleRemoveByTag=")
                .doesNotContain(";ARGS,")
                .doesNotContain(";ARGS\"")
                .doesNotContain(";ARGS:/")
                // The XSS layer stays on every form cell; legacy form views render stored text raw.
                .doesNotContain("attack-xss");
    }

    @Test
    @DisplayName("the generated file should be installed and included by the package")
    void shouldBeWiredIntoThePackage_forFormExclusions() throws IOException {
        String mainConf = Files.readString(MAIN_CONF, StandardCharsets.UTF_8);
        String rules = Files.readString(DEBIAN_RULES, StandardCharsets.UTF_8);
        int before = mainConf.indexOf("REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf");
        int forms = mainConf.indexOf("Include /etc/carlos-emr/modsecurity/REQUEST-901-FORM-PROSE-EXCLUSIONS-BEFORE-CRS.conf");
        int crs = mainConf.indexOf("Include /usr/share/modsecurity-crs/rules/*.conf");
        assertThat(forms).as("main.conf includes the form exclusions").isGreaterThan(before);
        assertThat(crs).as("form exclusions load before the CRS rules").isGreaterThan(forms);
        assertThat(rules).contains("REQUEST-901-FORM-PROSE-EXCLUSIONS-BEFORE-CRS.conf");
    }

    // ---- derivation (mirror of the generator) -----------------------------------------------

    private static Map<String, PageInfo> analyseAll() throws IOException {
        Map<String, PageInfo> infos = new TreeMap<>();
        // Walk the subdirectories (pharmaForms/) as the generator does, keyed by the path
        // under the form directory, so a nested page cannot hide from the mirror.
        try (Stream<Path> files = Files.walk(FORM_DIR)) {
            for (Path file : files.filter(p -> p.getFileName().toString().endsWith(".jsp")).sorted().toList()) {
                String key = FORM_DIR.relativize(file).toString().replace('\\', '/');
                infos.put(key, analyse(file, key));
            }
        }
        return infos;
    }

    private static PageInfo analyse(Path file, String pageKey) throws IOException {
        String source = new String(Files.readAllBytes(file), StandardCharsets.UTF_8).replace("\r\n", "\n");
        String text = HTML_COMMENT.matcher(JSP_COMMENT.matcher(source).replaceAll(" ")).replaceAll(" ");
        PageInfo info = new PageInfo();
        info.scripted.addAll(scriptedRoutes(source, "WEB-INF/jsp/form/" + pageKey));
        for (String name : scriptFiles(source)) {
            info.scripted.addAll(scriptedRoutes(new String(Files.readAllBytes(WEBAPP.resolve(name)), StandardCharsets.UTF_8), name));
        }
        Matcher inc = INCLUDE.matcher(text);
        while (inc.find()) {
            info.includes.add(includeKey(pageKey, inc.group(inc.group(1) != null ? 1 : 2)));
        }
        for (String[] tag : findTags(text)) {
            String kind = tag[0];
            Map<String, String> attrs = attrs(tag[1]);
            if (kind.equals("form")) {
                info.hasForm = true;
                Matcher route = ROUTE.matcher(attrs.getOrDefault("action", ""));
                if (route.find() && info.route == null) {
                    info.route = "/carlos" + route.group();
                }
                continue;
            }
            String name = attrs.get("name");
            if (name == null) {
                continue;
            }
            if (kind.equals("input")) {
                String type = attrs.getOrDefault("type", "").toLowerCase();
                if (type.equals("hidden") && name.equals("form_class")) {
                    String value = attrs.getOrDefault("value", "");
                    if (DYNAMIC.matcher(value).find()) {
                        Matcher assign = FORM_CLASS_ASSIGN.matcher(text);
                        info.formClass = assign.find() ? assign.group(1) : null;
                    } else {
                        info.formClass = value;
                    }
                    continue;
                }
                if (!type.equals("text") || !PROSE_INPUT_NAME.matcher(name).find()
                        || NOT_PROSE_INPUT_NAME.matcher(name).find()) {
                    continue;
                }
            }
            if (DYNAMIC.matcher(name).find() || !LITERAL_TARGET.matcher(name).matches()) {
                continue;
            }
            if (!info.names.contains(name)) {
                info.names.add(name);
            }
        }
        return info;
    }

    /**
     * The routes that the scripts of a file set as the action of its form. A browser runs a script
     * that is wrapped in an HTML comment, so only JSP comments and commented script lines are left out.
     *
     * @param name path of the file under {@code src/main/webapp}
     * @throws IllegalStateException if an address cannot be read: its rule would be missing without a word
     */
    private static List<String> scriptedRoutes(String source, String name) {
        String script = SCRIPT_LINE_COMMENT.matcher(JSP_COMMENT.matcher(source).replaceAll(" ")).replaceAll(" ");
        Map<String, String> readByHand = SAVE_ADDRESSES.getOrDefault(name, Map.of());
        List<String> unread = new ArrayList<>();
        Set<String> routes = new LinkedHashSet<>();
        Matcher other = OTHER_ACTION.matcher(script);
        while (other.find()) {
            String found = other.group().strip();
            if (!readByHand.containsKey(found)) {
                unread.add(found);
            } else if (!readByHand.get(found).isEmpty()) {
                routes.add(readByHand.get(found));
            }
        }
        for (String value : ACTION_ASSIGN.matcher(script).results().map(found -> found.group(1).strip()).toList()) {
            Matcher route = ACTION_ROUTE.matcher(value);
            if (route.lookingAt()) {
                routes.add("/carlos/" + route.group(2));
            } else if (readByHand.containsKey(value)) {
                if (!readByHand.get(value).isEmpty()) {
                    routes.add(readByHand.get(value));
                }
            } else if (!putsBack(script, value)) {
                unread.add(value);
            }
        }
        if (!unread.isEmpty()) {
            throw new IllegalStateException(name + " sends the form to an address that cannot be read: " + unread);
        }
        return List.copyOf(routes);
    }

    /** Whether the value is a variable that never holds anything but the form's own address, or nothing yet. */
    private static boolean putsBack(String script, String value) {
        if (!VARIABLE.matcher(value).matches()) {
            return false;
        }
        List<String> held = Pattern.compile("(?:^|[;{}(,]|\\b(?:var|let|const)\\b)[ \\t]*" + Pattern.quote(value)
                        + "[ \\t]*=(?!=)[ \\t]*([^;\\n]*)", Pattern.MULTILINE)
                .matcher(script).results().map(found -> found.group(1).strip()).toList();
        return !held.isEmpty() && held.stream()
                .allMatch(address -> address.equals("\"\"") || address.equals("''") || OWN_ACTION.matcher(address).matches());
    }

    /** The script files that a page loads, as paths under the web root; one of a jar or of another host is not there. */
    private static List<String> scriptFiles(String source) {
        return SCRIPT_SRC.matcher(JSP_COMMENT.matcher(source).replaceAll(" ")).results()
                .map(FormProseWafExclusionRegressionTest::scriptPath)
                .filter(Objects::nonNull).distinct()
                .filter(name -> Files.isRegularFile(WEBAPP.resolve(name))).toList();
    }

    /** Extracts a relative {@code .js} path ending at the value's end or query string, or {@code null}. */
    private static String scriptPath(MatchResult found) {
        String value = found.group(1) != null ? found.group(1) : found.group(2);
        for (int ext = value.indexOf(".js"); ext >= 0; ext = value.indexOf(".js", ext + 3)) {
            int end = ext + 3;
            if (end < value.length() && value.charAt(end) != '?') {
                continue;
            }
            int start = ext;
            while (start > 0 && isScriptPathChar(value.charAt(start - 1))) {
                start--;
            }
            if (start == ext) {
                continue;
            }
            while (start < end && value.charAt(start) == '/') {
                start++;
            }
            return value.substring(start, end);
        }
        return null;
    }

    private static boolean isScriptPathChar(char ch) {
        return (ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z') || (ch >= '0' && ch <= '9')
                || ch == '_' || ch == '.' || ch == '/' || ch == '-';
    }

    /**
     * (kind, attribute text) of every textarea/input/form start tag, in document order. A
     * scriptlet or an embedded self-closing JSP tag ({@code <carlos:encode .../>},
     * {@code <fmt:message .../>}) inside the attribute list is stepped over whole, so the '>'
     * that ends the tag is the first one outside them; any other '<' is an ordinary character.
     * A tag with no closing '>' is skipped and the scan resumes after its name. A hand-written
     * scan, like the generator's: the alternation a single regex needs backtracks super-linearly.
     */
    private static List<String[]> findTags(String text) {
        List<String[]> found = new ArrayList<>();
        int n = text.length();
        int i = 0;
        Matcher m = TAG_START.matcher(text);
        while (m.find(i)) {
            int j = m.end();
            int end = -1;
            while (j < n) {
                char c = text.charAt(j);
                if (c == '>') {
                    end = j;
                    break;
                }
                if (text.startsWith("<%", j)) {
                    int k = text.indexOf("%>", j + 2);
                    if (k < 0) {
                        break;
                    }
                    j = k + 2;
                } else {
                    int afterEmbedded = -1;
                    for (String embeddedTag : EMBEDDED_TAGS) {
                        if (text.regionMatches(true, j, embeddedTag, 0, embeddedTag.length())) {
                            afterEmbedded = skipEmbeddedTag(text, j, embeddedTag);
                            break;
                        }
                    }
                    j = afterEmbedded > 0 ? afterEmbedded : j + 1;
                }
            }
            if (end < 0) {
                i = m.end();
                continue;
            }
            found.add(new String[] {m.group(1).toLowerCase(), text.substring(m.end(), end)});
            i = end + 1;
        }
        return found;
    }

    /**
     * Index just past the "/>" of an embedded self-closing JSP tag opening at start, or -1 when
     * the tag does not close that way: its body may hold a scriptlet, but no other '<' and no
     * '>' before "/>".
     */
    private static int skipEmbeddedTag(String text, int start, String embeddedTag) {
        int j = start + embeddedTag.length();
        int n = text.length();
        if (j < n && (Character.isLetterOrDigit(text.charAt(j)) || text.charAt(j) == '_')) {
            return -1;
        }
        while (j < n) {
            if (text.startsWith("<%", j)) {
                int k = text.indexOf("%>", j + 2);
                if (k < 0) {
                    return -1;
                }
                j = k + 2;
            } else if (text.charAt(j) == '>') {
                return text.charAt(j - 1) == '/' ? j + 1 : -1;
            } else if (text.charAt(j) == '<') {
                return -1;
            } else {
                j++;
            }
        }
        return -1;
    }

    /**
     * The key an included page is analysed under: its path under the form directory, resolved
     * against the including page's own directory (an absolute /WEB-INF/jsp/form/... target from
     * that root), so a nested page and its includer agree.
     */
    private static String includeKey(String pageKey, String target) {
        String prefix = "/WEB-INF/jsp/form/";
        if (target.startsWith(prefix)) {
            return Path.of(target.substring(prefix.length())).normalize().toString().replace('\\', '/');
        }
        if (target.startsWith("/")) {
            return Path.of(target).getFileName().toString();
        }
        Path dir = Path.of(pageKey).getParent();
        Path resolved = dir == null ? Path.of(target) : dir.resolve(target);
        return resolved.normalize().toString().replace('\\', '/');
    }

    private static Map<String, String> attrs(String raw) {
        Map<String, String> out = new LinkedHashMap<>();
        Matcher m = ATTR.matcher(raw);
        while (m.find()) {
            out.put(m.group(1).toLowerCase(), m.group(m.group(3) != null ? 3 : 4));
        }
        return out;
    }

    private static Posting resolve(String file, Map<String, PageInfo> infos, Map<String, String> includers, int depth) {
        PageInfo info = infos.get(file);
        if (info.route != null) {
            String formClass = info.formClass;
            Set<String> scripted = new LinkedHashSet<>(info.scripted);
            for (PageInfo page : info.includes.stream().filter(infos::containsKey).map(infos::get).toList()) {
                formClass = formClass == null ? page.formClass : formClass;
                scripted.addAll(page.scripted);
            }
            scripted.remove(info.route);
            return new Posting(info.route, formClass == null ? "" : formClass, List.copyOf(scripted));
        }
        if (!info.hasForm && includers.containsKey(file) && depth < 5) {
            return resolve(includers.get(file), infos, includers, depth + 1);
        }
        return new Posting(null, "", List.of());
    }

    /** Groups keyed by [route, formClass-or-empty], sorted like the generator sorts them: the save routes first. */
    private static Map<List<String>, List<String>> group(Map<String, PageInfo> infos) {
        Map<String, String> includers = new LinkedHashMap<>();
        for (Map.Entry<String, PageInfo> e : infos.entrySet()) {
            for (String page : e.getValue().includes) {
                if (infos.containsKey(page) && infos.get(page).route == null) {
                    includers.put(page, e.getKey());
                }
            }
        }
        Map<List<String>, List<String>> groups = new LinkedHashMap<>();
        Set<List<String>> saves = new HashSet<>();
        for (Map.Entry<String, PageInfo> e : infos.entrySet()) {
            if (e.getValue().names.isEmpty()) {
                continue;
            }
            Posting posting = resolve(e.getKey(), infos, includers, 0);
            if (posting.route() == null) {
                continue;
            }
            saves.add(List.of(posting.route(), posting.formClass()));
            List<String> targets = new ArrayList<>();
            targets.add(posting.route());
            targets.addAll(posting.others());
            if (targets.contains("/carlos/form/SaveForm") && !targets.contains("/carlos/form/AutosaveForm")) {
                targets.add("/carlos/form/AutosaveForm");
            }
            for (String route : targets) {
                List<String> names = groups.computeIfAbsent(List.of(route, posting.formClass()), k -> new ArrayList<>());
                e.getValue().names.stream().filter(name -> !names.contains(name)).forEach(names::add);
            }
        }
        Map<List<String>, List<String>> sorted = new LinkedHashMap<>();
        groups.keySet().stream()
                .sorted(Comparator.comparing((List<String> key) -> !saves.contains(key))
                        .thenComparing(key -> key.get(0)).thenComparing(key -> key.get(1)))
                .forEach(key -> sorted.put(key, groups.get(key)));
        return sorted;
    }

    private static String render(Map<List<String>, List<String>> groups) {
        StringBuilder out = new StringBuilder();
        Map<List<String>, List<String>> merged = new LinkedHashMap<>();
        Map<List<String>, List<String>> namesByKey = new LinkedHashMap<>();
        Map<List<String>, Boolean> isFormRoute = new LinkedHashMap<>();
        for (Map.Entry<List<String>, List<String>> e : groups.entrySet()) {
            String route = e.getKey().get(0);
            String formClass = e.getKey().get(1);
            List<String> names = e.getValue();
            if (route.startsWith("/carlos/form/")) {
                List<String> key = new ArrayList<>();
                key.add(formClass);
                key.addAll(names);
                merged.computeIfAbsent(key, k -> new ArrayList<>()).add(route.substring("/carlos/form/".length()));
                namesByKey.putIfAbsent(key, names);
                isFormRoute.putIfAbsent(key, Boolean.TRUE);
            } else {
                List<String> key = new ArrayList<>();
                key.add(formClass);
                key.add("\0" + route);
                key.addAll(names);
                merged.computeIfAbsent(key, k -> new ArrayList<>()).add(route);
                namesByKey.putIfAbsent(key, names);
                isFormRoute.putIfAbsent(key, Boolean.FALSE);
            }
        }
        int ruleId = FIRST_RULE_ID;
        for (Map.Entry<List<String>, List<String>> e : merged.entrySet()) {
            String formClass = e.getKey().get(0);
            List<String> targets = e.getValue();
            String routeRegex = Boolean.TRUE.equals(isFormRoute.get(e.getKey()))
                    ? (targets.size() > 1 ? "/carlos/form/(?:" + String.join("|", targets) + ")" : "/carlos/form/" + targets.get(0))
                    : targets.get(0);
            boolean keyed = !formClass.isEmpty();
            int phase = keyed ? 2 : 1;
            out.append("SecRule REQUEST_URI \"@rx ^").append(routeRegex).append("(?:[;?]|$)\" \\\n")
                    .append("    \"id:").append(ruleId).append(",phase:").append(phase).append(",pass,nolog,chain\"\n")
                    .append("    SecRule REQUEST_METHOD \"@streq POST\" \\\n");
            String indent = keyed ? "            " : "        ";
            if (keyed) {
                out.append("        \"t:none,chain\"\n")
                        .append("        SecRule &ARGS:form_class \"@eq 1\" \"t:none,chain\"\n")
                        .append("        SecRule ARGS:/\\A(?-i:form_class)\\z/ \"@streq ").append(formClass).append("\" \\\n");
            }
            out.append(indent).append("\"t:none,\\\n");
            List<String> ctl = new ArrayList<>();
            for (String name : namesByKey.get(e.getKey())) {
                for (String tag : CONTENT_ATTACK_TAGS) {
                    ctl.add(indent + "ctl:ruleRemoveTargetByTag=" + tag + ";ARGS:" + name);
                }
            }
            for (int i = 0; i < ctl.size(); i++) {
                out.append(ctl.get(i)).append(i < ctl.size() - 1 ? ",\\\n" : "\"\n");
            }
            ruleId++;
        }
        return out.toString().stripTrailing();
    }

    private static Path resolveProjectPath(Path relativePath) {
        Path current = Path.of("").toAbsolutePath();
        while (current != null) {
            Path candidate = current.resolve(relativePath);
            if (Files.exists(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Could not resolve " + relativePath);
    }
}
