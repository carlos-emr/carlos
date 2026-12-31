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
package io.github.carlos_emr.carlos.form.engine.catalog;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.engine.compiler.PackageCompiler;
import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.store.SourceInventory;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.InstantSource;
import java.util.function.Consumer;

/** Writes the directory layout of an installation below a test directory: packages, policy, inventory and {@code CURRENT}. */
public final class SampleGeneration {
    private final Path root;
    private final String name;
    private final ObjectNode policy = JsonNodeFactory.instance.objectNode().put("format", 1);

    /** @param number makes the name unique within the root */
    public SampleGeneration(Path root, int number) {
        this.root = root;
        this.name = "20260101%06d-%012x".formatted(number, number);
        policy.put("generation", name).putArray("packages");
    }

    /** Load CURRENT synchronously using a test site's root without changing JVM-wide settings. */
    public static InstalledForms open(Path site, PackageCompiler compiler, SourceInventory inventory, String province) {
        return new InstalledForms(compiler, inventory, site, () -> province, InstantSource.system(), Runnable::run);
    }

    /** Both samples as active forms, with the grants that they need, in use. */
    public static SampleGeneration ofSamples(Path root) {
        var result = new SampleGeneration(root, 1);
        result.add(SamplePackage.of("visit-check"), "active", _ -> { });
        result.add(SamplePackage.of("shape-map"), "active", SampleGeneration::grantShapes);
        return result.use();
    }

    /** What the package {@code shape-map} needs from a site. */
    public static void grantShapes(ObjectNode line) {
        line.putArray("sources").add("fakeShapes");
        line.putArray("operations").add("measurement.append@1").add("measurement.history@1");
        line.putArray("names").add("FakeShapes");
        line.putArray("addresses").add("/form/fakeshapes").add("/form/fakeshapesprint");
    }

    public String name() {
        return name;
    }

    public Path directory() {
        return root.resolve("generations").resolve(name);
    }

    /** Directory of the package in this place of the policy. */
    public Path directory(int line) {
        return directory().resolve(policy.at("/packages/" + line + "/path").textValue());
    }

    public ObjectNode policy() {
        return policy;
    }

    /**
     * @param state {@code active}, {@code history} or {@code revoked}
     * @param change adds grants to the line of the policy
     * @return digest of the manifest
     */
    public String add(SamplePackage content, String state, Consumer<ObjectNode> change) {
        JsonNode manifest = content.json("manifest.json");
        String id = manifest.get("id").textValue();
        Path temporary = directory().resolve("packages/" + id + "/new");
        String digest = content.write(temporary);
        String path = "packages/" + id + '/' + manifest.get("release").textValue() + '-' + digest.substring(0, 12);
        try {
            Files.move(temporary, directory().resolve(path));
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        var line = ((ArrayNode) policy.get("packages")).addObject();
        line.put("id", id).put("release", manifest.get("release").textValue()).put("manifest", digest).put("path", path).put("state", state);
        change.accept(line);
        return digest;
    }

    /** Writes policy and inventory without changing which generation is used. */
    public SampleGeneration write() {
        return write(true);
    }

    private SampleGeneration write(boolean includeInventory) {
        try {
            Files.createDirectories(directory());
            Path inventory = directory().resolve("inventory.json");
            if (!includeInventory && !Files.notExists(inventory, LinkOption.NOFOLLOW_LINKS)) {
                throw new IllegalStateException("A fresh generation without an inventory is required");
            }
            Files.writeString(directory().resolve("policy.json"), policy.toString());
            if (includeInventory) {
                Files.copy(SamplePackage.directory("../inventory.json").normalize(), inventory, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        return this;
    }

    /** Writes the generation and makes it the one in use. */
    public SampleGeneration use() {
        write();
        use(root, name + '\n');
        return this;
    }

    /**
     * Activates a fresh generation whose sources are already registered in the test database.
     *
     * @throws IllegalStateException if the absence of an inventory file cannot be confirmed
     * @throws UncheckedIOException if the policy or current generation cannot be written
     */
    public void useWithoutInventory() {
        write(false);
        use(root, name + '\n');
    }

    public static void use(Path root, String current) {
        try {
            Path temporary = Files.writeString(root.resolve("CURRENT.new"), current);
            Files.move(temporary, root.resolve("CURRENT"), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    /** Line of the policy by place. */
    public ObjectNode line(int line) {
        return (ObjectNode) policy.at("/packages/" + line);
    }
}
