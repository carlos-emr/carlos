/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.test.web;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Comment;
import org.jsoup.nodes.DataNode;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;

/**
 * Compares a page before and after its scripts have moved into files and its Java into a page model.
 *
 * <p>What a user sees must be the same: every element with its attributes and its text. Different may be only what is
 * for scripts: script elements, event attributes, {@code data-…} attributes, and a link that had a
 * {@code javascript:} address. The report lists those, before and after, and names each control that had a handler
 * and shows no sign of a new one.</p>
 *
 * <p>The use is described in docs/architecture/pages.md, "Compare a page with the one before".</p>
 *
 * @since 2026-12-31
 */
public final class PageComparison {

    /** Up to here the differing middle of two pages is aligned; beyond, its first lines are shown. */
    private static final int ALIGNED = 4000;
    private static final int SHOWN = 60;
    /** What the server adds to the address of a style sheet to name the build. */
    private static final Pattern BUILD = Pattern.compile("\\?v=[0-9a-f]{10}$");
    private static final Pattern FUNCTION = Pattern.compile("(?m)^\\s*(?:async\\s+)?function\\s+(\\w+)\\s*\\(");
    /** Their presence counts, whatever value a page writes to them. */
    private static final Set<String> WITHOUT_VALUE = Set.of("checked", "selected", "disabled", "readonly", "multiple", "required",
            "hidden", "autofocus", "nowrap");
    /** Added for the keyboard to an element that is used as a button. */
    private static final Set<String> FOR_THE_KEYBOARD = Set.of("role", "tabindex");

    /** An element, or a text ({@code tag} is empty then and {@code text} has it). */
    private record Part(int depth, String tag, Map<String, String> attributes, String text, Element element) {

        boolean isLinkForAScript() {
            String target = attributes.getOrDefault("href", "");
            return "a".equals(tag) && (isScript(target) || "#".equals(target) && !handlers().isEmpty());
        }

        Map<String, String> handlers() {
            Map<String, String> handlers = new TreeMap<>();
            attributes.forEach((name, value) -> {
                if (name.matches("on[a-z]+")) {
                    handlers.put(name.substring(2), value);
                } else if (isScript(value) && !handlers.containsKey("click")) {
                    handlers.put("form".equals(tag) ? "submit" : "click", value);
                } else if (name.startsWith("data-on-")) {
                    handlers.put(name.substring("data-on-".length()), value);
                }
            });
            return handlers;
        }

        String name() {
            StringBuilder name = new StringBuilder(tag);
            for (String attribute : List.of("id", "name")) {
                if (attributes.containsKey(attribute)) {
                    name.append('[').append(attribute).append('=').append(attributes.get(attribute)).append(']');
                }
            }
            String words = element.hasText() ? element.text() : attributes.getOrDefault("value", "");
            return words.isBlank() ? name.toString() : name + " \"" + cut(words, 40) + "\"";
        }

        @Override
        public String toString() {
            StringBuilder line = new StringBuilder("  ".repeat(depth));
            if (tag.isEmpty()) {
                return line.append(text).toString();
            }
            line.append('<').append(tag);
            attributes.forEach((name, value) -> line.append(' ').append(name).append("=\"").append(value).append('"'));
            return line.append('>').toString();
        }
    }

    private static String cut(String text, int length) {
        String line = text.replaceAll("\\s+", " ").strip();
        return line.length() <= length ? line : line.substring(0, length) + "…";
    }

    /**
     * What two answers have in common and what not.
     *
     * @param differences what the user would notice; empty if the page is the same
     * @param toCheck     controls whose handler is gone without a visible successor
     * @param scripts     the scripts and handlers of both
     */
    public record Result(List<String> differences, List<String> toCheck, List<String> scripts) {
    }

    private PageComparison() {
    }

    static boolean isScript(String value) {
        return value.strip().toLowerCase(Locale.ROOT).startsWith("javascript:");
    }

    static Result compare(PageRecording before, PageRecording after) {
        List<String> differences = new ArrayList<>();
        List<String> toCheck = new ArrayList<>();
        List<String> scripts = new ArrayList<>();
        if (before.status() != after.status() || !before.target().equals(after.target())) {
            differences.add("status " + before.status() + " " + before.target() + " -> " + after.status() + " " + after.target());
        }
        if (!before.failure().equals(after.failure())) {
            differences.add("failure " + before.failure() + " -> " + after.failure());
        }
        if (!before.body().stripLeading().startsWith("<") || !after.body().stripLeading().startsWith("<")) {
            if (!before.body().strip().equals(after.body().strip())) {
                differences.add("- " + cut(before.body(), 300));
                differences.add("+ " + cut(after.body(), 300));
            }
            return new Result(differences, toCheck, scripts);
        }
        List<Part> old = parts(before.body(), scripts, "before");
        scripts.add("before: policy " + (before.policy().isEmpty() ? "none" : before.policy()));
        List<Part> now = parts(after.body(), scripts, "after");
        scripts.add("after: policy " + (after.policy().isEmpty() ? "none" : after.policy()));
        align(old, now, differences, toCheck, scripts);
        return new Result(differences, toCheck, scripts);
    }

