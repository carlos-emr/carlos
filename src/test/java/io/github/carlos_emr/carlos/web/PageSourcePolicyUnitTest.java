/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.web;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pages only draw, and their scripts are files; docs/architecture/pages.md has the rules.
 *
 * <p>{@code policy/unfinished-pages.tsv} names the files that do not keep to it yet, with a count for each kind of
 * exception. A count can only fall. After finishing a page write the list again with this command:</p>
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
    private static final String HEADER = "java\taccess\tinline\thandlers\taddresses\teval\tunpinned\tpolicy\tfile";

    private static final Pattern PAGE = Pattern.compile(".*\\.(?:jspf?|tagf?|html?)");
    /** Libraries of others, and the files of an installed eForm, which has scripts of its own. */
    private static final Pattern NOT_OURS = Pattern.compile("library/.*|WEB-INF/eform-assets/.*|.*\\.min\\.js");
    /**
     * These pages show the HTML of an installed eForm. That is the clinic's own and brings its scripts along, so the
     * policy for them is {@code EFormContentSecurityPolicy}.
     */
    private static final Set<String> SHOWS_AN_EFORM = Set.of(
            "WEB-INF/jsp/eform/efmshowform_data.jsp", "WEB-INF/jsp/eform/efmformadd_data.jsp");

    private static final Pattern INCLUDED = Pattern.compile("<%@\\s*include\\s+file\\s*=\\s*([\"'])(.*?)\\1");
    private static final Pattern SHOWN = Pattern.compile("<jsp:include\\s[^>]*?page\\s*=\\s*([\"'])([^\"'?<$]+?\\.jspf?)\\1");
    private static final Pattern WHOLE = Pattern.compile("<html\\b|<body\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern POLICY = Pattern.compile("<carlos:scriptPolicy\\s*/>");
    private static final Pattern LINKED = Pattern.compile("(?:<carlos:script\\s[^>]*?src=\"|contextPath\\)?\\})(/[\\w./-]+\\.js)\\b");

    @Test
    void shouldFindOnlyTheListedExceptions_inEveryPageAndScript() throws IOException {
        Map<String, String> found = exceptions();
        List<String> listed = Files.exists(LIST) ? Files.readAllLines(LIST) : List.of();

        if (Boolean.getBoolean(WRITE)) {
            if (!listed.isEmpty()) {
                assertThat(raised(sums(listed), sums(lines(found))))
                        .as("kinds of exception with a higher sum than on the list: finish the page, do not list it").isEmpty();
            }
            Files.write(LIST, lines(found));
            return;
        }
        List<String> now = lines(found);
        List<String> more = now.stream().filter(line -> !listed.contains(line)).toList();
        List<String> fewer = listed.stream().filter(line -> !now.contains(line)).toList();
        if (!more.isEmpty() || !fewer.isEmpty()) {
            Files.write(MEASURED, now);
        }
        assertThat(List.of(more, fewer)).as("""
                %nFound (first) and listed (second), where they differ. The columns are %s.
                A count that rose: move the Java into the page model and the script into a file, see docs/architecture/pages.md.
                Counts that fell: write the list again with -D%s=true. All counts of today are in %s.""",
                        HEADER.replace('\t', ' '), WRITE, MEASURED)
                .isEqualTo(List.of(List.of(), List.of()));
    }

    @Test
    void shouldHaveNoScriptInside_whenAPageDeclaresThePolicy() throws IOException {
        List<String> problems = new ArrayList<>();
        for (String page : files(PAGE)) {
            if (!POLICY.matcher(withIncluded(page)).find()) {
                continue;
            }
            for (String part : parts(page, true)) {
                PageSource source = PageSource.ofPage(read(part));
                if (source.scripts() > 0) {
                    problems.add(page + " shows " + part + ": " + source);
                }
                Matcher scripts = LINKED.matcher(read(part));
                while (scripts.find()) {
                    String file = scripts.group(1).substring(1);
                    if (NOT_OURS.matcher(file).matches()) {
                        continue;
                    }
                    PageSource script = PageSource.ofScript(read(file));
                    if (script.scripts() > 0) {
                        problems.add(page + " links " + file + ": " + script);
                    }
                }
            }
        }
        assertThat(problems).isEmpty();
    }

    private static Map<String, String> exceptions() throws IOException {
        Map<String, String> found = new TreeMap<>();
        for (String page : files(PAGE)) {
            PageSource source = PageSource.ofPage(read(page));
            if (page.endsWith(".js.jsp")) {
                // A program that the server writes is no file. It counts as one script inside a page.
                source = new PageSource(source.java(), source.access(), 1, 0, 0, 0, 0);
            }
            boolean open = page.endsWith(".jsp") && !SHOWS_AN_EFORM.contains(page)
                    && WHOLE.matcher(withIncluded(page)).find() && !POLICY.matcher(withIncluded(page)).find();
            if (open || !source.equals(PageSource.FINISHED)) {
                found.put(page, source + "\t" + (open ? 1 : 0));
            }
        }
        for (String script : files(Pattern.compile(".*\\.js"))) {
            PageSource source = PageSource.ofScript(read(script));
            if (!source.equals(PageSource.FINISHED)) {
                found.put(script, source + "\t0");
            }
        }
        return found;
    }

    private static List<String> lines(Map<String, String> found) {
        return Stream.concat(Stream.of(HEADER), found.entrySet().stream()
                .map(entry -> entry.getValue() + "\t" + entry.getKey())).toList();
    }

    private static int[] sums(List<String> lines) {
        int[] sums = new int[HEADER.split("\t").length - 1];
        lines.stream().skip(1).map(line -> line.split("\t")).forEach(line ->
                Arrays.setAll(sums, column -> sums[column] + Integer.parseInt(line[column])));
        return sums;
    }

    private static List<String> raised(int[] before, int[] after) {
        String[] names = HEADER.split("\t");
        List<String> raised = new ArrayList<>();
        for (int column = 0; column < before.length; column++) {
            if (after[column] > before[column]) {
                raised.add(names[column] + ": " + before[column] + " to " + after[column]);
            }
        }
        return raised;
    }

    private static List<String> files(Pattern name) throws IOException {
        try (Stream<Path> paths = Files.walk(WEBAPP)) {
            return paths.filter(Files::isRegularFile).map(PageSourcePolicyUnitTest::name)
                    .filter(file -> name.matcher(file).matches() && !NOT_OURS.matcher(file).matches())
                    .sorted().toList();
        }
    }

    private static String name(Path file) {
        return WEBAPP.relativize(file).toString().replace('\\', '/');
    }

    private static String read(String file) {
        try {
            return Files.readString(WEBAPP.resolve(file));
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    /** The source of a page together with what it includes when it is compiled. */
    private static String withIncluded(String page) {
        StringBuilder all = new StringBuilder();
        for (String part : parts(page, false)) {
            all.append(read(part).replaceAll("(?s)<%--.*?--%>", ""));
        }
        return all.toString();
    }

    /** The page and the files that it includes, if wanted also those that it shows with {@code <jsp:include>}. */
    private static Set<String> parts(String page, boolean shown) {
        Set<String> parts = new LinkedHashSet<>();
        collect(page, shown, parts);
        return parts;
    }

    private static void collect(String file, boolean shown, Set<String> parts) {
        if (!Files.isRegularFile(WEBAPP.resolve(file)) || !parts.add(file)) {
            return;
        }
        String source = read(file).replaceAll("(?s)<%--.*?--%>", "");
        for (Pattern reference : shown ? List.of(INCLUDED, SHOWN) : List.of(INCLUDED)) {
            Matcher references = reference.matcher(source);
            while (references.find()) {
                String target = references.group(2);
                Path place = target.startsWith("/") ? WEBAPP.resolve(target.substring(1))
                        : WEBAPP.resolve(file).resolveSibling(target);
                collect(name(place.normalize()), shown, parts);
            }
        }
    }
}
