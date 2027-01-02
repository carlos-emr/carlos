/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.bind.annotation.RequestMapping;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Holds the operations that a parameter chose until December 2026 and that have an address of their own now:
 * {@code /admin/ManageClinic?method=update} is {@code /admin/ManageClinicUpdate}. A page, a script, a document or a rule
 * of the firewall that still means the old form fails here and not at a clinic.
 *
 * <p>The columns of the table: the old address, the parameter with the value that chose the operation, the address of
 * the operation, {@code kept} when the old form still answers (an installed eForm, another system or a stored address
 * uses it) or {@code -}, and what the firewall needs: {@code -} when no rule names the old address, {@code same} when its
 * rules name the new address as well, {@code rules 1099 and 1115} when these have to name it, otherwise the reason why this
 * operation needs none of them. An address that nobody answers any more has no rules to compare with: its rows give the
 * numbers.</p>
 *
 * @since 2026-12-29
 */
@Tag("unit")
@Tag("contract")
@DisplayName("Operations with an address of their own")
class MovedOperationsUnitTest {

    private static final Path TABLE = Path.of("src/test/resources/mvc/moved-operations.tsv");
    private static final Path MIGRATION = Path.of("docs/spring-mvc-migration.md");
    private static final String FORWARD = "forward:";
    /** They read the parameters themselves: a page of an older version gets the JSON that tells its user to load it again. */
    private static final Set<String> TELLING_AN_OUTDATED_PAGE = Set.of("/form/cdsExportStatus", "/form/cdsImportStatus",
            "/form/cdsUpload");

    /** What can hold an address. */
    private static final List<String> TEXTS = List.of("src/main/java", "src/main/resources", "src/main/webapp", "scripts",
            "docs", "debian", ".devcontainer", "CLAUDE.md", "GEMINI.md", "README.md");
    private static final Pattern TEXT_FILE = Pattern.compile(".*\\.(?:java|jsp|jspf|js|mjs|html|xml|properties|md|conf|py|sh|json|tsv|txt)");
    /** The table of the move itself and texts that tell what was. */
    private static final Pattern HISTORY = Pattern.compile("docs/(?:spring-mvc-migration\\.md|plans/|superpowers/|legal/|security/cleanroom/"
            + "|release-notes-|ui-tests/(?:deb-install-validation|app-findings-log|issue-|playwright-coverage-plan|release-)"
            + "|testing/release-).*|scripts/(?:coverage|ci/cleanroom)/.*");