    private static List<Part> parts(String html, List<String> scripts, String when) {
        List<Part> parts = new ArrayList<>();
        collect(Jsoup.parse(html), 0, parts, scripts, when);
        return parts;
    }

    private static void collect(Node parent, int depth, List<Part> parts, List<String> scripts, String when) {
        for (Node node : parent.childNodes()) {
            if (node instanceof TextNode text) {
                String words = text.getWholeText().replaceAll("[ \\t\\r\\n\\f]+", " ").strip();
                if (!words.isEmpty()) {
                    // Two texts side by side were divided by a comment or a script, which nobody sees.
                    if (!parts.isEmpty() && parts.getLast().tag().isEmpty() && parts.getLast().depth() == depth
                            && isNeighbour(text)) {
                        words = parts.removeLast().text() + " " + words;
                    }
                    parts.add(new Part(depth, "", Map.of(), words, null));
                }
            } else if (node instanceof DataNode style) {
                parts.add(new Part(depth, "", Map.of(), style.getWholeData().replaceAll("\\s+", " ").strip(), null));
            } else if (node instanceof Element element) {
                if ("script".equals(element.normalName())) {
                    scripts.add(when + ": script " + describe(element));
                } else if (!isForScriptsOnly(element)) {
                    parts.add(new Part(depth, element.normalName(), attributes(element), "", element));
                    collect(element, depth + 1, parts, scripts, when);
                }
            } else if (!(node instanceof Comment)) {
                parts.add(new Part(depth, "", Map.of(), node.toString(), null));
            }
        }
    }

    /** Whether only comments, scripts and spaces are between this text and the one before it. */
    private static boolean isNeighbour(Node text) {
        for (Node before = text.previousSibling(); before != null; before = before.previousSibling()) {
            if (before instanceof TextNode words && !words.isBlank()) {
                return true;
            }
            if (before instanceof Element element && !"script".equals(element.normalName())) {
                return false;
            }
        }
        return false;
    }

    /** An empty hidden element with nothing but values for a script. */
    private static boolean isForScriptsOnly(Element element) {
        return element.childNodeSize() == 0 && element.hasAttr("hidden") && element.attributes().asList().stream()
                .map(Attribute::getKey).allMatch(name -> name.startsWith("data-") || Set.of("hidden", "id").contains(name))
                && element.attributes().asList().stream().anyMatch(attribute -> attribute.getKey().startsWith("data-"));
    }

    private static Map<String, String> attributes(Element element) {
        Map<String, String> attributes = new TreeMap<>();
        for (Attribute attribute : element.attributes()) {
            String name = attribute.getKey().toLowerCase(Locale.ROOT);
            attributes.put(name, WITHOUT_VALUE.contains(name) ? "" : attribute.getValue());
        }
        if ("link".equals(element.normalName())) {
            attributes.remove("integrity");
            // Both say what holds without them.
            attributes.remove("type", "text/css");
            attributes.remove("media", "all");
            attributes.computeIfPresent("href", (name, address) -> BUILD.matcher(address).replaceAll(""));
        }
        return attributes;
    }

    private static String describe(Element script) {
        if (script.hasAttr("src")) {
            return script.attr("src");
        }
        String code = script.data();
        Set<String> functions = new TreeSet<>();
        Matcher names = FUNCTION.matcher(code);
        while (names.find()) {
            functions.add(names.group(1));
        }
        return "inline, " + code.lines().filter(line -> !line.isBlank()).count() + " lines"
                + (functions.isEmpty() ? ": " + cut(code, 80) : ", functions " + String.join(" ", functions));
    }

    /** Whether the user sees the same in both. */
    private static boolean isSame(Part old, Part now) {
        if (old.depth() != now.depth() || !old.tag().equals(now.tag()) || !old.text().equals(now.text())) {
            return false;
        }
        Set<String> names = new TreeSet<>(old.attributes().keySet());
        names.addAll(now.attributes().keySet());
        for (String name : names) {
            String was = old.attributes().get(name);
            String is = now.attributes().get(name);
            boolean isForScripts = name.matches("on[a-z]+") || was == null && name.startsWith("data-")
                    || was == null && FOR_THE_KEYBOARD.contains(name)
                    || was != null && isScript(was) && (is == null || !isScript(is))
                    || "href".equals(name) && old.isLinkForAScript();
            if (!isForScripts && !Objects.equals(was, is)) {
                return false;
            }
        }
        return true;
    }

