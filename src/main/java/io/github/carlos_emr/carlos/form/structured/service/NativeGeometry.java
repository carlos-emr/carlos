/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.structured.service;

import com.fasterxml.jackson.databind.JsonNode;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Verify the presentation part of a Questionnaire before making it available to a chart.
 * An input is always the host's control for a linkId. A layout cannot introduce an
 * additional answer, change its type, post a request or grant write access.
 */
final class NativeGeometry {
    static final String ASSET = "assets/geometry.json";
    private static final Set<String> TAGS = Set.of("table", "thead", "tbody", "tfoot", "tr", "th", "td",
            "colgroup", "col", "caption", "div", "span", "p", "br", "hr", "b", "strong", "i", "em",
            "small", "sup", "sub", "u", "ul", "ol", "li", "label", "h1", "h2", "h3", "h4", "h5", "h6");
    private static final Set<String> TOKENS = Set.of("compact-end", "record-toolbar", "compact-lines",
            "answer", "boxed", "offset-column", "below", "offset",
            "alert-label", "amber", "balance", "body", "calculated",
            "center", "column", "dark", "double", "fill", "fine-heading", "first-pad", "first-shaded", "framed",
            "full", "hint", "ink", "inline", "inverse-heading", "left", "light", "link", "no-horizontal-rules",
            "option", "pad-bottom", "quad", "red", "reference", "right", "right-rule", "row", "row-rules",
            "ruled", "shaded-heading", "spaced", "spread", "stack", "subtitle", "title", "title-column", "top", "usual",
            "vertical-rules", "visit", "visits", "wide", "wide-title-column",
            "bold", "monospace", "sans", "screen-only", "underlined",
            "mint", "ivory", "blue", "no-border-left", "no-border-right", "break-before",
            "outlined", "choice-list", "choice-block", "larger", "pale-green", "alice-blue", "cornsilk", "reference-colour", "print-row",
            "optional", "condition", "frame", "corner", "horizontal", "rails", "outer", "fluid", "partition", "divider",
            "indent", "compact-label", "box", "band", "code", "rose", "rose-header", "teal", "small-print",
            "summary", "subtle", "float-right", "regular", "collapsed", "no-border-top", "no-border-bottom",
            "small-text", "dashed", "corner-rule", "natural-box", "sky-blue", "initial",
            "reader", "column-label", "small-note", "smaller-note", "section-label");
    private static final Set<String> RECORD_DETAILS = Set.of("clientName", "clientAddress", "clientDOB", "clientAge", "clientSex", "formDate",
            "providerName",
            "clinicName", "clinicAddress", "clinicCity", "clinicPhone", "clinicFax", "clinicPC",
            "reqProvName", "familyProvider", "familyTitle", "practitionerNo", "patientCity", "patientPC",
            "patientAddress", "patientChartNo", "province", "version", "hcType", "healthNumber", "phoneNumber");
    private static final Set<String> COMMON = Set.of("kind", "attrs", "classes", "style");
    private static final Map<String, Set<String>> PROPERTIES = Map.ofEntries(
            Map.entry("element", Set.of("items", "tag", "group", "target", "region", "whenFact")),
            Map.entry("fact", Set.of("name")), Map.entry("toggle", Set.of("section", "value")),
            Map.entry("clearChoice", Set.of("target", "value")),
            Map.entry("caption", Set.of("items", "target", "hint", "notes", "reference")),
            Map.entry("reset", Set.of("keys", "value")),
            Map.entry("action", Set.of("action", "value")), Map.entry("report", Set.of("selection", "value")),
            Map.entry("page", Set.of("page", "items", "view")), Map.entry("hint", Set.of("hint", "value")),
            Map.entry("field", Set.of("key", "command", "suggestions", "referral", "rowSizing", "region")), Map.entry("mirror", Set.of("key")),
            Map.entry("display", Set.of("value")), Map.entry("notice", Set.of("value")),
            Map.entry("icon", Set.of("target", "icon", "value")), Map.entry("image", Set.of("asset", "alt")),
            Map.entry("convert", Set.of("target")), Map.entry("picker", Set.of("target")),
            Map.entry("bulk", Set.of("target", "value")), Map.entry("multi", Set.of("target", "value")),
            Map.entry("planner", Set.of("value")), Map.entry("footer", Set.of()),
            Map.entry("growthPrint", Set.of("selection", "value")),
            Map.entry("referenceLabel", Set.of("male", "female", "unknown")),
            Map.entry("catalogue", Set.of("target", "code", "value")),
            Map.entry("provider", Set.of("target", "value")), Map.entry("sync", Set.of("value")),
            Map.entry("imports", Set.of("target")));
    private static final Pattern DIMENSION = Pattern.compile("(?:[1-9][0-9]{0,2}|[12][0-9]{3})(?:px)?|(?:[1-9][0-9]?|100)%");
    private static final Pattern SPACING = Pattern.compile("0|[1-9][0-9]?(?:px|pt|em)");
    private static final Pattern IMAGE = Pattern.compile("assets/[a-zA-Z0-9][a-zA-Z0-9_.-]{0,110}[.]png");
    private static final Pattern GROUP = Pattern.compile("[a-z][a-z0-9-]{0,63}");
    private final JsonNode fields;
    private final Set<String> images;
    private final boolean referenceNotes;
    private final boolean single;
    private int routedPages;
    private final Set<Integer> navigation = new HashSet<>();
    private final Set<String> actions = new HashSet<>();
    private final Set<String> placed = new HashSet<>();
    private final Set<String> mirrors = new HashSet<>();
    private final Set<String> slots = new HashSet<>();
    private final Set<String> clearButtons = new HashSet<>();
    private final Set<String> dateTimes = new HashSet<>();
    private final Set<String> expected = new HashSet<>();
    private int nodes;
    private boolean hasReferral;

