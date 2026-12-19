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
    private static final String PAGES = "pages";
    private static final String NAVIGATION_KEY = "navigation";
    private static final String SURFACE = "surface";
    private static final String WORKSHEET = "worksheet";
    private static final String OBSERVATIONS = "observations";
    private static final String CALENDAR = "calendar";
    private static final String ACTION_FIELD = "actionField";
    private static final String ACTION_POSITION = "actionPosition";
    private static final String BOTTOM = "bottom";
    private static final String TRAILING_NODES = "trailingNodes";
    private static final String BANNER_WIDTH = "bannerWidth";
    private static final String SECONDARY = "secondary";
    private static final String GRAPH_LINKS = "graphLinks";
    private static final String GRAPH_SIDES = "graphSides";
    private static final String ACTION_LABELS = "actionLabels";
    private static final String ABOUT = "about";
    private static final String ATTRIBUTES = "attrs";
    private static final String CLASSES = "classes";
    private static final String WHEN_FACT = "whenFact";
    private static final String ITEMS = "items";
    private static final String REGION = "region";
    private static final String TARGET = "target";
    private static final String GROUP_KEY = "group";
    private static final String VALUE = "value";
    private static final String VALUE_TYPE = "valueType";
    private static final String READ_ONLY = "readOnly";
    private static final String SELECTION = "selection";
    private static final String ROW_SIZING = "rowSizing";
    private static final String REFERRAL = "referral";
    private static final String COMMAND = "command";
    private static final String SUGGESTIONS = "suggestions";
    private static final String NOTES = "notes";
    private static final String REFERENCE = "reference";
    private static final String ELEMENT = "element";
    private static final String CAPTION = "caption";
    private static final String LABEL = "label";
    private static final String RESET = "reset";
    private static final String ACTION = "action";
    private static final String MIRROR = "mirror";
    private static final String CONVERT = "convert";
    private static final String PICKER = "picker";
    private static final String MULTI = "multi";
    private static final String REFERENCE_LABEL = "referenceLabel";
    private static final String CATALOGUE = "catalogue";
    private static final String IMPORTS = "imports";
    private static final String CLEAR = "clear";
    private static final String CHECKBOX = "checkbox";
    private static final String TEXTAREA = "textarea";
    private static final String RADIO = "radio";
    private static final String MEASUREMENT = "measurement";
    private static final String DETAILS = "details";
    private static final String GROUPS = "groups";
    private static final String OTHER = "other";
    private static final String PROVIDER_TARGET = "providerTarget";
    private static final String PLANNER_LABEL = "plannerLabel";
    private static final String REVIEW_PROMPT = "reviewPrompt";
    private static final String TRAILING_LINES = "trailingLines";
    private static final String LAVENDER = "lavender";
    private static final String LABELS = "labels";
    private static final String DETAIL = "detail";
    private static final String TITLE = "title";
    private static final String CENTER = "center";
    private static final String RIGHT = "right";
    private static final String SPREAD = "spread";
    private static final String NOWRAP = "nowrap";
    private static final String FOOTER_SLOT = "footer:";
    private static final String REGION_SLOT = "regions:";
    private static final String WEIGHT_UNIT = "weight-unit";
    private static final String ADD_DAYS = "add-days";

    static final String ASSET = "assets/geometry.json";
    private static final Set<String> TAGS = Set.of("table", "thead", "tbody", "tfoot", "tr", "th", "td",
            "colgroup", "col", CAPTION, "div", "span", "p", "br", "hr", "b", "strong", "i", "em",
            "small", "sup", "sub", "u", "ul", "ol", "li", LABEL, "h1", "h2", "h3", "h4", "h5", "h6");
    private static final Set<String> TOKENS = Set.of("compact-end", "record-toolbar", "compact-lines",
            "answer", "boxed", "offset-column", "below", "offset",
            "alert-label", "amber", "balance", "body", "calculated",
            CENTER, "column", "dark", "double", "fill", "fine-heading", "first-pad", "first-shaded", "framed",
            "full", "hint", "ink", "inline", "inverse-heading", "left", "light", "link", "no-horizontal-rules",
            "option", "pad-bottom", "quad", "red", REFERENCE, RIGHT, "right-rule", "row", "row-rules",
            "ruled", "shaded-heading", "spaced", SPREAD, "stack", "subtitle", TITLE, "title-column", "top", "usual",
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
    private static final Set<String> COMMON = Set.of("kind", ATTRIBUTES, CLASSES, "style");
    private static final Map<String, Set<String>> PROPERTIES = Map.ofEntries(
            Map.entry(ELEMENT, Set.of(ITEMS, "tag", GROUP_KEY, TARGET, REGION, WHEN_FACT)),
            Map.entry("fact", Set.of("name")), Map.entry("toggle", Set.of("section", VALUE)),
            Map.entry("clearChoice", Set.of(TARGET, VALUE)),
            Map.entry(CAPTION, Set.of(ITEMS, TARGET, "hint", NOTES, REFERENCE)),
            Map.entry(RESET, Set.of("keys", VALUE)),
            Map.entry(ACTION, Set.of(ACTION, VALUE)), Map.entry("report", Set.of(SELECTION, VALUE)),
            Map.entry("page", Set.of("page", ITEMS, "view")), Map.entry("hint", Set.of("hint", VALUE)),
            Map.entry("field", Set.of("key", COMMAND, SUGGESTIONS, REFERRAL, ROW_SIZING, REGION)), Map.entry(MIRROR, Set.of("key")),
            Map.entry("display", Set.of(VALUE)), Map.entry("notice", Set.of(VALUE)),
            Map.entry("icon", Set.of(TARGET, "icon", VALUE)), Map.entry("image", Set.of("asset", "alt")),
            Map.entry(CONVERT, Set.of(TARGET)), Map.entry(PICKER, Set.of(TARGET)),
            Map.entry("bulk", Set.of(TARGET, VALUE)), Map.entry(MULTI, Set.of(TARGET, VALUE)),
            Map.entry("planner", Set.of(VALUE)), Map.entry("footer", Set.of()),
            Map.entry("growthPrint", Set.of(SELECTION, VALUE)),
            Map.entry(REFERENCE_LABEL, Set.of("male", "female", "unknown")),
            Map.entry(CATALOGUE, Set.of(TARGET, "code", VALUE)),
            Map.entry("provider", Set.of(TARGET, VALUE)), Map.entry("sync", Set.of(VALUE)),
            Map.entry(IMPORTS, Set.of(TARGET)));
    private static final Pattern LENGTH = Pattern.compile("(?:[1-9]\\d{0,2}|[12]\\d{3})(?:px)?");
    private static final Pattern PERCENTAGE = Pattern.compile("(?:[1-9]\\d?|100)%");
    private static final Pattern SPACING = Pattern.compile("0|[1-9]\\d?(?:px|pt|em)");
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

    private static boolean dimension(String value) {
        return LENGTH.matcher(value).matches() || PERCENTAGE.matcher(value).matches();
    }

    private NativeGeometry(JsonNode fields, Set<String> images, boolean referenceNotes, boolean single) {
        this.single = single;
        this.referenceNotes = referenceNotes;
        this.fields = fields;
        this.images = images;
    }

    static void verify(JsonNode layout, JsonNode definition, JsonNode workflow, Set<String> images) throws IOException {
        var pages = layout.path(PAGES);
        check(layout.isObject() && layout.size() == 3 && layout.path("format").isInt()
                && layout.path("format").intValue() == 1 && pages.isArray() && !pages.isEmpty() && pages.size() <= 64
                && pages.size() == definition.path(PAGES).size(), "Invalid native page count or layout version");
        boolean single = pages.size() == 1;
        boolean embedded = "routed".equals(layout.path(NAVIGATION_KEY).path("mode").textValue());
        boolean pager = embedded || "pager".equals(layout.path(NAVIGATION_KEY).path("mode").textValue());
        boolean variant = "variant".equals(layout.path(NAVIGATION_KEY).path("mode").textValue());
        check(!(single || pager || variant) || "simple".equals(definition.path("profile").textValue()), "Invalid record profile");
        var validator = new NativeGeometry(definition.path("fields"), images,
                "assets/notes.pdf".equals(workflow.path("referenceNotes").textValue()), single);
        if (embedded) validator.routedPages = pages.size();
        validator.expectWorkflow(workflow, pager, pages.size());
        var typedDates = validator.manualDateFields(workflow, embedded);
        var navigation = layout.path(NAVIGATION_KEY);
        validator.expectObservations(workflow, navigation);
        boolean routed = validateNavigation(navigation, pages.size());
        validator.verifySurface(navigation, definition, workflow);
        boolean catalogue = pager && CATALOGUE.equals(navigation.path(SURFACE).textValue());
        check(catalogue == workflow.has("catalogues"), "Unexpected catalogue layout");
        boolean manualDates = (pager || variant || "links".equals(navigation.path("mode").textValue()))
                && "text".equals(navigation.path(CALENDAR).textValue());
        validator.verifyToolbar(navigation);
        validator.verifyPages(pages, definition, workflow, navigation, routed, variant, catalogue);
        validator.verifyCoverage(typedDates, manualDates);
    }

    private Set<String> manualDateFields(JsonNode workflow, boolean embedded) throws IOException {
        var typedDates = new HashSet<String>();
        if (workflow.has("manualDates")) {
            var manual = workflow.path("manualDates");
            check(embedded && manual.isArray(), "Unexpected manual date bindings");
            for (var item : manual) {
                String key = text(item, 128);
                check(typedDates.add(key) && "date".equals(fields.path(key).path(VALUE_TYPE).textValue()),
                        "Invalid manual date");
            }
        }
        return typedDates;
    }

    private void expectObservations(JsonNode workflow, JsonNode navigation) throws IOException {
        check(OBSERVATIONS.equals(navigation.path(SURFACE).textValue()) == workflow.has(WORKSHEET),
                "Invalid observation surface");
        if (workflow.has(WORKSHEET)) {
            var model = workflow.path(WORKSHEET);
            for (String group : List.of("facts", "regions", CLEAR)) {
                var keys = model.path(group);
                check(single && keys.isArray() && !keys.isEmpty(), "Invalid observation bindings");
                for (var key : keys) {
                    String name = text(key, 128);
                    check(name.matches("[A-Za-z0-9][A-Za-z0-9_.-]{0,127}")
                                    && expected.add(group + ":" + name), "Invalid observation key");
                }
            }
        }
    }

    private void verifySurface(JsonNode navigation, JsonNode definition, JsonNode workflow) throws IOException {
        if (SPREAD.equals(navigation.path("mode").textValue())) {
            check("visit-grid".equals(definition.path("profile").textValue()) && !workflow.has(PAGES)
                    && "assets/banner.png".equals(workflow.path("banner").textValue())
                    && images.contains("assets/banner.png"), "Invalid combined guide");
        }
    }

    private void verifyToolbar(JsonNode navigation) throws IOException {
        if (navigation.has(ACTION_FIELD)) {
            var key = text(navigation.path(ACTION_FIELD), 128);
            var field = fields.path(key);
            check(single && "text".equals(field.path("type").textValue()) && !field.has(VALUE_TYPE)
                    && !field.path(READ_ONLY).asBoolean() && !navigation.path(ACTION_POSITION).asText().equals(BOTTOM),
                    "Invalid toolbar choice");
        }
    }

    private void verifyPages(JsonNode pages, JsonNode definition, JsonNode workflow, JsonNode nav,
                             boolean routed, boolean variant, boolean catalogue) throws IOException {
        if (routed) check(workflow.path(PAGES).size() == pages.size(), "Unbound navigation page");
        boolean hasSavedPrint = false;
        for (int i = 0; i < pages.size(); i++) {
            var page = pages.path(i);
            boolean savedPrint = variant && page.has("savedPrint");
            if (variant) expected.add(FOOTER_SLOT + (i + 1));
            if (savedPrint) {
                check(!hasSavedPrint, "Multiple stored previews");
                savedPrint(workflow.path("savedDetails"), page.path("savedPrint"), i + 1);
                hasSavedPrint = true;
            }
            verifyPageShape(page, catalogue || savedPrint);
            if (catalogue) catalogues(workflow.path("catalogues"), page.path("print"), i + 1);
            if (!routed) check(nav.path(TRAILING_NODES).intValue() <= page.path(ITEMS).size(),
                    "Invalid footer position");
            expect(workflow.path(PAGES).path(i), i + 1);
            resets(definition.path(PAGES).path(i).path(ITEMS), i + 1, 0);
            items(page.path(ITEMS), i + 1, 0, false);
            if (routedPages > 0) finishRoutedPage();
        }
        check(hasSavedPrint == workflow.has("savedDetails"), "Unbound stored preview fields");
    }

    private static void verifyPageShape(JsonNode page, boolean withPrint) throws IOException {
        check(page.isObject() && page.size() == (withPrint ? 2 : 1)
                && page.path(ITEMS).isArray(), "Invalid layout page");
        check(!page.path(ITEMS).isEmpty(), "Empty layout page");
    }

    private void finishRoutedPage() throws IOException {
        check(navigation.size() == routedPages - 1 && actions.size() == 4,
                "Missing routed page actions");
        navigation.clear();
        actions.clear();
    }

    private void verifyCoverage(Set<String> typedDates, boolean manualDates) throws IOException {
        for (var field : fields.properties()) {
            if ("date".equals(field.getValue().path(VALUE_TYPE).textValue())) {
                if (manualDates || typedDates.contains(field.getKey())) check(!field.getValue().path(READ_ONLY).asBoolean(), "Manual date is protected");
                else expected.add("calendar:" + field.getKey());
            }
        }
        check(placed.size() == fields.size(), "Layout omits clinical fields");
        check(expected.equals(slots), "Layout and workflow actions differ");
    }

    /** A stored preview can display saved answers and approved print-only columns, never inputs or commands. */
    private void savedPrint(JsonNode details, JsonNode preview, int page) throws IOException {
        check(details.isArray() && details.size() <= 128 && preview.isObject() && preview.size() == 2,
                "Invalid stored preview");
        text(preview.path(LABEL), 128);
        var remaining = new HashSet<String>();
        fields.properties().stream().filter(e -> e.getValue().path("page").intValue() == page)
                .forEach(e -> remaining.add(e.getKey()));
        for (var detail : details) {
            String key = text(detail, 128);
            check(!fields.has(key) && remaining.add(key), "Repeated preview detail");
        }
        savedItems(preview.path(ITEMS), remaining, 0);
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
                        CHECKBOX.equals(fields.get(key).path("type").textValue())), "Invalid preview answer");
            } else {
                check(ELEMENT.equals(node.path("kind").textValue()) && TAGS.contains(text(node.path("tag"), 16))
                        && node.propertyStream().allMatch(e -> COMMON.contains(e.getKey())
                        || Set.of("tag", ITEMS).contains(e.getKey())), "Invalid preview element");
                decorate(node);
                if (Set.of("br", "hr", "col").contains(node.path("tag").textValue()))
                    check(node.path(ITEMS).isEmpty(), "Invalid child");
                savedItems(node.path(ITEMS), remaining, depth + 1);
            }
        }
    }

    /** Each printed selection must resolve through its own page's numbered catalogue. */
    private void catalogues(JsonNode catalogues, JsonNode report, int page) throws IOException {
        check(catalogues.isArray() && !catalogues.isEmpty() && catalogues.size() <= 256
                && report.isObject() && report.size() == 4 && report.path(DETAILS).isArray()
                && report.path(GROUPS).isArray() && !report.path(GROUPS).isEmpty(), "Invalid catalogue report");
        text(report.path(TITLE), 128);
        var remaining = new HashSet<String>();
        fields.properties().stream().filter(e -> e.getValue().path("page").intValue() == page)
                .forEach(e -> remaining.add(e.getKey()));
        for (var detail : report.path(DETAILS)) printedField(detail, remaining, "text");
        printedField(report.path("comments"), remaining, TEXTAREA);
        int index = 0;
        for (var group : catalogues) {
            if (group.path("page").intValue() != page) continue;
            var row = report.path(GROUPS).path(index++);
            var keys = group.path("keys");
            var codes = group.path("choices");
            check(row.isObject() && row.size() == 3 && keys.isArray() && !keys.isEmpty()
                    && codes.isArray() && !codes.isEmpty() && codes.size() <= 9999, "Incomplete catalogue");
            text(row.path(LABEL), 128);
            String target = text(row.path(TARGET), 128);
            check(target.equals(text(keys.path(0), 128))
                    && text(group.path(OTHER), 128).equals(writableText(row.path(OTHER), page))
                    && remaining.remove(row.path(OTHER).textValue()),
                    "Invalid printed catalogue");
            for (var key : keys) check(remaining.remove(writableText(key, page)), "Repeated catalogue field");
            for (var code : codes) {
                String value = text(code, 4);
                check(value.matches("[1-9]\\d{0,3}") && expected.add("catalogue:" + target + ":" + value),
                        "Invalid or duplicate catalogue choice");
            }
        }
        check(index == report.path(GROUPS).size() && remaining.isEmpty(), "Incomplete printed report");
    }

    private void printedField(JsonNode detail, Set<String> remaining, String type) throws IOException {
        String key = text(detail.path("key"), 128);
        text(detail.path(LABEL), 128);
        check(detail.isObject() && detail.size() == 2 && remaining.remove(key)
                && type.equals(fields.path(key).path("type").textValue()), "Invalid printed field");
    }

    private void expectWorkflow(JsonNode workflow, boolean pager, int pages) throws IOException {
        if (workflow.has("growth")) expectGrowth(workflow);
        if (workflow.has("secondaryProvider")) {
            check(routedPages > 0 && workflow.has(PROVIDER_TARGET), "Unexpected additional provider");
            expected.add("provider:" + writableText(workflow.path("secondaryProvider"), 1));
        }
        if (workflow.has(OBSERVATIONS)) expectObservationHelpers(workflow);
        if (workflow.has(PROVIDER_TARGET)) {
            check(single || pager, "Unexpected provider lookup");
            expected.add("provider:" + writableText(workflow.path(PROVIDER_TARGET), 1));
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
        if (workflow.has("timing")) expectTimeFields(workflow);
    }

    private void expectGrowth(JsonNode workflow) throws IOException {
        var selections = workflow.path("growth").path("selections");
        check(single && selections.isArray() && !selections.isEmpty(), "Invalid graph selections");
        expected.add(REFERENCE_LABEL);
        for (var series : selections) {
            check(series.isArray() && !series.isEmpty() && series.size() <= 64, "Empty graph selection");
            for (var entry : series) {
                String selection = text(entry, 64);
                check(selection.matches("[a-zA-Z][a-zA-Z0-9]{0,63}") && expected.add("growthPrint:" + selection),
                        "Invalid graph selection");
            }
        }
    }

    private void expectObservationHelpers(JsonNode workflow) throws IOException {
        check(single, "Unexpected observation helpers");
        var helpers = workflow.path(OBSERVATIONS);
        for (var kind : List.of(CONVERT, PICKER)) {
            var rows = helpers.path(CONVERT.equals(kind) ? "conversions" : "pickers");
            check(rows.isArray(), "Missing observation helper list");
            for (var row : rows) {
                check(expected.add(kind + ":" + writableText(row.path("key"), 1)), "Duplicate helper");
            }
        }
    }

    private void expectTimeFields(JsonNode workflow) throws IOException {
        var entries = workflow.path("timing").path("dateTimes");
        check(entries.isArray(), "Invalid date and time fields");
        for (var field : entries) {
            check(single, "Unexpected timestamp");
            String key = writableText(field, 1);
            check(dateTimes.add(key), "Duplicate date and time field");
            expected.add("calendar:" + key);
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
                && !field.has(VALUE_TYPE)
                && !field.has(MEASUREMENT) && !field.path(READ_ONLY).booleanValue(), "Invalid workflow field");
        return key;
    }

    private static boolean validateNavigation(JsonNode nav, int count) throws IOException {
        if (count == 1) {
            verifySingle(nav);
            return true;
        }
        if ("variant".equals(nav.path("mode").textValue())) {
            verifyVariant(nav, count);
            return true;
        }
        if ("routed".equals(nav.path("mode").textValue())) {
            verifyRouted(nav, count);
            return true;
        }
        if ("pager".equals(nav.path("mode").textValue())) {
            verifyPager(nav, count);
            return true;
        }
        if ("tabs".equals(nav.path("mode").textValue())) {
            verifyTabs(nav);
            return false;
        }
        if (SPREAD.equals(nav.path("mode").textValue())) {
            verifySpread(nav, count);
            return false;
        }
        if ("links".equals(nav.path("mode").textValue())) {
            verifyLinks(nav, count);
            return false;
        }
        verifyRows(nav, count);
        return true;
    }

    private static void verifySingle(JsonNode nav) throws IOException {
        if (nav.has(PLANNER_LABEL)) text(nav.path(PLANNER_LABEL), 128);
        if (nav.has(REVIEW_PROMPT)) text(nav.path(REVIEW_PROMPT), 128);
        var lines = nav.path(TRAILING_LINES);
        if (nav.has(TRAILING_LINES)) check(lines.isInt() && lines.intValue() >= 1 && lines.intValue() <= 16,
                "Invalid trailing lines");
        int size = 4 + (nav.has(ACTION_FIELD) ? 1 : 0) + (nav.has(PLANNER_LABEL) ? 1 : 0) + (nav.has(REVIEW_PROMPT) ? 1 : 0)
                + (nav.has(TRAILING_LINES) ? 1 : 0);
        check(nav.isObject() && nav.size() == size
                && "single".equals(nav.path("mode").textValue())
                && Set.of("paper", "compact", "shaded", "plain", "blue", "linen", "peach", "cream", LAVENDER, "letter", "ruled", "slate", OBSERVATIONS)
                .contains(text(nav.path(SURFACE), 16))
                && Set.of("top", BOTTOM, "both").contains(text(nav.path(ACTION_POSITION), 8))
                && Set.of("left", CENTER).contains(text(nav.path("actionAlign"), 8)),
                "Invalid single-page navigation");
    }

    private static void verifyVariant(JsonNode nav, int count) throws IOException {
        boolean consult = nav.has("consultationLabel");
        check(count == 2 && nav.isObject() && nav.size() == (consult ? 6 : 5)
                && "text".equals(nav.path(CALENDAR).textValue())
                && "straw".equals(nav.path(SURFACE).textValue())
                && "both".equals(nav.path(ACTION_POSITION).textValue()), "Invalid variant navigation");
        text(nav.path(PLANNER_LABEL), 128);
        if (consult) text(nav.path("consultationLabel"), 128);
    }

    private static void verifyRouted(JsonNode nav, int count) throws IOException {
        check(count >= 2 && nav.size() == 4 && LAVENDER.equals(nav.path(SURFACE).textValue())
                && nav.path("boldInputs").isBoolean() && nav.path("dirtyOnly").isBoolean(),
                "Invalid routed navigation");
    }

    private static void verifyPager(JsonNode nav, int count) throws IOException {
        var labels = nav.path(LABELS);
        var lines = nav.path(TRAILING_LINES);
        boolean catalogue = CATALOGUE.equals(nav.path(SURFACE).textValue());
        check(nav.isObject() && nav.size() == 7 && nav.path("inset").isBoolean()
                && (catalogue ? "text".equals(nav.path(CALENDAR).textValue())
                        : LAVENDER.equals(nav.path(SURFACE).textValue()))
                && Set.of("top", "both").contains(text(nav.path(ACTION_POSITION), 8))
                && labels.isArray() && labels.size() == count && lines.isArray() && lines.size() == count,
                "Invalid page navigation");
        if (!catalogue) text(nav.path(LABEL), 128);
        for (var label : labels) {
            check(label.isObject() && label.size() == (label.has(DETAIL) ? 2 : 1), "Unexpected label attribute");
            text(label.path(TITLE), 128);
            if (label.has(DETAIL)) text(label.path(DETAIL), 128);
        }
        for (var line : lines) check(line.isInt() && line.intValue() >= 0 && line.intValue() <= 16,
                "Invalid trailing lines");
    }

    private static void verifyTabs(JsonNode nav) throws IOException {
        text(nav.path("allLabel"), 128);
        var tail = nav.path(TRAILING_NODES);
        if (nav.has(BANNER_WIDTH)) {
            check(PERCENTAGE.matcher(text(nav.path(BANNER_WIDTH), 4)).matches(), "Invalid banner width");
        }
        check(nav.size() == (nav.has(BANNER_WIDTH) ? 4 : 3)
                && tail.isInt() && tail.intValue() >= 0 && tail.intValue() <= 64,
                "Invalid tab configuration");
    }

    private static void verifySpread(JsonNode nav, int count) throws IOException {
        var tail = nav.path(TRAILING_NODES);
        var secondary = nav.path(SECONDARY);
        text(nav.path("bannerTitle"), 512);
        check(count >= 2 && nav.isObject() && nav.size() == (nav.has(ACTION_LABELS) ? 9 : 8)
                && tail.isInt() && tail.intValue() >= 0 && tail.intValue() <= 64
                && secondary.isArray() && secondary.size() == 1
                && ABOUT.equals(secondary.path(0).textValue()), "Invalid combined navigation");
        for (String key : Set.of(BANNER_WIDTH, "bannerHeight")) {
            String pixels = text(nav.path(key), 4);
            check(pixels.matches("[1-9]\\d{0,3}") && Integer.parseInt(pixels) <= 4096,
                    "Invalid combined banner dimensions");
        }
        verifyGraphLinks(nav, count);
        verifyGuideActions(nav, count, true);
    }

    private static void verifyRows(JsonNode nav, int count) throws IOException {
        var rows = nav.path("rows");
        var labels = nav.path(LABELS);
        check("rows".equals(nav.path("mode").textValue()) && nav.size() == 4 && rows.isArray()
                && labels.isArray() && labels.size() == count, "Invalid link groups");
        text(nav.path(LABEL), 128);
        for (var label : labels) text(label, 128);
        var used = new HashSet<Integer>();
        for (var row : rows) {
            check(row.isArray() && !row.isEmpty(), "Empty page link row");
            for (var link : row) check(link.isInt() && link.intValue() > 0 && link.intValue() <= count
                    && used.add(link.intValue()), "Invalid or repeated link");
        }
        check(used.size() == count, "Unreachable page");
    }

    private static void verifyLinks(JsonNode nav, int count) throws IOException {
        var allowed = Set.of("mode", LABELS, TRAILING_NODES, GRAPH_SIDES, GRAPH_LINKS, CALENDAR,
                ACTION_LABELS, SECONDARY);
        check(nav.propertyStream().allMatch(e -> allowed.contains(e.getKey()))
                && nav.path(LABELS).isArray() && nav.path(LABELS).size() == count
                && nav.path(TRAILING_NODES).isInt() && nav.path(TRAILING_NODES).intValue() >= 0
                && nav.path(TRAILING_NODES).intValue() <= 64, "Invalid page link bar");
        for (var label : nav.get(LABELS)) text(label, 128);
        if (nav.has(CALENDAR)) check("text".equals(nav.get(CALENDAR).textValue()), "Invalid date input mode");
        if (nav.has(SECONDARY)) {
            var secondary = nav.get(SECONDARY);
            check(secondary.isArray() && secondary.size() == 2
                    && "printAll".equals(secondary.path(0).textValue()) && ABOUT.equals(secondary.path(1).textValue()),
                    "Invalid guide command");
        }
        if (nav.has(GRAPH_SIDES) || nav.has(GRAPH_LINKS)) verifyGraphLinks(nav, count);
        verifyGuideActions(nav, count, false);
    }

    private static void verifyGraphLinks(JsonNode nav, int count) throws IOException {
        check(nav.path(GRAPH_LINKS).isArray() && nav.get(GRAPH_LINKS).size() == 2
                && nav.path(GRAPH_SIDES).isArray() && nav.get(GRAPH_SIDES).size() == count, "Invalid graph controls");
        for (var label : nav.get(GRAPH_LINKS)) text(label, 128);
        for (var locations : nav.get(GRAPH_SIDES)) {
            var sides = new HashSet<String>();
            check(locations.isArray() && locations.size() <= 2, "Invalid graph placement");
            for (var side : locations) {
                String position = text(side, 6);
                check(Set.of("top", BOTTOM).contains(position) && sides.add(position), "Repeated graph placement");
            }
        }
    }

    private static void verifyGuideActions(JsonNode nav, int count, boolean spread) throws IOException {
        if (nav.has(ACTION_LABELS)) {
            var labels = nav.get(ACTION_LABELS);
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
                String approved = spread && ABOUT.equals(key) ? "About" : actions.get(key);
                check(label.size() == (joined ? 5 : 4) && label.path("page").isInt() && number >= 1 && number <= count
                        && Set.of("top", BOTTOM).contains(side) && words.trim().equals(approved)
                        && words.matches("[A-Za-z ]+") && seen.add(number + ":" + side + ":" + key),
                        "Invalid action label");
            }
        }
    }

    private void resets(JsonNode items, int page, int depth) throws IOException {
        check(depth <= 40, "Excessive reset nesting");
        for (var item : items) {
            if (RESET.equals(item.path("kind").textValue())) {
                check(expected.add(resetKey(item, page)), "Duplicate reset");
            }
            if (item.has(ITEMS)) resets(item.get(ITEMS), page, depth + 1);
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
                    && Set.of(CHECKBOX, RADIO).contains(field.path("type").asText(""))
                    && !field.path(READ_ONLY).asBoolean(), "Invalid reset target");
        }
        return "reset:" + page + ":" + keys + ":" + text(item.path(VALUE), 128);
    }

    private void expect(JsonNode page, int number) throws IOException {
        for (var action : page.path("bulkChoices")) {
            var keys = action.path("keys");
            String first = text(keys.path(0), 128);
            expect("bulk", first, number);
            String type = text(fields.path(first).path("type"), 16);
            check(Set.of(CHECKBOX, RADIO).contains(type) && keys.isArray(), "Invalid bulk target");
            var members = new HashSet<String>();
            var groups = new HashSet<String>();
            for (var key : keys) {
                String name = text(key, 128);
                var field = fields.path(name);
                check(members.add(name) && type.equals(field.path("type").textValue())
                        && field.path("page").intValue() == number && !field.path(READ_ONLY).asBoolean(),
                        "Invalid bulk member");
                if (RADIO.equals(type)) {
                    check(groups.add(text(field.path(GROUP_KEY), 128)), "Conflicting bulk choices");
                }
            }
            check(members.contains(text(action.path("before"), 128)), "Missing bulk anchor");
            text(action.path(LABEL), 256);
        }
        if (page.has("multiSelect")) expect(MULTI, text(page.path("multiSelect").path("key"), 128), number);
        for (var entry : page.path(IMPORTS).properties()) expect(IMPORTS, entry.getKey(), number);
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
            String kind = componentKind(node, inline, page);
            validateComponent(node, kind, page, depth, inline);
        }
    }

    private String componentKind(JsonNode node, boolean inline, int page) throws IOException {
        String kind = text(node.path("kind"), 32);
        var allowed = PROPERTIES.get(kind);
        check(allowed != null && node.propertyStream().allMatch(e -> COMMON.contains(e.getKey())
                || allowed.contains(e.getKey())), "Unexpected layout component");
        check(!inline || ELEMENT.equals(kind), "Nested interactive caption");
        decorate(node);
        if (node.has(REGION)) check(slots.add(REGION_SLOT + text(node.get(REGION), 128)), "Duplicate region");
        if (node.has(WHEN_FACT)) check(expected.contains("facts:" + text(node.get(WHEN_FACT), 128)),
                "Unknown observation condition");
        if (node.has(TARGET)) {
            String target = text(node.get(TARGET), 128);
            check(fields.path(target).path("page").intValue() == page, "Invalid control target");
        }
        return kind;
    }

    private void validateComponent(JsonNode node, String kind, int page, int depth, boolean inline) throws IOException {
        switch (kind) {
            case ELEMENT -> element(node, page, depth, inline);
            case "page" -> pageLink(node, page, depth);
            case ACTION -> {
                String action = text(node.path(ACTION), 32);
                check(routedPages > 0 && Set.of("save", "saveExit", "exit", "browserPrint").contains(action),
                        "Unknown page action");
                text(node.path(VALUE), 128);
                actions.add(action);
            }
            case "report" -> {
                check(routedPages > 0 && Set.of("risk", "scores", "pair", "all")
                        .contains(text(node.path(SELECTION), 32)), "Invalid report selection");
                text(node.path(VALUE), 128);
            }
            case "hint" -> {
                check(routedPages > 0, "Unexpected instruction");
                text(node.path(VALUE), 128);
                text(node.path("hint"), 1024);
            }
            case "fact" -> slots.add("facts:" + text(node.path("name"), 128));
            case "toggle" -> toggle(node);
            case "clearChoice" -> {
                String key = text(node.path(TARGET), 128);
                check(RADIO.equals(fields.path(key).path("type").textValue()) && slots.add("clear:" + key),
                        "Invalid choice to clear");
                text(node.path(VALUE), 128);
            }
            case "footer" -> check(node.size() == 1 && slots.add(FOOTER_SLOT + page), "Repeated footer");
            case "planner" -> {
                check(expected.contains(FOOTER_SLOT + page) && node.size() == 2, "Invalid planner");
                text(node.path(VALUE), 128);
            }
            case "growthPrint" -> {
                text(node.path(VALUE), 128);
                check(slots.add("growthPrint:" + text(node.path(SELECTION), 64)), "Repeated graph selection");
            }
            case REFERENCE_LABEL -> {
                for (String key : Set.of("male", "female", "unknown")) text(node.path(key), 128);
                check(slots.add(kind), "Repeated reference label");
            }
            case CATALOGUE -> {
                text(node.path(VALUE), 128);
                check(slots.add("catalogue:" + text(node.path(TARGET), 128) + ":" + text(node.path("code"), 4)),
                        "Duplicate catalogue choice");
            }
            case RESET -> check(slots.add(resetKey(node, page)), "Repeated reset placement");
            case CAPTION -> caption(node, page, depth);
            case "field", MIRROR -> bind(node, kind, page);
            case "image" -> {
                String name = text(node.path("asset"), 128);
                check(IMAGE.matcher(name).matches() && images.contains(name), "Unverified layout asset");
                text(node.path("alt"), 1024);
            }
            case "icon" -> icon(node, page);
            case CONVERT, PICKER -> {
                writableText(node.path(TARGET), page);
                addSlot(node, kind);
            }
            case "bulk", MULTI, IMPORTS -> bulkAction(node, kind, page);
            case "provider", "sync" -> providerAction(node, kind, page);
            case "notice" -> text(node.path(VALUE), 8192);
            case "display" -> display(node);
            default -> throw new IOException("Unhandled layout component");
        }
    }

    private void element(JsonNode node, int page, int depth, boolean inline) throws IOException {
        String tag = text(node.path("tag"), 16);
        check(TAGS.contains(tag) && (!node.has(TARGET) || LABEL.equals(tag)), "Invalid layout tag");
        if (node.has(GROUP_KEY)) check(GROUP.matcher(text(node.get(GROUP_KEY), 64)).matches()
                && Set.of("tr", "td", "table", "div").contains(tag), "Invalid height group");
        if (Set.of("br", "hr", "col").contains(tag)) check(node.path(ITEMS).isEmpty(), "Invalid child");
        items(node.path(ITEMS), page, depth + 1, inline);
    }

    private void pageLink(JsonNode node, int page, int depth) throws IOException {
        var link = node.path("page");
        check(link.isInt() && link.intValue() >= 1 && link.intValue() <= routedPages
                && link.intValue() != page && (!node.has("view") || node.path("view").booleanValue())
                && !node.path(ITEMS).isEmpty(), "Invalid route");
        if (!node.has("view")) navigation.add(link.intValue());
        items(node.path(ITEMS), page, depth + 1, true);
    }

    private void toggle(JsonNode node) throws IOException {
        var sections = node.path("section");
        check(sections.isArray() && !sections.isEmpty() && sections.size() <= 8
                && expected.stream().anyMatch(k -> k.startsWith(REGION_SLOT)), "Invalid region toggle");
        var seen = new HashSet<String>();
        for (var section : sections) {
            String name = text(section, 128);
            check(seen.add(name) && (DETAILS.equals(name) || expected.contains(REGION_SLOT + name)),
                    "Invalid toggle target");
        }
        text(node.path(VALUE), 128);
    }

    private void caption(JsonNode node, int page, int depth) throws IOException {
        if (node.has(REFERENCE)) {
            check(!node.has(NOTES) && !node.has(TARGET)
                    && text(node.get(REFERENCE), 64).matches("[a-zA-Z][a-zA-Z\\d_]{0,63}"),
                    "Invalid reference topic");
        }
        if (node.has("hint")) text(node.get("hint"), 1024);
        if (node.has(NOTES)) check(node.get(NOTES).isBoolean()
                && !(node.get(NOTES).booleanValue() && node.has(TARGET)), "Ambiguous help target");
        if (node.path(NOTES).booleanValue()) check(referenceNotes, "Missing reference notes");
        if (node.has(TARGET)) {
            String type = fields.path(node.get(TARGET).textValue()).path(MEASUREMENT).asText("");
            check(Set.of("WT", "HT", "HEAD", "BP", "HR").contains(type), "Missing measurement binding");
        }
        items(node.path(ITEMS), page, depth + 1, true);
    }

    private void icon(JsonNode node, int page) throws IOException {
        if (node.has(VALUE)) {
            check(CALENDAR.equals(node.path("icon").textValue()), "Unexpected icon label");
            text(node.path(VALUE), 128);
        }
        switch (node.path("icon").asText("")) {
            case "check" -> check(!node.has(TARGET), "Unexpected check target");
            case CALENDAR, CLEAR -> {
                String target = text(node.path(TARGET), 128);
                var field = fields.path(target);
                boolean timestamp = CALENDAR.equals(node.path("icon").textValue()) && dateTimes.contains(target);
                check(field.path("page").intValue() == page
                        && (timestamp || "date".equals(field.path(VALUE_TYPE).textValue())),
                        "Date action requires a date on this page");
                if (CLEAR.equals(node.path("icon").textValue())) {
                    check(clearButtons.add(target), "Repeated date clear");
                } else {
                    addSlot(node, CALENDAR);
                }
            }
            default -> throw new IOException("Unknown icon");
        }
    }

    private void bulkAction(JsonNode node, String kind, int page) throws IOException {
        if (node.has(VALUE)) text(node.get(VALUE), 128);
        if ("bulk".equals(kind)) {
            check(fields.path(node.path(TARGET).asText()).path("page").intValue() == page,
                    "Displaced bulk action");
        }
        addSlot(node, kind);
    }

    private void providerAction(JsonNode node, String kind, int page) throws IOException {
        text(node.path(VALUE), 128);
        if ("sync".equals(kind)) check(slots.add(kind + ":" + page), "Duplicate demographic action");
        else addSlot(node, kind);
    }

    private void display(JsonNode node) throws IOException {
        String detail = text(node.path(VALUE), 16);
        check(single ? RECORD_DETAILS.contains(detail) : Set.of("age", "sex").contains(detail),
                "Unknown patient display");
    }

    private void addSlot(JsonNode node, String kind) throws IOException {
        check(slots.add(kind + ":" + text(node.path(TARGET), 128)), "Repeated action");
    }

    /** Non-executable shortcuts. Ordered references are binding keys, never expressions. */
    private void command(JsonNode rule, String key, JsonNode field) throws IOException {
        String op = text(rule.path("op"), 32);
        String required = WEIGHT_UNIT.equals(op) ? "select" : "text";
        check(routedPages > 0 && rule.isObject() && required.equals(field.path("type").textValue())
                && !field.path(READ_ONLY).asBoolean(), "Invalid command field");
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
            case "bmi", "bmi-confirm", "years", "weeks", ADD_DAYS, WEIGHT_UNIT -> {
                boolean date = !Set.of("bmi", "bmi-confirm", WEIGHT_UNIT).contains(op);
                var keys = rule.path("inputs");
                int count = Set.of(ADD_DAYS, WEIGHT_UNIT).contains(op) ? 1 : 2;
                check(keys.isArray() && keys.size() == count, "Missing command inputs");
                var seen = new HashSet<String>();
                for (var item : keys) {
                    String name = text(item, 128);
                    var input = fields.path(name);
                    check(seen.add(name) && !name.equals(key) && "text".equals(input.path("type").textValue())
                            && date == "date".equals(input.path(VALUE_TYPE).textValue()), "Invalid command input");
                }
                boolean offset = Set.of(ADD_DAYS, "weeks").contains(op);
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
        if (MIRROR.equals(kind)) {
            check(placed.contains(key) && field.path("page").intValue() < page && mirrors.add(page + ":" + key)
                    && Set.of("text", TEXTAREA).contains(field.path("type").asText("")), "Invalid mirror");
            return;
        }
        check(field.path("page").intValue() == page && placed.add(key), "Unknown, duplicate or displaced field");
        if (node.has(COMMAND)) command(node.get(COMMAND), key, field);
        if (node.has(ROW_SIZING)) {
            check(TEXTAREA.equals(field.path("type").textValue())
                    && "line-count".equals(node.path(ROW_SIZING).textValue()), "Invalid textarea sizing rule");
        }
        if (node.has(REFERRAL)) referral(node, key, page);
        if (node.has(SUGGESTIONS)) suggestions(node.get(SUGGESTIONS), field);
    }

    private void referral(JsonNode node, String key, int page) throws IOException {
        check(single && !hasReferral && !node.has(SUGGESTIONS), "Invalid referral selection");
        var selection = node.path(REFERRAL);
        check(selection.isObject() && selection.size() == 5, "Invalid referral mapping");
        text(selection.path(LABEL), 128);
        var roles = new HashSet<String>();
        for (String role : Set.of("number", "name", "address", "phone", "fax")) {
            var destination = role.equals("number") ? key : text(selection.path(role), 128);
            var target = fields.path(destination);
            check(roles.add(destination) && target.path("page").intValue() == page
                    && !target.path(READ_ONLY).booleanValue() && !target.has(VALUE_TYPE)
                    && !target.has(MEASUREMENT) && ("text".equals(target.path("type").textValue())
                    || (role.equals("address") && TEXTAREA.equals(target.path("type").textValue()))),
                    "Invalid referral destination");
        }
        hasReferral = true;
    }

    private static void suggestions(JsonNode options, JsonNode field) throws IOException {
        check(options.isArray() && !options.isEmpty() && options.size() <= 128
                && "text".equals(field.path("type").textValue()), "Unexpected suggestion list");
        var values = new HashSet<String>();
        for (var option : options) {
            String value;
            if (option.isTextual()) {
                value = text(option, 256);
            } else {
                check(option.isObject() && option.size() == 2, "Invalid suggestion");
                text(option.path(LABEL), 256);
                value = option.path(VALUE).textValue();
                check(value != null && value.length() <= 256, "Invalid suggestion value");
            }
            check(!field.has("maxlength") || value.length() <= field.path("maxlength").intValue(),
                    "Suggestion exceeds field maxlength");
            check(values.add(value), "Duplicate suggestion value");
        }
    }

    private static void decorate(JsonNode node) throws IOException {
        if (node.has(CLASSES)) {
            var tokens = node.get(CLASSES);
            check(tokens.isArray() && tokens.size() <= 16, "Invalid layout tokens");
            for (var token : tokens) check(TOKENS.contains(text(token, 64)), "Unknown layout token");
        }
        for (String part : Set.of(ATTRIBUTES, "style")) {
            if (!node.has(part)) continue;
            var map = node.get(part);
            check(map.isObject(), "Expected a presentation map");
            for (var pair : map.properties()) {
                String value = text(pair.getValue(), 512);
                check(ATTRIBUTES.equals(part) ? attribute(pair.getKey(), value) : style(pair.getKey(), value),
                        "Unsupported presentation property");
            }
        }
    }

    private static boolean attribute(String key, String value) {
        return switch (key) {
            case "height", "width" -> dimension(value);
            case "border", "cellpadding", "cellspacing" -> value.matches("\\d{1,2}");
            case "scope" -> "col".equals(value);
            case "colspan", "rowspan", "size", "rows", "cols", "start" -> value.matches("[1-9]\\d{0,2}");
            case "align" -> Set.of(CENTER, "left", RIGHT).contains(value);
            case "valign" -> Set.of("middle", BOTTOM, "top").contains(value);
            case NOWRAP -> NOWRAP.equals(value);
            case "tabindex" -> value.matches("[1-9]\\d{0,2}");
            case TITLE, "placeholder" -> true;
            default -> false;
        };
    }

    private static boolean style(String key, String value) {
        return switch (key) {
            case "height", "width", "min-width", "max-width", "min-height", "max-height" ->
                    "auto".equals(value) || ((value.endsWith("%") || value.endsWith("px"))
                            && dimension(value));
            case "margin", "margin-left", "margin-right", "margin-top", "margin-bottom", "padding", "padding-left",
                    "padding-right", "padding-top", "padding-bottom" -> SPACING.matcher(value).matches();
            case "vertical-align" -> Set.of(BOTTOM, "top", "middle").contains(value);
            case "text-align" -> Set.of("left", CENTER, RIGHT).contains(value);
            case "font-size" -> value.matches("(?:[89]|1\\d|2[0-4])(?:pt|px)");
            case "font-style" -> "italic".equals(value) || "normal".equals(value);
            case "overflow" -> "auto".equals(value);
            case "border-collapse" -> Set.of("collapse", "separate").contains(value);
            case "flex-wrap" -> Set.of("wrap", NOWRAP).contains(value);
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
