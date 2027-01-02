/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.test.web;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Comment;
import org.jsoup.nodes.DataNode;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.DocumentType;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;

/**
 * Compares a page before and after its scripts have moved into files and its Java into a page model.
 *
 * <p>What a page says and does must be the same: every element with its attributes and its text. Different may be</p>
 * <ul>
 * <li>what is for scripts: script elements, event attributes, {@code data-…} attributes, a link that had a
 *     {@code javascript:} address. The report lists it, before and after, and names each script and each control with a
 *     handler that shows no sign of a new one;</li>
 * <li>what is for the look, such as style sheets, {@code class} or {@code bgcolor}. The report lists it, and
 *     {@code scripts/compare-page-look.js} compares the pictures of the two pages;</li>
 * <li>what has been added for keyboards and screen readers. The report lists it, because it can also do more than was
 *     meant.</li>
 * </ul>
 *
 * <p>A page that has failed cannot be compared, also if it failed in the same way before.</p>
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
            "hidden", "autofocus");
    private static final Set<String> FOR_THE_LOOK = Set.of("class", "style", "align", "valign", "width", "height", "border",
            "cellpadding", "cellspacing", "bgcolor", "background", "bordercolor", "color", "face", "size", "nowrap", "clear",
            "noshade", "hspace", "vspace", "rules", "frame", "bgproperties", "text", "link", "vlink", "alink", "topmargin",
            "leftmargin", "rightmargin", "bottommargin", "marginwidth", "marginheight");
    /** The elements whose text keeps each space and each end of a line. */
    private static final Set<String> KEEP_THEIR_SPACES = Set.of("textarea", "pre", "listing");
    /** These may be new on an element. One that was there keeps its value. */
    private static final Set<String> FOR_ACCESS = Set.of("role", "tabindex", "scope", "for", "id", "lang", "alt");
    /** Of these, the ones that also change what the keyboard, a click or a script finds. */
    private static final Set<String> NAMED_WHEN_NEW = Set.of("role", "tabindex", "for", "id");
    /** Elements that differ in their look only, or in what a screen reader says about them. */
    private static final Map<String, String> INSTEAD = Map.of("font", "span", "center", "div", "th", "td");
    /** These may come around a content, or go. The rest of the page does not move then. */
    private static final Set<String> AROUND = Set.of("font", "center", "span", "label");

    /** Their text is the text of everything in them, so it is no name for them. */
    private static final Set<String> PARTS_OF_THE_PAGE = Set.of("html", "body", "form", "div", "table", "tbody", "tr");

    /** An element, or a text ({@code tag} is empty then and {@code text} has it). */
    private record Part(Part parent, int depth, String tag, Map<String, String> attributes, String text, Element element) {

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

        /** A button of another type sends the form that it stands in. */
        boolean isPlainButton() {
            return "button".equals(tag) && "button".equals(attributes.get("type"));
        }

        /** Whether this is a new element around a content that was there before. */
        boolean isNewAround() {
            return "button".equals(tag) ? attributes.containsKey("data-on-click") && isPlainButton()
                    : AROUND.contains(tag) && attributes.keySet().stream()
                            .allMatch(name -> isForTheLookOrAccess(name) || name.startsWith("data-"));
        }

        /** Whether this went and only the look can show it. */
        boolean wasAroundForTheLook() {
            return AROUND.contains(tag) && FOR_THE_LOOK.containsAll(attributes.keySet());
        }

        /** The element with what is for its look. */
        String look() {
            StringBuilder look = new StringBuilder("<").append(tag);
            attributes.forEach((name, value) -> {
                if (FOR_THE_LOOK.contains(name)) {
                    look.append(' ').append(name).append("=\"").append(value).append('"');
                }
            });
            return look.append('>').toString();
        }

        String name() {
            StringBuilder name = new StringBuilder(tag);
            for (String attribute : List.of("id", "name")) {
                if (attributes.containsKey(attribute)) {
                    name.append('[').append(attribute).append('=').append(attributes.get(attribute)).append(']');
                }
            }
            String words = element.hasText() ? PARTS_OF_THE_PAGE.contains(tag) ? "" : element.text() : attributes.getOrDefault("value", "");
            return words.isBlank() ? name.toString() : name + " \"" + cut(words, 40) + "\"";
        }

        @Override
        public String toString() {
            StringBuilder line = new StringBuilder("  ".repeat(depth));
            if (tag.isEmpty()) {
                return line.append(text.replace('\n', '⏎')).toString();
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
     * @param failures    why the two cannot be compared; empty if both are answers of the page
     * @param differences what the page says or does in another way; empty if it is the same
     * @param toCheck     what only a person can judge, such as a control whose handler is gone without a visible successor
     * @param added       what is new for keyboards and screen readers, with the elements that have it
     * @param look        what is written in another way for the look, with its number
     * @param scripts     the scripts and handlers of both
     */
    record Result(List<String> failures, List<String> differences, List<String> toCheck, Map<String, List<String>> added,
                  Map<String, Integer> look, List<String> scripts) {
        Result() {
            this(new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new TreeMap<>(), new LinkedHashMap<>(), new ArrayList<>());
        }

        State state() {
            if (!failures.isEmpty()) {
                return State.NOT_COMPARED;
            }
            if (!differences.isEmpty()) {
                return State.DIFFERENT;
            }
            return toCheck.isEmpty() ? State.SAME : State.TO_CHECK;
        }

        void looks(String before, String after) {
            if (!before.equals(after)) {
                look.merge(before + " -> " + after, 1, Integer::sum);
            }
        }
    }

    /** What the report says about a page, and in how many words at its end. */
    enum State {
        SAME("same", "say and do the same"), TO_CHECK("CHECK", "to check"), DIFFERENT("DIFFERENT", "different"),
        NOT_COMPARED("NOT COMPARED", "not compared");

        private final String name;
        private final String counted;

        State(String name, String counted) {
            this.name = name;
            this.counted = counted;
        }
    }

    private PageComparison() {
    }

    static boolean isScript(String value) {
        return value.strip().toLowerCase(Locale.ROOT).startsWith("javascript:");
    }

    private static boolean isForTheLookOrAccess(String name) {
        return FOR_THE_LOOK.contains(name) || FOR_ACCESS.contains(name) || name.startsWith("aria-");
    }

    static Result compare(PageRecording before, PageRecording after) {
        Result result = new Result();
        List<String> differences = result.differences();
        if (before.status() != after.status() || !before.target().equals(after.target())) {
            differences.add("status " + before.status() + " " + before.target() + " -> " + after.status() + " " + after.target());
        }
        for (PageRecording answer : List.of(before, after)) {
            if (answer.status() >= 500 || !answer.failure().isEmpty()) {
                result.failures().add((answer == before ? "before: " : "after: ") + answer.status() + " " + answer.failure());
            }
        }
        if (!result.failures().isEmpty()) {
            return result;
        }
        if (!before.body().stripLeading().startsWith("<") || !after.body().stripLeading().startsWith("<")) {
            if (!before.body().strip().equals(after.body().strip())) {
                differences.add("- " + cut(before.body(), 300));
                differences.add("+ " + cut(after.body(), 300));
            }
            return result;
        }
        Document old = parse(before);
        Document now = parse(after);
        result.looks(doctype(old), doctype(now));
        compareStyles(takeStyles(old), takeStyles(now), result);
        compareScripts(scripts(old), scripts(now), result);
        List<Part> oldParts = parts(old, result, "before");
        result.scripts().add("before: policy " + (before.policy().isEmpty() ? "none" : before.policy()));
        List<Part> nowParts = parts(now, result, "after");
        result.scripts().add("after: policy " + (after.policy().isEmpty() ? "none" : after.policy()));
        new Alignment(oldParts, nowParts, result).run();
        Map<String, Long> oldIds = ids(old);
        ids(now).forEach((id, times) -> {
            if (times > 1 && times > oldIds.getOrDefault(id, 0L)) {
                result.toCheck().add("the id " + id + " stands on " + times + " elements now, and a script finds only the first");
            }
        });
        return result;
    }

    /** A browser reads each end of a line as one character. */
    private static Document parse(PageRecording answer) {
        return Jsoup.parse(answer.body().replace("\r\n", "\n").replace('\r', '\n'));
    }

    private static Map<String, Long> ids(Document page) {
        return page.select("[id]").stream().map(Element::id).filter(id -> !id.isEmpty())
                .collect(Collectors.groupingBy(id -> id, TreeMap::new, Collectors.counting()));
    }

    private static String doctype(Document page) {
        return page.documentType() == null ? "no doctype" : page.documentType().outerHtml().strip().toLowerCase(Locale.ROOT);
    }

    /** Takes the style sheets and the style elements out of the page. Only the pictures can say what they do. */
    private static List<String> takeStyles(Document page) {
        List<String> styles = new ArrayList<>();
        for (Element style : page.select("style, link[rel~=(?i)\\bstylesheet\\b]")) {
            Map<String, String> attributes = attributes(style);
            String media = attributes.containsKey("media") ? " for " + attributes.get("media") : "";
            styles.add(("style".equals(style.normalName()) ? "style " + spaced(style.data())
                    : "style sheet " + attributes.get("href")) + media);
            style.remove();
        }
        return styles;
    }

    private static void compareStyles(List<String> old, List<String> now, Result result) {
        if (Set.copyOf(old).equals(Set.copyOf(now))) {
            result.looks("style sheets", old.equals(now) ? "style sheets" : "style sheets in another order");
            return;
        }
        old.stream().filter(style -> !now.contains(style)).forEach(style -> result.looks(cut(style, 100), "nothing"));
        now.stream().filter(style -> !old.contains(style)).forEach(style -> result.looks("nothing", cut(style, 100)));
    }

    private static Set<String> scripts(Document page) {
        return page.select("script").stream().map(script -> BUILD.matcher(describe(script)).replaceAll(""))
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /** A script that has moved leaves another one behind. */
    private static void compareScripts(Set<String> old, Set<String> now, Result result) {
        if (old.containsAll(now)) {
            old.stream().filter(script -> !now.contains(script))
                    .forEach(script -> result.toCheck().add("the script " + script + " is gone, and no other came"));
        }
    }

    private static List<Part> parts(Document page, Result result, String when) {
        List<Part> parts = new ArrayList<>();
        collect(page, null, parts, result, when);
        return parts;
    }

    private static void collect(Node node, Part parent, List<Part> parts, Result result, String when) {
        for (Node child : node.childNodes()) {
            switch (child) {
                case TextNode text -> collectText(text, parent, parts);
                case DataNode data -> parts.add(text(parent, spaced(data.getWholeData())));
                case Element script when "script".equals(script.normalName()) ->
                        result.scripts().add(when + ": script " + describe(script));
                case Element element when isForScriptsOnly(element) -> {
                    // It shows nothing.
                }
                case Element element -> {
                    Part part = new Part(parent, depthBelow(parent), element.normalName(), attributes(element), "", element);
                    parts.add(part);
                    collect(element, part, parts, result, when);
                }
                case Comment _, DocumentType _ -> {
                    // Nobody sees a comment, and the doctype is compared before.
                }
                default -> parts.add(text(parent, child.toString()));
            }
        }
    }

    private static void collectText(TextNode text, Part parent, List<Part> parts) {
        boolean isExact = keepsItsSpaces(parent);
        String words = isExact ? text.getWholeText() : spaced(text.getWholeText());
        if (isExact && "textarea".equals(parent.tag()) && words.startsWith("\n")) {
            // The browser leaves out the end of the line directly behind the tag.
            words = words.substring(1);
        }
        if (words.isEmpty()) {
            return;
        }
        // Two texts side by side were divided by a comment or a script, which nobody sees.
        if (!parts.isEmpty() && parts.getLast().tag().isEmpty() && parts.getLast().parent() == parent && isNeighbour(text)) {
            words = parts.removeLast().text() + (isExact ? "" : " ") + words;
        }
        parts.add(text(parent, words));
    }

    private static boolean keepsItsSpaces(Part around) {
        Part next = around;
        while (next != null && !KEEP_THEIR_SPACES.contains(next.tag())) {
            next = next.parent();
        }
        return next != null;
    }

    private static Part text(Part parent, String words) {
        return new Part(parent, depthBelow(parent), "", Map.of(), words, null);
    }

    private static int depthBelow(Part parent) {
        return parent == null ? 0 : parent.depth() + 1;
    }

    /** A space that does not break is a character of its own. */
    private static String spaced(String text) {
        return text.replaceAll("[ \\t\\r\\n\\f]+", " ").strip();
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
        if (Set.of("link", "style").contains(element.normalName())) {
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

    /** Puts the parts of two pages side by side and says what has no counterpart, or another place. */
    private static final class Alignment {
        private final List<Part> old;
        private final List<Part> now;
        private final Result result;
        /** A part of the old page to the one of the new page, and back. */
        private final Map<Part, Part> pairs = new IdentityHashMap<>();
        private final Map<Part, Part> others = new IdentityHashMap<>();
        private final Set<Element> newButtons = Collections.newSetFromMap(new IdentityHashMap<>());

        Alignment(List<Part> old, List<Part> now, Result result) {
            this.old = old;
            this.now = now;
            this.result = result;
        }

        void run() {
            int start = 0;
            while (start < old.size() && start < now.size() && isSame(old.get(start), now.get(start))) {
                pair(old.get(start), now.get(start));
                start++;
            }
            int oldEnd = old.size();
            int nowEnd = now.size();
            while (oldEnd > start && nowEnd > start && isSame(old.get(oldEnd - 1), now.get(nowEnd - 1))) {
                oldEnd--;
                nowEnd--;
                pair(old.get(oldEnd), now.get(nowEnd));
            }
            alignMiddle(old.subList(start, oldEnd), now.subList(start, nowEnd));
            old.stream().filter(pairs::containsKey).forEach(part -> describePair(part, pairs.get(part)));
        }

        private void pair(Part before, Part after) {
            pairs.put(before, after);
            others.put(after, before);
        }

        /** The nearest element around a part that both pages have. */
        private static Part paired(Part around, Map<Part, Part> known) {
            Part next = around;
            while (next != null && !known.containsKey(next)) {
                next = next.parent();
            }
            return next;
        }

        private void alignMiddle(List<Part> was, List<Part> is) {
            if (was.size() > ALIGNED || is.size() > ALIGNED) {
                result.differences().add("The pages differ in " + was.size() + " and " + is.size() + " lines. The first ones:");
                was.stream().limit(SHOWN).forEach(part -> result.differences().add("- " + part));
                is.stream().limit(SHOWN).forEach(part -> result.differences().add("+ " + part));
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
                    pair(was.get(i++), is.get(j++));
                } else if (j == is.size() || i < was.size() && common[i + 1][j] >= common[i][j + 1]) {
                    gone(was.get(i++));
                } else {
                    added(is.get(j++));
                }
            }
        }

        private void gone(Part part) {
            if (part.wasAroundForTheLook()) {
                result.looks(part.look(), "nothing");
            } else {
                result.differences().add("- " + part);
            }
        }

        private void added(Part part) {
            if (!part.isNewAround()) {
                result.differences().add("+ " + part);
                return;
            }
            result.looks("nothing", part.look());
            describeAdded(Map.of(), part);
            if ("button".equals(part.tag())) {
                newButtons.add(part.element());
            }
        }

        /** Names what is new on an element. */
        private void describeAdded(Map<String, String> before, Part after) {
            after.attributes().forEach((name, value) -> {
                if (!before.containsKey(name) && name.matches("on[a-z]+")) {
                    result.toCheck().add(after.name() + " has a new " + name + "=\"" + cut(value, 90) + "\"");
                } else if (!before.containsKey(name) && NAMED_WHEN_NEW.contains(name)) {
                    // The id is in the name of the element already.
                    result.added().computeIfAbsent("id".equals(name) ? name : name + "=\"" + value + "\"", key -> new ArrayList<>())
                            .add(after.name());
                }
            });
        }

        /** Whether both say and do the same. */
        private static boolean isSame(Part old, Part now) {
            boolean isButtonNow = old.isLinkForAScript() && now.isPlainButton();
            if (!old.text().equals(now.text()) || !isButtonNow
                    && !INSTEAD.getOrDefault(old.tag(), old.tag()).equals(INSTEAD.getOrDefault(now.tag(), now.tag()))) {
                return false;
            }
            Set<String> names = new TreeSet<>(old.attributes().keySet());
            names.addAll(now.attributes().keySet());
            for (String name : names) {
                String was = old.attributes().get(name);
                String is = now.attributes().get(name);
                boolean mayDiffer = FOR_THE_LOOK.contains(name) || isForScripts(name, was, is)
                        || was == null && isForTheLookOrAccess(name)
                        || "href".equals(name) && old.isLinkForAScript()
                        || "type".equals(name) && isButtonNow;
                if (!mayDiffer && !Objects.equals(was, is)) {
                    return false;
                }
            }
            return true;
        }

        private static boolean isForScripts(String name, String was, String is) {
            if (was == null) {
                return name.startsWith("data-") || name.matches("on[a-z]+");
            }
            return name.matches("on[a-z]+") || isScript(was) && (is == null || !isScript(is));
        }

        private void describePair(Part before, Part after) {
            Part around = paired(before.parent(), pairs);
            if ((around == null ? null : pairs.get(around)) != paired(after.parent(), others)) {
                result.differences().add("moved " + before.toString().strip() + ": was in " + before.parent().name() + ", is in "
                        + after.parent().name());
            }
            if (before.tag().isEmpty()) {
                return;
            }
            result.looks(before.look(), after.look());
            describeAdded(before.attributes(), after);
            if (before.isLinkForAScript() && !before.attributes().get("href").equals(after.attributes().get("href"))) {
                result.scripts().add("link " + before.name() + ": " + before.attributes().get("href") + " -> "
                        + after.attributes().getOrDefault("href", "a button"));
            }
            before.handlers().forEach((event, code) -> describeHandler(before, after, event, code));
        }

        private void describeHandler(Part before, Part after, String event, String code) {
            String successor = after.handlers().get(event);
            result.scripts().add("handler " + before.name() + " " + event + ": " + cut(code, 90)
                    + " -> " + (successor == null ? "?" : successor));
            boolean isStarted = "load".equals(event) && after.attributes().containsKey("data-start");
            boolean leads = before.isLinkForAScript() && !"#".equals(after.attributes().getOrDefault("href", "#"));
            boolean doesNothing = code.replaceAll("[\\s;]", "").matches("(?i)javascript:(?:void\\(?0\\)?)?");
            // The content of a cell can be a button now, and a picture can be in one.
            boolean isButton = "click".equals(event) && (newButtons.contains(after.element().parent())
                    || after.element().select("button").stream().anyMatch(newButtons::contains));
            if (successor == null && !isStarted && !leads && !doesNothing && !isButton) {
                result.toCheck().add(before.name() + " had on" + event + "=\"" + cut(code, 90) + "\" and names no action now");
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
        Map<State, Integer> states = new EnumMap<>(State.class);
        int looks = 0;
        Set<String> names = new TreeSet<>(before.keySet());
        names.addAll(after.keySet());
        for (String name : names) {
            PageRecording old = before.get(name);
            PageRecording now = after.get(name);
            Result result;
            if (old == null || now == null) {
                result = new Result();
                result.failures().add("only " + (old == null ? "after" : "before"));
            } else {
                result = compare(old, now);
            }
            states.merge(result.state(), 1, Integer::sum);
            looks += result.look().isEmpty() ? 0 : 1;
            out.append(String.format("%-12s", result.state().name)).append(' ').append(name).append("  ")
                    .append(cut((now == null ? old : now).request(), 160)).append('\n');
            for (String line : lines(result)) {
                out.append("    ").append(line).append('\n');
            }
        }
        out.append(String.valueOf(states.getOrDefault(State.SAME, 0))).append(" of ").append(String.valueOf(names.size()))
                .append(" answers ").append(State.SAME.counted);
        for (State state : List.of(State.TO_CHECK, State.DIFFERENT, State.NOT_COMPARED)) {
            if (states.containsKey(state)) {
                out.append(", ").append(String.valueOf(states.get(state))).append(' ').append(state.counted);
            }
        }
        out.append('\n');
        if (looks > 0) {
            out.append(looks + " have other elements or attributes for the look (LOOK): compare the pictures with scripts/compare-page-look.js\n");
        }
        return states.keySet().equals(Set.of(State.SAME));
    }

    private static List<String> lines(Result result) {
        List<String> lines = new ArrayList<>(result.failures());
        lines.addAll(result.differences());
        result.toCheck().forEach(line -> lines.add("CHECK " + line));
        result.added().forEach((what, elements) -> lines.add("ADDED " + what + ": " + String.join(", ", elements)));
        result.look().forEach((change, times) -> lines.add("LOOK " + times + "x " + change));
        lines.addAll(result.scripts());
        return lines;
    }
}