    private NativeGeometry(JsonNode fields, Set<String> images, boolean referenceNotes, boolean single) {
        this.single = single;
        this.referenceNotes = referenceNotes;
        this.fields = fields;
        this.images = images;
    }

    static void verify(JsonNode layout, JsonNode definition, JsonNode workflow, Set<String> images) throws IOException {
        var pages = layout.path("pages");
        check(layout.isObject() && layout.size() == 3 && layout.path("format").isInt()
                && layout.path("format").intValue() == 1 && pages.isArray() && !pages.isEmpty() && pages.size() <= 64
                && pages.size() == definition.path("pages").size(), "Invalid native page count or layout version");
        boolean single = pages.size() == 1;
        boolean embedded = "routed".equals(layout.path("navigation").path("mode").textValue());
        boolean pager = embedded || "pager".equals(layout.path("navigation").path("mode").textValue());
        boolean variant = "variant".equals(layout.path("navigation").path("mode").textValue());
        check(!(single || pager || variant) || "simple".equals(definition.path("profile").textValue()), "Invalid record profile");
        var validator = new NativeGeometry(definition.path("fields"), images,
                "assets/notes.pdf".equals(workflow.path("referenceNotes").textValue()), single);
        if (embedded) validator.routedPages = pages.size();
        validator.expectWorkflow(workflow, pager, pages.size());
        var typedDates = new HashSet<String>();
        if (workflow.has("manualDates")) {
            var manual = workflow.path("manualDates");
            check(embedded && manual.isArray(), "Unexpected manual date bindings");
            for (var item : manual) {
                String key = text(item, 128);
                check(typedDates.add(key) && "date".equals(validator.fields.path(key).path("valueType").textValue()),
                        "Invalid manual date");
            }
        }
        var navigation = layout.path("navigation");
        check("observations".equals(navigation.path("surface").textValue()) == workflow.has("worksheet"),
                "Invalid observation surface");
        if (workflow.has("worksheet")) {
            var model = workflow.path("worksheet");
            for (String group : List.of("facts", "regions", "clear")) {
                var keys = model.path(group);
                check(single && keys.isArray() && !keys.isEmpty(), "Invalid observation bindings");
                for (var key : keys) {
                    String name = text(key, 128);
                    check(name.matches("[A-Za-z0-9][A-Za-z0-9_.-]{0,127}")
                                    && validator.expected.add(group + ":" + name), "Invalid observation key");
                }
            }
        }
        boolean routed = validateNavigation(navigation, pages.size());
        if ("spread".equals(navigation.path("mode").textValue())) {
            check("visit-grid".equals(definition.path("profile").textValue()) && !workflow.has("pages")
                    && "assets/banner.png".equals(workflow.path("banner").textValue())
                    && images.contains("assets/banner.png"), "Invalid combined guide");
        }
        boolean catalogue = pager && "catalogue".equals(navigation.path("surface").textValue());
        check(catalogue == workflow.has("catalogues"), "Unexpected catalogue layout");
        boolean manualDates = (pager || variant || "links".equals(navigation.path("mode").textValue()))
                && "text".equals(navigation.path("calendar").textValue());

        if (navigation.has("actionField")) {
            var key = text(navigation.path("actionField"), 128);
            var field = validator.fields.path(key);
            check(single && "text".equals(field.path("type").textValue()) && !field.has("valueType")
                    && !field.path("readOnly").asBoolean() && !navigation.path("actionPosition").asText().equals("bottom"),
                    "Invalid toolbar choice");
        }
        if (routed) check(workflow.path("pages").size() == pages.size(), "Unbound navigation page");
        boolean hasSavedPrint = false;
        for (int i = 0; i < pages.size(); i++) {
            var page = pages.path(i);
            boolean savedPrint = variant && page.has("savedPrint");
            if (variant) validator.expected.add("footer:" + (i + 1));
            if (savedPrint) {
                check(!hasSavedPrint, "Multiple stored previews");
                validator.savedPrint(workflow.path("savedDetails"), page.path("savedPrint"), i + 1);
                hasSavedPrint = true;
            }
            check(page.isObject() && page.size() == (catalogue || savedPrint ? 2 : 1)
                    && page.path("items").isArray(), "Invalid layout page");
            check(!page.path("items").isEmpty(), "Empty layout page");
            if (catalogue) validator.catalogues(workflow.path("catalogues"), page.path("print"), i + 1);
            if (!routed) check(navigation.path("trailingNodes").intValue() <= page.path("items").size(),
                    "Invalid footer position");
            validator.expect(workflow.path("pages").path(i), i + 1);
            validator.resets(definition.path("pages").path(i).path("items"), i + 1, 0);
            validator.items(page.path("items"), i + 1, 0, false);
            if (embedded) {
                check(validator.navigation.size() == pages.size() - 1 && validator.actions.size() == 4,
                        "Missing routed page actions");
                validator.navigation.clear();
                validator.actions.clear();
            }
        }
        check(hasSavedPrint == workflow.has("savedDetails"), "Unbound stored preview fields");
        for (var field : validator.fields.properties()) {
            if ("date".equals(field.getValue().path("valueType").textValue())) {
                if (manualDates || typedDates.contains(field.getKey())) check(!field.getValue().path("readOnly").asBoolean(), "Manual date is protected");
                else validator.expected.add("calendar:" + field.getKey());
            }
        }
        check(validator.placed.size() == validator.fields.size(), "Layout omits clinical fields");
        check(validator.expected.equals(validator.slots), "Layout and workflow actions differ");
    }

