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
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reader for the closed CARLOS subset of FHIR R4 Questionnaire. The file is a definition,
 * never a response or an instruction to retrieve another resource. Only the outer resource
 * permits a large string, for the inline attachment. Decoded data uses normal form limits.
 */
final class NativeQuestionnaire {
    static final String PRIMARY = "assets/questionnaire.json";
    private static final String BASE = "https://carlos-emr.github.io/native-forms/";
    private static final String LAYOUT = BASE + "StructureDefinition/native-layout";
    private static final String VERSION_ALGORITHM = "http://hl7.org/fhir/StructureDefinition/artifact-versionAlgorithm";
    private static final String ALGORITHM_SYSTEM = "http://hl7.org/fhir/version-algorithm";
    private static final String CRITICAL = "http://hl7.org/fhir/uv/sdc/StructureDefinition/sdc-rendering-criticalExtension";
    private static final Map<String, String> ALTERNATES = Map.of(
            "assets/history-5036.json", "-5036", "assets/numeric-pages.json", "-numeric");
    private static final List<String> COMPONENTS = List.of("screen", "presentation", "rules", "scoring", "geometry");
    private static final ObjectMapper RESOURCE = new ObjectMapper(JsonFactory.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(16)
                    .maxStringLength(FormBindingParser.BYTE_LIMIT).maxNameLength(128)
                    .maxNumberLength(16).maxTokenCount(300_000).build()).build())
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private NativeQuestionnaire() {}

    /** Old pinned releases have neither a capability contract nor any Questionnaires. */
    static JsonNode project(String id, String release, JsonNode legacy, Map<String, String> assets,
                            Map<String, byte[]> resources) throws IOException {
        if (assets.containsKey("assets/numeric-pages.json")) {
            require(assets.containsKey("assets/geometry-numeric.json"), "Missing numeric page geometry");
        }
        if (assets.containsKey("assets/geometry-numeric.json") || assets.containsKey("assets/geometry-5036.json")) {
            require(assets.containsKey(NativeGeometry.ASSET), "Alternate geometry requires primary geometry");
        }
        if (resources.isEmpty() && !assets.containsKey(NativeFormRequirements.ASSET)) return legacy;
        require(assets.containsKey(NativeFormRequirements.ASSET), "Missing Questionnaire requirements");
        var expected = new HashSet<>(Set.of(PRIMARY));
        for (var entry : ALTERNATES.entrySet()) {
            if (!assets.containsKey(entry.getKey())) {
                require(!assets.containsKey("assets/geometry" + entry.getValue() + ".json"),
                        "Unbound Questionnaire geometry");
                continue;
            }
            String name = "assets/questionnaire" + entry.getValue() + ".json";
            expected.add(name);
            var historical = parse(assets.get(entry.getKey()));
            var definition = decode(resources.get(name), id, entry.getValue(), release, historical, assets);
            assets.put(entry.getKey(), definition.toString());
        }
        require(resources.keySet().equals(expected), "Missing or unexpected Questionnaire");
        return decode(resources.get(PRIMARY), id, "", release, legacy, assets);
    }

    /** An explicitly declared alternate layout belongs to one verified Questionnaire only. */
    static String componentPath(Map<String, String> assets, String component, String suffix) {
        String alternate = "assets/" + component + suffix + ".json";
        if ("presentation".equals(component) || ("geometry".equals(component) && assets.containsKey(alternate))) {
            return alternate;
        }
        return "assets/" + component + ".json";
    }

    /** Validate every alternate with the same restrictions as the primary page. */
    static void verifyGeometry(Map<String, String> assets, JsonNode workflow, Set<String> images) throws IOException {
        for (var variant : ALTERNATES.entrySet()) {
            String path = componentPath(assets, "geometry", variant.getValue());
            if (!assets.containsKey(variant.getKey()) || !assets.containsKey(path)) continue;
            NativeGeometry.verify(parse(assets.get(path)), parse(assets.get(variant.getKey())), workflow, images);
        }
    }

    private static JsonNode decode(byte[] bytes, String id, String suffix, String release,
                                   JsonNode compatibility, Map<String, String> assets) throws IOException {
        require(bytes != null && bytes.length <= FormBindingParser.BYTE_LIMIT, "Missing or oversized Questionnaire");
        JsonNode form;
        try {
            form = RESOURCE.readTree(bytes);
        } catch (IOException _) {
            throw new IOException("Malformed or duplicate Questionnaire data");
        }
        exact(form, "resourceType", "implicitRules", "language", "extension", "modifierExtension",
                "url", "version", "title", "status", "experimental", "copyright", "item");
        require("Questionnaire".equals(form.path("resourceType").textValue())
                && (BASE + "Questionnaire/" + id + suffix).equals(form.path("url").textValue())
                && release.equals(form.path("version").textValue())
                && "draft".equals(form.path("status").textValue()) && form.path("experimental").isBoolean()
                && form.path("experimental").booleanValue() && form.path("copyright").isTextual()
                && !form.path("copyright").textValue().isBlank(), "Invalid Questionnaire identity or publication status");
        var critical = single(form.path("modifierExtension"));
        exact(critical, "url", "valueCanonical");
        require(CRITICAL.equals(form.path("implicitRules").textValue())
                && CRITICAL.equals(critical.path("url").textValue())
                && LAYOUT.equals(critical.path("valueCanonical").textValue()), "Unsupported rendering requirement");
        var geometry = componentPath(assets, "geometry", suffix);
        var layout = readLayout(form.path("extension"), release, assets.containsKey(geometry));
        require(layout.isObject() && layout.path("format").isInt() && layout.path("format").intValue() == 1
                && layout.path("template").isObject(), "Unsupported native layout");
        var keys = new HashSet<>(Set.of("format", "template"));
        for (String component : COMPONENTS) {
            String path = componentPath(assets, component, suffix);
            if (assets.containsKey(path)) {
                keys.add(component);
                require(parse(assets.get(path)).equals(layout.get(component)), "Questionnaire component drift");
                assets.put(path, layout.get(component).toString());
            }
        }
        require(layout.size() == keys.size(), "Unknown layout component");
        ObjectNode display = (ObjectNode) layout.get("template");
        require(!display.has("locale") && !display.has("title")
                && display.path("fields").isObject() && display.path("pages").isArray(), "Invalid layout template");
        display.set("locale", form.get("language"));
        display.set("title", form.get("title"));
        var screen = NativeScreenSpecification.project(layout.get("screen"), display);
        var names = screen.get("accessibleNames") instanceof Map<?, ?> map ? map : Map.of();
        // SDC sdc-base-2. A legacy pre-geometry resource can omit systems only throughout
        // the entire Questionnaire. Never accept a foreign or partially specified code set.
        boolean withSystems = form.path("extension").size() == 2 || !form.path("item").findValues("system").isEmpty();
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
                    && ("page-" + number).equals(group.path("linkId").textValue())
                    && ids.add(group.path("linkId").textValue()), "Invalid Questionnaire group");
            ((ObjectNode) page).set("label", group.get("text"));
            var items = group.path("item");
            if (items.isMissingNode()) {
                exact(group, "linkId", "type", "text");
                require("display".equals(group.path("type").textValue()), "Missing Questionnaire items");
            } else {
                exact(group, "linkId", "type", "text", "item");
                require("group".equals(group.path("type").textValue()) && items.isArray() && !items.isEmpty(),
                        "Invalid Questionnaire item group");
            }
            // FHIR item order is explicit. JSON object property order carries no binding semantics.
            for (var item : items) {
                String key = item.path("linkId").textValue();
                var field = key == null ? null : fields.get(key);
                require(field != null && field.isObject() && field.path("page").intValue() == number && ids.add(key),
                        "Missing, duplicate or misplaced Questionnaire linkId");
                String system = withSystems ? BASE + "CodeSystem/" + display.path("id").asText() + "/" + key : null;
                bindItem((ObjectNode) field, item, names.get(key), system);
            }
        }
        require(ids.size() == fields.size() + pages.size(), "Unbound layout controls");
    }

    private static void bindItem(ObjectNode field, JsonNode item, Object prompt, String system) throws IOException {
        var expected = new HashSet<>(Set.of("linkId", "type"));
        if (prompt != null) {
            expected.add("text");
            require(prompt.equals(item.path("text").textValue()), "Questionnaire prompt differs from layout");
        }
        String type = switch (field.path("type").asText("")) {
            case "checkbox", "radio" -> "boolean";
            case "textarea" -> "text";
            case "text" -> field.path("valueType").asText("string");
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
        if ("string".equals(type) || "text".equals(type)) {
            require(!field.has("maxlength"), "Duplicated Questionnaire length");
            if (item.has("maxLength")) {
                expected.add("maxLength");
                field.set("maxlength", item.get("maxLength"));
            }
        }
        require(item.size() == expected.size(), "Unsupported Questionnaire behavior");
    }

    private static String bindChoices(ObjectNode field, JsonNode item, Set<String> expected,
                                      String system) throws IOException {
        require(!field.has("options"), "Duplicated Questionnaire choices");
        var choices = field.putArray("options");
        if (item.has("answerOption")) {
            expected.add("answerOption");
            var options = item.get("answerOption");
            require(options.isArray() && !options.isEmpty(), "Invalid answer options");
            for (var option : options) {
                exact(option, "valueCoding");
                var coding = option.get("valueCoding");
                if (system == null) {
                    exact(coding, "code", "display");
                } else {
                    exact(coding, "system", "code", "display");
                    require(system.equals(coding.path("system").textValue()), "Unexpected answer code system");
                }
                require(coding.path("code").isTextual() && !coding.path("code").textValue().isBlank()
                        && coding.path("display").isTextual(), "Invalid coded option");
                choices.addArray().add(coding.get("code")).add(coding.get("display"));
            }
        }
        var empty = field.remove("emptyOption");
        if (empty != null) {
            require(empty.isInt() && empty.intValue() >= 0 && empty.intValue() <= choices.size(),
                    "Misplaced blank option");
            choices.insert(empty.intValue(), JsonNodeFactory.instance.arrayNode().add("").add(""));
        }
        return item.has("answerOption") ? "choice" : "string";
    }

    /** Extensions have no order significance. Accept approved pre-SDC packages only for historical use. */
    private static JsonNode readLayout(JsonNode extensions, String release, boolean geometry) throws IOException {
        boolean historical = !geometry && Set.of("1.0", "0.1.0", "0.2.0", "1.0.0", "1.1.0", "1.2.0").contains(release);
        require(extensions.isArray() && (extensions.size() == 2 || historical && extensions.size() == 1),
                "Missing or extra Questionnaire extensions");
        JsonNode attachment = null;
        boolean versioned = false;
        for (var extension : extensions) {
            String url = extension.path("url").textValue();
            if (LAYOUT.equals(url) && attachment == null) {
                exact(extension, "url", "valueAttachment");
                attachment = extension.get("valueAttachment");
            } else if (VERSION_ALGORITHM.equals(url) && !versioned) {
                exact(extension, "url", "valueCoding");
                var algorithm = extension.get("valueCoding");
                exact(algorithm, "system", "code");
                require(ALGORITHM_SYSTEM.equals(algorithm.path("system").textValue())
                        && "semver".equals(algorithm.path("code").textValue())
                        && release.matches("(?:0|[1-9][0-9]*)(?:\\.(?:0|[1-9][0-9]*)){2}"),
                        "Invalid SDC version algorithm or package version");
                versioned = true;
            } else {
                throw new IOException("Unsupported or duplicate Questionnaire extension");
            }
        }
        require(attachment != null && (historical || versioned), "Incomplete Questionnaire extensions");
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
                && List.of(names).stream().allMatch(object::has), "Invalid Questionnaire structure");
    }

    private static JsonNode single(JsonNode array) throws IOException {
        require(array.isArray() && array.size() == 1, "Expected one supported extension");
        return array.get(0);
    }

    private static void require(boolean condition, String message) throws IOException {
        if (!condition) throw new IOException(message);
    }
}