    /** An address and its parameters. links() looks for the "?" itself and isRun() knows the characters before it: change them together. */
    private static final Pattern LINK = Pattern.compile("([\\w./-]*+(?<=\\w))\\?((?:<%=.*?%>|\\$\\{[^}]*+}|[^\\s\"'`<>\\\\)$]++|\\$)*+)");
    private static final Pattern LEFT_OUT = Pattern.compile("<%--.*?--%>|<!--.*?-->|<%=.*?%>|\\$\\{[^}]*}|<c:url[^>]*/>|<carlos:encode[^>]*/>", Pattern.DOTALL);
    private static final Pattern FORM = Pattern.compile("<form\\b[^>]*?\\baction\\s*=\\s*([\"'])(.*?)\\1[^>]*>(.*?)</form>",
            Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    /** How far an address and the parameter of the same call can lie apart in a script. */
    private static final int CALL = 400;

    private static final Path FIREWALL = Path.of("debian/assets/modsecurity");
    private static final Pattern RULE = Pattern.compile("REQUEST_(?:URI|FILENAME) \"@(rx|streq|beginsWith) ");
    private static final Pattern RULE_NUMBER = Pattern.compile("\\b\\d{4,5}\\b");

    private record Moved(String old, String parameter, String value, String address, boolean kept, String firewall) {

        static Moved read(String line) {
            String[] cell = line.split("\t", -1);
            assertThat(cell).as(line).hasSize(5);
            String[] chosen = cell[1].split("=", 2);
            assertThat(chosen).as(line).hasSize(2);
            assertThat(cell[3]).as(line).isIn("kept", "-");
            assertThat(cell[4]).as(line).isNotBlank();
            return new Moved(cell[0], chosen[0], chosen[1], cell[2], cell[3].equals("kept"), cell[4]);
        }

        /** Whether a written address can mean the old one; relative links leave out its beginning. */
        boolean isMeantBy(String written) {
            String path = compiled("^(?:\\.{0,2}/)*(?:carlos/)?").matcher(written).replaceFirst("");
            return !path.isEmpty() && ("/" + old.substring(1)).endsWith("/" + path);
        }

        boolean isChosenIn(String query) {
            return compiled("(?:^|[&;?])" + Pattern.quote(parameter + "=" + value) + "(?![\\w-])").matcher(query).find();
        }

        @Override
        public String toString() {
            return old + "?" + parameter + "=" + value;
        }
    }

    @Test
    void shouldAnswer_atTheAddressOfTheOperation() throws IOException {
        List<Moved> rows = table();

        assertThat(rows).extracting(Moved::toString).doesNotHaveDuplicates().isSorted();
        assertThat(rows).allSatisfy(row -> {
            assertThat(PageRoutes.has(row.address())).as("a handler for %s", row.address()).isTrue();
            assertThat(row.address()).isNotEqualTo(row.old());
            if (drawsPage(row.address())) {
                assertThat(directory(row.address())).as("links in the pages are relative").isEqualTo(directory(row.old()));
            }
        });
    }

    /** An address that keeps some of its old forms for others reads the parameter itself; its own test holds what it refuses. */
    @Test
    void shouldRefuseTheParameter_atTheOldAddress() throws IOException {
        Set<String> reading = table().stream().filter(Moved::kept).map(Moved::old).collect(Collectors.toSet());
        reading.addAll(TELLING_AN_OUTDATED_PAGE);

        assertThat(table().stream().filter(row -> !reading.contains(row.old()) && PageRoutes.has(row.old()))).allSatisfy(row ->
                assertThat(mappings(row.old())).as(row.toString()).isNotEmpty().allSatisfy(mapping ->
                        assertThat(mapping.params()).containsAnyOf("!" + row.parameter(), row.parameter() + "!=" + row.value())));
    }

    /**
     * Whoever still sends a refused parameter finds here what to send instead. The new address of an operation can refuse the
     * old parameter as well, so that a page that still sends it stores nothing.
     */
    @Test
    void shouldListTheOperation_forEachRefusedParameter() throws IOException {
        List<Moved> rows = table();
        Set<String> unlisted = new TreeSet<>();
        int refusals = 0;
        for (String address : PageRoutes.all().stream().map(route -> route.address()).distinct().toList()) {
            for (RequestMapping mapping : mappings(address)) {
                for (String refused : mapping.params()) {
                    // "!name" refuses every value, "name!=value" that one.
                    String[] named = refused.startsWith("!") ? new String[] {refused.substring(1)} : refused.split("!=", 2);
                    refusals++;
                    if (rows.stream().noneMatch(row -> (row.old().equals(address) || row.address().equals(address))
                            && row.parameter().equals(named[0])
                            && (named.length == 1 || row.value().equals(named[1])))) {
                        unlisted.add(address + " " + refused);
                    }
                }
            }
        }

        assertThat(refusals).isPositive();
        assertThat(unlisted).isEmpty();
    }

    @Test
    void shouldPassOnToTheOperation_whereTheOldFormIsKept() throws IOException {
        assertThat(table().stream().filter(Moved::kept)).allSatisfy(row ->
                assertThat(PageRoutes.all().stream().filter(route -> route.address().equals(row.old()))
                        .flatMap(route -> route.targets().stream()).map(target -> target.replaceFirst("\\?.*", "")))
                        .as(row.toString()).contains(FORWARD + row.address()));
    }

    /** What an administrator reads about an address that is gone and had no operation that moved. */
    @Test
    void shouldAnswer_atTheAddressToUseInsteadOfAGoneOne() throws IOException {
        String text = Files.readString(MIGRATION);
        String section = text.substring(text.indexOf("### Addresses that go"), text.indexOf("## Differences"));
        List<String[]> rows = section.lines().filter(line -> line.startsWith("| `/")).map(line -> line.split("\\|")).toList();

        assertThat(rows).isNotEmpty().allSatisfy(row -> {
            assertThat(addresses(row[1])).hasSize(1).noneMatch(PageRoutes::has);
            assertThat(addresses(row[2])).as("instead of %s", row[1]).allMatch(PageRoutes::has);
        });
        assertThat(text).contains("(../" + TABLE + ")");
    }

    private static List<String> addresses(String cell) {
        return Pattern.compile("`(/[^`]*)`").matcher(cell).results().map(found -> found.group(1)).toList();
    }

    @Test
    void shouldFindNoUse_ofTheOldForm() throws IOException {
        List<Moved> rows = table();
        Set<String> found = new TreeSet<>();
        for (String root : TEXTS) {
            try (Stream<Path> files = Files.walk(Path.of(root))) {
                for (Path file : files.filter(Files::isRegularFile).toList()) {
                    String name = file.toString().replace('\\', '/');
                    if (TEXT_FILE.matcher(name).matches() && !HISTORY.matcher(name).matches() && !name.contains("/node_modules/")) {
                        uses(rows, name, Files.readString(file, StandardCharsets.ISO_8859_1)).forEach(use -> found.add(name + ": " + use));
                    }
                }
            }
        }

        assertThat(found).isEmpty();
    }

    @Test
    void shouldNameTheOperation_inTheRulesOfTheFirewall() throws IOException {
        Map<String, Pattern> rules = new TreeMap<>();
        try (Stream<Path> files = Files.list(FIREWALL)) {
            for (Path file : files.filter(file -> file.toString().endsWith(".conf")).toList()) {
                String text = Files.readString(file);
                RULE.matcher(text).results().forEach(rule -> {
                    String value = quoted(text, rule.end());
                    int number = text.indexOf("id:", rule.end()) + 3;
                    rules.put(text.substring(number, text.indexOf(',', number)), switch (rule.group(1)) {
                        case "streq" -> Pattern.compile("^" + Pattern.quote(value) + "$");
                        case "beginsWith" -> Pattern.compile("^" + Pattern.quote(value));
                        default -> Pattern.compile(value);
                    });
                });
            }
        }

        rules.values().removeIf(rule -> rule.matcher("/carlos/any/address").find());

        // Retiring the 99 covered legacy JSP forms dropped ModSecurity form-prose rules from 43 to 3 (226 -> 186 total).
        assertThat(rules).hasSizeGreaterThan(180);
        assertThat(table()).allSatisfy(row -> {
            Set<String> now = naming(rules, row.address());
            boolean answered = PageRoutes.has(row.old());
            if (row.firewall().equals("-")) {
                assertThat(answered ? naming(rules, row.old()) : now).as("rules for %s", row).isEmpty();
            } else if (row.firewall().equals("same")) {
                Set<String> before = answered ? naming(rules, row.old()) : Set.of();
                assertThat(before).as("rules for %s to compare with", row.old()).isNotEmpty();
                assertThat(now).as("rules for %s", row.address()).containsAll(before);
            } else {
                assertThat(now).as("rules for %s", row.address())
                        .containsAll(RULE_NUMBER.matcher(row.firewall()).results().map(MatchResult::group).toList());
            }
        });
    }

    @Test
    void shouldNoticeTheOldForm_inLinksFormsAndScripts() {
        List<Moved> rows = List.of(Moved.read("/admin/ManageClinic\tmethod=update\t/admin/ManageClinicUpdate\t-\t-"));

        assertThat(List.of(
                "<a href=\"ManageClinic?method=update&id=1\">",
                "<a href=\"${ctx}/admin/ManageClinic?id=<%= id %>&amp;method=update\">",
                "location = '../admin/ManageClinic?x=${carlos:forUriComponent(\"a\")}&method=update';",
                "<form method=\"post\" action=\"<%=request.getContextPath()%>/admin/ManageClinic\"><input name=\"method\"></form>",
                "fetch(ctx + '/admin/ManageClinic', {body: new URLSearchParams({method: 'update'})})",
                "var data = 'method=update&id=' + id;\n$.post(ctx + '/admin/ManageClinic', data);"))
                .allSatisfy(text -> assertThat(uses(rows, "x.jsp", text)).as(text).isNotEmpty());
        assertThat(List.of(
                "<a href=\"ManageClinic?method=updateAll\">",
                "<a href=\"ManageClinicUpdate?id=1\">",
                "<a href=\"OtherManageClinic?method=update\">",
                "<form action=\"/admin/ManageClinicUpdate\"><input name=\"method\"></form>",
                "<form action=\"/admin/ManageClinic\"><input name=\"id\"></form>",
                "fetch(ctx + '/admin/ManageClinicUpdate', {method: 'POST'})"))
                .allSatisfy(text -> assertThat(uses(rows, "x.jsp", text)).as(text).isEmpty());
    }

    /** What still means an old form in a text. A kept one is for others: the pages of CARLOS use the new address. */
    private static List<String> uses(List<Moved> rows, String name, String text) {
        java.util.Map<String, Boolean> present = new java.util.HashMap<>(); // many rows share the last part of their address
        List<Moved> wanted = rows.stream().filter(row -> !row.kept() || name.contains("/webapp/"))
                .filter(row -> present.computeIfAbsent(row.old().substring(row.old().lastIndexOf('/') + 1), text::contains)).toList();
        List<String> found = new ArrayList<>();
        if (wanted.isEmpty()) {
            return found;
        }
        links(text).forEach(link -> wanted.stream()
                .filter(row -> row.isMeantBy(link.group(1)) && row.isChosenIn(link.group(2)))
                .forEach(_ -> found.add("link " + link.group())));
        if (name.matches(".*\\.(?:jsp|jspf|js|html)")) {
            for (Moved row : wanted) {
                scriptCalls(row, text).forEach(found::add);
            }
        }
        if (name.matches(".*\\.(?:jsp|jspf|html)")) {
            FORM.matcher(LEFT_OUT.matcher(text).replaceAll("")).results().forEach(form -> wanted.stream()
                    .filter(row -> row.isMeantBy(form.group(2).replaceFirst("\\?.*", "")))
                    .filter(row -> form.group(3).matches("(?s).*\\bname\\s*=\\s*[\"']" + Pattern.quote(row.parameter()) + "[\"'].*"))
                    .forEach(row -> found.add("form with " + row.parameter() + " for " + form.group(2))));
        }
        return found;
    }

    /*
     * A link and the address of a call both begin with a run of address characters. A search with find() tries such a run
     * from each of its places, which costs the square of its length in minified scripts and embedded data. These two
     * searches look for the character or the name that must be there, walk back to the start of the run and match there.
     */

    /** The matches of LINK, in the order of the text. */
    private static List<java.util.regex.MatchResult> links(String text) {
        List<java.util.regex.MatchResult> links = new ArrayList<>();
        java.util.regex.Matcher link = LINK.matcher(text);
        for (int mark = text.indexOf('?'), end = 0; mark >= 0; mark = text.indexOf('?', mark + 1)) {
            // group 1 is not empty
            if (mark > end && isRun(text.charAt(mark - 1)) && link.region(runStart(text, mark, end), text.length()).lookingAt()) {
                links.add(link.toMatchResult());
                end = link.end();
            }
        }
        return links;
    }

    /** The matches of {@code ([\w./-]*\bNAME)["'`]}, in the order of the text. */
    private static List<java.util.regex.MatchResult> addresses(String name, String text) {
        assertThat(name).as("the walk back needs a name of address characters only").matches("[\\w./-]+");
        List<java.util.regex.MatchResult> addresses = new ArrayList<>();
        java.util.regex.Matcher address = compiled("([\\w./-]*\\b" + Pattern.quote(name) + ")[\"'`]").matcher(text);
        for (int at = text.indexOf(name), end = 0; at >= 0; at = text.indexOf(name, at + 1)) {
            int quote = at + name.length();
            // The quote ends the run, so no other place in this run can hold the match.
            if (at >= end && quote < text.length() && "\"'`".indexOf(text.charAt(quote)) >= 0
                    && address.region(runStart(text, at, end), text.length()).lookingAt()) {
                addresses.add(address.toMatchResult());
                end = address.end();
            }
        }
        return addresses;
    }

    /** Where the run of {@code [\w./-]} that reaches {@code at} starts, not before {@code from}. */
    private static int runStart(String text, int at, int from) {
        int start = at;
        while (start > from && isRun(text.charAt(start - 1))) {
            start--;
        }
        return start;
    }

    /** {@code [\w./-]} */
    private static boolean isRun(char c) {
        return c == '_' || c == '.' || c == '/' || c == '-' || (c >= '0' && c <= '9') || (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    private static final java.util.Map<String, Pattern> COMPILED = new java.util.concurrent.ConcurrentHashMap<>();

    /** What depends on a row of the table alone is compiled once. */
    private static Pattern compiled(String expression) {
        return COMPILED.computeIfAbsent(expression, Pattern::compile);
    }

    /** An address without a query, and near it the parameter with its value. */
    private static List<String> scriptCalls(Moved row, String text) {
        String name = row.old().substring(row.old().lastIndexOf('/') + 1);
        Pattern chosen = compiled("(?:\\b" + Pattern.quote(row.parameter()) + "[\"']?\\s*[:,=]\\s*[\"']?)" + Pattern.quote(row.value()) + "(?![\\w-])");
        return addresses(name, text).stream().filter(call -> row.isMeantBy(call.group(1)))
                .filter(call -> chosen.matcher(text.substring(Math.max(0, call.start() - CALL), Math.min(text.length(), call.end() + CALL))).find())
                .map(call -> "call of " + call.group(1) + " with " + row.parameter() + "=" + row.value()).toList();
    }

    /** The numbers of the rules that name an address. */
    private static Set<String> naming(Map<String, Pattern> rules, String address) {
        return rules.entrySet().stream().filter(rule -> rule.getValue().matcher("/carlos" + address).find())
                .map(Map.Entry::getKey).collect(Collectors.toSet());
    }

    /** The text up to the closing quote; a backslash belongs to the character after it. */
    private static String quoted(String text, int start) {
        int end = start;
        while (text.charAt(end) != '"') {
            end += text.charAt(end) == '\\' ? 2 : 1;
        }
        return text.substring(start, end);
    }

    private static List<RequestMapping> mappings(String address) {
        return PageRoutes.all().stream().filter(route -> route.address().equals(address))
                .flatMap(route -> Stream.of(route.controllerType().getMethods()).filter(method -> method.getName().equals(route.handler())))
                .map(method -> AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class))
                .filter(mapping -> mapping != null && List.of(mapping.path()).contains(address)).toList();
    }

    /** An answer without a page (JSON, a file, a redirect) holds no relative links: its address may lie where it belongs. */
    private static boolean drawsPage(String address) {
        return PageRoutes.all().stream().filter(route -> route.address().equals(address))
                .flatMap(route -> route.targets().stream()).anyMatch(target -> target.startsWith("view:") || target.startsWith(FORWARD));
    }

    private static String directory(String address) {
        return address.substring(0, address.lastIndexOf('/'));
    }

    private static List<Moved> table() throws IOException {
        return Files.readAllLines(TABLE).stream().skip(1).map(Moved::read).toList();
    }
}