    /** A stored preview can display saved answers and approved print-only columns, never inputs or commands. */
    private void savedPrint(JsonNode details, JsonNode preview, int page) throws IOException {
        check(details.isArray() && details.size() <= 128 && preview.isObject() && preview.size() == 2,
                "Invalid stored preview");
        text(preview.path("label"), 128);
        var remaining = new HashSet<String>();
        fields.properties().stream().filter(e -> e.getValue().path("page").intValue() == page)
                .forEach(e -> remaining.add(e.getKey()));
        for (var detail : details) {
            String key = text(detail, 128);
            check(!fields.has(key) && remaining.add(key), "Repeated preview detail");
        }
        savedItems(preview.path("items"), remaining, 0);
        check(remaining.isEmpty(), "Stored preview omits answers");
    }

    private void savedItems(JsonNode items, Set<String> remaining, int depth) throws IOException {
        check(depth <= 40 && items.isArray(), "Invalid preview nesting");
        for (var node : items) {
            check(++nodes <= 50_000, "Too many preview nodes");
            if (node.isTextual()) {
                check(node.textValue().length() <= 8192, "Excessive preview text");
            } else if ("saved".equals(node.path("kind").textValue())) {
                String key = text(node.path("key"), 128);
                check(node.size() == 3 && node.path("flag").isBoolean() && remaining.remove(key)
                        && (!fields.has(key) || node.get("flag").booleanValue() ==
                        "checkbox".equals(fields.get(key).path("type").textValue())), "Invalid preview answer");
            } else {
                check("element".equals(node.path("kind").textValue()) && TAGS.contains(text(node.path("tag"), 16))
                        && node.propertyStream().allMatch(e -> COMMON.contains(e.getKey())
                        || Set.of("tag", "items").contains(e.getKey())), "Invalid preview element");
                decorate(node);
                if (Set.of("br", "hr", "col").contains(node.path("tag").textValue()))
                    check(node.path("items").isEmpty(), "Invalid child");
                savedItems(node.path("items"), remaining, depth + 1);
            }
        }
    }

    /** Each printed selection must resolve through its own page's numbered catalogue. */
    private void catalogues(JsonNode catalogues, JsonNode report, int page) throws IOException {
        check(catalogues.isArray() && !catalogues.isEmpty() && catalogues.size() <= 256
                && report.isObject() && report.size() == 4 && report.path("details").isArray()
                && report.path("groups").isArray() && !report.path("groups").isEmpty(), "Invalid catalogue report");
        text(report.path("title"), 128);
        var remaining = new HashSet<String>();
        fields.properties().stream().filter(e -> e.getValue().path("page").intValue() == page)
                .forEach(e -> remaining.add(e.getKey()));
        for (var detail : report.path("details")) printedField(detail, remaining, "text");
        printedField(report.path("comments"), remaining, "textarea");
        int index = 0;
        for (var group : catalogues) {
            if (group.path("page").intValue() != page) continue;
            var row = report.path("groups").path(index++);
            var keys = group.path("keys");
            var codes = group.path("choices");
            check(row.isObject() && row.size() == 3 && keys.isArray() && !keys.isEmpty()
                    && codes.isArray() && !codes.isEmpty() && codes.size() <= 9999, "Incomplete catalogue");
            text(row.path("label"), 128);
            String target = text(row.path("target"), 128);
            check(target.equals(text(keys.path(0), 128))
                    && text(group.path("other"), 128).equals(writableText(row.path("other"), page))
                    && remaining.remove(row.path("other").textValue()),
                    "Invalid printed catalogue");
            for (var key : keys) check(remaining.remove(writableText(key, page)), "Repeated catalogue field");
            for (var code : codes) {
                String value = text(code, 4);
                check(value.matches("[1-9][0-9]{0,3}") && expected.add("catalogue:" + target + ":" + value),
                        "Invalid or duplicate catalogue choice");
            }
        }
        check(index == report.path("groups").size() && remaining.isEmpty(), "Incomplete printed report");
    }

    private void printedField(JsonNode detail, Set<String> remaining, String type) throws IOException {
        String key = text(detail.path("key"), 128);
        text(detail.path("label"), 128);
        check(detail.isObject() && detail.size() == 2 && remaining.remove(key)
                && type.equals(fields.path(key).path("type").textValue()), "Invalid printed field");
    }

    private void expectWorkflow(JsonNode workflow, boolean pager, int pages) throws IOException {
        if (workflow.has("growth")) {
            var selections = workflow.path("growth").path("selections");
            check(single && selections.isArray() && !selections.isEmpty(), "Invalid graph selections");
            expected.add("referenceLabel");
            for (var series : selections) {
                check(series.isArray() && !series.isEmpty() && series.size() <= 64, "Empty graph selection");
                for (var entry : series) {
                    String selection = text(entry, 64);
                    check(selection.matches("[a-zA-Z][a-zA-Z0-9]{0,63}") && expected.add("growthPrint:" + selection),
                            "Invalid graph selection");
                }
            }
        }
        if (workflow.has("secondaryProvider")) {
            check(routedPages > 0 && workflow.has("providerTarget"), "Unexpected additional provider");
            expected.add("provider:" + writableText(workflow.path("secondaryProvider"), 1));
        }
        if (workflow.has("observations")) {
            check(single, "Unexpected observation helpers");
            var helpers = workflow.path("observations");
            for (var kind : List.of("convert", "picker")) {
                var rows = helpers.path("convert".equals(kind) ? "conversions" : "pickers");
                check(rows.isArray(), "Missing observation helper list");
                for (var row : rows) {
                    check(expected.add(kind + ":" + writableText(row.path("key"), 1)), "Duplicate helper");
                }
            }
        }
        if (workflow.has("providerTarget")) {
            check(single || pager, "Unexpected provider lookup");
            expected.add("provider:" + writableText(workflow.path("providerTarget"), 1));
        }
        if (workflow.has("syncTargets")) {
            check(single, "Unexpected demographic copy");
            expectSync(workflow.path("syncTargets"), 1);
        }
        if (workflow.has("syncTargetsByPage")) {
            var groups = workflow.path("syncTargetsByPage");
            check(pager && groups.isArray() && groups.size() == pages, "Invalid demographic groups");
            for (int i = 0; i < pages; i++) expectSync(groups.path(i), i + 1);
        }
        if (workflow.has("timing")) {
            var entries = workflow.path("timing").path("dateTimes");
            check(entries.isArray(), "Invalid date and time fields");
            for (var field : entries) {
                check(single, "Unexpected timestamp");
                String key = writableText(field, 1);
                check(dateTimes.add(key), "Duplicate date and time field");
                expected.add("calendar:" + key);
            }
        }
    }

