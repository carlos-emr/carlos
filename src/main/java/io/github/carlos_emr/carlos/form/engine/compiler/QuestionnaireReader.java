/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
package io.github.carlos_emr.carlos.form.engine.compiler;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan.Group;
import io.github.carlos_emr.carlos.form.engine.plan.JsonControl;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.plan.Question.Option;
import io.github.carlos_emr.carlos.form.engine.plan.Question.Type;
import io.github.carlos_emr.carlos.form.engine.spec.JsonSchema;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException.Code;
import io.github.carlos_emr.carlos.form.engine.spec.StrictJson;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Reader for the closed CARLOS profile of the FHIR R4 Questionnaire, {@code docs/native-forms/fhir}. The resource is a
 * definition, never a response or an instruction to fetch something: every element that the profile does not name is refused.
 */
final class QuestionnaireReader {
    private static final String BASE = "https://carlos-emr.github.io/native-forms/";
    private static final String PROFILE = BASE + "StructureDefinition/native-questionnaire|1.0.0";
    private static final String LAYOUT = BASE + "StructureDefinition/native-layout";
    private static final String CRITICAL = "http://hl7.org/fhir/uv/sdc/StructureDefinition/sdc-rendering-criticalExtension";
    private static final String ALGORITHM = "http://hl7.org/fhir/StructureDefinition/artifact-versionAlgorithm";
    private static final String ALGORITHM_SYSTEM = "http://hl7.org/fhir/version-algorithm";
    private static final String MAX_OCCURS = "http://hl7.org/fhir/StructureDefinition/questionnaire-maxOccurs";
    private static final Pattern LINK_ID = Pattern.compile("[A-Za-z_][A-Za-z0-9_.-]{0,190}");
    private static final Pattern URI = Pattern.compile("[a-z][a-z0-9+.-]*:[!-~]{1,1000}");
    private static final int MAX_QUESTIONS = 10_000;
    private static final int MAX_ROWS = 1000;
    private static final int DEFAULT_ROWS = 50;
    private static final int MAX_LENGTH = 1_000_000;
    /** Controls that can show each type. The first is the default. */
    private static final Map<Type, List<String>> CONTROLS = Map.of(
            Type.BOOLEAN, List.of("yesno", "checkbox", "radio", "hidden", "readout"),
            Type.STRING, List.of("text", "textarea", "date", "number", "hidden", "readout"),
            Type.TEXT, List.of("textarea", "text", "date", "number", "hidden", "readout"),
            Type.DATE, List.of("date", "text", "hidden", "readout"),
            Type.DECIMAL, List.of("number", "text", "hidden", "readout"),
            Type.CHOICE, List.of("select", "radio", "hidden", "readout"));

    private final Set<String> known = new HashSet<>();
    private final Map<String, Question> questions = new LinkedHashMap<>();
    private final Map<String, Cursor> places = new HashMap<>();
    private final Map<String, Group> groups = new LinkedHashMap<>();
    /** Choices whose options the layout places one by one. */
    private final Set<String> buttons = new HashSet<>();
    private final Findings findings;
    private Cursor attachment;

    private QuestionnaireReader(Findings findings) {
        this.findings = findings;
    }

    /**
     * @param places where the file has each question
     * @param attachment decoded payload with the layout and the links to the companion files
     */
    record Definition(String title, String language, Map<String, Question> questions, Map<String, Cursor> places, Map<String, Group> groups, Cursor attachment) { }

    /**
     * @param name part of the address after the CARLOS Questionnaire namespace
     * @param findings takes the problems of single questions, after which the definition is not complete
     */
    static Definition read(Cursor form, String name, String release, Findings findings) throws SpecException {
        return new QuestionnaireReader(findings).definition(form, name, release);
    }

