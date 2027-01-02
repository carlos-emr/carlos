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
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Everything that one page consists of: the files that it includes in any way, and the scripts that they link.
 *
 * @param webapp  the folder of the web application
 * @param answers the pages that an address of the application can show, none if nobody answers it
 */
record PageParts(Path webapp, Function<String, List<String>> answers) {

    /** Libraries of others, and the files of an installed eForm, which has scripts of its own. */
    static final Pattern NOT_OURS = Pattern.compile("library/.*|WEB-INF/eform-assets/.*|.*\\.min\\.js");

    private static final Pattern INCLUDED = Pattern.compile("<%@\\s*include\\s+file\\s*=\\s*([\"'])(.*?)\\1");
    private static final Pattern SHOWN = Pattern.compile("<(?:jsp:include|c:import)" + PageSource.ATTRIBUTES);
    private static final Pattern BLOCK = Pattern.compile("<script\\b[^>]*>(.*?)</script\\b", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern PROGRAM = Pattern.compile("contentType\\s*=\\s*[\"'][^\"']*javascript", Pattern.CASE_INSENSITIVE);
    private static final Pattern TAG_FILE = Pattern.compile("<([A-Za-z]\\w*):(\\w+)\\b");
    private static final Pattern LINKED = Pattern.compile("<(?:carlos:)?script\\b[^>]*?\\ssrc\\s*=\\s*([\"'])((?:<%=.*?%>|<\\w+:[^>]*>|(?!\\1).)*)\\1", Pattern.CASE_INSENSITIVE);
    private static final Pattern VALUE = Pattern.compile("<%=.*?%>|" + PageSource.EL.pattern() + "|<\\w+:[^>]*>");
    private static final Pattern NAMED = Pattern.compile("\\s(data-on-[\\w-]+|data-start)\\s*=\\s*([\"'])(.*?)\\2");
    private static final Pattern CHOSEN = Pattern.compile("[?:]\\s*'([^']+)'");

    /** The source of a file without its comments. */
    String read(String file) {
        try {
            return PageSource.JSP_COMMENT.matcher(Files.readString(webapp.resolve(file))).replaceAll("");
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    /** The source of a page together with what is compiled into it. */
    String compiled(String page) {
        return new Collector(false).add(page).files.stream().map(this::read).collect(Collectors.joining());
    }

    /** The programs that the server writes: a page that answers with a script, and the parts in the middle of a script. */
    Stream<String> programs(String page) {
        String source = read(page);
        Stream<String> inside = BLOCK.matcher(PageSource.JAVA.matcher(source).replaceAll("")).results()
                .flatMap(block -> INCLUDED.matcher(block.group(1)).results()).map(included -> resolve(page, included.group(2)));
        return PROGRAM.matcher(source).find() ? Stream.concat(Stream.of(page), inside) : inside;
    }

    /** What the browser refuses in a page with the script policy, and what nobody can see in the source. */
    List<String> refused(String page) {
        Collector parts = new Collector(true).add(page);
        List<String> refused = new ArrayList<>(parts.unknown);
        parts.files.forEach(part -> add(refused, "shows " + part, PageSource.ofPage(read(part))));
        scripts(parts.files).forEach(script -> add(refused, "links " + script, PageSource.ofScript(read(script))));
        return refused;
    }

    private static void add(List<String> refused, String part, PageSource source) {
        if (source.refused() > 0) {
            refused.add(part + ": " + source);
        }
    }

    /** The names in {@code data-on-…} and {@code data-start} that no script of the page has, and a script that it needs. */
    List<String> missing(String page) {
        Set<String> parts = new Collector(true).add(page).files;
        Set<String> linked = scripts(parts);
        String own = linked.stream().map(this::read).map(PageSource::withoutComments).collect(Collectors.joining("\n"));
        String scripts = own + PageSource.withoutComments(read("js/carlosPage.js"));
        List<String> missing = new ArrayList<>();
        parts.forEach(part -> NAMED.matcher(read(part)).results().forEach(named -> names(named).filter(name -> !hasName(scripts, name))
                .forEach(name -> missing.add(part + ": " + named.group(1) + "=\"" + name + "\""))));
        if (own.contains("carlosPage.send(") && !linked.contains("share/javascript/carlosCsrfForm.js")) {
            missing.add("/share/javascript/carlosCsrfForm.js, which carlosPage.send needs");
        }
        return missing;
    }

    /** The name, or those between which the page chooses. */
    private static Stream<String> names(MatchResult named) {
        String value = named.group(3);
        return PageSource.EL.matcher(value).find() ? CHOSEN.matcher(value).results().map(text -> text.group(1)) : Stream.of(value);
    }

    /** A name stands in quotes, or as a key or method without them if it is a word. */
    private static boolean hasName(String scripts, String name) {
        String quoted = Pattern.quote(name);
        return Pattern.compile("[\"']" + quoted + "[\"']|(?<![\\w.'\"-])" + quoted + "\\s*[:(]").matcher(scripts).find();
    }

    /** The own scripts that the parts link. One with a value in its name can be each file that fits. */
    private Set<String> scripts(Set<String> parts) {
        return parts.stream().flatMap(part -> LINKED.matcher(read(part)).results()).map(link -> link.group(2)).flatMap(this::files)
                .filter(file -> file.endsWith(".js") && !NOT_OURS.matcher(file).matches() && Files.isRegularFile(webapp.resolve(file)))
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private Stream<String> files(String address) {
        // A value at the start is the path of the application.
        String path = address.replaceFirst("^(?:" + VALUE.pattern() + ")(?=/)", "").replaceFirst("\\?.*", "");
        if (!path.startsWith("/")) {
            return Stream.empty();
        }
        String name = path.substring(1);
        String fixed = VALUE.split(name, 2)[0];
        if (fixed.equals(name)) {
            return Stream.of(name);
        }
        Pattern fits = Pattern.compile("\\Q" + VALUE.matcher(name).replaceAll("\\\\E[^/]*\\\\Q") + "\\E");
        return files(webapp.resolve(fixed.substring(0, fixed.lastIndexOf('/') + 1))).filter(file -> fits.matcher(file).matches());
    }

    /** All files in a folder and below it. */
    Stream<String> files(Path folder) {
        try (Stream<Path> files = Files.walk(folder)) {
            return files.filter(Files::isRegularFile).map(this::name).sorted().toList().stream();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private String resolve(String file, String target) {
        return name((target.startsWith("/") ? webapp.resolve(target.substring(1)) : webapp.resolve(file).resolveSibling(target)).normalize());
    }

    private String name(Path file) {
        return webapp.relativize(file).toString().replace('\\', '/');
    }

    private final class Collector {

        private final boolean shown;
        private final Set<String> files = new LinkedHashSet<>();
        private final List<String> unknown = new ArrayList<>();
        /** The folders of tag files by the prefix that the page has given them. */
        private final Map<String, String> tagFolders = new HashMap<>();

        /** @param shown whether also what is drawn into the page belongs to it, not only what is compiled into it */
        private Collector(boolean shown) {
            this.shown = shown;
        }

        Collector add(String file) {
            if (!Files.isRegularFile(webapp.resolve(file)) || !files.add(file)) {
                return this;
            }
            String source = read(file);
            INCLUDED.matcher(source).results().forEach(included -> add(resolve(file, included.group(2))));
            if (shown) {
                SHOWN.matcher(source).results().map(included -> PageSource.attributes(included.group(1)))
                        .forEach(included -> show(file, included.getOrDefault("page", included.getOrDefault("url", ""))));
                PageSource.DIRECTIVE.matcher(source).results().map(directive -> PageSource.attributes(directive.group()))
                        .filter(library -> library.containsKey("tagdir"))
                        .forEach(library -> tagFolders.put(library.get("prefix"), library.get("tagdir").substring(1)));
                TAG_FILE.matcher(source).results().filter(tag -> tagFolders.containsKey(tag.group(1)))
                        .forEach(tag -> add(tagFolders.get(tag.group(1)) + "/" + tag.group(2) + ".tag"));
            }
            return this;
        }

        private void show(String file, String target) {
            // A value can have a question mark of its own.
            String page = PageSource.EL.matcher(target).replaceAll("\0").replaceFirst("\\?.*", "");
            if (page.contains("\0")) {
                unknown.add(file + " includes a page whose name is a value: " + target);
            } else if (page.matches(".*\\.\\w+")) {
                add(resolve(file, page));
            } else if (!page.contains("<%")) {
                // What Java chooses is counted as Java.
                List<String> pages = answers.apply(page);
                if (pages.isEmpty()) {
                    unknown.add(file + " includes an address that no page answers: " + page);
                }
                pages.forEach(this::add);
            }
        }

    }
}