    private void expectSync(JsonNode targets, int page) throws IOException {
        var distinct = new HashSet<String>();
        check(targets.isArray() && !targets.isEmpty(), "Invalid demographic fields");
        for (var target : targets) check(distinct.add(writableText(target, page)), "Duplicate demographic field");
        expected.add("sync:" + page);
    }

    private String writableText(JsonNode target, int page) throws IOException {
        String key = text(target, 128);
        var field = fields.path(key);
        check(field.path("page").intValue() == page && "text".equals(field.path("type").textValue())
                && !field.has("valueType")
                && !field.has("measurement") && !field.path("readOnly").booleanValue(), "Invalid workflow field");
        return key;
    }

    private static boolean validateNavigation(JsonNode nav, int count) throws IOException {
        if (count == 1) {
            if (nav.has("plannerLabel")) text(nav.path("plannerLabel"), 128);
            if (nav.has("reviewPrompt")) text(nav.path("reviewPrompt"), 128);
            var lines = nav.path("trailingLines");
            if (nav.has("trailingLines")) check(lines.isInt() && lines.intValue() >= 1 && lines.intValue() <= 16,
                    "Invalid trailing lines");
            int size = 4 + (nav.has("actionField") ? 1 : 0) + (nav.has("plannerLabel") ? 1 : 0) + (nav.has("reviewPrompt") ? 1 : 0)
                    + (nav.has("trailingLines") ? 1 : 0);
            check(nav.isObject() && nav.size() == size
                    && "single".equals(nav.path("mode").textValue())
                    && Set.of("paper", "compact", "shaded", "plain", "blue", "linen", "peach", "cream", "lavender", "letter", "ruled", "slate", "observations")
                    .contains(text(nav.path("surface"), 16))
                    && Set.of("top", "bottom", "both").contains(text(nav.path("actionPosition"), 8))
                    && Set.of("left", "center").contains(text(nav.path("actionAlign"), 8)),
                    "Invalid single-page navigation");
            return true;
        }
        if ("variant".equals(nav.path("mode").textValue())) {
            boolean consult = nav.has("consultationLabel");
            check(count == 2 && nav.isObject() && nav.size() == (consult ? 6 : 5)
                    && "text".equals(nav.path("calendar").textValue())
                    && "straw".equals(nav.path("surface").textValue())
                    && "both".equals(nav.path("actionPosition").textValue()), "Invalid variant navigation");
            text(nav.path("plannerLabel"), 128);
            if (consult) text(nav.path("consultationLabel"), 128);
            return true;
        }
        if ("routed".equals(nav.path("mode").textValue())) {
            check(count >= 2 && nav.size() == 4 && "lavender".equals(nav.path("surface").textValue())
                    && nav.path("boldInputs").isBoolean() && nav.path("dirtyOnly").isBoolean(),
                    "Invalid routed navigation");
            return true;
        }
        if ("pager".equals(nav.path("mode").textValue())) {
            var labels = nav.path("labels");
            var lines = nav.path("trailingLines");
            boolean catalogue = "catalogue".equals(nav.path("surface").textValue());
            check(nav.isObject() && nav.size() == 7 && nav.path("inset").isBoolean()
                    && (catalogue ? "text".equals(nav.path("calendar").textValue())
                            : "lavender".equals(nav.path("surface").textValue()))
                    && Set.of("top", "both").contains(text(nav.path("actionPosition"), 8))
                    && labels.isArray() && labels.size() == count && lines.isArray() && lines.size() == count,
                    "Invalid page navigation");
            if (!catalogue) text(nav.path("label"), 128);
            for (var label : labels) {
                check(label.isObject() && label.size() == (label.has("detail") ? 2 : 1), "Unexpected label attribute");
                text(label.path("title"), 128);
                if (label.has("detail")) text(label.path("detail"), 128);
            }
            for (var line : lines) check(line.isInt() && line.intValue() >= 0 && line.intValue() <= 16,
                    "Invalid trailing lines");
            return true;
        }
        if ("tabs".equals(nav.path("mode").textValue())) {
            text(nav.path("allLabel"), 128);
            var tail = nav.path("trailingNodes");
            if (nav.has("bannerWidth")) {
                check(text(nav.path("bannerWidth"), 4).matches("(?:[1-9][0-9]?|100)%"), "Invalid banner width");
            }
            check(nav.size() == (nav.has("bannerWidth") ? 4 : 3)
                    && tail.isInt() && tail.intValue() >= 0 && tail.intValue() <= 64,
                    "Invalid tab configuration");
            return false;
        }
        if ("spread".equals(nav.path("mode").textValue())) {
            var tail = nav.path("trailingNodes");
            var secondary = nav.path("secondary");
            text(nav.path("bannerTitle"), 512);
            check(count >= 2 && nav.isObject() && nav.size() == (nav.has("actionLabels") ? 9 : 8)
                    && tail.isInt() && tail.intValue() >= 0 && tail.intValue() <= 64
                    && secondary.isArray() && secondary.size() == 1
                    && "about".equals(secondary.path(0).textValue()), "Invalid combined navigation");
            for (String key : Set.of("bannerWidth", "bannerHeight")) {
                String pixels = text(nav.path(key), 4);
                check(pixels.matches("[1-9][0-9]{0,3}") && Integer.parseInt(pixels) <= 4096,
                        "Invalid combined banner dimensions");
            }
            verifyGraphLinks(nav, count);
            verifyGuideActions(nav, count, true);
            return false;
        }
        if ("links".equals(nav.path("mode").textValue())) {
            verifyLinks(nav, count);
            return false;
        }
        var rows = nav.path("rows");
        var labels = nav.path("labels");
        check("rows".equals(nav.path("mode").textValue()) && nav.size() == 4 && rows.isArray()
                && labels.isArray() && labels.size() == count, "Invalid link groups");
        text(nav.path("label"), 128);
        for (var label : labels) text(label, 128);
        var used = new HashSet<Integer>();
        for (var row : rows) {
            check(row.isArray() && !row.isEmpty(), "Empty page link row");
            for (var link : row) check(link.isInt() && link.intValue() > 0 && link.intValue() <= count
                    && used.add(link.intValue()), "Invalid or repeated link");
        }
        check(used.size() == count, "Unreachable page");
        return true;
    }