    private Definition definition(Cursor form, String name, String release) throws SpecException {
        keys(form, Set.of("resourceType", "meta", "implicitRules", "language", "extension", "modifierExtension", "url", "version",
                "title", "status", "experimental", "copyright", "item"), Set.of());
        profile(form.at("meta"));
        fixed(form.at("resourceType"), "Questionnaire");
        fixed(form.at("implicitRules"), CRITICAL);
        fixed(form.at("url"), BASE + "Questionnaire/" + name);
        fixed(form.at("version"), release);
        String status = form.text("status", null);
        if (!"draft".equals(status) && !"active".equals(status)) {
            throw form.at("status").error(Code.SCHEMA, "must be \"draft\" or \"active\"");
        }
        if (!form.at("experimental").node().isBoolean()) {
            throw form.at("experimental").error(Code.SCHEMA, "must be boolean");
        }
        text(form.at("title"), 255);
        text(form.at("copyright"), 10_000);
        text(form.at("language"), 40);
        var critical = single(form.at("modifierExtension"));
        keys(critical, Set.of("url", "valueCanonical"), Set.of());
        fixed(critical.at("url"), CRITICAL);
        fixed(critical.at("valueCanonical"), LAYOUT);
        attachment = attachment(form.at("extension"));
        buttons(layout().at("pages").node());
        pages(form.at("item"));
        if (findings.isEmpty()) {
            for (var control : layout().at("controls").entries()) if (!questions.containsKey(control.key())) findings.add(control.unknown("question"));
        }
        return new Definition(form.text("title", null), form.text("language", null), questions, places, groups, attachment);
    }

    private void buttons(JsonNode node) {
        if (node.isObject() && node.path("kind").asText().equals("field") && node.has("option")) buttons.add(node.path("item").asText());
        for (var child : node) buttons(child);
    }

    private Cursor layout() {
        return attachment.at("layout");
    }

    private static void profile(Cursor meta) throws SpecException {
        keys(meta, Set.of("profile"), Set.of());
        var profiles = meta.at("profile");
        if (!profiles.node().isArray() || profiles.node().size() != 1) throw profiles.error(Code.SCHEMA, "must hold exactly one profile");
        if (!PROFILE.equals(profiles.entries().getFirst().text())) {
            throw profiles.error(Code.UNSUPPORTED, "is not a supported profile and version. Expected " + PROFILE);
        }
    }

    private static Cursor attachment(Cursor extensions) throws SpecException {
        if (!extensions.node().isArray() || extensions.node().size() != 2) throw extensions.error(Code.SCHEMA, "must hold the layout and the version algorithm");
        Cursor layout = null;
        Cursor algorithm = null;
        for (var extension : extensions.entries()) {
            String url = extension.text("url", "");
            if (url.equals(LAYOUT) && layout == null) layout = extension;
            else if (url.equals(ALGORITHM) && algorithm == null) algorithm = extension;
            else throw extension.error(Code.SCHEMA, "is not supported or is repeated");
        }
        keys(algorithm, Set.of("url", "valueCoding"), Set.of());
        var coding = algorithm.at("valueCoding");
        keys(coding, Set.of("system", "code"), Set.of());
        fixed(coding.at("system"), ALGORITHM_SYSTEM);
        fixed(coding.at("code"), "semver");
        keys(layout, Set.of("url", "valueAttachment"), Set.of());
        return decoded(layout.at("valueAttachment"));
    }

