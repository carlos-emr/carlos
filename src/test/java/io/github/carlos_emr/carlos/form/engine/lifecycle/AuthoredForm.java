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
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.engine.compiler.DefaultPackageCompiler;
import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.contract.FactSchema;
import io.github.carlos_emr.carlos.form.engine.contract.OperationContract;
import io.github.carlos_emr.carlos.form.engine.contract.OperationContracts;
import io.github.carlos_emr.carlos.form.engine.expression.DefaultExpressionCompiler;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.operation.FactSource;
import io.github.carlos_emr.carlos.form.engine.operation.OperationCatalogue;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.apache.commons.io.FileUtils;

/**
 * A small form that a test writes down in authoring JSON, compiled by the real compiler. Like the packer, it adds what the test is
 * not about: identity, licence, labels and the default companions. It leaves everything that the test wrote as it is, so the
 * schema and the compiler refuse a rule that no installed package could have.
 */
final class AuthoredForm {
    static final ObjectMapper JSON = new ObjectMapper();
    private static final String BASE = "https://carlos-emr.github.io/native-forms/";
    private static final String ASSETS = "assets/";

    private final ObjectNode source;
    private final SamplePackage files;

    /**
     * @param json one object with the members {@code id} and {@code pages}, and as needed {@code layoutPages}, {@code controls},
     *     {@code behaviour}, {@code registration}, {@code storage}, {@code reports}, {@code messages} and {@code documents}, a list of paths of PDF files
     */
    static FormPlan compile(String json, FactSource facts, OperationCatalogue catalogue) {
        Path directory = null;
        try {
            directory = Files.createTempDirectory("fake-form");
            new AuthoredForm((ObjectNode) JSON.readTree(json)).write(directory);
            FactSchema schema = new FactSchema() {
                @Override
                public ValueType type(String name) {
                    return facts.type(name);
                }

                @Override
                public boolean isNumber(String name) {
                    return facts.isNumber(name);
                }
            };
            OperationContracts contracts = new OperationContracts() {
                @Override
                public Optional<? extends OperationContract> find(String id) {
                    return catalogue.find(id);
                }

                @Override
                public Set<String> ids() {
                    return catalogue.ids();
                }

                @Override
                public Map<String, OperationContract.Port> link(String target) {
                    return catalogue.link(target);
                }
            };
            return new DefaultPackageCompiler(new DefaultExpressionCompiler(), schema, contracts).compile(directory);
        } catch (IOException | SpecException failure) {
            throw new IllegalStateException(failure.getMessage(), failure);
        } finally {
            if (directory != null) FileUtils.deleteQuietly(directory.toFile());
        }
    }

    private AuthoredForm(ObjectNode source) {
        this.source = source;
        files = SamplePackage.of("visit-check").remove(ASSETS + "locale/fr.json").remove(ASSETS + "locale/en.json").remove(ASSETS + "reports.json");
    }

    private void write(Path directory) {
        String id = source.path("id").textValue();
        String title = "FAKE " + id;
        var companions = JSON.createObjectNode();
        companion(companions.putObject("registration"), "registration", registration(id, title));
        companion(companions.putObject("behaviour"), "behaviour", part("behaviour"));
        companion(companions.putObject("storage"), "storage", source.has("storage") ? part("storage") : part("storage").put("backend", "generic"));
        for (JsonNode document : source.path("documents")) files.file(document.textValue(), "%PDF-1.4\n% FAKE document\n%%EOF\n".getBytes(StandardCharsets.US_ASCII));
        if (source.has("reports")) companion(companions.putObject("reports"), "reports", reports());
        if (source.has("messages")) {
            var locales = companions.putObject("locales");
            words(locales, "en", source.get("messages"));
            if (source.has("french")) words(locales, "fr", source.get("french"));
        }
        files.edit(SamplePackage.QUESTIONNAIRE, root -> {
            var attachment = JSON.createObjectNode().put("format", 1);
            attachment.set("layout", layout());
            attachment.set("companions", companions);
            ((ObjectNode) root.at("/extension/0/valueAttachment")).put("data", Base64.getEncoder().encodeToString(bytes(attachment)));
            root.put("url", BASE + "Questionnaire/" + id).put("title", title);
            if (source.has("release")) root.put("version", source.path("release").asText());
            var pages = root.putArray("item");
            for (JsonNode page : source.path("pages")) {
                var item = pages.addObject().put("linkId", "page-" + pages.size()).put("text", "FAKE page").put("type", "group");
                var questions = item.putArray("item");
                for (JsonNode question : page.path("items")) questions.add(question(question, id));
            }
        });
        files.edit("manifest.json", manifest -> {
            manifest.put("id", id).put("edition", "1").put("title", title);
            if (source.has("release")) manifest.put("release", source.path("release").asText());
            var used = new TreeSet<String>();
            source.path("behaviour").path("operations").forEach(use -> used.add(use.path("operation").textValue()));
            source.path("behaviour").path("effects").forEach(use -> used.add(use.path("operation").textValue()));
            var operations = manifest.putObject("requires").putArray("operations");
            used.forEach(operations::add);
        });
        files.write(directory);
    }