    private static void verifyLinks(JsonNode nav, int count) throws IOException {
        var allowed = Set.of("mode", "labels", "trailingNodes", "graphSides", "graphLinks", "calendar",
                "actionLabels", "secondary");
        check(nav.propertyStream().allMatch(e -> allowed.contains(e.getKey()))
                && nav.path("labels").isArray() && nav.path("labels").size() == count
                && nav.path("trailingNodes").isInt() && nav.path("trailingNodes").intValue() >= 0
                && nav.path("trailingNodes").intValue() <= 64, "Invalid page link bar");
        for (var label : nav.get("labels")) text(label, 128);
        if (nav.has("calendar")) check("text".equals(nav.get("calendar").textValue()), "Invalid date input mode");
        if (nav.has("secondary")) {
            var secondary = nav.get("secondary");
            check(secondary.isArray() && secondary.size() == 2
                    && "printAll".equals(secondary.path(0).textValue()) && "about".equals(secondary.path(1).textValue()),
                    "Invalid guide command");
        }
        if (nav.has("graphSides") || nav.has("graphLinks")) verifyGraphLinks(nav, count);
        verifyGuideActions(nav, count, false);
    }

    private static void verifyGraphLinks(JsonNode nav, int count) throws IOException {
        check(nav.path("graphLinks").isArray() && nav.get("graphLinks").size() == 2
                && nav.path("graphSides").isArray() && nav.get("graphSides").size() == count, "Invalid graph controls");
        for (var label : nav.get("graphLinks")) text(label, 128);
        for (var locations : nav.get("graphSides")) {
            var sides = new HashSet<String>();
            check(locations.isArray() && locations.size() <= 2, "Invalid graph placement");
            for (var side : locations) {
                String position = text(side, 6);
                check(Set.of("top", "bottom").contains(position) && sides.add(position), "Repeated graph placement");
            }
        }
    }

    private static void verifyGuideActions(JsonNode nav, int count, boolean spread) throws IOException {
        if (nav.has("actionLabels")) {
            var labels = nav.get("actionLabels");
            var seen = new HashSet<String>();
            var actions = Map.of("save", "Save", "saveExit", "Save and Exit", "exit", "Exit", "browserPrint", "Print");
            check(labels.isArray() && !labels.isEmpty() && labels.size() <= count * (spread ? 10 : 8),
                    "Invalid action labels");
            for (var label : labels) {
                int number = label.path("page").intValue();
                String side = text(label.path("side"), 6);
                String key = text(label.path("key"), 16);
                String words = text(label.path("text"), 64);
                boolean joined = spread && label.path("joined").isBoolean() && label.path("joined").booleanValue();
                String approved = spread && "about".equals(key) ? "About" : actions.get(key);
                check(label.size() == (joined ? 5 : 4) && label.path("page").isInt() && number >= 1 && number <= count
                        && Set.of("top", "bottom").contains(side) && words.trim().equals(approved)
                        && words.matches("[A-Za-z ]+") && seen.add(number + ":" + side + ":" + key),
                        "Invalid action label");
            }
        }
    }

    private void resets(JsonNode items, int page, int depth) throws IOException {
        check(depth <= 40, "Excessive reset nesting");
        for (var item : items) {
            if ("reset".equals(item.path("kind").textValue())) {
                check(expected.add(resetKey(item, page)), "Duplicate reset");
            }
            if (item.has("items")) resets(item.get("items"), page, depth + 1);
        }
    }

    private String resetKey(JsonNode item, int page) throws IOException {
        var keys = item.path("keys");
        check(keys.isArray() && !keys.isEmpty() && keys.size() <= 128, "Missing reset fields");
        var seen = new HashSet<String>();
        for (var key : keys) {
            String name = text(key, 128);
            var field = fields.path(name);
            check(seen.add(name) && field.path("page").intValue() == page
                    && Set.of("checkbox", "radio").contains(field.path("type").asText(""))
                    && !field.path("readOnly").asBoolean(), "Invalid reset target");
        }
        return "reset:" + page + ":" + keys + ":" + text(item.path("value"), 128);
    }