    private static Cursor decoded(Cursor value) throws SpecException {
        keys(value, Set.of("contentType", "data"), Set.of());
        fixed(value.at("contentType"), "application/json");
        var data = value.at("data");
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(data.text() == null ? "" : data.text());
        } catch (IllegalArgumentException _) {
            throw data.error(Code.SCHEMA, "is not Base64");
        }
        // Two encodings of the same bytes would be two definitions with the same meaning.
        if (bytes.length == 0 || !Base64.getEncoder().encodeToString(bytes).equals(data.text())) throw data.error(Code.SCHEMA, "is not canonical Base64");
        String file = value.file() + "!native-layout";
        var payload = StrictJson.read(bytes, file);
        JsonSchema.of("attachment").check(payload, file);
        return Cursor.root(file, payload);
    }

    private void pages(Cursor items) throws SpecException {
        var pages = layout().at("pages").entries();
        if (!items.node().isArray() || items.node().size() != pages.size()) throw items.error(Code.REFERENCE, "must hold one entry for each of the " + pages.size() + " pages of the layout");
        for (int i = 0; i < pages.size(); i++) {
            known.add("page-" + (i + 1));
            if (!known.add("page:" + pages.get(i).text("id", null))) throw pages.get(i).at("id").error(Code.REFERENCE, "is used by two pages");
        }
        for (int i = 0; i < pages.size(); i++) {
            var item = items.entries().get(i);
            boolean information = "display".equals(item.text("type", ""));
            keys(item, information ? Set.of("linkId", "type", "text") : Set.of("linkId", "type", "text", "item"), Set.of());
            fixed(item.at("linkId"), "page-" + (i + 1));
            text(item.at("text"), 1000);
            if (information) continue;
            fixed(item.at("type"), "group");
            var children = item.at("item");
            requireItems(children);
            String page = pages.get(i).text("id", null);
            for (var child : children.entries()) findings.attempt(() -> item(child, page));
        }
    }

    private void item(Cursor item, String page) throws SpecException {
        if (!"group".equals(item.text("type", ""))) {
            question(item, page, null);
            return;
        }
        keys(item, Set.of("linkId", "type", "text", "repeats", "item"), Set.of("extension"));
        if (!item.flag("repeats", false)) throw item.at("repeats").error(Code.SCHEMA, "must be true");
        String linkId = linkId(item);
        text(item.at("text"), 1000);
        requireItems(item.at("item"));
        var members = new ArrayList<String>();
        for (var child : item.at("item").entries()) {
            findings.attempt(() -> question(child, page, linkId));
            members.add(child.text("linkId", null));
        }
        groups.put(linkId, new Group(linkId, item.text("text", null), page, List.copyOf(members), rows(item.at("extension"))));
    }

    private static int rows(Cursor extensions) throws SpecException {
        if (!extensions.exists()) return DEFAULT_ROWS;
        var most = single(extensions);
        keys(most, Set.of("url", "valueInteger"), Set.of());
        fixed(most.at("url"), MAX_OCCURS);
        return whole(most.at("valueInteger"), MAX_ROWS);
    }

    private void question(Cursor item, String page, String group) throws SpecException {
        var type = type(item.at("type"));
        var optional = switch (type) {
            case STRING, TEXT -> Set.of("text", "required", "readOnly", "maxLength");
            default -> Set.of("text", "required", "readOnly");
        };
        keys(item, type == Type.CHOICE ? Set.of("linkId", "type", "answerOption") : Set.of("linkId", "type"), optional);
        for (var name : List.of("required", "readOnly")) {
            if (item.at(name).exists() && !item.at(name).node().isBoolean()) throw item.at(name).error(Code.SCHEMA, "must be boolean");
        }
        if (questions.size() == MAX_QUESTIONS) throw item.error(Code.LIMIT, "A form can have " + MAX_QUESTIONS + " questions");
        String linkId = linkId(item);
        var control = control(linkId, type);
        String wording = control.source().path("label").textValue();
        if (item.at("text").exists()) {
            wording = text(item.at("text"), 10_000);
        } else if (control.source().path("label").has("value")) {
            throw item.error(Code.SCHEMA, "needs \"text\", because its label is calculated and a message has to name the question");
        } else if (!control.source().has("label") && !control.control().equals("hidden")) {
            findings.hint(item, "has neither \"text\" nor a label, so messages can only call it \"" + linkId + '"');
        }
        places.put(linkId, item);
        var options = type == Type.CHOICE ? options(item.at("answerOption")) : List.<Option>of();
        for (var words : layout().at("controls").at(linkId).at("choices").entries()) {
            if (options.stream().noneMatch(option -> option.code().equals(words.key()))) throw words.error(Code.REFERENCE, "is not an option of \"" + linkId + '"');
        }
        questions.put(linkId, new Question(linkId, type, wording, page, group, options, item.flag("required", false), item.flag("readOnly", false),
                item.at("maxLength").exists() ? whole(item.at("maxLength"), MAX_LENGTH) : 0, control));
    }

    private static Type type(Cursor type) throws SpecException {
        return switch (type.text()) {
            case "boolean", "string", "text", "date", "decimal", "choice" -> Type.valueOf(type.text().toUpperCase(Locale.ROOT));
            case null, default -> throw type.error(Code.SCHEMA, "must be one of boolean, choice, date, decimal, string, text");
        };
    }

    private String linkId(Cursor item) throws SpecException {
        var linkId = item.at("linkId");
        if (linkId.text() == null || !LINK_ID.matcher(linkId.text()).matches()) throw linkId.error(Code.SCHEMA, "is not a valid linkId");
        if (!known.add(linkId.text())) throw linkId.error(Code.REFERENCE, "is used twice");
        return linkId.text();
    }

    private static List<Option> options(Cursor options) throws SpecException {
        requireItems(options);
        var codes = new HashSet<String>();
        var result = new ArrayList<Option>();
        for (var option : options.entries()) {
            keys(option, Set.of("valueCoding"), Set.of());
            var coding = option.at("valueCoding");
            keys(coding, Set.of("system", "code", "display"), Set.of());
            var system = coding.at("system");
            if (system.text() == null || !URI.matcher(system.text()).matches()) throw system.error(Code.SCHEMA, "is not an absolute address of a code system");
            text(coding.at("code"), 255);
            text(coding.at("display"), 4000);
            if (!codes.add(coding.text("code", null))) throw coding.at("code").error(Code.REFERENCE, "is used by two options");
            result.add(new Option(system.text(), coding.text("code", null), coding.text("display", null)));
        }
        return result;
    }

    private JsonControl control(String linkId, Type type) throws SpecException {
        var source = layout().at("controls").at(linkId);
        JsonNode node = source.exists() ? source.node() : JsonNodeFactory.instance.objectNode();
        String control = source.text("control", type == Type.CHOICE && buttons.contains(linkId) ? "radio" : CONTROLS.get(type).getFirst());
        if (!CONTROLS.get(type).contains(control)) throw source.at("control").error(Code.TYPE, "cannot show a question of type " + type.name().toLowerCase(Locale.ROOT));
        boolean text = type == Type.STRING || type == Type.TEXT;
        for (var part : List.of("date", "number", "time")) {
            boolean fits = text || part.equals("date") && type == Type.DATE || part.equals("number") && type == Type.DECIMAL;
            if (node.has(part) && !fits) throw source.at(part).error(Code.TYPE, "does not fit a question of type " + type.name().toLowerCase(Locale.ROOT));
        }
        if (source.text("newline", "").equals("blank") && (!control.equals("textarea") || Stream.of("date", "number", "time").anyMatch(node::has))) {
            throw source.at("newline").error(Code.TYPE, "\"blank\" belongs to a text in a textarea");
        }
        var counter = source.at("counter");
        if (counter.exists() && !(text && List.of("text", "textarea").contains(control))) throw counter.error(Code.TYPE, "belongs to a text in a field or a textarea");
        if (counter.exists() && !counter.at("characters").exists() && !counter.at("lines").exists()) throw counter.error(Code.SCHEMA, "needs \"characters\" or \"lines\"");
        if (type == Type.DATE && !source.at("date").text("accept", "date").equals("date")) {
            throw source.at("date").at("accept").error(Code.TYPE, "A question of type date holds a full date. Use type string for anything else");
        }
        requireWritable(source.at("date"));
        requireRoom(source.at("number"));
        requireOrder(source.at("date"), "minYear", "maxYear");
        for (var part : List.of("group", "default")) {
            if (node.has(part) && !control.equals("hidden")) throw source.at(part).error(Code.TYPE, "belongs to a question whose control is hidden");
        }
        if (node.has("default") && (type == Type.BOOLEAN ? !node.get("default").isBoolean() : !(text || type == Type.CHOICE) || !node.get("default").isTextual())) {
            throw source.at("default").error(Code.TYPE, "does not fit a question of type " + type.name().toLowerCase(Locale.ROOT));
        }
        if (node.has("date") && node.has("number")) throw source.at("number").error(Code.TYPE, "A text is read as a date or as a number, not both");
        if (text && (control.equals("date") || control.equals("number")) && !node.has(control)) {
            throw source.error(Code.TYPE, "needs \"" + control + "\", which says how the text is read");
        }
        return new JsonControl(control, node);
    }

    /** The question has to take what its calendar writes. A partial date starts with the year. */
    private static void requireWritable(Cursor date) throws SpecException {
        var writes = date.at("writes");
        String accept = date.text("accept", "date");
        if (writes.exists() && (accept.equals("date") || accept.equals("partial") && !writes.text().matches("yyyy([/-]MM)?"))) {
            throw writes.error(Code.TYPE, "does not fit \"accept\": \"" + accept + '"');
        }
    }

    /** Limits that no answer can meet would stop every save. */
    private static void requireRoom(Cursor number) throws SpecException {
        requireOrder(number, "min", "max");
        var least = number.at("min");
        var most = number.at("max");
        boolean both = least.exists() && most.exists();
        if (both && number.flag("exclusiveMin", false) && least.node().decimalValue().compareTo(most.node().decimalValue()) == 0) {
            throw least.error(Code.SCHEMA, "is excluded and is also \"max\", so no number is possible");
        }
        if (most.exists() && !number.flag("signed", true) && most.node().decimalValue().signum() < 0) throw most.error(Code.SCHEMA, "is below 0, and \"signed\" allows no such number");
        int digits = number.number("integerDigits", Integer.MAX_VALUE);
        // The number that is nearest to 0 has the fewest digits.
        for (var nearest : List.of(least, most)) {
            if (!nearest.exists() || nearest.node().decimalValue().signum() != (nearest == least ? 1 : -1)) continue;
            var limit = nearest.node().decimalValue();
            if (limit.precision() - limit.scale() > digits) throw nearest.error(Code.SCHEMA, "needs more digits than \"integerDigits\" allows, so no number is possible");
        }
    }

    private static void requireOrder(Cursor limits, String least, String most) throws SpecException {
        if (!limits.at(least).exists() || !limits.at(most).exists()) return;
        if (limits.at(least).node().decimalValue().compareTo(limits.at(most).node().decimalValue()) > 0) {
            throw limits.at(least).error(Code.SCHEMA, "is above \"" + most + "\", so no answer is possible");
        }
    }

    private static void requireItems(Cursor list) throws SpecException {
        if (!list.node().isArray() || list.node().isEmpty()) throw list.error(Code.SCHEMA, "must be a list with at least one entry");
    }

    private static int whole(Cursor value, int most) throws SpecException {
        if (!value.node().isIntegralNumber() || !value.node().canConvertToInt() || value.node().intValue() < 1 || value.node().intValue() > most) {
            throw value.error(Code.SCHEMA, "must be a whole number from 1 to " + most);
        }
        return value.node().intValue();
    }

    private static String text(Cursor value, int most) throws SpecException {
        if (value.text() == null || value.text().isBlank() || value.text().length() > most) throw value.error(Code.SCHEMA, "must be a text of 1 to " + most + " characters");
        return value.text();
    }

    private static void fixed(Cursor value, String expected) throws SpecException {
        if (!expected.equals(value.text())) throw value.error(Code.SCHEMA, "must be \"" + expected + '"');
    }

    private static Cursor single(Cursor list) throws SpecException {
        if (!list.node().isArray() || list.node().size() != 1) throw list.error(Code.SCHEMA, "must hold exactly one entry");
        return list.entries().getFirst();
    }

    private static void keys(Cursor object, Set<String> required, Set<String> optional) throws SpecException {
        if (!object.node().isObject()) throw object.error(Code.SCHEMA, "must be object");
        for (var name : new TreeSet<>(required)) if (!object.at(name).exists()) throw object.error(Code.SCHEMA, "needs \"" + name + '"');
        for (var entry : object.entries()) {
            if (!required.contains(entry.key()) && !optional.contains(entry.key())) throw entry.error(Code.SCHEMA, "unknown entry \"" + entry.key() + '"');
        }
    }
}