    private static void align(List<Part> old, List<Part> now, List<String> differences, List<String> toCheck, List<String> scripts) {
        int start = 0;
        while (start < old.size() && start < now.size() && isSame(old.get(start), now.get(start))) {
            pair(old.get(start), now.get(start), toCheck, scripts);
            start++;
        }
        int oldEnd = old.size();
        int nowEnd = now.size();
        while (oldEnd > start && nowEnd > start && isSame(old.get(oldEnd - 1), now.get(nowEnd - 1))) {
            oldEnd--;
            nowEnd--;
            pair(old.get(oldEnd), now.get(nowEnd), toCheck, scripts);
        }
        List<Part> was = old.subList(start, oldEnd);
        List<Part> is = now.subList(start, nowEnd);
        if (was.isEmpty() && is.isEmpty()) {
            return;
        }
        if (start > 0) {
            differences.add("  " + old.get(start - 1));
        }
        if (was.size() > ALIGNED || is.size() > ALIGNED) {
            differences.add("The pages differ in " + was.size() + " and " + is.size() + " lines. The first ones:");
            was.stream().limit(SHOWN).forEach(part -> differences.add("- " + part));
            is.stream().limit(SHOWN).forEach(part -> differences.add("+ " + part));
            return;
        }
        // The length of the longest common sequence from each pair of places to the end.
        int[][] common = new int[was.size() + 1][is.size() + 1];
        for (int i = was.size() - 1; i >= 0; i--) {
            for (int j = is.size() - 1; j >= 0; j--) {
                common[i][j] = isSame(was.get(i), is.get(j)) ? common[i + 1][j + 1] + 1
                        : Math.max(common[i + 1][j], common[i][j + 1]);
            }
        }
        int i = 0;
        int j = 0;
        while (i < was.size() || j < is.size()) {
            if (i < was.size() && j < is.size() && isSame(was.get(i), is.get(j))) {
                pair(was.get(i++), is.get(j++), toCheck, scripts);
            } else if (j == is.size() || i < was.size() && common[i + 1][j] >= common[i][j + 1]) {
                differences.add("- " + was.get(i++));
            } else {
                differences.add("+ " + is.get(j++));
            }
        }
    }

    private static void pair(Part old, Part now, List<String> toCheck, List<String> scripts) {
        if (old.tag().isEmpty()) {
            return;
        }
        Map<String, String> was = old.handlers();
        Map<String, String> is = now.handlers();
        if (old.isLinkForAScript() && !old.attributes().get("href").equals(now.attributes().get("href"))) {
            scripts.add("link " + old.name() + ": " + old.attributes().get("href") + " -> " + now.attributes().get("href"));
        }
        for (Map.Entry<String, String> handler : was.entrySet()) {
            String successor = is.get(handler.getKey());
            scripts.add("handler " + old.name() + " " + handler.getKey() + ": " + cut(handler.getValue(), 90)
                    + " -> " + (successor == null ? "?" : successor));
            boolean isStarted = "load".equals(handler.getKey()) && now.attributes().containsKey("data-start");
            boolean leads = old.isLinkForAScript() && !"#".equals(now.attributes().getOrDefault("href", "#"));
            boolean doesNothing = handler.getValue().matches("(?i)\\s*javascript:\\s*(?:void\\s*\\(?\\s*0\\s*\\)?)?\\s*;?\\s*");
            if (successor == null && !isStarted && !leads && !doesNothing) {
                toCheck.add(old.name() + " had on" + handler.getKey() + "=\"" + cut(handler.getValue(), 90)
                        + "\" and names no action now");
            }
        }
    }

    /**
     * Compares the recordings of two folders and prints the report.
     *
     * @param args the folder of the pages before, the folder of the pages after
     */
    public static void main(String[] args) throws IOException {
        Map<String, PageRecording> before = PageRecording.readAll(Path.of(args[0]));
        Map<String, PageRecording> after = PageRecording.readAll(Path.of(args[1]));
        System.exit(report(before, after, System.out) ? 0 : 1);
    }

    static boolean report(Map<String, PageRecording> before, Map<String, PageRecording> after, Appendable out) throws IOException {
        int same = 0;
        Set<String> names = new TreeSet<>(before.keySet());
        names.addAll(after.keySet());
        for (String name : names) {
            PageRecording old = before.get(name);
            PageRecording now = after.get(name);
            if (old == null || now == null) {
                out.append("DIFFERENT ").append(name).append(": only ").append(old == null ? "after" : "before").append('\n');
                continue;
            }
            Result result = compare(old, now);
            boolean isSame = result.differences().isEmpty();
            same += isSame ? 1 : 0;
            out.append(isSame ? "same      " : "DIFFERENT ").append(name).append("  ").append(cut(now.request(), 160)).append('\n');
            for (String line : result.differences()) {
                out.append("    ").append(line).append('\n');
            }
            for (String line : result.toCheck()) {
                out.append("    CHECK ").append(line).append('\n');
            }
            for (String line : result.scripts()) {
                out.append("    ").append(line).append('\n');
            }
        }
        out.append(String.valueOf(same)).append(" of ").append(String.valueOf(names.size())).append(" answers show the same\n");
        return same == names.size() && !names.isEmpty();
    }
}