    private void expect(JsonNode page, int number) throws IOException {
        for (var action : page.path("bulkChoices")) {
            var keys = action.path("keys");
            String first = text(keys.path(0), 128);
            expect("bulk", first, number);
            String type = text(fields.path(first).path("type"), 16);
            check(Set.of("checkbox", "radio").contains(type) && keys.isArray(), "Invalid bulk target");
            var members = new HashSet<String>();
            var groups = new HashSet<String>();
            for (var key : keys) {
                String name = text(key, 128);
                var field = fields.path(name);
                check(members.add(name) && type.equals(field.path("type").textValue())
                        && field.path("page").intValue() == number && !field.path("readOnly").asBoolean(),
                        "Invalid bulk member");
                if ("radio".equals(type)) {
                    check(groups.add(text(field.path("group"), 128)), "Conflicting bulk choices");
                }
            }
            check(members.contains(text(action.path("before"), 128)), "Missing bulk anchor");
            text(action.path("label"), 256);
        }
        if (page.has("multiSelect")) expect("multi", text(page.path("multiSelect").path("key"), 128), number);
        for (var entry : page.path("imports").properties()) expect("imports", entry.getKey(), number);
    }

    private void expect(String kind, String key, int page) throws IOException {
        check(fields.path(key).path("page").intValue() == page && expected.add(kind + ":" + key),
                "Repeated or displaced workflow action");
    }

    private void items(JsonNode items, int page, int depth, boolean inline) throws IOException {
        check(depth <= 40 && items.isArray(), "Invalid layout nesting");
        for (var node : items) {
            check(++nodes <= 50_000, "Too many layout nodes");
            if (node.isTextual()) {
                check(node.textValue().length() <= 8192, "Excessive display text");
                continue;
            }
            String kind = text(node.path("kind"), 32);
            var allowed = PROPERTIES.get(kind);
            check(allowed != null && node.propertyStream().allMatch(e -> COMMON.contains(e.getKey())
                    || allowed.contains(e.getKey())), "Unexpected layout component");
            check(!inline || "element".equals(kind), "Nested interactive caption");
            decorate(node);
            if (node.has("region")) check(slots.add("regions:" + text(node.get("region"), 128)), "Duplicate region");
            if (node.has("whenFact")) check(expected.contains("facts:" + text(node.get("whenFact"), 128)),
                    "Unknown observation condition");
            if (node.has("target")) {
                String target = text(node.get("target"), 128);
                check(fields.path(target).path("page").intValue() == page, "Invalid control target");
            }
            switch (kind) {
                case "element" -> {
                    String tag = text(node.path("tag"), 16);
                    check(TAGS.contains(tag) && (!node.has("target") || "label".equals(tag)), "Invalid layout tag");
                    if (node.has("group")) check(GROUP.matcher(text(node.get("group"), 64)).matches()
                            && Set.of("tr", "td", "table", "div").contains(tag), "Invalid height group");
                    if (Set.of("br", "hr", "col").contains(tag)) check(node.path("items").isEmpty(), "Invalid child");
                    items(node.path("items"), page, depth + 1, inline);
                }
                case "page" -> {
                    var link = node.path("page");
                    check(link.isInt() && link.intValue() >= 1 && link.intValue() <= routedPages
                            && link.intValue() != page && (!node.has("view") || node.path("view").booleanValue())
                            && !node.path("items").isEmpty(), "Invalid route");
                    if (!node.has("view")) navigation.add(link.intValue());
                    items(node.path("items"), page, depth + 1, true);
                }
                case "action" -> {
                    String action = text(node.path("action"), 32);
                    check(routedPages > 0 && Set.of("save", "saveExit", "exit", "browserPrint").contains(action),
                            "Unknown page action");
                    text(node.path("value"), 128);
                    actions.add(action);
                }
                case "report" -> {
                    check(routedPages > 0 && Set.of("risk", "scores", "pair", "all")
                            .contains(text(node.path("selection"), 32)), "Invalid report selection");
                    text(node.path("value"), 128);
                }
                case "hint" -> {
                    check(routedPages > 0, "Unexpected instruction");
                    text(node.path("value"), 128);
                    text(node.path("hint"), 1024);
                }
                case "fact" -> slots.add("facts:" + text(node.path("name"), 128));
                case "toggle" -> {
                    var sections = node.path("section");
                    check(sections.isArray() && !sections.isEmpty() && sections.size() <= 8
                            && expected.stream().anyMatch(k -> k.startsWith("regions:")), "Invalid region toggle");
                    var seen = new HashSet<String>();
                    for (var section : sections) {
                        String name = text(section, 128);
                        check(seen.add(name) && ("details".equals(name) || expected.contains("regions:" + name)),
                                "Invalid toggle target");
                    }
                    text(node.path("value"), 128);
                }
                case "clearChoice" -> {
                    String key = text(node.path("target"), 128);
                    check("radio".equals(fields.path(key).path("type").textValue()) && slots.add("clear:" + key),
                            "Invalid choice to clear");
                    text(node.path("value"), 128);
                }
                case "footer" -> check(node.size() == 1 && slots.add("footer:" + page), "Repeated footer");
                case "planner" -> {
                    check(expected.contains("footer:" + page) && node.size() == 2, "Invalid planner");
                    text(node.path("value"), 128);
                }
                case "growthPrint" -> {
                    text(node.path("value"), 128);
                    check(slots.add("growthPrint:" + text(node.path("selection"), 64)), "Repeated graph selection");
                }
                case "referenceLabel" -> {
                    for (String key : Set.of("male", "female", "unknown")) text(node.path(key), 128);
                    check(slots.add(kind), "Repeated reference label");
                }
                case "catalogue" -> {
                    text(node.path("value"), 128);
                    check(slots.add("catalogue:" + text(node.path("target"), 128) + ":" + text(node.path("code"), 4)),
                            "Duplicate catalogue choice");
                }
                case "reset" -> check(slots.add(resetKey(node, page)), "Repeated reset placement");
                case "caption" -> {
                    if (node.has("reference")) {
                        check(!node.has("notes") && !node.has("target")
                                && text(node.get("reference"), 64).matches("[a-zA-Z][a-zA-Z0-9_]{0,63}"),
                                "Invalid reference topic");
                    }
                    if (node.has("hint")) text(node.get("hint"), 1024);
                    if (node.has("notes")) check(node.get("notes").isBoolean()
                            && !(node.get("notes").booleanValue() && node.has("target")), "Ambiguous help target");
                    if (node.path("notes").booleanValue()) check(referenceNotes, "Missing reference notes");
                    if (node.has("target")) {
                        String type = fields.path(node.get("target").textValue()).path("measurement").asText("");
                        check(Set.of("WT", "HT", "HEAD", "BP", "HR").contains(type), "Missing measurement binding");
                    }
                    items(node.path("items"), page, depth + 1, true);
                }
                case "field", "mirror" -> bind(node, kind, page);
                case "image" -> {
                    String name = text(node.path("asset"), 128);
                    check(IMAGE.matcher(name).matches() && images.contains(name), "Unverified layout asset");
                    text(node.path("alt"), 1024);
                }
                case "icon" -> {
                    if (node.has("value")) {
                        check("calendar".equals(node.path("icon").textValue()), "Unexpected icon label");
                        text(node.path("value"), 128);
                    }
                    switch (node.path("icon").asText("")) {
                        case "check" -> check(!node.has("target"), "Unexpected check target");
                        case "calendar", "clear" -> {
                            String target = text(node.path("target"), 128);
                            var field = fields.path(target);
                            boolean timestamp = "calendar".equals(node.path("icon").textValue()) && dateTimes.contains(target);
                            check(field.path("page").intValue() == page
                                    && (timestamp || "date".equals(field.path("valueType").textValue())),
                                    "Date action requires a date on this page");
                            if ("clear".equals(node.path("icon").textValue())) {
                                check(clearButtons.add(target), "Repeated date clear");
                            } else {
                                addSlot(node, "calendar");
                            }
                        }
                        default -> throw new IOException("Unknown icon");
                    }
                }
                case "convert", "picker" -> {
                    writableText(node.path("target"), page);
                    addSlot(node, kind);
                }
                case "bulk", "multi", "imports" -> {
                    if (node.has("value")) text(node.get("value"), 128);
                    if ("bulk".equals(kind)) {
                        check(fields.path(node.path("target").asText()).path("page").intValue() == page,
                                "Displaced bulk action");
                    }
                    addSlot(node, kind);
                }
                case "provider", "sync" -> {
                    text(node.path("value"), 128);
                    if ("sync".equals(kind)) check(slots.add(kind + ":" + page), "Duplicate demographic action");
                    else addSlot(node, kind);
                }
                case "notice" -> text(node.path("value"), 8192);
                case "display" -> {
                    String detail = text(node.path("value"), 16);
                    check(single ? RECORD_DETAILS.contains(detail) : Set.of("age", "sex").contains(detail),
                            "Unknown patient display");
                }
                default -> throw new IOException("Unhandled layout component");
            }
        }
    }

