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

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.form.structured.model.FieldValueRules;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Action;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Completion;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.DateOrder;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.DoubleClick;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Enter;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Field;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Semantics;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.ValueType;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Visit;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Extract declarative bindings after package integrity checks.
 * @since 2026-12-19
 */
public final class FormBindingParser {
    /** Mandatory post metadata shared with the controller. These names cannot identify fields. */
    public static final Set<String> SUBMISSION_HEADERS = Set.of("form_class", "form_link", "demographic_no", "formId",
            "formCreated", "studyID", "structuredEditor", "confirmedIncomplete", "submit");
    private static final Set<String> OPTIONAL_HEADERS = Set.of("nextPage", "appointmentNo", "nativePatch", "nativeSelection",
            "confirmedRanges", "CSRF-TOKEN");
    static final int BYTE_LIMIT = 2 * 1024 * 1024;
    private static final Pattern IMAGE = Pattern.compile("assets/[A-Za-z0-9][A-Za-z0-9_.-]{0,110}[.]png");
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]{0,127}");
    private static final Set<String> META = Set.of("schema", "id", "edition", "locale", "profile",
            "title", "license", "fields", "pages", "visits", "actions", "completion");
    // These otherwise valid names collide with inherited properties of a browser record.
    private static final Set<String> RESERVED = Set.of("constructor", "hasOwnProperty", "isPrototypeOf",
            "propertyIsEnumerable", "toString", "valueOf", "toLocaleString");
    private static final Set<String> STYLES = Set.of("nowrap", "aligned", "option", "wide", "limit", "bottom",
            "gap", "mark", "heading", "measurement", "visit", "compact", "title", "choice", "pad", "tiny",
            "fixed", "division", "data", "delete",
            "assessment", "subject", "question", "section-title", "paper", "top", "red", "amber");
    private static final Set<String> FIELD = Set.of("type", "page", "group", "readOnly", "options",
            "size", "rows", "maxlength", "cols", "measurement", "shade", "emptyHint",
            "valueType", "dateFormat", "minYear", "maxYear", "enter", "doubleClick", "integerDigits", "scale", "required", "invalidMessage");
    private static final Set<String> SEMANTIC_KEYS = Set.of("valueType", "dateFormat", "minYear", "maxYear", "enter", "doubleClick",
            "integerDigits", "scale", "required", "invalidMessage");
    private static final Set<String> NODE = Set.of("kind", "items", "key", "target", "value", "icon",
            "keys", "asset", "alt", "rows", "cols", "size",
            "hint", "notes", "align", "percent", "styles", "ruled", "rowspan", "colspan", "height", "spacing", "padding");
    private static final Set<String> CONTAINERS = Set.of("grid", "row", "cell", "heading", "small", "block",
            "paragraph", "caption", "italic", "bold", "label", "span", "underline", "sup", "bullet");
    private static final ObjectMapper JSON = new ObjectMapper(JsonFactory.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .streamReadConstraints(StreamReadConstraints.builder()
                    .maxNestingDepth(90).maxStringLength(8192).maxNameLength(128).maxNumberLength(16)
                    .maxTokenCount(300_000).build()).build())
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private static final ObjectMapper CHANGES = new ObjectMapper(JsonFactory.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(2).maxStringLength(65_535)
                    .maxNameLength(128).maxNumberLength(16).maxTokenCount(20_002).build()).build())
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    /**
     * Parse a change set. The caller must validate the allowed keys and types of values,
     * and the storage adapter must enforce column widths.
     * @param payload JSON submitted for one edit
     * @return a JSON object with the submitted entries
     * @throws IllegalArgumentException for malformed, duplicate, oversized or non-object input
     */
    public static JsonNode parseChanges(String payload) {
        require(payload.length() <= BYTE_LIMIT, "Change set too large");
        var bytes = payload.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        require(bytes.length <= BYTE_LIMIT, "Change set too large");
        try {
            JsonNode root = CHANGES.readTree(bytes);
            require(root != null && root.isObject(), "Expected a change set");
            return root;
        } catch (IOException _) {
            throw new IllegalArgumentException("Invalid change set");
        }
    }

    /**
     * Read one bounded package definition. The caller owns the stream.
     * @param input UTF-8 definition stream
     * @return immutable bindings in display order
     * @throws IOException when reading the stream fails
     * @throws IllegalArgumentException for malformed, oversized or unsupported definitions
     */
    public FormBindings load(InputStream input) throws IOException {
        byte[] bytes = input.readNBytes(BYTE_LIMIT + 1);
        return project(parse(bytes));
    }

    // Parse the same bounded, verified bytes used for metadata checks and projection.
    static JsonNode parse(byte[] bytes) {
        require(bytes.length <= BYTE_LIMIT, "Definition too large");
        try {
            JsonNode root = JSON.readTree(bytes);
            require(root != null && !root.isMissingNode(), "Empty JSON");
            return root;
        } catch (IOException _) {
            // Jackson diagnostics may contain source fragments.
            throw new IllegalArgumentException("Malformed, duplicate or oversized JSON");
        }
    }

    FormBindings project(JsonNode root) {
        keys(root, META);
        int schema = number(root.path("schema"), 2);
        require(schema == 2 || !(root.has("actions") || root.has("completion")), "Legacy action declarations");
        require(Set.of("simple", "visit-grid").contains(text(root.path("profile"))), "Unsupported profile");
        String id = identifier(root.path("id"));
        String edition = identifier(root.path("edition"));
        identifier(root.path("locale"));
        text(root.path("license"));
        text(root.path("title"));
        var pages = root.path("pages");
        var fields = root.path("fields");
        require(pages.isArray() && pages.size() > 0 && pages.size() <= 64, "Invalid pages");
        require(fields.isObject() && fields.size() > 0 && fields.size() <= 10_000, "Invalid fields");
        var dictionary = new HashMap<String, Field>();
        var groups = new LinkedHashMap<String, Set<String>>();
        var hints = new HashSet<String>();
        for (var entry : fields.properties()) {
            String key = entry.getKey();
            require(validId(key), "Invalid key");
            require(!SUBMISSION_HEADERS.contains(key) && !OPTIONAL_HEADERS.contains(key), "Reserved form metadata");
            var node = entry.getValue();
            keys(node, FIELD);
            Kind kind = switch (text(node.path("type"))) {
                case "text" -> Kind.TEXT;
                case "textarea" -> Kind.TEXTAREA;
                case "checkbox" -> Kind.CHECKBOX;
                case "radio" -> Kind.RADIO;
                case "select" -> Kind.SELECT;
                default -> throw new IllegalArgumentException("Unknown control");
            };
            int page = number(node.path("page"), pages.size());
            if (node.has("readOnly")) {
                require((kind == Kind.TEXT || kind == Kind.TEXTAREA) && node.get("readOnly").isBoolean(),
                        "Invalid read policy");
            }
            dimensions(node, kind);
            if (node.has("measurement")) {
                require(kind == Kind.TEXT && !node.path("readOnly").booleanValue()
                        && Set.of("WT", "HT", "HEAD").contains(text(node.get("measurement"))), "Invalid measurement");
            }
            var semantics = semantics(schema, node, kind);
            String group = null;
            if (kind == Kind.RADIO) {
                if (node.has("shade")) {
                    require(Set.of("red", "amber").contains(text(node.get("shade"))), "Invalid shade");
                }
                group = identifier(node.path("group"));
                groups.computeIfAbsent(group, _ -> new LinkedHashSet<>()).add(key);
                if (node.has("emptyHint")) {
                    require(node.get("emptyHint").isBoolean()
                            && (!node.get("emptyHint").booleanValue() || hints.add(group)), "Ambiguous hint");
                }
            } else {
                require(!node.has("emptyHint") && !node.has("shade"), "Unexpected group attributes");
                if (node.has("group")) {
                    require(schema == 2 && kind == Kind.CHECKBOX, "Unexpected group");
                    group = identifier(node.get("group"));
                    groups.computeIfAbsent(group, _ -> new LinkedHashSet<>()).add(key);
                }
            }
            var options = new LinkedHashSet<String>();
            if (kind == Kind.SELECT) {
                var list = node.path("options");
                require(list.isArray() && list.size() > 0 && list.size() <= 512, "Invalid options");
                for (var pair : list) {
                    require(pair.isArray() && pair.size() == 2, "Invalid option");
                    // Some native lists start with an explicitly empty choice. Never infer a status.
                    if (schema == 2 && options.isEmpty() && "".equals(pair.get(0).textValue())
                            && "".equals(pair.get(1).textValue())) {
                        options.add("");
                    } else {
                        require(options.add(text(pair.get(0))), "Duplicate option");
                        text(pair.get(1));
                    }
                }
            } else {
                require(!node.has("options"), "Unexpected options");
            }
            dictionary.put(key, new Field(key, kind, page, node.path("readOnly").booleanValue(), group,
                    List.copyOf(options), semantics));
        }
        for (var group : groups.values()) {
            require(group.size() > 1 && group.stream().map(key -> dictionary.get(key).page()).distinct().count() == 1
                            && group.stream().map(key -> dictionary.get(key).kind()).distinct().count() == 1,
                    "Invalid exclusive group");
        }
        var visits = visits(root.get("visits"), dictionary, fields, schema);
        var layout = new Layout(dictionary, fields, groups, visits, schema);
        var pageCompletion = new LinkedHashMap<Integer, Completion>();
        int page = 0;
        for (var screen : pages) {
            keys(screen, schema == 2 ? Set.of("label", "items", "completion") : Set.of("label", "items"));
            text(screen.path("label"));
            require(screen.path("items").size() > 0, "Empty page");
            layout.visit(screen.path("items"), ++page, 0);
            if (screen.has("completion")) {
                var local = new HashMap<String, Field>();
                var localGroups = new HashSet<String>();
                for (var field : dictionary.values()) {
                    if (field.page() != page) continue;
                    local.put(field.key(), field);
                    if (field.group() != null) localGroups.add(field.group());
                }
                pageCompletion.put(page, completion(screen.get("completion"), local, localGroups.size()));
            }
        }
        return new FormBindings(id, edition, layout.finish(), List.copyOf(groups.values()), visits, schema,
                actions(root.get("actions")), completion(root.get("completion"), dictionary, groups.size()),
                layout.mirrors, layout.resets, layout.imageKeys, pageCompletion);
    }

    private static Semantics semantics(int schema, JsonNode node, Kind kind) {
        require(schema == 2 || SEMANTIC_KEYS.stream().noneMatch(node::has), "Legacy field semantics");
        ValueType valueType = ValueType.PLAIN;
        if (node.has("valueType")) {
            require(kind == Kind.TEXT, "Misplaced value type");
            valueType = switch (text(node.get("valueType"))) {
                case "date" -> ValueType.DATE;
                case "decimal" -> ValueType.DECIMAL;
                default -> throw new IllegalArgumentException("Unknown field value type");
            };
        }
        if (node.has("dateFormat")) {
            require(valueType == ValueType.DATE && "yyyy/mm/dd".equals(text(node.get("dateFormat"))),
                    "Invalid date format");
        }
        int minYear = 1;
        int maxYear = 9999;
        if (node.has("minYear") || node.has("maxYear")) {
            minYear = number(node.path("minYear"), 9999);
            maxYear = number(node.path("maxYear"), 9999);
            require(valueType == ValueType.DATE && minYear <= maxYear, "Invalid date bounds");
        }
        int digits = 0;
        int scale = 0;
        if (node.has("integerDigits") || node.has("scale")) {
            require(valueType == ValueType.DECIMAL, "Invalid decimal constraints");
            digits = number(node.path("integerDigits"), 18);
            scale = number(node.path("scale"), 18);
        }
        if (node.has("required")) {
            require(kind == Kind.TEXT && node.get("required").isBoolean(), "Invalid required flag");
        }
        if (node.has("enter")) {
            require(kind == Kind.TEXTAREA && "shift-newline".equals(text(node.get("enter"))), "Invalid enter policy");
        }
        var shortcut = DoubleClick.DEFAULT;
        if (node.has("doubleClick")) {
            require(valueType == ValueType.DATE, "Shortcut requires a date");
            shortcut = switch (text(node.get("doubleClick"))) {
                case "toggle-today" -> DoubleClick.TOGGLE_TODAY;
                case "set-today" -> DoubleClick.SET_TODAY;
                default -> throw new IllegalArgumentException("Invalid date shortcut");
            };
        }
        if (node.has("invalidMessage")) {
            require(valueType != ValueType.PLAIN && text(node.get("invalidMessage")).length() <= 512,
                    "Invalid typed value message");
        }
        return new Semantics(valueType, digits, scale, node.path("maxlength").intValue(),
                node.path("required").booleanValue(), node.path("emptyHint").booleanValue(),
                node.has("enter") ? Enter.SHIFT_NEWLINE : Enter.DEFAULT,
                shortcut, node.path("invalidMessage").asText(""),
                node.has("dateFormat") ? DateOrder.YEAR_FIRST : DateOrder.LEGACY, minYear, maxYear);
    }

    private static List<Action> actions(JsonNode declarations) {
        if (declarations == null) return List.of();
        require(declarations.isArray() && !declarations.isEmpty()
                && declarations.size() <= Action.values().length, "Invalid action list");
        var enabled = new LinkedHashSet<Action>();
        for (var declaration : declarations) {
            Action action = switch (text(declaration)) {
                case "save" -> Action.SAVE;
                case "saveExit" -> Action.SAVE_EXIT;
                case "exit" -> Action.EXIT;
                case "browserPrint" -> Action.BROWSER_PRINT;
                default -> throw new IllegalArgumentException("Unknown action");
            };
            require(enabled.add(action), "Duplicate action");
        }
        return List.copyOf(enabled);
    }

    private static Completion completion(JsonNode node, Map<String, Field> dictionary, int groups) {
        if (node == null) return new Completion(0, 0);
        keys(node, Set.of("minimumChecks", "minimumTexts", "expectedTextKeys"));
        int checks = groups;
        int texts = 0;
        for (var field : dictionary.values()) {
            if (field.kind().flag() && field.group() == null) checks++;
            if (field.kind() == Kind.TEXT || field.kind() == Kind.TEXTAREA) texts++;
        }
        var expected = new HashSet<String>();
        if (node.has("expectedTextKeys")) {
            var names = node.get("expectedTextKeys");
            require(names.isArray() && !names.isEmpty() && names.size() <= texts, "Invalid expected text list");
            for (var name : names) {
                var key = identifier(name);
                var field = dictionary.get(key);
                require(field != null && (field.kind() == Kind.TEXT || field.kind() == Kind.TEXTAREA)
                        && expected.add(key), "Unknown, misplaced or duplicate expected text key");
            }
        }
        var minimumChecks = node.path("minimumChecks");
        var minimumTexts = node.path("minimumTexts");
        require(minimumChecks.isInt() && minimumChecks.intValue() >= 0 && minimumChecks.intValue() <= checks
                && minimumTexts.isInt() && minimumTexts.intValue() >= 0 && minimumTexts.intValue() <= texts
                && (!expected.isEmpty() || minimumChecks.intValue() + minimumTexts.intValue() > 0),
                "Invalid completion thresholds");
        return new Completion(minimumChecks.intValue(), minimumTexts.intValue(), expected);
    }

    private static void dimensions(JsonNode node, Kind kind) {
        if (node.has("rows") || node.has("cols")) {
            require(kind == Kind.TEXTAREA, "Unexpected textarea dimensions");
            if (node.has("rows")) number(node.get("rows"), 300);
            if (node.has("cols")) number(node.get("cols"), 300);
        }
        if (node.has("size")) {
            require(kind == Kind.TEXT || kind == Kind.SELECT, "Unexpected size");
            number(node.get("size"), 300);
        }
        if (node.has("maxlength")) {
            require(kind == Kind.TEXT || kind == Kind.TEXTAREA, "Unexpected length");
            number(node.get("maxlength"), 65_535);
        }
    }

    private static List<Visit> visits(JsonNode visits, Map<String, Field> dictionary, JsonNode fields, int schema) {
        if (visits == null) return List.of();
        require(visits.isArray() && visits.size() > 0 && visits.size() <= dictionary.size(), "Invalid visits");
        var seen = new HashSet<String>();
        var result = new ArrayList<Visit>();
        for (var visit : visits) {
            keys(visit, Set.of("date", "measurements"));
            String date = identifier(visit.path("date"));
            Field anchor = dictionary.get(date);
            require(anchor != null && anchor.kind() == Kind.TEXT && !fields.get(date).has("measurement")
                    && (schema == 1 || anchor.semantics().valueType() == ValueType.DATE)
                    && seen.add(date), "Invalid visit date");
            var keys = visit.path("measurements");
            require(keys.isArray() && keys.size() > 0 && keys.size() <= dictionary.size(), "Invalid visit fields");
            var observations = new ArrayList<String>();
            for (var key : keys) {
                String name = identifier(key);
                Field field = dictionary.get(name);
                require(field != null && field.kind() == Kind.TEXT && !field.readOnly()
                        && (schema == 1 || field.semantics().valueType() == ValueType.DECIMAL)
                        && field.page() == anchor.page() && seen.add(name), "Invalid visit measurement");
                observations.add(name);
            }
            result.add(new Visit(date, observations));
        }
        return result;
    }

    /** Resolve references independently of layout order. Never infer an action from a field name. */
    private static final class Layout {
        private final Map<String, Field> dictionary;
        private final JsonNode fields;
        private final Map<String, Set<String>> groups;
        private final Set<String> mirrorSlots = new HashSet<>();
        private final List<FormBindings.Mirror> mirrors = new ArrayList<>();
        private final List<FormBindings.Reset> resets = new ArrayList<>();
        private final Set<String> imageKeys = new HashSet<>();
        private final Set<String> dates = new HashSet<>();
        private final Set<String> measurements = new HashSet<>();
        private final Set<String> calendars = new HashSet<>();
        private final Set<String> seen = new HashSet<>();
        private final List<Field> order = new ArrayList<>();
        private int count;
        private final int schema;

        private Layout(Map<String, Field> dictionary, JsonNode fields, Map<String, Set<String>> groups,
                       List<Visit> visits, int schema) {
            this.groups = groups;
            this.schema = schema;
            this.dictionary = dictionary;
            this.fields = fields;
            for (var visit : visits) {
                dates.add(visit.date());
                measurements.addAll(visit.measurements());
            }
        }

        private List<Field> finish() {
            require(seen.size() == dictionary.size(), "Unrendered field");
            for (var field : dictionary.values()) {
                boolean date = schema == 1 ? dates.contains(field.key()) : field.semantics().valueType() == ValueType.DATE;
                if (date && field.readOnly()) {
                    require(calendars.contains(field.key()) || field.semantics().doubleClick() == DoubleClick.TOGGLE_TODAY,
                            "Read-only date without input mechanism");
                }
            }
            return order;
        }

        private void visit(JsonNode items, int page, int depth) {
            require(depth <= 40 && items.isArray(), "Invalid tree");
            for (var node : items) {
                require(++count <= 100_000, "Oversized layout");
                if (node.isTextual()) {
                    require(!node.textValue().isEmpty() && node.textValue().length() <= 8192, "Invalid layout text");
                    continue;
                }
                keys(node, NODE);
                String kind = text(node.path("kind"));
                require(CONTAINERS.contains(kind) || Set.of("field", "break", "icon", "display").contains(kind)
                        || (schema == 2 && Set.of("mirror", "reset", "image", "calculate").contains(kind)),
                        "Unknown node");
                presentation(node, kind);
                require(node.has("key") == (kind.equals("field") || kind.equals("mirror"))
                        && node.has("value") == (kind.equals("display") || kind.equals("reset"))
                        && node.has("icon") == kind.equals("icon") && node.has("keys") == kind.equals("reset")
                        && node.has("asset") == kind.equals("image") && node.has("alt") == kind.equals("image")
                        && (kind.equals("mirror") || !(node.has("size") || node.has("rows") || node.has("cols"))),
                        "Misplaced layout binding");
                if (node.has("notes")) {
                    require(kind.equals("caption") && node.get("notes").isBoolean(), "Unexpected notes action");
                }
                Field target = null;
                if (node.has("target")) {
                    target = dictionary.get(identifier(node.get("target")));
                    require(target != null && target.page() == page, "Unknown or misplaced target");
                }
                switch (kind) {
                    case "icon" -> icon(text(node.path("icon")), target);
                    case "label" -> require(target != null, "Missing label target");
                    case "calculate" -> require(target != null && target.kind() == Kind.TEXT
                            && !target.readOnly() && target.semantics().valueType() == ValueType.DECIMAL,
                            "Invalid calculation target");
                    case "caption" -> require(target == null || (!node.path("notes").booleanValue()
                            && fields.get(target.key()).has("measurement")), "Invalid observation target");
                    default -> require(target == null, "Unexpected layout target");
                }
                if (kind.equals("field")) {
                    Field field = dictionary.get(identifier(node.get("key")));
                    require(field != null && field.page() == page && seen.add(field.key()),
                            "Duplicate, unknown or misplaced binding");
                    order.add(field);
                } else if (kind.equals("mirror")) {
                    mirror(node, page);
                } else if (kind.equals("reset")) {
                    reset(node, page);
                } else if (kind.equals("image")) {
                    String path = text(node.get("asset"));
                    require(IMAGE.matcher(path).matches() && text(node.get("alt")).length() <= 512,
                            "Invalid image reference");
                    imageKeys.add(path);
                } else if (kind.equals("display")) {
                    require(Set.of("age", "name", "sex", "birthDate").contains(text(node.get("value"))),
                            "Unknown context");
                }
                if (node.has("items")) {
                    require(CONTAINERS.contains(kind), "Unexpected children");
                    visit(node.get("items"), page, depth + 1);
                }
            }
        }

        private void mirror(JsonNode node, int page) {
            String key = identifier(node.get("key"));
            Field source = dictionary.get(key);
            require(source != null && (source.kind() == Kind.TEXT || source.kind() == Kind.TEXTAREA)
                    && source.page() < page && seen.contains(key) && mirrorSlots.add(page + ":" + key),
                    "Invalid or repeated mirror");
            dimensions(node, source.kind());
            mirrors.add(new FormBindings.Mirror(page, key, node.path("rows").intValue(),
                    node.path("cols").intValue(), node.path("size").intValue()));
        }

        private void reset(JsonNode node, int page) {
            String label = text(node.get("value"));
            var targets = node.get("keys");
            require(label.length() <= 128 && targets.isArray() && !targets.isEmpty()
                    && targets.size() <= dictionary.size(), "Invalid group reset");
            var keys = new LinkedHashSet<String>();
            var targetedGroups = new HashSet<String>();
            for (var entry : targets) {
                String key = identifier(entry);
                var field = dictionary.get(key);
                require(field != null && field.page() == page && field.kind() == Kind.RADIO && keys.add(key),
                        "Invalid reset member");
                targetedGroups.add(field.group());
            }
            for (var group : targetedGroups) require(keys.containsAll(groups.get(group)), "Partial group reset");
            resets.add(new FormBindings.Reset(page, List.copyOf(keys), label));
        }

        private void icon(String name, Field target) {
            if (name.equals("check")) {
                require(target == null, "Unexpected check target");
                return;
            }
            require(Set.of("calendar", "clear").contains(name) && target != null && target.kind() == Kind.TEXT
                    && !fields.get(target.key()).has("measurement") && !measurements.contains(target.key()),
                    "Invalid date target");
            // Original releases had read-only date inputs with an explicit calendar but no visits array.
            if (schema == 2) {
                require(target.semantics().valueType() == ValueType.DATE, "Date action requires date semantics");
            }
            require(!target.readOnly() || (name.equals("calendar")
                    && (schema == 2 || dates.isEmpty() || dates.contains(target.key())))
                    || (schema == 2 && target.semantics().doubleClick() == DoubleClick.TOGGLE_TODAY),
                    "Read-only date action");
            if (name.equals("calendar")) calendars.add(target.key());
        }
    }

    private static void presentation(JsonNode node, String kind) {
        if (node.has("styles")) {
            require(node.get("styles").isArray(), "Invalid styles");
            for (var style : node.get("styles")) require(STYLES.contains(text(style)), "Invalid style");
        }
        if (node.has("align")) {
            require(Set.of("left", "center", "right").contains(text(node.get("align"))), "Invalid alignment");
        }
        if (node.has("ruled")) require(node.get("ruled").isBoolean(), "Invalid border");
        if (node.has("hint")) {
            require(CONTAINERS.contains(kind), "Unexpected hint");
            text(node.get("hint"));
        }
        if (node.has("percent")) number(node.get("percent"), 100);
        if (node.has("height") || node.has("spacing") || node.has("padding")) {
            require(kind.equals("grid"), "Misplaced grid dimensions");
            if (node.has("height")) number(node.get("height"), 1200);
            for (String key : List.of("spacing", "padding")) {
                var value = node.get(key);
                if (value != null) require(value.isInt() && value.intValue() >= 0 && value.intValue() <= 10,
                        "Invalid grid spacing");
            }
        }
        if (node.has("rowspan") || node.has("colspan")) {
            require(kind.equals("cell") || kind.equals("heading"), "Unexpected span");
            if (node.has("rowspan")) number(node.get("rowspan"), 100);
            if (node.has("colspan")) number(node.get("colspan"), 100);
        }
    }

    private static void keys(JsonNode node, Set<String> allowed) {
        require(node.isObject() && allowed.containsAll(node.propertyStream().map(Map.Entry::getKey).toList()),
                "Unknown property or invalid object");
    }

    private static String text(JsonNode node) {
        require(node.isTextual() && node.textValue().length() <= 8192
                && FieldValueRules.hasText(node.textValue()), "Expected text");
        return node.textValue();
    }

    private static boolean validId(String value) {
        return ID.matcher(value).matches() && !RESERVED.contains(value);
    }

    private static String identifier(JsonNode node) {
        String value = text(node);
        require(validId(value), "Invalid identifier");
        return value;
    }

    private static int number(JsonNode node, int limit) {
        require(node.isInt() && node.intValue() > 0 && node.intValue() <= limit, "Invalid integer");
        return node.intValue();
    }

    private static void require(boolean ok, String diagnostic) {
        if (!ok) throw new IllegalArgumentException(diagnostic);
    }
}