    private void words(ObjectNode locales, String language, JsonNode messages) {
        var locale = JSON.createObjectNode().put("format", 1).put("language", language);
        locale.set("messages", messages);
        companion(locales.putObject(language), "locale/" + language, locale);
    }

    private static ObjectNode question(JsonNode authored, String form) {
        var item = JSON.createObjectNode().put("linkId", authored.path("id").textValue());
        for (String name : List.of("type", "text", "required", "readOnly", "maxLength")) if (authored.has(name)) item.set(name, authored.get(name));
        if ("group".equals(authored.path("type").asText()) && !authored.has("text")) item.put("text", "FAKE rows");
        if (authored.has("max")) {
            item.putArray("extension").addObject().put("url", "http://hl7.org/fhir/StructureDefinition/questionnaire-maxOccurs").put("valueInteger", authored.get("max").intValue());
        }
        if (authored.has("items")) {
            var children = item.put("repeats", true).putArray("item");
            for (JsonNode child : authored.get("items")) children.add(question(child, form));
        }
        if (authored.has("options")) {
            var options = item.putArray("answerOption");
            for (JsonNode option : authored.get("options")) {
                options.addObject().putObject("valueCoding").put("system", BASE + "CodeSystem/" + form + '/' + authored.path("id").textValue())
                        .put("code", option.path("code").textValue()).put("display", option.path("display").asText("FAKE"));
            }
        }
        return item;
    }

    private ObjectNode layout() {
        var layout = JSON.createObjectNode();
        if (source.has("controls")) layout.set("controls", source.get("controls"));
        var pages = layout.putArray("pages");
        for (int i = 0; i < source.path("pages").size(); i++) {
            var page = pages.addObject().put("id", "page-" + (i + 1)).put("label", "FAKE page");
            if (source.has("layoutPages")) page.setAll((ObjectNode) source.get("layoutPages").get(i));
        }
        return layout;
    }

    private ObjectNode registration(String id, String title) {
        ObjectNode registration = part("registration");
        if (!registration.has("entries")) registration.putArray("entries").addObject().put("id", id);
        for (JsonNode entry : registration.get("entries")) if (!entry.has("label")) ((ObjectNode) entry).put("label", title);
        return registration;
    }

    private ObjectNode reports() {
        ObjectNode reports = part("reports");
        for (JsonNode report : reports.path("reports")) {
            if (!report.has("title")) ((ObjectNode) report).put("title", "FAKE report");
            if (!report.has("sheets")) ((ObjectNode) report).putArray("sheets").addObject().put("id", "all");
        }
        return reports;
    }

    private ObjectNode part(String name) {
        return JSON.createObjectNode().put("format", 1).setAll(source.has(name) ? (ObjectNode) source.get(name) : JSON.createObjectNode());
    }

    private void companion(ObjectNode link, String name, ObjectNode content) {
        String path = ASSETS + name + ".json";
        link.put("path", path).put("sha256", "");
        files.file(path, bytes(content));
    }

    private static byte[] bytes(ObjectNode content) {
        return content.toString().getBytes(StandardCharsets.UTF_8);
    }
}