    private void addSlot(JsonNode node, String kind) throws IOException {
        check(slots.add(kind + ":" + text(node.path("target"), 128)), "Repeated action");
    }

    /** Non-executable shortcuts. Ordered references are binding keys, never expressions. */
    private void command(JsonNode rule, String key, JsonNode field) throws IOException {
        String op = text(rule.path("op"), 32);
        String required = "weight-unit".equals(op) ? "select" : "text";
        check(routedPages > 0 && rule.isObject() && required.equals(field.path("type").textValue())
                && !field.path("readOnly").asBoolean(), "Invalid command field");
        int size = switch (op) {
            case "literal" -> {
                text(rule.path("text"), 256);
                yield 2;
            }
            case "choose", "site-choices" -> {
                var choices = rule.path("choices");
                check(choices.isArray() && !choices.isEmpty() && choices.size() <= 128, "Invalid choices");
                var seen = new HashSet<String>();
                for (var choice : choices) check(seen.add(text(choice, 256)), "Repeated choice");
                yield 2;
            }
            case "feet", "pounds", "site-default" -> 1;
            case "bmi", "bmi-confirm", "years", "weeks", "add-days", "weight-unit" -> {
                boolean date = !Set.of("bmi", "bmi-confirm", "weight-unit").contains(op);
                var keys = rule.path("inputs");
                int count = Set.of("add-days", "weight-unit").contains(op) ? 1 : 2;
                check(keys.isArray() && keys.size() == count, "Missing command inputs");
                var seen = new HashSet<String>();
                for (var item : keys) {
                    String name = text(item, 128);
                    var input = fields.path(name);
                    check(seen.add(name) && !name.equals(key) && "text".equals(input.path("type").textValue())
                            && date == "date".equals(input.path("valueType").textValue()), "Invalid command input");
                }
                boolean offset = Set.of("add-days", "weeks").contains(op);
                if (offset) {
                    var days = rule.path("days");
                    check(days.isInt() && days.intValue() >= 1 && days.intValue() <= 999, "Invalid day offset");
                }
                yield offset ? 3 : 2;
            }
            default -> throw new IOException("Invalid field command");
        };
        check(rule.size() == size, "Unexpected command property");
    }

