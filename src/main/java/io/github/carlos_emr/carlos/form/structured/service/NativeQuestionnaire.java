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
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.structured.assembler.NativeScreenSpecification;

import java.io.IOException;
import java.io.Serial;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Reader for the closed CARLOS subset of FHIR R4 Questionnaire. The file is a definition,
 * never a response or an instruction to retrieve another resource. Only the outer resource
 * permits a large string, for the inline attachment. Decoded data uses normal form limits.
 */
final class NativeQuestionnaire {
    enum Source {
        V1, PRE_PROFILE, VERIFIED_ARCHIVE;

        // Multiple layouts were never eligible for the pre-geometry SDC exception.
        Source ordinary() {
            return this == VERIFIED_ARCHIVE ? PRE_PROFILE : this;
        }
    }

    /** Install-time diagnostics contain only host-defined text. */
    static final class ProfileException extends IOException {
        @Serial
        private static final long serialVersionUID = 1L;

        ProfileException(String message) {
            super(message);
        }
    }

    private static final String GEOMETRY = "geometry";
    private static final String PRESENTATION = "presentation";
    private static final String JSON_SUFFIX = ".json";
    private static final String EXTENSION = "extension";
    private static final String TITLE = "title";
    private static final String COPYRIGHT = "copyright";
    private static final String EXPERIMENTAL = "experimental";
    private static final String FORMAT = "format";
    private static final String TEMPLATE = "template";
    private static final String CODING_SYSTEM = "system";
    private static final String LINK_ID = "linkId";
    private static final String MAX_LENGTH = "maxLength";
    private static final String ANSWER_OPTION = "answerOption";
    private static final String VALUE_CODING = "valueCoding";
    private static final String DISPLAY_TYPE = "display";
    private static final String STRING_TYPE = "string";

