/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.web;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pages only draw, and their scripts are files; docs/architecture/pages.md has the rules.
 *
 * <p>{@code policy/unfinished-pages.tsv} names the files that do not keep to it yet, with a count for each kind of
 * exception. No count of a file can rise. After finishing a page write the list again with this command:</p>
 *
 * <pre>mvn test -Dtest=PageSourcePolicyUnitTest -Dcarlos.pages.writeList=true</pre>
 */
@Tag("unit")
@DisplayName("Pages only draw, and their scripts are files")
class PageSourcePolicyUnitTest {

    private static final Path PROJECT = Path.of(System.getProperty("basedir", "."));
    private static final Path WEBAPP = PROJECT.resolve("src/main/webapp");
    private static final Path LIST = PROJECT.resolve("src/test/resources/policy/unfinished-pages.tsv");
    private static final Path MEASURED = PROJECT.resolve("target/unfinished-pages.tsv");
    private static final String WRITE = "carlos.pages.writeList";

    private static final Pattern PAGE = Pattern.compile(".*\\.(?:jspf?|tagf?|html?)");
    private static final Pattern SCRIPT = Pattern.compile(".*\\.js");
    /**
     * These pages show the HTML of an installed eForm. That is the clinic's own and brings its scripts along, so the
     * policy for them is {@code EFormContentSecurityPolicy}.
     */
    private static final Set<String> SHOWS_AN_EFORM = Set.of(
            "WEB-INF/jsp/eform/efmshowform_data.jsp", "WEB-INF/jsp/eform/efmformadd_data.jsp");
    /** Installed eForms link this script by its address. It brings its texts along, in the language of the user. */
    private static final String SCRIPT_FOR_EFORMS = "WEB-INF/jsp/library/eforms/signatureControl.jsp";

    private static final Pattern WHOLE = Pattern.compile("<html\\b|<body\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern POLICY = Pattern.compile("<carlos:scriptPolicy\\s*/>");

    private static final PageParts PARTS = new PageParts(WEBAPP, PageSourcePolicyUnitTest::pagesOf);
    private static UnfinishedPages now;

    @BeforeAll
    static void countTheExceptions() {
        SortedMap<String, int[]> found = new TreeMap<>();
        Set<String> programs = files(PAGE).flatMap(PARTS::programs).collect(Collectors.toSet());
        files(PAGE).forEach(page -> add(found, page, programs.contains(page) ? PageSource.ofProgram(PARTS.read(page))
                : PageSource.ofPage(PARTS.read(page)), isWithoutPolicy(page) ? 1 : 0));
        files(SCRIPT).forEach(script -> add(found, script, PageSource.ofScript(PARTS.read(script)), 0));
        now = new UnfinishedPages(found);
    }

    @AfterAll
    static void clearExceptions() {
        now = null;
    }

    @Test
    void shouldFindNoNewException_inAnyPageOrScript() throws IOException {
        UnfinishedPages listed = UnfinishedPages.of(Files.exists(LIST) ? Files.readAllLines(LIST) : List.of());
        // The counts of an earlier run must not be taken for those of today.
        Files.deleteIfExists(MEASURED);

        assertThat(listed.risen(now, PageSourcePolicyUnitTest::canHaveGiven)).as("""
                %nExceptions that are not on the list. Finish the page and do not list it: move the Java into the page model \
                and the script into a file, see docs/architecture/pages.md""").isEmpty();
        if (Boolean.getBoolean(WRITE)) {
            write(LIST, now.lines());
        } else {
            if (!now.lines().equals(listed.lines())) {
                write(MEASURED, now.lines());
            }
            assertThat(now.lines()).as("""
                    %nSome counts are lower than on the list, which is good. Write the list again with -D%s=true. \
                    What it would write is in %s.""", WRITE, MEASURED).isEqualTo(listed.lines());
        }
    }

    @Test
    void shouldHaveNothingThatTheBrowserRefuses_whenAPageDeclaresThePolicy() {
        List<String> refused = new ArrayList<>();
        files(PAGE).filter(page -> POLICY.matcher(PARTS.compiled(page)).find())
                .forEach(page -> PARTS.refused(page).forEach(part -> refused.add(page + " " + part)));
        assertThat(refused).isEmpty();
    }

    @Test
    void shouldLinkTheScriptWithEachNamedAction_inAFinishedPage() {
        List<String> missing = new ArrayList<>();
        finished().filter(page -> page.endsWith(".jsp"))
                .forEach(page -> PARTS.missing(page).forEach(name -> missing.add(page + " links no script with " + name)));
        assertThat(missing).isEmpty();
    }

    @Test
    void shouldEncodeEachValue_inAFinishedPage() {
        List<String> raw = new ArrayList<>();
        finished().forEach(page -> PageValues.unencoded(PARTS.read(page)).forEach(value -> raw.add(page + ": " + value)));
        assertThat(raw).as("Values without an encoder that fits. The section on values in docs/architecture/pages.md has them").isEmpty();
    }

    /** Everybody copies it. */
    @Test
    void shouldKeepToTheRules_inTheExampleOfTheStandard() throws IOException {
        String example = Files.readString(PROJECT.resolve("docs/architecture/pages.md")).split("\n## Example\n")[1];
        String page = example.split("```jsp\n")[1].split("```")[0];
        String script = example.split("```js\n")[1].split("```")[0];
        assertThat(PageValues.unencoded(page)).isEmpty();
        assertThat(List.of(PageSource.ofPage(page), PageSource.ofScript(script))).containsOnly(PageSource.FINISHED);
    }

    private static Stream<String> finished() {
        return files(PAGE).filter(page -> !now.counts().containsKey(page));
    }

    private static boolean isWithoutPolicy(String page) {
        if (!page.endsWith(".jsp") || SHOWS_AN_EFORM.contains(page)) {
            return false;
        }
        String source = PARTS.compiled(page);
        return WHOLE.matcher(source).find() && !POLICY.matcher(source).find();
    }

    private static void add(SortedMap<String, int[]> found, String file, PageSource source, int policy) {
        if (policy > 0 || !source.equals(PageSource.FINISHED)) {
            int[] counts = Arrays.copyOf(source.counts(), UnfinishedPages.COLUMNS.size());
            counts[counts.length - 1] = policy;
            found.put(file, counts);
        }
    }

    /** A file that is gone has perhaps another name now, and a script or a part that a page names can come out of it. */
    private static boolean canHaveGiven(String file, String newFile) {
        return !Files.exists(WEBAPP.resolve(file)) || PARTS.read(file).contains(newFile.substring(newFile.lastIndexOf('/') + 1));
    }

    private static List<String> pagesOf(String address) {
        return PageRoutes.all().stream().filter(route -> route.address().equals(address))
                .flatMap(route -> route.pages().stream()).map(page -> page.substring(1)).toList();
    }

    private static Stream<String> files(Pattern name) {
        return PARTS.files(WEBAPP).filter(file -> name.matcher(file).matches() && !PageParts.NOT_OURS.matcher(file).matches()
                && !SCRIPT_FOR_EFORMS.equals(file));
    }

    private static void write(Path file, List<String> lines) throws IOException {
        if (lines.isEmpty()) {
            Files.deleteIfExists(file);
        } else {
            Files.write(file, lines);
        }
    }
}
