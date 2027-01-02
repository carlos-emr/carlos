/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.test.web;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Keeps the answers that {@link JspRenderServer} gives to a test, for {@link PageComparison}.
 *
 * <p>With {@code -Dcarlos.pages.record=<folder>} each answer goes into a file named after the test and the number of
 * the request in it. Without it nothing is kept.</p>
 *
 * @param request   method, address and parameters
 * @param status    HTTP status
 * @param target    where a redirect leads, or an empty text
 * @param policy    the policies of the answer that say something about scripts, or an empty text
 * @param failure   what the page threw, or an empty text
 * @param body      the answer
 * @since 2026-12-31
 */
record PageRecording(String request, int status, String target, String policy, String failure, String body) {

    private static final String FOLDER = "carlos.pages.record";
    private static final Map<String, Integer> NUMBERS = new ConcurrentHashMap<>();

    static void keep(String request, JspRenderServer.RenderedPage page) throws IOException {
        String folder = System.getProperty(FOLDER);
        if (folder == null) {
            return;
        }
        String test = StackWalker.getInstance().walk(PageRecording::nameOfTest);
        Path file = Path.of(folder).resolve(test + "-" + NUMBERS.merge(test, 1, Integer::sum) + ".page");
        Files.createDirectories(file.getParent());
        if (file.getFileName().toString().equals(test + "-1.page")) {
            removeEarlierRecordings(file.getParent(), test);
        }
        String policy = String.join(" | ", page.headers().allValues("Content-Security-Policy").stream()
                .filter(value -> value.contains("script-src")).toList());
        PageRecording recording = new PageRecording(request, page.status(), page.header("Location").orElse(""), policy,
                page.failure().map(Throwable::toString).orElse(""), page.body());
        Files.writeString(file, recording.toText());
    }

    /** A test can ask for fewer pages than before. The last ones would be compared again and again. */
    static void removeEarlierRecordings(Path folder, String test) throws IOException {
        try (Stream<Path> files = Files.list(folder)) {
            for (Path file : files.filter(file -> file.getFileName().toString().matches(Pattern.quote(test) + "-\\d+\\.page")).toList()) {
                Files.delete(file);
            }
        }
    }

    /** The outermost method of a test class: a test can ask through methods of its own. */
    private static String nameOfTest(Stream<StackWalker.StackFrame> frames) {
        List<String> names = new ArrayList<>();
        frames.filter(frame -> frame.getClassName().endsWith("Test") || frame.getClassName().contains("Test$"))
                .forEach(frame -> names.add(frame.getClassName().substring(frame.getClassName().lastIndexOf('.') + 1)
                        + "." + frame.getMethodName().replaceAll("[^A-Za-z0-9_]", "")));
        return names.isEmpty() ? "other" : names.getLast();
    }

    String toText() {
        return String.join("\n", line(request), String.valueOf(status), line(target), line(policy), line(failure), body);
    }

    private static String line(String value) {
        return value.replaceAll("\\s+", " ");
    }

    static PageRecording read(Path file) throws IOException {
        String[] parts = Files.readString(file).split("\n", 6);
        return new PageRecording(parts[0], Integer.parseInt(parts[1]), parts[2], parts[3], parts[4], parts[5]);
    }

    /** The recordings of a folder by their file names. */
    static Map<String, PageRecording> readAll(Path folder) throws IOException {
        Map<String, PageRecording> all = new TreeMap<>();
        try (Stream<Path> files = Files.list(folder)) {
            for (Path file : files.filter(file -> file.toString().endsWith(".page")).toList()) {
                all.put(file.getFileName().toString().replaceAll("\\.page$", ""), read(file));
            }
        }
        return all;
    }
}