    private void bind(JsonNode node, String kind, int page) throws IOException {
        String key = text(node.path("key"), 128);
        var field = fields.path(key);
        if ("mirror".equals(kind)) {
            check(placed.contains(key) && field.path("page").intValue() < page && mirrors.add(page + ":" + key)
                    && Set.of("text", "textarea").contains(field.path("type").asText("")), "Invalid mirror");
        } else {
            check(field.path("page").intValue() == page && placed.add(key), "Unknown, duplicate or displaced field");
            if (node.has("command")) command(node.get("command"), key, field);
            if (node.has("rowSizing")) {
                check("textarea".equals(field.path("type").textValue())
                        && "line-count".equals(node.path("rowSizing").textValue()), "Invalid textarea sizing rule");
            }
            if (node.has("referral")) {
                check(single && !hasReferral && !node.has("suggestions"), "Invalid referral selection");
                var selection = node.path("referral");
                check(selection.isObject() && selection.size() == 5, "Invalid referral mapping");
                text(selection.path("label"), 128);
                var roles = new HashSet<String>();
                for (String role : Set.of("number", "name", "address", "phone", "fax")) {
                    var destination = role.equals("number") ? key : text(selection.path(role), 128);
                    var target = fields.path(destination);
                    check(roles.add(destination) && target.path("page").intValue() == page
                            && !target.path("readOnly").booleanValue() && !target.has("valueType")
                            && !target.has("measurement") && ("text".equals(target.path("type").textValue())
                            || (role.equals("address") && "textarea".equals(target.path("type").textValue()))),
                            "Invalid referral destination");
                }
                hasReferral = true;
            }
            if (node.has("suggestions")) {
                var options = node.get("suggestions");
                check(options.isArray() && !options.isEmpty() && options.size() <= 128
                        && "text".equals(field.path("type").textValue()), "Unexpected suggestion list");
                var values = new HashSet<String>();
                for (var option : options) {
                    String value;
                    if (option.isTextual()) {
                        value = text(option, 256);
                    } else {
                        check(option.isObject() && option.size() == 2, "Invalid suggestion");
                        text(option.path("label"), 256);
                        value = option.path("value").textValue();
                        check(value != null && value.length() <= 256, "Invalid suggestion value");
                    }
                    check(!field.has("maxlength") || value.length() <= field.path("maxlength").intValue(),
                            "Suggestion exceeds field maxlength");
                    check(values.add(value), "Duplicate suggestion value");
                }
            }
        }
    }

    private static void decorate(JsonNode node) throws IOException {
        if (node.has("classes")) {
            var tokens = node.get("classes");
            check(tokens.isArray() && tokens.size() <= 16, "Invalid layout tokens");
            for (var token : tokens) check(TOKENS.contains(text(token, 64)), "Unknown layout token");
        }
        for (String part : Set.of("attrs", "style")) {
            if (!node.has(part)) continue;
            var map = node.get(part);
            check(map.isObject(), "Expected a presentation map");
            for (var pair : map.properties()) {
                String value = text(pair.getValue(), 512);
                check("attrs".equals(part) ? attribute(pair.getKey(), value) : style(pair.getKey(), value),
                        "Unsupported presentation property");
            }
        }
    }

    private static boolean attribute(String key, String value) {
        return switch (key) {
            case "height", "width" -> DIMENSION.matcher(value).matches();
            case "border", "cellpadding", "cellspacing" -> value.matches("[0-9]{1,2}");
            case "scope" -> "col".equals(value);
            case "colspan", "rowspan", "size", "rows", "cols", "start" -> value.matches("[1-9][0-9]{0,2}");
            case "align" -> Set.of("center", "left", "right").contains(value);
            case "valign" -> Set.of("middle", "bottom", "top").contains(value);
            case "nowrap" -> "nowrap".equals(value);
            case "tabindex" -> value.matches("[1-9][0-9]{0,2}");
            case "title", "placeholder" -> true;
            default -> false;
        };
    }

    private static boolean style(String key, String value) {
        return switch (key) {
            case "height", "width", "min-width", "max-width", "min-height", "max-height" ->
                    "auto".equals(value) || ((value.endsWith("%") || value.endsWith("px"))
                            && DIMENSION.matcher(value).matches());
            case "margin", "margin-left", "margin-right", "margin-top", "margin-bottom", "padding", "padding-left",
                    "padding-right", "padding-top", "padding-bottom" -> SPACING.matcher(value).matches();
            case "vertical-align" -> Set.of("bottom", "top", "middle").contains(value);
            case "text-align" -> Set.of("left", "center", "right").contains(value);
            case "font-size" -> value.matches("(?:[89]|1[0-9]|2[0-4])(?:pt|px)");
            case "font-style" -> "italic".equals(value) || "normal".equals(value);
            case "overflow" -> "auto".equals(value);
            case "border-collapse" -> Set.of("collapse", "separate").contains(value);
            case "flex-wrap" -> Set.of("wrap", "nowrap").contains(value);
            case "border" -> Set.of("none", "1px solid black", "1px solid whitesmoke", "3px solid black").contains(value);
            case "border-left", "border-right", "border-top", "border-bottom" ->
                    Set.of("1px solid black", "1px solid whitesmoke").contains(value);
            default -> false;
        };
    }

    private static String text(JsonNode value, int max) throws IOException {
        String text = value.textValue();
        check(text != null && !text.isBlank() && text.length() <= max, "Invalid layout text");
        return text;
    }

    private static void check(boolean valid, String message) throws IOException {
        if (!valid) throw new IOException(message);
    }
}