    static final String PRIMARY = "assets/questionnaire.json";
    private static final String BASE = "https://carlos-emr.github.io/native-forms/";
    private static final String INVALID_STRUCTURE = "Invalid Questionnaire structure";
    private static final String META = "meta";
    private static final String PROFILE = "profile";
    private static final String SPECIFICATION = BASE + "StructureDefinition/native-questionnaire|1.0.0";
    private static final Set<String> REQUIRED = Set.of("resourceType", "implicitRules", "language", EXTENSION,
            "modifierExtension", "url", "version", TITLE, "status", EXPERIMENTAL, COPYRIGHT, "item");
    private static final String LAYOUT = BASE + "StructureDefinition/native-layout";
    private static final String VERSION_ALGORITHM = "http://hl7.org/fhir/StructureDefinition/artifact-versionAlgorithm";
    private static final String ALGORITHM_SYSTEM = "http://hl7.org/fhir/version-algorithm";
    private static final Set<String> EARLY_RELEASES = Set.of("1.0", "0.1.0", "0.2.0", "1.0.0", "1.1.0", "1.2.0");
    private static final Pattern SEMANTIC_VERSION = Pattern.compile("(?:0|[1-9]\\d*)(?:\\.(?:0|[1-9]\\d*)){2}");
    private static final String CRITICAL = "http://hl7.org/fhir/uv/sdc/StructureDefinition/sdc-rendering-criticalExtension";
    static final String NUMERIC_PAGES = "assets/numeric-pages.json";
    private static final String WORKFLOW = "assets/workflow.json";
    private static final String PRESENTATION_PREFIX = "assets/presentation-";
    private static final String GEOMETRY_PREFIX = "assets/geometry-";
    private static final Pattern HISTORY = Pattern.compile("assets/history(-[A-Za-z0-9_-]+)[.]json");
    private static final List<String> COMPONENTS = List.of("screen", PRESENTATION, "rules", "scoring", GEOMETRY);
    private static final ObjectMapper RESOURCE = new ObjectMapper(JsonFactory.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(16)
                    .maxStringLength(FormBindingParser.BYTE_LIMIT).maxNameLength(128)
                    .maxNumberLength(16).maxTokenCount(300_000).build()).build())
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private NativeQuestionnaire() {}

    /** A new package must declare the same supported profile on every layout. */
    static JsonNode project(String id, String release, JsonNode legacy, Map<String, String> assets,
                            Map<String, byte[]> resources) throws IOException {
        return project(id, release, legacy, assets, resources, Source.V1);
    }

    static JsonNode project(String id, String release, JsonNode legacy, Map<String, String> assets,
                            Map<String, byte[]> resources, Source source) throws IOException {
        require(source != null, "Missing Questionnaire source");
        var variants = alternateLayouts(assets);
        if (!assets.containsKey(NativeFormRequirements.ASSET)) {
            if (source != Source.V1 && resources.isEmpty()) return legacy;
            throw new ProfileException("Missing native Questionnaire or capability specification");
        }
        verifyLayoutInventory(assets, variants);
        var expected = new HashSet<>(Set.of(PRIMARY));
        for (var entry : variants.entrySet()) {
            String name = "assets/questionnaire" + entry.getValue() + JSON_SUFFIX;
            expected.add(name);
            var historical = parse(assets.get(entry.getKey()));
            var definition = decode(resources.get(name), id, entry.getValue(), release,
                    historical, assets, source.ordinary());
            assets.put(entry.getKey(), definition.toString());
        }
        if (!resources.keySet().equals(expected)) throw new ProfileException("Missing or unexpected Questionnaire");
        return decode(resources.get(PRIMARY), id, "", release, legacy, assets,
                expected.size() == 1 ? source : source.ordinary());
    }

    // Each historical layout in the verified manifest needs its own Questionnaire.
    // Selection still requires the workflow declaration and a host-approved edition.
    private static Map<String, String> alternateLayouts(Map<String, String> assets) throws IOException {
        var variants = new HashMap<String, String>();
        for (String path : assets.keySet()) {
            if (NUMERIC_PAGES.equals(path) || (path.startsWith("assets/history-") && path.endsWith(JSON_SUFFIX))) {
                variants.put(path, layoutSuffix(assets, path));
            }
        }
        for (String path : assets.keySet()) {
            if (!path.startsWith(GEOMETRY_PREFIX) || !path.endsWith(JSON_SUFFIX)) continue;
            require(assets.containsKey(NativeGeometry.ASSET), "Alternate geometry requires primary geometry");
            require(variants.values().stream().anyMatch(suffix -> path.equals("assets/geometry" + suffix + JSON_SUFFIX)),
                    "Unbound Questionnaire geometry");
        }
        return variants;
    }

    private static void verifyLayoutInventory(Map<String, String> assets, Map<String, String> variants) throws IOException {
        Set<String> declared = assets.containsKey(WORKFLOW) ? declaredLayouts(parse(assets.get(WORKFLOW))) : Set.of();
        require(declared.equals(variants.keySet()), "Missing or unbound alternate layout");
        for (String path : assets.keySet()) {
            if (!path.startsWith(PRESENTATION_PREFIX) || !path.endsWith(JSON_SUFFIX)) continue;
            require(variants.values().stream().anyMatch(suffix -> path.equals(componentPath(assets, PRESENTATION, suffix))),
                    "Unbound Questionnaire presentation");
        }
    }

    private static Set<String> declaredLayouts(JsonNode workflow) throws IOException {
        var declared = new HashSet<String>();
        var history = workflow.path("sourceSpecificHistory");
        if (!history.isMissingNode()) {
            require(history.isObject() && !history.isEmpty(), "Invalid historical inventory");
            for (var value : history) {
                require(value.isTextual() && HISTORY.matcher(value.textValue()).matches()
                        && declared.add(value.textValue()), "Invalid or duplicate historical layout");
            }
        }
        for (var page : workflow.path("storedPages")) {
            if (NUMERIC_PAGES.equals(page.textValue())) declared.add(NUMERIC_PAGES);
        }
        return declared;
    }

    static String layoutSuffix(Map<String, String> assets, String path) throws IOException {
        if (NUMERIC_PAGES.equals(path)) {
            require(assets.containsKey("assets/geometry-numeric.json"), "Missing numeric page geometry");
            return "-numeric";
        }
        var name = HISTORY.matcher(path);
        require(name.matches() && !"-numeric".equals(name.group(1)), "Invalid historical layout name");
        return name.group(1);
    }

    /** An explicitly declared alternate layout belongs to one verified Questionnaire only. */
    static String componentPath(Map<String, String> assets, String component, String suffix) {
        String alternate = "assets/" + component + suffix + JSON_SUFFIX;
        if (PRESENTATION.equals(component) || (GEOMETRY.equals(component) && assets.containsKey(alternate))) {
            return alternate;
        }
        return "assets/" + component + JSON_SUFFIX;
    }

    /** Validate every alternate with the same restrictions as the primary page. */
    static void verifyGeometry(Map<String, String> assets, JsonNode workflow, Set<String> images) throws IOException {
        for (var variant : alternateLayouts(assets).entrySet()) {
            String path = componentPath(assets, GEOMETRY, variant.getValue());
            if (!assets.containsKey(path)) continue;
            NativeGeometry.verify(parse(assets.get(path)), parse(assets.get(variant.getKey())), workflow, images);
        }
    }

    /** The profile, package release and inline layout format have independent version contracts. */
    private static void verifyProfile(JsonNode form, Source source) throws IOException {
        require(form != null && form.isObject(), INVALID_STRUCTURE);
        if (source == Source.V1) requireV1(form);
        int expected = REQUIRED.size() + (source == Source.V1 ? 1 : 0);
        require(form.size() == expected && REQUIRED.stream().allMatch(form::has),
                INVALID_STRUCTURE);
    }

    private static void requireV1(JsonNode form) throws ProfileException {
        var meta = form.path(META);
        var profiles = meta.path(PROFILE);
        if (meta.isMissingNode() || (meta.isObject() && profiles.isMissingNode())) {
            throw new ProfileException("Missing Questionnaire meta.profile");
        }
        if (!meta.isObject() || meta.size() != 1 || !profiles.isArray()) {
            throw new ProfileException("Malformed Questionnaire meta.profile");
        }
        if (profiles.size() != 1) {
            throw new ProfileException("Expected exactly one Questionnaire meta.profile");
        }
        if (!profiles.get(0).isTextual() || profiles.get(0).textValue().isBlank()) {
            throw new ProfileException("Malformed Questionnaire profile canonical");
        }
        if (!SPECIFICATION.equals(profiles.get(0).textValue())) {
            throw new ProfileException("Unsupported Questionnaire profile or version. Expected " + SPECIFICATION);
        }
    }

    private static JsonNode decode(byte[] bytes, String id, String suffix, String release,
                                   JsonNode compatibility, Map<String, String> assets, Source source) throws IOException {
        if (bytes == null || bytes.length > FormBindingParser.BYTE_LIMIT) {
            throw new ProfileException("Missing or oversized Questionnaire");
        }
        JsonNode form;
        try {
            form = RESOURCE.readTree(bytes);
        } catch (IOException _) {
            throw new ProfileException("Malformed or duplicate Questionnaire data");
        }
        verifyProfile(form, source);
        require("Questionnaire".equals(form.path("resourceType").textValue())
                && (BASE + "Questionnaire/" + id + suffix).equals(form.path("url").textValue())
                && release.equals(form.path("version").textValue())
                && "draft".equals(form.path("status").textValue()) && form.path(EXPERIMENTAL).isBoolean()
                && form.path(EXPERIMENTAL).booleanValue() && form.path(COPYRIGHT).isTextual()
                && !form.path(COPYRIGHT).textValue().isBlank(), "Invalid Questionnaire identity or publication status");
        var critical = single(form.path("modifierExtension"));
        exact(critical, "url", "valueCanonical");
        require(CRITICAL.equals(form.path("implicitRules").textValue())
                && CRITICAL.equals(critical.path("url").textValue())
                && LAYOUT.equals(critical.path("valueCanonical").textValue()), "Unsupported rendering requirement");
        var geometry = componentPath(assets, GEOMETRY, suffix);
        // A pre-geometry archive may omit the version algorithm and answer systems together.
        // A versioned or partially coded resource must still supply all local answer systems.
        boolean withSystems = form.path(EXTENSION).size() == 2 || !form.path("item").findValues(CODING_SYSTEM).isEmpty();
        boolean allowSingle = allowsSingleExtension(source, release, assets.containsKey(geometry), withSystems);
        var layout = readLayout(form.path(EXTENSION), release, allowSingle);
        require(layout.isObject() && layout.path(FORMAT).isInt() && layout.path(FORMAT).intValue() == 1
                && layout.path(TEMPLATE).isObject(), "Unsupported native layout");
        var keys = new HashSet<>(Set.of(FORMAT, TEMPLATE));
        for (String component : COMPONENTS) {
            String path = componentPath(assets, component, suffix);
            if (assets.containsKey(path)) {
                keys.add(component);
                require(parse(assets.get(path)).equals(layout.get(component)), "Questionnaire component drift");
                assets.put(path, layout.get(component).toString());
            }
        }
        require(layout.size() == keys.size(), "Unknown layout component");
        ObjectNode display = (ObjectNode) layout.get(TEMPLATE);
        require(!display.has("locale") && !display.has(TITLE)
                && display.path("fields").isObject() && display.path("pages").isArray(), "Invalid layout template");
        display.set("locale", form.get("language"));
        display.set(TITLE, form.get(TITLE));
        var screen = NativeScreenSpecification.project(layout.get("screen"), display);
        var names = screen.get("accessibleNames") instanceof Map<?, ?> map ? map : Map.of();
        bindPages(display, form.path("item"), names, withSystems);
        require(display.equals(compatibility), "Questionnaire and legacy projection differ");
        return display;
    }

    private static void bindPages(ObjectNode display, JsonNode groups, Map<?, ?> names,
                                  boolean withSystems) throws IOException {
        var pages = display.path("pages");
        require(groups.isArray() && groups.size() == pages.size(), "Mismatched Questionnaire pages");
        var ids = new HashSet<String>();
        var fields = display.path("fields");
        for (int i = 0; i < groups.size(); i++) {
            int number = i + 1;
            var page = pages.path(i);
            var group = groups.get(i);
            require(page.isObject() && !page.has("label") && group.path("text").isTextual()
                    && ("page-" + number).equals(group.path(LINK_ID).textValue())
                    && ids.add(group.path(LINK_ID).textValue()), "Invalid Questionnaire group");
            ((ObjectNode) page).set("label", group.get("text"));
            var items = groupItems(group);
            // FHIR item order is explicit. JSON object property order carries no binding semantics.
            for (var item : items) {
                String key = item.path(LINK_ID).textValue();
                var field = key == null ? null : fields.get(key);
                require(field != null && field.isObject() && field.path("page").intValue() == number && ids.add(key),
                        "Missing, duplicate or misplaced Questionnaire linkId");
                String system = withSystems ? BASE + "CodeSystem/" + display.path("id").asText() + "/" + key : null;
                bindItem((ObjectNode) field, item, names.get(key), system);
            }
        }
        require(ids.size() == fields.size() + pages.size(), "Unbound layout controls");
    }

    private static JsonNode groupItems(JsonNode group) throws IOException {
        var items = group.path("item");
        if (items.isMissingNode()) {
            exact(group, LINK_ID, "type", "text");
            require(DISPLAY_TYPE.equals(group.path("type").textValue()), "Missing Questionnaire items");
        } else {
            exact(group, LINK_ID, "type", "text", "item");
            require("group".equals(group.path("type").textValue()) && items.isArray() && !items.isEmpty(),
                    "Invalid Questionnaire item group");
        }
        return items;
    }

    private static void bindItem(ObjectNode field, JsonNode item, Object prompt, String system) throws IOException {
        var expected = new HashSet<>(Set.of(LINK_ID, "type"));
        if (prompt != null) {
            expected.add("text");
            require(prompt.equals(item.path("text").textValue()), "Questionnaire prompt differs from layout");
        }
        String type = switch (field.path("type").asText("")) {
            case "checkbox", "radio" -> "boolean";
            case "textarea" -> "text";
            case "text" -> field.path("valueType").asText(STRING_TYPE);
            case "select" -> bindChoices(field, item, expected, system);
            default -> throw new IOException("Unknown Questionnaire control");
        };
        require(type.equals(item.path("type").textValue()), "Questionnaire answer type mismatch");
        for (String key : List.of("readOnly", "required")) {
            require(!field.has(key), "Duplicated Questionnaire field constraint");
            if (item.has(key)) {
                expected.add(key);
                require(item.get(key).isBoolean(), "Invalid Questionnaire constraint");
                field.set(key, item.get(key));
            }
        }
        if (STRING_TYPE.equals(type) || "text".equals(type)) {
            require(!field.has("maxlength"), "Duplicated Questionnaire length");
            if (item.has(MAX_LENGTH)) {
                expected.add(MAX_LENGTH);
                field.set("maxlength", item.get(MAX_LENGTH));
            }
        }
        require(item.size() == expected.size(), "Unsupported Questionnaire behavior");
    }

    private static String bindChoices(ObjectNode field, JsonNode item, Set<String> expected,
                                      String system) throws IOException {
        require(!field.has("options"), "Duplicated Questionnaire choices");
        var choices = field.putArray("options");
        if (item.has(ANSWER_OPTION)) {
            expected.add(ANSWER_OPTION);
            var options = item.get(ANSWER_OPTION);
            require(options.isArray() && !options.isEmpty(), "Invalid answer options");
            for (var option : options) {
                exact(option, VALUE_CODING);
                var coding = option.get(VALUE_CODING);
                if (system == null) {
                    exact(coding, "code", DISPLAY_TYPE);
                } else {
                    exact(coding, CODING_SYSTEM, "code", DISPLAY_TYPE);
                    require(system.equals(coding.path(CODING_SYSTEM).textValue()), "Unexpected answer code system");
                }
                require(coding.path("code").isTextual() && !coding.path("code").textValue().isBlank()
                        && coding.path(DISPLAY_TYPE).isTextual(), "Invalid coded option");
                choices.addArray().add(coding.get("code")).add(coding.get(DISPLAY_TYPE));
            }
        }
        var empty = field.remove("emptyOption");
        if (empty != null) {
            require(empty.isInt() && empty.intValue() >= 0 && empty.intValue() <= choices.size(),
                    "Misplaced blank option");
            choices.insert(empty.intValue(), JsonNodeFactory.instance.arrayNode().add("").add(""));
        }
        return item.has(ANSWER_OPTION) ? "choice" : STRING_TYPE;
    }

    private static boolean allowsSingleExtension(Source source, String release, boolean geometry, boolean withSystems) {
        if (source == Source.V1 || geometry) return false;
        if (EARLY_RELEASES.contains(release)) return true;
        return source == Source.VERIFIED_ARCHIVE && !withSystems && SEMANTIC_VERSION.matcher(release).matches();
    }

    /** Extensions have no order significance. A single extension must be the complete inline layout. */
    private static JsonNode readLayout(JsonNode extensions, String release, boolean allowSingle) throws IOException {
        require(extensions.isArray() && (extensions.size() == 2 || allowSingle && extensions.size() == 1),
                "Missing or extra Questionnaire extensions");
        JsonNode attachment = null;
        boolean versioned = false;
        for (var extension : extensions) {
            String url = extension.path("url").textValue();
            if (LAYOUT.equals(url) && attachment == null) {
                exact(extension, "url", "valueAttachment");
                attachment = extension.get("valueAttachment");
            } else if (VERSION_ALGORITHM.equals(url) && !versioned) {
                exact(extension, "url", VALUE_CODING);
                var algorithm = extension.get(VALUE_CODING);
                exact(algorithm, CODING_SYSTEM, "code");
                require(ALGORITHM_SYSTEM.equals(algorithm.path(CODING_SYSTEM).textValue())
                        && "semver".equals(algorithm.path("code").textValue())
                        && SEMANTIC_VERSION.matcher(release).matches(),
                        "Invalid SDC version algorithm or package version");
                versioned = true;
            } else {
                throw new IOException("Unsupported or duplicate Questionnaire extension");
            }
        }
        require(attachment != null && (allowSingle || versioned), "Incomplete Questionnaire extensions");
        return inline(attachment);
    }

    private static JsonNode inline(JsonNode attachment) throws IOException {
        exact(attachment, "contentType", "data");
        String data = attachment.path("data").textValue();
        require("application/json".equals(attachment.path("contentType").textValue())
                && data != null && !data.isEmpty(), "Expected inline JSON layout");
        try {
            var bytes = Base64.getDecoder().decode(data);
            require(Base64.getEncoder().encodeToString(bytes).equals(data), "Noncanonical layout encoding");
            return FormBindingParser.parse(bytes);
        } catch (IllegalArgumentException _) {
            throw new IOException("Invalid encoded native layout");
        }
    }

    private static JsonNode parse(String data) {
        return FormBindingParser.parse(data.getBytes(StandardCharsets.UTF_8));
    }

    private static void exact(JsonNode object, String... names) throws IOException {
        require(object != null && object.isObject() && object.size() == names.length
                && List.of(names).stream().allMatch(object::has), INVALID_STRUCTURE);
    }

    private static JsonNode single(JsonNode array) throws IOException {
        require(array.isArray() && array.size() == 1, "Expected one supported extension");
        return array.get(0);
    }

    private static void require(boolean condition, String message) throws IOException {
        if (!condition) throw new IOException(message);
    }
}
