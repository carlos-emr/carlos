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
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.engine.contract.DeclaredContracts;
import io.github.carlos_emr.carlos.form.engine.expression.DefaultExpressionCompiler;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.apache.commons.codec.digest.DigestUtils;

/**
 * An editable copy of a package in {@code native-forms/samples/packed}. {@link #write} corrects every digest, so that a test
 * changes only what it is about.
 */
public final class SamplePackage {
    public static final String QUESTIONNAIRE = "assets/questionnaire.json";
    private static final ObjectMapper JSON = new ObjectMapper();

    private final Map<String, byte[]> files = new TreeMap<>();

    private SamplePackage() { }

    /** @param name directory in {@code native-forms/samples/packed} */
    public static SamplePackage of(String name) {
        var result = new SamplePackage();
        Path directory = directory(name);
        try (var paths = Files.walk(directory)) {
            for (var path : paths.filter(Files::isRegularFile).toList()) {
                result.files.put(directory.relativize(path).toString().replace('\\', '/'), Files.readAllBytes(path));
            }
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        return result;
    }

    /** The packed sample itself. */
    public static Path directory(String name) {
        try {
            return Path.of(SamplePackage.class.getResource("/native-forms/samples/packed/" + name).toURI());
        } catch (java.net.URISyntaxException failure) {
            throw new IllegalStateException(failure);
        }
    }

    public static PackageCompiler compiler() {
        return new DefaultPackageCompiler(new DefaultExpressionCompiler(), new DeclaredContracts(), new SampleOperations());
    }

    public static FormPlan plan(String name) {
        try {
            return compiler().compile(directory(name));
        } catch (SpecException failure) {
            throw new IllegalStateException(failure);
        }
    }

    public SamplePackage file(String path, byte[] content) {
        files.put(path, content);
        return this;
    }

    public SamplePackage remove(String path) {
        files.remove(path);
        return this;
    }

    public JsonNode json(String path) {
        try {
            return JSON.readTree(files.get(path));
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    /** @param path for example {@code assets/behaviour.json} */
    public SamplePackage edit(String path, Consumer<ObjectNode> change) {
        var node = (ObjectNode) json(path);
        change.accept(node);
        return file(path, bytes(node));
    }

    /** Changes the companion, or the {@code layout} when there is no such file. The replacement is JSON with {@code '} for {@code "}. */
    public SamplePackage set(String companion, String pointer, String json) {
        Consumer<ObjectNode> change = root -> {
            int last = pointer.lastIndexOf('/');
            var parent = root.at(pointer.substring(0, last));
            String key = pointer.substring(last + 1).replace("~1", "/").replace("~0", "~");
            var value = parse(json);
            if (parent instanceof ObjectNode object) {
                object.set(key, value);
            } else if (key.equals("-")) {
                ((com.fasterxml.jackson.databind.node.ArrayNode) parent).add(value);
            } else {
                ((com.fasterxml.jackson.databind.node.ArrayNode) parent).set(Integer.parseInt(key), value);
            }
        };
        if (companion.equals("layout")) return layout(change);
        return edit(companion.equals("questionnaire") || !companion.contains(".") ? "assets/" + companion + ".json" : companion, change);
    }

    /** The same form over a source that is only read, so there is no column for the save to set. */
    public SamplePackage continued() {
        return edit("assets/storage.json", storage -> storage.put("backend", "continued").remove("columns"));
    }

    /** Changes the page layout inside the Questionnaire. */
    public SamplePackage layout(Consumer<ObjectNode> change) {
        return attachment(QUESTIONNAIRE, root -> change.accept((ObjectNode) root.get("layout")));
    }

    /** Adds a second presentation, which starts as a copy of the first one and has the same companions. */
    public SamplePackage alternate(String key, Consumer<ObjectNode> change) {
        String path = "assets/questionnaire-" + key + ".json";
        edit("manifest.json", manifest -> manifest.withObject("/alternates").put(key, path));
        return file(path, files.get(QUESTIONNAIRE)).edit(path, root -> {
            root.put("url", root.get("url").textValue() + '-' + key);
            change.accept(root);
        });
    }

    /** Changes the attachment of one Questionnaire: its layout and the paths of its companions. */
    public SamplePackage attachment(String questionnaire, Consumer<ObjectNode> change) {
        return edit(questionnaire, root -> {
            for (var extension : root.get("extension")) {
                if (!extension.has("valueAttachment")) continue;
                var attachment = (ObjectNode) extension.get("valueAttachment");
                var content = (ObjectNode) parse(new String(Base64.getDecoder().decode(attachment.get("data").textValue()), StandardCharsets.UTF_8), '"');
                change.accept(content);
                attachment.put("data", Base64.getEncoder().encodeToString(bytes(content)));
            }
        });
    }

    /** Writes the package with correct digests. The digest of the manifest is the result. */
    public String write(Path directory) {
        for (String questionnaire : files.keySet().stream().filter(path -> path.startsWith("assets/questionnaire")).toList()) {
            attachment(questionnaire, root -> {
                for (var companion : root.get("companions")) {
                    if (companion.has("path")) digest(companion);
                    else companion.forEach(this::digest);
                }
            });
        }
        return writeWithManifest(directory);
    }

    /** Corrects only the digests in the manifest, also when the layout cannot be read. */
    public String writeWithManifest(Path directory) {
        edit("manifest.json", manifest -> {
            var sums = manifest.putObject("sha256");
            files.forEach((path, content) -> {
                if (!path.equals("manifest.json")) sums.put(path, DigestUtils.sha256Hex(content));
            });
        });
        return writeAsIs(directory);
    }

    private void digest(JsonNode companion) {
        var content = files.get(companion.get("path").textValue());
        if (content != null) ((ObjectNode) companion).put("sha256", DigestUtils.sha256Hex(content));
    }

    /** Writes the files without correcting any digest. */
    public String writeAsIs(Path directory) {
        try {
            for (var file : files.entrySet()) {
                Path path = directory.resolve(file.getKey());
                Files.createDirectories(path.getParent());
                Files.write(path, file.getValue());
            }
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        return DigestUtils.sha256Hex(files.get("manifest.json"));
    }

    public static JsonNode parse(String json) {
        return parse(json, '\'');
    }

    private static JsonNode parse(String json, char quote) {
        try {
            return JSON.readTree(json.replace(quote, '"'));
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static byte[] bytes(JsonNode node) {
        return node.toString().getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public String toString() {
        return files.keySet().stream().collect(Collectors.joining(", "));
    }
}
